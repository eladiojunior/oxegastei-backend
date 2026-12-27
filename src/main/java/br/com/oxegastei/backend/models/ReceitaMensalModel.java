package br.com.oxegastei.backend.models;

public class ReceitaMensalModel {
    public String idReceitaMensal;
    public String idUsuario;
    public String idReceitaFixa;
    public String idNaturezaContaReceita;
    public String idFormaLancamento;
    public String textoDescricaoReceita;
    public String dataRecebimentoReceita;
    public double valorReceita;
    public boolean isReceitaLiquidada;
    public String dataHoraLiquidacaoReceita;

    @jakarta.json.bind.annotation.JsonbProperty(nillable = true)
    @org.eclipse.microprofile.openapi.annotations.media.Schema(format = "date", nullable = true,
            description = "Data efetiva do pagamento ou recebimento (yyyy-MM-dd).")
    public String dataLiquidacao;
    public double valorTotalLiquidacaoReceita;
    public String dataHoraRegistroReceita;
}
