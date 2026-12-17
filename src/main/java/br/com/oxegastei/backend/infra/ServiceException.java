package br.com.oxegastei.backend.infra;

import br.com.oxegastei.backend.helper.CatalogoMensagensApi.MensagemCatalogada;

public class ServiceException extends Exception {
    private final String codigo;

    public ServiceException(MensagemCatalogada mensagem, Object... parametros) {
        super(mensagem.formatar(parametros));
        this.codigo = mensagem.codigo();
    }

    public String getCodigo() {
        return codigo;
    }
}
