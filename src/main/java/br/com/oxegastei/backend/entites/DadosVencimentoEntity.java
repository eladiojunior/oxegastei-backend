package br.com.oxegastei.backend.entites;

import java.math.BigDecimal;
import java.time.LocalDate;

import br.com.oxegastei.backend.enums.TipoAlertaVencimentoEnum;

public class DadosVencimentoEntity {

    public TipoAlertaVencimentoEnum tipoAlerta;

    public LocalDate dataVencimento;

    public BigDecimal valor;
}
