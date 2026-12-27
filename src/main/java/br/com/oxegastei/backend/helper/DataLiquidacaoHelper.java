package br.com.oxegastei.backend.helper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.regex.Pattern;

import org.eclipse.microprofile.config.ConfigProvider;

import br.com.oxegastei.backend.infra.ServiceException;

/** Data civil em que a despesa foi paga ou a receita recebida. */
public final class DataLiquidacaoHelper {

    private static final Pattern FORMATO = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    private DataLiquidacaoHelper() {
    }

    public static ZoneId fuso() {
        return ZoneId.of(ConfigProvider.getConfig().getValue("oxegastei.processamento.fuso", String.class));
    }

    /** Data informada pelo cliente; nulo quando o campo foi omitido. */
    public static LocalDate interpretar(String texto) throws ServiceException {
        if (texto == null) return null;
        if (FORMATO.matcher(texto).matches()) {
            try {
                return LocalDate.parse(texto);
            } catch (java.time.DateTimeException erro) {
                // Data inexistente no calendário.
            }
        }
        throw new ServiceException(CatalogoMensagensApi.ERR_0120);
    }

    /**
     * Data de uma liquidação gravada sem data explícita. O registro é o campo lido como UTC.
     * Com versão de liquidação ele é um instante real; sem ela, é anterior ao estorno e guarda o horário local.
     */
    public static LocalDate derivar(LocalDateTime registro, String versaoLiquidacao) {
        if (registro == null) return null;
        if (versaoLiquidacao == null) return registro.toLocalDate();
        return registro.toInstant(ZoneOffset.UTC).atZone(fuso()).toLocalDate();
    }

    public static String efetiva(boolean liquidado, LocalDate informada, LocalDateTime registro, String versaoLiquidacao) {
        if (!liquidado) return null;
        LocalDate data = informada != null ? informada : derivar(registro, versaoLiquidacao);
        return data == null ? null : data.toString();
    }
}
