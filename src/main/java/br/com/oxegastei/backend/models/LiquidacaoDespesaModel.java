package br.com.oxegastei.backend.models;

public class LiquidacaoDespesaModel {
    public String idFormaLancamento;
    public String codigoVinculoFormaLiquidacao;
    public double valorDesconto;
    public double valorMultaJuros;

    @org.eclipse.microprofile.openapi.annotations.media.Schema(format = "date", examples = "2026-08-15",
            description = "Data efetiva (yyyy-MM-dd). Se omitida ou nula, usa a data do registro.")
    public String dataLiquidacao;
}
