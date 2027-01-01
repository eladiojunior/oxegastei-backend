package br.com.oxegastei.backend.entites;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.bson.codecs.pojo.annotations.BsonId;

import br.com.oxegastei.backend.enums.SituacaoLancamentoExtratoEnum;
import io.quarkus.mongodb.panache.common.MongoEntity;

/** Linha do extrato como o banco informou. */
@MongoEntity(collection = "tb_lancamento_extrato")
public class LancamentoExtratoEntity extends DocumentoBase {
    @BsonId
    public org.bson.types.ObjectId id;
    public String idUsuario;
    public String idContaCorrente;
    public String idImportacao;
    public String identificadorBanco;
    public LocalDate data;
    /** Negativo nas saídas. */
    public BigDecimal valor;
    public String tipoBanco;
    public String nome;
    public String descricao;
    public String documento;
    public SituacaoLancamentoExtratoEnum situacao;
    public String idNaturezaConta;
    public String idDespesaMensal;
    public String idReceitaMensal;
    // Dados para desfazer a importação.
    /** A despesa ou receita nasceu da classificação deste lançamento. */
    public boolean registroCriado;
    /** Identifica a liquidação feita aqui; se mudar, o usuário liquidou de novo por conta própria. */
    public String versaoLiquidacao;
    /** Valor previsto antes do ajuste ao valor pago. */
    public BigDecimal valorAnterior;
    public String idFixaCriada;
    /** O outro lado de uma transferência entre contas próprias. */
    public String idLancamentoPar;
}
