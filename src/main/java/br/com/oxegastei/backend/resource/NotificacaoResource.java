package br.com.oxegastei.backend.resource;

import java.util.concurrent.Callable;

import org.eclipse.microprofile.jwt.JsonWebToken;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import br.com.oxegastei.backend.helper.ResultApiHelper;
import br.com.oxegastei.backend.infra.ServiceException;
import br.com.oxegastei.backend.models.NotificacaoDetalheModel;
import br.com.oxegastei.backend.models.NotificacoesExibidasModel;
import br.com.oxegastei.backend.models.NotificacoesPendentesModel;
import br.com.oxegastei.backend.models.PaginaNotificacoesModel;
import br.com.oxegastei.backend.models.PreferenciaNotificacaoEdicaoModel;
import br.com.oxegastei.backend.models.PreferenciaNotificacaoModel;
import br.com.oxegastei.backend.services.CentralNotificacaoService;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;

@Path("/notificacoes")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@RolesAllowed("usuario")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Notificações", description = "Notificações e preferências de alerta do usuário autenticado.")
public class NotificacaoResource {

    private static final Logger log = LoggerFactory.getLogger(NotificacaoResource.class);

    @Inject
    CentralNotificacaoService central;

    @Inject
    JsonWebToken jwt;

    @GET
    @APIResponse(responseCode = "200", description = "Página de notificações.",
            content = @Content(schema = @Schema(implementation = PaginaNotificacoesModel.class)))
    @APIResponse(responseCode = "400", description = "Parâmetros de paginação inválidos.")
    @Operation(summary = "Listar notificações", description = "Retorna as notificações da mais recente para a mais antiga, inclusive as encerradas.")
    public Response listar(@DefaultValue("0") @QueryParam("pagina") String pagina,
            @DefaultValue("20") @QueryParam("limite") String limite) {
        return responder(() -> central.listar(jwt.getSubject(), pagina, limite));
    }

    @GET
    @Path("/pendentes")
    @APIResponse(responseCode = "200", description = "Notificações ativas ainda não exibidas.",
            content = @Content(schema = @Schema(implementation = NotificacoesPendentesModel.class)))
    @Operation(summary = "Listar notificações pendentes de exibição", description = "Retorna até 20 notificações e os totais de pendentes e de não lidas.")
    public Response listarPendentes() {
        return responder(() -> central.listarPendentes(jwt.getSubject()));
    }

    @POST
    @Path("/exibidas")
    @APIResponse(responseCode = "200", description = "Exibição confirmada.")
    @APIResponse(responseCode = "400", description = "Lista de identificadores inválida.")
    @Operation(summary = "Confirmar exibição", description = "Evita que as notificações informadas sejam apresentadas novamente.")
    public Response marcarExibidas(NotificacoesExibidasModel model) {
        return responder(() -> {
            central.marcarExibidas(model, jwt.getSubject());
            return null;
        });
    }

    @GET
    @Path("/{id}")
    @APIResponse(responseCode = "200", description = "Notificação completa.",
            content = @Content(schema = @Schema(implementation = NotificacaoDetalheModel.class)))
    @APIResponse(responseCode = "400", description = "Notificação não encontrada.")
    @Operation(summary = "Obter notificação", description = "Inclui a situação atual do lançamento. Não marca a notificação como lida.")
    public Response obter(@PathParam("id") String id) {
        return responder(() -> central.obter(id, jwt.getSubject()));
    }

    @PUT
    @Path("/{id}/leitura")
    @APIResponse(responseCode = "200", description = "Notificação marcada como lida.")
    @APIResponse(responseCode = "400", description = "Notificação não encontrada.")
    @Operation(summary = "Marcar notificação como lida")
    public Response marcarLida(@PathParam("id") String id) {
        return responder(() -> {
            central.marcarLida(id, jwt.getSubject());
            return null;
        });
    }

    @PUT
    @Path("/leitura")
    @APIResponse(responseCode = "200", description = "Notificações marcadas como lidas.")
    @Operation(summary = "Marcar todas as notificações como lidas")
    public Response marcarTodasLidas() {
        return responder(() -> {
            central.marcarTodasLidas(jwt.getSubject());
            return null;
        });
    }

    @GET
    @Path("/preferencias")
    @APIResponse(responseCode = "200", description = "Preferências atuais ou padrão.",
            content = @Content(schema = @Schema(implementation = PreferenciaNotificacaoModel.class)))
    @Operation(summary = "Obter preferências de alerta")
    public Response obterPreferencias() {
        return responder(() -> central.obterPreferencias(jwt.getSubject()));
    }

    @PUT
    @Path("/preferencias")
    @APIResponse(responseCode = "200", description = "Preferências atualizadas.",
            content = @Content(schema = @Schema(implementation = PreferenciaNotificacaoModel.class)))
    @APIResponse(responseCode = "400", description = "Preferência fora das opções permitidas.")
    @Operation(summary = "Alterar preferências de alerta", description = "Valores ausentes mantêm a configuração atual.")
    public Response alterarPreferencias(PreferenciaNotificacaoEdicaoModel model) {
        return responder(() -> central.alterarPreferencias(model, jwt.getSubject()));
    }

    private Response responder(Callable<Object> operacao) {
        try {
            return Response.ok(operacao.call()).build();
        } catch (ServiceException regra) {
            return Response.status(Status.BAD_REQUEST).entity(ResultApiHelper.toResponseRegra(regra)).build();
        } catch (Exception erro) {
            log.error("Erro ao processar notificações do usuário.", erro);
            return Response.serverError().entity(ResultApiHelper.toResponseErro(erro)).build();
        }
    }
}
