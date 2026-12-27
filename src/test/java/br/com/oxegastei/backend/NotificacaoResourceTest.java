package br.com.oxegastei.backend;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.com.oxegastei.backend.entites.DadosVencimentoEntity;
import br.com.oxegastei.backend.entites.DespesaMensalEntity;
import br.com.oxegastei.backend.entites.NotificacaoEntity;
import br.com.oxegastei.backend.entites.OrigemNotificacaoEntity;
import br.com.oxegastei.backend.enums.CategoriaNotificacaoEnum;
import br.com.oxegastei.backend.enums.TipoAlertaVencimentoEnum;
import br.com.oxegastei.backend.enums.TipoOrigemNotificacaoEnum;
import br.com.oxegastei.backend.services.EstornoService;
import br.com.oxegastei.backend.services.NotificacaoService;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.specification.RequestSpecification;
import io.smallrye.jwt.build.Jwt;
import jakarta.inject.Inject;

@QuarkusTest
@QuarkusTestResource(value = MongoPersistenceTest.IsolatedMongo.class, restrictToAnnotatedClass = true)
class NotificacaoResourceTest {
    private static final String BASE = "/api/v1/notificacoes";

    @Inject NotificacaoService notificacoes;
    @Inject EstornoService estornos;
    String usuario;
    String outro;

    @BeforeEach void criarUsuarios() {
        usuario = new ObjectId().toHexString();
        outro = new ObjectId().toHexString();
    }

    @Test void exigeAutenticacao() {
        for (String rota : List.of("", "/pendentes", "/preferencias", "/" + new ObjectId())) {
            given().get(BASE + rota).then().statusCode(401);
        }
        given().contentType("application/json").put(BASE + "/leitura").then().statusCode(401);
    }

    @Test void entregaPendentesUmaVezEControlaLeitura() {
        String hoje = notificar(novaDespesa(usuario, 11), null);
        String vencida = notificar(novaDespesa(usuario, 10), null);
        notificar(novaDespesa(outro, 10), null);
        notificar(novaDespesa(usuario, 9), LocalDateTime.now().minusDays(2));

        como(usuario).get(BASE + "/pendentes").then().statusCode(200)
                .body("data.totalNaoLidas", is(2)).body("data.totalPendentes", is(2))
                .body("data.notificacoes.idNotificacao", contains(vencida, hoje))
                .body("data.notificacoes[0].dataVencimento", is("2027-03-10"))
                .body("data.notificacoes[0].valor", is(99.9f))
                .body("data.notificacoes[0].lida", is(false));

        exibir(outro, vencida).statusCode(200);
        como(usuario).get(BASE + "/pendentes").then().body("data.totalPendentes", is(2));
        exibir(usuario, vencida).statusCode(200).body("data", nullValue());
        como(usuario).get(BASE + "/pendentes").then()
                .body("data.notificacoes.idNotificacao", contains(hoje)).body("data.totalNaoLidas", is(2));

        como(usuario).put(BASE + "/" + hoje + "/leitura").then().statusCode(200);
        como(usuario).get(BASE + "/pendentes").then()
                .body("data.totalPendentes", is(0)).body("data.totalNaoLidas", is(1));
        como(usuario).put(BASE + "/leitura").then().statusCode(200);
        como(usuario).get(BASE + "/pendentes").then().body("data.totalNaoLidas", is(0));
        como(outro).get(BASE + "/pendentes").then().body("data.totalNaoLidas", is(1));
    }

    @Test void paginaSemPularNemRepetir() {
        for (int dia = 1; dia <= 5; dia++) notificar(novaDespesa(usuario, dia), null);
        var ids = new java.util.ArrayList<String>();
        for (int pagina = 0; pagina < 3; pagina++) {
            var data = como(usuario).get(BASE + "?limite=2&pagina=" + pagina).then().statusCode(200)
                    .body("data.temProximaPagina", is(pagina < 2)).extract().jsonPath();
            ids.addAll(data.getList("data.notificacoes.idNotificacao", String.class));
        }
        assertThat(ids).hasSize(5).doesNotHaveDuplicates();
        como(usuario).get(BASE + "?limite=101").then().statusCode(400).body("mensagens[0].codigo", is("ERR-0106"));
        como(usuario).get(BASE + "?pagina=x").then().statusCode(400);
    }

    @Test void detalheMostraSituacaoAtualDoLancamento() throws Exception {
        var despesa = novaDespesa(usuario, 10);
        String id = notificar(despesa, null);
        como(usuario).get(BASE + "/" + id).then().statusCode(200)
                .body("data.titulo", is("Teste")).body("data.lida", is(false))
                .body("data.lancamento.descricao", is("Internet")).body("data.lancamento.liquidado", is(false));

        estornos.liquidarDespesa(despesa.id.toHexString(), usuario, "forma", null, BigDecimal.ZERO, BigDecimal.ZERO,
                despesa.valorDespesa, null);
        como(usuario).get(BASE + "/" + id).then()
                .body("data.situacao", is("ENCERRADA")).body("data.lancamento.liquidado", is(true));
        como(usuario).get(BASE + "/pendentes").then().body("data.totalNaoLidas", is(0));
        como(usuario).get(BASE).then().body("data.notificacoes", hasSize(1));

        DespesaMensalEntity.deleteById(despesa.id);
        como(usuario).get(BASE + "/" + id).then().statusCode(200).body("data.lancamento", nullValue());
    }

    @Test void negaNotificacaoDeOutroUsuarioEIdInvalido() {
        String id = notificar(novaDespesa(usuario, 10), null);
        como(outro).get(BASE + "/" + id).then().statusCode(400).body("mensagens[0].codigo", is("ERR-0109"));
        como(outro).put(BASE + "/" + id + "/leitura").then().statusCode(400);
        como(usuario).get(BASE + "/invalido").then().statusCode(400).body("mensagens[0].codigo", is("ERR-0109"));
        exibir(usuario).statusCode(400).body("mensagens[0].codigo", is("ERR-0110"));
        exibir(usuario, "invalido").statusCode(400);
        como(usuario).get(BASE + "/pendentes").then().body("data.totalPendentes", is(1));
    }

    @Test void consultaEAlteraPreferencias() {
        como(usuario).get(BASE + "/preferencias").then().statusCode(200)
                .body("data.despesa.diasAntecedencia", is(1)).body("data.receita.horaAviso", is(9))
                .body("data.opcoesDiasAntecedencia", contains(1, 2, 3))
                .body("data.opcoesHoraAviso", contains(9, 10, 11, 12));
        como(usuario).body("{\"despesa\":{\"diasAntecedencia\":3}}").put(BASE + "/preferencias").then().statusCode(200)
                .body("data.despesa.diasAntecedencia", is(3)).body("data.despesa.horaAviso", is(9))
                .body("data.receita.diasAntecedencia", is(1));
        como(outro).get(BASE + "/preferencias").then().body("data.despesa.diasAntecedencia", is(1));
        como(usuario).body("{\"despesa\":{\"diasAntecedencia\":4}}").put(BASE + "/preferencias").then()
                .statusCode(400).body("mensagens[0].codigo", is("ERR-0107"));
        como(usuario).body("{\"receita\":{\"horaAviso\":8}}").put(BASE + "/preferencias").then()
                .statusCode(400).body("mensagens[0].codigo", is("ERR-0108"));
        como(usuario).body("{}").put(BASE + "/preferencias").then()
                .statusCode(400).body("mensagens[0].codigo", is("ERR-0111"));
        como(usuario).get(BASE + "/preferencias").then().body("data.despesa.diasAntecedencia", is(3));
    }

    private RequestSpecification como(String id) {
        return given().auth().oauth2(Jwt.issuer("oxegastei-backend").subject(id).groups(Set.of("usuario")).sign())
                .contentType("application/json");
    }

    private io.restassured.response.ValidatableResponse exibir(String id, String... notificacoes) {
        return como(id).body(Map.of("idsNotificacoes", List.of(notificacoes))).post(BASE + "/exibidas").then();
    }

    private DespesaMensalEntity novaDespesa(String id, int dia) {
        var despesa = new DespesaMensalEntity();
        despesa.idUsuario = id;
        despesa.descricaoDespesa = "Internet";
        despesa.valorDespesa = new BigDecimal("99.90");
        despesa.dataVencimentoDespesa = LocalDate.of(2027, 3, dia).atStartOfDay();
        despesa.salvar();
        return despesa;
    }

    private String notificar(DespesaMensalEntity despesa, LocalDateTime expiracao) {
        var notificacao = new NotificacaoEntity();
        notificacao.idUsuario = despesa.idUsuario;
        notificacao.categoria = CategoriaNotificacaoEnum.VENCIMENTO;
        notificacao.titulo = "Teste";
        notificacao.mensagem = "Mensagem";
        notificacao.dataHoraExpiracao = expiracao;
        notificacao.origem = new OrigemNotificacaoEntity();
        notificacao.origem.tipo = TipoOrigemNotificacaoEnum.DESPESA_MENSAL;
        notificacao.origem.idOrigem = despesa.id.toHexString();
        notificacao.dadosVencimento = new DadosVencimentoEntity();
        notificacao.dadosVencimento.tipoAlerta = TipoAlertaVencimentoEnum.VENCE_HOJE;
        notificacao.dadosVencimento.dataVencimento = despesa.dataVencimentoDespesa.toLocalDate();
        notificacao.dadosVencimento.valor = despesa.valorDespesa;
        assertThat(notificacoes.registrar(notificacao, despesa.id.toHexString())).isTrue();
        return notificacao.id.toHexString();
    }
}
