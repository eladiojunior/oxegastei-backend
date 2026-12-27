package br.com.oxegastei.backend.services;

import static br.com.oxegastei.backend.helper.Identificadores.oid;

import java.time.ZoneId;
import java.util.List;
import java.util.stream.Collectors;

import br.com.oxegastei.backend.entites.UsuarioEntity;
import br.com.oxegastei.backend.entites.FormaLancamentoEntity;
import br.com.oxegastei.backend.entites.NaturezaContaEntity;
import br.com.oxegastei.backend.enums.TipoSituacaoEnum;
import br.com.oxegastei.backend.helper.MapperHelper;
import br.com.oxegastei.backend.helper.UtilHelper;
import br.com.oxegastei.backend.infra.ServiceException;
import br.com.oxegastei.backend.helper.CatalogoMensagensApi;
import br.com.oxegastei.backend.models.UsuarioEdicaoModel;
import br.com.oxegastei.backend.models.UsuarioModel;
import br.com.oxegastei.backend.models.CodigoEmailRequest;
import br.com.oxegastei.backend.models.PaginaAcessosUsuarioModel;
import br.com.oxegastei.backend.models.PaginaComunicacoesEmailModel;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;
import org.bson.Document;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@ApplicationScoped
public class UsuarioService {

    private static final Logger LOG = LoggerFactory.getLogger(UsuarioService.class);

    @Inject
    CodigoEmailService codigoEmailService;

    @Inject
    EmailService emailService;

    @Inject
    RegistroEnvioEmailService registroEnvioEmailService;

    @Inject
    AcessoUsuarioService acessoUsuarioService;

    @Inject
    MongoClient mongoClient;

    @ConfigProperty(name = "quarkus.mongodb.database")
    String banco;

    public List<UsuarioModel> listarUsuarios(String idUsuario) {
        return UsuarioEntity.<UsuarioEntity>find("{ '_id': ?1 }", oid(idUsuario)).list()
            .stream()
            .map(this::mapearUsuario)
            .collect(Collectors.toList());
    }

    public UsuarioModel obterUsuario(String id, String idUsuario) throws ServiceException {
        UsuarioEntity entity = id.equals(idUsuario) ? UsuarioEntity.findById(oid(id)) : null;
        if (entity == null) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0089, id);
        }
        return mapearUsuario(entity);
    }

    public PaginaAcessosUsuarioModel listarAcessosUsuario(String idUsuario, String pagina, String limite)
            throws ServiceException {
        return acessoUsuarioService.listarAcessosUsuario(idUsuario, pagina, limite);
    }

    public PaginaComunicacoesEmailModel listarComunicacoesEmailUsuario(String idUsuario, String pagina,
            String limite) throws ServiceException {
        UsuarioEntity usuario = UsuarioEntity.findById(oid(idUsuario));
        if (usuario == null) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0089, idUsuario);
        }
        return registroEnvioEmailService.listarComunicacoes(idUsuario, pagina, limite);
    }

    public UsuarioModel registrarUsuario(UsuarioEdicaoModel model) throws ServiceException {

        if (model == null || model.emailUsuario == null || model.emailUsuario.trim().isEmpty()) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0001);
        }
        if (!UtilHelper.validarEmail(model.emailUsuario)) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0090);
        }
        model.emailUsuario = normalizarEmail(model.emailUsuario);
        UsuarioEntity existente = buscarUsuarioPorEmail(model.emailUsuario);
        if (existente != null) {
            if (existente.codigoTipoSituacaoUsuario == TipoSituacaoEnum.EmValidacao.getCodigo()) {
                enviarCodigoAtivacao(existente);
                return mapearUsuario(existente);
            }
            throw new ServiceException(CatalogoMensagensApi.ERR_0091);
        }

        verificarRegras(model);
        var entity = MapperHelper.INSTANCE.toUsuarioEntity(model);
        entity.saltSenhaUsuario = UtilHelper.gerarSaltPassword();
        entity.senhaUsuario = UtilHelper.gerarHashPassword(model.senhaUsuario, entity.saltSenhaUsuario);
        entity.codigoTipoSituacaoUsuario = TipoSituacaoEnum.EmValidacao.getCodigo();
        entity.isConfirmacaoEmailUsuario = false;
        entity.salvar();
        String idUsuario = entity.id.toHexString();
        try {
            criarDadosIniciais(idUsuario);
        } catch (RuntimeException erro) {
            try {
                FormaLancamentoEntity.delete("idUsuario = ?1", idUsuario);
                NaturezaContaEntity.delete("idUsuario = ?1", idUsuario);
                entity.delete();
            } catch (RuntimeException limpeza) {
                erro.addSuppressed(limpeza);
            }
            throw erro;
        }

        enviarCodigoAtivacao(entity);
        return mapearUsuario(entity);
    }

    public void ativarUsuario(CodigoEmailRequest request) throws ServiceException {
        if (request == null || request.emailUsuario == null || request.emailUsuario.isBlank()) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0001);
        }
        if (request.codigoToken == null || request.codigoToken.isBlank()) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0092);
        }

        String email = normalizarEmail(request.emailUsuario);
        UsuarioEntity usuario = buscarUsuarioPorEmail(email);
        if (usuario == null) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0093);
        }

        if (usuario.codigoTipoSituacaoUsuario != TipoSituacaoEnum.EmValidacao.getCodigo()
                || !codigoEmailService.validar(email, request.codigoToken, "ativacao",
                        usuario.hashCodigoAtivacaoUsuario, usuario.expiracaoCodigoAtivacaoUsuario)) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0094);
        }

        Document filtro = new Document("_id", usuario.id)
                .append("codigoTipoSituacaoUsuario", TipoSituacaoEnum.EmValidacao.getCodigo())
                .append("hashCodigoAtivacaoUsuario", usuario.hashCodigoAtivacaoUsuario);
        Document alteracoes = new Document("codigoTipoSituacaoUsuario", TipoSituacaoEnum.Ativo.getCodigo())
                .append("isConfirmacaoEmailUsuario", true)
                .append("hashCodigoAtivacaoUsuario", null)
                .append("expiracaoCodigoAtivacaoUsuario", null);
        MongoCollection<Document> usuarios = mongoClient.getDatabase(banco).getCollection("tb_usuario_sistema");
        if (usuarios.updateOne(filtro, new Document("$set", alteracoes)).getModifiedCount() != 1) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0095);
        }
    }

    private void enviarCodigoAtivacao(UsuarioEntity usuario) {
        String codigo = codigoEmailService.gerarCodigo();
        usuario.hashCodigoAtivacaoUsuario =
                codigoEmailService.gerarHash(usuario.emailUsuario, codigo, "ativacao");
        usuario.expiracaoCodigoAtivacaoUsuario = codigoEmailService.calcularExpiracao();
        usuario.salvar();
        emailService.enviarCodigoAtivacao(usuario.id.toHexString(), usuario.emailUsuario, codigo);
    }

    private String normalizarEmail(String email) {
        return email.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private UsuarioEntity buscarUsuarioPorEmail(String email) {
        String regex = "^" + java.util.regex.Pattern.quote(email) + "$";
        return UsuarioEntity.find("{ 'emailUsuario': { '$regex': ?1, '$options': 'i' } }", regex)
                .<UsuarioEntity>firstResult();
    }

    private void criarDadosIniciais(String idUsuario) {
        criarFormas(idUsuario, 1, "Dinheiro", "Cartão de Crédito/Débito", "Boleto de Cobrança", "Débito em Conta", "Fatura");
        criarFormas(idUsuario, 2, "Não Informado", "Dinheiro", "Transferência", "Cheque", "Crédito em Conta");
        criarNaturezas(idUsuario, 1, "Alimentação", "Educação", "Impostos e Taxas", "Lazer", "Moradia", "Saúde", "Transporte", "Outros");
        criarNaturezas(idUsuario, 2, "Salário", "Investimento", "Presente", "Trabalho Extra", "Outros");
    }

    private void criarFormas(String usuario, int tipo, String... nomes) {
        for (String nome : nomes) {
            var forma = new FormaLancamentoEntity();
            forma.idUsuario = usuario;
            forma.codigoLancamentoConta = tipo;
            forma.nomeFormaLancamento = nome;
            forma.codigoSituacaoFormaLancamento = TipoSituacaoEnum.Ativo.getCodigo();
            forma.salvar();
        }
    }

    private void criarNaturezas(String usuario, int tipo, String... nomes) {
        for (String nome : nomes) {
            var natureza = new NaturezaContaEntity();
            natureza.idUsuario = usuario;
            natureza.codigoTipoLancamentoConta = tipo;
            natureza.nomeNaturezaConta = nome;
            natureza.descricaoNaturezaConta = nome;
            natureza.codigoTipoSituacaoNaturezaConta = TipoSituacaoEnum.Ativo.getCodigo();
            natureza.salvar();
        }
    }

    public UsuarioModel alterarUsuario(String id, UsuarioEdicaoModel model, String idUsuario) throws ServiceException {

        UsuarioEntity entity = id.equals(idUsuario) ? UsuarioEntity.findById(oid(id)) : null;
        if (entity == null) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0089, id);
        }

        String emailParaAvisoSenha = entity.emailUsuario;
        boolean senhaAlterada = model.senhaUsuario != null && !model.senhaUsuario.trim().isEmpty();

        if (model.nomeUsuario != null && !model.nomeUsuario.trim().isEmpty()) {
            entity.nomeUsuario = model.nomeUsuario;
        }
        if (model.emailUsuario != null && !model.emailUsuario.trim().isEmpty()) {
            if (!UtilHelper.validarEmail(model.emailUsuario)) {
                throw new ServiceException(CatalogoMensagensApi.ERR_0090);
            }
            entity.emailUsuario = model.emailUsuario;
        }
        if (model.senhaUsuario != null && !model.senhaUsuario.trim().isEmpty()) {
            if (!UtilHelper.validarSenha(model.senhaUsuario)) {
                throw new ServiceException(CatalogoMensagensApi.ERR_0096);
            }
            entity.saltSenhaUsuario = UtilHelper.gerarSaltPassword();
            entity.senhaUsuario = UtilHelper.gerarHashPassword(model.senhaUsuario, entity.saltSenhaUsuario);
            entity.tentativasLoginSenhaUsuario = 0;
        }

        entity.salvar();

        if (senhaAlterada) {
            try {
                emailService.enviarAvisoAlteracaoSenha(id, emailParaAvisoSenha);
            } catch (RuntimeException erroEnvio) {
                LOG.error("Senha alterada, mas o aviso por e-mail não pôde ser enviado para o usuário {}.", id,
                        erroEnvio);
            }
        }

        return mapearUsuario(entity);

    }

    public void excluirUsuario(String id, String idUsuario) throws ServiceException {

        UsuarioEntity entity = id.equals(idUsuario) ? UsuarioEntity.findById(oid(id)) : null;
        if (entity == null) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0089, id);
        }
        entity.codigoTipoSituacaoUsuario = TipoSituacaoEnum.Inativo.getCodigo();
        entity.salvar();
    }

    private void verificarRegras(UsuarioEdicaoModel model) throws ServiceException {
        if (model == null) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0097);
        }
        if (model.nomeUsuario == null || model.nomeUsuario.trim().isEmpty()) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0098);
        }
        if (model.emailUsuario == null || model.emailUsuario.trim().isEmpty()) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0001);
        }
        if (!UtilHelper.validarEmail(model.emailUsuario)) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0090);
        }
        model.emailUsuario = normalizarEmail(model.emailUsuario);
        if (model.senhaUsuario == null || model.senhaUsuario.trim().isEmpty()) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0099);
        }
        if (!UtilHelper.validarSenha(model.senhaUsuario)) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0096);
        }
    }

    private UsuarioModel mapearUsuario(UsuarioEntity entity) {
        UsuarioModel model = MapperHelper.INSTANCE.toUsuarioModel(entity);
        model.dataUltimaAutenticacao = entity.id == null
                ? null
                : acessoUsuarioService.buscarUltimaAutenticacao(entity.id.toHexString());
        if (model.dataUltimaAutenticacao == null && entity.dataUltimoAcessoUsuario != null) {
            model.dataUltimaAutenticacao = entity.dataUltimoAcessoUsuario
                    .atZone(ZoneId.systemDefault())
                    .toInstant()
                    .toString();
        }
        return model;
    }
}
