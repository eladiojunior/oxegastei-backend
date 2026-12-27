package br.com.oxegastei.backend.models;

import java.math.BigDecimal;

import org.eclipse.microprofile.openapi.annotations.media.Schema;

/** Contrato do corpo da busca. A leitura e a validação são feitas pelo BuscaService. */
@Schema(description = "Filtros combinados com E. Informe ao menos um além de pagina e limite.")
public class BuscaLancamentosModel {

    @Schema(minLength = 2, maxLength = 100, examples = "mercado", description = "Trecho da descrição ou do nome da natureza, sem distinguir maiúsculas ou acentos.")
    public String termo;

    @Schema(enumeration = { "DESPESA", "RECEITA" })
    public String tipo;

    @Schema(enumeration = { "PENDENTE", "LIQUIDADO", "VENCIDO" })
    public String situacao;

    @Schema(format = "date", examples = "2026-12-01")
    public String dataInicial;

    @Schema(format = "date", examples = "2026-12-31")
    public String dataFinal;

    @Schema(description = "Valor exato do lançamento mensal, positivo e com até duas casas.", examples = "152.90")
    public BigDecimal valor;

    @Schema(minimum = "0", defaultValue = "0")
    public Integer pagina;

    @Schema(minimum = "1", maximum = "100", defaultValue = "20")
    public Integer limite;
}
