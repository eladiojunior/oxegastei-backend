package br.com.oxegastei.backend.entites;

import org.bson.codecs.pojo.annotations.BsonId;
import org.bson.types.ObjectId;

import io.quarkus.mongodb.panache.common.MongoEntity;

@MongoEntity(collection = "tb_preferencia_notificacao")
public class PreferenciaNotificacaoEntity extends DocumentoBase {

    // Usa o próprio ID do usuário, o que garante um único documento por usuário.
    @BsonId
    public ObjectId id;

    public PreferenciaAlertaEntity despesa;

    public PreferenciaAlertaEntity receita;
}
