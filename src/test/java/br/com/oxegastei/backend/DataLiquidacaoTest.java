package br.com.oxegastei.backend;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.com.oxegastei.backend.entites.DespesaMensalEntity;
import br.com.oxegastei.backend.entites.FormaLancamentoEntity;
import br.com.oxegastei.backend.entites.ReceitaMensalEntity;
import br.com.oxegastei.backend.services.RelogioLiquidacao;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ValidatableResponse;
import io.restassured.specification.RequestSpecification;
import io.smallrye.jwt.build.Jwt;

@QuarkusTest
@QuarkusTestResource(value = MongoPersistenceTest.IsolatedMongo.class, restrictToAnnotatedClass = true)
class DataLiquidacaoTest {
    private static final String API = "/api/v1/";

    String usuario;
    String outro;

    @BeforeEach void criarUsuarios() {
        usuario = new ObjectId().toHexString();
        outro = new ObjectId().toHexString();
    }

    /** Os dois tipos de lançamento e o que muda entre eles. */
    private enum Tipo {
        DESPESA("despesas", "dataHoraLiquidacaoDespesa", "idDespesaMensal", 1),
        RECEITA("receitas", "dataHoraLiquidacaoReceita", "idReceitaMensal", 2);

        final String rota, dataHora, id;
        final int codigoForma;

        Tipo(String rota, String dataHora, String id, int codigoForma) {
            this.rota = rota; this.dataHora = dataHora; this.id = id; this.codigoForma = codigoForma;
        }
    }

    @Test void aceitaAtrasoAntecipacaoEOutroMesSemMoverOLancamento() {
        for (Tipo tipo : Tipo.values()) {
            String forma = forma(tipo);
            String atrasada = criar(tipo, "2026-08-01");
            String antecipada = criar(tipo, "2026-08-02");

            liquidar(usuario, tipo, atrasada, forma, "\"2026-09-15\"").statusCode(200)
                    .body("data.dataLiquidacao", is("2026-09-15"))
                    .body("data." + tipo.dataHora, notNullValue());
            liquidar(usuario, tipo, antecipada, forma, "\"2026-07-20\"").statusCode(200)
                    .body("data.dataLiquidacao", is("2026-07-20"));

            obter(tipo, atrasada).body("data.dataLiquidacao", is("2026-09-15"));
            como(usuario).get(API + tipo.rota + "/mensais?mes=8&ano=2026").then().statusCode(200)
                    .body("data." + tipo.id, containsInAnyOrder(atrasada, antecipada))
                    .body("data.dataLiquidacao", containsInAnyOrder("2026-09-15", "2026-07-20"));
            como(usuario).get(API + tipo.rota + "/mensais?mes=9&ano=2026").then().body("data", empty());
        }
    }

    @Test void aceitaDataFuturaEBissexta() {
        for (Tipo tipo : Tipo.values()) {
            String forma = forma(tipo);
            liquidar(usuario, tipo, criar(tipo, "2026-08-01"), forma, "\"2099-12-31\"").statusCode(200)
                    .body("data.dataLiquidacao", is("2099-12-31"));
            liquidar(usuario, tipo, criar(tipo, "2026-08-01"), forma, "\"2028-02-29\"").statusCode(200)
                    .body("data.dataLiquidacao", is("2028-02-29"));
        }
    }

    @Test void recusaDataInvalidaSemAlterarOLancamento() {
        for (Tipo tipo : Tipo.values()) {
            String forma = forma(tipo);
            String id = criar(tipo, "2026-08-01");
            for (String invalida : List.of("\"\"", "\"15/08/2026\"", "\"2026-8-5\"", "\"2026-02-29\"",
                    "\"2026-13-01\"", "\"2026-08-15T00:00:00\"", "\" 2026-08-15\"", "\"+12026-08-15\"", "20260815")) {
                liquidar(usuario, tipo, id, forma, invalida).statusCode(400)
                        .body("mensagens[0].codigo", is("ERR-0120"));
            }
            obter(tipo, id).body("data." + tipo.dataHora, nullValue())
                    .body("data", hasEntry(is("dataLiquidacao"), nullValue()));
        }
    }

    @Test void semDataUsaODiaDoRegistroNoFusoDaAplicacao() {
        // 02:30 UTC de 1º de setembro ainda é 31 de agosto em São Paulo; 03:00 já é dia 1º.
        for (var caso : List.of(new String[] { "2026-09-01T02:30:00Z", "2026-08-31" },
                new String[] { "2026-09-01T03:00:00Z", "2026-09-01" })) {
            Instant agora = Instant.parse(caso[0]);
            QuarkusMock.installMockForType(new RelogioLiquidacao() {
                @Override public Instant agora() { return agora; }
            }, RelogioLiquidacao.class);
            for (Tipo tipo : Tipo.values()) {
                String forma = forma(tipo);
                liquidar(usuario, tipo, criar(tipo, "2026-08-01"), forma, null).statusCode(200)
                        .body("data.dataLiquidacao", is(caso[1]));
                liquidar(usuario, tipo, criar(tipo, "2026-08-01"), forma, "null").statusCode(200)
                        .body("data.dataLiquidacao", is(caso[1]));
            }
        }
    }

    @Test void derivaADataDeLiquidacoesAntigas() {
        var instante = despesaLiquidada(LocalDateTime.of(2026, 9, 1, 1, 0), "versao");
        var local = despesaLiquidada(LocalDateTime.of(2026, 9, 1, 1, 0), null);
        var semInformacao = despesaLiquidada(null, null);
        var receita = new ReceitaMensalEntity();
        receita.idUsuario = usuario;
        receita.valorReceita = BigDecimal.TEN;
        receita.dataRecebimentoReceita = LocalDateTime.of(2026, 8, 1, 0, 0);
        receita.isReceitaLiquidada = true;
        receita.dataHoraLiquidacaoReceita = LocalDateTime.of(2026, 9, 1, 1, 0);
        receita.versaoLiquidacao = "versao";
        receita.salvar();

        obter(Tipo.DESPESA, instante.id.toHexString()).body("data.dataLiquidacao", is("2026-08-31"));
        obter(Tipo.DESPESA, local.id.toHexString()).body("data.dataLiquidacao", is("2026-09-01"));
        obter(Tipo.DESPESA, semInformacao.id.toHexString()).body("data", hasEntry(is("dataLiquidacao"), nullValue()));
        obter(Tipo.RECEITA, receita.id.toHexString()).body("data.dataLiquidacao", is("2026-08-31"));

        // O estorno de um registro antigo leva a data derivada para o histórico.
        como(usuario).post(API + "despesas/mensais/" + instante.id + "/estornar").then().statusCode(200);
        como(usuario).get(API + "despesas/mensais/" + instante.id + "/historico-estornos").then()
                .body("data.dataLiquidacao", contains("2026-08-31"));
    }

    @Test void estornoPreservaADataEPermiteOutraNaNovaLiquidacao() {
        for (Tipo tipo : Tipo.values()) {
            String forma = forma(tipo);
            String id = criar(tipo, "2026-08-01");
            String estorno = API + tipo.rota + "/mensais/" + id + "/estornar";
            String historico = API + tipo.rota + "/mensais/" + id + "/historico-estornos";

            liquidar(usuario, tipo, id, forma, "\"2026-08-15\"").statusCode(200);
            como(usuario).post(estorno).then().statusCode(200)
                    .body("data", hasEntry(is("dataLiquidacao"), nullValue()));
            obter(tipo, id).body("data", hasEntry(is("dataLiquidacao"), nullValue()));

            liquidar(usuario, tipo, id, forma, "\"2026-09-02\"").statusCode(200)
                    .body("data.dataLiquidacao", is("2026-09-02"));
            como(usuario).post(estorno).then().statusCode(200);
            como(usuario).get(historico).then().statusCode(200)
                    .body("data.dataLiquidacao", contains("2026-08-15", "2026-09-02"))
                    .body("data.dataHoraLiquidacao", everyItem(notNullValue()));
        }
    }

    @Test void naoPermiteLiquidarNemLerDeOutroUsuario() {
        for (Tipo tipo : Tipo.values()) {
            String id = criar(tipo, "2026-08-01");
            String minhaForma = forma(tipo);
            String formaAlheia = forma(outro, tipo);

            liquidar(outro, tipo, id, formaAlheia, "\"2026-08-15\"").statusCode(400);
            obter(tipo, id).body("data", hasEntry(is("dataLiquidacao"), nullValue()));
            liquidar(usuario, tipo, id, minhaForma, "\"2026-08-15\"").statusCode(200);
            como(outro).get(API + tipo.rota + "/mensais/" + id).then().statusCode(400);
            como(outro).get(API + tipo.rota + "/mensais/" + id + "/historico-estornos").then().statusCode(400);
            como(outro).get(API + tipo.rota + "/mensais?mes=8&ano=2026").then().body("data", empty());
        }
    }

    @Test void publicaOCampoNoOpenApi() {
        var json = given().get("/q/openapi?format=json").then().statusCode(200);
        for (String schema : List.of("LiquidacaoDespesaModel", "LiquidacaoReceitaModel", "DespesaMensalModel",
                "ReceitaMensalModel", "HistoricoEstornoModel")) {
            json.body("components.schemas." + schema + ".properties.dataLiquidacao", notNullValue());
        }
    }

    private RequestSpecification como(String id) {
        return given().auth().oauth2(Jwt.issuer("oxegastei-backend").subject(id).groups(Set.of("usuario")).sign())
                .contentType("application/json");
    }

    private ValidatableResponse obter(Tipo tipo, String id) {
        return como(usuario).get(API + tipo.rota + "/mensais/" + id).then().statusCode(200);
    }

    /** dataJson é o valor JSON literal do campo; nulo omite o campo. */
    private ValidatableResponse liquidar(String dono, Tipo tipo, String id, String forma, String dataJson) {
        String corpo = "{\"idFormaLancamento\":\"" + forma + "\""
                + (dataJson == null ? "" : ",\"dataLiquidacao\":" + dataJson) + "}";
        return como(dono).body(corpo).post(API + tipo.rota + "/mensais/" + id + "/liquidar").then();
    }

    private String forma(Tipo tipo) {
        return forma(usuario, tipo);
    }

    private String forma(String dono, Tipo tipo) {
        var forma = new FormaLancamentoEntity();
        forma.idUsuario = dono;
        forma.codigoLancamentoConta = tipo.codigoForma;
        forma.codigoSituacaoFormaLancamento = 1;
        forma.nomeFormaLancamento = "Pix";
        forma.salvar();
        return forma.id.toHexString();
    }

    private String criar(Tipo tipo, String data) {
        LocalDateTime referencia = LocalDate.parse(data).atStartOfDay();
        if (tipo == Tipo.DESPESA) {
            var despesa = new DespesaMensalEntity();
            despesa.idUsuario = usuario;
            despesa.descricaoDespesa = "Internet";
            despesa.valorDespesa = new BigDecimal("99.90");
            despesa.dataVencimentoDespesa = referencia;
            despesa.salvar();
            return despesa.id.toHexString();
        }
        var receita = new ReceitaMensalEntity();
        receita.idUsuario = usuario;
        receita.textoDescricaoReceita = "Salário";
        receita.valorReceita = new BigDecimal("150.00");
        receita.dataRecebimentoReceita = referencia;
        receita.salvar();
        return receita.id.toHexString();
    }

    private DespesaMensalEntity despesaLiquidada(LocalDateTime registro, String versao) {
        var despesa = DespesaMensalEntity.<DespesaMensalEntity>findById(new ObjectId(criar(Tipo.DESPESA, "2026-08-01")));
        despesa.hasDespesaLiquidada = true;
        despesa.dataHoraLiquidacaoDespesa = registro;
        despesa.versaoLiquidacao = versao;
        despesa.update();
        return despesa;
    }
}
