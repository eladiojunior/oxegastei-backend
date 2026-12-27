package br.com.oxegastei.backend.entites;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.bson.codecs.pojo.annotations.BsonId;
import org.bson.types.ObjectId;

import br.com.oxegastei.backend.enums.SituacaoResumoEmailEnum;
import io.quarkus.mongodb.panache.common.MongoEntity;

@MongoEntity(collection = "tb_resumo_email")
public class ResumoEmailEntity extends DocumentoBase {

    // Derivado do usuário e do dia, o que garante um único resumo diário.
    @BsonId
    public ObjectId id;

    public String idUsuario;

    public LocalDate dataReferencia;

    public SituacaoResumoEmailEnum situacao;

    public int tentativas;

    public LocalDateTime dataHoraTentativa;

    // Alertas incluídos, para que não se repitam nos resumos seguintes.

    public List<String> chavesAlertas;
}
