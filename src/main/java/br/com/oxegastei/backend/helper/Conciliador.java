package br.com.oxegastei.backend.helper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/** Regras que dizem quanto um pagamento do extrato se parece com uma conta aguardando liquidação. */
public final class Conciliador {

    public enum Confianca {
        FORTE, PROVAVEL
    }

    /** Dias que um pagamento pode antecipar ou atrasar em relação à data prevista. */
    private static final int ANTECIPACAO_MAXIMA = 15;
    private static final int ATRASO_MAXIMO = 30;
    private static final BigDecimal VARIACAO_ACEITA = new BigDecimal("0.20");
    private static final Set<String> PALAVRAS_COMUNS = Set.of("PAGAMENTO", "CONTA", "COMPRA", "CARTAO",
            "DEBITO", "CREDITO", "TRANSFERENCIA", "BANCO", "MENSAL");

    private Conciliador() {
    }

    /**
     * Devolve nulo quando não é candidato. {@code afinidade} diz que há outro indício além de valor e data;
     * {@code unicoExato}, que nenhuma outra conta tem o mesmo valor por perto.
     */
    public static Confianca avaliar(BigDecimal pago, LocalDate dataPagamento, BigDecimal previsto,
            LocalDate dataPrevista, boolean afinidade, boolean unicoExato) {
        if (!naJanela(dataPagamento, dataPrevista)) {
            return null;
        }
        long dias = Math.abs(ChronoUnit.DAYS.between(dataPrevista, dataPagamento));
        if (pago.compareTo(previsto) == 0) {
            return dias <= 5 && (afinidade || unicoExato) ? Confianca.FORTE : Confianca.PROVAVEL;
        }
        boolean proximo = pago.subtract(previsto).abs().compareTo(previsto.multiply(VARIACAO_ACEITA)) <= 0;
        return proximo && afinidade && dias <= ANTECIPACAO_MAXIMA ? Confianca.PROVAVEL : null;
    }

    public static boolean naJanela(LocalDate dataPagamento, LocalDate dataPrevista) {
        long atraso = ChronoUnit.DAYS.between(dataPrevista, dataPagamento);
        return atraso >= -ANTECIPACAO_MAXIMA && atraso <= ATRASO_MAXIMO;
    }

    /** Há ao menos uma palavra relevante em comum. */
    public static boolean textosParecidos(String primeiro, String segundo) {
        var palavras = palavras(primeiro);
        palavras.retainAll(palavras(segundo));
        return !palavras.isEmpty();
    }

    private static Set<String> palavras(String texto) {
        if (texto == null) {
            return new java.util.HashSet<>();
        }
        return Arrays.stream(Contraparte.normalizar(texto).split(" "))
                .filter(palavra -> palavra.length() >= 4 && !PALAVRAS_COMUNS.contains(palavra))
                .collect(Collectors.toCollection(java.util.HashSet::new));
    }
}
