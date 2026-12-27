package br.com.oxegastei.backend.services;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import org.bson.conversions.Bson;
import org.bson.types.ObjectId;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.mongodb.ErrorCategory;
import com.mongodb.MongoWriteException;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;

import br.com.oxegastei.backend.entites.NotificacaoEntity;
import br.com.oxegastei.backend.enums.SituacaoNotificacaoEnum;
import br.com.oxegastei.backend.enums.TipoOrigemNotificacaoEnum;
import br.com.oxegastei.backend.helper.Identificadores;
import jakarta.enterprise.context.ApplicationScoped;

/** Registro de notificações, independente da regra que as origina. */
@ApplicationScoped
public class NotificacaoService {

    private static final Logger log = LoggerFactory.getLogger(NotificacaoService.class);

    @ConfigProperty(name = "oxegastei.processamento.fuso", defaultValue = "America/Sao_Paulo")
    String fusoHorario;

    /**
     * Registra a notificação uma única vez por usuário e chave.
     *
     * @param chave identifica o evento de forma estável, como origem, tipo de alerta e vencimento
     * @return false quando a notificação já existia
     */
    public boolean registrar(NotificacaoEntity notificacao, String chave) {
        notificacao.id = identificar(notificacao, chave);
        ZoneId zona = ZoneId.of(fusoHorario);
        notificacao.situacao = SituacaoNotificacaoEnum.ATIVA;
        notificacao.dataHoraCriacao = LocalDateTime.now(zona);
        notificacao.zonaHoraria = zona.getId();
        try {
            notificacao.persist();
            return true;
        } catch (MongoWriteException erro) {
            if (erro.getError().getCategory() == ErrorCategory.DUPLICATE_KEY) {
                return false;
            }
            throw erro;
        }
    }

    /**
     * Registra a notificação ou alinha a que já existe: reativa a encerrada, que volta a ser exibida, e atualiza o
     * texto da ativa sem exibi-la de novo.
     *
     * @return true quando a notificação foi criada ou reativada
     */
    public boolean sincronizar(NotificacaoEntity notificacao, String chave) {
        ObjectId id = identificar(notificacao, chave);
        NotificacaoEntity existente = NotificacaoEntity.findById(id);
        if (existente == null) {
            return registrar(notificacao, chave);
        }
        Bson conteudo = Updates.combine(Updates.set("titulo", notificacao.titulo),
                Updates.set("mensagem", notificacao.mensagem),
                Updates.set("dadosVencimento", notificacao.dadosVencimento));
        var colecao = NotificacaoEntity.<NotificacaoEntity>mongoCollection();
        if (existente.situacao == SituacaoNotificacaoEnum.ENCERRADA) {
            return colecao.updateOne(
                    Filters.and(Filters.eq("_id", id),
                            Filters.eq("situacao", SituacaoNotificacaoEnum.ENCERRADA.name())),
                    Updates.combine(conteudo, Updates.set("situacao", SituacaoNotificacaoEnum.ATIVA.name()),
                            Updates.unset("dataHoraExibicao"), Updates.unset("dataHoraLeitura")))
                    .getModifiedCount() == 1;
        }
        if (!notificacao.mensagem.equals(existente.mensagem)) {
            colecao.updateOne(Filters.eq("_id", id), conteudo);
        }
        return false;
    }

    public void encerrar(List<ObjectId> ids) {
        if (!ids.isEmpty()) {
            encerrar(Filters.in("_id", ids));
        }
    }

    /** Encerra os alertas de um lançamento liquidado ou excluído. */
    public void encerrarDaOrigem(TipoOrigemNotificacaoEnum tipo, String idOrigem) {
        encerrarSemInterromper(tipo, idOrigem, daOrigem(tipo, idOrigem));
    }

    /** Encerra os alertas calculados para um vencimento que o lançamento não tem mais. */
    public void encerrarDeOutroVencimento(TipoOrigemNotificacaoEnum tipo, String idOrigem, LocalDate vencimento) {
        encerrarSemInterromper(tipo, idOrigem,
                Filters.and(daOrigem(tipo, idOrigem), Filters.ne("dadosVencimento.dataVencimento", vencimento)));
    }

    // A operação financeira já foi gravada; uma falha aqui é corrigida pelo próximo ciclo dos alertas.
    private void encerrarSemInterromper(TipoOrigemNotificacaoEnum tipo, String idOrigem, Bson filtro) {
        try {
            encerrar(filtro);
        } catch (RuntimeException erro) {
            log.error("Falha ao encerrar notificações: origem={}, id={}", tipo, idOrigem, erro);
        }
    }

    private void encerrar(Bson filtro) {
        NotificacaoEntity.<NotificacaoEntity>mongoCollection().updateMany(
                Filters.and(filtro, Filters.eq("situacao", SituacaoNotificacaoEnum.ATIVA.name())),
                Updates.set("situacao", SituacaoNotificacaoEnum.ENCERRADA.name()));
    }

    private Bson daOrigem(TipoOrigemNotificacaoEnum tipo, String idOrigem) {
        return Filters.and(Filters.eq("origem.idOrigem", idOrigem), Filters.eq("origem.tipo", tipo.name()));
    }

    private ObjectId identificar(NotificacaoEntity notificacao, String chave) {
        if (notificacao.idUsuario == null || notificacao.idUsuario.isBlank() || notificacao.categoria == null
                || chave == null || chave.isBlank()) {
            throw new IllegalArgumentException("Notificação sem usuário, categoria ou chave");
        }
        return Identificadores.deterministico("notificacao", notificacao.idUsuario, notificacao.categoria.name(),
                chave);
    }
}
