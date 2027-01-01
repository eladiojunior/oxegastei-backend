package br.com.oxegastei.backend.services;

import static br.com.oxegastei.backend.helper.Identificadores.oid;

import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;

import br.com.oxegastei.backend.entites.LancamentoExtratoEntity;
import br.com.oxegastei.backend.enums.SituacaoLancamentoExtratoEnum;
import br.com.oxegastei.backend.helper.CatalogoMensagensApi;
import br.com.oxegastei.backend.infra.ServiceException;
import br.com.oxegastei.backend.models.ResultadoClassificacaoModel;
import br.com.oxegastei.backend.models.TransferenciasModel;
import io.quarkus.panache.common.Sort;
import jakarta.enterprise.context.ApplicationScoped;

/** Só reconhece a transferência quando os dois lados foram importados: sem o outro, pode ser uma receita. */
@ApplicationScoped
public class TransferenciaService {

    private static final long DIAS_DE_DIFERENCA = 3;

    public TransferenciasModel listar(String idUsuario) {
        var pendentes = LancamentoExtratoEntity.<LancamentoExtratoEntity>list("idUsuario = ?1 and situacao = ?2",
                Sort.ascending("data"), idUsuario, SituacaoLancamentoExtratoEnum.PENDENTE.name());
        var entradas = pendentes.stream().filter(item -> item.valor.signum() > 0).toList();

        var model = new TransferenciasModel();
        model.pares = new ArrayList<>();
        var ocorrencias = new HashMap<String, Integer>();
        for (LancamentoExtratoEntity saida : pendentes) {
            if (saida.valor.signum() >= 0) {
                continue;
            }
            for (LancamentoExtratoEntity entrada : entradas) {
                if (formamPar(saida, entrada)
                        && Math.abs(ChronoUnit.DAYS.between(saida.data, entrada.data)) <= DIAS_DE_DIFERENCA) {
                    var par = new TransferenciasModel.Par();
                    par.saida = PendenciaExtratoService.converter(saida);
                    par.entrada = PendenciaExtratoService.converter(entrada);
                    model.pares.add(par);
                    ocorrencias.merge(par.saida.idLancamento, 1, Integer::sum);
                    ocorrencias.merge(par.entrada.idLancamento, 1, Integer::sum);
                }
            }
        }
        model.pares.forEach(par -> par.preSelecionado = ocorrencias.get(par.saida.idLancamento) == 1
                && ocorrencias.get(par.entrada.idLancamento) == 1);
        return model;
    }

    /** Tudo é conferido antes de alterar qualquer lançamento. */
    public ResultadoClassificacaoModel confirmar(TransferenciasModel.Confirmacao pedido, String idUsuario)
            throws ServiceException {
        if (pedido.pares == null || pedido.pares.isEmpty()
                || pedido.pares.size() > PendenciaExtratoService.MAXIMO_POR_VEZ) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0129);
        }
        var pares = new ArrayList<List<LancamentoExtratoEntity>>();
        var usados = new HashSet<String>();
        for (TransferenciasModel.Escolha escolha : pedido.pares) {
            if (escolha == null) {
                throw new ServiceException(CatalogoMensagensApi.ERR_0138);
            }
            var saida = pendente(escolha.idSaida, idUsuario);
            var entrada = pendente(escolha.idEntrada, idUsuario);
            if (!formamPar(saida, entrada) || !usados.add(escolha.idSaida) || !usados.add(escolha.idEntrada)) {
                throw new ServiceException(CatalogoMensagensApi.ERR_0138);
            }
            pares.add(List.of(saida, entrada));
        }

        var resultado = new ResultadoClassificacaoModel();
        for (List<LancamentoExtratoEntity> par : pares) {
            marcar(par.get(0), par.get(1));
            marcar(par.get(1), par.get(0));
            resultado.quantidadeProcessada += 2;
        }
        return resultado;
    }

    private static boolean formamPar(LancamentoExtratoEntity saida, LancamentoExtratoEntity entrada) {
        return saida.valor.signum() < 0 && entrada.valor.signum() > 0
                && saida.valor.abs().compareTo(entrada.valor) == 0
                && !saida.idContaCorrente.equals(entrada.idContaCorrente);
    }

    private static LancamentoExtratoEntity pendente(String id, String idUsuario) throws ServiceException {
        LancamentoExtratoEntity item = LancamentoExtratoEntity
                .find("{ '_id': ?1, 'idUsuario': ?2 }", oid(id), idUsuario).firstResult();
        if (item == null || item.situacao != SituacaoLancamentoExtratoEnum.PENDENTE) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0131);
        }
        return item;
    }

    private static void marcar(LancamentoExtratoEntity item, LancamentoExtratoEntity par) throws ServiceException {
        if (!PendenciaExtratoService.mudarSituacao(item, SituacaoLancamentoExtratoEnum.PENDENTE,
                SituacaoLancamentoExtratoEnum.MOVIMENTACAO)) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0131);
        }
        LancamentoExtratoEntity.mongoCollection().updateOne(Filters.eq("_id", item.id),
                Updates.set("idLancamentoPar", par.id.toHexString()));
    }
}
