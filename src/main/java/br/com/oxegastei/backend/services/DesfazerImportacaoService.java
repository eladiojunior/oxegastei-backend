package br.com.oxegastei.backend.services;

import static br.com.oxegastei.backend.helper.Identificadores.oid;

import java.util.LinkedHashSet;
import java.util.Objects;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;

import br.com.oxegastei.backend.entites.DespesaFixaEntity;
import br.com.oxegastei.backend.entites.DespesaMensalEntity;
import br.com.oxegastei.backend.entites.ImportacaoExtratoEntity;
import br.com.oxegastei.backend.entites.LancamentoExtratoEntity;
import br.com.oxegastei.backend.entites.ReceitaFixaEntity;
import br.com.oxegastei.backend.entites.ReceitaMensalEntity;
import br.com.oxegastei.backend.entites.RegraClassificacaoEntity;
import br.com.oxegastei.backend.enums.SituacaoLancamentoExtratoEnum;
import br.com.oxegastei.backend.helper.CatalogoMensagensApi;
import br.com.oxegastei.backend.infra.ServiceException;
import br.com.oxegastei.backend.models.DesfazerImportacaoModel;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/**
 * Reverte somente o que a importação fez. A conta corrente e o que foi aprendido permanecem. Cada linha é
 * apagada depois de revertida, então uma falha no meio permite repetir o pedido.
 */
@ApplicationScoped
public class DesfazerImportacaoService {

    @Inject
    EstornoService estornos;

    @Inject
    DespesaService despesas;

    @Inject
    ReceitaService receitas;

    public DesfazerImportacaoModel desfazer(String idImportacao, String idUsuario) throws ServiceException {
        ImportacaoExtratoEntity importacao = ImportacaoExtratoEntity
                .find("{ '_id': ?1, 'idUsuario': ?2 }", oid(idImportacao), idUsuario).firstResult();
        if (importacao == null) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0139);
        }
        var resultado = new DesfazerImportacaoModel();
        var fixasDespesa = new LinkedHashSet<String>();
        var fixasReceita = new LinkedHashSet<String>();

        for (LancamentoExtratoEntity item : LancamentoExtratoEntity.<LancamentoExtratoEntity>list(
                "idImportacao = ?1 and idUsuario = ?2", idImportacao, idUsuario)) {
            if (item.idDespesaMensal != null) {
                reverterDespesa(item, idUsuario, resultado);
                if (item.idFixaCriada != null) {
                    fixasDespesa.add(item.idFixaCriada);
                }
            } else if (item.idReceitaMensal != null) {
                reverterReceita(item, idUsuario, resultado);
                if (item.idFixaCriada != null) {
                    fixasReceita.add(item.idFixaCriada);
                }
            }
            liberarPar(item, idUsuario);
            item.delete();
            resultado.quantidadeRemovidos++;
        }
        for (String id : fixasDespesa) {
            removerDespesaFixa(id, idUsuario);
        }
        for (String id : fixasReceita) {
            removerReceitaFixa(id, idUsuario);
        }
        importacao.delete();
        return resultado;
    }

    private void reverterDespesa(LancamentoExtratoEntity item, String idUsuario, DesfazerImportacaoModel resultado)
            throws ServiceException {
        DespesaMensalEntity despesa = DespesaMensalEntity
                .find("{ '_id': ?1, 'idUsuario': ?2 }", oid(item.idDespesaMensal), idUsuario).firstResult();
        if (despesa == null) {
            return;
        }
        if (!Objects.equals(despesa.versaoLiquidacao, item.versaoLiquidacao)) {
            resultado.quantidadePreservados++;
            return;
        }
        if (despesa.hasDespesaLiquidada) {
            estornos.estornar(item.idDespesaMensal, idUsuario, true);
        }
        if (item.registroCriado) {
            estornos.excluirRevertido(item.idDespesaMensal, idUsuario, true);
            resultado.quantidadeExcluidos++;
            return;
        }
        if (item.valorAnterior != null) {
            despesa = DespesaMensalEntity.findById(despesa.id);
            despesa.valorDespesa = item.valorAnterior;
            estornos.atualizarDespesa(despesa);
        }
        resultado.quantidadeReabertos++;
    }

    private void reverterReceita(LancamentoExtratoEntity item, String idUsuario, DesfazerImportacaoModel resultado)
            throws ServiceException {
        ReceitaMensalEntity receita = ReceitaMensalEntity
                .find("{ '_id': ?1, 'idUsuario': ?2 }", oid(item.idReceitaMensal), idUsuario).firstResult();
        if (receita == null) {
            return;
        }
        if (!Objects.equals(receita.versaoLiquidacao, item.versaoLiquidacao)) {
            resultado.quantidadePreservados++;
            return;
        }
        if (receita.isReceitaLiquidada) {
            estornos.estornar(item.idReceitaMensal, idUsuario, false);
        }
        if (item.registroCriado) {
            estornos.excluirRevertido(item.idReceitaMensal, idUsuario, false);
            resultado.quantidadeExcluidos++;
            return;
        }
        if (item.valorAnterior != null) {
            receita = ReceitaMensalEntity.findById(receita.id);
            receita.valorReceita = item.valorAnterior;
            estornos.atualizarReceita(receita);
        }
        resultado.quantidadeReabertos++;
    }

    /** O outro lado da transferência, se veio de outra importação, volta a ser pendência. */
    private void liberarPar(LancamentoExtratoEntity item, String idUsuario) {
        if (item.idLancamentoPar == null) {
            return;
        }
        LancamentoExtratoEntity.mongoCollection().updateOne(
                Filters.and(Filters.eq("_id", oid(item.idLancamentoPar)), Filters.eq("idUsuario", idUsuario)),
                Updates.combine(Updates.set("situacao", SituacaoLancamentoExtratoEnum.PENDENTE.name()),
                        Updates.unset("idLancamentoPar")));
    }

    /** Meses gerados e ainda intocados saem junto; havendo outros, a conta fixa só é desativada. */
    private void removerDespesaFixa(String id, String idUsuario) throws ServiceException {
        for (DespesaMensalEntity mensal : DespesaMensalEntity.<DespesaMensalEntity>list(
                "idDespesaFixa = ?1 and idUsuario = ?2", id, idUsuario)) {
            if (!mensal.hasDespesaLiquidada && (mensal.historicoEstornos == null || mensal.historicoEstornos.isEmpty())) {
                estornos.excluirPendente(mensal.id.toHexString(), idUsuario, true);
            }
        }
        if (DespesaFixaEntity.count("{ '_id': ?1, 'idUsuario': ?2 }", oid(id), idUsuario) > 0) {
            despesas.excluirDespesaFixa(id, idUsuario);
        }
        esquecerFixa(id, idUsuario);
    }

    private void removerReceitaFixa(String id, String idUsuario) throws ServiceException {
        for (ReceitaMensalEntity mensal : ReceitaMensalEntity.<ReceitaMensalEntity>list(
                "idReceitaFixa = ?1 and idUsuario = ?2", id, idUsuario)) {
            if (!mensal.isReceitaLiquidada && (mensal.historicoEstornos == null || mensal.historicoEstornos.isEmpty())) {
                estornos.excluirPendente(mensal.id.toHexString(), idUsuario, false);
            }
        }
        if (ReceitaFixaEntity.count("{ '_id': ?1, 'idUsuario': ?2 }", oid(id), idUsuario) > 0) {
            receitas.excluirReceitaFixa(id, idUsuario);
        }
        esquecerFixa(id, idUsuario);
    }

    private static void esquecerFixa(String idFixa, String idUsuario) {
        RegraClassificacaoEntity.mongoCollection().updateMany(
                Filters.and(Filters.eq("idFixa", idFixa), Filters.eq("idUsuario", idUsuario)), Updates.unset("idFixa"));
    }
}
