package br.com.oxegastei.backend.models;

import java.math.BigDecimal;

import br.com.oxegastei.backend.enums.TipoLancamentoBuscaEnum;
import jakarta.json.bind.annotation.JsonbProperty;

public class LancamentoBuscaModel {
    public String idLancamento;
    public TipoLancamentoBuscaEnum tipo;
    @JsonbProperty(nillable = true)
    public String descricao;
    @JsonbProperty(nillable = true)
    public String nomeNatureza;
    @JsonbProperty(nillable = true)
    public String dataReferencia;
    @JsonbProperty(nillable = true)
    public BigDecimal valor;
    public boolean liquidado;
    @JsonbProperty(nillable = true)
    public BigDecimal valorLiquidado;
    public boolean vencido;
}
