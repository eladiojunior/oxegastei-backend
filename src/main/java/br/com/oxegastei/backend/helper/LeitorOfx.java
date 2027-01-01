package br.com.oxegastei.backend.helper;

import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import br.com.oxegastei.backend.infra.ServiceException;

/**
 * Lê OFX 1.x (SGML, com ou sem fechamento das tags) e 2.x (XML) apenas como texto. Sem analisador XML,
 * não há resolução de entidades externas.
 */
public final class LeitorOfx {

    private static final Pattern TAG = Pattern.compile("<(/?)([A-Za-z0-9_.]+)>([^<]*)");
    private static final DateTimeFormatter DATA = DateTimeFormatter.BASIC_ISO_DATE;

    private LeitorOfx() {
    }

    public static ExtratoOfx ler(byte[] conteudo) throws ServiceException {
        String texto = decodificar(conteudo);
        if (!texto.contains("<OFX>")) {
            throw invalido();
        }
        if (texto.contains("<CCSTMTRS>")) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0124);
        }

        Map<String, String> cabecalho = new HashMap<>();
        Map<String, String> transacao = null;
        List<ExtratoOfx.Transacao> transacoes = new ArrayList<>();
        String secao = "";
        int contas = 0;

        var tags = TAG.matcher(texto);
        while (tags.find()) {
            boolean fechamento = !tags.group(1).isEmpty();
            String nome = tags.group(2).toUpperCase();
            String valor = desescapar(tags.group(3).strip());
            if (nome.equals("STMTTRN")) {
                if (!fechamento) {
                    transacao = new HashMap<>();
                } else if (transacao != null) {
                    transacoes.add(converter(transacao));
                    transacao = null;
                }
            } else if (nome.equals("STMTRS") && !fechamento) {
                contas++;
            } else if (nome.equals("BANKACCTFROM") || nome.equals("LEDGERBAL")) {
                secao = fechamento ? "" : nome;
            } else if (!fechamento && !valor.isEmpty()) {
                if (transacao != null) {
                    transacao.putIfAbsent(nome, valor);
                } else if (secao.equals("BANKACCTFROM") || secao.equals("LEDGERBAL")) {
                    cabecalho.put(secao + "." + nome, valor);
                } else {
                    cabecalho.putIfAbsent(nome, valor);
                }
            }
        }

        if (contas != 1) {
            throw contas == 0 ? invalido() : new ServiceException(CatalogoMensagensApi.ERR_0125);
        }
        if (!"BRL".equalsIgnoreCase(cabecalho.getOrDefault("CURDEF", "BRL"))) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0126);
        }

        String banco = cabecalho.getOrDefault("BANKACCTFROM.BANKID", cabecalho.get("FID"));
        String conta = cabecalho.get("BANKACCTFROM.ACCTID");
        if (banco == null || !banco.matches("\\d{1,8}") || conta == null) {
            throw invalido();
        }
        String saldo = cabecalho.get("LEDGERBAL.BALAMT");
        return new ExtratoOfx(Integer.parseInt(banco), cabecalho.get("ORG"),
                cabecalho.get("BANKACCTFROM.BRANCHID"), conta,
                data(cabecalho.get("DTSTART")), data(cabecalho.get("DTEND")),
                saldo == null ? null : valor(saldo), data(cabecalho.get("LEDGERBAL.DTASOF")),
                List.copyOf(transacoes));
    }

    private static ExtratoOfx.Transacao converter(Map<String, String> campos) throws ServiceException {
        String identificador = campos.get("FITID");
        String valor = campos.get("TRNAMT");
        LocalDate data = data(campos.get("DTPOSTED"));
        if (identificador == null || valor == null || data == null) {
            throw invalido();
        }
        return new ExtratoOfx.Transacao(identificador, data, valor(valor), campos.get("TRNTYPE"),
                campos.get("NAME"), campos.get("MEMO"), campos.get("CHECKNUM"));
    }

    /** O Banco do Brasil envia Windows-1252; Nubank e Mercado Pago, UTF-8. */
    private static String decodificar(byte[] conteudo) {
        String inicio = new String(conteudo, 0, Math.min(conteudo.length, 400), StandardCharsets.ISO_8859_1);
        if (inicio.contains("CHARSET:1252") || inicio.contains("windows-1252")) {
            return new String(conteudo, Charset.forName("windows-1252"));
        }
        return new String(conteudo, StandardCharsets.UTF_8);
    }

    /** Somente o dia interessa; hora e fuso do banco são ignorados para a data não mudar. */
    private static LocalDate data(String texto) throws ServiceException {
        if (texto == null) {
            return null;
        }
        try {
            return LocalDate.parse(texto.substring(0, 8), DATA);
        } catch (RuntimeException erro) {
            throw invalido();
        }
    }

    private static BigDecimal valor(String texto) throws ServiceException {
        try {
            return new BigDecimal(texto.replace(',', '.')).setScale(2);
        } catch (ArithmeticException | NumberFormatException erro) {
            throw invalido();
        }
    }

    private static String desescapar(String texto) {
        return texto.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&apos;", "'").replace("&amp;", "&");
    }

    private static ServiceException invalido() {
        return new ServiceException(CatalogoMensagensApi.ERR_0123);
    }
}
