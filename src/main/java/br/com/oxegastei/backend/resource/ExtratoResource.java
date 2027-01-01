package br.com.oxegastei.backend.resource;

import org.eclipse.microprofile.jwt.JsonWebToken;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.jboss.resteasy.reactive.RestForm;
import org.jboss.resteasy.reactive.multipart.FileUpload;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import br.com.oxegastei.backend.helper.ResultApiHelper;
import br.com.oxegastei.backend.infra.ServiceException;
import br.com.oxegastei.backend.models.ClassificacaoExtratoModel;
import br.com.oxegastei.backend.models.ConciliacaoExtratoModel;
import br.com.oxegastei.backend.services.ConciliacaoService;
import br.com.oxegastei.backend.services.DesfazerImportacaoService;
import br.com.oxegastei.backend.services.TransferenciaService;
import br.com.oxegastei.backend.models.TransferenciasModel;
import br.com.oxegastei.backend.services.ExtratoService;
import br.com.oxegastei.backend.services.PendenciaExtratoService;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@Path("/extratos")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed("usuario")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Extratos", description = "Importação de extratos bancários no formato OFX.")
public class ExtratoResource {

    private static final Logger log = LoggerFactory.getLogger(ExtratoResource.class);

    @Inject
    ExtratoService extratos;

    @Inject
    JsonWebToken jwt;

    @Inject
    PendenciaExtratoService pendencias;

    @Inject
    ConciliacaoService conciliacoes;

    @Inject
    TransferenciaService transferencias;

    @Inject
    DesfazerImportacaoService desfazer;

    @FunctionalInterface
    private interface Acao {
        Object executar() throws ServiceException;
    }

    @POST
    @Path("/previa")
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @APIResponse(responseCode = "200", description = "Conteúdo do arquivo e conta identificada.")
    @APIResponse(responseCode = "400", description = "Arquivo inválido ou não suportado.")
    @Operation(summary = "Conferir extrato", description = "Lê o arquivo OFX sem gravar nada.")
    public Response previa(@RestForm("arquivo") FileUpload arquivo) {
        return responder(() -> extratos.previa(caminho(arquivo), jwt.getSubject()));
    }

    @POST
    @Path("/importacoes")
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @APIResponse(responseCode = "200", description = "Lançamentos novos registrados como pendentes.")
    @APIResponse(responseCode = "400", description = "Arquivo inválido ou dados da conta incompletos.")
    @Operation(summary = "Importar extrato", description = "Registra os lançamentos ainda não importados e, se preciso, a conta corrente.")
    public Response importar(@RestForm("arquivo") FileUpload arquivo,
            @RestForm("idContaCorrente") String idContaCorrente,
            @RestForm("nomeTitularConta") String nomeTitularConta,
            @RestForm("numeroAgencia") String numeroAgencia) {
        return responder(() -> extratos.importar(caminho(arquivo), idContaCorrente, nomeTitularConta,
                numeroAgencia, jwt.getSubject()));
    }

    @GET
    @Path("/importacoes")
    @APIResponse(responseCode = "200", description = "Importações do usuário, da mais recente para a mais antiga.")
    @Operation(summary = "Listar importações")
    public Response listar() {
        return responder(() -> extratos.listar(jwt.getSubject()));
    }

    @GET
    @Path("/pendencias")
    @APIResponse(responseCode = "200", description = "Lançamentos pendentes agrupados por contraparte, com sugestão aprendida.")
    @Operation(summary = "Listar pendências")
    public Response listarPendencias(@QueryParam("idContaCorrente") String idContaCorrente) {
        return responder(() -> pendencias.listar(idContaCorrente, jwt.getSubject()));
    }

    @POST
    @Path("/pendencias/classificacao")
    @Consumes(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", description = "Lançamentos classificados.")
    @APIResponse(responseCode = "400", description = "Regra de negócio não atendida.")
    @Operation(summary = "Classificar pendências", description = "Cria a despesa ou receita liquidada, marca como movimentação ou ignora.")
    public Response classificar(ClassificacaoExtratoModel pedido) {
        if (pedido == null) {
            return Response.status(Response.Status.BAD_REQUEST).entity("Dados da classificação não informados.").build();
        }
        return responder(() -> pendencias.classificar(pedido, jwt.getSubject()));
    }

    @GET
    @Path("/conciliacoes")
    @APIResponse(responseCode = "200", description = "Pendentes que podem liquidar contas em aberto.")
    @Operation(summary = "Sugerir conciliações", description = "Não altera nada.")
    public Response sugerirConciliacoes(@QueryParam("idContaCorrente") String idContaCorrente) {
        return responder(() -> conciliacoes.listar(idContaCorrente, jwt.getSubject()));
    }

    @POST
    @Path("/conciliacoes")
    @Consumes(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", description = "Contas liquidadas na data do extrato.")
    @APIResponse(responseCode = "400", description = "Regra de negócio não atendida.")
    @Operation(summary = "Confirmar conciliações")
    public Response conciliar(ConciliacaoExtratoModel pedido) {
        if (pedido == null) {
            return Response.status(Response.Status.BAD_REQUEST).entity("Dados da conciliação não informados.").build();
        }
        return responder(() -> conciliacoes.conciliar(pedido, jwt.getSubject()));
    }

    @DELETE
    @Path("/importacoes/{id}")
    @APIResponse(responseCode = "200", description = "Importação desfeita.")
    @APIResponse(responseCode = "400", description = "Importação não encontrada.")
    @Operation(summary = "Desfazer importação", description = "Remove as linhas e reverte o que a importação liquidou ou criou.")
    public Response desfazerImportacao(@PathParam("id") String id) {
        return responder(() -> desfazer.desfazer(id, jwt.getSubject()));
    }

    @GET
    @Path("/transferencias")
    @APIResponse(responseCode = "200", description = "Saídas e entradas iguais entre contas próprias.")
    @Operation(summary = "Sugerir transferências", description = "Não altera nada.")
    public Response sugerirTransferencias() {
        return responder(() -> transferencias.listar(jwt.getSubject()));
    }

    @POST
    @Path("/transferencias")
    @Consumes(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", description = "Os dois lados marcados como movimentação.")
    @APIResponse(responseCode = "400", description = "Par inválido.")
    @Operation(summary = "Confirmar transferências")
    public Response confirmarTransferencias(TransferenciasModel.Confirmacao pedido) {
        if (pedido == null) {
            return Response.status(Response.Status.BAD_REQUEST).entity("Dados da transferência não informados.").build();
        }
        return responder(() -> transferencias.confirmar(pedido, jwt.getSubject()));
    }

    private static java.nio.file.Path caminho(FileUpload arquivo) {
        return arquivo == null ? null : arquivo.uploadedFile();
    }

    private Response responder(Acao acao) {
        try {
            return Response.ok(acao.executar()).build();
        } catch (ServiceException regra) {
            return Response.status(Response.Status.BAD_REQUEST).entity(ResultApiHelper.toResponseRegra(regra)).build();
        } catch (BadRequestException erro) {
            return Response.status(Response.Status.BAD_REQUEST).entity("Identificador invalido").build();
        } catch (Exception erro) {
            // A mensagem da exceção pode repetir dados do extrato, por isso só o tipo vai para o log.
            log.error("Falha na operação de extrato: {}", erro.getClass().getName());
            return Response.serverError().entity(ResultApiHelper.toResponseErro(erro)).build();
        }
    }
}
