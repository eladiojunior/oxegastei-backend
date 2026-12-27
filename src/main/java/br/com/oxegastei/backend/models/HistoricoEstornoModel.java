package br.com.oxegastei.backend.models;
import java.math.BigDecimal;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
@Schema(description = "Dados da liquidação preservados no momento do estorno; datas em UTC ISO-8601.")
public class HistoricoEstornoModel {
    public String dataHoraEstorno;
    public String dataHoraLiquidacao;

    @jakarta.json.bind.annotation.JsonbProperty(nillable = true)
    @org.eclipse.microprofile.openapi.annotations.media.Schema(format = "date", nullable = true,
            description = "Data efetiva do pagamento ou recebimento (yyyy-MM-dd).")
    public String dataLiquidacao;
    public String idFormaLancamento;
    public String codigoVinculoFormaLiquidacao;
    public BigDecimal valorTotalLiquidacao;
    public BigDecimal valorDescontoLiquidacao;
    public BigDecimal valorMultaJurosLiquidacao;
}
