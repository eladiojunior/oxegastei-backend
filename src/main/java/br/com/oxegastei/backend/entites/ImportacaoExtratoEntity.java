package br.com.oxegastei.backend.entites;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import org.bson.codecs.pojo.annotations.BsonId;

import io.quarkus.mongodb.panache.common.MongoEntity;

@MongoEntity(collection = "tb_importacao_extrato")
public class ImportacaoExtratoEntity extends DocumentoBase {
    @BsonId
    public org.bson.types.ObjectId id;
    public String idUsuario;
    public String idContaCorrente;
    public LocalDate dataInicial;
    public LocalDate dataFinal;
    public BigDecimal saldoFinal;
    public LocalDate dataSaldo;
    public int quantidadeLancamentos;
    public int quantidadeNovos;
    public int quantidadeRepetidos;
    public LocalDateTime dataHoraImportacao;
}
