package br.com.oxegastei.backend.models;

public class NotificacaoDetalheModel extends NotificacaoModel {
    /** Situação atual do lançamento; nulo quando ele não existe mais. */
    public LancamentoNotificacaoModel lancamento;
}
