package br.com.oxegastei.backend.models;

import java.math.BigDecimal;

/** O que o arquivo contém, antes de qualquer gravação. */
public class PreviaExtratoModel {
    public int numeroBanco;
    public String nomeBanco;
    /** Ausente em bancos que não informam agência. */
    public String numeroAgencia;
    public String numeroContaCorrente;
    /** Ausente quando a conta ainda não está cadastrada. */
    public String idContaCorrente;
    public String dataInicial;
    public String dataFinal;
    public BigDecimal saldoFinal;
    public String dataSaldo;
    public int quantidadeLancamentos;
    public int quantidadeNovos;
    public int quantidadeRepetidos;
    public BigDecimal totalEntradas;
    public BigDecimal totalSaidas;
}
