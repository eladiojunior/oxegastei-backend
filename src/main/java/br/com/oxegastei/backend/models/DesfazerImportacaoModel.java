package br.com.oxegastei.backend.models;

public class DesfazerImportacaoModel {
    public int quantidadeRemovidos;
    /** Contas que voltaram a aguardar liquidação. */
    public int quantidadeReabertos;
    /** Despesas e receitas que a importação tinha criado. */
    public int quantidadeExcluidos;
    /** Liquidados de novo pelo usuário depois da importação; ficam como estão. */
    public int quantidadePreservados;
}
