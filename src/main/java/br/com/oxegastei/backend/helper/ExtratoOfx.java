package br.com.oxegastei.backend.helper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Conteúdo de um extrato OFX de conta corrente. Agência e saldo podem não vir no arquivo. */
public record ExtratoOfx(int numeroBanco, String instituicao, String agencia, String conta,
        LocalDate dataInicial, LocalDate dataFinal, BigDecimal saldo, LocalDate dataSaldo,
        List<Transacao> transacoes) {

    /** O valor é negativo nas saídas. */
    public record Transacao(String identificador, LocalDate data, BigDecimal valor, String tipo,
            String nome, String descricao, String documento) {
    }
}
