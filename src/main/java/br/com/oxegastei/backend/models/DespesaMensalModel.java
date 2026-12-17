package br.com.oxegastei.backend.models;

public class DespesaMensalModel {
    public String idDespesaMensal;
    public String idUsuario;
    public String idDespesaFixa;
    public String idNaturezaContaDespesa;
    public boolean hasDespesaParcelada;
    public Integer codigoDespesaParcelada;
    public String descricaoDespesa;
    public String dataVencimentoDespesa;
    public double valorDespesa;
    public String idFormaLancamento;
    public String codigoVinculoFormaLiquidacao;
    public boolean hasDespesaLiquidada;
    public String textoObservacaoDespesa;
    public String dataHoraLiquidacaoDespesa;
    public double valorDescontoLiquidacaoDespesa;
    public double valorMultaJurosLiquidacaoDespesa;
    public double valorTotalLiquidacaoDespesa;
    public String dataHoraRegistroDespesa;
}
