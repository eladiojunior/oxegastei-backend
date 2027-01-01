package br.com.oxegastei.backend;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.com.oxegastei.backend.entites.DespesaFixaEntity;
import br.com.oxegastei.backend.entites.DespesaMensalEntity;
import br.com.oxegastei.backend.entites.LancamentoExtratoEntity;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ValidatableResponse;
import io.smallrye.jwt.build.Jwt;

@QuarkusTest
@QuarkusTestResource(value = MongoPersistenceTest.IsolatedMongo.class, restrictToAnnotatedClass = true)
class FluxoExtratoTest {
    private static final String BASE = "/api/v1/extratos";
    private static final LocalDate HOJE = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
    String usuario;
    String token;
    String natureza;
    String forma;

    @BeforeEach void preparar() {
        usuario = new ObjectId().toHexString();
        token = Jwt.issuer("oxegastei-backend").subject(usuario).groups(Set.of("usuario")).sign();
        natureza = given().auth().oauth2(token).contentType("application/json")
                .body(Map.of("nomeNaturezaConta", "Casa", "descricaoNaturezaConta", "Casa", "codigoTipoLancamentoConta", 1))
                .post("/api/v1/natureza-conta").then().statusCode(200).extract().path("data.idNaturezaConta");
        forma = given().auth().oauth2(token).contentType("application/json")
                .body(Map.of("nomeFormaLancamento", "Débito", "codigoLancamentoConta", 1, "codigoSituacaoFormaLancamento", 1))
                .post("/api/v1/formas-lancamento").then().statusCode(200).extract().path("data.idFormaLancamento");
    }

    @Test void criaContaFixaSemDuplicarOMesPagoEDesfazTudo() {
        String importacao = importar("1", linha("1", "-90.00", HOJE, "Provedor"));
        String id = pendencias().extract().path("data.grupos[0].lancamentos[0].idLancamento");
        classificar(List.of(id), true).statusCode(200);

        DespesaFixaEntity fixa = DespesaFixaEntity.find("idUsuario", usuario).firstResult();
        assertThat(fixa.diaVencimentoDespesaFixa).isEqualTo(HOJE.getDayOfMonth());
        List<DespesaMensalEntity> mensais = DespesaMensalEntity.list("idUsuario", usuario);
        assertThat(mensais).allMatch(m -> fixa.id.toHexString().equals(m.idDespesaFixa));
        assertThat(mensais.stream().filter(m -> YearMonth.from(m.dataVencimentoDespesa).equals(YearMonth.from(HOJE))))
                .singleElement().matches(m -> m.hasDespesaLiquidada);

        desfazer(importacao).statusCode(200).body("data.quantidadeRemovidos", is(1)).body("data.quantidadeExcluidos", is(1));
        assertThat(DespesaMensalEntity.count("idUsuario", usuario)).isZero();
        assertThat(DespesaFixaEntity.count("idUsuario", usuario)).isZero();
        assertThat(LancamentoExtratoEntity.count("idUsuario", usuario)).isZero();
        importar("1", linha("1", "-90.00", HOJE, "Provedor"));
        pendencias().body("data.quantidadeLancamentos", is(1));
    }

    @Test void recusaContaFixaComDoisLancamentosNoMesmoMes() {
        importar("1", linha("1", "-10.00", HOJE, "Loja") + linha("2", "-11.00", HOJE, "Loja"));
        List<String> ids = pendencias().extract().path("data.grupos[0].lancamentos.idLancamento");
        classificar(ids, true).statusCode(400).body("mensagens[0].codigo", is("ERR-0137"));
        pendencias().body("data.quantidadeLancamentos", is(2));
    }

    @Test void desfazerReabreAContaERestauraOValorPrevisto() {
        var conta = new DespesaMensalEntity();
        conta.idUsuario = usuario;
        conta.descricaoDespesa = "Energia";
        conta.valorDespesa = new BigDecimal("100.00");
        conta.dataVencimentoDespesa = HOJE.atStartOfDay();
        conta.idFormaLancamento = forma;
        conta.salvar();
        String importacao = importar("1", linha("1", "-110.00", HOJE, "Energia"));
        String id = pendencias().extract().path("data.grupos[0].lancamentos[0].idLancamento");
        given().auth().oauth2(token).contentType("application/json").body(Map.of("itens", List.of(Map.of(
                "idLancamento", id, "idRegistro", conta.id.toHexString(), "ajustarValor", true))))
                .post(BASE + "/conciliacoes").then().statusCode(200);

        desfazer(importacao).statusCode(200).body("data.quantidadeReabertos", is(1)).body("data.quantidadeExcluidos", is(0));
        DespesaMensalEntity reaberta = DespesaMensalEntity.findById(conta.id);
        assertThat(reaberta.hasDespesaLiquidada).isFalse();
        assertThat(reaberta.valorDespesa).isEqualByComparingTo("100.00");
        assertThat(reaberta.historicoEstornos).hasSize(1);
    }

    @Test void desfazerPreservaOQueOUsuarioLiquidouDeNovo() {
        String importacao = importar("1", linha("1", "-40.00", HOJE, "Loja"));
        String id = pendencias().extract().path("data.grupos[0].lancamentos[0].idLancamento");
        classificar(List.of(id), false).statusCode(200);
        DespesaMensalEntity conta = DespesaMensalEntity.find("idUsuario", usuario).firstResult();
        conta.versaoLiquidacao = new ObjectId().toHexString();
        conta.salvar();

        desfazer(importacao).statusCode(200).body("data.quantidadePreservados", is(1));
        assertThat(DespesaMensalEntity.count("idUsuario", usuario)).isEqualTo(1);
    }

    @Test void reconheceTransferenciaSomenteComOsDoisLados() {
        importar("1", linha("1", "-500.00", HOJE, "Eu mesmo"));
        transferencias().body("data.pares.size()", is(0));
        String segunda = importar("2", linha("2", "500.00", HOJE.plusDays(1), "Eu mesmo"));

        var pares = transferencias().body("data.pares.size()", is(1)).body("data.pares[0].preSelecionado", is(true)).extract();
        pendencias().body("data.grupos.lancamentos.flatten().possuiTransferencia", everyItem(is(true)));
        String saida = pares.path("data.pares[0].saida.idLancamento");
        String entrada = pares.path("data.pares[0].entrada.idLancamento");
        confirmar(entrada, saida).statusCode(400).body("mensagens[0].codigo", is("ERR-0138"));
        confirmar(saida, entrada).statusCode(200).body("data.quantidadeProcessada", is(2));
        pendencias().body("data.quantidadeLancamentos", is(0));

        desfazer(segunda).statusCode(200);
        pendencias().body("data.quantidadeLancamentos", is(1));
        given().auth().oauth2(Jwt.issuer("oxegastei-backend").subject(new ObjectId().toHexString()).groups(Set.of("usuario")).sign())
                .delete(BASE + "/importacoes/" + segunda).then().statusCode(400).body("mensagens[0].codigo", is("ERR-0139"));
    }

    private ValidatableResponse pendencias() {
        return given().auth().oauth2(token).get(BASE + "/pendencias").then();
    }

    private ValidatableResponse transferencias() {
        return given().auth().oauth2(token).get(BASE + "/transferencias").then();
    }

    private ValidatableResponse confirmar(String saida, String entrada) {
        return given().auth().oauth2(token).contentType("application/json")
                .body(Map.of("pares", List.of(Map.of("idSaida", saida, "idEntrada", entrada))))
                .post(BASE + "/transferencias").then();
    }

    private ValidatableResponse classificar(List<String> ids, boolean recorrente) {
        return given().auth().oauth2(token).contentType("application/json")
                .body(Map.of("idsLancamentos", ids, "acao", "CLASSIFICAR", "idNaturezaConta", natureza,
                        "idFormaLancamento", forma, "recorrente", recorrente))
                .post(BASE + "/pendencias/classificacao").then();
    }

    private ValidatableResponse desfazer(String importacao) {
        return given().auth().oauth2(token).delete(BASE + "/importacoes/" + importacao).then();
    }

    private String importar(String conta, String linhas) {
        String ofx = "OFXHEADER:100\n\n<OFX><STMTRS><CURDEF>BRL</CURDEF><BANKACCTFROM><BANKID>323</BANKID><ACCTID>" + conta
                + "</ACCTID></BANKACCTFROM><BANKTRANLIST>\n" + linhas + "</BANKTRANLIST></STMTRS></OFX>";
        return given().auth().oauth2(token).multiPart("arquivo", "a.ofx", ofx.getBytes(StandardCharsets.UTF_8))
                .multiPart("nomeTitularConta", "Titular").multiPart("numeroAgencia", "1")
                .post(BASE + "/importacoes").then().statusCode(200).extract().path("data.idImportacao");
    }

    private static String linha(String id, String valor, LocalDate data, String nome) {
        return "<STMTTRN><DTPOSTED>" + data.format(DateTimeFormatter.BASIC_ISO_DATE) + "</DTPOSTED><TRNAMT>" + valor
                + "</TRNAMT><FITID>" + id + "</FITID><NAME>" + nome + "</NAME></STMTTRN>\n";
    }
}
