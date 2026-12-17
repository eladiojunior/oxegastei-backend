package br.com.oxegastei.backend.helper;

import br.com.oxegastei.backend.infra.ServiceException;
import br.com.oxegastei.backend.models.RespostaApi;

public final class ResultApiHelper {

    private ResultApiHelper() {
    }

    public static RespostaApi<Void> toResponseErro(Exception erro) {
        return RespostaApiHelper.erroInterno();
    }

    public static RespostaApi<Void> toResponseRegra(ServiceException regra) {
        return RespostaApiHelper.erroNegocio(regra.getCodigo(), regra.getMessage());
    }
}
