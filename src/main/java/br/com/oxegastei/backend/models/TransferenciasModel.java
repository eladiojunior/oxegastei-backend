package br.com.oxegastei.backend.models;

import java.util.List;

public class TransferenciasModel {
    public List<Par> pares;

    public static class Par {
        public PendenciasExtratoModel.Lancamento saida;
        public PendenciasExtratoModel.Lancamento entrada;
        /** Nenhum dos dois lados tem outro par possível. */
        public boolean preSelecionado;
    }

    public static class Confirmacao {
        public List<Escolha> pares;
    }

    public static class Escolha {
        public String idSaida;
        public String idEntrada;
    }
}
