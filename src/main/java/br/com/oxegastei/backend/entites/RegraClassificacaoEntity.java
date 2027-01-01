package br.com.oxegastei.backend.entites;

import java.time.LocalDateTime;

import org.bson.codecs.pojo.annotations.BsonId;

import br.com.oxegastei.backend.enums.AcaoClassificacaoEnum;
import io.quarkus.mongodb.panache.common.MongoEntity;

/** O que o usuário decidiu por último para uma contraparte; serve apenas de sugestão. */
@MongoEntity(collection = "tb_regra_classificacao")
public class RegraClassificacaoEntity extends DocumentoBase {
    @BsonId
    public org.bson.types.ObjectId id;
    public String idUsuario;
    public String chave;
    public AcaoClassificacaoEnum acao;
    public String idNaturezaConta;
    public String idFormaLancamento;
    /** Conta fixa que este pagamento costuma liquidar. */
    public String idFixa;
    public LocalDateTime dataHoraAtualizacao;
}
