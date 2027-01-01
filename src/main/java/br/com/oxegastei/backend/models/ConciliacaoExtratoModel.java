package br.com.oxegastei.backend.models;

import java.util.List;

public class ConciliacaoExtratoModel {
    public List<Item> itens;
    /** Guarda a ligação para sugerir nos próximos meses. O padrão é verdadeiro. */
    public Boolean lembrar;

    public static class Item {
        public String idLancamento;
        public String idRegistro;
        /** Opcional quando a conta ou a sugestão aprendida já definem a forma. */
        public String idFormaLancamento;
        /** Troca o valor previsto pelo pago, para contas de valor variável, em vez de juros ou desconto. */
        public Boolean ajustarValor;
    }
}
