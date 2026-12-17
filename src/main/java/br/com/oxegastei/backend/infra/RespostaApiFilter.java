package br.com.oxegastei.backend.infra;

import java.io.StringReader;

import br.com.oxegastei.backend.helper.CatalogoMensagensApi;
import br.com.oxegastei.backend.helper.RespostaApiHelper;
import br.com.oxegastei.backend.models.RespostaApi;
import jakarta.json.Json;
import jakarta.json.JsonObject;
import jakarta.json.JsonReader;
import jakarta.json.JsonValue;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.ext.Provider;
import jakarta.annotation.Priority;

@Provider
@Priority(Priorities.USER)
public class RespostaApiFilter implements ContainerResponseFilter {

    private static final String PREFIXO_API = "/api/v1/";

    @Override
    public void filter(ContainerRequestContext request, ContainerResponseContext response) {
        String caminho = request.getUriInfo().getRequestUri().getPath();
        if (!caminho.startsWith(PREFIXO_API)) {
            return;
        }

        int status = response.getStatus();
        Object entidade = response.getEntity();
        if (entidade instanceof RespostaApi<?>) {
            response.getHeaders().putSingle(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON);
            return;
        }

        if (status == 204) {
            response.setStatus(200);
            status = 200;
        }

        if (status >= 200 && status < 300) {
            response.setEntity(RespostaApiHelper.sucesso(entidade));
        } else if (status == 401) {
            response.setEntity(RespostaApiHelper.erroAutenticacao());
        } else if (status == 403) {
            response.setEntity(RespostaApiHelper.erroPermissao());
        } else if (status >= 500) {
            response.setEntity(RespostaApiHelper.erroInterno());
        } else if (status >= 400) {
            response.setEntity(RespostaApiHelper.erroNegocio(extrairMensagem(entidade)));
        } else {
            return;
        }

        response.getHeaders().putSingle(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON);
    }

    private String extrairMensagem(Object entidade) {
        if (entidade == null) {
            return CatalogoMensagensApi.ERRO_NEGOCIO_NAO_CATALOGADO.mensagem();
        }
        String texto = entidade.toString();
        try (JsonReader reader = Json.createReader(new StringReader(texto))) {
            JsonValue valor = reader.readValue();
            if (valor.getValueType() == JsonValue.ValueType.OBJECT) {
                JsonObject objeto = valor.asJsonObject();
                if (objeto.containsKey("message") && !objeto.isNull("message")) {
                    return objeto.getString("message");
                }
            }
        } catch (RuntimeException ignorado) {
            // Respostas antigas podem conter texto simples em vez de JSON.
        }
        return texto.isBlank() ? CatalogoMensagensApi.ERRO_NEGOCIO_NAO_CATALOGADO.mensagem() : texto;
    }
}
