package br.com.oxegastei.backend.services;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.bson.types.ObjectId;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import io.quarkus.panache.common.Page;
import io.quarkus.panache.common.Sort;
import br.com.oxegastei.backend.entites.RegistroEnvioEmailEntity;
import br.com.oxegastei.backend.helper.CatalogoMensagensApi;
import br.com.oxegastei.backend.infra.ServiceException;
import br.com.oxegastei.backend.models.ComunicacaoEmailModel;
import br.com.oxegastei.backend.models.PaginaComunicacoesEmailModel;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class RegistroEnvioEmailService {

    private static final DateTimeFormatter FORMATO_IDENTIFICADOR = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");

    @ConfigProperty(name = "oxegastei.processamento.fuso", defaultValue = "America/Sao_Paulo")
    String fusoHorario;

    public RegistroEnvioEmailEntity iniciarEnvio(String idUsuario, String destinatario, String assunto) {
        ZoneId zona = ZoneId.of(fusoHorario);
        LocalDateTime agora = LocalDateTime.now(zona);
        ObjectId id = new ObjectId();

        RegistroEnvioEmailEntity registro = new RegistroEnvioEmailEntity();
        registro.id = id;
        registro.idUsuario = idUsuario;
        registro.destinatario = destinatario;
        registro.assunto = assunto;
        registro.dataHoraEnvio = agora;
        registro.zonaHoraria = zona.getId();
        registro.identificador = criarIdentificador(id, agora, destinatario, assunto);
        registro.statusEnvio = "ENVIANDO";
        registro.persist();
        return registro;
    }

    public void marcarEnviado(RegistroEnvioEmailEntity registro) {
        registro.statusEnvio = "ENVIADO";
        registro.update();
    }

    public void marcarFalha(RegistroEnvioEmailEntity registro) {
        registro.statusEnvio = "FALHA";
        registro.update();
    }

    public PaginaComunicacoesEmailModel listarComunicacoes(String idUsuario, String paginaInformada,
            String limiteInformado) throws ServiceException {
        int pagina;
        int limite;
        try {
            pagina = Integer.parseInt(paginaInformada);
            limite = Integer.parseInt(limiteInformado);
        } catch (NumberFormatException erro) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0106);
        }

        if (pagina < 0 || limite < 1 || limite > 100 || pagina > Integer.MAX_VALUE / (limite + 1)) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0106);
        }

        List<RegistroEnvioEmailEntity> registros = RegistroEnvioEmailEntity
                .<RegistroEnvioEmailEntity>find("{ 'idUsuario': ?1 }",
                        Sort.descending("dataHoraEnvio"), idUsuario)
                .page(Page.of(pagina, limite + 1))
                .list();

        boolean temProximaPagina = registros.size() > limite;
        if (temProximaPagina) {
            registros.remove(registros.size() - 1);
        }

        List<ComunicacaoEmailModel> comunicacoes = registros.stream()
                .map(this::mapearComunicacao)
                .toList();
        return new PaginaComunicacoesEmailModel(pagina, limite, temProximaPagina, comunicacoes);
    }

    private ComunicacaoEmailModel mapearComunicacao(RegistroEnvioEmailEntity registro) {
        ComunicacaoEmailModel comunicacao = new ComunicacaoEmailModel();
        comunicacao.destinatario = registro.destinatario;
        comunicacao.assunto = registro.assunto;
        comunicacao.dataHoraEnvio = registro.dataHoraEnvio == null ? null : registro.dataHoraEnvio.toString();
        comunicacao.zonaHoraria = registro.zonaHoraria;
        comunicacao.identificador = registro.identificador;
        comunicacao.statusEnvio = registro.statusEnvio;
        return comunicacao;
    }

    private String criarIdentificador(ObjectId id, LocalDateTime dataHora, String destinatario, String assunto) {
        String conteudo = "%s|%s|%s|%s".formatted(id.toHexString(), dataHora, destinatario, assunto);
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(conteudo.getBytes(StandardCharsets.UTF_8));
            StringBuilder hexadecimal = new StringBuilder(hash.length * 2);
            for (byte valor : hash) {
                hexadecimal.append("%02x".formatted(valor & 0xff));
            }
            return "OXE-%s-%s".formatted(dataHora.format(FORMATO_IDENTIFICADOR), hexadecimal);
        } catch (NoSuchAlgorithmException erro) {
            throw new IllegalStateException("SHA-256 indisponível para identificar o envio de e-mail.", erro);
        }
    }
}
