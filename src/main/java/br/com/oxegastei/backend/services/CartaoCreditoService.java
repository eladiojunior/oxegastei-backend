package br.com.oxegastei.backend.services;

import static br.com.oxegastei.backend.helper.Identificadores.oid;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;

import br.com.oxegastei.backend.entites.CartaoCreditoEntity;
import br.com.oxegastei.backend.entites.ContaCorrenteEntity;
import br.com.oxegastei.backend.enums.TipoSituacaoCartaoCreditoEnum;
import br.com.oxegastei.backend.helper.MapperHelper;
import br.com.oxegastei.backend.infra.ServiceException;
import br.com.oxegastei.backend.helper.CatalogoMensagensApi;
import br.com.oxegastei.backend.models.CartaoCreditoEdicaoModel;
import br.com.oxegastei.backend.models.CartaoCreditoModel;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class CartaoCreditoService {

    public List<CartaoCreditoModel> listarCartoes(String idUsuario) {
        return CartaoCreditoEntity.<CartaoCreditoEntity>find("idUsuario = ?1", idUsuario)
            .stream()
            .map(MapperHelper.INSTANCE::toCartaoCreditoModel)
            .collect(Collectors.toList());
    }

    public CartaoCreditoModel obterCartao(String id, String idUsuario) throws ServiceException {
        CartaoCreditoEntity entity = CartaoCreditoEntity.find("{ \'_id\': ?1, \'idUsuario\': ?2 }", oid(id), idUsuario).firstResult();
        if (entity == null) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0015, id);
        }
        return MapperHelper.INSTANCE.toCartaoCreditoModel(entity);
    }

    public CartaoCreditoModel registrarCartao(CartaoCreditoEdicaoModel model, String idUsuario) throws ServiceException {
        verificarRegras(model, idUsuario);

        var entity = MapperHelper.INSTANCE.toCartaoCreditoEntity(model);
        entity.idUsuario = idUsuario;
        entity.dataValidadeCartaoCredito = converterDataValidade(model.dataValidadeCartaoCredito);
        entity.valorLimiteCartaoCredito = model.valorLimiteCartaoCredito > 0
            ? BigDecimal.valueOf(model.valorLimiteCartaoCredito)
            : BigDecimal.ZERO;
        entity.situacaoCartaoCredito = TipoSituacaoCartaoCreditoEnum.Ativo.getCodigo();
        entity.salvar();

        return MapperHelper.INSTANCE.toCartaoCreditoModel(entity);
    }

    public CartaoCreditoModel alterarCartao(String id, CartaoCreditoEdicaoModel model, String idUsuario) throws ServiceException {
        CartaoCreditoEntity entity = CartaoCreditoEntity.find("{ \'_id\': ?1, \'idUsuario\': ?2 }", oid(id), idUsuario).firstResult();
        if (entity == null) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0015, id);
        }

        if (model.nomeCartaoCredito != null && !model.nomeCartaoCredito.trim().isEmpty()) {
            entity.nomeCartaoCredito = model.nomeCartaoCredito;
        }
        if (model.numeroCartaoCredito != null && !model.numeroCartaoCredito.trim().isEmpty()) {
            entity.numeroCartaoCredito = model.numeroCartaoCredito;
        }
        if (model.dataValidadeCartaoCredito != null && !model.dataValidadeCartaoCredito.trim().isEmpty()) {
            entity.dataValidadeCartaoCredito = converterDataValidade(model.dataValidadeCartaoCredito);
        }
        if (model.valorLimiteCartaoCredito > 0) {
            entity.valorLimiteCartaoCredito = BigDecimal.valueOf(model.valorLimiteCartaoCredito);
        }
        if (model.diaVencimentoCartaoCredito > 0) {
            entity.diaVencimentoCartaoCredito = model.diaVencimentoCartaoCredito;
        }
        if (model.nomeProprietarioCartaoCredito != null && !model.nomeProprietarioCartaoCredito.trim().isEmpty()) {
            entity.nomeProprietarioCartaoCredito = model.nomeProprietarioCartaoCredito;
        }

        entity.hasCartaoCredito = model.hasCartaoCredito;
        entity.hasCartaoPrePago = model.hasCartaoPrePago;
        entity.hasCartaoDebito = model.hasCartaoDebito;

        entity.salvar();
        return MapperHelper.INSTANCE.toCartaoCreditoModel(entity);
    }

    public CartaoCreditoModel alterarSituacaoCartao(String id, int codigoSituacao, String idUsuario) throws ServiceException {
        if (!TipoSituacaoCartaoCreditoEnum.hasSituacao(codigoSituacao)) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0016, codigoSituacao);
        }
        CartaoCreditoEntity entity = CartaoCreditoEntity.find("{ \'_id\': ?1, \'idUsuario\': ?2 }", oid(id), idUsuario).firstResult();
        if (entity == null) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0015, id);
        }
        entity.situacaoCartaoCredito = codigoSituacao;
        entity.salvar();
        return MapperHelper.INSTANCE.toCartaoCreditoModel(entity);
    }

    public void excluirCartao(String id, String idUsuario) throws ServiceException {
        CartaoCreditoEntity entity = CartaoCreditoEntity.find("{ \'_id\': ?1, \'idUsuario\': ?2 }", oid(id), idUsuario).firstResult();
        if (entity == null) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0015, id);
        }
        entity.delete();
    }

    private void verificarRegras(CartaoCreditoEdicaoModel model, String idUsuario) throws ServiceException {
        if (model == null) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0017);
        }
        if (model.nomeCartaoCredito == null || model.nomeCartaoCredito.trim().isEmpty()) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0018);
        }
        if (model.nomeProprietarioCartaoCredito == null || model.nomeProprietarioCartaoCredito.trim().isEmpty()) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0019);
        }
        if (model.dataValidadeCartaoCredito == null || model.dataValidadeCartaoCredito.trim().isEmpty()) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0020);
        }
        if (model.idContaCorrente != null) {
            ContaCorrenteEntity conta = ContaCorrenteEntity.find("{ '_id': ?1, 'idUsuario': ?2 }", oid(model.idContaCorrente), idUsuario).firstResult();
            if (conta == null) {
                throw new ServiceException(CatalogoMensagensApi.ERR_0021, model.idContaCorrente);
            }
        }
    }

    private LocalDateTime converterDataValidade(String dataValidade) throws ServiceException {
        try {
            var formatter = DateTimeFormatter.ofPattern("MM/yyyy");
            var mesAno = java.time.YearMonth.parse(dataValidade, formatter);
            return mesAno.atEndOfMonth().atStartOfDay();
        } catch (Exception e) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0022, dataValidade);
        }
    }
}
