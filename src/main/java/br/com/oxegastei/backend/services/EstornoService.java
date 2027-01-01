package br.com.oxegastei.backend.services;

import static br.com.oxegastei.backend.helper.Identificadores.oid;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.Decimal128;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import br.com.oxegastei.backend.enums.TipoOrigemNotificacaoEnum;
import br.com.oxegastei.backend.infra.ServiceException;
import br.com.oxegastei.backend.helper.CatalogoMensagensApi;
import br.com.oxegastei.backend.helper.DataLiquidacaoHelper;
import br.com.oxegastei.backend.models.HistoricoEstornoModel;

@ApplicationScoped
public class EstornoService {
    @Inject MongoClient mongo;
    @Inject NotificacaoService notificacoes;
    @Inject RelogioLiquidacao relogio;
    @ConfigProperty(name = "quarkus.mongodb.database") String banco;
    private MongoCollection<Document> colecao(boolean despesa) { return mongo.getDatabase(banco).getCollection(despesa ? "tb_despesa_mensal" : "tb_receita_mensal"); }
    private String estado(boolean despesa) { return despesa ? "hasDespesaLiquidada" : "isReceitaLiquidada"; }
    private Bson dono(String id, String usuario) { return Filters.and(Filters.eq("_id", oid(id)), Filters.eq("idUsuario", usuario)); }

    public void liquidarDespesa(String id, String usuario, String forma, String vinculo, java.math.BigDecimal desconto, java.math.BigDecimal juros, java.math.BigDecimal valorOriginal, LocalDate dataLiquidacao) throws ServiceException {
        var agora = relogio.agora();
        var alteracoes = Updates.combine(Updates.set("hasDespesaLiquidada", true), Updates.set("versaoLiquidacao", new org.bson.types.ObjectId().toHexString()), Updates.set("dataHoraLiquidacaoDespesa", Date.from(agora)),
            Updates.set("dataLiquidacao", dataEfetiva(dataLiquidacao, agora)),
            Updates.set("idFormaLancamento", forma), Updates.set("codigoVinculoFormaLiquidacao", vinculo),
            Updates.set("valorDescontoLiquidacaoDespesa", new Decimal128(desconto)), Updates.set("valorMultaJurosLiquidacaoDespesa", new Decimal128(juros)),
            Updates.set("valorTotalLiquidacaoDespesa", new Decimal128(valorOriginal.subtract(desconto).add(juros))));
        var filtro = Filters.and(dono(id, usuario), Filters.ne("hasDespesaLiquidada", true), Filters.eq("valorDespesa", new Decimal128(valorOriginal)));
        if (colecao(true).updateOne(filtro, alteracoes).getModifiedCount() != 1) throw new ServiceException(CatalogoMensagensApi.ERR_0057);
        notificacoes.encerrarDaOrigem(TipoOrigemNotificacaoEnum.DESPESA_MENSAL, id);
    }
    public void liquidarReceita(String id, String usuario, String forma, java.math.BigDecimal total, LocalDate dataLiquidacao) throws ServiceException {
        var agora = relogio.agora();
        var filtro = Filters.and(dono(id, usuario), Filters.ne("isReceitaLiquidada", true));
        var alteracoes = Updates.combine(Updates.set("isReceitaLiquidada", true), Updates.set("versaoLiquidacao", new org.bson.types.ObjectId().toHexString()), Updates.set("dataHoraLiquidacaoReceita", Date.from(agora)),
            Updates.set("dataLiquidacao", dataEfetiva(dataLiquidacao, agora)),
            Updates.set("idFormaLancamento", forma), Updates.set("valorTotalLiquidacaoReceita", new Decimal128(total)));
        if (colecao(false).updateOne(filtro, alteracoes).getModifiedCount() != 1) throw new ServiceException(CatalogoMensagensApi.ERR_0057);
        notificacoes.encerrarDaOrigem(TipoOrigemNotificacaoEnum.RECEITA_MENSAL, id);
    }

    private Bson historicoIgual(java.util.List<?> historico) {
        if (historico == null || historico.isEmpty()) return Filters.or(Filters.exists("historicoEstornos", false), Filters.eq("historicoEstornos", null), Filters.size("historicoEstornos", 0));
        return Filters.size("historicoEstornos", historico.size());
    }
    public void atualizarDespesa(br.com.oxegastei.backend.entites.DespesaMensalEntity entidade) throws ServiceException {
        Bson filtro = Filters.and(dono(entidade.id.toHexString(), entidade.idUsuario), Filters.ne("hasDespesaLiquidada", true), historicoIgual(entidade.historicoEstornos));
        if (br.com.oxegastei.backend.entites.DespesaMensalEntity.<br.com.oxegastei.backend.entites.DespesaMensalEntity>mongoCollection().replaceOne(filtro, entidade).getMatchedCount() != 1)
            throw new ServiceException(CatalogoMensagensApi.ERR_0058);
        notificacoes.encerrarDeOutroVencimento(TipoOrigemNotificacaoEnum.DESPESA_MENSAL, entidade.id.toHexString(), entidade.dataVencimentoDespesa.toLocalDate());
    }
    public void atualizarReceita(br.com.oxegastei.backend.entites.ReceitaMensalEntity entidade) throws ServiceException {
        Bson filtro = Filters.and(dono(entidade.id.toHexString(), entidade.idUsuario), Filters.ne("isReceitaLiquidada", true), historicoIgual(entidade.historicoEstornos));
        if (br.com.oxegastei.backend.entites.ReceitaMensalEntity.<br.com.oxegastei.backend.entites.ReceitaMensalEntity>mongoCollection().replaceOne(filtro, entidade).getMatchedCount() != 1)
            throw new ServiceException(CatalogoMensagensApi.ERR_0058);
        notificacoes.encerrarDeOutroVencimento(TipoOrigemNotificacaoEnum.RECEITA_MENSAL, entidade.id.toHexString(), entidade.dataRecebimentoReceita.toLocalDate());
    }
    public void excluirPendente(String id, String usuario, boolean despesa) throws ServiceException {
        Bson filtro = Filters.and(dono(id, usuario), Filters.ne(estado(despesa), true), historicoIgual(null));
        if (colecao(despesa).deleteOne(filtro).getDeletedCount() != 1)
            throw new ServiceException(CatalogoMensagensApi.ERR_0059);
        notificacoes.encerrarDaOrigem(despesa ? TipoOrigemNotificacaoEnum.DESPESA_MENSAL : TipoOrigemNotificacaoEnum.RECEITA_MENSAL, id);
    }

    /** Apaga um lançamento criado pela própria operação que está sendo desfeita, apesar do estorno registrado. */
    public void excluirRevertido(String id, String usuario, boolean despesa) throws ServiceException {
        Bson filtro = Filters.and(dono(id, usuario), Filters.ne(estado(despesa), true));
        if (colecao(despesa).deleteOne(filtro).getDeletedCount() != 1)
            throw new ServiceException(CatalogoMensagensApi.ERR_0059);
        notificacoes.encerrarDaOrigem(despesa ? TipoOrigemNotificacaoEnum.DESPESA_MENSAL : TipoOrigemNotificacaoEnum.RECEITA_MENSAL, id);
    }

    public void estornar(String id, String usuario, boolean despesa) throws ServiceException {
        var collection = colecao(despesa);
        Document atual = collection.find(dono(id, usuario)).first();
        if (atual == null) throw new ServiceException(CatalogoMensagensApi.ERR_0060);
        String estado = estado(despesa);
        if (!Boolean.TRUE.equals(atual.getBoolean(estado))) throw new ServiceException(CatalogoMensagensApi.ERR_0061);
        String sufixo = despesa ? "Despesa" : "Receita";
        String data = "dataHoraLiquidacao" + sufixo;
        Document historico = new Document("dataHoraEstorno", new Date())
                .append("dataHoraLiquidacao", atual.get(data))
                .append("dataLiquidacao", atual.get("dataLiquidacao") != null ? atual.get("dataLiquidacao")
                        : gravavel(derivar(atual.get(data), atual.getString("versaoLiquidacao"))))
                .append("idFormaLancamento", atual.get("idFormaLancamento"))
                .append("valorTotalLiquidacao", atual.get("valorTotalLiquidacao" + sufixo));
        if (despesa) historico.append("codigoVinculoFormaLiquidacao", atual.get("codigoVinculoFormaLiquidacao"))
                .append("valorDescontoLiquidacao", atual.get("valorDescontoLiquidacaoDespesa"))
                .append("valorMultaJurosLiquidacao", atual.get("valorMultaJurosLiquidacaoDespesa"));
        List<Bson> alteracoes = new ArrayList<>();
        alteracoes.add(Updates.push("historicoEstornos", historico));
        alteracoes.add(Updates.set(estado, false));
        alteracoes.add(Updates.unset(data));
        alteracoes.add(Updates.unset("dataLiquidacao"));
        alteracoes.add(Updates.unset("valorTotalLiquidacao" + sufixo));
        if (despesa) { alteracoes.add(Updates.unset("valorDescontoLiquidacaoDespesa")); alteracoes.add(Updates.unset("valorMultaJurosLiquidacaoDespesa")); }
        var filtro = Filters.and(dono(id, usuario), Filters.eq(estado, true), Filters.eq(data, atual.get(data)), atual.get("versaoLiquidacao") == null ? Filters.or(Filters.exists("versaoLiquidacao", false), Filters.eq("versaoLiquidacao", null)) : Filters.eq("versaoLiquidacao", atual.get("versaoLiquidacao")));
        if (collection.updateOne(filtro, Updates.combine(alteracoes)).getModifiedCount() != 1)
            throw new ServiceException(CatalogoMensagensApi.ERR_0058);
    }
    public List<HistoricoEstornoModel> historico(String id, String usuario, boolean despesa) throws ServiceException {
        Document atual = colecao(despesa).find(dono(id, usuario)).first();
        if (atual == null) throw new ServiceException(CatalogoMensagensApi.ERR_0060);
        var resultado = new ArrayList<HistoricoEstornoModel>();
        List<Document> lista = atual.getList("historicoEstornos", Document.class);
        if (lista == null) return resultado;
        for (Document item : lista) {
            var h = new HistoricoEstornoModel();
            h.dataHoraEstorno = data(item.get("dataHoraEstorno"));
            h.dataHoraLiquidacao = data(item.get("dataHoraLiquidacao"));
            LocalDate efetiva = item.get("dataLiquidacao") instanceof Date d ? LocalDate.ofInstant(d.toInstant(), ZoneOffset.UTC)
                    : derivar(item.get("dataHoraLiquidacao"), "instante");
            h.dataLiquidacao = efetiva == null ? null : efetiva.toString();
            h.idFormaLancamento = item.getString("idFormaLancamento");
            h.codigoVinculoFormaLiquidacao = item.getString("codigoVinculoFormaLiquidacao");
            h.valorTotalLiquidacao = valor(item.get("valorTotalLiquidacao"));
            h.valorDescontoLiquidacao = valor(item.get("valorDescontoLiquidacao"));
            h.valorMultaJurosLiquidacao = valor(item.get("valorMultaJurosLiquidacao"));
            resultado.add(h);
        }
        return resultado;
    }
    /** Sem data informada, vale o dia do registro no fuso da aplicação. */
    private Date dataEfetiva(LocalDate informada, Instant registro) {
        return gravavel(informada != null ? informada : LocalDate.ofInstant(registro, DataLiquidacaoHelper.fuso()));
    }
    /** Datas civis são gravadas à meia-noite UTC, como o codec de LocalDate as lê. */
    private Date gravavel(LocalDate data) { return data == null ? null : Date.from(data.atStartOfDay().toInstant(ZoneOffset.UTC)); }
    private LocalDate derivar(Object registro, String versao) {
        return registro instanceof Date d ? DataLiquidacaoHelper.derivar(LocalDateTime.ofInstant(d.toInstant(), ZoneOffset.UTC), versao) : null;
    }
    private String data(Object valor) { return valor instanceof Date d ? d.toInstant().toString() : null; }
    private java.math.BigDecimal valor(Object valor) {
        if (valor instanceof Decimal128 d) return d.bigDecimalValue();
        if (valor instanceof Number n) return new java.math.BigDecimal(n.toString());
        if (valor instanceof String s) return new java.math.BigDecimal(s);
        return null;
    }
}
