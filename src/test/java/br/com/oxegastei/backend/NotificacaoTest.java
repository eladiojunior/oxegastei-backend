package br.com.oxegastei.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;

import org.bson.types.ObjectId;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Test;

import br.com.oxegastei.backend.entites.DadosVencimentoEntity;
import br.com.oxegastei.backend.entites.DespesaFixaEntity;
import br.com.oxegastei.backend.entites.DespesaMensalEntity;
import br.com.oxegastei.backend.entites.NotificacaoEntity;
import br.com.oxegastei.backend.entites.OrigemNotificacaoEntity;
import br.com.oxegastei.backend.entites.PreferenciaAlertaEntity;
import br.com.oxegastei.backend.entites.PreferenciaNotificacaoEntity;
import br.com.oxegastei.backend.entites.ReceitaFixaEntity;
import br.com.oxegastei.backend.entites.ReceitaMensalEntity;
import br.com.oxegastei.backend.enums.CategoriaNotificacaoEnum;
import br.com.oxegastei.backend.enums.SituacaoNotificacaoEnum;
import br.com.oxegastei.backend.enums.TipoAlertaVencimentoEnum;
import br.com.oxegastei.backend.enums.TipoOrigemNotificacaoEnum;
import br.com.oxegastei.backend.infra.ServiceException;
import br.com.oxegastei.backend.services.NotificacaoService;
import br.com.oxegastei.backend.services.PreferenciaNotificacaoService;
import br.com.oxegastei.backend.services.ProcessamentoRecorrenteService;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;

@QuarkusTest
@QuarkusTestResource(value = MongoPersistenceTest.IsolatedMongo.class, restrictToAnnotatedClass = true)
class NotificacaoTest {
    @Inject ProcessamentoRecorrenteService recorrentes;
    @Inject PreferenciaNotificacaoService preferencias;
    @Inject NotificacaoService notificacoes;

    @Test void perfilDeTesteNaoEnviaEmailReal() {
        assertThat(ConfigProvider.getConfig().getValue("quarkus.mailer.mock", Boolean.class)).isTrue();
    }

    @Test void incluiProximoMesSomenteNosTresUltimosDias() {
        assertThat(recorrentes.competencias(LocalDate.of(2027, 1, 28))).containsExactly(YearMonth.of(2027, 1));
        assertThat(recorrentes.competencias(LocalDate.of(2027, 1, 29)))
                .containsExactly(YearMonth.of(2027, 1), YearMonth.of(2027, 2));
        assertThat(recorrentes.competencias(LocalDate.of(2027, 2, 25))).hasSize(1);
        assertThat(recorrentes.competencias(LocalDate.of(2027, 2, 26))).hasSize(2);
        assertThat(recorrentes.competencias(LocalDate.of(2026, 12, 31)))
                .containsExactly(YearMonth.of(2026, 12), YearMonth.of(2027, 1));
    }

    @Test void antecipaFixasDoInicioDoMesSemDuplicar() {
        String usuario = new ObjectId().toHexString();
        var despesa = new DespesaFixaEntity();
        despesa.idUsuario = usuario;
        despesa.codigoTipoSituacaoDespesaFixa = 1;
        despesa.descricaoDespesaFixa = "Aluguel";
        despesa.diaVencimentoDespesaFixa = 1;
        despesa.valorDespesaFixa = new BigDecimal("900.00");
        despesa.salvar();
        var receita = new ReceitaFixaEntity();
        receita.idUsuario = usuario;
        receita.codigoTipoSituacaoReceitaFixa = 1;
        receita.descricaoReceitaFixa = "Salario";
        receita.diaRecebimentoReceitaFixa = 1;
        receita.valorReceitaFixa = new BigDecimal("3000.00");
        receita.salvar();

        recorrentes.processar(LocalDate.of(2027, 1, 28));
        assertThat(DespesaMensalEntity.count("idUsuario = ?1", usuario)).isEqualTo(1);
        recorrentes.processar(LocalDate.of(2027, 1, 31));
        recorrentes.processar(LocalDate.of(2027, 2, 1));

        java.util.List<DespesaMensalEntity> mensais = DespesaMensalEntity.find("idUsuario = ?1", usuario).list();
        assertThat(mensais)
                .extracting(item -> item.dataVencimentoDespesa.toLocalDate())
                .containsExactlyInAnyOrder(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 2, 1));
        assertThat(ReceitaMensalEntity.count("idUsuario = ?1", usuario)).isEqualTo(2);
    }

    @Test void aplicaPadraoESalvaPreferenciasSeparadasPorUsuario() throws Exception {
        String usuario = new ObjectId().toHexString();
        var padrao = preferencias.obter(usuario);
        assertThat(padrao.despesa.diasAntecedencia).isEqualTo(1);
        assertThat(padrao.receita.horaAviso).isEqualTo(9);
        assertThat(PreferenciaNotificacaoEntity.<PreferenciaNotificacaoEntity>findById(new ObjectId(usuario))).isNull();

        preferencias.alterar(usuario, new PreferenciaAlertaEntity(3, null), null);
        preferencias.alterar(usuario, null, new PreferenciaAlertaEntity(null, 12));

        var salva = preferencias.obter(usuario);
        assertThat(salva.despesa.diasAntecedencia).isEqualTo(3);
        assertThat(salva.despesa.horaAviso).isEqualTo(9);
        assertThat(salva.receita.diasAntecedencia).isEqualTo(1);
        assertThat(salva.receita.horaAviso).isEqualTo(12);
        assertThat(preferencias.obter(new ObjectId().toHexString()).despesa.diasAntecedencia).isEqualTo(1);
    }

    @Test void rejeitaPreferenciasForaDasOpcoes() {
        String usuario = new ObjectId().toHexString();
        for (int dias : new int[] { 0, 4 }) {
            assertThatThrownBy(() -> preferencias.alterar(usuario, new PreferenciaAlertaEntity(dias, 9), null))
                    .isInstanceOf(ServiceException.class);
        }
        for (int hora : new int[] { 8, 13 }) {
            assertThatThrownBy(() -> preferencias.alterar(usuario, null, new PreferenciaAlertaEntity(1, hora)))
                    .isInstanceOf(ServiceException.class);
        }
        assertThat(PreferenciaNotificacaoEntity.<PreferenciaNotificacaoEntity>findById(new ObjectId(usuario))).isNull();
    }

    @Test void registraNotificacaoUmaVezPorUsuarioEChave() {
        String usuario = new ObjectId().toHexString();
        String outro = new ObjectId().toHexString();
        String origem = new ObjectId().toHexString();
        var primeira = novaNotificacao(usuario, origem);
        assertThat(notificacoes.registrar(primeira, "chave")).isTrue();
        assertThat(notificacoes.registrar(novaNotificacao(usuario, origem), "chave")).isFalse();
        assertThat(notificacoes.registrar(novaNotificacao(outro, origem), "chave")).isTrue();
        assertThat(notificacoes.registrar(novaNotificacao(usuario, origem), "outra")).isTrue();

        NotificacaoEntity salva = NotificacaoEntity.findById(primeira.id);
        assertThat(salva.situacao).isEqualTo(SituacaoNotificacaoEnum.ATIVA);
        assertThat(salva.categoria).isEqualTo(CategoriaNotificacaoEnum.VENCIMENTO);
        assertThat(salva.origem.idOrigem).isEqualTo(origem);
        assertThat(salva.dadosVencimento.dataVencimento).isEqualTo(LocalDate.of(2027, 1, 10));
        assertThat(salva.dadosVencimento.valor).isEqualByComparingTo("150.75");
        assertThat(salva.dataHoraExibicao).isNull();
        assertThat(NotificacaoEntity.count("origem.idOrigem", origem)).isEqualTo(3);
    }

    private NotificacaoEntity novaNotificacao(String usuario, String origem) {
        var notificacao = new NotificacaoEntity();
        notificacao.idUsuario = usuario;
        notificacao.categoria = CategoriaNotificacaoEnum.VENCIMENTO;
        notificacao.titulo = "Despesa a vencer";
        notificacao.origem = new OrigemNotificacaoEntity();
        notificacao.origem.tipo = TipoOrigemNotificacaoEnum.DESPESA_MENSAL;
        notificacao.origem.idOrigem = origem;
        notificacao.dadosVencimento = new DadosVencimentoEntity();
        notificacao.dadosVencimento.tipoAlerta = TipoAlertaVencimentoEnum.A_VENCER;
        notificacao.dadosVencimento.dataVencimento = LocalDate.of(2027, 1, 10);
        notificacao.dadosVencimento.valor = new BigDecimal("150.75");
        return notificacao;
    }
}
