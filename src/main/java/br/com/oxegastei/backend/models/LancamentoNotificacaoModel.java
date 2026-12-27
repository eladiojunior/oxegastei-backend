package br.com.oxegastei.backend.models;

import java.math.BigDecimal;

public class LancamentoNotificacaoModel {
    public String idLancamento;
    public String descricao;
    public String dataVencimento;
    public BigDecimal valor;
    public boolean liquidado;
}
