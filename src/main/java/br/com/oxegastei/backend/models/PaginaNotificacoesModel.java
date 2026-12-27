package br.com.oxegastei.backend.models;

import java.util.List;

public class PaginaNotificacoesModel {
    public int pagina;
    public int limite;
    public boolean temProximaPagina;
    public List<NotificacaoModel> notificacoes;
}
