package br.com.oxegastei.backend.models;

import java.util.List;

public class ResultadoBuscaModel {
    public int pagina;
    public int limite;
    public boolean temProximaPagina;
    public long totalRegistros;
    public TotaisBuscaModel totais;
    public List<LancamentoBuscaModel> lancamentos;
}
