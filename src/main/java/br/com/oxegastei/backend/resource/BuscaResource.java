package br.com.oxegastei.backend.resource;

import org.eclipse.microprofile.jwt.JsonWebToken;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import br.com.oxegastei.backend.helper.ResultApiHelper;
import br.com.oxegastei.backend.infra.ServiceException;
import br.com.oxegastei.backend.models.BuscaLancamentosModel;
import br.com.oxegastei.backend.models.ResultadoBuscaModel;
import br.com.oxegastei.backend.services.BuscaService;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@Path("/busca")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@RolesAllowed("usuario")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Busca", description = "Consulta dos lançamentos mensais do usuário autenticado.")
public class BuscaResource {

    private static final Logger log = LoggerFactory.getLogger(BuscaResource.class);

    @Inject
    BuscaService busca;

    @Inject
    JsonWebToken jwt;

    @POST
    @Path("/lancamentos")
    @RequestBody(required = true, content = @Content(mediaType = MediaType.APPLICATION_JSON,
            schema = @Schema(implementation = BuscaLancamentosModel.class)))
    @APIResponse(responseCode = "200", description = "Página de lançamentos e totais do filtro.",
            content = @Content(schema = @Schema(implementation = ResultadoBuscaModel.class)))
    @APIResponse(responseCode = "400", description = "Filtros inválidos.")
    @Operation(summary = "Buscar lançamentos", description = "Consulta sem efeitos colaterais em despesas e receitas mensais.")
    public Response buscarLancamentos(String corpo) {
        try {
            return Response.ok(busca.buscar(corpo, jwt.getSubject())).build();
        } catch (ServiceException regra) {
            return Response.status(Response.Status.BAD_REQUEST).entity(ResultApiHelper.toResponseRegra(regra)).build();
        } catch (Exception erro) {
            // A mensagem da exceção pode repetir os filtros, por isso só o tipo vai para o log.
            log.error("Falha na busca de lançamentos: {}", erro.getClass().getName());
            return Response.serverError().entity(ResultApiHelper.toResponseErro(erro)).build();
        }
    }
}
