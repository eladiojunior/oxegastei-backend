package br.com.oxegastei.backend.models;

public class LiquidacaoReceitaModel {
    public String idFormaLancamento;
    public double valorTotal;

    @org.eclipse.microprofile.openapi.annotations.media.Schema(format = "date", examples = "2026-08-15",
            description = "Data efetiva (yyyy-MM-dd). Se omitida ou nula, usa a data do registro.")
    public String dataLiquidacao;
}
