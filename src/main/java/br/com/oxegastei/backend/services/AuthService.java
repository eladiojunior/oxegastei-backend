package br.com.oxegastei.backend.services;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Set;
import java.time.format.DateTimeFormatter;

import org.bson.Document;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;

import br.com.oxegastei.backend.entites.UsuarioEntity;
import br.com.oxegastei.backend.enums.CanalAcessoEnum;
import br.com.oxegastei.backend.enums.TipoSituacaoEnum;
import br.com.oxegastei.backend.helper.UtilHelper;
import br.com.oxegastei.backend.infra.ServiceException;
import br.com.oxegastei.backend.helper.CatalogoMensagensApi;
import br.com.oxegastei.backend.models.LoginRequest;
import br.com.oxegastei.backend.models.LoginResponse;
import br.com.oxegastei.backend.models.SolicitarCodigoLoginRequest;
import io.smallrye.jwt.build.Jwt;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
public class AuthService {

    private static final int MAX_TENTATIVAS_SENHA = 3;
    private static final String COLECAO_USUARIOS = "tb_usuario_sistema";

    private final Logger log = LoggerFactory.getLogger(AuthService.class);

    @Inject
    MongoClient mongoClient;

    @Inject
    CodigoEmailService codigoEmailService;

    @Inject
    EmailService emailService;

    @Inject
    AcessoUsuarioService acessoUsuarioService;

    @ConfigProperty(name = "quarkus.mongodb.database")
    String banco;

    @ConfigProperty(name = "mp.jwt.verify.issuer", defaultValue = "oxegastei-backend")
    String issuer;

    @ConfigProperty(name = "oxegastei.jwt.expiration.seconds", defaultValue = "3600")
    long expirationSeconds;

    public String solicitarCodigoLogin(SolicitarCodigoLoginRequest request) throws ServiceException {

        if (request == null || request.emailUsuario == null || request.emailUsuario.isBlank()) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0001);
        }

        String email = normalizarEmail(request.emailUsuario);
        UsuarioEntity usuario = buscarUsuario(email);
        if (usuario == null || (usuario.codigoTipoSituacaoUsuario != TipoSituacaoEnum.Ativo.getCodigo()
                && usuario.codigoTipoSituacaoUsuario != TipoSituacaoEnum.Bloqueado.getCodigo())) {
            return "Se o e-mail estiver cadastrado e apto para autenticação, um código será enviado.";
        }

        String codigo = codigoEmailService.gerarCodigo();
        usuario.hashCodigoLoginUsuario = codigoEmailService.gerarHash(email, codigo, "login");
        usuario.expiracaoCodigoLoginUsuario = codigoEmailService.calcularExpiracao();
        usuario.salvar();
        emailService.enviarCodigoLogin(usuario.id.toHexString(), email, codigo);
        return "Se o e-mail estiver cadastrado e apto para autenticação, um código será enviado.";
    }

    public LoginResponse autenticar(LoginRequest request, String ipOrigem) throws ServiceException {
        if (request == null || request.emailUsuario == null || request.emailUsuario.isBlank()) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0002);
        }

        boolean senhaInformada = request.senhaUsuario != null && !request.senhaUsuario.isBlank();
        boolean codigoInformado = request.codigoToken != null && !request.codigoToken.isBlank();
        if (senhaInformada == codigoInformado) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0003);
        }

        CanalAcessoEnum canal;
        try {
            canal = CanalAcessoEnum.parse(request.canalAcesso);
        } catch (IllegalArgumentException erro) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0105, request.canalAcesso);
        }

        String email = normalizarEmail(request.emailUsuario);
        UsuarioEntity usuario = buscarUsuario(email);
        if (usuario == null) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0004);
        }

        if (codigoInformado) {
            return autenticarPorCodigo(usuario, request.codigoToken, ipOrigem, canal);
        }
        return autenticarPorSenha(usuario, request.senhaUsuario, ipOrigem, canal);
    }

    private LoginResponse autenticarPorSenha(UsuarioEntity usuario, String senha, String ipOrigem,
            CanalAcessoEnum canal) throws ServiceException {

        int situacao = usuario.codigoTipoSituacaoUsuario;
        if (situacao == TipoSituacaoEnum.EmValidacao.getCodigo()) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0005);
        }
        if (situacao == TipoSituacaoEnum.Inativo.getCodigo()) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0006);
        }
        if (situacao == TipoSituacaoEnum.Bloqueado.getCodigo()) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0007);
        }
        if (situacao != TipoSituacaoEnum.Ativo.getCodigo()) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0008);
        }

        String hashInformado = UtilHelper.gerarHashPassword(senha, usuario.saltSenhaUsuario);
        boolean senhaValida = usuario.senhaUsuario != null && java.security.MessageDigest.isEqual(
                hashInformado.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                usuario.senhaUsuario.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        if (!senhaValida) {
            registrarFalhaSenha(usuario);
        }

        MongoCollection<Document> usuarios = colecaoUsuarios();
        Document filtroAtivo = new Document("_id", usuario.id)
                .append("codigoTipoSituacaoUsuario", TipoSituacaoEnum.Ativo.getCodigo());

        Document atualizacao = new Document("tentativasLoginSenhaUsuario", 0)
                .append("dataUltimoAcessoUsuario", LocalDateTime.now());
        if (usuarios.updateOne(filtroAtivo, new Document("$set", atualizacao)).getMatchedCount() != 1) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0009);
        }

        //Recuperar o último acesso do usuário ou se não existir definir o atual.
        usuario.dataUltimoAcessoUsuario =
            usuario.dataUltimoAcessoUsuario == null ?
            LocalDateTime.now() : usuario.dataUltimoAcessoUsuario;

        acessoUsuarioService.registrarAcesso(usuario.id.toHexString(), ipOrigem, canal, "SENHA");
        return criarRespostaLogin(usuario);
    }

    private void registrarFalhaSenha(UsuarioEntity usuario) throws ServiceException {
        MongoCollection<Document> usuarios = colecaoUsuarios();
        Document filtroAtivo = new Document("_id", usuario.id)
                .append("codigoTipoSituacaoUsuario", TipoSituacaoEnum.Ativo.getCodigo());
        usuarios.updateOne(filtroAtivo,
                new Document("$inc", new Document("tentativasLoginSenhaUsuario", 1)));

        Document filtroBloqueio = new Document("_id", usuario.id)
                .append("codigoTipoSituacaoUsuario", TipoSituacaoEnum.Ativo.getCodigo())
                .append("tentativasLoginSenhaUsuario", new Document("$gte", MAX_TENTATIVAS_SENHA));
        usuarios.updateOne(filtroBloqueio,
                new Document("$set", new Document("codigoTipoSituacaoUsuario", TipoSituacaoEnum.Bloqueado.getCodigo())));

        UsuarioEntity atualizado = UsuarioEntity.findById(usuario.id);
        if (atualizado != null && atualizado.codigoTipoSituacaoUsuario == TipoSituacaoEnum.Bloqueado.getCodigo()) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0010);
        }

        int tentativas = atualizado == null ? MAX_TENTATIVAS_SENHA : atualizado.tentativasLoginSenhaUsuario;
        int restantes = Math.max(0, MAX_TENTATIVAS_SENHA - tentativas);
        throw new ServiceException(CatalogoMensagensApi.ERR_0011, restantes);
    }

    private LoginResponse autenticarPorCodigo(UsuarioEntity usuario, String codigo, String ipOrigem,
            CanalAcessoEnum canal) throws ServiceException {

        int situacao = usuario.codigoTipoSituacaoUsuario;
        if (situacao == TipoSituacaoEnum.EmValidacao.getCodigo()) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0012);
        }
        if (situacao == TipoSituacaoEnum.Inativo.getCodigo()) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0006);
        }
        if (situacao != TipoSituacaoEnum.Ativo.getCodigo()
                && situacao != TipoSituacaoEnum.Bloqueado.getCodigo()) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0008);
        }
        if (!codigoEmailService.validar(usuario.emailUsuario, codigo, "login",
                usuario.hashCodigoLoginUsuario, usuario.expiracaoCodigoLoginUsuario)) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0013);
        }

        Document filtro = new Document("_id", usuario.id)
                .append("hashCodigoLoginUsuario", usuario.hashCodigoLoginUsuario)
                .append("codigoTipoSituacaoUsuario",
                        new Document("$in", Arrays.asList(
                        TipoSituacaoEnum.Ativo.getCodigo(), TipoSituacaoEnum.Bloqueado.getCodigo()))
                );
        Document alteracoes = new Document("codigoTipoSituacaoUsuario", TipoSituacaoEnum.Ativo.getCodigo())
                .append("isConfirmacaoEmailUsuario", true)
                .append("tentativasLoginSenhaUsuario", 0)
                .append("hashCodigoLoginUsuario", null)
                .append("expiracaoCodigoLoginUsuario", null)
                .append("dataUltimoAcessoUsuario", LocalDateTime.now());
        if (colecaoUsuarios().updateOne(filtro, new Document("$set", alteracoes)).getMatchedCount() != 1) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0014);
        }

        //Recuperar o último acesso do usuário ou se não existir definir o atual.
        usuario.dataUltimoAcessoUsuario =
                usuario.dataUltimoAcessoUsuario == null ?
                        LocalDateTime.now() : usuario.dataUltimoAcessoUsuario;

        acessoUsuarioService.registrarAcesso(
                usuario.id.toHexString(), ipOrigem, canal, "CODIGO_EMAIL");

        return criarRespostaLogin(usuario);
    }

    private LoginResponse criarRespostaLogin(UsuarioEntity usuario) {
        String token = Jwt.issuer(issuer)
                .subject(usuario.id.toHexString())
                .groups(Set.of("usuario"))
                .claim("email", usuario.emailUsuario)
                .claim("nome", usuario.nomeUsuario)
                .claim("dataUltimoAcesso",
                        usuario.dataUltimoAcessoUsuario.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME))
                .expiresIn(Duration.ofSeconds(expirationSeconds))
                .sign();
        log.info("Login realizado para usuário com ID: {}", usuario.id);
        return new LoginResponse(token, expirationSeconds, usuario.nomeUsuario, usuario.emailUsuario);
    }

    private UsuarioEntity buscarUsuario(String email) {
        String regex = "^" + java.util.regex.Pattern.quote(email) + "$";
        return UsuarioEntity.find("{ 'emailUsuario': { '$regex': ?1, '$options': 'i' } }", regex)
                .<UsuarioEntity>firstResult();
    }

    private MongoCollection<Document> colecaoUsuarios() {
        return mongoClient.getDatabase(banco).getCollection(COLECAO_USUARIOS);
    }

    private String normalizarEmail(String email) {
        return email.trim().toLowerCase(java.util.Locale.ROOT);
    }
}
