package br.com.oxegastei.backend.models;

import java.math.BigDecimal;

public class ImportacaoExtratoModel {
    /** Ausente quando o arquivo não trouxe lançamento novo e nada foi registrado. */
    public String idImportacao;
    public String idContaCorrente;
    public String dataInicial;
    public String dataFinal;
    public BigDecimal saldoFinal;
    public String dataSaldo;
    public int quantidadeLancamentos;
    public int quantidadeNovos;
    public int quantidadeRepetidos;
    public String dataHoraImportacao;
}
