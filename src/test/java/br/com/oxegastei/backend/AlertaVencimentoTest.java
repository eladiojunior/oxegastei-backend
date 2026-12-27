package br.com.oxegastei.backend;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.com.oxegastei.backend.entites.DespesaMensalEntity;
import br.com.oxegastei.backend.entites.NotificacaoEntity;
import br.com.oxegastei.backend.entites.PreferenciaAlertaEntity;
import br.com.oxegastei.backend.entites.ReceitaMensalEntity;
import br.com.oxegastei.backend.entites.UsuarioEntity;
import br.com.oxegastei.backend.enums.SituacaoNotificacaoEnum;
import br.com.oxegastei.backend.enums.TipoSituacaoEnum;
import br.com.oxegastei.backend.services.AlertaVencimentoService;
import br.com.oxegastei.backend.services.EstornoService;
import br.com.oxegastei.backend.services.PreferenciaNotificacaoService;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;

@QuarkusTest
@QuarkusTestResource(value = MongoPersistenceTest.IsolatedMongo.class, restrictToAnnotatedClass = true)
class AlertaVencimentoTest {
    private static final LocalDate VENCIMENTO = LocalDate.of(2027, 3, 10);

    @Inject AlertaVencimentoService alertas;
    @Inject PreferenciaNotificacaoService preferencias;
    @Inject EstornoService estornos;
    String usuario;

    @BeforeEach void criarUsuario() {
        usuario = novoUsuario(TipoSituacaoEnum.Ativo);
    }

    @Test void respeitaPadraoHoraEEtapasDaDespesa() {
        novaDespesa(usuario);
        alertas.processar(as(8, 23));
        alertas.processar(as(9, 8));
        assertThat(ativas()).isEmpty();

        alertas.processar(as(9, 9));
        alertas.processar(as(9, 9));
        assertThat(ativas()).containsExactly("A_VENCER");
        NotificacaoEntity primeira = todas().get(0);
        assertThat(primeira.titulo).isEqualTo("Despesa a vencer");
        assertThat(primeira.mensagem)
                .isEqualTo("A despesa \"Aluguel\", no valor de R$ 1.250,50, vence em 10/03/2027.");
        assertThat(primeira.destino).isEqualTo("DESPESAS_MENSAIS");

        alertas.processar(as(10, 8));
        assertThat(ativas()).isEmpty();
        alertas.processar(as(10, 15));
        assertThat(ativas()).containsExactly("VENCE_HOJE");
        alertas.processar(as(11, 9));
        assertThat(ativas()).containsExactly("VENCIDA");
        alertas.processar(as(12, 9));
        alertas.processar(as(20, 9));
        assertThat(ativas()).containsExactly("VENCIDA");
        assertThat(todas()).hasSize(3);
    }

    @Test void receitaNaoGeraAlertaDeVencida() {
        novaReceita();
        alertas.processar(as(9, 9));
        assertThat(ativas()).containsExactly("A_VENCER");
        alertas.processar(as(10, 9));
        assertThat(ativas()).containsExactly("VENCE_HOJE");
        alertas.processar(as(11, 9));
        assertThat(ativas()).isEmpty();
        assertThat(todas()).hasSize(2);
    }

    @Test void aplicaPreferenciasSeparadasDeDespesaEReceita() throws Exception {
        preferencias.alterar(usuario, new PreferenciaAlertaEntity(3, 12), new PreferenciaAlertaEntity(2, 10));
        novaDespesa(usuario);
        novaReceita();
        alertas.processar(as(6, 12));
        alertas.processar(as(7, 11));
        assertThat(todas()).isEmpty();
        alertas.processar(as(7, 12));
        assertThat(todas()).extracting(item -> item.destino).containsExactly("DESPESAS_MENSAIS");
        alertas.processar(as(8, 9));
        assertThat(todas()).hasSize(1);
        alertas.processar(as(8, 10));
        assertThat(todas()).extracting(item -> item.destino)
                .containsExactlyInAnyOrder("DESPESAS_MENSAIS", "RECEITAS_MENSAIS");
    }

    @Test void encerraAoLiquidarEReativaAposEstorno() throws Exception {
        var despesa = novaDespesa(usuario);
        var receita = novaReceita();
        alertas.processar(as(9, 9));
        NotificacaoEntity.update("dataHoraExibicao", as(9, 10)).where("idUsuario", usuario);

        liquidar(despesa);
        estornos.liquidarReceita(receita.id.toHexString(), usuario, "forma", receita.valorReceita, null);
        assertThat(ativas()).isEmpty();
        alertas.processar(as(9, 10));
        assertThat(ativas()).isEmpty();

        estornos.estornar(despesa.id.toHexString(), usuario, true);
        alertas.processar(as(9, 11));
        assertThat(ativas()).containsExactly("A_VENCER");
        assertThat(todas()).hasSize(2);
        assertThat(todas().stream().filter(item -> item.situacao == SituacaoNotificacaoEnum.ATIVA).findFirst()
                .orElseThrow().dataHoraExibicao).isNull();
    }

    @Test void acompanhaMudancaDeValorDataEExclusao() throws Exception {
        var despesa = novaDespesa(usuario);
        alertas.processar(as(9, 9));
        NotificacaoEntity.update("dataHoraExibicao", as(9, 10)).where("idUsuario", usuario);

        despesa.valorDespesa = new BigDecimal("80.00");
        estornos.atualizarDespesa(despesa);
        assertThat(ativas()).hasSize(1);
        alertas.processar(as(9, 10));
        assertThat(todas()).hasSize(1);
        assertThat(todas().get(0).mensagem).contains("R$ 80,00");
        assertThat(todas().get(0).dadosVencimento.valor).isEqualByComparingTo("80.00");
        assertThat(todas().get(0).dataHoraExibicao).isNotNull();

        despesa.dataVencimentoDespesa = VENCIMENTO.plusDays(5).atStartOfDay();
        estornos.atualizarDespesa(despesa);
        assertThat(ativas()).isEmpty();
        alertas.processar(as(14, 9));
        assertThat(ativas()).containsExactly("A_VENCER");

        estornos.excluirPendente(despesa.id.toHexString(), usuario, true);
        assertThat(ativas()).isEmpty();
    }

    @Test void jobEncerraQuandoLancamentoMudouSemPassarPeloServico() {
        var despesa = novaDespesa(usuario);
        alertas.processar(as(9, 9));
        despesa.delete();
        alertas.processar(as(9, 9));
        assertThat(ativas()).isEmpty();
    }

    @Test void notificaBloqueadoMasNaoInativoOuEmValidacao() {
        String bloqueado = novoUsuario(TipoSituacaoEnum.Bloqueado);
        String inativo = novoUsuario(TipoSituacaoEnum.Inativo);
        String emValidacao = novoUsuario(TipoSituacaoEnum.EmValidacao);
        for (String id : List.of(bloqueado, inativo, emValidacao)) novaDespesa(id);
        alertas.processar(as(9, 9));
        assertThat(NotificacaoEntity.count("idUsuario", bloqueado)).isEqualTo(1);
        assertThat(NotificacaoEntity.count("idUsuario", inativo)).isZero();
        assertThat(NotificacaoEntity.count("idUsuario", emValidacao)).isZero();
        assertThat(todas()).isEmpty();
    }

    @Test void recuperaVencidaAposParadaMasIgnoraCadastroRetroativo() {
        novaDespesa(usuario);
        alertas.processar(as(13, 9));
        assertThat(ativas()).containsExactly("VENCIDA");

        String outro = novoUsuario(TipoSituacaoEnum.Ativo);
        var retroativa = novaDespesa(outro);
        retroativa.dataHoraRegistroDespesa = as(11, 8);
        retroativa.salvar();
        alertas.processar(as(11, 9));
        assertThat(NotificacaoEntity.count("idUsuario", outro)).isZero();
    }

    private LocalDateTime as(int dia, int hora) {
        return LocalDate.of(2027, 3, dia).atTime(hora, 0);
    }

    private List<NotificacaoEntity> todas() {
        return NotificacaoEntity.list("idUsuario", usuario);
    }

    private List<String> ativas() {
        return todas().stream().filter(item -> item.situacao == SituacaoNotificacaoEnum.ATIVA)
                .map(item -> item.dadosVencimento.tipoAlerta.name()).toList();
    }

    private String novoUsuario(TipoSituacaoEnum situacao) {
        var entidade = new UsuarioEntity();
        entidade.nomeUsuario = "Pessoa";
        entidade.codigoTipoSituacaoUsuario = situacao.getCodigo();
        entidade.salvar();
        return entidade.id.toHexString();
    }

    private DespesaMensalEntity novaDespesa(String idUsuario) {
        var despesa = new DespesaMensalEntity();
        despesa.idUsuario = idUsuario;
        despesa.descricaoDespesa = "Aluguel";
        despesa.valorDespesa = new BigDecimal("1250.50");
        despesa.dataVencimentoDespesa = VENCIMENTO.atStartOfDay();
        despesa.dataHoraRegistroDespesa = LocalDateTime.of(2027, 3, 1, 10, 0);
        despesa.salvar();
        return despesa;
    }

    private ReceitaMensalEntity novaReceita() {
        var receita = new ReceitaMensalEntity();
        receita.idUsuario = usuario;
        receita.textoDescricaoReceita = "Salario";
        receita.valorReceita = new BigDecimal("3000.00");
        receita.dataRecebimentoReceita = VENCIMENTO.atStartOfDay();
        receita.salvar();
        return receita;
    }

    private void liquidar(DespesaMensalEntity despesa) throws Exception {
        estornos.liquidarDespesa(despesa.id.toHexString(), usuario, "forma", null, BigDecimal.ZERO, BigDecimal.ZERO,
                despesa.valorDespesa, null);
    }
}
