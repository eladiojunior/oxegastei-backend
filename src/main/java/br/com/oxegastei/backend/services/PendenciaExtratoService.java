package br.com.oxegastei.backend.services;

import static br.com.oxegastei.backend.helper.Identificadores.oid;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;

import br.com.oxegastei.backend.entites.LancamentoExtratoEntity;
import br.com.oxegastei.backend.models.ReceitaFixaEdicaoModel;
import br.com.oxegastei.backend.models.DespesaFixaEdicaoModel;
import br.com.oxegastei.backend.entites.ReceitaMensalEntity;
import br.com.oxegastei.backend.entites.DespesaMensalEntity;
import br.com.oxegastei.backend.entites.NaturezaContaEntity;
import br.com.oxegastei.backend.entites.RegraClassificacaoEntity;
import br.com.oxegastei.backend.enums.AcaoClassificacaoEnum;
import br.com.oxegastei.backend.enums.SituacaoLancamentoExtratoEnum;
import br.com.oxegastei.backend.enums.TipoLancamentoEnum;
import br.com.oxegastei.backend.enums.TipoSituacaoEnum;
import br.com.oxegastei.backend.helper.CatalogoMensagensApi;
import br.com.oxegastei.backend.helper.Contraparte;
import br.com.oxegastei.backend.infra.ServiceException;
import br.com.oxegastei.backend.models.ClassificacaoExtratoModel;
import br.com.oxegastei.backend.models.DespesaMensalEdicaoModel;
import br.com.oxegastei.backend.models.LiquidacaoDespesaModel;
import br.com.oxegastei.backend.models.LiquidacaoReceitaModel;
import br.com.oxegastei.backend.models.PendenciasExtratoModel;
import br.com.oxegastei.backend.models.ReceitaMensalEdicaoModel;
import br.com.oxegastei.backend.models.ResultadoClassificacaoModel;
import io.quarkus.panache.common.Sort;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
public class PendenciaExtratoService {

    static final int MAXIMO_POR_VEZ = 200;

    @Inject
    DespesaService despesas;

    @Inject
    ReceitaService receitas;

    @Inject
    FormaLancamentoService formas;

    @Inject
    RegraClassificacaoService regras;

    @Inject
    ConciliacaoService conciliacoes;

    @Inject
    TransferenciaService transferencias;

    public PendenciasExtratoModel listar(String idContaCorrente, String idUsuario) {
        var pendentes = LancamentoExtratoEntity.<LancamentoExtratoEntity>list("idUsuario = ?1 and situacao = ?2",
                Sort.descending("data"), idUsuario, SituacaoLancamentoExtratoEnum.PENDENTE.name()).stream()
                .filter(item -> idContaCorrente == null || idContaCorrente.equals(item.idContaCorrente))
                .toList();

        var comCandidato = conciliacoes.listar(idContaCorrente, idUsuario).itens.stream()
                .map(sugerido -> sugerido.idLancamento).collect(java.util.stream.Collectors.toSet());

        var comPar = new java.util.HashSet<String>();
        transferencias.listar(idUsuario).pares.forEach(par -> {
            comPar.add(par.saida.idLancamento);
            comPar.add(par.entrada.idLancamento);
        });

        Map<String, PendenciasExtratoModel.Grupo> grupos = new LinkedHashMap<>();
        for (LancamentoExtratoEntity item : pendentes) {
            Contraparte contraparte = Contraparte.de(item.nome, item.descricao);
            TipoLancamentoEnum tipo = tipo(item);
            String chave = contraparte.generica() ? item.id.toHexString() : tipo.name() + "|" + contraparte.chave();
            var grupo = grupos.computeIfAbsent(chave, ignorada -> novoGrupo(contraparte, tipo, idUsuario));
            grupo.quantidade++;
            grupo.valorTotal = grupo.valorTotal.add(item.valor.abs());
            var lancamento = converter(item);
            lancamento.possuiConciliacao = comCandidato.contains(lancamento.idLancamento);
            lancamento.possuiTransferencia = comPar.contains(lancamento.idLancamento);
            grupo.lancamentos.add(lancamento);
        }

        var model = new PendenciasExtratoModel();
        model.quantidadeLancamentos = pendentes.size();
        model.grupos = grupos.values().stream()
                .sorted(Comparator.<PendenciasExtratoModel.Grupo>comparingInt(grupo -> grupo.quantidade).reversed())
                .toList();
        return model;
    }

    /** Tudo é conferido antes de alterar qualquer lançamento. */
    public ResultadoClassificacaoModel classificar(ClassificacaoExtratoModel pedido, String idUsuario)
            throws ServiceException {
        AcaoClassificacaoEnum acao = acao(pedido);
        List<LancamentoExtratoEntity> itens = obterPendentes(pedido.idsLancamentos, idUsuario);
        if (acao == AcaoClassificacaoEnum.CLASSIFICAR) {
            TipoLancamentoEnum tipo = tipo(itens.get(0));
            if (itens.stream().anyMatch(item -> tipo(item) != tipo)) {
                throw new ServiceException(CatalogoMensagensApi.ERR_0132);
            }
            validarNatureza(pedido.idNaturezaConta, tipo, idUsuario);
            formas.validar(pedido.idFormaLancamento, idUsuario, tipo.getCodigo());
        }
        boolean recorrente = Boolean.TRUE.equals(pedido.recorrente);
        if (recorrente && (acao != AcaoClassificacaoEnum.CLASSIFICAR
                || itens.stream().map(item -> YearMonth.from(item.data)).distinct().count() != itens.size())) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0137);
        }

        var resultado = new ResultadoClassificacaoModel();
        for (LancamentoExtratoEntity item : itens) {
            aplicar(item, acao, pedido, idUsuario);
            resultado.quantidadeProcessada++;
        }
        String idFixa = recorrente ? criarFixa(itens, pedido, idUsuario) : null;
        if (pedido.lembrar == null || pedido.lembrar) {
            boolean classificar = acao == AcaoClassificacaoEnum.CLASSIFICAR;
            itens.forEach(item -> regras.guardar(item, acao, classificar ? pedido.idNaturezaConta : null,
                    classificar ? pedido.idFormaLancamento : null, idFixa, idUsuario));
        }
        return resultado;
    }

    private void aplicar(LancamentoExtratoEntity item, AcaoClassificacaoEnum acao, ClassificacaoExtratoModel pedido,
            String idUsuario) throws ServiceException {
        SituacaoLancamentoExtratoEnum destino = switch (acao) {
            case CLASSIFICAR -> SituacaoLancamentoExtratoEnum.CONCILIADO;
            case MOVIMENTACAO -> SituacaoLancamentoExtratoEnum.MOVIMENTACAO;
            case IGNORAR -> SituacaoLancamentoExtratoEnum.IGNORADO;
        };
        // Reserva o lançamento antes de criar a despesa ou receita: dois envios simultâneos não a duplicam.
        if (!mudarSituacao(item, SituacaoLancamentoExtratoEnum.PENDENTE, destino)) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0131);
        }
        if (acao != AcaoClassificacaoEnum.CLASSIFICAR) {
            return;
        }
        try {
            lancar(item, pedido, idUsuario);
        } catch (ServiceException | RuntimeException erro) {
            mudarSituacao(item, destino, SituacaoLancamentoExtratoEnum.PENDENTE);
            throw erro;
        }
    }

    private void lancar(LancamentoExtratoEntity item, ClassificacaoExtratoModel pedido, String idUsuario)
            throws ServiceException {
        String descricao = descricao(item, pedido);
        double valor = item.valor.abs().doubleValue();
        var vinculos = new ArrayList<org.bson.conversions.Bson>();
        vinculos.add(Updates.set("idNaturezaConta", pedido.idNaturezaConta));

        if (tipo(item) == TipoLancamentoEnum.Despesa) {
            var nova = new DespesaMensalEdicaoModel();
            nova.descricaoDespesa = descricao;
            nova.valorDespesa = valor;
            nova.dataVencimentoDespesa = item.data.toString();
            nova.idNaturezaContaDespesa = pedido.idNaturezaConta;
            nova.idFormaLancamento = pedido.idFormaLancamento;
            nova.codigoVinculoFormaLiquidacao = item.idContaCorrente;
            String id = despesas.registrarDespesaMensal(nova, idUsuario).get(0).idDespesaMensal;
            var liquidacao = new LiquidacaoDespesaModel();
            liquidacao.idFormaLancamento = pedido.idFormaLancamento;
            liquidacao.codigoVinculoFormaLiquidacao = item.idContaCorrente;
            liquidacao.dataLiquidacao = item.data.toString();
            despesas.liquidarDespesaMensal(id, liquidacao, idUsuario);
            vinculos.add(Updates.set("idDespesaMensal", id));
            DespesaMensalEntity paga = DespesaMensalEntity.findById(oid(id));
            vinculos.add(Updates.set("versaoLiquidacao", paga.versaoLiquidacao));
        } else {
            var nova = new ReceitaMensalEdicaoModel();
            nova.textoDescricaoReceita = descricao;
            nova.valorReceita = valor;
            nova.dataRecebimentoReceita = item.data.toString();
            nova.idNaturezaContaReceita = pedido.idNaturezaConta;
            nova.idFormaLancamento = pedido.idFormaLancamento;
            String id = receitas.registrarReceitaMensal(nova, idUsuario).idReceitaMensal;
            var liquidacao = new LiquidacaoReceitaModel();
            liquidacao.idFormaLancamento = pedido.idFormaLancamento;
            liquidacao.dataLiquidacao = item.data.toString();
            receitas.liquidarReceitaMensal(id, liquidacao, idUsuario);
            vinculos.add(Updates.set("idReceitaMensal", id));
            ReceitaMensalEntity recebida = ReceitaMensalEntity.findById(oid(id));
            vinculos.add(Updates.set("versaoLiquidacao", recebida.versaoLiquidacao));
        }
        vinculos.add(Updates.set("registroCriado", true));
        LancamentoExtratoEntity.mongoCollection().updateOne(Filters.eq("_id", item.id), Updates.combine(vinculos));
    }

    private static String descricao(LancamentoExtratoEntity item, ClassificacaoExtratoModel pedido) {
        if (pedido.descricao != null && !pedido.descricao.isBlank()) {
            return pedido.descricao.strip();
        }
        String nome = Contraparte.de(item.nome, item.descricao).nome();
        return nome.isEmpty() ? "Lançamento do extrato" : nome;
    }

    /** Dia e valor vêm do lançamento mais recente. */
    private String criarFixa(List<LancamentoExtratoEntity> itens, ClassificacaoExtratoModel pedido, String idUsuario)
            throws ServiceException {
        LancamentoExtratoEntity recente = itens.stream().max(Comparator.comparing(item -> item.data)).orElseThrow();
        List<LancamentoExtratoEntity> conciliados = itens.stream()
                .map(item -> LancamentoExtratoEntity.<LancamentoExtratoEntity>findById(item.id)).toList();
        if (tipo(recente) == TipoLancamentoEnum.Despesa) {
            var fixa = new DespesaFixaEdicaoModel();
            fixa.descricaoDespesaFixa = descricao(recente, pedido);
            fixa.diaVencimentoDespesaFixa = recente.data.getDayOfMonth();
            fixa.valorDespesaFixa = recente.valor.abs().doubleValue();
            fixa.idNaturezaContaDespesaFixa = pedido.idNaturezaConta;
            fixa.idFormaLancamento = pedido.idFormaLancamento;
            return despesas.registrarDespesaFixa(fixa, idUsuario, id -> conciliados.forEach(item -> {
                DespesaMensalEntity.mongoCollection().updateOne(Filters.eq("_id", oid(item.idDespesaMensal)),
                        Updates.set("idDespesaFixa", id));
                guardarFixa(item, id);
            })).idDespesaFixa;
        }
        var fixa = new ReceitaFixaEdicaoModel();
        fixa.descricaoReceitaFixa = descricao(recente, pedido);
        fixa.diaRecebimentoReceitaFixa = recente.data.getDayOfMonth();
        fixa.valorReceitaFixa = recente.valor.abs().doubleValue();
        fixa.idNaturezaContaReceitaFixa = pedido.idNaturezaConta;
        return receitas.registrarReceitaFixa(fixa, idUsuario, id -> conciliados.forEach(item -> {
            ReceitaMensalEntity.mongoCollection().updateOne(Filters.eq("_id", oid(item.idReceitaMensal)),
                    Updates.set("idReceitaFixa", id));
            guardarFixa(item, id);
        })).idReceitaFixa;
    }

    private static void guardarFixa(LancamentoExtratoEntity item, String idFixa) {
        LancamentoExtratoEntity.mongoCollection().updateOne(Filters.eq("_id", item.id),
                Updates.set("idFixaCriada", idFixa));
    }

    static boolean mudarSituacao(LancamentoExtratoEntity item, SituacaoLancamentoExtratoEnum de,
            SituacaoLancamentoExtratoEnum para) {
        return LancamentoExtratoEntity.mongoCollection().updateOne(
                Filters.and(Filters.eq("_id", item.id), Filters.eq("situacao", de.name())),
                Updates.set("situacao", para.name())).getModifiedCount() == 1;
    }

    private AcaoClassificacaoEnum acao(ClassificacaoExtratoModel pedido) throws ServiceException {
        try {
            return AcaoClassificacaoEnum.valueOf(pedido.acao);
        } catch (IllegalArgumentException | NullPointerException erro) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0130);
        }
    }

    private List<LancamentoExtratoEntity> obterPendentes(List<String> ids, String idUsuario) throws ServiceException {
        if (ids == null || ids.isEmpty() || ids.size() > MAXIMO_POR_VEZ) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0129);
        }
        var itens = new ArrayList<LancamentoExtratoEntity>();
        for (String id : new LinkedHashSet<>(ids)) {
            LancamentoExtratoEntity item = LancamentoExtratoEntity
                    .find("{ '_id': ?1, 'idUsuario': ?2 }", oid(id), idUsuario).firstResult();
            if (item == null || item.situacao != SituacaoLancamentoExtratoEnum.PENDENTE) {
                throw new ServiceException(CatalogoMensagensApi.ERR_0131);
            }
            itens.add(item);
        }
        return itens;
    }

    private void validarNatureza(String id, TipoLancamentoEnum tipo, String idUsuario) throws ServiceException {
        NaturezaContaEntity natureza = NaturezaContaEntity
                .find("{ '_id': ?1, 'idUsuario': ?2 }", oid(id), idUsuario).firstResult();
        if (natureza == null) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0053, id);
        }
        if (natureza.codigoTipoSituacaoNaturezaConta == TipoSituacaoEnum.Inativo.getCodigo()) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0054, id);
        }
        if (natureza.codigoTipoLancamentoConta != tipo.getCodigo()) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0133);
        }
    }

    static TipoLancamentoEnum tipo(LancamentoExtratoEntity item) {
        return item.valor.signum() < 0 ? TipoLancamentoEnum.Despesa : TipoLancamentoEnum.Receita;
    }

    private PendenciasExtratoModel.Grupo novoGrupo(Contraparte contraparte, TipoLancamentoEnum tipo, String idUsuario) {
        var grupo = new PendenciasExtratoModel.Grupo();
        grupo.nome = contraparte.nome();
        grupo.tipo = tipo.name().toUpperCase();
        grupo.valorTotal = BigDecimal.ZERO.setScale(2);
        grupo.lancamentos = new ArrayList<>();
        RegraClassificacaoEntity regra = regras.obter(tipo, contraparte, idUsuario);
        if (regra != null) {
            grupo.sugestao = new PendenciasExtratoModel.Sugestao();
            grupo.sugestao.acao = regra.acao.name();
            grupo.sugestao.idNaturezaConta = regra.idNaturezaConta;
            grupo.sugestao.idFormaLancamento = regra.idFormaLancamento;
        }
        return grupo;
    }

    static PendenciasExtratoModel.Lancamento converter(LancamentoExtratoEntity item) {
        var model = new PendenciasExtratoModel.Lancamento();
        model.idLancamento = item.id.toHexString();
        model.idContaCorrente = item.idContaCorrente;
        model.data = item.data.toString();
        model.valor = item.valor;
        model.descricao = item.descricao != null ? item.descricao : item.nome;
        return model;
    }
}
