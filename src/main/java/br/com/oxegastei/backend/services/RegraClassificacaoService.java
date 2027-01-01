package br.com.oxegastei.backend.services;

import java.time.LocalDateTime;

import br.com.oxegastei.backend.entites.LancamentoExtratoEntity;
import br.com.oxegastei.backend.entites.RegraClassificacaoEntity;
import br.com.oxegastei.backend.enums.AcaoClassificacaoEnum;
import br.com.oxegastei.backend.enums.TipoLancamentoEnum;
import br.com.oxegastei.backend.helper.Contraparte;
import br.com.oxegastei.backend.helper.Identificadores;
import jakarta.enterprise.context.ApplicationScoped;

/** O que o usuário decidiu para cada contraparte, separado por entrada e saída. */
@ApplicationScoped
public class RegraClassificacaoService {

    public RegraClassificacaoEntity obter(TipoLancamentoEnum tipo, Contraparte contraparte, String idUsuario) {
        return contraparte.generica() ? null
                : RegraClassificacaoEntity.findById(
                        Identificadores.deterministico("regra", idUsuario, chave(tipo, contraparte)));
    }

    /** Sem conta fixa informada, mantém a que já era lembrada para a mesma natureza. */
    public void guardar(LancamentoExtratoEntity item, AcaoClassificacaoEnum acao, String idNatureza, String idForma,
            String idFixa, String idUsuario) {
        var contraparte = Contraparte.de(item.nome, item.descricao);
        if (contraparte.generica()) {
            return;
        }
        var tipo = PendenciaExtratoService.tipo(item);
        var anterior = obter(tipo, contraparte, idUsuario);
        var regra = new RegraClassificacaoEntity();
        regra.chave = chave(tipo, contraparte);
        regra.id = Identificadores.deterministico("regra", idUsuario, regra.chave);
        regra.idUsuario = idUsuario;
        regra.acao = acao;
        regra.idNaturezaConta = idNatureza;
        regra.idFormaLancamento = idForma;
        regra.idFixa = idFixa;
        if (idFixa == null && idNatureza != null && anterior != null && idNatureza.equals(anterior.idNaturezaConta)) {
            regra.idFixa = anterior.idFixa;
        }
        regra.dataHoraAtualizacao = LocalDateTime.now();
        regra.persistOrUpdate();
    }

    private static String chave(TipoLancamentoEnum tipo, Contraparte contraparte) {
        return tipo.name() + "|" + contraparte.chave();
    }
}
