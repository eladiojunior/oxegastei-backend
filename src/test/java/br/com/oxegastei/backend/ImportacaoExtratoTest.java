package br.com.oxegastei.backend;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.com.oxegastei.backend.entites.LancamentoExtratoEntity;
import br.com.oxegastei.backend.helper.LeitorOfx;
import br.com.oxegastei.backend.infra.ServiceException;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ValidatableResponse;
import io.smallrye.jwt.build.Jwt;

/** Arquivos fictícios: nenhum dado de extrato real entra no repositório. */
@QuarkusTest
@QuarkusTestResource(value = MongoPersistenceTest.IsolatedMongo.class, restrictToAnnotatedClass = true)
class ImportacaoExtratoTest {
    private static final String BASE = "/api/v1/extratos";
    String usuario;
    String token;

    @BeforeEach void criarUsuario() {
        usuario = new ObjectId().toHexString();
        token = token(usuario);
    }

    @Test void leVariacoesDeFormatoDosBancos() throws ServiceException {
        var windows = LeitorOfx.ler(("OFXHEADER:100\nENCODING:USASCII\nCHARSET:1252\n\n<OFX><STMTRS><CURDEF>BRL"
                + "<BANKACCTFROM><BANKID>1<BRANCHID>1234-5<ACCTID>6789-0</BANKACCTFROM><BANKTRANLIST>"
                + "<STMTTRN><TRNTYPE>DEBIT<DTPOSTED>20261216<TRNAMT>-10,5<FITID>1<NAME>Pão &amp; Café</STMTTRN>"
                + "</BANKTRANLIST></STMTRS></OFX>").getBytes(Charset.forName("windows-1252")));
        assertThat(windows.numeroBanco()).isEqualTo(1);
        assertThat(windows.agencia()).isEqualTo("1234-5");
        assertThat(windows.saldo()).isNull();
        assertThat(windows.transacoes().get(0).nome()).isEqualTo("Pão & Café");
        assertThat(windows.transacoes().get(0).valor()).isEqualByComparingTo("-10.50");
        assertThat(windows.transacoes().get(0).data()).hasToString("2026-12-16");

        var utf8 = LeitorOfx.ler(extrato("323", null, linha("1", "-1.00", "Açaí")));
        assertThat(utf8.agencia()).isNull();
        assertThat(utf8.saldo()).isEqualByComparingTo("50.00");
        assertThat(utf8.transacoes().get(0).descricao()).isEqualTo("Açaí");
    }

    @Test void recusaArquivosNaoSuportados() {
        previa("isto não é um extrato".getBytes(StandardCharsets.UTF_8)).statusCode(400).body("mensagens[0].codigo", is("ERR-0123"));
        previa("<OFX><CCSTMTRS></CCSTMTRS></OFX>".getBytes()).statusCode(400).body("mensagens[0].codigo", is("ERR-0124"));
        previa(new byte[0]).statusCode(400).body("mensagens[0].codigo", is("ERR-0121"));
        previa(new byte[2 * 1024 * 1024 + 1]).statusCode(400).body("mensagens[0].codigo", is("ERR-0122"));
        previa(extrato("323", null, "<STMTTRN><FITID>1<TRNAMT>abc<DTPOSTED>20261201</STMTTRN>"))
                .statusCode(400).body("mensagens[0].codigo", is("ERR-0123"));
        given().multiPart("arquivo", "a.ofx", extrato("323", null, "")).post(BASE + "/previa").then().statusCode(401);
    }

    @Test void cadastraAContaEImportaSemDuplicar() {
        byte[] arquivo = extrato("260", "1", linha("a", "-10.00", "Mercado") + linha("b", "100.00", "Pix"));
        previa(arquivo).statusCode(200).body("data.nomeBanco", is("Nubank")).body("data.idContaCorrente", nullValue())
                .body("data.quantidadeNovos", is(2)).body("data.totalEntradas", is(100.00f)).body("data.totalSaidas", is(10.00f));
        assertThat(LancamentoExtratoEntity.count("idUsuario", usuario)).isZero();

        importar(arquivo, null, null).statusCode(400).body("mensagens[0].codigo", is("ERR-0029"));
        String conta = importar(arquivo, null, "Titular Teste").statusCode(200).body("data.quantidadeNovos", is(2))
                .extract().path("data.idContaCorrente");
        previa(arquivo).statusCode(200).body("data.idContaCorrente", is(conta)).body("data.quantidadeRepetidos", is(2));

        importar(arquivo, null, null).statusCode(200).body("data.quantidadeNovos", is(0))
                .body("data.quantidadeRepetidos", is(2)).body("data.idImportacao", nullValue());
        importar(extrato("260", "0001", linha("b", "100.00", "Pix") + linha("c", "-5.00", "Padaria")), null, null)
                .statusCode(200).body("data.idContaCorrente", is(conta)).body("data.quantidadeNovos", is(1));
        assertThat(LancamentoExtratoEntity.count("idUsuario", usuario)).isEqualTo(3);
        given().auth().oauth2(token).get(BASE + "/importacoes").then().statusCode(200).body("data.size()", is(2));
        given().auth().oauth2(token(new ObjectId().toHexString())).get(BASE + "/importacoes").then().body("data.size()", is(0));

        given().auth().oauth2(token).delete("/api/v1/contas-correntes/" + conta).then().statusCode(400)
                .body("mensagens[0].codigo", is("ERR-0128"));
    }

    @Test void mantemLancamentosDiferentesComIdentificadorRepetido() {
        String linhas = linha("1", "-10.00", "A") + linha("1", "-20.00", "B") + linha("1", "-10.00", "C");
        importar(extrato("323", null, linhas), null, "Titular").statusCode(400).body("mensagens[0].codigo", is("ERR-0027"));
        given().auth().oauth2(token).multiPart("arquivo", "a.ofx", extrato("323", null, linhas))
                .multiPart("nomeTitularConta", "Titular").multiPart("numeroAgencia", "0001")
                .post(BASE + "/importacoes").then().statusCode(200).body("data.quantidadeNovos", is(3));
    }

    @Test void respeitaODonoEOBancoDaContaEscolhida() {
        byte[] nubank = extrato("260", "1", linha("a", "-1.00", "A"));
        String conta = importar(nubank, null, "Titular").extract().path("data.idContaCorrente");
        importar(extrato("1", "1", linha("a", "-1.00", "A")), conta, null).statusCode(400)
                .body("mensagens[0].codigo", is("ERR-0127"));
        given().auth().oauth2(token(new ObjectId().toHexString())).multiPart("arquivo", "a.ofx", nubank)
                .multiPart("idContaCorrente", conta).post(BASE + "/importacoes").then().statusCode(400)
                .body("mensagens[0].codigo", is("ERR-0023"));
    }

    private static String token(String idUsuario) {
        return Jwt.issuer("oxegastei-backend").subject(idUsuario).groups(Set.of("usuario")).sign();
    }

    private ValidatableResponse previa(byte[] arquivo) {
        return given().auth().oauth2(token).multiPart("arquivo", "a.ofx", arquivo).post(BASE + "/previa").then();
    }

    private ValidatableResponse importar(byte[] arquivo, String idConta, String titular) {
        var requisicao = given().auth().oauth2(token).multiPart("arquivo", "a.ofx", arquivo);
        if (idConta != null) requisicao.multiPart("idContaCorrente", idConta);
        if (titular != null) requisicao.multiPart("nomeTitularConta", titular);
        return requisicao.post(BASE + "/importacoes").then();
    }

    private static String linha(String id, String valor, String descricao) {
        return "<STMTTRN><TRNTYPE>OTHER</TRNTYPE><DTPOSTED>20261202000000[-3:BRT]</DTPOSTED><TRNAMT>" + valor
                + "</TRNAMT><FITID>" + id + "</FITID><MEMO>" + descricao + "</MEMO></STMTTRN>\n";
    }

    private static byte[] extrato(String banco, String agencia, String linhas) {
        return ("OFXHEADER:100\nENCODING:UTF-8\n\n<OFX><BANKMSGSRSV1><STMTRS><CURDEF>BRL</CURDEF><BANKACCTFROM><BANKID>"
                + banco + "</BANKID>" + (agencia == null ? "" : "<BRANCHID>" + agencia + "</BRANCHID>")
                + "<ACCTID>12345-6</ACCTID></BANKACCTFROM><BANKTRANLIST><DTSTART>20261201</DTSTART><DTEND>20261231</DTEND>\n"
                + linhas + "</BANKTRANLIST><LEDGERBAL><BALAMT>50.00</BALAMT><DTASOF>20261231</DTASOF></LEDGERBAL>"
                + "</STMTRS></BANKMSGSRSV1></OFX>").getBytes(StandardCharsets.UTF_8);
    }
}
