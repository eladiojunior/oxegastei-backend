package br.com.oxegastei.backend.models;

public class MensagemApi {
    public TipoMensagemApi tipo;
    public String codigo;
    public String mensagem;

    public MensagemApi() {
    }

    public MensagemApi(TipoMensagemApi tipo, String codigo, String mensagem) {
        this.tipo = tipo;
        this.codigo = codigo;
        this.mensagem = mensagem;
    }
}
