package br.com.oxegastei.backend.services;

import static br.com.oxegastei.backend.helper.Identificadores.oid;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;

import org.bson.types.ObjectId;

import com.mongodb.ErrorCategory;
import com.mongodb.MongoWriteException;

import br.com.oxegastei.backend.entites.ContaCorrenteEntity;
import br.com.oxegastei.backend.entites.ImportacaoExtratoEntity;
import br.com.oxegastei.backend.entites.LancamentoExtratoEntity;
import br.com.oxegastei.backend.enums.SituacaoLancamentoExtratoEnum;
import br.com.oxegastei.backend.helper.BancosBrasileiros;
import br.com.oxegastei.backend.helper.CatalogoMensagensApi;
import br.com.oxegastei.backend.helper.ExtratoOfx;
import br.com.oxegastei.backend.helper.Identificadores;
import br.com.oxegastei.backend.helper.LeitorOfx;
import br.com.oxegastei.backend.infra.ServiceException;
import br.com.oxegastei.backend.models.ContaCorrenteEdicaoModel;
import br.com.oxegastei.backend.models.ImportacaoExtratoModel;
import br.com.oxegastei.backend.models.PreviaExtratoModel;
import io.quarkus.panache.common.Sort;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
public class ExtratoService {

    static final long TAMANHO_MAXIMO = 2L * 1024 * 1024;

    @Inject
    ContaCorrenteService contas;

    /** Linha do arquivo com o ID que ela teria no banco de dados. */
    private record Linha(ObjectId id, ExtratoOfx.Transacao transacao) {
    }

    public PreviaExtratoModel previa(Path arquivo, String idUsuario) throws ServiceException {
        ExtratoOfx extrato = ler(arquivo);
        var model = new PreviaExtratoModel();
        model.numeroBanco = extrato.numeroBanco();
        model.nomeBanco = BancosBrasileiros.nome(extrato.numeroBanco(), extrato.instituicao());
        model.numeroAgencia = extrato.agencia();
        model.numeroContaCorrente = extrato.conta();
        model.dataInicial = texto(extrato.dataInicial());
        model.dataFinal = texto(extrato.dataFinal());
        model.saldoFinal = extrato.saldo();
        model.dataSaldo = texto(extrato.dataSaldo());
        model.quantidadeLancamentos = extrato.transacoes().size();
        model.totalEntradas = somar(extrato, 1);
        model.totalSaidas = somar(extrato, -1).negate();

        ContaCorrenteEntity conta = localizarConta(extrato, idUsuario);
        if (conta != null) {
            model.idContaCorrente = conta.id.toHexString();
            model.quantidadeRepetidos = (int) linhas(extrato, idUsuario, model.idContaCorrente).stream()
                    .filter(linha -> LancamentoExtratoEntity.findById(linha.id()) != null).count();
        }
        model.quantidadeNovos = model.quantidadeLancamentos - model.quantidadeRepetidos;
        return model;
    }

    /**
     * Registra os lançamentos ainda não importados. Sem conta informada, usa a que corresponde ao arquivo ou
     * cadastra uma nova com o titular informado.
     */
    public ImportacaoExtratoModel importar(Path arquivo, String idContaInformada, String nomeTitular,
            String agenciaInformada, String idUsuario) throws ServiceException {
        ExtratoOfx extrato = ler(arquivo);
        String idConta = resolverConta(extrato, idContaInformada, nomeTitular, agenciaInformada, idUsuario);

        var importacao = new ImportacaoExtratoEntity();
        importacao.id = new ObjectId();
        importacao.idUsuario = idUsuario;
        importacao.idContaCorrente = idConta;
        importacao.dataInicial = extrato.dataInicial();
        importacao.dataFinal = extrato.dataFinal();
        importacao.saldoFinal = extrato.saldo();
        importacao.dataSaldo = extrato.dataSaldo();
        importacao.quantidadeLancamentos = extrato.transacoes().size();
        importacao.dataHoraImportacao = LocalDateTime.now();

        for (Linha linha : linhas(extrato, idUsuario, idConta)) {
            if (gravar(linha, importacao)) {
                importacao.quantidadeNovos++;
            } else {
                importacao.quantidadeRepetidos++;
            }
        }
        boolean registrada = importacao.quantidadeNovos > 0;
        if (registrada) {
            importacao.persist();
        }
        ImportacaoExtratoModel model = converter(importacao);
        if (!registrada) {
            model.idImportacao = null;
        }
        return model;
    }

    public List<ImportacaoExtratoModel> listar(String idUsuario) {
        return ImportacaoExtratoEntity
                .<ImportacaoExtratoEntity>list("idUsuario", Sort.descending("dataHoraImportacao"), idUsuario)
                .stream().map(this::converter).toList();
    }

    private ExtratoOfx ler(Path arquivo) throws ServiceException {
        if (arquivo == null) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0121);
        }
        try {
            long tamanho = Files.size(arquivo);
            if (tamanho == 0) {
                throw new ServiceException(CatalogoMensagensApi.ERR_0121);
            }
            if (tamanho > TAMANHO_MAXIMO) {
                throw new ServiceException(CatalogoMensagensApi.ERR_0122);
            }
            return LeitorOfx.ler(Files.readAllBytes(arquivo));
        } catch (IOException erro) {
            throw new UncheckedIOException(erro);
        }
    }

    private String resolverConta(ExtratoOfx extrato, String idInformado, String nomeTitular,
            String agenciaInformada, String idUsuario) throws ServiceException {
        if (idInformado != null && !idInformado.isBlank()) {
            ContaCorrenteEntity conta = ContaCorrenteEntity
                    .find("{ '_id': ?1, 'idUsuario': ?2 }", oid(idInformado), idUsuario).firstResult();
            if (conta == null) {
                throw new ServiceException(CatalogoMensagensApi.ERR_0023, idInformado);
            }
            if (conta.numeroBanco != 0 && conta.numeroBanco != extrato.numeroBanco()) {
                throw new ServiceException(CatalogoMensagensApi.ERR_0127);
            }
            return idInformado;
        }
        ContaCorrenteEntity existente = localizarConta(extrato, idUsuario);
        if (existente != null) {
            return existente.id.toHexString();
        }
        var nova = new ContaCorrenteEdicaoModel();
        nova.numeroBanco = extrato.numeroBanco();
        nova.nomeBanco = BancosBrasileiros.nome(extrato.numeroBanco(), extrato.instituicao());
        nova.numeroAgencia = extrato.agencia() != null ? extrato.agencia() : agenciaInformada;
        nova.numeroContaCorrente = extrato.conta();
        nova.nomeTitularConta = nomeTitular;
        return contas.registrarContaCorrente(nova, idUsuario).idContaCorrente;
    }

    /** Compara sem pontuação e zeros à esquerda; a agência só decide quando os dois lados a informam. */
    private ContaCorrenteEntity localizarConta(ExtratoOfx extrato, String idUsuario) {
        return ContaCorrenteEntity
                .<ContaCorrenteEntity>list("idUsuario = ?1 and numeroBanco = ?2", idUsuario, extrato.numeroBanco())
                .stream()
                .filter(conta -> Objects.equals(normalizar(conta.numeroContaCorrente), normalizar(extrato.conta())))
                .filter(conta -> extrato.agencia() == null || conta.numeroAgencia == null
                        || Objects.equals(normalizar(conta.numeroAgencia), normalizar(extrato.agencia())))
                .findFirst().orElse(null);
    }

    private static String normalizar(String numero) {
        return numero == null ? null : numero.replaceAll("[^0-9A-Za-z]", "").replaceFirst("^0+", "").toUpperCase();
    }

    /**
     * O ID vem da conta, identificador do banco, data, valor e ordem entre linhas iguais: reenviar o mesmo
     * período não duplica, e identificadores que o banco repete não descartam lançamentos diferentes.
     */
    private List<Linha> linhas(ExtratoOfx extrato, String idUsuario, String idConta) {
        var ocorrencias = new HashMap<String, Integer>();
        var linhas = new ArrayList<Linha>();
        for (ExtratoOfx.Transacao transacao : extrato.transacoes()) {
            String chave = String.join("|", transacao.identificador(), transacao.data().toString(),
                    transacao.valor().toPlainString());
            int ocorrencia = ocorrencias.merge(chave, 1, Integer::sum);
            linhas.add(new Linha(Identificadores.deterministico("extrato", idUsuario, idConta, chave,
                    Integer.toString(ocorrencia)), transacao));
        }
        return linhas;
    }

    private boolean gravar(Linha linha, ImportacaoExtratoEntity importacao) {
        ExtratoOfx.Transacao transacao = linha.transacao();
        var entity = new LancamentoExtratoEntity();
        entity.id = linha.id();
        entity.idUsuario = importacao.idUsuario;
        entity.idContaCorrente = importacao.idContaCorrente;
        entity.idImportacao = importacao.id.toHexString();
        entity.identificadorBanco = transacao.identificador();
        entity.data = transacao.data();
        entity.valor = transacao.valor();
        entity.tipoBanco = transacao.tipo();
        entity.nome = transacao.nome();
        entity.descricao = transacao.descricao();
        entity.documento = transacao.documento();
        entity.situacao = SituacaoLancamentoExtratoEnum.PENDENTE;
        try {
            entity.persist();
            return true;
        } catch (MongoWriteException erro) {
            if (erro.getError().getCategory() == ErrorCategory.DUPLICATE_KEY) {
                return false;
            }
            throw erro;
        }
    }

    private ImportacaoExtratoModel converter(ImportacaoExtratoEntity entity) {
        var model = new ImportacaoExtratoModel();
        model.idImportacao = entity.id.toHexString();
        model.idContaCorrente = entity.idContaCorrente;
        model.dataInicial = texto(entity.dataInicial);
        model.dataFinal = texto(entity.dataFinal);
        model.saldoFinal = entity.saldoFinal;
        model.dataSaldo = texto(entity.dataSaldo);
        model.quantidadeLancamentos = entity.quantidadeLancamentos;
        model.quantidadeNovos = entity.quantidadeNovos;
        model.quantidadeRepetidos = entity.quantidadeRepetidos;
        model.dataHoraImportacao = entity.dataHoraImportacao.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        return model;
    }

    private static BigDecimal somar(ExtratoOfx extrato, int sinal) {
        return extrato.transacoes().stream().map(ExtratoOfx.Transacao::valor)
                .filter(valor -> valor.signum() == sinal).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
    }

    private static String texto(Object data) {
        return data == null ? null : data.toString();
    }
}
