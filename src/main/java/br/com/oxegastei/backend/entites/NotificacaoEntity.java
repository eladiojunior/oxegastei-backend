package br.com.oxegastei.backend.entites;

import java.time.LocalDateTime;

import org.bson.codecs.pojo.annotations.BsonId;
import org.bson.types.ObjectId;

import br.com.oxegastei.backend.enums.CategoriaNotificacaoEnum;
import br.com.oxegastei.backend.enums.SituacaoNotificacaoEnum;
import io.quarkus.mongodb.panache.common.MongoEntity;

@MongoEntity(collection = "tb_notificacao")
public class NotificacaoEntity extends DocumentoBase {

    @BsonId
    public ObjectId id;

    public String idUsuario;

    public CategoriaNotificacaoEnum categoria;

    public OrigemNotificacaoEntity origem;

    public String titulo;

    public String mensagem;

    // Indica ao frontend a tela aberta pelo clique.

    public String destino;

    public SituacaoNotificacaoEnum situacao;

    // Preenchido somente na categoria VENCIMENTO.

    public DadosVencimentoEntity dadosVencimento;

    public LocalDateTime dataHoraCriacao;

    public String zonaHoraria;

    public LocalDateTime dataHoraExpiracao;

    public LocalDateTime dataHoraExibicao;

    public LocalDateTime dataHoraLeitura;
}
