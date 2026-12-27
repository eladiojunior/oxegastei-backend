package br.com.oxegastei.backend.services;

import static br.com.oxegastei.backend.helper.Identificadores.oid;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.bson.types.ObjectId;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.mongodb.client.model.Filters;

import br.com.oxegastei.backend.entites.DadosVencimentoEntity;
import br.com.oxegastei.backend.entites.DespesaMensalEntity;
import br.com.oxegastei.backend.entites.NotificacaoEntity;
import br.com.oxegastei.backend.entites.OrigemNotificacaoEntity;
import br.com.oxegastei.backend.entites.PreferenciaAlertaEntity;
import br.com.oxegastei.backend.entites.PreferenciaNotificacaoEntity;
import br.com.oxegastei.backend.entites.ReceitaMensalEntity;
import br.com.oxegastei.backend.entites.UsuarioEntity;
import br.com.oxegastei.backend.enums.CategoriaNotificacaoEnum;
import br.com.oxegastei.backend.enums.SituacaoNotificacaoEnum;
import br.com.oxegastei.backend.enums.TipoAlertaVencimentoEnum;
import br.com.oxegastei.backend.enums.TipoOrigemNotificacaoEnum;
import br.com.oxegastei.backend.enums.TipoSituacaoEnum;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/** Gera e encerra os alertas de vencimento dos lançamentos mensais pendentes. */
@ApplicationScoped
public class AlertaVencimentoService {

    private static final Logger log = LoggerFactory.getLogger(AlertaVencimentoService.class);
    static final DateTimeFormatter FORMATO_DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final int TAMANHO_LOTE = 500;

    // Margem para emitir o alerta de vencida mesmo que o servidor fique fora do ar no dia seguinte ao vencimento.
    private static final int DIAS_RECUPERACAO_VENCIDA = 3;

    @Inject
    NotificacaoService notificacaoService;

    @Inject
    PreferenciaNotificacaoService preferenciaService;

    @ConfigProperty(name = "oxegastei.processamento.fuso", defaultValue = "America/Sao_Paulo")
    String fusoHorario;

    @Scheduled(every = "${oxegastei.notificacao.intervalo:5m}", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void executarAgendado() {
        processar(LocalDateTime.now(ZoneId.of(fusoHorario)));
    }

    public void processar(LocalDateTime agora) {
        try {
            gerar(agora);
        } catch (RuntimeException erro) {
            log.error("Geração de alertas de vencimento interrompida", erro);
        }
        // Depois da geração, para também encerrar o que foi liquidado enquanto ela rodava.
        try {
            encerrarSuperados(agora.toLocalDate());
        } catch (RuntimeException erro) {
            log.error("Encerramento de alertas de vencimento interrompido", erro);
        }
    }

    private void gerar(LocalDateTime agora) {
        if (agora.getHour() < PreferenciaNotificacaoService.HORA_AVISO_PADRAO) {
            return;
        }
        int emitidos = 0;
        int falhas = 0;
        for (AlertaCalculado alerta : calcular(agora.toLocalDate())) {
            if (agora.getHour() < alerta.horaAviso()) {
                continue;
            }
            try {
                if (notificacaoService.sincronizar(alerta.notificacao(), alerta.chave())) {
                    emitidos++;
                }
            } catch (RuntimeException erro) {
                falhas++;
                log.error("Falha ao registrar alerta de vencimento: {}", alerta.chave(), erro);
            }
        }
        if (emitidos > 0 || falhas > 0) {
            log.info("Alertas de vencimento processados: emitidos={}, falhas={}", emitidos, falhas);
        }
    }

    /** Calcula, sem gravar, os alertas aplicáveis no dia a todos os usuários, qualquer que seja a hora escolhida. */
    public List<AlertaCalculado> calcular(LocalDate hoje) {
        LocalDateTime fim = hoje.plusDays(PreferenciaNotificacaoService.DIAS_ANTECEDENCIA_MAXIMO + 1L).atStartOfDay();

        List<Lancamento> lancamentos = new ArrayList<>();
        DespesaMensalEntity.<DespesaMensalEntity>find(
                "{ 'hasDespesaLiquidada': false, 'dataVencimentoDespesa': { '$gte': ?1, '$lt': ?2 } }",
                hoje.minusDays(DIAS_RECUPERACAO_VENCIDA).atStartOfDay(), fim)
                .list().forEach(item -> lancamentos.add(converter(item)));
        ReceitaMensalEntity.<ReceitaMensalEntity>find(
                "{ 'isReceitaLiquidada': false, 'dataRecebimentoReceita': { '$gte': ?1, '$lt': ?2 } }",
                hoje.atStartOfDay(), fim)
                .list().forEach(item -> lancamentos.add(converter(item)));

        Map<String, Optional<PreferenciaNotificacaoEntity>> preferencias = new HashMap<>();
        List<AlertaCalculado> alertas = new ArrayList<>();
        for (Lancamento lancamento : lancamentos) {
            try {
                preferencias.computeIfAbsent(lancamento.idUsuario(), this::obterPreferencia)
                        .map(preferencia -> calcular(lancamento, preferencia, hoje))
                        .ifPresent(alertas::add);
            } catch (RuntimeException erro) {
                log.error("Falha no alerta de vencimento: origem={}, id={}", lancamento.origem(), lancamento.id(), erro);
            }
        }
        return alertas;
    }

    /** Vazio quando o usuário não deve ser notificado. O bloqueio por senha incorreta não suspende os alertas. */
    private Optional<PreferenciaNotificacaoEntity> obterPreferencia(String idUsuario) {
        UsuarioEntity usuario = UsuarioEntity.findById(oid(idUsuario));
        if (usuario == null || (usuario.codigoTipoSituacaoUsuario != TipoSituacaoEnum.Ativo.getCodigo()
                && usuario.codigoTipoSituacaoUsuario != TipoSituacaoEnum.Bloqueado.getCodigo())) {
            return Optional.empty();
        }
        return Optional.of(preferenciaService.obter(idUsuario));
    }

    private AlertaCalculado calcular(Lancamento lancamento, PreferenciaNotificacaoEntity preferencia, LocalDate hoje) {
        PreferenciaAlertaEntity alerta = lancamento.isDespesa() ? preferencia.despesa : preferencia.receita;
        TipoAlertaVencimentoEnum tipo = definirTipo(lancamento, alerta.diasAntecedencia, hoje);
        if (tipo == null) {
            return null;
        }
        String chave = "%s:%s:%s:%s".formatted(lancamento.origem(), lancamento.id(), tipo, lancamento.vencimento());
        return new AlertaCalculado(montar(lancamento, tipo), chave, lancamento.descricao(), alerta.horaAviso);
    }

    private TipoAlertaVencimentoEnum definirTipo(Lancamento lancamento, int diasAntecedencia, LocalDate hoje) {
        LocalDate vencimento = lancamento.vencimento();
        if (vencimento.isEqual(hoje)) {
            return TipoAlertaVencimentoEnum.VENCE_HOJE;
        }
        if (vencimento.isAfter(hoje)) {
            return hoje.isBefore(vencimento.minusDays(diasAntecedencia)) ? null : TipoAlertaVencimentoEnum.A_VENCER;
        }
        // Quem cadastra uma despesa já vencida sabe do atraso e não precisa do aviso.
        boolean cadastradaAposVencimento = lancamento.registro() != null
                && lancamento.registro().toLocalDate().isAfter(vencimento);
        return lancamento.isDespesa() && !cadastradaAposVencimento ? TipoAlertaVencimentoEnum.VENCIDA : null;
    }

    private NotificacaoEntity montar(Lancamento lancamento, TipoAlertaVencimentoEnum tipo) {
        var notificacao = new NotificacaoEntity();
        notificacao.idUsuario = lancamento.idUsuario();
        notificacao.categoria = CategoriaNotificacaoEnum.VENCIMENTO;
        notificacao.origem = new OrigemNotificacaoEntity();
        notificacao.origem.tipo = lancamento.origem();
        notificacao.origem.idOrigem = lancamento.id();
        notificacao.destino = lancamento.isDespesa() ? "DESPESAS_MENSAIS" : "RECEITAS_MENSAIS";
        notificacao.dadosVencimento = new DadosVencimentoEntity();
        notificacao.dadosVencimento.tipoAlerta = tipo;
        notificacao.dadosVencimento.dataVencimento = lancamento.vencimento();
        notificacao.dadosVencimento.valor = lancamento.valor();

        String valor = lancamento.valor() == null ? "" : ", no valor de " + formatarValor(lancamento.valor()) + ",";
        String data = lancamento.vencimento().format(FORMATO_DATA);
        if (lancamento.isDespesa()) {
            notificacao.titulo = switch (tipo) {
                case A_VENCER -> "Despesa a vencer";
                case VENCE_HOJE -> "Despesa vence hoje";
                case VENCIDA -> "Despesa vencida";
            };
            notificacao.mensagem = tipo == TipoAlertaVencimentoEnum.VENCIDA
                    ? "A despesa \"%s\"%s venceu em %s e ainda não foi paga. Pode haver cobrança de juros e multa."
                            .formatted(lancamento.descricao(), valor, data)
                    : "A despesa \"%s\"%s vence em %s.".formatted(lancamento.descricao(), valor, data);
        } else {
            notificacao.titulo = tipo == TipoAlertaVencimentoEnum.VENCE_HOJE
                    ? "Receita prevista para hoje" : "Receita a receber";
            notificacao.mensagem = "A receita \"%s\"%s está prevista para %s."
                    .formatted(lancamento.descricao(), valor, data);
        }
        return notificacao;
    }

    static String formatarValor(BigDecimal valor) {
        return "R$ " + new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.of("pt", "BR")))
                .format(valor);
    }

    private void encerrarSuperados(LocalDate hoje) {
        List<NotificacaoEntity> ativas = NotificacaoEntity.list("{ 'categoria': ?1, 'situacao': ?2 }",
                CategoriaNotificacaoEnum.VENCIMENTO.name(), SituacaoNotificacaoEnum.ATIVA.name());
        for (int inicio = 0; inicio < ativas.size(); inicio += TAMANHO_LOTE) {
            List<NotificacaoEntity> lote = ativas.subList(inicio, Math.min(inicio + TAMANHO_LOTE, ativas.size()));
            Map<String, LocalDate> pendentes = buscarVencimentosPendentes(lote);
            List<ObjectId> encerrar = lote.stream().filter(item -> isSuperada(item, pendentes, hoje))
                    .map(item -> item.id).toList();
            notificacaoService.encerrar(encerrar);
        }
    }

    private boolean isSuperada(NotificacaoEntity notificacao, Map<String, LocalDate> pendentes, LocalDate hoje) {
        LocalDate vencimento = notificacao.dadosVencimento.dataVencimento;
        if (!vencimento.equals(pendentes.get(notificacao.origem.tipo + ":" + notificacao.origem.idOrigem))) {
            return true;
        }
        return switch (notificacao.dadosVencimento.tipoAlerta) {
            case A_VENCER -> !hoje.isBefore(vencimento);
            case VENCE_HOJE -> !hoje.isEqual(vencimento);
            case VENCIDA -> false;
        };
    }

    private Map<String, LocalDate> buscarVencimentosPendentes(List<NotificacaoEntity> notificacoes) {
        Map<String, LocalDate> pendentes = new HashMap<>();
        DespesaMensalEntity.<DespesaMensalEntity>mongoCollection()
                .find(Filters.and(Filters.in("_id", idsDaOrigem(notificacoes, TipoOrigemNotificacaoEnum.DESPESA_MENSAL)),
                        Filters.eq("hasDespesaLiquidada", false)))
                .map(this::converter).forEach(item -> pendentes.put(item.origem() + ":" + item.id(), item.vencimento()));
        ReceitaMensalEntity.<ReceitaMensalEntity>mongoCollection()
                .find(Filters.and(Filters.in("_id", idsDaOrigem(notificacoes, TipoOrigemNotificacaoEnum.RECEITA_MENSAL)),
                        Filters.eq("isReceitaLiquidada", false)))
                .map(this::converter).forEach(item -> pendentes.put(item.origem() + ":" + item.id(), item.vencimento()));
        return pendentes;
    }

    private List<ObjectId> idsDaOrigem(List<NotificacaoEntity> notificacoes, TipoOrigemNotificacaoEnum tipo) {
        return notificacoes.stream().filter(item -> item.origem.tipo == tipo)
                .map(item -> new ObjectId(item.origem.idOrigem)).distinct().toList();
    }

    private Lancamento converter(DespesaMensalEntity despesa) {
        return new Lancamento(TipoOrigemNotificacaoEnum.DESPESA_MENSAL, despesa.id.toHexString(), despesa.idUsuario,
                despesa.descricaoDespesa, despesa.dataVencimentoDespesa.toLocalDate(), despesa.valorDespesa,
                despesa.dataHoraRegistroDespesa);
    }

    private Lancamento converter(ReceitaMensalEntity receita) {
        return new Lancamento(TipoOrigemNotificacaoEnum.RECEITA_MENSAL, receita.id.toHexString(), receita.idUsuario,
                receita.textoDescricaoReceita, receita.dataRecebimentoReceita.toLocalDate(), receita.valorReceita,
                receita.dataHoraRegistroReceita);
    }

    public record AlertaCalculado(NotificacaoEntity notificacao, String chave, String descricao, int horaAviso) {
    }

    private record Lancamento(TipoOrigemNotificacaoEnum origem, String id, String idUsuario, String descricao,
            LocalDate vencimento, BigDecimal valor, LocalDateTime registro) {
        boolean isDespesa() {
            return origem == TipoOrigemNotificacaoEnum.DESPESA_MENSAL;
        }
    }
}
