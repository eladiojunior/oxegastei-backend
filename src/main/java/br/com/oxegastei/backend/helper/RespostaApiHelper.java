package br.com.oxegastei.backend.helper;

import java.util.List;

import br.com.oxegastei.backend.models.MensagemApi;
import br.com.oxegastei.backend.models.RespostaApi;
import br.com.oxegastei.backend.models.TipoMensagemApi;

public final class RespostaApiHelper {

    private RespostaApiHelper() {
    }

    public static RespostaApi<Object> sucesso(Object data) {
        String mensagem = data instanceof String texto && !texto.isBlank()
                ? texto
                : CatalogoMensagensApi.INF_0001_MENSAGEM;
        Object retorno = data instanceof String ? null : data;
        return criar(retorno, TipoMensagemApi.INFO,
                CatalogoMensagensApi.INF_0001_CODIGO, mensagem);
    }

    public static RespostaApi<Void> erroNegocio(String mensagem) {
        return erroNegocio(CatalogoMensagensApi.ERRO_NEGOCIO_NAO_CATALOGADO.codigo(), mensagem);
    }

    public static RespostaApi<Void> erroNegocio(String codigo, String mensagem) {
        return criar(null, TipoMensagemApi.ERRO, codigo,
                mensagem == null || mensagem.isBlank()
                        ? CatalogoMensagensApi.ERRO_NEGOCIO_NAO_CATALOGADO.mensagem()
                        : mensagem);
    }

    public static RespostaApi<Void> erroInterno() {
        return erroCatalogado(CatalogoMensagensApi.ERRO_INTERNO);
    }

    public static RespostaApi<Void> erroAutenticacao() {
        return erroCatalogado(CatalogoMensagensApi.ERRO_AUTENTICACAO);
    }

    public static RespostaApi<Void> erroPermissao() {
        return erroCatalogado(CatalogoMensagensApi.ERRO_PERMISSAO);
    }

    private static RespostaApi<Void> erroCatalogado(CatalogoMensagensApi.MensagemCatalogada mensagem) {
        return criar(null, TipoMensagemApi.ERRO, mensagem.codigo(), mensagem.mensagem());
    }

    private static <T> RespostaApi<T> criar(T data, TipoMensagemApi tipo, String codigo, String mensagem) {
        return new RespostaApi<>(data, List.of(new MensagemApi(tipo, codigo, mensagem)));
    }
}
