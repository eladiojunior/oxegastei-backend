package br.com.oxegastei.backend.models;

import java.util.List;

public class PaginaAcessosUsuarioModel {
    public int pagina;
    public int limite;
    public boolean temProximaPagina;
    public List<AcessoUsuarioModel> acessos;

    public PaginaAcessosUsuarioModel() {
    }

    public PaginaAcessosUsuarioModel(int pagina, int limite, boolean temProximaPagina,
            List<AcessoUsuarioModel> acessos) {
        this.pagina = pagina;
        this.limite = limite;
        this.temProximaPagina = temProximaPagina;
        this.acessos = acessos;
    }
}
