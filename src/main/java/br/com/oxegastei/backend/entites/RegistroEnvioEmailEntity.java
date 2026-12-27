package br.com.oxegastei.backend.entites;

import java.time.LocalDateTime;

import org.bson.codecs.pojo.annotations.BsonId;
import org.bson.types.ObjectId;

import io.quarkus.mongodb.panache.common.MongoEntity;

@MongoEntity(collection = "tb_email_enviado")
public class RegistroEnvioEmailEntity extends DocumentoBase {

    @BsonId
    public ObjectId id;

    public String idUsuario;

    public String destinatario;

    public String assunto;

    public LocalDateTime dataHoraEnvio;

    public String zonaHoraria;

    public String identificador;

    public String statusEnvio;
}
