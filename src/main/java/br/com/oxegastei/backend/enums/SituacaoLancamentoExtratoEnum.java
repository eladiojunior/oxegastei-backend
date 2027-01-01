package br.com.oxegastei.backend.enums;

public enum SituacaoLancamentoExtratoEnum {
    /** Aguarda decisão do usuário. */
    PENDENTE,
    /** Ligado a uma despesa ou receita. */
    CONCILIADO,
    /** Transferência entre contas próprias ou aplicação; não entra nos totais. */
    MOVIMENTACAO,
    /** Descartado pelo usuário. */
    IGNORADO
}
