package br.com.oxegastei.backend.services;

import static br.com.oxegastei.backend.helper.Identificadores.oid;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.bson.types.ObjectId;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.mongodb.ErrorCategory;
import com.mongodb.MongoWriteException;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;

import br.com.oxegastei.backend.entites.ResumoEmailEntity;
import br.com.oxegastei.backend.entites.UsuarioEntity;
import br.com.oxegastei.backend.enums.SituacaoResumoEmailEnum;
import br.com.oxegastei.backend.helper.Identificadores;
import br.com.oxegastei.backend.services.AlertaVencimentoService.AlertaCalculado;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/** Envia, no máximo uma vez por dia e usuário, o e-mail com os alertas de vencimento ainda não comunicados. */
@ApplicationScoped
public class ResumoVencimentoService {

    private static final Logger log = LoggerFactory.getLogger(ResumoVencimentoService.class);
    private static final int MAXIMO_TENTATIVAS = 5;
    private static final int MINUTOS_ENTRE_TENTATIVAS = 30;
    private static final int FALHAS_SEGUIDAS_PARA_INTERROMPER = 3;

    // Cobre todo o período em que um mesmo alerta pode ser calculado.
    private static final int DIAS_HISTORICO = 7;

    @Inject
    AlertaVencimentoService alertaService;

    @Inject
    EmailService emailService;

    @ConfigProperty(name = "oxegastei.processamento.fuso", defaultValue = "America/Sao_Paulo")
    String fusoHorario;

    @Scheduled(every = "${oxegastei.notificacao.intervalo:5m}", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void executarAgendado() {
        processar(LocalDateTime.now(ZoneId.of(fusoHorario)));
    }

    public void processar(LocalDateTime agora) {
        if (agora.getHour() < PreferenciaNotificacaoService.HORA_AVISO_PADRAO) {
            return;
        }
        int enviados = 0;
        int falhas = 0;
        int falhasSeguidas = 0;
        try {
            Map<String, List<AlertaCalculado>> porUsuario = alertaService.calcular(agora.toLocalDate()).stream()
                    .collect(Collectors.groupingBy(alerta -> alerta.notificacao().idUsuario));
            for (var item : porUsuario.entrySet()) {
                try {
                    if (enviar(item.getKey(), item.getValue(), agora)) {
                        enviados++;
                    }
                    falhasSeguidas = 0;
                } catch (RuntimeException erro) {
                    falhas++;
                    log.error("Falha no e-mail de vencimentos: usuario={}", item.getKey(), erro);
                    // Provável indisponibilidade do SMTP: evita esperar o tempo limite de cada usuário.
                    if (++falhasSeguidas == FALHAS_SEGUIDAS_PARA_INTERROMPER) {
                        log.error("Envio dos e-mails de vencimentos interrompido até o próximo ciclo");
                        break;
                    }
                }
            }
        } catch (RuntimeException erro) {
            log.error("Processamento dos e-mails de vencimentos interrompido", erro);
        }
        if (enviados > 0 || falhas > 0) {
            log.info("E-mails de vencimentos processados: enviados={}, falhas={}", enviados, falhas);
        }
    }

    private boolean enviar(String idUsuario, List<AlertaCalculado> alertas, LocalDateTime agora) {
        LocalDate hoje = agora.toLocalDate();
        ObjectId id = Identificadores.deterministico("resumo-vencimento", idUsuario, hoje.toString());
        ResumoEmailEntity atual = ResumoEmailEntity.findById(id);
        if (atual != null && !podeRepetir(atual, agora)) {
            return false;
        }

        Set<String> comunicadas = new HashSet<>();
        colecao().find(Filters.and(Filters.eq("idUsuario", idUsuario),
                Filters.gte("dataReferencia", hoje.minusDays(DIAS_HISTORICO)),
                Filters.eq("situacao", SituacaoResumoEmailEnum.ENVIADO.name())))
                .forEach(resumo -> comunicadas.addAll(resumo.chavesAlertas));
        List<AlertaCalculado> novos = alertas.stream().filter(alerta -> !comunicadas.contains(alerta.chave())).toList();
        // Com horários diferentes, vale o primeiro: o resumo é único e já leva todos os alertas do dia.
        if (novos.stream().noneMatch(alerta -> agora.getHour() >= alerta.horaAviso())) {
            return false;
        }

        UsuarioEntity usuario = UsuarioEntity.findById(oid(idUsuario));
        if (usuario == null || usuario.emailUsuario == null || usuario.emailUsuario.isBlank()) {
            return false;
        }
        List<String> chaves = novos.stream().map(AlertaCalculado::chave).toList();
        if (!reservar(id, idUsuario, chaves, atual, agora)) {
            return false;
        }
        try {
            emailService.enviarResumoVencimentos(idUsuario, usuario.emailUsuario, hoje, novos);
        } catch (RuntimeException erro) {
            atualizarSituacao(id, SituacaoResumoEmailEnum.FALHA);
            throw erro;
        }
        atualizarSituacao(id, SituacaoResumoEmailEnum.ENVIADO);
        return true;
    }

    /** ENVIANDO também pode ser repetido: após o intervalo, indica que o servidor parou durante o envio. */
    private boolean podeRepetir(ResumoEmailEntity resumo, LocalDateTime agora) {
        return resumo.situacao != SituacaoResumoEmailEnum.ENVIADO && resumo.tentativas < MAXIMO_TENTATIVAS
                && !resumo.dataHoraTentativa.isAfter(agora.minusMinutes(MINUTOS_ENTRE_TENTATIVAS));
    }

    /** Garante que somente uma instância faça cada tentativa de envio. */
    private boolean reservar(ObjectId id, String idUsuario, List<String> chaves, ResumoEmailEntity atual,
            LocalDateTime agora) {
        if (atual != null) {
            return colecao().updateOne(
                    Filters.and(Filters.eq("_id", id), Filters.eq("tentativas", atual.tentativas),
                            Filters.ne("situacao", SituacaoResumoEmailEnum.ENVIADO.name())),
                    Updates.combine(Updates.set("situacao", SituacaoResumoEmailEnum.ENVIANDO.name()),
                            Updates.inc("tentativas", 1), Updates.set("dataHoraTentativa", agora),
                            Updates.set("chavesAlertas", chaves)))
                    .getModifiedCount() == 1;
        }
        var resumo = new ResumoEmailEntity();
        resumo.id = id;
        resumo.idUsuario = idUsuario;
        resumo.dataReferencia = agora.toLocalDate();
        resumo.situacao = SituacaoResumoEmailEnum.ENVIANDO;
        resumo.tentativas = 1;
        resumo.dataHoraTentativa = agora;
        resumo.chavesAlertas = chaves;
        try {
            resumo.persist();
            return true;
        } catch (MongoWriteException erro) {
            if (erro.getError().getCategory() == ErrorCategory.DUPLICATE_KEY) {
                return false;
            }
            throw erro;
        }
    }

    private void atualizarSituacao(ObjectId id, SituacaoResumoEmailEnum situacao) {
        colecao().updateOne(Filters.eq("_id", id), Updates.set("situacao", situacao.name()));
    }

    private MongoCollection<ResumoEmailEntity> colecao() {
        return ResumoEmailEntity.mongoCollection();
    }
}
