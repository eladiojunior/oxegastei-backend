package br.com.oxegastei.backend.models;

import java.math.BigDecimal;

public class NotificacaoModel {
    public String idNotificacao;
    public String categoria;
    public String titulo;
    public String mensagem;
    public String destino;
    public String situacao;
    public String tipoOrigem;
    public String idOrigem;
    public String tipoAlerta;
    public String dataVencimento;
    public BigDecimal valor;
    public String dataHoraCriacao;
    public String zonaHoraria;
    public boolean lida;
}
