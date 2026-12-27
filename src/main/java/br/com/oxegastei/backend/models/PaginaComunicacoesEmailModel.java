package br.com.oxegastei.backend.models;

import java.util.List;

public class PaginaComunicacoesEmailModel {
    public int pagina;
    public int limite;
    public boolean temProximaPagina;
    public List<ComunicacaoEmailModel> comunicacoes;

    public PaginaComunicacoesEmailModel() {
    }

    public PaginaComunicacoesEmailModel(int pagina, int limite, boolean temProximaPagina,
            List<ComunicacaoEmailModel> comunicacoes) {
        this.pagina = pagina;
        this.limite = limite;
        this.temProximaPagina = temProximaPagina;
        this.comunicacoes = comunicacoes;
    }
}
