package br.com.oxegastei.backend.entites;
import java.util.Date;
import java.math.BigDecimal;
public class HistoricoEstornoEntity {
 public Date dataHoraEstorno;
 public Date dataHoraLiquidacao;
 public java.time.LocalDate dataLiquidacao;
 public String idFormaLancamento;
 public String codigoVinculoFormaLiquidacao;
 public BigDecimal valorTotalLiquidacao;
 public BigDecimal valorDescontoLiquidacao;
 public BigDecimal valorMultaJurosLiquidacao;
}
