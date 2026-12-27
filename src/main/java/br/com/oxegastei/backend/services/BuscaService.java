package br.com.oxegastei.backend.services;

import java.io.StringReader;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.Decimal128;
import org.bson.types.ObjectId;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Accumulators;
import com.mongodb.client.model.Aggregates;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Projections;

import br.com.oxegastei.backend.enums.TipoLancamentoBuscaEnum;
import br.com.oxegastei.backend.helper.CatalogoMensagensApi;
import br.com.oxegastei.backend.helper.CatalogoMensagensApi.MensagemCatalogada;
import br.com.oxegastei.backend.infra.ServiceException;
import br.com.oxegastei.backend.models.LancamentoBuscaModel;
import br.com.oxegastei.backend.models.ResultadoBuscaModel;
import br.com.oxegastei.backend.models.TotaisBuscaModel;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.json.JsonNumber;
import jakarta.json.JsonObject;
import jakarta.json.JsonString;
import jakarta.json.JsonValue;

/** Busca somente leitura nos lançamentos mensais de um usuário. */
@ApplicationScoped
public class BuscaService {

    private static final Set<String> CAMPOS = Set.of(
            "termo", "tipo", "situacao", "dataInicial", "dataFinal", "valor", "pagina", "limite");
    private static final Pattern DATA = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
    private static final Map<Character, String> VARIANTES = Map.of(
            'a', "aàáâãäåAÀÁÂÃÄÅ", 'e', "eèéêëEÈÉÊË", 'i', "iìíîïIÌÍÎÏ", 'o', "oòóôõöOÒÓÔÕÖ",
            'u', "uùúûüUÙÚÛÜ", 'c', "cçCÇ", 'n', "nñNÑ", 'y', "yýÿYÝŸ");

    @Inject MongoClient mongo;
    @ConfigProperty(name = "quarkus.mongodb.database") String banco;
    @ConfigProperty(name = "oxegastei.processamento.fuso") String fuso;

    private record Filtro(Pattern termo, TipoLancamentoBuscaEnum tipo, String situacao, LocalDate inicio,
            LocalDate fim, BigDecimal valor, int pagina, int limite) {
    }

    /** Nomes dos campos de cada coleção. */
    private record Origem(TipoLancamentoBuscaEnum tipo, String colecao, String descricao, String natureza,
            String data, String valor, String liquidado, String valorLiquidado) {
    }

    private static final Origem DESPESA = new Origem(TipoLancamentoBuscaEnum.DESPESA, "tb_despesa_mensal",
            "descricaoDespesa", "idNaturezaContaDespesa", "dataVencimentoDespesa", "valorDespesa",
            "hasDespesaLiquidada", "valorTotalLiquidacaoDespesa");
    private static final Origem RECEITA = new Origem(TipoLancamentoBuscaEnum.RECEITA, "tb_receita_mensal",
            "textoDescricaoReceita", "idNaturezaContaReceita", "dataRecebimentoReceita", "valorReceita",
            "isReceitaLiquidada", "valorTotalLiquidacaoReceita");

    public ResultadoBuscaModel buscar(String corpo, String idUsuario) throws ServiceException {
        Filtro filtro = interpretar(corpo);
        LocalDate hoje = LocalDate.now(ZoneId.of(fuso));
        List<String> naturezas = filtro.termo() == null ? List.of() : naturezasComNome(filtro.termo(), idUsuario);

        var origens = new ArrayList<Origem>();
        if (filtro.tipo() != TipoLancamentoBuscaEnum.RECEITA) origens.add(DESPESA);
        if (filtro.tipo() != TipoLancamentoBuscaEnum.DESPESA && !"VENCIDO".equals(filtro.situacao())) origens.add(RECEITA);

        var resultado = new ResultadoBuscaModel();
        resultado.pagina = filtro.pagina();
        resultado.limite = filtro.limite();
        resultado.totais = new TotaisBuscaModel();
        for (Origem origem : origens) somar(origem, criterios(origem, filtro, naturezas, idUsuario, hoje), resultado);

        long deslocamento = (long) filtro.pagina() * filtro.limite();
        resultado.temProximaPagina = deslocamento + filtro.limite() < resultado.totalRegistros;
        resultado.lancamentos = deslocamento >= resultado.totalRegistros ? List.of()
                : paginar(origens, filtro, naturezas, idUsuario, hoje, (int) deslocamento);
        return resultado;
    }

    private MongoCollection<Document> colecao(String nome) {
        return mongo.getDatabase(banco).getCollection(nome);
    }

    private List<String> naturezasComNome(Pattern termo, String idUsuario) {
        var ids = new ArrayList<String>();
        colecao("tb_natureza_conta")
                .find(Filters.and(Filters.eq("idUsuario", idUsuario), Filters.regex("nomeNaturezaConta", termo)))
                .projection(Projections.include("_id"))
                .forEach(natureza -> ids.add(natureza.getObjectId("_id").toHexString()));
        return ids;
    }

    private Bson criterios(Origem origem, Filtro filtro, List<String> naturezas, String idUsuario, LocalDate hoje) {
        var criterios = new ArrayList<Bson>();
        criterios.add(Filters.eq("idUsuario", idUsuario));
        if (filtro.inicio() != null) criterios.add(Filters.gte(origem.data(), instante(filtro.inicio())));
        if (filtro.fim() != null) criterios.add(Filters.lt(origem.data(), instante(filtro.fim().plusDays(1))));
        if (filtro.valor() != null) criterios.add(Filters.eq(origem.valor(), new Decimal128(filtro.valor())));
        if ("LIQUIDADO".equals(filtro.situacao())) criterios.add(Filters.eq(origem.liquidado(), true));
        if ("PENDENTE".equals(filtro.situacao()) || "VENCIDO".equals(filtro.situacao()))
            criterios.add(Filters.ne(origem.liquidado(), true));
        if ("VENCIDO".equals(filtro.situacao())) criterios.add(Filters.lt(origem.data(), instante(hoje)));
        if (filtro.termo() != null) criterios.add(Filters.or(
                Filters.regex(origem.descricao(), filtro.termo()),
                Filters.in(origem.natureza(), naturezas)));
        return Filters.and(criterios);
    }

    private void somar(Origem origem, Bson criterios, ResultadoBuscaModel resultado) {
        var liquidado = new Document("$cond", Arrays.asList(
                new Document("$eq", Arrays.asList("$" + origem.liquidado(), true)),
                new Document("$ifNull", Arrays.asList("$" + origem.valorLiquidado(), "$" + origem.valor())),
                0));
        Document soma = colecao(origem.colecao()).aggregate(List.of(
                Aggregates.match(criterios),
                Aggregates.group(null,
                        Accumulators.sum("registros", 1),
                        Accumulators.sum("lancado", "$" + origem.valor()),
                        Accumulators.sum("liquidado", liquidado))))
                .first();
        if (soma == null) return;
        resultado.totalRegistros += ((Number) soma.get("registros")).longValue();
        if (origem.tipo() == TipoLancamentoBuscaEnum.DESPESA) {
            resultado.totais.despesasLancadas = decimal(soma.get("lancado"));
            resultado.totais.despesasPagas = decimal(soma.get("liquidado"));
        } else {
            resultado.totais.receitasLancadas = decimal(soma.get("lancado"));
            resultado.totais.receitasRecebidas = decimal(soma.get("liquidado"));
        }
    }

    /** Une as coleções no banco, para ordenar e paginar o conjunto inteiro. */
    private List<LancamentoBuscaModel> paginar(List<Origem> origens, Filtro filtro, List<String> naturezas,
            String idUsuario, LocalDate hoje, int deslocamento) {
        Origem primeira = origens.get(0);
        var etapas = new ArrayList<Bson>(projetar(primeira, criterios(primeira, filtro, naturezas, idUsuario, hoje)));
        for (Origem outra : origens.subList(1, origens.size())) {
            etapas.add(Aggregates.unionWith(outra.colecao(),
                    projetar(outra, criterios(outra, filtro, naturezas, idUsuario, hoje))));
        }
        etapas.add(Aggregates.sort(new Document("dia", -1).append("tipo", 1).append("_id", -1)));
        etapas.add(Aggregates.skip(deslocamento));
        etapas.add(Aggregates.limit(filtro.limite()));

        var documentos = colecao(primeira.colecao()).aggregate(etapas).allowDiskUse(true).into(new ArrayList<>());
        Map<String, String> nomes = nomesDasNaturezas(documentos, idUsuario);
        var lancamentos = new ArrayList<LancamentoBuscaModel>();
        for (Document documento : documentos) {
            var item = new LancamentoBuscaModel();
            item.idLancamento = documento.getObjectId("_id").toHexString();
            item.tipo = TipoLancamentoBuscaEnum.valueOf(documento.getString("tipo"));
            item.descricao = documento.getString("descricao");
            item.nomeNatureza = nomes.get(documento.getString("idNatureza"));
            item.dataReferencia = documento.getString("dia");
            item.valor = decimal(documento.get("valor"));
            item.liquidado = Boolean.TRUE.equals(documento.getBoolean("liquidado"));
            if (item.liquidado) {
                Object pago = documento.get("valorLiquidado");
                item.valorLiquidado = pago == null ? item.valor : decimal(pago);
            }
            item.vencido = item.tipo == TipoLancamentoBuscaEnum.DESPESA && !item.liquidado
                    && item.dataReferencia != null && item.dataReferencia.compareTo(hoje.toString()) < 0;
            lancamentos.add(item);
        }
        return lancamentos;
    }

    private List<Bson> projetar(Origem origem, Bson criterios) {
        return List.of(Aggregates.match(criterios), Aggregates.project(new Document("_id", 1)
                .append("tipo", new Document("$literal", origem.tipo().name()))
                .append("dia", new Document("$dateToString",
                        new Document("format", "%Y-%m-%d").append("date", "$" + origem.data())))
                .append("descricao", "$" + origem.descricao())
                .append("idNatureza", "$" + origem.natureza())
                .append("valor", "$" + origem.valor())
                .append("liquidado", "$" + origem.liquidado())
                .append("valorLiquidado", "$" + origem.valorLiquidado())));
    }

    private Map<String, String> nomesDasNaturezas(List<Document> documentos, String idUsuario) {
        var ids = documentos.stream().map(d -> d.getString("idNatureza"))
                .filter(Objects::nonNull).filter(ObjectId::isValid).distinct().map(ObjectId::new).toList();
        var nomes = new HashMap<String, String>();
        if (ids.isEmpty()) return nomes;
        colecao("tb_natureza_conta")
                .find(Filters.and(Filters.eq("idUsuario", idUsuario), Filters.in("_id", ids)))
                .forEach(n -> nomes.put(n.getObjectId("_id").toHexString(), n.getString("nomeNaturezaConta")));
        return nomes;
    }

    /** As datas são gravadas como o horário local representado em UTC. */
    private static Date instante(LocalDate data) {
        return Date.from(data.atStartOfDay().toInstant(ZoneOffset.UTC));
    }

    private static BigDecimal decimal(Object valor) {
        if (valor instanceof Decimal128 d) return d.bigDecimalValue();
        if (valor instanceof Number n) return new BigDecimal(n.toString());
        return valor == null ? null : new BigDecimal(valor.toString());
    }

    // -------------------------------------------------------------------------
    // Leitura e validação do corpo
    // -------------------------------------------------------------------------

    private Filtro interpretar(String corpo) throws ServiceException {
        JsonObject json = objeto(corpo);
        if (!CAMPOS.containsAll(json.keySet())) throw new ServiceException(CatalogoMensagensApi.ERR_0112);

        String termo = texto(json, "termo", CatalogoMensagensApi.ERR_0114);
        if (termo != null) {
            termo = Normalizer.normalize(termo.strip(), Normalizer.Form.NFC);
            int tamanho = termo.codePointCount(0, termo.length());
            if (tamanho < 2 || tamanho > 100) throw new ServiceException(CatalogoMensagensApi.ERR_0114);
        }

        String nomeTipo = texto(json, "tipo", CatalogoMensagensApi.ERR_0115);
        TipoLancamentoBuscaEnum tipo = null;
        if (nomeTipo != null) {
            tipo = Arrays.stream(TipoLancamentoBuscaEnum.values()).filter(t -> t.name().equals(nomeTipo))
                    .findFirst().orElseThrow(() -> new ServiceException(CatalogoMensagensApi.ERR_0115));
        }

        String situacao = texto(json, "situacao", CatalogoMensagensApi.ERR_0116);
        if (situacao != null && !List.of("PENDENTE", "LIQUIDADO", "VENCIDO").contains(situacao))
            throw new ServiceException(CatalogoMensagensApi.ERR_0116);
        if (tipo == TipoLancamentoBuscaEnum.RECEITA && "VENCIDO".equals(situacao))
            throw new ServiceException(CatalogoMensagensApi.ERR_0118);

        LocalDate inicio = data(json, "dataInicial");
        LocalDate fim = data(json, "dataFinal");
        if (inicio != null && fim != null && inicio.isAfter(fim))
            throw new ServiceException(CatalogoMensagensApi.ERR_0117);

        BigDecimal valor = numero(json, "valor", CatalogoMensagensApi.ERR_0119);
        if (valor != null) {
            if (valor.signum() <= 0) throw new ServiceException(CatalogoMensagensApi.ERR_0119);
            valor = valor.stripTrailingZeros();
            // Limita casas e dígitos inteiros para caber em Decimal128.
            if (valor.scale() > 2 || (long) valor.precision() - valor.scale() > 15)
                throw new ServiceException(CatalogoMensagensApi.ERR_0119);
            valor = valor.setScale(2);
        }

        if (termo == null && tipo == null && situacao == null && inicio == null && fim == null && valor == null)
            throw new ServiceException(CatalogoMensagensApi.ERR_0113);

        int pagina = inteiro(json, "pagina", 0);
        int limite = inteiro(json, "limite", 20);
        if (pagina < 0 || limite < 1 || limite > 100 || (long) pagina * limite > Integer.MAX_VALUE)
            throw new ServiceException(CatalogoMensagensApi.ERR_0106);

        return new Filtro(termo == null ? null : semAcentos(termo), tipo, situacao, inicio, fim, valor, pagina, limite);
    }

    private static JsonObject objeto(String corpo) throws ServiceException {
        if (corpo != null && !corpo.isBlank()) {
            try (var leitor = Json.createReader(new StringReader(corpo))) {
                return leitor.readObject();
            } catch (RuntimeException erro) {
                // Segue para o erro catalogado, sem expor o conteúdo enviado.
            }
        }
        throw new ServiceException(CatalogoMensagensApi.ERR_0112);
    }

    private static JsonValue campo(JsonObject json, String nome) {
        JsonValue valor = json.get(nome);
        return valor == JsonValue.NULL ? null : valor;
    }

    private static String texto(JsonObject json, String nome, MensagemCatalogada erro) throws ServiceException {
        JsonValue valor = campo(json, nome);
        if (valor == null) return null;
        if (valor instanceof JsonString texto) return texto.getString();
        throw new ServiceException(erro);
    }

    private static BigDecimal numero(JsonObject json, String nome, MensagemCatalogada erro) throws ServiceException {
        JsonValue valor = campo(json, nome);
        if (valor == null) return null;
        if (valor instanceof JsonNumber numero) return numero.bigDecimalValue();
        throw new ServiceException(erro);
    }

    private static int inteiro(JsonObject json, String nome, int padrao) throws ServiceException {
        BigDecimal valor = numero(json, nome, CatalogoMensagensApi.ERR_0106);
        if (valor == null) return padrao;
        try {
            return valor.intValueExact();
        } catch (ArithmeticException erro) {
            throw new ServiceException(CatalogoMensagensApi.ERR_0106);
        }
    }

    private static LocalDate data(JsonObject json, String nome) throws ServiceException {
        String texto = texto(json, nome, CatalogoMensagensApi.ERR_0117);
        if (texto == null) return null;
        if (DATA.matcher(texto).matches()) {
            try {
                return LocalDate.parse(texto);
            } catch (java.time.DateTimeException erro) {
                // Data inexistente no calendário.
            }
        }
        throw new ServiceException(CatalogoMensagensApi.ERR_0117);
    }

    /**
     * Expressão literal que ignora maiúsculas e acentos, sem depender de campos normalizados.
     * As marcas combinantes opcionais cobrem textos gravados com acentos decompostos.
     */
    static Pattern semAcentos(String termo) {
        String base = Normalizer.normalize(termo, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        var expressao = new StringBuilder();
        base.codePoints().forEach(codigo -> {
            char minuscula = codigo <= 0xFFFF ? Character.toLowerCase((char) codigo) : 0;
            String variantes = VARIANTES.get(minuscula);
            if (variantes != null) expressao.append('[').append(variantes).append(']');
            else if (codigo < 128 && !Character.isLetterOrDigit(codigo)) expressao.append('\\').appendCodePoint(codigo);
            else expressao.appendCodePoint(codigo);
            expressao.append("[\u0300-\u036F]*");
        });
        return Pattern.compile(expressao.toString(), Pattern.CASE_INSENSITIVE);
    }
}
