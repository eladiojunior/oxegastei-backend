package br.com.oxegastei.backend.helper;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

import br.com.oxegastei.backend.entites.CartaoCreditoEntity;
import br.com.oxegastei.backend.entites.ContaCorrenteEntity;
import br.com.oxegastei.backend.entites.CorrentistaEntity;
import br.com.oxegastei.backend.entites.DespesaFixaEntity;
import br.com.oxegastei.backend.entites.DespesaMensalEntity;
import br.com.oxegastei.backend.entites.NaturezaContaEntity;
import br.com.oxegastei.backend.entites.ReceitaFixaEntity;
import br.com.oxegastei.backend.entites.ReceitaMensalEntity;
import br.com.oxegastei.backend.entites.UsuarioEntity;
import br.com.oxegastei.backend.models.CartaoCreditoEdicaoModel;
import br.com.oxegastei.backend.models.CartaoCreditoModel;
import br.com.oxegastei.backend.models.ContaCorrenteEdicaoModel;
import br.com.oxegastei.backend.models.ContaCorrenteModel;
import br.com.oxegastei.backend.models.CorrentistaEdicaoModel;
import br.com.oxegastei.backend.models.CorrentistaModel;
import br.com.oxegastei.backend.models.DespesaFixaEdicaoModel;
import br.com.oxegastei.backend.models.DespesaFixaModel;
import br.com.oxegastei.backend.models.DespesaMensalEdicaoModel;
import br.com.oxegastei.backend.models.DespesaMensalModel;
import br.com.oxegastei.backend.models.NaturezaContaEdicaoModel;
import br.com.oxegastei.backend.models.NaturezaContaModel;
import br.com.oxegastei.backend.models.ReceitaFixaEdicaoModel;
import br.com.oxegastei.backend.models.ReceitaFixaModel;
import br.com.oxegastei.backend.models.ReceitaMensalEdicaoModel;
import br.com.oxegastei.backend.models.ReceitaMensalModel;
import br.com.oxegastei.backend.models.UsuarioEdicaoModel;
import br.com.oxegastei.backend.models.UsuarioModel;

@Mapper
public interface MapperHelper {

    default String map(org.bson.types.ObjectId id) { return id == null ? null : id.toHexString(); }

    MapperHelper INSTANCE = Mappers.getMapper(MapperHelper.class);

    // --- NaturezaConta ---

    @Mapping(target = "dataHoraRegistroNaturezaConta", dateFormat = "dd/MM/yyyy HH:mm:ss")
    @Mapping(target = "idNaturezaConta", source = "id")
    NaturezaContaModel toNaturezaContaModel(NaturezaContaEntity entity);

    NaturezaContaEntity toNaturezaContaEntity(NaturezaContaEdicaoModel model);

    // --- DespesaFixa ---

    @Mapping(target = "dataHoraRegistroDespesaFixa", dateFormat = "dd/MM/yyyy HH:mm:ss")
    @Mapping(target = "idDespesaFixa", source = "id")
    DespesaFixaModel toDespesaFixaModel(DespesaFixaEntity entity);

    DespesaFixaEntity toDespesaFixaEntity(DespesaFixaEdicaoModel model);

    // --- DespesaMensal ---

    @Mapping(target = "idDespesaMensal", source = "id")
    @Mapping(target = "dataVencimentoDespesa", dateFormat = "dd/MM/yyyy")
    @Mapping(target = "dataLiquidacao", ignore = true)
    @Mapping(target = "dataHoraLiquidacaoDespesa", dateFormat = "dd/MM/yyyy HH:mm:ss")
    @Mapping(target = "dataHoraRegistroDespesa", dateFormat = "dd/MM/yyyy HH:mm:ss")
    DespesaMensalModel toDespesaMensalModel(DespesaMensalEntity entity);

    @org.mapstruct.AfterMapping
    default void dataEfetiva(DespesaMensalEntity entity, @org.mapstruct.MappingTarget DespesaMensalModel model) {
        model.dataLiquidacao = DataLiquidacaoHelper.efetiva(entity.hasDespesaLiquidada, entity.dataLiquidacao,
                entity.dataHoraLiquidacaoDespesa, entity.versaoLiquidacao);
    }

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "hasDespesaParcelada", ignore = true)
    @Mapping(target = "codigoDespesaParcelada", ignore = true)
    @Mapping(target = "hasDespesaLiquidada", ignore = true)
    @Mapping(target = "dataVencimentoDespesa", ignore = true)
    @Mapping(target = "dataLiquidacao", ignore = true)
    @Mapping(target = "dataHoraLiquidacaoDespesa", ignore = true)
    @Mapping(target = "valorDescontoLiquidacaoDespesa", ignore = true)
    @Mapping(target = "valorMultaJurosLiquidacaoDespesa", ignore = true)
    @Mapping(target = "valorTotalLiquidacaoDespesa", ignore = true)
    @Mapping(target = "dataHoraRegistroDespesa", ignore = true)
    DespesaMensalEntity toDespesaMensalEntity(DespesaMensalEdicaoModel model);

    // --- Usuario ---

    @Mapping(target = "idUsuario", source = "id")
    @Mapping(target = "dataHoraRegistroUsuario", dateFormat = "dd/MM/yyyy HH:mm:ss")
    @Mapping(target = "dataUltimaAutenticacao", ignore = true)
    UsuarioModel toUsuarioModel(UsuarioEntity entity);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "saltSenhaUsuario", ignore = true)
    @Mapping(target = "isAlterarSenhaUsuario", ignore = true)
    @Mapping(target = "isConfirmacaoEmailUsuario", ignore = true)
    @Mapping(target = "codigoTipoSituacaoUsuario", ignore = true)
    @Mapping(target = "dataUltimoAcessoUsuario", ignore = true)
    @Mapping(target = "dataHoraRegistroUsuario", ignore = true)
    @Mapping(target = "hashCodigoAtivacaoUsuario", ignore = true)
    @Mapping(target = "expiracaoCodigoAtivacaoUsuario", ignore = true)
    @Mapping(target = "hashCodigoLoginUsuario", ignore = true)
    @Mapping(target = "expiracaoCodigoLoginUsuario", ignore = true)
    @Mapping(target = "tentativasLoginSenhaUsuario", ignore = true)
    UsuarioEntity toUsuarioEntity(UsuarioEdicaoModel model);

    // --- ContaCorrente ---

    @Mapping(target = "idContaCorrente", source = "id")
    @Mapping(target = "dataHoraRegistroContaCorrente", dateFormat = "dd/MM/yyyy HH:mm:ss")
    ContaCorrenteModel toContaCorrenteModel(ContaCorrenteEntity entity);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "idUsuario", ignore = true)
    @Mapping(target = "isContaCorrenteAtiva", ignore = true)
    @Mapping(target = "dataHoraRegistroContaCorrente", ignore = true)
    ContaCorrenteEntity toContaCorrenteEntity(ContaCorrenteEdicaoModel model);

    // --- CartaoCredito ---

    @Mapping(target = "idCartaoCredito", source = "id")
    @Mapping(target = "dataValidadeCartaoCredito", dateFormat = "MM/yyyy")
    @Mapping(target = "dataHoraRegistroCartaoCredito", dateFormat = "dd/MM/yyyy HH:mm:ss")
    CartaoCreditoModel toCartaoCreditoModel(CartaoCreditoEntity entity);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "idUsuario", ignore = true)
    @Mapping(target = "situacaoCartaoCredito", ignore = true)
    @Mapping(target = "dataValidadeCartaoCredito", ignore = true)
    @Mapping(target = "dataHoraRegistroCartaoCredito", ignore = true)
    CartaoCreditoEntity toCartaoCreditoEntity(CartaoCreditoEdicaoModel model);

    // --- Correntista ---

    @Mapping(target = "idCorrentista", source = "id")
    @Mapping(target = "dataHoraRegistroCorrentista", dateFormat = "dd/MM/yyyy HH:mm:ss")
    CorrentistaModel toCorrentistaModel(CorrentistaEntity entity);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "idUsuario", ignore = true)
    @Mapping(target = "dataHoraRegistroCorrentista", ignore = true)
    CorrentistaEntity toCorrentistaEntity(CorrentistaEdicaoModel model);

    // --- ReceitaFixa ---

    @Mapping(target = "idReceitaFixa", source = "id")
    @Mapping(target = "dataHoraRegistroReceitaFixa", dateFormat = "dd/MM/yyyy HH:mm:ss")
    ReceitaFixaModel toReceitaFixaModel(ReceitaFixaEntity entity);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "idUsuario", ignore = true)
    @Mapping(target = "codigoTipoSituacaoReceitaFixa", ignore = true)
    @Mapping(target = "dataHoraRegistroReceitaFixa", ignore = true)
    ReceitaFixaEntity toReceitaFixaEntity(ReceitaFixaEdicaoModel model);

    // --- ReceitaMensal ---

    @Mapping(target = "idReceitaMensal", source = "id")
    @Mapping(target = "dataRecebimentoReceita", dateFormat = "dd/MM/yyyy")
    @Mapping(target = "dataLiquidacao", ignore = true)
    @Mapping(target = "dataHoraLiquidacaoReceita", dateFormat = "dd/MM/yyyy HH:mm:ss")
    @Mapping(target = "dataHoraRegistroReceita", dateFormat = "dd/MM/yyyy HH:mm:ss")
    ReceitaMensalModel toReceitaMensalModel(ReceitaMensalEntity entity);

    @org.mapstruct.AfterMapping
    default void dataEfetiva(ReceitaMensalEntity entity, @org.mapstruct.MappingTarget ReceitaMensalModel model) {
        model.dataLiquidacao = DataLiquidacaoHelper.efetiva(entity.isReceitaLiquidada, entity.dataLiquidacao,
                entity.dataHoraLiquidacaoReceita, entity.versaoLiquidacao);
    }

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "idUsuario", ignore = true)
    @Mapping(target = "isReceitaLiquidada", ignore = true)
    @Mapping(target = "dataRecebimentoReceita", ignore = true)
    @Mapping(target = "dataLiquidacao", ignore = true)
    @Mapping(target = "dataHoraLiquidacaoReceita", ignore = true)
    @Mapping(target = "valorTotalLiquidacaoReceita", ignore = true)
    @Mapping(target = "dataHoraRegistroReceita", ignore = true)
    ReceitaMensalEntity toReceitaMensalEntity(ReceitaMensalEdicaoModel model);
}
