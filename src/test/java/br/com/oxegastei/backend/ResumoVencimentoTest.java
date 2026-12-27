package br.com.oxegastei.backend;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.com.oxegastei.backend.entites.DespesaMensalEntity;
import br.com.oxegastei.backend.entites.PreferenciaAlertaEntity;
import br.com.oxegastei.backend.entites.ReceitaMensalEntity;
import br.com.oxegastei.backend.entites.RegistroEnvioEmailEntity;
import br.com.oxegastei.backend.entites.UsuarioEntity;
import br.com.oxegastei.backend.enums.TipoSituacaoEnum;
import br.com.oxegastei.backend.services.AlertaVencimentoService.AlertaCalculado;
import br.com.oxegastei.backend.services.EmailService;
import br.com.oxegastei.backend.services.PreferenciaNotificacaoService;
import br.com.oxegastei.backend.services.ResumoVencimentoService;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;

@QuarkusTest
@QuarkusTestResource(value = MongoPersistenceTest.IsolatedMongo.class, restrictToAnnotatedClass = true)
class ResumoVencimentoTest {
    @Inject ResumoVencimentoService resumos;
    @Inject PreferenciaNotificacaoService preferencias;
    @Inject MockMailbox caixa;
    String usuario;
    String email;

    @BeforeEach void criarUsuario() {
        // Os testes usam as mesmas datas; sem a limpeza, os usuários de um receberiam e-mail no outro.
        DespesaMensalEntity.deleteAll();
        ReceitaMensalEntity.deleteAll();
        caixa.clear();
        var entidade = novoUsuario(TipoSituacaoEnum.Ativo);
        usuario = entidade.id.toHexString();
        email = entidade.emailUsuario;
    }

    @Test void reuneAlertasEmUmUnicoEmailPorDia() {
        novaDespesa("Luz", 9);
        novaDespesa("Aluguel", 10);
        novaDespesa("Internet", 11);
        novaDespesa("Escola", 12);
        novaReceita("Salario", 10);
        resumos.processar(as(10, 8, 59));
        assertThat(recebidos()).isEmpty();
        resumos.processar(as(10, 9, 0));
        resumos.processar(as(10, 9, 5));
        novaDespesa("Mercado", 10);
        resumos.processar(as(10, 15, 0));

        assertThat(recebidos()).hasSize(1);
        Mail mensagem = recebidos().get(0);
        assertThat(mensagem.getSubject()).isEqualTo("Seus vencimentos de 10/03/2027 - Oxe, Gastei");
        assertThat(mensagem.getText()).containsSubsequence("Despesas vencidas", "Luz", "Despesas que vencem hoje",
                "Aluguel", "R$ 1.250,50", "Despesas a vencer", "Internet", "11/03/2027",
                "Receitas previstas para hoje", "Salario").doesNotContain("Escola");
        assertThat(mensagem.getHtml()).contains("Aluguel", "R$ 1.250,50", "Salario").doesNotContain("{{");
        RegistroEnvioEmailEntity registro = RegistroEnvioEmailEntity.find("idUsuario", usuario).firstResult();
        assertThat(registro.statusEnvio).isEqualTo("ENVIADO");
        assertThat(registro.assunto).isEqualTo(mensagem.getSubject());
    }

    @Test void naoRepeteOMesmoAlertaNosDiasSeguintes() throws Exception {
        preferencias.alterar(usuario, new PreferenciaAlertaEntity(3, 9), null);
        novaDespesa("Aluguel", 10);
        for (int dia = 6; dia <= 14; dia++) resumos.processar(as(dia, 9, 0));
        assertThat(recebidos()).extracting(Mail::getSubject).containsExactly(
                "Seus vencimentos de 07/03/2027 - Oxe, Gastei",
                "Seus vencimentos de 10/03/2027 - Oxe, Gastei",
                "Seus vencimentos de 11/03/2027 - Oxe, Gastei");
    }

    @Test void usaOPrimeiroHorarioEntreOsAlertasDoDia() throws Exception {
        preferencias.alterar(usuario, new PreferenciaAlertaEntity(1, 12), new PreferenciaAlertaEntity(1, 10));
        novaDespesa("Aluguel", 10);
        resumos.processar(as(10, 11, 0));
        assertThat(recebidos()).isEmpty();
        novaReceita("Salario", 10);
        resumos.processar(as(10, 11, 5));
        assertThat(recebidos()).hasSize(1);
        assertThat(recebidos().get(0).getText()).contains("Aluguel", "Salario");
    }

    @Test void ignoraLiquidadosEUsuariosInativosEEscapaHtml() {
        var paga = novaDespesa("Paga", 10);
        paga.hasDespesaLiquidada = true;
        paga.salvar();
        var inativo = novoUsuario(TipoSituacaoEnum.Inativo);
        novaDespesa("Aluguel", 10, inativo.id.toHexString());
        resumos.processar(as(10, 9, 0));
        assertThat(caixa.getTotalMessagesSent()).isZero();

        novaDespesa("<b>Casa & Cia</b> $1", 10);
        resumos.processar(as(10, 9, 5));
        assertThat(recebidos().get(0).getHtml()).contains("&lt;b&gt;Casa &amp; Cia&lt;/b&gt; $1")
                .doesNotContain("<b>Casa");
    }

    @Test void repeteAposFalhaComIntervaloELimite() {
        novaDespesa("Aluguel", 10);
        var tentativas = new AtomicInteger();
        QuarkusMock.installMockForType(new EmailService() {
            @Override public void enviarResumoVencimentos(String id, String destino, LocalDate data,
                    List<AlertaCalculado> alertas) {
                tentativas.incrementAndGet();
                throw new IllegalStateException("SMTP indisponivel");
            }
        }, EmailService.class);
        resumos.processar(as(10, 9, 0));
        resumos.processar(as(10, 9, 5));
        assertThat(tentativas).hasValue(1);
        resumos.processar(as(10, 9, 30));
        assertThat(tentativas).hasValue(2);
        for (int hora = 10; hora < 20; hora++) resumos.processar(as(10, hora, 0));
        assertThat(tentativas).hasValue(5);
    }

    @Test void enviaNaNovaTentativaDepoisDaFalha() {
        novaDespesa("Aluguel", 10);
        EmailService original = io.quarkus.arc.ClientProxy.unwrap(
                io.quarkus.arc.Arc.container().instance(EmailService.class).get());
        QuarkusMock.installMockForType(new EmailService() {
            boolean falhou;
            @Override public void enviarResumoVencimentos(String id, String destino, LocalDate data,
                    List<AlertaCalculado> alertas) {
                if (!falhou) { falhou = true; throw new IllegalStateException("SMTP indisponivel"); }
                original.enviarResumoVencimentos(id, destino, data, alertas);
            }
        }, EmailService.class);
        resumos.processar(as(10, 9, 0));
        assertThat(recebidos()).isEmpty();
        resumos.processar(as(10, 9, 30));
        resumos.processar(as(10, 10, 30));
        assertThat(recebidos()).hasSize(1);
    }

    private List<Mail> recebidos() {
        return caixa.getMailsSentTo(email);
    }

    private LocalDateTime as(int dia, int hora, int minuto) {
        return LocalDate.of(2027, 3, dia).atTime(hora, minuto);
    }

    private UsuarioEntity novoUsuario(TipoSituacaoEnum situacao) {
        var entidade = new UsuarioEntity();
        entidade.nomeUsuario = "Pessoa";
        entidade.emailUsuario = new ObjectId() + "@exemplo.com";
        entidade.codigoTipoSituacaoUsuario = situacao.getCodigo();
        entidade.salvar();
        return entidade;
    }

    private DespesaMensalEntity novaDespesa(String descricao, int dia) {
        return novaDespesa(descricao, dia, usuario);
    }

    private DespesaMensalEntity novaDespesa(String descricao, int dia, String idUsuario) {
        var despesa = new DespesaMensalEntity();
        despesa.idUsuario = idUsuario;
        despesa.descricaoDespesa = descricao;
        despesa.valorDespesa = new BigDecimal("1250.50");
        despesa.dataVencimentoDespesa = LocalDate.of(2027, 3, dia).atStartOfDay();
        despesa.dataHoraRegistroDespesa = LocalDateTime.of(2027, 3, 1, 10, 0);
        despesa.salvar();
        return despesa;
    }

    private void novaReceita(String descricao, int dia) {
        var receita = new ReceitaMensalEntity();
        receita.idUsuario = usuario;
        receita.textoDescricaoReceita = descricao;
        receita.valorReceita = new BigDecimal("3000.00");
        receita.dataRecebimentoReceita = LocalDate.of(2027, 3, dia).atStartOfDay();
        receita.salvar();
    }
}
