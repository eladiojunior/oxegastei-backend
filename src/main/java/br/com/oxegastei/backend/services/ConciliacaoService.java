package br.com.oxegastei.backend.services;

import static br.com.oxegastei.backend.helper.Identificadores.oid;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;

import br.com.oxegastei.backend.entites.DespesaMensalEntity;
import br.com.oxegastei.backend.entites.LancamentoExtratoEntity;
import br.com.oxegastei.backend.entites.NaturezaContaEntity;
import br.com.oxegastei.backend.entites.ReceitaMensalEntity;
import br.com.oxegastei.backend.entites.RegraClassificacaoEntity;
import br.com.oxegastei.backend.enums.AcaoClassificacaoEnum;
import br.com.oxegastei.backend.enums.SituacaoLancamentoExtratoEnum;
import br.com.oxegastei.backend.enums.TipoLancamentoEnum;
import br.com.oxegastei.backend.helper.CatalogoMensagensApi;
import br.com.oxegastei.backend.helper.Conciliador;
import br.com.oxegastei.backend.helper.Contraparte;
import br.com.oxegastei.backend.infra.ServiceException;
import br.com.oxegastei.backend.models.ConciliacaoExtratoModel;
import br.com.oxegastei.backend.models.ConciliacoesExtratoModel;
import br.com.oxegastei.backend.models.LiquidacaoDespesaModel;
import br.com.oxegastei.backend.models.LiquidacaoReceitaModel;
import br.com.oxegastei.backend.models.ResultadoClassificacaoModel;
import io.quarkus.panache.common.Sort;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
public class ConciliacaoService {

    @Inject
    DespesaService despesas;

    @Inject
    ReceitaService receitas;

    @Inject
    EstornoService estornos;

    @Inject
    FormaLancamentoService formas;

    @Inject
    RegraClassificacaoService regras;

    /** Despesa ou receita mensal ainda não liquidada. */
    private record Conta(String id, TipoLancamentoEnum tipo, String descricao, LocalDate data, BigDecimal valor,
            String idForma, String idNatureza, String idFixa) {
    }

    private record Confirmacao(LancamentoExtratoEntity item, Conta conta, String idForma, boolean ajustar) {
    }

    public ConciliacoesExtratoModel listar(String idContaCorrente, String idUsuario) {
        var contas = contasAbertas(idUsuario);
        var naturezas = new HashMap<String, String>();
        NaturezaContaEntity.<NaturezaContaEntity>list("idUsuario", idUsuario)
                .forEach(natureza -> naturezas.put(natureza.id.toHexString(), natureza.nomeNaturezaConta));

        var model = new ConciliacoesExtratoModel();
        model.itens = new ArrayList<>();
        for (LancamentoExtratoEntity item : LancamentoExtratoEntity.<LancamentoExtratoEntity>list(
                "idUsuario = ?1 and situacao = ?2", Sort.ascending("data"), idUsuario,
                SituacaoLancamentoExtratoEnum.PENDENTE.name())) {
            if (idContaCorrente != null && !idContaCorrente.equals(item.idContaCorrente)) {
                continue;
            }
            var sugerido = avaliar(item, contas, naturezas, idUsuario);
            if (!sugerido.candidatos.isEmpty()) {
                model.itens.add(sugerido);
            }
        }
        preSelecionar(model.itens);
        return model;
    }

    /** Tudo é conferido antes de alterar qualquer lançamento. */
    public ResultadoClassificacaoModel conciliar(ConciliacaoExtratoModel pedido, String idUsuario)
            throws ServiceException {
        if (pedido.itens == null || pedido.itens.isEmpty()
                || pedido.itens.size() > PendenciaExtratoService.MAXIMO_POR_VEZ) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0129);
        }
        var confirmacoes = new ArrayList<Confirmacao>();
        var usados = new HashSet<String>();
        for (ConciliacaoExtratoModel.Item escolha : pedido.itens) {
            var confirmacao = conferir(escolha, idUsuario);
            if (!usados.add(escolha.idLancamento) | !usados.add(escolha.idRegistro)) {
                throw new ServiceException(CatalogoMensagensApi.ERR_0135);
            }
            confirmacoes.add(confirmacao);
        }

        var resultado = new ResultadoClassificacaoModel();
        for (Confirmacao confirmacao : confirmacoes) {
            liquidar(confirmacao, idUsuario);
            resultado.quantidadeProcessada++;
            if (pedido.lembrar == null || pedido.lembrar) {
                Conta conta = confirmacao.conta();
                regras.guardar(confirmacao.item(), AcaoClassificacaoEnum.CLASSIFICAR, conta.idNatureza(),
                        confirmacao.idForma(), conta.idFixa(), idUsuario);
            }
        }
        return resultado;
    }

    private ConciliacoesExtratoModel.Item avaliar(LancamentoExtratoEntity item, List<Conta> contas,
            Map<String, String> naturezas, String idUsuario) {
        var tipo = PendenciaExtratoService.tipo(item);
        var contraparte = Contraparte.de(item.nome, item.descricao);
        RegraClassificacaoEntity regra = regras.obter(tipo, contraparte, idUsuario);
        BigDecimal pago = item.valor.abs();
        var mesmoTipo = contas.stream().filter(conta -> conta.tipo() == tipo).toList();
        boolean unicoExato = mesmoTipo.stream().filter(conta -> conta.valor().compareTo(pago) == 0
                && Conciliador.naJanela(item.data, conta.data())).count() == 1;

        var model = new ConciliacoesExtratoModel.Item();
        model.idLancamento = item.id.toHexString();
        model.idContaCorrente = item.idContaCorrente;
        model.tipo = tipo.name().toUpperCase();
        model.data = item.data.toString();
        model.valor = item.valor;
        model.nome = contraparte.nome();
        model.candidatos = new ArrayList<>();
        var afins = new HashSet<String>();

        for (Conta conta : mesmoTipo) {
            boolean afinidade = !contraparte.generica() && (Conciliador.textosParecidos(contraparte.nome(), conta.descricao())
                    || Conciliador.textosParecidos(contraparte.nome(), naturezas.get(conta.idNatureza()))
                    || lembrada(regra, conta));
            var confianca = Conciliador.avaliar(pago, item.data, conta.valor(), conta.data(), afinidade, unicoExato);
            if (confianca == null) {
                continue;
            }
            var candidato = new ConciliacoesExtratoModel.Candidato();
            candidato.idRegistro = conta.id();
            candidato.descricao = conta.descricao();
            candidato.dataPrevista = conta.data().toString();
            candidato.valorPrevisto = conta.valor();
            candidato.diferenca = pago.subtract(conta.valor());
            candidato.confianca = confianca.name();
            candidato.idFormaLancamento = conta.idForma() != null ? conta.idForma()
                    : regra == null ? null : regra.idFormaLancamento;
            model.candidatos.add(candidato);
            if (afinidade) {
                afins.add(conta.id());
            }
        }
        model.candidatos.sort(Comparator
                .<ConciliacoesExtratoModel.Candidato, String>comparing(candidato -> candidato.confianca)
                .thenComparing(candidato -> !afins.contains(candidato.idRegistro))
                .thenComparing(candidato -> candidato.diferenca.abs()));
        return model;
    }

    /** A mesma conta fixa de antes; em lançamentos avulsos, a mesma natureza. */
    private static boolean lembrada(RegraClassificacaoEntity regra, Conta conta) {
        if (regra == null) {
            return false;
        }
        if (regra.idFixa != null) {
            return regra.idFixa.equals(conta.idFixa());
        }
        return regra.idNaturezaConta != null && regra.idNaturezaConta.equals(conta.idNatureza());
    }

    /** Só pré-seleciona sem ambiguidade: uma conta forte para o lançamento e um lançamento para a conta. */
    private static void preSelecionar(List<ConciliacoesExtratoModel.Item> itens) {
        var disputas = new HashMap<String, Integer>();
        itens.forEach(item -> item.candidatos.stream().filter(ConciliacaoService::forte)
                .forEach(candidato -> disputas.merge(candidato.idRegistro, 1, Integer::sum)));
        for (var item : itens) {
            var fortes = item.candidatos.stream().filter(ConciliacaoService::forte).toList();
            if (fortes.size() == 1 && disputas.get(fortes.get(0).idRegistro) == 1) {
                item.idRegistroPreSelecionado = fortes.get(0).idRegistro;
            }
        }
    }

    private static boolean forte(ConciliacoesExtratoModel.Candidato candidato) {
        return Conciliador.Confianca.FORTE.name().equals(candidato.confianca);
    }

    private List<Conta> contasAbertas(String idUsuario) {
        var contas = new ArrayList<Conta>();
        DespesaMensalEntity.<DespesaMensalEntity>list("idUsuario", idUsuario).stream()
                .filter(despesa -> !despesa.hasDespesaLiquidada && despesa.dataVencimentoDespesa != null
                        && despesa.valorDespesa != null)
                .forEach(despesa -> contas.add(converter(despesa)));
        ReceitaMensalEntity.<ReceitaMensalEntity>list("idUsuario", idUsuario).stream()
                .filter(receita -> !receita.isReceitaLiquidada && receita.dataRecebimentoReceita != null
                        && receita.valorReceita != null)
                .forEach(receita -> contas.add(converter(receita)));
        return contas;
    }

    private static Conta converter(DespesaMensalEntity despesa) {
        return new Conta(despesa.id.toHexString(), TipoLancamentoEnum.Despesa, despesa.descricaoDespesa,
                despesa.dataVencimentoDespesa.toLocalDate(), despesa.valorDespesa.setScale(2,
                        java.math.RoundingMode.HALF_UP), despesa.idFormaLancamento, despesa.idNaturezaContaDespesa,
                despesa.idDespesaFixa);
    }

    private static Conta converter(ReceitaMensalEntity receita) {
        return new Conta(receita.id.toHexString(), TipoLancamentoEnum.Receita, receita.textoDescricaoReceita,
                receita.dataRecebimentoReceita.toLocalDate(), receita.valorReceita.setScale(2,
                        java.math.RoundingMode.HALF_UP), receita.idFormaLancamento, receita.idNaturezaContaReceita,
                receita.idReceitaFixa);
    }

    private Confirmacao conferir(ConciliacaoExtratoModel.Item escolha, String idUsuario) throws ServiceException {
        if (escolha == null) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0129);
        }
        LancamentoExtratoEntity item = LancamentoExtratoEntity
                .find("{ '_id': ?1, 'idUsuario': ?2 }", oid(escolha.idLancamento), idUsuario).firstResult();
        if (item == null || item.situacao != SituacaoLancamentoExtratoEnum.PENDENTE) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0131);
        }
        var tipo = PendenciaExtratoService.tipo(item);
        Conta conta = null;
        if (tipo == TipoLancamentoEnum.Despesa) {
            DespesaMensalEntity despesa = DespesaMensalEntity
                    .find("{ '_id': ?1, 'idUsuario': ?2 }", oid(escolha.idRegistro), idUsuario).firstResult();
            if (despesa != null && !despesa.hasDespesaLiquidada) {
                conta = converter(despesa);
            }
        } else {
            ReceitaMensalEntity receita = ReceitaMensalEntity
                    .find("{ '_id': ?1, 'idUsuario': ?2 }", oid(escolha.idRegistro), idUsuario).firstResult();
            if (receita != null && !receita.isReceitaLiquidada) {
                conta = converter(receita);
            }
        }
        if (conta == null) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0134);
        }

        String idForma = escolha.idFormaLancamento != null ? escolha.idFormaLancamento : conta.idForma();
        if (idForma == null) {
            var regra = regras.obter(tipo, Contraparte.de(item.nome, item.descricao), idUsuario);
            idForma = regra == null ? null : regra.idFormaLancamento;
        }
        if (idForma == null) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0136);
        }
        formas.validar(idForma, idUsuario, tipo.getCodigo());
        return new Confirmacao(item, conta, idForma, Boolean.TRUE.equals(escolha.ajustarValor));
    }

    private void liquidar(Confirmacao confirmacao, String idUsuario) throws ServiceException {
        var item = confirmacao.item();
        // Reserva o lançamento antes de liquidar: dois envios simultâneos não o usam duas vezes.
        if (!PendenciaExtratoService.mudarSituacao(item, SituacaoLancamentoExtratoEnum.PENDENTE,
                SituacaoLancamentoExtratoEnum.CONCILIADO)) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0131);
        }
        try {
            var conta = confirmacao.conta();
            BigDecimal pago = item.valor.abs();
            String campo;
            String versao;
            BigDecimal valorAnterior = null;
            if (conta.tipo() == TipoLancamentoEnum.Despesa) {
                BigDecimal previsto = conta.valor();
                if (confirmacao.ajustar() && previsto.compareTo(pago) != 0) {
                    DespesaMensalEntity despesa = DespesaMensalEntity.findById(oid(conta.id()));
                    despesa.valorDespesa = pago;
                    estornos.atualizarDespesa(despesa);
                    valorAnterior = previsto;
                    previsto = pago;
                }
                var liquidacao = new LiquidacaoDespesaModel();
                liquidacao.idFormaLancamento = confirmacao.idForma();
                liquidacao.codigoVinculoFormaLiquidacao = item.idContaCorrente;
                liquidacao.dataLiquidacao = item.data.toString();
                liquidacao.valorMultaJuros = pago.subtract(previsto).max(BigDecimal.ZERO).doubleValue();
                liquidacao.valorDesconto = previsto.subtract(pago).max(BigDecimal.ZERO).doubleValue();
                despesas.liquidarDespesaMensal(conta.id(), liquidacao, idUsuario);
                campo = "idDespesaMensal";
                versao = DespesaMensalEntity.<DespesaMensalEntity>findById(oid(conta.id())).versaoLiquidacao;
            } else {
                if (confirmacao.ajustar() && conta.valor().compareTo(pago) != 0) {
                    ReceitaMensalEntity receita = ReceitaMensalEntity.findById(oid(conta.id()));
                    receita.valorReceita = pago;
                    estornos.atualizarReceita(receita);
                    valorAnterior = conta.valor();
                }
                var liquidacao = new LiquidacaoReceitaModel();
                liquidacao.idFormaLancamento = confirmacao.idForma();
                liquidacao.valorTotal = pago.doubleValue();
                liquidacao.dataLiquidacao = item.data.toString();
                receitas.liquidarReceitaMensal(conta.id(), liquidacao, idUsuario);
                campo = "idReceitaMensal";
                versao = ReceitaMensalEntity.<ReceitaMensalEntity>findById(oid(conta.id())).versaoLiquidacao;
            }
            LancamentoExtratoEntity.mongoCollection().updateOne(Filters.eq("_id", item.id),
                    Updates.combine(Updates.set(campo, conta.id()), Updates.set("idNaturezaConta", conta.idNatureza()),
                            Updates.set("versaoLiquidacao", versao), Updates.set("valorAnterior",
                                    valorAnterior == null ? null : new org.bson.types.Decimal128(valorAnterior))));
        } catch (ServiceException | RuntimeException erro) {
            PendenciaExtratoService.mudarSituacao(item, SituacaoLancamentoExtratoEnum.CONCILIADO,
                    SituacaoLancamentoExtratoEnum.PENDENTE);
            throw erro;
        }
    }
}
