package br.com.oxegastei.backend.infra;

import br.com.oxegastei.backend.helper.RespostaApiHelper;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

@Provider
public class SecurityApiExceptionMapper implements ExceptionMapper<SecurityException> {

    @Override
    public Response toResponse(SecurityException exception) {
        boolean proibido = exception instanceof io.quarkus.security.ForbiddenException;
        if (proibido) {
            return Response.status(Response.Status.FORBIDDEN)
                    .type(MediaType.APPLICATION_JSON_TYPE)
                    .entity(RespostaApiHelper.erroPermissao())
                    .build();
        }

        return Response.status(Response.Status.UNAUTHORIZED)
                .type(MediaType.APPLICATION_JSON_TYPE)
                .entity(RespostaApiHelper.erroAutenticacao())
                .build();
    }
}
