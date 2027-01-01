package br.com.oxegastei.backend.models;

import java.math.BigDecimal;
import java.util.List;

public class PendenciasExtratoModel {
    public int quantidadeLancamentos;
    public List<Grupo> grupos;

    /** Lançamentos da mesma contraparte e do mesmo sentido, para decidir de uma vez. */
    public static class Grupo {
        public String nome;
        /** DESPESA para saídas e RECEITA para entradas. */
        public String tipo;
        public int quantidade;
        public BigDecimal valorTotal;
        public Sugestao sugestao;
        public List<Lancamento> lancamentos;
    }

    public static class Sugestao {
        public String acao;
        public String idNaturezaConta;
        public String idFormaLancamento;
    }

    public static class Lancamento {
        public String idLancamento;
        public String idContaCorrente;
        public String data;
        public BigDecimal valor;
        public String descricao;
        /** Há conta aguardando que este lançamento pode pagar: prefira conciliar a classificar. */
        public boolean possuiConciliacao;
        /** Há entrada ou saída igual em outra conta própria. */
        public boolean possuiTransferencia;
    }
}
