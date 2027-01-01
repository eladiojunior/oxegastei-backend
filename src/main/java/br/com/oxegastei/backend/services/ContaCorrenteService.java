package br.com.oxegastei.backend.services;

import static br.com.oxegastei.backend.helper.Identificadores.oid;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;

import br.com.oxegastei.backend.entites.CartaoCreditoEntity;
import br.com.oxegastei.backend.entites.ContaCorrenteEntity;
import br.com.oxegastei.backend.entites.LancamentoExtratoEntity;
import br.com.oxegastei.backend.helper.MapperHelper;
import br.com.oxegastei.backend.infra.ServiceException;
import br.com.oxegastei.backend.helper.CatalogoMensagensApi;
import br.com.oxegastei.backend.models.ContaCorrenteEdicaoModel;
import br.com.oxegastei.backend.models.ContaCorrenteModel;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class ContaCorrenteService {

    public List<ContaCorrenteModel> listarContasCorrentes(String idUsuario) {
        return ContaCorrenteEntity.<ContaCorrenteEntity>find("idUsuario = ?1", idUsuario)
            .stream()
            .map(MapperHelper.INSTANCE::toContaCorrenteModel)
            .collect(Collectors.toList());
    }

    public ContaCorrenteModel obterContaCorrente(String id, String idUsuario) throws ServiceException {
        ContaCorrenteEntity entity = ContaCorrenteEntity.find("{ \'_id\': ?1, \'idUsuario\': ?2 }", oid(id), idUsuario).firstResult();
        if (entity == null) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0023, id);
        }
        return MapperHelper.INSTANCE.toContaCorrenteModel(entity);
    }

    public ContaCorrenteModel registrarContaCorrente(ContaCorrenteEdicaoModel model, String idUsuario) throws ServiceException {
        verificarRegras(model);

        var entity = MapperHelper.INSTANCE.toContaCorrenteEntity(model);
        entity.idUsuario = idUsuario;
        entity.isContaCorrenteAtiva = true;
        entity.salvar();

        return MapperHelper.INSTANCE.toContaCorrenteModel(entity);
    }

    public ContaCorrenteModel alterarContaCorrente(String id, ContaCorrenteEdicaoModel model, String idUsuario) throws ServiceException {
        ContaCorrenteEntity entity = ContaCorrenteEntity.find("{ \'_id\': ?1, \'idUsuario\': ?2 }", oid(id), idUsuario).firstResult();
        if (entity == null) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0023, id);
        }

        if (model.numeroBanco != 0) {
            entity.numeroBanco = model.numeroBanco;
        }
        if (model.nomeBanco != null && !model.nomeBanco.trim().isEmpty()) {
            entity.nomeBanco = model.nomeBanco;
        }
        if (model.numeroAgencia != null && !model.numeroAgencia.trim().isEmpty()) {
            entity.numeroAgencia = model.numeroAgencia;
        }
        if (model.numeroContaCorrente != null && !model.numeroContaCorrente.trim().isEmpty()) {
            entity.numeroContaCorrente = model.numeroContaCorrente;
        }
        if (model.nomeTitularConta != null && !model.nomeTitularConta.trim().isEmpty()) {
            entity.nomeTitularConta = model.nomeTitularConta;
        }
        if (model.valorLimiteConta > 0) {
            entity.valorLimiteConta = BigDecimal.valueOf(model.valorLimiteConta);
        }

        entity.salvar();
        return MapperHelper.INSTANCE.toContaCorrenteModel(entity);
    }

    public ContaCorrenteModel ativarDesativarContaCorrente(String id, boolean ativar, String idUsuario) throws ServiceException {
        ContaCorrenteEntity entity = ContaCorrenteEntity.find("{ \'_id\': ?1, \'idUsuario\': ?2 }", oid(id), idUsuario).firstResult();
        if (entity == null) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0023, id);
        }
        entity.isContaCorrenteAtiva = ativar;
        entity.salvar();
        return MapperHelper.INSTANCE.toContaCorrenteModel(entity);
    }

    public void excluirContaCorrente(String id, String idUsuario) throws ServiceException {
        ContaCorrenteEntity entity = ContaCorrenteEntity.find("{ \'_id\': ?1, \'idUsuario\': ?2 }", oid(id), idUsuario).firstResult();
        if (entity == null) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0023, id);
        }

        long vinculosCartao = CartaoCreditoEntity.count("idContaCorrente = ?1 and idUsuario = ?2", id, idUsuario);
        if (vinculosCartao > 0) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0024, vinculosCartao);
        }

        if (LancamentoExtratoEntity.count("idContaCorrente = ?1 and idUsuario = ?2", id, idUsuario) > 0) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0128);
        }

        entity.delete();
    }

    private void verificarRegras(ContaCorrenteEdicaoModel model) throws ServiceException {
        if (model == null) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0025);
        }
        if (model.nomeBanco == null || model.nomeBanco.trim().isEmpty()) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0026);
        }
        if (model.numeroAgencia == null || model.numeroAgencia.trim().isEmpty()) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0027);
        }
        if (model.numeroContaCorrente == null || model.numeroContaCorrente.trim().isEmpty()) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0028);
        }
        if (model.nomeTitularConta == null || model.nomeTitularConta.trim().isEmpty()) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0029);
        }
    }
}
