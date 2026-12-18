package br.com.oxegastei.backend.resource;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import io.vertx.core.http.HttpServerRequest;

import br.com.oxegastei.backend.helper.ResultApiHelper;
import br.com.oxegastei.backend.infra.ServiceException;
import br.com.oxegastei.backend.models.LoginRequest;
import br.com.oxegastei.backend.models.LoginResponse;
import br.com.oxegastei.backend.models.SolicitarCodigoLoginRequest;
import br.com.oxegastei.backend.services.AuthService;
import jakarta.annotation.security.PermitAll;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;

@Path("/auth")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(name = "Autenticação", description = "Operações de autenticação de usuários.")
public class AuthResource {

    private final Logger log = LoggerFactory.getLogger(AuthResource.class);

    @Inject
    AuthService authService;

    @Context
    HttpServerRequest httpRequest;

    @POST
    @Path("/login")
    @PermitAll
    @APIResponse(responseCode = "200", description = "Login realizado com sucesso.",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = LoginResponse.class)))
    @APIResponse(responseCode = "400", description = "Credenciais inválidas ou regra de negócio não atendida.")
    @APIResponse(responseCode = "500", description = "Erro interno ao processar autenticação.")
    @Operation(
            summary = "Autenticar usuário",
            description = "Autentica com e-mail e senha ou com e-mail e código de seis dígitos solicitado em POST /auth/codigo.")
    public Response login(LoginRequest request) {
        try {
            String ipOrigem = httpRequest == null || httpRequest.remoteAddress() == null
                    ? null
                    : httpRequest.remoteAddress().host();
            LoginResponse response = authService.autenticar(request, ipOrigem);
            return Response.ok(response).build();
        } catch (ServiceException regra) {
            return Response.status(Status.BAD_REQUEST).entity(ResultApiHelper.toResponseRegra(regra)).build();
        } catch (jakarta.ws.rs.BadRequestException erro) {
            return Response.status(Status.BAD_REQUEST).entity("Identificador invalido").build();
        } catch (Exception erro) {
            log.error("Erro ao processar autenticação.", erro);
            return Response.serverError().entity(ResultApiHelper.toResponseErro(erro)).build();
        }
    }

    @POST
    @Path("/codigo")
    @PermitAll
    @APIResponse(responseCode = "200", description = "Solicitação processada. Um código será enviado quando o e-mail estiver apto para autenticação.")
    @APIResponse(responseCode = "400", description = "E-mail não informado.")
    @Operation(summary = "Solicitar código de login", description = "Envia um código de seis dígitos ao e-mail de um usuário ativo ou bloqueado.")
    public Response solicitarCodigoLogin(SolicitarCodigoLoginRequest request) {
        try {
            return Response.ok(authService.solicitarCodigoLogin(request)).build();
        } catch (ServiceException regra) {
            return Response.status(Status.BAD_REQUEST).entity(ResultApiHelper.toResponseRegra(regra)).build();
        } catch (Exception erro) {
            log.error("Erro ao solicitar código de login.", erro);
            return Response.serverError().entity(ResultApiHelper.toResponseErro(erro)).build();
        }
    }
}
