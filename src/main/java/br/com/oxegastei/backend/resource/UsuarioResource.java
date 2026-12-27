package br.com.oxegastei.backend.resource;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import br.com.oxegastei.backend.helper.ResultApiHelper;
import br.com.oxegastei.backend.infra.ServiceException;
import br.com.oxegastei.backend.models.UsuarioEdicaoModel;
import br.com.oxegastei.backend.models.CodigoEmailRequest;
import br.com.oxegastei.backend.services.UsuarioService;
import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import org.eclipse.microprofile.jwt.JsonWebToken;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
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

@Path("/usuarios")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(name = "Usuários", description = "Operações de gerenciamento de usuários do sistema.")
public class UsuarioResource {

    private final Logger log = LoggerFactory.getLogger(UsuarioResource.class);

    @Inject
    UsuarioService usuarioService;

    @Inject JsonWebToken jwt;

    private String idUsuarioLogado() { return jwt.getSubject(); }

    @GET
    @RolesAllowed("usuario")
    @SecurityRequirement(name = "bearerAuth")
    @APIResponse(responseCode = "200", description = "Lista o usuário autenticado.")
    @Operation(summary = "Listar usuários", description = "Retorna apenas o usuário autenticado.")
    public Response listar() {
        try {
            return Response.ok(usuarioService.listarUsuarios(idUsuarioLogado())).build();
        } catch (jakarta.ws.rs.BadRequestException erro) {
            return Response.status(Status.BAD_REQUEST).entity("Identificador invalido").build();
        } catch (Exception erro) {
            return Response.serverError().entity(ResultApiHelper.toResponseErro(erro)).build();
        }
    }

    @GET
    @Path("/acessos")
    @RolesAllowed("usuario")
    @SecurityRequirement(name = "bearerAuth")
    @APIResponse(responseCode = "200", description = "Histórico de acessos do usuário autenticado.")
    @APIResponse(responseCode = "400", description = "Parâmetros de paginação inválidos.")
    @APIResponse(responseCode = "500", description = "Erro ao recuperar o histórico de acessos.")
    @Operation(summary = "Listar acessos do usuário", description = "Retorna os acessos do usuário autenticado, do mais recente para o mais antigo.")
    public Response listarAcessos(
            @DefaultValue("0") @QueryParam("pagina") String pagina,
            @DefaultValue("20") @QueryParam("limite") String limite) {
        try {
            return Response.ok(usuarioService.listarAcessosUsuario(idUsuarioLogado(), pagina, limite)).build();
        } catch (ServiceException regra) {
            return Response.status(Status.BAD_REQUEST).entity(ResultApiHelper.toResponseRegra(regra)).build();
        } catch (Exception erro) {
            log.error("Erro ao recuperar histórico de acessos do usuário.", erro);
            return Response.serverError().entity(ResultApiHelper.toResponseErro(erro)).build();
        }
    }

    @GET
    @Path("/comunicacoes-email")
    @RolesAllowed("usuario")
    @SecurityRequirement(name = "bearerAuth")
    @APIResponse(responseCode = "200", description = "Comunicações por e-mail destinadas ao usuário autenticado.")
    @APIResponse(responseCode = "400", description = "Parâmetros de paginação inválidos.")
    @APIResponse(responseCode = "500", description = "Erro ao recuperar as comunicações por e-mail.")
    @Operation(summary = "Listar comunicações por e-mail", description = "Retorna as comunicações enviadas ao e-mail cadastrado na conta autenticada, da mais recente para a mais antiga.")
    public Response listarComunicacoesEmail(
            @DefaultValue("0") @QueryParam("pagina") String pagina,
            @DefaultValue("20") @QueryParam("limite") String limite) {
        try {
            return Response.ok(usuarioService.listarComunicacoesEmailUsuario(
                    idUsuarioLogado(), pagina, limite)).build();
        } catch (ServiceException regra) {
            return Response.status(Status.BAD_REQUEST).entity(ResultApiHelper.toResponseRegra(regra)).build();
        } catch (Exception erro) {
            log.error("Erro ao recuperar comunicações por e-mail do usuário.", erro);
            return Response.serverError().entity(ResultApiHelper.toResponseErro(erro)).build();
        }
    }

    @GET
    @RolesAllowed("usuario")
    @SecurityRequirement(name = "bearerAuth")
    @Path("/{id}")
    @APIResponse(responseCode = "200", description = "Usuário recuperado com sucesso.")
    @APIResponse(responseCode = "400", description = "Usuário não encontrado.")
    @Operation(summary = "Obter usuário", description = "Recupera um usuário pelo seu ID.")
    public Response obter(@PathParam("id") String id) {
        try {
            return Response.ok(usuarioService.obterUsuario(id, idUsuarioLogado())).build();
        } catch (ServiceException regra) {
            return Response.status(Status.BAD_REQUEST).entity(ResultApiHelper.toResponseRegra(regra)).build();
        } catch (jakarta.ws.rs.BadRequestException erro) {
            return Response.status(Status.BAD_REQUEST).entity("Identificador invalido").build();
        } catch (Exception erro) {
            return Response.serverError().entity(ResultApiHelper.toResponseErro(erro)).build();
        }
    }

    @POST
    @PermitAll
    @APIResponse(responseCode = "200", description = "Usuário registrado com sucesso.")
    @APIResponse(responseCode = "400", description = "Regra de negócio não atendida.")
    @APIResponse(responseCode = "500", description = "Erro ao registrar usuário.")
    @Operation(summary = "Registrar usuário", description = "Cria um novo usuário no sistema. Este endpoint é público e não requer autenticação.")
    public Response registrar(UsuarioEdicaoModel model) {
        try {
            return Response.ok(usuarioService.registrarUsuario(model)).build();
        } catch (ServiceException regra) {
            return Response.status(Status.BAD_REQUEST).entity(ResultApiHelper.toResponseRegra(regra)).build();
        } catch (jakarta.ws.rs.BadRequestException erro) {
            return Response.status(Status.BAD_REQUEST).entity("Identificador invalido").build();
        } catch (Exception erro) {
            log.error("Erro ao registrar usuário.", erro);
            return Response.serverError().entity(ResultApiHelper.toResponseErro(erro)).build();
        }
    }

    @PUT
    @Path("/ativar")
    @PermitAll
    @APIResponse(responseCode = "200", description = "E-mail validado e usuário ativado.")
    @APIResponse(responseCode = "400", description = "E-mail ou código de ativação inválido ou expirado.")
    @Operation(summary = "Ativar usuário", description = "Valida o código de seis dígitos enviado ao e-mail no cadastro.")
    public Response ativar(CodigoEmailRequest request) {
        try {
            usuarioService.ativarUsuario(request);
            return Response.ok().build();
        } catch (ServiceException regra) {
            return Response.status(Status.BAD_REQUEST).entity(ResultApiHelper.toResponseRegra(regra)).build();
        } catch (Exception erro) {
            log.error("Erro ao ativar usuário.", erro);
            return Response.serverError().entity(ResultApiHelper.toResponseErro(erro)).build();
        }
    }

    @PUT
    @RolesAllowed("usuario")
    @SecurityRequirement(name = "bearerAuth")
    @Path("/{id}")
    @APIResponse(responseCode = "200", description = "Usuário alterado com sucesso.")
    @APIResponse(responseCode = "400", description = "Regra de negócio não atendida.")
    @APIResponse(responseCode = "500", description = "Erro ao alterar usuário.")
    @Operation(summary = "Alterar usuário", description = "Atualiza os dados de um usuário existente.")
    public Response alterar(@PathParam("id") String id, UsuarioEdicaoModel model) {
        try {
            return Response.ok(usuarioService.alterarUsuario(id, model, idUsuarioLogado())).build();
        } catch (ServiceException regra) {
            return Response.status(Status.BAD_REQUEST).entity(ResultApiHelper.toResponseRegra(regra)).build();
        } catch (jakarta.ws.rs.BadRequestException erro) {
            return Response.status(Status.BAD_REQUEST).entity("Identificador invalido").build();
        } catch (Exception erro) {
            log.error("Erro ao alterar usuário.", erro);
            return Response.serverError().entity(ResultApiHelper.toResponseErro(erro)).build();
        }
    }

    @DELETE
    @RolesAllowed("usuario")
    @SecurityRequirement(name = "bearerAuth")
    @Path("/{id}")
    @APIResponse(responseCode = "200", description = "Usuário inativado com sucesso.")
    @APIResponse(responseCode = "400", description = "Usuário não encontrado.")
    @APIResponse(responseCode = "500", description = "Erro ao excluir usuário.")
    @Operation(summary = "Excluir usuário", description = "Inativa um usuário pelo seu ID.")
    public Response excluir(@PathParam("id") String id) {
        try {
            usuarioService.excluirUsuario(id, idUsuarioLogado());
            return Response.ok().build();
        } catch (ServiceException regra) {
            return Response.status(Status.BAD_REQUEST).entity(ResultApiHelper.toResponseRegra(regra)).build();
        } catch (jakarta.ws.rs.BadRequestException erro) {
            return Response.status(Status.BAD_REQUEST).entity("Identificador invalido").build();
        } catch (Exception erro) {
            log.error("Erro ao excluir usuário.", erro);
            return Response.serverError().entity(ResultApiHelper.toResponseErro(erro)).build();
        }
    }
}
