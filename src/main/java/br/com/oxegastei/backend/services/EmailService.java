package br.com.oxegastei.backend.services;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import br.com.oxegastei.backend.entites.RegistroEnvioEmailEntity;
import br.com.oxegastei.backend.enums.TipoOrigemNotificacaoEnum;
import br.com.oxegastei.backend.services.AlertaVencimentoService.AlertaCalculado;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.Mailer;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
public class EmailService {

    private static final String LOGO_CONTENT_ID = "oxegastei-logo";
    private static final String LOGO_RESOURCE = "/email/oxegastei-icon.svg";
    private static final DateTimeFormatter FORMATO_DATA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm:ss");

    @Inject
    Mailer mailer;

    @Inject
    RegistroEnvioEmailService registroEnvioEmailService;

    @ConfigProperty(name = "oxegastei.auth.code-expiration-seconds", defaultValue = "600")
    long expirationSeconds;

    public void enviarCodigoAtivacao(String idUsuario, String email, String codigo) {
        enviar(idUsuario, email, "Confirme seu cadastro no Oxe, Gastei", codigo,
                "Confirme seu cadastro", "Use este código para ativar seu cadastro no Oxe, Gastei!");
    }

    public void enviarCodigoLogin(String idUsuario, String email, String codigo) {
        enviar(idUsuario, email, "Seu código de acesso no Oxe, Gastei", codigo,
                "Seu código de acesso", "Use este código para entrar no Oxe, Gastei!");
    }

    public void enviarAvisoAlteracaoSenha(String idUsuario, String email) {
        String assunto = "Aviso de alteração de senha - Oxe, Gastei";
        RegistroEnvioEmailEntity registro = registroEnvioEmailService.iniciarEnvio(idUsuario, email, assunto);
        despachar(registro, () -> montarTextoAvisoAlteracaoSenha(registro), () -> montarHtmlAvisoAlteracaoSenha(registro));
    }

    private void enviar(String idUsuario, String email, String assunto, String codigo, String titulo,
            String introducao) {
        long minutos = Math.max(1, (expirationSeconds + 59) / 60);
        RegistroEnvioEmailEntity registro = registroEnvioEmailService.iniciarEnvio(idUsuario, email, assunto);
        despachar(registro, () -> montarTexto(codigo, minutos, introducao, registro), () -> montarHtml(codigo, minutos, titulo, introducao, registro));
    }

    public void enviarResumoVencimentos(String idUsuario, String email, LocalDate data,
            List<AlertaCalculado> alertas) {
        String assunto = "Seus vencimentos de %s - Oxe, Gastei".formatted(data.format(AlertaVencimentoService.FORMATO_DATA));
        RegistroEnvioEmailEntity registro = registroEnvioEmailService.iniciarEnvio(idUsuario, email, assunto);
        Map<String, List<AlertaCalculado>> grupos = agruparVencimentos(alertas);
        despachar(registro, () -> montarTextoResumoVencimentos(grupos, registro),
                () -> montarHtmlResumoVencimentos(grupos, registro));
    }

    private void despachar(RegistroEnvioEmailEntity registro, Supplier<String> texto, Supplier<String> html) {
        try {
            Mail mensagem = Mail.withHtml(registro.destinatario, registro.assunto, html.get()).setText(texto.get())
                    .addInlineAttachment("oxegastei-icon.svg", carregarLogo(), "image/svg+xml", LOGO_CONTENT_ID);
            mailer.send(mensagem);
            registroEnvioEmailService.marcarEnviado(registro);
        } catch (RuntimeException erroEnvio) {
            try {
                registroEnvioEmailService.marcarFalha(registro);
            } catch (RuntimeException erroRegistro) {
                erroEnvio.addSuppressed(erroRegistro);
            }
            throw erroEnvio;
        }
    }

    /** Despesas antes de receitas e, em cada uma, do mais urgente para o menos urgente. */
    private Map<String, List<AlertaCalculado>> agruparVencimentos(List<AlertaCalculado> alertas) {
        Map<String, List<AlertaCalculado>> grupos = new LinkedHashMap<>();
        for (String titulo : List.of("Despesas vencidas", "Despesas que vencem hoje", "Despesas a vencer",
                "Receitas previstas para hoje", "Receitas a receber")) {
            List<AlertaCalculado> itens = alertas.stream().filter(alerta -> titulo.equals(tituloGrupo(alerta)))
                    .sorted(Comparator.comparing(alerta -> alerta.notificacao().dadosVencimento.dataVencimento))
                    .toList();
            if (!itens.isEmpty()) {
                grupos.put(titulo, itens);
            }
        }
        return grupos;
    }

    private String tituloGrupo(AlertaCalculado alerta) {
        boolean despesa = alerta.notificacao().origem.tipo == TipoOrigemNotificacaoEnum.DESPESA_MENSAL;
        return switch (alerta.notificacao().dadosVencimento.tipoAlerta) {
            case VENCIDA -> "Despesas vencidas";
            case VENCE_HOJE -> despesa ? "Despesas que vencem hoje" : "Receitas previstas para hoje";
            case A_VENCER -> despesa ? "Despesas a vencer" : "Receitas a receber";
        };
    }

    private String formatarData(AlertaCalculado alerta) {
        return alerta.notificacao().dadosVencimento.dataVencimento.format(AlertaVencimentoService.FORMATO_DATA);
    }

    private String formatarValor(AlertaCalculado alerta) {
        var valor = alerta.notificacao().dadosVencimento.valor;
        return valor == null ? "Valor não informado" : AlertaVencimentoService.formatarValor(valor);
    }

    private String montarTextoResumoVencimentos(Map<String, List<AlertaCalculado>> grupos,
            RegistroEnvioEmailEntity registro) {
        StringBuilder itens = new StringBuilder();
        grupos.forEach((titulo, alertas) -> {
            itens.append(titulo).append('\n');
            alertas.forEach(alerta -> itens.append("- %s | %s | %s\n".formatted(alerta.descricao(),
                    formatarData(alerta), formatarValor(alerta))));
            itens.append('\n');
        });
        return """
                Confira os lançamentos que precisam da sua atenção.

                %sSe algum deles já foi pago ou recebido, registre a liquidação no Oxe, Gastei.
                Você pode mudar a antecedência e o horário dos avisos nas preferências de notificação.

                Oxe, Gastei, Controle financeiro pessoal
                Enviado em %s (%s)
                Identificador do e-mail: %s
                """.formatted(itens, registro.dataHoraEnvio.format(FORMATO_DATA_HORA), registro.zonaHoraria,
                registro.identificador);
    }

    private String montarTextoAvisoAlteracaoSenha(RegistroEnvioEmailEntity registro) {
        String dataHora = registro.dataHoraEnvio.format(FORMATO_DATA_HORA);
        return """
                A senha da sua conta no Oxe, Gastei foi alterada em %s (%s).

                Se você realizou essa alteração, nenhuma ação é necessária.
                Se não reconhece essa alteração, solicite um código de acesso na tela de login, entre na sua conta e altere a senha.

                Oxe, Gastei, Controle financeiro pessoal
                Enviado em %s (%s)
                Identificador do e-mail: %s
                """.formatted(dataHora, registro.zonaHoraria, dataHora, registro.zonaHoraria,
                registro.identificador);
    }

    private String montarTexto(String codigo, long minutos, String introducao, RegistroEnvioEmailEntity registro) {
        return """
                %s

                Código: %s

                O código expira em %d minutos e pode ser usado uma única vez.

                Oxe, Gastei, Controle financeiro pessoal
                Enviado em %s (%s)
                Identificador do e-mail: %s
                """.formatted(introducao, codigo, minutos,
                registro.dataHoraEnvio.format(FORMATO_DATA_HORA), registro.zonaHoraria, registro.identificador);
    }

    private String montarHtml(String codigo, long minutos, String titulo, String introducao,
                              RegistroEnvioEmailEntity registro) {
        String html = """
                <!doctype html>
                <html lang="pt-BR">
                  <head>
                    <meta charset="utf-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1">
                    <meta name="x-apple-disable-message-reformatting">
                    <title>{{TITULO}}</title>
                    <style type="text/css">
                      @import url('https://fonts.googleapis.com/css2?family=DM+Sans:wght@400;500;600;700&family=Manrope:wght@400;600;700;800&display=swap');
                      @media only screen and (max-width: 620px) {
                        .email-shell { width: 100% !important; }
                        .email-padding { padding-left: 20px !important; padding-right: 20px !important; }
                      }
                    </style>
                  </head>
                  <body style="margin:0;padding:0;background-color:#f5f7f6;font-family:'DM Sans',Arial,Helvetica,sans-serif;color:#1d2927;">
                    <div style="display:none;font-size:1px;color:#f5f7f6;line-height:1px;max-height:0;max-width:0;opacity:0;overflow:hidden;">
                      Seu código expira em {{MINUTOS}} minutos.
                    </div>
                    <table role="presentation" width="100%" cellspacing="0" cellpadding="0" border="0" bgcolor="#f5f7f6" style="width:100%;border-collapse:collapse;background-color:#f5f7f6;">
                      <tr>
                        <td align="center" style="padding:32px 12px;">
                          <table role="presentation" class="email-shell" width="600" cellspacing="0" cellpadding="0" border="0" bgcolor="#ffffff" style="width:100%;max-width:600px;border:1px solid #e9eeec;border-radius:14px;border-collapse:separate;background-color:#ffffff;">
                            <tr>
                              <td class="email-padding" style="padding:25px 38px 21px;border-bottom:1px solid #e9eeec;">
                                <table role="presentation" cellspacing="0" cellpadding="0" border="0" style="border-collapse:collapse;">
                                  <tr>
                                    <td valign="middle" style="padding-right:10px;">
                                      <img src="cid:oxegastei-logo" width="34" height="34" alt="g" style="display:block;width:34px;height:34px;border:0;border-radius:10px;">
                                    </td>
                                    <td valign="middle" style="font-family:'Manrope',Arial,Helvetica,sans-serif;font-size:24px;line-height:30px;font-weight:800;letter-spacing:-1px;color:#1d2927;">
                                      Oxe, Gastei<span style="color:#47b49d;">!</span>
                                    </td>
                                  </tr>
                                </table>
                              </td>
                            </tr>
                            <tr>
                              <td class="email-padding" style="padding:34px 38px 36px;">
                                <p style="margin:0 0 9px;font-family:'DM Sans',Arial,Helvetica,sans-serif;font-size:11px;line-height:17px;font-weight:700;letter-spacing:1.2px;text-transform:uppercase;color:#258978;">Acesso seguro</p>
                                <h1 style="margin:0 0 12px;font-family:'Manrope',Arial,Helvetica,sans-serif;font-size:25px;line-height:32px;font-weight:700;letter-spacing:-.6px;color:#1d2927;">{{TITULO}}</h1>
                                <p style="margin:0 0 24px;font-family:'DM Sans',Arial,Helvetica,sans-serif;font-size:14px;line-height:22px;color:#68756f;">{{INTRODUCAO}}</p>
                                <table role="presentation" width="100%" cellspacing="0" cellpadding="0" border="0" bgcolor="#eaf5f2" style="width:100%;border-collapse:separate;border-radius:11px;background-color:#eaf5f2;">
                                  <tr>
                                    <td align="center" style="padding:18px 12px 19px;">
                                      <p style="margin:0 0 5px;font-family:'DM Sans',Arial,Helvetica,sans-serif;font-size:10px;line-height:16px;font-weight:700;letter-spacing:1px;text-transform:uppercase;color:#64877d;">Seu código de verificação</p>
                                      <p style="margin:0;font-family:'Manrope',Arial,Helvetica,sans-serif;font-size:31px;line-height:42px;font-weight:800;letter-spacing:8px;color:#137c6d;">{{CODIGO}}</p>
                                    </td>
                                  </tr>
                                </table>
                                <p style="margin:19px 0 0;font-family:'DM Sans',Arial,Helvetica,sans-serif;font-size:12px;line-height:19px;color:#68756f;">Este código expira em <strong style="color:#1d2927;">{{MINUTOS}} minutos</strong> e pode ser usado uma única vez.</p>
                                <p style="margin:8px 0 0;font-family:'DM Sans',Arial,Helvetica,sans-serif;font-size:12px;line-height:19px;color:#68756f;">Se você não solicitou este código, pode ignorar esta mensagem.</p>
                              </td>
                            </tr>
                            <tr>
                              <td class="email-padding" bgcolor="#fbfcfb" style="padding:18px 38px 21px;border-top:1px solid #e9eeec;border-radius:0 0 14px 14px;background-color:#fbfcfb;">
                                <p style="margin:0 0 5px;font-family:'DM Sans',Arial,Helvetica,sans-serif;font-size:10px;line-height:16px;color:#85918e;">Enviado em {{DATA_HORA}} ({{FUSO}})</p>
                                <p style="margin:0;font-family:'DM Sans',Arial,Helvetica,sans-serif;font-size:10px;line-height:16px;color:#85918e;">Identificador do e-mail:<br><span style="font-size:9px;line-height:15px;word-break:break-all;color:#68756f;">{{IDENTIFICADOR}}</span></p>
                                <p style="margin:15px 0 0;font-family:'Manrope',Arial,Helvetica,sans-serif;font-size:11px;line-height:17px;font-weight:700;color:#137c6d;">Oxe, Gastei, seu controle financeiro pessoal</p>
                              </td>
                            </tr>
                          </table>
                          <p style="margin:15px 0 0;font-family:'DM Sans',Arial,Helvetica,sans-serif;font-size:10px;line-height:16px;color:#9aa49f;">Mensagem automática. Não responda a este e-mail.</p>
                        </td>
                      </tr>
                    </table>
                  </body>
                </html>
                """;

        return html
                .replace("{{TITULO}}", escaparHtml(titulo))
                .replace("{{INTRODUCAO}}", escaparHtml(introducao))
                .replace("{{CODIGO}}", escaparHtml(codigo))
                .replace("{{MINUTOS}}", Long.toString(minutos))
                .replace("{{DATA_HORA}}", escaparHtml(registro.dataHoraEnvio.format(FORMATO_DATA_HORA)))
                .replace("{{FUSO}}", escaparHtml(registro.zonaHoraria))
                .replace("{{IDENTIFICADOR}}", escaparHtml(registro.identificador));
    }

    private String montarHtmlAvisoAlteracaoSenha(RegistroEnvioEmailEntity registro) {
        String html = """
                <!doctype html>
                <html lang="pt-BR">
                  <head>
                    <meta charset="utf-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1">
                    <meta name="x-apple-disable-message-reformatting">
                    <title>Sua senha foi alterada</title>
                    <style type="text/css">
                      @import url('https://fonts.googleapis.com/css2?family=DM+Sans:wght@400;500;600;700&family=Manrope:wght@400;600;700;800&display=swap');
                      @media only screen and (max-width: 620px) {
                        .email-shell { width: 100% !important; }
                        .email-padding { padding-left: 20px !important; padding-right: 20px !important; }
                      }
                    </style>
                  </head>
                  <body style="margin:0;padding:0;background-color:#f5f7f6;font-family:'DM Sans',Arial,Helvetica,sans-serif;color:#1d2927;">
                    <div style="display:none;font-size:1px;color:#f5f7f6;line-height:1px;max-height:0;max-width:0;opacity:0;overflow:hidden;">A senha da sua conta foi alterada.</div>
                    <table role="presentation" width="100%" cellspacing="0" cellpadding="0" border="0" bgcolor="#f5f7f6" style="width:100%;border-collapse:collapse;background-color:#f5f7f6;">
                      <tr><td align="center" style="padding:32px 12px;">
                        <table role="presentation" class="email-shell" width="600" cellspacing="0" cellpadding="0" border="0" bgcolor="#ffffff" style="width:100%;max-width:600px;border:1px solid #e9eeec;border-radius:14px;border-collapse:separate;background-color:#ffffff;">
                          <tr><td class="email-padding" style="padding:25px 38px 21px;border-bottom:1px solid #e9eeec;">
                            <table role="presentation" cellspacing="0" cellpadding="0" border="0" style="border-collapse:collapse;"><tr>
                              <td valign="middle" style="padding-right:10px;"><img src="cid:oxegastei-logo" width="34" height="34" alt="Oxe, Gastei" style="display:block;width:34px;height:34px;border:0;border-radius:10px;"></td>
                              <td valign="middle" style="font-family:'Manrope',Arial,Helvetica,sans-serif;font-size:24px;line-height:30px;font-weight:800;letter-spacing:-1px;color:#1d2927;">Oxe, Gastei<span style="color:#47b49d;">!</span></td>
                            </tr></table>
                          </td></tr>
                          <tr><td class="email-padding" style="padding:34px 38px 36px;">
                            <p style="margin:0 0 9px;font-family:'DM Sans',Arial,Helvetica,sans-serif;font-size:11px;line-height:17px;font-weight:700;letter-spacing:1.2px;text-transform:uppercase;color:#258978;">Segurança da conta</p>
                            <h1 style="margin:0 0 12px;font-family:'Manrope',Arial,Helvetica,sans-serif;font-size:25px;line-height:32px;font-weight:700;letter-spacing:-.6px;color:#1d2927;">Sua senha foi alterada</h1>
                            <p style="margin:0 0 16px;font-family:'DM Sans',Arial,Helvetica,sans-serif;font-size:14px;line-height:22px;color:#68756f;">A senha da sua conta foi alterada em <strong style="color:#1d2927;">{{DATA_HORA}} ({{FUSO}})</strong>.</p>
                            <table role="presentation" width="100%" cellspacing="0" cellpadding="0" border="0" bgcolor="#eaf5f2" style="width:100%;border-collapse:separate;border-radius:11px;background-color:#eaf5f2;"><tr>
                              <td style="padding:16px 18px;font-family:'DM Sans',Arial,Helvetica,sans-serif;font-size:13px;line-height:21px;color:#315d52;">Se você realizou essa alteração, nenhuma ação é necessária. Se não reconhece essa alteração, solicite um código de acesso na tela de login, entre na sua conta e altere a senha.</td>
                            </tr></table>
                          </td></tr>
                          <tr><td class="email-padding" bgcolor="#fbfcfb" style="padding:18px 38px 21px;border-top:1px solid #e9eeec;border-radius:0 0 14px 14px;background-color:#fbfcfb;">
                            <p style="margin:0 0 5px;font-family:'DM Sans',Arial,Helvetica,sans-serif;font-size:10px;line-height:16px;color:#85918e;">Enviado em {{DATA_HORA}} ({{FUSO}})</p>
                            <p style="margin:0;font-family:'DM Sans',Arial,Helvetica,sans-serif;font-size:10px;line-height:16px;color:#85918e;">Identificador do e-mail:<br><span style="font-size:9px;line-height:15px;word-break:break-all;color:#68756f;">{{IDENTIFICADOR}}</span></p>
                            <p style="margin:15px 0 0;font-family:'Manrope',Arial,Helvetica,sans-serif;font-size:11px;line-height:17px;font-weight:700;color:#137c6d;">Oxe, Gastei, seu controle financeiro pessoal</p>
                          </td></tr>
                        </table>
                        <p style="margin:15px 0 0;font-family:'DM Sans',Arial,Helvetica,sans-serif;font-size:10px;line-height:16px;color:#9aa49f;">Mensagem automática. Não responda a este e-mail.</p>
                      </td></tr>
                    </table>
                  </body>
                </html>
                """;

        String dataHora = escaparHtml(registro.dataHoraEnvio.format(FORMATO_DATA_HORA));
        return html
                .replace("{{DATA_HORA}}", dataHora)
                .replace("{{FUSO}}", escaparHtml(registro.zonaHoraria))
                .replace("{{IDENTIFICADOR}}", escaparHtml(registro.identificador));
    }

    private String montarHtmlResumoVencimentos(Map<String, List<AlertaCalculado>> grupos,
            RegistroEnvioEmailEntity registro) {
        StringBuilder itens = new StringBuilder();
        grupos.forEach((titulo, alertas) -> {
            String cor = "Despesas vencidas".equals(titulo) ? "#a8452f" : "#137c6d";
            itens.append("""
                    <h2 style="margin:20px 0 4px;font-family:'Manrope',Arial,Helvetica,sans-serif;font-size:14px;line-height:21px;font-weight:700;color:%s;">%s</h2>
                    <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" border="0" style="width:100%%;border-collapse:collapse;">
                    """.formatted(cor, escaparHtml(titulo)));
            alertas.forEach(alerta -> itens.append("""
                    <tr>
                      <td style="padding:10px 12px 10px 0;border-bottom:1px solid #e9eeec;font-family:'DM Sans',Arial,Helvetica,sans-serif;font-size:14px;line-height:20px;color:#1d2927;word-break:break-word;">%s<br><span style="font-size:12px;line-height:18px;color:#68756f;">%s</span></td>
                      <td align="right" valign="top" style="padding:10px 0;border-bottom:1px solid #e9eeec;font-family:'DM Sans',Arial,Helvetica,sans-serif;font-size:14px;line-height:20px;font-weight:700;color:#1d2927;white-space:nowrap;">%s</td>
                    </tr>
                    """.formatted(escaparHtml(String.valueOf(alerta.descricao())), formatarData(alerta),
                    formatarValor(alerta))));
            itens.append("</table>\n");
        });
        String html = """
                <!doctype html>
                <html lang="pt-BR">
                  <head>
                    <meta charset="utf-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1">
                    <meta name="x-apple-disable-message-reformatting">
                    <title>Seus vencimentos</title>
                    <style type="text/css">
                      @import url('https://fonts.googleapis.com/css2?family=DM+Sans:wght@400;500;600;700&family=Manrope:wght@400;600;700;800&display=swap');
                      @media only screen and (max-width: 620px) {
                        .email-shell { width: 100% !important; }
                        .email-padding { padding-left: 20px !important; padding-right: 20px !important; }
                      }
                    </style>
                  </head>
                  <body style="margin:0;padding:0;background-color:#f5f7f6;font-family:'DM Sans',Arial,Helvetica,sans-serif;color:#1d2927;">
                    <div style="display:none;font-size:1px;color:#f5f7f6;line-height:1px;max-height:0;max-width:0;opacity:0;overflow:hidden;">Confira os lançamentos que precisam da sua atenção.</div>
                    <table role="presentation" width="100%" cellspacing="0" cellpadding="0" border="0" bgcolor="#f5f7f6" style="width:100%;border-collapse:collapse;background-color:#f5f7f6;">
                      <tr><td align="center" style="padding:32px 12px;">
                        <table role="presentation" class="email-shell" width="600" cellspacing="0" cellpadding="0" border="0" bgcolor="#ffffff" style="width:100%;max-width:600px;border:1px solid #e9eeec;border-radius:14px;border-collapse:separate;background-color:#ffffff;">
                          <tr><td class="email-padding" style="padding:25px 38px 21px;border-bottom:1px solid #e9eeec;">
                            <table role="presentation" cellspacing="0" cellpadding="0" border="0" style="border-collapse:collapse;"><tr>
                              <td valign="middle" style="padding-right:10px;"><img src="cid:oxegastei-logo" width="34" height="34" alt="Oxe, Gastei" style="display:block;width:34px;height:34px;border:0;border-radius:10px;"></td>
                              <td valign="middle" style="font-family:'Manrope',Arial,Helvetica,sans-serif;font-size:24px;line-height:30px;font-weight:800;letter-spacing:-1px;color:#1d2927;">Oxe, Gastei<span style="color:#47b49d;">!</span></td>
                            </tr></table>
                          </td></tr>
                          <tr><td class="email-padding" style="padding:34px 38px 36px;">
                            <p style="margin:0 0 9px;font-family:'DM Sans',Arial,Helvetica,sans-serif;font-size:11px;line-height:17px;font-weight:700;letter-spacing:1.2px;text-transform:uppercase;color:#258978;">Alerta de vencimentos</p>
                            <h1 style="margin:0 0 12px;font-family:'Manrope',Arial,Helvetica,sans-serif;font-size:25px;line-height:32px;font-weight:700;letter-spacing:-.6px;color:#1d2927;">Seus vencimentos</h1>
                            <p style="margin:0;font-family:'DM Sans',Arial,Helvetica,sans-serif;font-size:14px;line-height:22px;color:#68756f;">Confira os lançamentos que precisam da sua atenção.</p>
                            {{ITENS}}
                            <table role="presentation" width="100%" cellspacing="0" cellpadding="0" border="0" bgcolor="#eaf5f2" style="width:100%;margin-top:24px;border-collapse:separate;border-radius:11px;background-color:#eaf5f2;"><tr>
                              <td style="padding:16px 18px;font-family:'DM Sans',Arial,Helvetica,sans-serif;font-size:13px;line-height:21px;color:#315d52;">Se algum deles já foi pago ou recebido, registre a liquidação no Oxe, Gastei. Você pode mudar a antecedência e o horário dos avisos nas preferências de notificação.</td>
                            </tr></table>
                          </td></tr>
                          <tr><td class="email-padding" bgcolor="#fbfcfb" style="padding:18px 38px 21px;border-top:1px solid #e9eeec;border-radius:0 0 14px 14px;background-color:#fbfcfb;">
                            <p style="margin:0 0 5px;font-family:'DM Sans',Arial,Helvetica,sans-serif;font-size:10px;line-height:16px;color:#85918e;">Enviado em {{DATA_HORA}} ({{FUSO}})</p>
                            <p style="margin:0;font-family:'DM Sans',Arial,Helvetica,sans-serif;font-size:10px;line-height:16px;color:#85918e;">Identificador do e-mail:<br><span style="font-size:9px;line-height:15px;word-break:break-all;color:#68756f;">{{IDENTIFICADOR}}</span></p>
                            <p style="margin:15px 0 0;font-family:'Manrope',Arial,Helvetica,sans-serif;font-size:11px;line-height:17px;font-weight:700;color:#137c6d;">Oxe, Gastei, seu controle financeiro pessoal</p>
                          </td></tr>
                        </table>
                        <p style="margin:15px 0 0;font-family:'DM Sans',Arial,Helvetica,sans-serif;font-size:10px;line-height:16px;color:#9aa49f;">Mensagem automática. Não responda a este e-mail.</p>
                      </td></tr>
                    </table>
                  </body>
                </html>
                """;

        String dataHora = escaparHtml(registro.dataHoraEnvio.format(FORMATO_DATA_HORA));
        return html
                .replace("{{DATA_HORA}}", dataHora)
                .replace("{{FUSO}}", escaparHtml(registro.zonaHoraria))
                .replace("{{IDENTIFICADOR}}", escaparHtml(registro.identificador))
                // Por último, para que o texto do usuário não seja interpretado como marcador.
                .replace("{{ITENS}}", itens);
    }

    private byte[] carregarLogo() {
        try (InputStream logo = EmailService.class.getResourceAsStream(LOGO_RESOURCE)) {
            if (logo == null) {
                throw new IllegalStateException("O logo do Oxe, Gastei não foi encontrado no classpath.");
            }
            return logo.readAllBytes();
        } catch (IOException erro) {
            throw new IllegalStateException("Não foi possível carregar o logo do Oxe, Gastei!", erro);
        }
    }

    private String escaparHtml(String valor) {
        return valor.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
