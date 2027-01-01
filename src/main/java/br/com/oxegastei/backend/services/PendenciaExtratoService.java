package br.com.oxegastei.backend.services;

import static br.com.oxegastei.backend.helper.Identificadores.oid;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;

import br.com.oxegastei.backend.entites.LancamentoExtratoEntity;
import br.com.oxegastei.backend.entites.NaturezaContaEntity;
import br.com.oxegastei.backend.entites.RegraClassificacaoEntity;
import br.com.oxegastei.backend.enums.AcaoClassificacaoEnum;
import br.com.oxegastei.backend.enums.SituacaoLancamentoExtratoEnum;
import br.com.oxegastei.backend.enums.TipoLancamentoEnum;
import br.com.oxegastei.backend.enums.TipoSituacaoEnum;
import br.com.oxegastei.backend.helper.CatalogoMensagensApi;
import br.com.oxegastei.backend.helper.Contraparte;
import br.com.oxegastei.backend.helper.Identificadores;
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

    public PendenciasExtratoModel listar(String idContaCorrente, String idUsuario) {
        var pendentes = LancamentoExtratoEntity.<LancamentoExtratoEntity>list("idUsuario = ?1 and situacao = ?2",
                Sort.descending("data"), idUsuario, SituacaoLancamentoExtratoEnum.PENDENTE.name()).stream()
                .filter(item -> idContaCorrente == null || idContaCorrente.equals(item.idContaCorrente))
                .toList();

        Map<String, PendenciasExtratoModel.Grupo> grupos = new LinkedHashMap<>();
        for (LancamentoExtratoEntity item : pendentes) {
            Contraparte contraparte = Contraparte.de(item.nome, item.descricao);
            TipoLancamentoEnum tipo = tipo(item);
            String chave = contraparte.generica() ? item.id.toHexString() : chave(tipo, contraparte);
            var grupo = grupos.computeIfAbsent(chave, ignorada -> novoGrupo(contraparte, tipo, idUsuario));
            grupo.quantidade++;
            grupo.valorTotal = grupo.valorTotal.add(item.valor.abs());
            grupo.lancamentos.add(converter(item));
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

        var resultado = new ResultadoClassificacaoModel();
        for (LancamentoExtratoEntity item : itens) {
            aplicar(item, acao, pedido, idUsuario);
            resultado.quantidadeProcessada++;
        }
        if (pedido.lembrar == null || pedido.lembrar) {
            itens.forEach(item -> lembrar(item, acao, pedido, idUsuario));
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
        String descricao = pedido.descricao != null && !pedido.descricao.isBlank() ? pedido.descricao.strip()
                : Contraparte.de(item.nome, item.descricao).nome();
        if (descricao.isEmpty()) {
            descricao = "Lançamento do extrato";
        }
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
        }
        LancamentoExtratoEntity.mongoCollection().updateOne(Filters.eq("_id", item.id), Updates.combine(vinculos));
    }

    private static boolean mudarSituacao(LancamentoExtratoEntity item, SituacaoLancamentoExtratoEnum de,
            SituacaoLancamentoExtratoEnum para) {
        return LancamentoExtratoEntity.mongoCollection().updateOne(
                Filters.and(Filters.eq("_id", item.id), Filters.eq("situacao", de.name())),
                Updates.set("situacao", para.name())).getModifiedCount() == 1;
    }

    private void lembrar(LancamentoExtratoEntity item, AcaoClassificacaoEnum acao, ClassificacaoExtratoModel pedido,
            String idUsuario) {
        Contraparte contraparte = Contraparte.de(item.nome, item.descricao);
        if (contraparte.generica()) {
            return;
        }
        var regra = new RegraClassificacaoEntity();
        regra.chave = chave(tipo(item), contraparte);
        regra.id = Identificadores.deterministico("regra", idUsuario, regra.chave);
        regra.idUsuario = idUsuario;
        regra.acao = acao;
        if (acao == AcaoClassificacaoEnum.CLASSIFICAR) {
            regra.idNaturezaConta = pedido.idNaturezaConta;
            regra.idFormaLancamento = pedido.idFormaLancamento;
        }
        regra.dataHoraAtualizacao = LocalDateTime.now();
        regra.persistOrUpdate();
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

    private static TipoLancamentoEnum tipo(LancamentoExtratoEntity item) {
        return item.valor.signum() < 0 ? TipoLancamentoEnum.Despesa : TipoLancamentoEnum.Receita;
    }

    private static String chave(TipoLancamentoEnum tipo, Contraparte contraparte) {
        return tipo.name() + "|" + contraparte.chave();
    }

    private PendenciasExtratoModel.Grupo novoGrupo(Contraparte contraparte, TipoLancamentoEnum tipo, String idUsuario) {
        var grupo = new PendenciasExtratoModel.Grupo();
        grupo.nome = contraparte.nome();
        grupo.tipo = tipo.name().toUpperCase();
        grupo.valorTotal = BigDecimal.ZERO.setScale(2);
        grupo.lancamentos = new ArrayList<>();
        if (!contraparte.generica()) {
            RegraClassificacaoEntity regra = RegraClassificacaoEntity.findById(
                    Identificadores.deterministico("regra", idUsuario, chave(tipo, contraparte)));
            if (regra != null) {
                grupo.sugestao = new PendenciasExtratoModel.Sugestao();
                grupo.sugestao.acao = regra.acao.name();
                grupo.sugestao.idNaturezaConta = regra.idNaturezaConta;
                grupo.sugestao.idFormaLancamento = regra.idFormaLancamento;
            }
        }
        return grupo;
    }

    private static PendenciasExtratoModel.Lancamento converter(LancamentoExtratoEntity item) {
        var model = new PendenciasExtratoModel.Lancamento();
        model.idLancamento = item.id.toHexString();
        model.idContaCorrente = item.idContaCorrente;
        model.data = item.data.toString();
        model.valor = item.valor;
        model.descricao = item.descricao != null ? item.descricao : item.nome;
        return model;
    }
}
