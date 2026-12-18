package br.com.oxegastei.backend.services;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import org.bson.types.ObjectId;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import br.com.oxegastei.backend.entites.RegistroEnvioEmailEntity;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class RegistroEnvioEmailService {

    private static final DateTimeFormatter FORMATO_IDENTIFICADOR = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");

    @ConfigProperty(name = "oxegastei.processamento.fuso", defaultValue = "America/Sao_Paulo")
    String fusoHorario;

    public RegistroEnvioEmailEntity iniciarEnvio(String destinatario, String assunto) {
        ZoneId zona = ZoneId.of(fusoHorario);
        LocalDateTime agora = LocalDateTime.now(zona);
        ObjectId id = new ObjectId();

        RegistroEnvioEmailEntity registro = new RegistroEnvioEmailEntity();
        registro.id = id;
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
