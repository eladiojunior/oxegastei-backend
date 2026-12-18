package br.com.oxegastei.backend.services;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.bson.Document;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;

import br.com.oxegastei.backend.enums.CanalAcessoEnum;
import br.com.oxegastei.backend.helper.CatalogoMensagensApi;
import br.com.oxegastei.backend.infra.ServiceException;
import br.com.oxegastei.backend.models.AcessoUsuarioModel;
import br.com.oxegastei.backend.models.PaginaAcessosUsuarioModel;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
public class AcessoUsuarioService {

    private static final String COLECAO_ACESSOS = "tb_acesso_usuario";

    @Inject
    MongoClient mongoClient;

    @ConfigProperty(name = "quarkus.mongodb.database")
    String banco;

    public void registrarAcesso(String idUsuario, String ipOrigem,
            CanalAcessoEnum canal, String metodoAutenticacao) {
        Document acesso = new Document("idUsuario", idUsuario)
                .append("dataHoraAcesso", LocalDateTime.now())
                .append("ipOrigem", ipOrigem)
                .append("canal", canal.name())
                .append("metodoAutenticacao", metodoAutenticacao);
        colecaoAcessos().insertOne(acesso);
    }

    public String buscarUltimaAutenticacao(String idUsuario) {
        Document acesso = colecaoAcessos()
                .find(new Document("idUsuario", idUsuario))
                .sort(new Document("dataHoraAcesso", -1))
                .first();
        if (acesso == null) {
            return null;
        }
        Date dataHoraAcesso = acesso.getDate("dataHoraAcesso");
        return dataHoraAcesso == null ? null : DateTimeFormatter.ISO_INSTANT.format(dataHoraAcesso.toInstant());
    }

    public PaginaAcessosUsuarioModel listarAcessosUsuario(String idUsuario, String paginaInformada,
            String limiteInformado) throws ServiceException {
        int pagina;
        int limite;
        try {
            pagina = Integer.parseInt(paginaInformada);
            limite = Integer.parseInt(limiteInformado);
        } catch (NumberFormatException erro) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0106);
        }

        if (pagina < 0 || limite < 1 || limite > 100 || pagina > Integer.MAX_VALUE / limite) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0106);
        }

        List<Document> documentos = colecaoAcessos()
                .find(new Document("idUsuario", idUsuario))
                .sort(new Document("dataHoraAcesso", -1))
                .skip(pagina * limite)
                .limit(limite + 1)
                .into(new ArrayList<>());

        boolean temProximaPagina = documentos.size() > limite;
        if (temProximaPagina) {
            documentos.remove(documentos.size() - 1);
        }

        List<AcessoUsuarioModel> acessos = documentos.stream()
                .map(this::mapearAcesso)
                .toList();
        return new PaginaAcessosUsuarioModel(pagina, limite, temProximaPagina, acessos);
    }

    private AcessoUsuarioModel mapearAcesso(Document documento) {
        AcessoUsuarioModel acesso = new AcessoUsuarioModel();
        Date dataHoraAcesso = documento.getDate("dataHoraAcesso");
        acesso.dataHoraAcesso = dataHoraAcesso == null
                ? null
                : DateTimeFormatter.ISO_INSTANT.format(dataHoraAcesso.toInstant());
        acesso.ipOrigem = documento.getString("ipOrigem");
        acesso.canal = documento.getString("canal");
        acesso.metodoAutenticacao = documento.getString("metodoAutenticacao");
        return acesso;
    }

    private MongoCollection<Document> colecaoAcessos() {
        return mongoClient.getDatabase(banco).getCollection(COLECAO_ACESSOS);
    }
}
