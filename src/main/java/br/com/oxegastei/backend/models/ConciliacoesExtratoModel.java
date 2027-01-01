package br.com.oxegastei.backend.models;

import java.math.BigDecimal;
import java.util.List;

public class ConciliacoesExtratoModel {
    public List<Item> itens;

    /** Um lançamento pendente e as contas que ele pode estar pagando. */
    public static class Item {
        public String idLancamento;
        public String idContaCorrente;
        public String tipo;
        public String data;
        public BigDecimal valor;
        public String nome;
        /** Preenchido somente quando há uma única correspondência forte e sem disputa. */
        public String idRegistroPreSelecionado;
        public List<Candidato> candidatos;
    }

    public static class Candidato {
        /** ID da despesa ou receita mensal. */
        public String idRegistro;
        public String descricao;
        public String dataPrevista;
        public BigDecimal valorPrevisto;
        /** Valor do extrato menos o previsto. */
        public BigDecimal diferenca;
        public String confianca;
        public String idFormaLancamento;
    }
}
