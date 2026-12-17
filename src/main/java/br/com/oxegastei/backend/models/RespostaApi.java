package br.com.oxegastei.backend.models;

import java.util.List;

import jakarta.json.bind.annotation.JsonbNillable;
import jakarta.json.bind.annotation.JsonbPropertyOrder;

@JsonbPropertyOrder({"data", "mensagens"})
@JsonbNillable
public class RespostaApi<T> {
    public T data;
    public List<MensagemApi> mensagens;

    public RespostaApi() {
    }

    public RespostaApi(T data, List<MensagemApi> mensagens) {
        this.data = data;
        this.mensagens = mensagens;
    }
}
