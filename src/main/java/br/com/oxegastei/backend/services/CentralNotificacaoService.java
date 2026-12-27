package br.com.oxegastei.backend.services;

import static br.com.oxegastei.backend.helper.Identificadores.oid;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import org.bson.conversions.Bson;
import org.bson.types.ObjectId;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Sorts;
import com.mongodb.client.model.Updates;

import br.com.oxegastei.backend.entites.DespesaMensalEntity;
import br.com.oxegastei.backend.entites.NotificacaoEntity;
import br.com.oxegastei.backend.entites.OrigemNotificacaoEntity;
import br.com.oxegastei.backend.entites.PreferenciaAlertaEntity;
import br.com.oxegastei.backend.entites.PreferenciaNotificacaoEntity;
import br.com.oxegastei.backend.entites.ReceitaMensalEntity;
import br.com.oxegastei.backend.enums.SituacaoNotificacaoEnum;
import br.com.oxegastei.backend.helper.CatalogoMensagensApi;
import br.com.oxegastei.backend.infra.ServiceException;
import br.com.oxegastei.backend.models.LancamentoNotificacaoModel;
import br.com.oxegastei.backend.models.NotificacaoDetalheModel;
import br.com.oxegastei.backend.models.NotificacaoModel;
import br.com.oxegastei.backend.models.NotificacoesExibidasModel;
import br.com.oxegastei.backend.models.NotificacoesPendentesModel;
import br.com.oxegastei.backend.models.PaginaNotificacoesModel;
import br.com.oxegastei.backend.models.PreferenciaAlertaModel;
import br.com.oxegastei.backend.models.PreferenciaNotificacaoEdicaoModel;
import br.com.oxegastei.backend.models.PreferenciaNotificacaoModel;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/** Consulta e interação do usuário com as próprias notificações. */
@ApplicationScoped
public class CentralNotificacaoService {

    private static final int LIMITE_PENDENTES = 20;
    private static final int LIMITE_EXIBIDAS = 100;
    private static final DateTimeFormatter FORMATO_DATA_HORA = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    @Inject
    PreferenciaNotificacaoService preferenciaService;

    @ConfigProperty(name = "oxegastei.processamento.fuso", defaultValue = "America/Sao_Paulo")
    String fusoHorario;

    public NotificacoesPendentesModel listarPendentes(String idUsuario) {
        Bson vigentes = Filters.and(doUsuario(idUsuario),
                Filters.eq("situacao", SituacaoNotificacaoEnum.ATIVA.name()),
                Filters.or(Filters.eq("dataHoraExpiracao", null), Filters.gt("dataHoraExpiracao", agora())));
        Bson naoExibidas = Filters.and(vigentes, Filters.eq("dataHoraExibicao", null));

        var pendentes = new NotificacoesPendentesModel();
        pendentes.totalNaoLidas = colecao().countDocuments(Filters.and(vigentes, Filters.eq("dataHoraLeitura", null)));
        pendentes.totalPendentes = colecao().countDocuments(naoExibidas);
        pendentes.notificacoes = new ArrayList<>();
        // A ordem decrescente coloca VENCIMENTO antes das demais categorias.
        colecao().find(naoExibidas)
                .sort(Sorts.orderBy(Sorts.descending("categoria"), Sorts.ascending("dadosVencimento.dataVencimento", "_id")))
                .limit(LIMITE_PENDENTES)
                .forEach(item -> pendentes.notificacoes.add(preencher(new NotificacaoModel(), item)));
        return pendentes;
    }

    public PaginaNotificacoesModel listar(String idUsuario, String paginaInformada, String limiteInformado)
            throws ServiceException {
        int pagina;
        int limite;
        try {
            pagina = Integer.parseInt(paginaInformada);
            limite = Integer.parseInt(limiteInformado);
        } catch (NumberFormatException erro) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0106);
        }
        if (pagina < 0 || limite < 1 || limite > 100 || pagina > Integer.MAX_VALUE / limite) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0106);
        }

        // Busca um item além do limite para saber se há próxima página, sem alterar o deslocamento.
        List<NotificacaoEntity> registros = colecao().find(doUsuario(idUsuario))
                .sort(Sorts.descending("dataHoraCriacao", "_id"))
                .skip(pagina * limite).limit(limite + 1).into(new ArrayList<>());
        var resultado = new PaginaNotificacoesModel();
        resultado.pagina = pagina;
        resultado.limite = limite;
        resultado.temProximaPagina = registros.size() > limite;
        resultado.notificacoes = registros.stream().limit(limite)
                .map(item -> preencher(new NotificacaoModel(), item)).toList();
        return resultado;
    }

    public NotificacaoDetalheModel obter(String id, String idUsuario) throws ServiceException {
        NotificacaoEntity notificacao = colecao().find(Filters.and(porId(id), doUsuario(idUsuario))).first();
        if (notificacao == null) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0109, id);
        }
        var detalhe = preencher(new NotificacaoDetalheModel(), notificacao);
        detalhe.lancamento = buscarLancamento(notificacao.origem, idUsuario);
        return detalhe;
    }

    /** Ignora IDs de outros usuários e preserva o primeiro horário de exibição. */
    public void marcarExibidas(NotificacoesExibidasModel model, String idUsuario) throws ServiceException {
        if (model == null || model.idsNotificacoes == null || model.idsNotificacoes.isEmpty()
                || model.idsNotificacoes.size() > LIMITE_EXIBIDAS) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0110);
        }
        List<ObjectId> ids = new ArrayList<>();
        for (String id : model.idsNotificacoes) {
            ids.add(converterId(id));
        }
        colecao().updateMany(
                Filters.and(Filters.in("_id", ids), doUsuario(idUsuario), Filters.eq("dataHoraExibicao", null)),
                Updates.set("dataHoraExibicao", agora()));
    }

    public void marcarLida(String id, String idUsuario) throws ServiceException {
        Bson filtro = Filters.and(porId(id), doUsuario(idUsuario));
        if (colecao().countDocuments(filtro) == 0) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0109, id);
        }
        marcarLidas(filtro);
    }

    public void marcarTodasLidas(String idUsuario) {
        marcarLidas(doUsuario(idUsuario));
    }

    public PreferenciaNotificacaoModel obterPreferencias(String idUsuario) {
        return converter(preferenciaService.obter(idUsuario));
    }

    public PreferenciaNotificacaoModel alterarPreferencias(PreferenciaNotificacaoEdicaoModel model, String idUsuario)
            throws ServiceException {
        if (model == null || (model.despesa == null && model.receita == null)) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0111);
        }
        return converter(preferenciaService.alterar(idUsuario, converter(model.despesa), converter(model.receita)));
    }

    /** Quem leu também já viu: sem isso, a notificação lida na central ainda apareceria como aviso. */
    private void marcarLidas(Bson filtro) {
        LocalDateTime agora = agora();
        colecao().updateMany(Filters.and(filtro, Filters.eq("dataHoraExibicao", null)),
                Updates.set("dataHoraExibicao", agora));
        colecao().updateMany(Filters.and(filtro, Filters.eq("dataHoraLeitura", null)),
                Updates.set("dataHoraLeitura", agora));
    }

    private LancamentoNotificacaoModel buscarLancamento(OrigemNotificacaoEntity origem, String idUsuario) {
        if (origem == null) {
            return null;
        }
        Bson filtro = Filters.and(Filters.eq("_id", oid(origem.idOrigem)), doUsuario(idUsuario));
        var lancamento = new LancamentoNotificacaoModel();
        lancamento.idLancamento = origem.idOrigem;
        switch (origem.tipo) {
            case DESPESA_MENSAL -> {
                DespesaMensalEntity despesa = DespesaMensalEntity.<DespesaMensalEntity>mongoCollection()
                        .find(filtro).first();
                if (despesa == null) {
                    return null;
                }
                lancamento.descricao = despesa.descricaoDespesa;
                lancamento.dataVencimento = despesa.dataVencimentoDespesa.toLocalDate().toString();
                lancamento.valor = despesa.valorDespesa;
                lancamento.liquidado = despesa.hasDespesaLiquidada;
            }
            case RECEITA_MENSAL -> {
                ReceitaMensalEntity receita = ReceitaMensalEntity.<ReceitaMensalEntity>mongoCollection()
                        .find(filtro).first();
                if (receita == null) {
                    return null;
                }
                lancamento.descricao = receita.textoDescricaoReceita;
                lancamento.dataVencimento = receita.dataRecebimentoReceita.toLocalDate().toString();
                lancamento.valor = receita.valorReceita;
                lancamento.liquidado = receita.isReceitaLiquidada;
            }
        }
        return lancamento;
    }

    private <T extends NotificacaoModel> T preencher(T model, NotificacaoEntity entidade) {
        model.idNotificacao = entidade.id.toHexString();
        model.categoria = entidade.categoria.name();
        model.titulo = entidade.titulo;
        model.mensagem = entidade.mensagem;
        model.destino = entidade.destino;
        model.situacao = entidade.situacao.name();
        if (entidade.origem != null) {
            model.tipoOrigem = entidade.origem.tipo.name();
            model.idOrigem = entidade.origem.idOrigem;
        }
        if (entidade.dadosVencimento != null) {
            model.tipoAlerta = entidade.dadosVencimento.tipoAlerta.name();
            model.dataVencimento = entidade.dadosVencimento.dataVencimento.toString();
            model.valor = entidade.dadosVencimento.valor;
        }
        model.dataHoraCriacao = entidade.dataHoraCriacao.format(FORMATO_DATA_HORA);
        model.zonaHoraria = entidade.zonaHoraria;
        model.lida = entidade.dataHoraLeitura != null;
        return model;
    }

    private PreferenciaNotificacaoModel converter(PreferenciaNotificacaoEntity entidade) {
        var model = new PreferenciaNotificacaoModel();
        model.despesa = converter(entidade.despesa);
        model.receita = converter(entidade.receita);
        model.opcoesDiasAntecedencia = IntStream
                .rangeClosed(1, PreferenciaNotificacaoService.DIAS_ANTECEDENCIA_MAXIMO).boxed().toList();
        model.opcoesHoraAviso = IntStream.rangeClosed(PreferenciaNotificacaoService.HORA_AVISO_PADRAO,
                PreferenciaNotificacaoService.HORA_AVISO_MAXIMA).boxed().toList();
        return model;
    }

    private PreferenciaAlertaModel converter(PreferenciaAlertaEntity entidade) {
        var model = new PreferenciaAlertaModel();
        model.diasAntecedencia = entidade.diasAntecedencia;
        model.horaAviso = entidade.horaAviso;
        return model;
    }

    private PreferenciaAlertaEntity converter(PreferenciaAlertaModel model) {
        return model == null ? null : new PreferenciaAlertaEntity(model.diasAntecedencia, model.horaAviso);
    }

    private MongoCollection<NotificacaoEntity> colecao() {
        return NotificacaoEntity.mongoCollection();
    }

    private Bson doUsuario(String idUsuario) {
        return Filters.eq("idUsuario", idUsuario);
    }

    private Bson porId(String id) throws ServiceException {
        return Filters.eq("_id", converterId(id));
    }

    private ObjectId converterId(String id) throws ServiceException {
        if (id == null || !ObjectId.isValid(id)) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0109, id);
        }
        return new ObjectId(id);
    }

    private LocalDateTime agora() {
        return LocalDateTime.now(ZoneId.of(fusoHorario));
    }
}
