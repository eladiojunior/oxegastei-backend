package br.com.oxegastei.backend;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.com.oxegastei.backend.entites.DespesaMensalEntity;
import br.com.oxegastei.backend.entites.ReceitaMensalEntity;
import br.com.oxegastei.backend.helper.Contraparte;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ValidatableResponse;
import io.smallrye.jwt.build.Jwt;

@QuarkusTest
@QuarkusTestResource(value = MongoPersistenceTest.IsolatedMongo.class, restrictToAnnotatedClass = true)
class PendenciaExtratoTest {
    private static final String BASE = "/api/v1/extratos";
    String usuario;
    String token;
    String natureza;
    String naturezaReceita;
    String forma;
    String formaReceita;

    @BeforeEach void preparar() {
        usuario = new ObjectId().toHexString();
        token = Jwt.issuer("oxegastei-backend").subject(usuario).groups(Set.of("usuario")).sign();
        natureza = criarNatureza("Mercado", 1);
        naturezaReceita = criarNatureza("Salário", 2);
        forma = criarForma("Débito", 1);
        formaReceita = criarForma("Crédito", 2);
    }

    @Test void identificaAContraparteNoTextoDeCadaBanco() {
        assertThat(Contraparte.de(null, "Compra no débito - DROGASIL 1234").chave()).isEqualTo("DROGASIL");
        assertThat(Contraparte.de(null, "Transferência enviada pelo Pix - José da Silva - •••.111.222-•• - BANCO X").nome())
                .isEqualTo("José da Silva");
        assertThat(Contraparte.de("Pix - Enviado", "17/12 10:30 Maria Souza").nome()).isEqualTo("Maria Souza");
        assertThat(Contraparte.de("Mercado Pago", "Rendimentos").nome()).isEqualTo("Mercado Pago - Rendimentos");
        assertThat(Contraparte.de("99 Tecnologia", "Pagamento com Pix").chave()).isEqualTo("99 TECNOLOGIA");
        assertThat(Contraparte.de(null, "Débito em conta").generica()).isTrue();
    }

    @Test void agrupaClassificaEAprende() {
        importar("10", linha("1", "-10.00", "Compra no débito - MERCADO BOM 001")
                + linha("2", "-15.50", "Compra no débito - Mercado Bom 002")
                + linha("3", "-7.00", "Débito em conta") + linha("4", "-8.00", "Débito em conta")
                + linha("5", "1000.00", "Transferência recebida pelo Pix - Empresa Fictícia - 1 - BANCO"));
        var pendencias = pendencias().statusCode(200).body("data.quantidadeLancamentos", is(5))
                .body("data.grupos.size()", is(4)).body("data.grupos[0].nome", containsStringIgnoringCase("mercado bom"))
                .body("data.grupos[0].quantidade", is(2)).body("data.grupos[0].valorTotal", is(25.50f))
                .body("data.grupos[0].sugestao", nullValue()).extract();
        List<String> mercado = pendencias.path("data.grupos[0].lancamentos.idLancamento");

        classificar(Map.of("idsLancamentos", mercado, "acao", "CLASSIFICAR", "idNaturezaConta", natureza,
                "idFormaLancamento", forma)).statusCode(200).body("data.quantidadeProcessada", is(2));
        List<DespesaMensalEntity> despesas = DespesaMensalEntity.list("idUsuario", usuario);
        assertThat(despesas).hasSize(2).allMatch(item -> item.hasDespesaLiquidada
                && item.dataLiquidacao.toString().equals("2026-12-02") && item.codigoVinculoFormaLiquidacao != null);

        classificar(Map.of("idsLancamentos", mercado, "acao", "IGNORAR")).statusCode(400)
                .body("mensagens[0].codigo", is("ERR-0131"));

        importar("10", linha("9", "-30.00", "Compra no débito - Mercado Bom 003"));
        pendencias().body("data.grupos.find { it.nome.startsWith('Mercado') }.sugestao.idNaturezaConta", is(natureza));

        String entrada = pendencias().extract().path("data.grupos.find { it.tipo == 'RECEITA' }.lancamentos[0].idLancamento");
        classificar(Map.of("idsLancamentos", List.of(entrada), "acao", "CLASSIFICAR", "idNaturezaConta",
                naturezaReceita, "idFormaLancamento", formaReceita, "descricao", "Salário")).statusCode(200);
        ReceitaMensalEntity receita = ReceitaMensalEntity.find("idUsuario", usuario).firstResult();
        assertThat(receita.isReceitaLiquidada).isTrue();
        assertThat(receita.textoDescricaoReceita).isEqualTo("Salário");
        assertThat(receita.valorReceita).isEqualByComparingTo("1000.00");
    }

    @Test void movimentacaoEIgnoradoNaoCriamLancamentos() {
        importar("10", linha("1", "-100.00", "Compra de criptomoedas") + linha("2", "-1.00", "Débito em conta"));
        List<String> ids = pendencias().extract().path("data.grupos.lancamentos.flatten().idLancamento");
        classificar(Map.of("idsLancamentos", List.of(ids.get(0)), "acao", "MOVIMENTACAO")).statusCode(200);
        classificar(Map.of("idsLancamentos", List.of(ids.get(1)), "acao", "IGNORAR")).statusCode(200);
        pendencias().body("data.quantidadeLancamentos", is(0));
        assertThat(DespesaMensalEntity.count("idUsuario", usuario)).isZero();
    }

    @Test void naoAlteraNadaQuandoOPedidoEInvalido() {
        importar("10", linha("1", "-10.00", "A") + linha("2", "20.00", "B"));
        List<String> ids = pendencias().extract().path("data.grupos.lancamentos.flatten().idLancamento");
        var base = Map.of("idsLancamentos", ids, "acao", "CLASSIFICAR", "idNaturezaConta", natureza,
                "idFormaLancamento", forma);
        classificar(base).statusCode(400).body("mensagens[0].codigo", is("ERR-0132"));
        String saida = pendencias().extract().path("data.grupos.find { it.tipo == 'DESPESA' }.lancamentos[0].idLancamento");
        classificar(Map.of("idsLancamentos", List.of(saida), "acao", "CLASSIFICAR", "idNaturezaConta",
                naturezaReceita, "idFormaLancamento", forma)).statusCode(400).body("mensagens[0].codigo", is("ERR-0133"));
        classificar(Map.of("idsLancamentos", List.of(saida), "acao", "CLASSIFICAR", "idNaturezaConta",
                natureza, "idFormaLancamento", formaReceita)).statusCode(400).body("mensagens[0].codigo", is("ERR-0063"));
        classificar(Map.of("idsLancamentos", List.of(saida), "acao", "APAGAR")).statusCode(400)
                .body("mensagens[0].codigo", is("ERR-0130"));
        classificar(Map.of("idsLancamentos", List.of(), "acao", "IGNORAR")).statusCode(400)
                .body("mensagens[0].codigo", is("ERR-0129"));
        String outro = Jwt.issuer("oxegastei-backend").subject(new ObjectId().toHexString()).groups(Set.of("usuario")).sign();
        given().auth().oauth2(outro).contentType("application/json").body(Map.of("idsLancamentos", ids, "acao", "IGNORAR"))
                .post(BASE + "/pendencias/classificacao").then().statusCode(400).body("mensagens[0].codigo", is("ERR-0131"));
        pendencias().body("data.quantidadeLancamentos", is(2));
    }

    private ValidatableResponse pendencias() {
        return given().auth().oauth2(token).get(BASE + "/pendencias").then();
    }

    private ValidatableResponse classificar(Map<String, Object> pedido) {
        return given().auth().oauth2(token).contentType("application/json").body(pedido)
                .post(BASE + "/pendencias/classificacao").then();
    }

    private String criarNatureza(String nome, int tipo) {
        return given().auth().oauth2(token).contentType("application/json")
                .body(Map.of("nomeNaturezaConta", nome, "descricaoNaturezaConta", nome, "codigoTipoLancamentoConta", tipo))
                .post("/api/v1/natureza-conta").then().statusCode(200).extract().path("data.idNaturezaConta");
    }

    private String criarForma(String nome, int tipo) {
        return given().auth().oauth2(token).contentType("application/json")
                .body(Map.of("nomeFormaLancamento", nome, "codigoLancamentoConta", tipo, "codigoSituacaoFormaLancamento", 1))
                .post("/api/v1/formas-lancamento").then().statusCode(200).extract().path("data.idFormaLancamento");
    }

    private void importar(String conta, String linhas) {
        String ofx = "OFXHEADER:100\n\n<OFX><STMTRS><CURDEF>BRL</CURDEF><BANKACCTFROM><BANKID>260</BANKID><BRANCHID>1"
                + "</BRANCHID><ACCTID>" + conta + "</ACCTID></BANKACCTFROM><BANKTRANLIST>\n" + linhas
                + "</BANKTRANLIST></STMTRS></OFX>";
        given().auth().oauth2(token).multiPart("arquivo", "a.ofx", ofx.getBytes(StandardCharsets.UTF_8))
                .multiPart("nomeTitularConta", "Titular").post(BASE + "/importacoes").then().statusCode(200);
    }

    private static String linha(String id, String valor, String descricao) {
        return "<STMTTRN><DTPOSTED>20261202</DTPOSTED><TRNAMT>" + valor + "</TRNAMT><FITID>" + id
                + "</FITID><MEMO>" + descricao + "</MEMO></STMTTRN>\n";
    }
}
