package br.com.oxegastei.backend;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Map;
import java.util.Set;

import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.com.oxegastei.backend.entites.DespesaMensalEntity;
import br.com.oxegastei.backend.entites.NaturezaContaEntity;
import br.com.oxegastei.backend.entites.ReceitaMensalEntity;
import br.com.oxegastei.backend.services.EstornoService;
import de.flapdoodle.embed.mongo.distribution.Version;
import de.flapdoodle.embed.mongo.transitions.Mongod;
import de.flapdoodle.embed.mongo.transitions.RunningMongodProcess;
import de.flapdoodle.reverse.TransitionWalker;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.config.JsonPathConfig;
import io.restassured.response.ValidatableResponse;
import io.smallrye.jwt.build.Jwt;
import jakarta.inject.Inject;

@QuarkusTest
@QuarkusTestResource(value = BuscaResourceTest.MongoReal.class, restrictToAnnotatedClass = true)
class BuscaResourceTest {
    private static final String ROTA = "/api/v1/busca/lancamentos";

    /** A busca usa $unionWith, que o servidor em memória dos demais testes não implementa. */
    public static class MongoReal implements QuarkusTestResourceLifecycleManager {
        private TransitionWalker.ReachedState<RunningMongodProcess> servidor;

        @Override public Map<String, String> start() {
            servidor = Mongod.instance().start(Version.Main.V8_0);
            return Map.of("quarkus.mongodb.connection-string",
                    "mongodb://" + servidor.current().getServerAddress(),
                    "quarkus.mongodb.database", "GASTEI_test",
                    "quarkus.mongodb.credentials.username", "",
                    "quarkus.mongodb.credentials.password", "");
        }

        @Override public void stop() {
            if (servidor != null) servidor.close();
        }
    }

    @Inject EstornoService estornos;
    String usuario;
    String outro;

    @BeforeEach void criarUsuarios() {
        usuario = new ObjectId().toHexString();
        outro = new ObjectId().toHexString();
    }

    @Test void exigeAutenticacaoEGrupo() {
        given().contentType("application/json").body("{\"tipo\":\"DESPESA\"}").post(ROTA).then().statusCode(401);
        given().auth().oauth2(Jwt.issuer("oxegastei-backend").subject(usuario).groups(Set.of("outro")).sign())
                .contentType("application/json").body("{\"tipo\":\"DESPESA\"}").post(ROTA).then().statusCode(403);
    }

    @Test void publicaOContratoNoOpenApi() {
        given().get("/q/openapi?format=json").then().statusCode(200)
                .body("paths.'/api/v1/busca/lancamentos'.post.requestBody", notNullValue())
                .body("components.schemas.BuscaLancamentosModel.properties.situacao", notNullValue())
                .body("components.schemas.ResultadoBuscaModel.properties.totais", notNullValue());
    }

    @Test void recusaFiltrosInvalidos() {
        var casos = Map.ofEntries(
                Map.entry("", "ERR-0112"), Map.entry("[]", "ERR-0112"), Map.entry("{x", "ERR-0112"),
                Map.entry("{\"idUsuario\":\"1\",\"tipo\":\"DESPESA\"}", "ERR-0112"),
                Map.entry("{}", "ERR-0113"), Map.entry("{\"pagina\":1,\"limite\":5,\"termo\":null}", "ERR-0113"),
                Map.entry("{\"termo\":\"  a  \"}", "ERR-0114"), Map.entry("{\"termo\":\"" + "a".repeat(101) + "\"}", "ERR-0114"),
                Map.entry("{\"termo\":12}", "ERR-0114"), Map.entry("{\"tipo\":\"despesa\"}", "ERR-0115"),
                Map.entry("{\"situacao\":\"PAGO\"}", "ERR-0116"), Map.entry("{\"dataInicial\":\"01/03/2027\"}", "ERR-0117"),
                Map.entry("{\"dataFinal\":\"2027-02-30\"}", "ERR-0117"),
                Map.entry("{\"dataInicial\":\"2027-03-02\",\"dataFinal\":\"2027-03-01\"}", "ERR-0117"),
                Map.entry("{\"tipo\":\"RECEITA\",\"situacao\":\"VENCIDO\"}", "ERR-0118"),
                Map.entry("{\"valor\":0}", "ERR-0119"), Map.entry("{\"valor\":-1}", "ERR-0119"),
                Map.entry("{\"valor\":1.001}", "ERR-0119"), Map.entry("{\"valor\":\"10\"}", "ERR-0119"),
                Map.entry("{\"valor\":1e400}", "ERR-0119"),
                Map.entry("{\"tipo\":\"DESPESA\",\"limite\":101}", "ERR-0106"),
                Map.entry("{\"tipo\":\"DESPESA\",\"limite\":0}", "ERR-0106"),
                Map.entry("{\"tipo\":\"DESPESA\",\"pagina\":-1}", "ERR-0106"),
                Map.entry("{\"tipo\":\"DESPESA\",\"pagina\":1.5}", "ERR-0106"),
                Map.entry("{\"tipo\":\"DESPESA\",\"pagina\":2147483647,\"limite\":100}", "ERR-0106"));
        casos.forEach((corpo, codigo) -> buscar(usuario, corpo).statusCode(400)
                .body("mensagens[0].codigo", is(codigo)));
    }

    @Test void procuraSemAcentosNaDescricaoENaNaturezaDoProprioUsuario() {
        String saude = natureza(usuario, "Saúde e Farmácia", 2);
        String alheia = natureza(outro, "Farmácia", 1);
        despesa(usuario, "FARMÁCIA do Zé", "10.00", "2027-03-01");
        vincular(despesa(usuario, "Remédios", "20.00", "2027-03-02"), saude);
        vincular(despesa(usuario, "Farma\u0301cia decomposta", "30.00", "2027-03-03"), new ObjectId().toHexString());
        vincular(despesa(usuario, "Padaria", "40.00", "2027-03-04"), alheia);
        despesa(outro, "Farmácia alheia", "999.00", "2027-03-05");

        buscar(usuario, "{\"termo\":\"  farmacia \"}").statusCode(200)
                .body("data.totalRegistros", is(3))
                .body("data.lancamentos.descricao", contains("Farma\u0301cia decomposta", "Remédios", "FARMÁCIA do Zé"))
                .body("data.lancamentos[0]", hasEntry(is("nomeNatureza"), nullValue()))
                .body("data.lancamentos[1].nomeNatureza", is("Saúde e Farmácia"));
        totais(usuario, "{\"termo\":\"FÁRMACIA\"}", "60", "0", "0", "0");
    }

    @Test void trataOTermoComoTextoLiteral() {
        despesa(usuario, "Curso (C++) .*", "10.00", "2027-03-01");
        despesa(usuario, "Curso de Java", "10.00", "2027-03-02");
        for (String termo : new String[] { "(C++)", ".*", "o (c" }) {
            buscar(usuario, "{\"termo\":\"" + termo + "\"}").statusCode(200).body("data.totalRegistros", is(1));
        }
        for (String termo : new String[] { "C.*a", "[a-z]", "\\\\d+" }) {
            buscar(usuario, "{\"termo\":\"" + termo + "\"}").statusCode(200).body("data.totalRegistros", is(0));
        }
    }

    @Test void filtraDatasInclusivasNaViradaDeMesEAno() {
        despesa(usuario, "antes", "1.00", "2026-12-30");
        despesa(usuario, "inicio", "2.00", "2026-12-31");
        var fim = despesa(usuario, "fim", "3.00", "2027-01-01");
        fim.dataVencimentoDespesa = LocalDate.parse("2027-01-01").atTime(23, 59, 59);
        fim.update();
        despesa(usuario, "depois", "4.00", "2027-01-02");
        receita(usuario, "salario", "5.00", "2027-01-01");

        buscar(usuario, "{\"dataInicial\":\"2026-12-31\",\"dataFinal\":\"2027-01-01\"}").statusCode(200)
                .body("data.lancamentos.descricao", contains("fim", "salario", "inicio"))
                .body("data.lancamentos.dataReferencia", contains("2027-01-01", "2027-01-01", "2026-12-31"));
        buscar(usuario, "{\"dataInicial\":\"2027-01-02\"}").body("data.lancamentos.descricao", contains("depois"));
        buscar(usuario, "{\"dataFinal\":\"2026-12-30\"}").body("data.lancamentos.descricao", contains("antes"));
    }

    @Test void separaVencidasPendentesELiquidadas() throws Exception {
        LocalDate hoje = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
        despesa(usuario, "ontem", "10.00", hoje.minusDays(1).toString());
        despesa(usuario, "hoje", "20.00", hoje.toString());
        var paga = despesa(usuario, "paga", "30.00", hoje.minusDays(5).toString());
        estornos.liquidarDespesa(paga.id.toHexString(), usuario, "forma", null, BigDecimal.ZERO, BigDecimal.ZERO,
                paga.valorDespesa, null);
        receita(usuario, "atrasada", "40.00", hoje.minusDays(3).toString());

        buscar(usuario, "{\"situacao\":\"VENCIDO\"}").statusCode(200)
                .body("data.lancamentos.descricao", contains("ontem"))
                .body("data.lancamentos[0].vencido", is(true));
        buscar(usuario, "{\"situacao\":\"PENDENTE\"}")
                .body("data.lancamentos.descricao", contains("hoje", "ontem", "atrasada"))
                .body("data.lancamentos.vencido", contains(false, true, false))
                .body("data.lancamentos[0]", hasEntry(is("valorLiquidado"), nullValue()));
        buscar(usuario, "{\"situacao\":\"LIQUIDADO\"}").body("data.lancamentos.descricao", contains("paga"));
        buscar(usuario, "{\"tipo\":\"RECEITA\"}").body("data.lancamentos.descricao", contains("atrasada"));

        estornos.estornar(paga.id.toHexString(), usuario, true);
        buscar(usuario, "{\"situacao\":\"LIQUIDADO\"}").body("data.totalRegistros", is(0));
        totais(usuario, "{\"tipo\":\"DESPESA\"}", "60", "0", "0", "0");
    }

    @Test void somaDescontosJurosZeroERegistrosAntigos() throws Exception {
        var desconto = despesa(usuario, "desconto", "152.90", "2027-03-01");
        estornos.liquidarDespesa(desconto.id.toHexString(), usuario, "forma", null, new BigDecimal("2.90"),
                BigDecimal.ZERO, desconto.valorDespesa, null);
        var juros = despesa(usuario, "juros", "0.10", "2027-03-02");
        estornos.liquidarDespesa(juros.id.toHexString(), usuario, "forma", null, BigDecimal.ZERO,
                new BigDecimal("0.20"), juros.valorDespesa, null);
        var gratis = despesa(usuario, "gratis", "7.00", "2027-03-03");
        estornos.liquidarDespesa(gratis.id.toHexString(), usuario, "forma", null, new BigDecimal("7.00"),
                BigDecimal.ZERO, gratis.valorDespesa, null);
        var antiga = receita(usuario, "antiga", "0.20", "2027-03-04");
        antiga.isReceitaLiquidada = true;
        antiga.update();

        totais(usuario, "{\"situacao\":\"LIQUIDADO\"}", "160", "150.30", "0.20", "0.20");
        buscar(usuario, "{\"situacao\":\"LIQUIDADO\",\"limite\":1,\"pagina\":1}").statusCode(200)
                .body("data.lancamentos.descricao", contains("gratis"))
                .body("data.lancamentos[0].valorLiquidado.toString()", anyOf(is("0"), is("0.0"), is("0.00")));
        totais(usuario, "{\"situacao\":\"LIQUIDADO\",\"limite\":1,\"pagina\":9}", "160", "150.30", "0.20", "0.20");
    }

    @Test void localizaParcelaPeloValorExato() {
        despesa(usuario, "Geladeira (1/3)", "33.33", "2027-01-10");
        despesa(usuario, "Geladeira (2/3)", "33.33", "2027-02-10");
        despesa(usuario, "Geladeira (3/3)", "33.34", "2027-03-10");
        receita(usuario, "Venda", "33.3", "2027-01-01");

        buscar(usuario, "{\"valor\":33.33}").statusCode(200)
                .body("data.lancamentos.descricao", contains("Geladeira (2/3)", "Geladeira (1/3)"));
        buscar(usuario, "{\"valor\":33.30}").body("data.lancamentos.descricao", contains("Venda"));
        buscar(usuario, "{\"valor\":33.34,\"termo\":\"geladeira\",\"tipo\":\"DESPESA\",\"situacao\":\"PENDENTE\",\"dataInicial\":\"2027-03-10\",\"dataFinal\":\"2027-03-10\"}")
                .body("data.totalRegistros", is(1));
        buscar(usuario, "{\"valor\":33.34,\"tipo\":\"RECEITA\"}").statusCode(200)
                .body("data.totalRegistros", is(0)).body("data.lancamentos", empty())
                .body("data.temProximaPagina", is(false));
        totais(usuario, "{\"termo\":\"inexistente\"}", "0", "0", "0", "0");
    }

    @Test void paginaAsDuasColecoesSemPularNemRepetir() {
        for (int i = 0; i < 13; i++) despesa(usuario, "d" + i, "1.00", i < 12 ? "2027-03-10" : "2027-03-09");
        for (int i = 0; i < 12; i++) receita(usuario, "r" + i, "2.00", i < 11 ? "2027-03-10" : "2027-03-11");
        despesa(outro, "alheia", "500.00", "2027-03-10");

        var ids = new ArrayList<String>();
        var tipos = new ArrayList<String>();
        for (int pagina = 0; pagina < 2; pagina++) {
            var json = buscar(usuario, "{\"dataInicial\":\"2027-03-01\",\"pagina\":" + pagina + "}").statusCode(200)
                    .body("data.totalRegistros", is(25)).body("data.limite", is(20))
                    .body("data.temProximaPagina", is(pagina == 0)).extract().jsonPath();
            ids.addAll(json.getList("data.lancamentos.idLancamento", String.class));
            tipos.addAll(json.getList("data.lancamentos.tipo", String.class));
        }
        assertThat(ids).hasSize(25).doesNotHaveDuplicates();
        assertThat(tipos.get(0)).isEqualTo("RECEITA");
        assertThat(tipos.subList(1, 13)).containsOnly("DESPESA");
        assertThat(tipos.subList(13, 24)).containsOnly("RECEITA");
        assertThat(tipos.get(24)).isEqualTo("DESPESA");
        assertThat(ids.subList(1, 13)).isSortedAccordingTo(java.util.Comparator.reverseOrder());
        totais(usuario, "{\"dataInicial\":\"2027-03-01\"}", "13", "0", "24", "0");
    }

    private ValidatableResponse buscar(String id, String corpo) {
        return given().auth().oauth2(Jwt.issuer("oxegastei-backend").subject(id).groups(Set.of("usuario")).sign())
                .contentType("application/json").body(corpo).post(ROTA).then();
    }

    private void totais(String id, String corpo, String despesas, String pagas, String receitas, String recebidas) {
        var json = buscar(id, corpo).statusCode(200).extract().response().jsonPath(
                JsonPathConfig.jsonPathConfig().numberReturnType(JsonPathConfig.NumberReturnType.BIG_DECIMAL));
        var esperado = Map.of("despesasLancadas", despesas, "despesasPagas", pagas,
                "receitasLancadas", receitas, "receitasRecebidas", recebidas);
        esperado.forEach((campo, valor) -> assertThat(new BigDecimal(json.getString("data.totais." + campo)))
                .as(campo).isEqualByComparingTo(valor));
    }

    private String natureza(String id, String nome, int situacao) {
        var natureza = new NaturezaContaEntity();
        natureza.idUsuario = id;
        natureza.nomeNaturezaConta = nome;
        natureza.codigoTipoLancamentoConta = 1;
        natureza.codigoTipoSituacaoNaturezaConta = situacao;
        natureza.salvar();
        return natureza.id.toHexString();
    }

    private DespesaMensalEntity despesa(String id, String descricao, String valor, String data) {
        var despesa = new DespesaMensalEntity();
        despesa.idUsuario = id;
        despesa.descricaoDespesa = descricao;
        despesa.valorDespesa = new BigDecimal(valor);
        despesa.dataVencimentoDespesa = LocalDate.parse(data).atStartOfDay();
        despesa.salvar();
        return despesa;
    }

    private void vincular(DespesaMensalEntity despesa, String idNatureza) {
        despesa.idNaturezaContaDespesa = idNatureza;
        despesa.update();
    }

    private ReceitaMensalEntity receita(String id, String descricao, String valor, String data) {
        var receita = new ReceitaMensalEntity();
        receita.idUsuario = id;
        receita.textoDescricaoReceita = descricao;
        receita.valorReceita = new BigDecimal(valor);
        receita.dataRecebimentoReceita = LocalDate.parse(data).atStartOfDay();
        receita.salvar();
        return receita;
    }
}
