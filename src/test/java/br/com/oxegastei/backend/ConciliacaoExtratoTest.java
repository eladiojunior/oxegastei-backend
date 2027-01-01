package br.com.oxegastei.backend;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.com.oxegastei.backend.entites.DespesaMensalEntity;
import br.com.oxegastei.backend.entites.ReceitaMensalEntity;
import br.com.oxegastei.backend.helper.Conciliador;
import br.com.oxegastei.backend.helper.Conciliador.Confianca;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ValidatableResponse;
import io.smallrye.jwt.build.Jwt;

@QuarkusTest
@QuarkusTestResource(value = MongoPersistenceTest.IsolatedMongo.class, restrictToAnnotatedClass = true)
class ConciliacaoExtratoTest {
    private static final String BASE = "/api/v1/extratos";
    String usuario;
    String token;
    String forma;
    String formaReceita;

    @BeforeEach void preparar() {
        usuario = new ObjectId().toHexString();
        token = Jwt.issuer("oxegastei-backend").subject(usuario).groups(Set.of("usuario")).sign();
        forma = criarForma("Débito", 1);
        formaReceita = criarForma("Crédito", 2);
    }

    @Test void classificaAConfiancaPorValorDataEIndicio() {
        LocalDate dia = LocalDate.parse("2026-12-10");
        BigDecimal cem = new BigDecimal("100.00");
        assertThat(Conciliador.avaliar(cem, dia, cem, dia, false, true)).isEqualTo(Confianca.FORTE);
        assertThat(Conciliador.avaliar(cem, dia, cem, dia, false, false)).isEqualTo(Confianca.PROVAVEL);
        assertThat(Conciliador.avaliar(cem, dia, cem, dia.minusDays(20), true, true)).isEqualTo(Confianca.PROVAVEL);
        assertThat(Conciliador.avaliar(cem, dia, cem, dia.minusDays(31), true, true)).isNull();
        assertThat(Conciliador.avaliar(new BigDecimal("110.00"), dia, cem, dia, true, false)).isEqualTo(Confianca.PROVAVEL);
        assertThat(Conciliador.avaliar(new BigDecimal("110.00"), dia, cem, dia, false, false)).isNull();
        assertThat(Conciliador.avaliar(new BigDecimal("121.00"), dia, cem, dia, true, false)).isNull();
    }

    @Test void sugereSemAlterarELiquidaSomenteOConfirmado() {
        String aluguel = despesa("Aluguel", "800.00", "2026-12-05", forma);
        String energia = despesa("Energia Neoenergia", "150.00", "2026-12-08", forma);
        String salario = receita("Salário", "1000.00", "2026-12-05");
        importar(linha("1", "-800.00", "20261205", "Imobiliária Fictícia")
                + linha("2", "-156.40", "20261209", "NEOENERGIA") + linha("3", "1000.00", "20261204", "Empresa Fictícia")
                + linha("4", "-33.00", "20261209", "Padaria"));

        var sugestoes = sugestoes().statusCode(200).body("data.itens.size()", is(3))
                .body("data.itens.find { it.nome == 'Imobiliária Fictícia' }.idRegistroPreSelecionado", is(aluguel))
                .body("data.itens.find { it.nome == 'NEOENERGIA' }.idRegistroPreSelecionado", nullValue())
                .body("data.itens.find { it.nome == 'NEOENERGIA' }.candidatos[0].diferenca", is(6.40f))
                .extract();
        assertThat((int) DespesaMensalEntity.count("idUsuario = ?1 and hasDespesaLiquidada = ?2", usuario, true)).isZero();
        given().auth().oauth2(token).get(BASE + "/pendencias").then()
                .body("data.grupos.find { it.nome == 'Padaria' }.lancamentos[0].possuiConciliacao", is(false))
                .body("data.grupos.find { it.nome == 'NEOENERGIA' }.lancamentos[0].possuiConciliacao", is(true));

        conciliar(List.of(escolha(id(sugestoes, "Imobiliária Fictícia"), aluguel, null),
                escolha(id(sugestoes, "NEOENERGIA"), energia, null),
                escolha(id(sugestoes, "Empresa Fictícia"), salario, formaReceita)))
                .statusCode(200).body("data.quantidadeProcessada", is(3));

        DespesaMensalEntity paga = DespesaMensalEntity.findById(new ObjectId(energia));
        assertThat(paga.hasDespesaLiquidada).isTrue();
        assertThat(paga.dataLiquidacao).hasToString("2026-12-09");
        assertThat(paga.valorMultaJurosLiquidacaoDespesa).isEqualByComparingTo("6.40");
        assertThat(paga.valorTotalLiquidacaoDespesa).isEqualByComparingTo("156.40");
        ReceitaMensalEntity recebida = ReceitaMensalEntity.findById(new ObjectId(salario));
        assertThat(recebida.isReceitaLiquidada).isTrue();
        assertThat(recebida.valorTotalLiquidacaoReceita).isEqualByComparingTo("1000.00");
        sugestoes().body("data.itens.size()", is(0));
    }

    @Test void ajustaOValorVariavelELembraNoMesSeguinte() {
        String natureza = criarNatureza("Serviços", 1);
        var primeira = despesaComNatureza("Internet", "100.00", "2026-11-10", null, natureza);
        importar(linha("1", "-100.00", "20261110", "Provedor XY"));
        String linha1 = sugestoes().extract().path("data.itens[0].idLancamento");
        conciliar(List.of(escolha(linha1, primeira, null))).statusCode(400).body("mensagens[0].codigo", is("ERR-0136"));
        conciliar(List.of(escolha(linha1, primeira, forma))).statusCode(200);

        String segunda = despesaComNatureza("Internet", "100.00", "2026-12-10", null, natureza);
        importar(linha("2", "-112.00", "20261210", "Provedor XY"));
        var item = new HashMap<String, Object>(escolha(sugestoes().body("data.itens[0].candidatos[0].idRegistro", is(segunda))
                .body("data.itens[0].candidatos[0].idFormaLancamento", is(forma))
                .extract().path("data.itens[0].idLancamento"), segunda, null));
        item.put("ajustarValor", true);
        conciliar(List.of(item)).statusCode(200);
        DespesaMensalEntity paga = DespesaMensalEntity.findById(new ObjectId(segunda));
        assertThat(paga.valorDespesa).isEqualByComparingTo("112.00");
        assertThat(paga.valorMultaJurosLiquidacaoDespesa).isEqualByComparingTo("0");
    }

    @Test void naoPreSelecionaQuandoHaDisputaERecusaEscolhasInvalidas() {
        String conta = despesa("Mensalidade", "50.00", "2026-12-10", forma);
        String ganho = receita("Venda", "50.00", "2026-12-10");
        importar(linha("1", "-50.00", "20261210", "Loja A") + linha("2", "-50.00", "20261211", "Loja B"));
        var sugestoes = sugestoes().body("data.itens.size()", is(2))
                .body("data.itens.idRegistroPreSelecionado", everyItem(nullValue())).extract();
        String a = id(sugestoes, "Loja A");
        String b = id(sugestoes, "Loja B");

        conciliar(List.of(escolha(a, conta, null), escolha(b, conta, null))).statusCode(400)
                .body("mensagens[0].codigo", is("ERR-0135"));
        conciliar(List.of(escolha(a, ganho, formaReceita))).statusCode(400).body("mensagens[0].codigo", is("ERR-0134"));
        sugestoes().body("data.itens.size()", is(2));
        conciliar(List.of(escolha(a, conta, null))).statusCode(200);
        conciliar(List.of(escolha(b, conta, null))).statusCode(400).body("mensagens[0].codigo", is("ERR-0134"));
    }

    private static String id(io.restassured.response.ExtractableResponse<?> resposta, String nome) {
        return resposta.path("data.itens.find { it.nome == '" + nome + "' }.idLancamento");
    }

    private static Map<String, Object> escolha(String lancamento, String registro, String idForma) {
        var item = new HashMap<String, Object>(Map.of("idLancamento", lancamento, "idRegistro", registro));
        if (idForma != null) item.put("idFormaLancamento", idForma);
        return item;
    }

    private ValidatableResponse sugestoes() {
        return given().auth().oauth2(token).get(BASE + "/conciliacoes").then();
    }

    private ValidatableResponse conciliar(List<?> itens) {
        return given().auth().oauth2(token).contentType("application/json").body(Map.of("itens", itens))
                .post(BASE + "/conciliacoes").then();
    }

    private String despesa(String descricao, String valor, String data, String idForma) {
        return despesaComNatureza(descricao, valor, data, idForma, null);
    }

    private String despesaComNatureza(String descricao, String valor, String data, String idForma, String natureza) {
        var despesa = new DespesaMensalEntity();
        despesa.idUsuario = usuario;
        despesa.descricaoDespesa = descricao;
        despesa.valorDespesa = new BigDecimal(valor);
        despesa.dataVencimentoDespesa = LocalDate.parse(data).atStartOfDay();
        despesa.idFormaLancamento = idForma;
        despesa.idNaturezaContaDespesa = natureza;
        despesa.salvar();
        return despesa.id.toHexString();
    }

    private String receita(String descricao, String valor, String data) {
        var receita = new ReceitaMensalEntity();
        receita.idUsuario = usuario;
        receita.textoDescricaoReceita = descricao;
        receita.valorReceita = new BigDecimal(valor);
        receita.dataRecebimentoReceita = LocalDate.parse(data).atStartOfDay();
        receita.salvar();
        return receita.id.toHexString();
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

    private void importar(String linhas) {
        String ofx = "OFXHEADER:100\n\n<OFX><STMTRS><CURDEF>BRL</CURDEF><BANKACCTFROM><BANKID>323</BANKID>"
                + "<ACCTID>77</ACCTID></BANKACCTFROM><BANKTRANLIST>\n" + linhas + "</BANKTRANLIST></STMTRS></OFX>";
        given().auth().oauth2(token).multiPart("arquivo", "a.ofx", ofx.getBytes(StandardCharsets.UTF_8))
                .multiPart("nomeTitularConta", "Titular").multiPart("numeroAgencia", "1")
                .post(BASE + "/importacoes").then().statusCode(200);
    }

    private static String linha(String id, String valor, String data, String nome) {
        return "<STMTTRN><DTPOSTED>" + data + "</DTPOSTED><TRNAMT>" + valor + "</TRNAMT><FITID>" + id
                + "</FITID><NAME>" + nome + "</NAME></STMTTRN>\n";
    }
}
