package br.com.oxegastei.backend.models;

import java.util.List;

public class ClassificacaoExtratoModel {
    public List<String> idsLancamentos;
    /** CLASSIFICAR, MOVIMENTACAO ou IGNORAR. */
    public String acao;
    /** Obrigatórios apenas para CLASSIFICAR. */
    public String idNaturezaConta;
    public String idFormaLancamento;
    /** Opcional; o padrão é o nome da contraparte. */
    public String descricao;
    /** Cria também a despesa ou receita fixa; exige no máximo um lançamento por mês. */
    public Boolean recorrente;
    /** Guarda a decisão como sugestão para os próximos. O padrão é verdadeiro. */
    public Boolean lembrar;
}
