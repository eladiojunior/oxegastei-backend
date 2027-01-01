package br.com.oxegastei.backend.helper;

public final class CatalogoMensagensApi {

    public record MensagemCatalogada(String codigo, String mensagem) {
        public String formatar(Object... parametros) {
            return parametros == null || parametros.length == 0 ? mensagem : mensagem.formatted(parametros);
        }
    }

    public static final String INF_0001_CODIGO = "INF-0001";
    public static final String INF_0001_MENSAGEM = "Operação realizada com sucesso.";
    public static final String ALT_0001_CODIGO = "ALT-0001";
    public static final String ALT_0001_MENSAGEM = "Operação concluída com um alerta.";

    public static final MensagemCatalogada ERR_0001 = new MensagemCatalogada("ERR-0001", "E-mail do usuário não informado.");
    public static final MensagemCatalogada ERR_0002 = new MensagemCatalogada("ERR-0002", "E-mail não informado.");
    public static final MensagemCatalogada ERR_0003 = new MensagemCatalogada("ERR-0003", "Informe a senha ou o código recebido por e-mail.");
    public static final MensagemCatalogada ERR_0004 = new MensagemCatalogada("ERR-0004", "Credenciais inválidas.");
    public static final MensagemCatalogada ERR_0005 = new MensagemCatalogada("ERR-0005", "Cadastro em validação. Informe o código enviado por e-mail para ativar a conta.");
    public static final MensagemCatalogada ERR_0006 = new MensagemCatalogada("ERR-0006", "Usuário inativo. Entre em contato com o suporte.");
    public static final MensagemCatalogada ERR_0007 = new MensagemCatalogada("ERR-0007", "Usuário bloqueado após três tentativas. Solicite um código por e-mail para entrar.");
    public static final MensagemCatalogada ERR_0008 = new MensagemCatalogada("ERR-0008", "Usuário sem acesso ativo.");
    public static final MensagemCatalogada ERR_0009 = new MensagemCatalogada("ERR-0009", "Usuário bloqueado. Solicite um código por e-mail para entrar.");
    public static final MensagemCatalogada ERR_0010 = new MensagemCatalogada("ERR-0010", "Senha incorreta. Usuário bloqueado após três tentativas. Solicite um código por e-mail para entrar.");
    public static final MensagemCatalogada ERR_0011 = new MensagemCatalogada("ERR-0011", "Senha incorreta. Restam %d tentativa(s).");
    public static final MensagemCatalogada ERR_0012 = new MensagemCatalogada("ERR-0012", "Cadastro em validação. Use o código de ativação enviado por e-mail.");
    public static final MensagemCatalogada ERR_0013 = new MensagemCatalogada("ERR-0013", "Código de acesso inválido ou expirado. Solicite um novo código.");
    public static final MensagemCatalogada ERR_0014 = new MensagemCatalogada("ERR-0014", "Código de acesso inválido, expirado ou já utilizado.");
    public static final MensagemCatalogada ERR_0015 = new MensagemCatalogada("ERR-0015", "Cartão de crédito não identificado pelo ID %s.");
    public static final MensagemCatalogada ERR_0016 = new MensagemCatalogada("ERR-0016", "Situação (%s) inválida para cartão de crédito.");
    public static final MensagemCatalogada ERR_0017 = new MensagemCatalogada("ERR-0017", "Cartão de crédito informado nulo.");
    public static final MensagemCatalogada ERR_0018 = new MensagemCatalogada("ERR-0018", "Nome do cartão não informado.");
    public static final MensagemCatalogada ERR_0019 = new MensagemCatalogada("ERR-0019", "Nome do proprietário do cartão não informado.");
    public static final MensagemCatalogada ERR_0020 = new MensagemCatalogada("ERR-0020", "Data de validade do cartão não informada. Use o formato MM/yyyy.");
    public static final MensagemCatalogada ERR_0021 = new MensagemCatalogada("ERR-0021", "Conta corrente vinculada (ID: %s) não encontrada.");
    public static final MensagemCatalogada ERR_0022 = new MensagemCatalogada("ERR-0022", "Data de validade '%s' inválida. Use o formato MM/yyyy.");
    public static final MensagemCatalogada ERR_0023 = new MensagemCatalogada("ERR-0023", "Conta corrente não identificada pelo ID %s.");
    public static final MensagemCatalogada ERR_0024 = new MensagemCatalogada("ERR-0024", "Não é possível excluir a conta corrente pois existem %s cartão(ões) vinculado(s).");
    public static final MensagemCatalogada ERR_0025 = new MensagemCatalogada("ERR-0025", "Conta corrente informada nula.");
    public static final MensagemCatalogada ERR_0026 = new MensagemCatalogada("ERR-0026", "Nome do banco não informado.");
    public static final MensagemCatalogada ERR_0027 = new MensagemCatalogada("ERR-0027", "Número da agência não informado.");
    public static final MensagemCatalogada ERR_0028 = new MensagemCatalogada("ERR-0028", "Número da conta corrente não informado.");
    public static final MensagemCatalogada ERR_0029 = new MensagemCatalogada("ERR-0029", "Nome do titular da conta não informado.");
    public static final MensagemCatalogada ERR_0030 = new MensagemCatalogada("ERR-0030", "Correntista não identificado pelo ID %s.");
    public static final MensagemCatalogada ERR_0031 = new MensagemCatalogada("ERR-0031", "Correntista informado nulo.");
    public static final MensagemCatalogada ERR_0032 = new MensagemCatalogada("ERR-0032", "Nome do correntista não informado.");
    public static final MensagemCatalogada ERR_0033 = new MensagemCatalogada("ERR-0033", "Número da conta não informado.");
    public static final MensagemCatalogada ERR_0034 = new MensagemCatalogada("ERR-0034", "Despesa fixa não identificada pelo ID %s.");
    public static final MensagemCatalogada ERR_0035 = new MensagemCatalogada("ERR-0035", "Dia de vencimento (%s) inválido.");
    public static final MensagemCatalogada ERR_0036 = new MensagemCatalogada("ERR-0036", "Despesa fixa nula, não será possível verificar seus vínculos.");
    public static final MensagemCatalogada ERR_0037 = new MensagemCatalogada("ERR-0037", "Despesa mensal não identificada pelo ID %s.");
    public static final MensagemCatalogada ERR_0038 = new MensagemCatalogada("ERR-0038", "Valor da despesa deve ter no máximo duas casas decimais.");
    public static final MensagemCatalogada ERR_0039 = new MensagemCatalogada("ERR-0039", "Despesa mensal (ID: %s) já liquidada não pode ser alterada.");
    public static final MensagemCatalogada ERR_0040 = new MensagemCatalogada("ERR-0040", "Despesa mensal (ID: %s) já está liquidada.");
    public static final MensagemCatalogada ERR_0041 = new MensagemCatalogada("ERR-0041", "Despesa mensal (ID: %s) já liquidada não pode ser excluída.");
    public static final MensagemCatalogada ERR_0042 = new MensagemCatalogada("ERR-0042", "Despesa fixa informada nula.");
    public static final MensagemCatalogada ERR_0043 = new MensagemCatalogada("ERR-0043", "Descrição da despesa fixa não informada.");
    public static final MensagemCatalogada ERR_0044 = new MensagemCatalogada("ERR-0044", "Dia de vencimento da despesa fixa não informado.");
    public static final MensagemCatalogada ERR_0045 = new MensagemCatalogada("ERR-0045", "Natureza da despesa fixa não informada.");
    public static final MensagemCatalogada ERR_0046 = new MensagemCatalogada("ERR-0046", "Valor da despesa fixa não informado ou negativo.");
    public static final MensagemCatalogada ERR_0047 = new MensagemCatalogada("ERR-0047", "Despesa mensal informada nula.");
    public static final MensagemCatalogada ERR_0048 = new MensagemCatalogada("ERR-0048", "Descrição da despesa não informada.");
    public static final MensagemCatalogada ERR_0049 = new MensagemCatalogada("ERR-0049", "Valor da despesa não informado ou negativo.");
    public static final MensagemCatalogada ERR_0050 = new MensagemCatalogada("ERR-0050", "Data de vencimento da despesa não informada.");
    public static final MensagemCatalogada ERR_0051 = new MensagemCatalogada("ERR-0051", "Número de parcelas inválido.");
    public static final MensagemCatalogada ERR_0052 = new MensagemCatalogada("ERR-0052", "Despesa fixa vinculada (ID: %s) não encontrada.");
    public static final MensagemCatalogada ERR_0053 = new MensagemCatalogada("ERR-0053", "Natureza de conta (ID: %s) não existe.");
    public static final MensagemCatalogada ERR_0054 = new MensagemCatalogada("ERR-0054", "Natureza de conta (ID: %s) está inativa.");
    public static final MensagemCatalogada ERR_0055 = new MensagemCatalogada("ERR-0055", "Vinculo de liquidacao nao encontrado.");
    public static final MensagemCatalogada ERR_0056 = new MensagemCatalogada("ERR-0056", "Data '%s' inválida. Use o formato yyyy-MM-dd.");
    public static final MensagemCatalogada ERR_0057 = new MensagemCatalogada("ERR-0057", "Lançamento alterado ou já liquidado; consulte o estado atual.");
    public static final MensagemCatalogada ERR_0058 = new MensagemCatalogada("ERR-0058", "Lançamento alterado por outra operação; consulte o estado atual.");
    public static final MensagemCatalogada ERR_0059 = new MensagemCatalogada("ERR-0059", "Lançamento alterado, liquidado ou com histórico de estornos; exclusão não permitida.");
    public static final MensagemCatalogada ERR_0060 = new MensagemCatalogada("ERR-0060", "Lançamento mensal não encontrado.");
    public static final MensagemCatalogada ERR_0061 = new MensagemCatalogada("ERR-0061", "Lançamento mensal já está pendente.");
    public static final MensagemCatalogada ERR_0062 = new MensagemCatalogada("ERR-0062", "Forma de lancamento nao encontrada.");
    public static final MensagemCatalogada ERR_0063 = new MensagemCatalogada("ERR-0063", "Forma de lancamento inativa ou de tipo incorreto.");
    public static final MensagemCatalogada ERR_0064 = new MensagemCatalogada("ERR-0064", "Informe nome, tipo (1 ou 2) e situacao (1 ou 2) validos.");
    public static final MensagemCatalogada ERR_0065 = new MensagemCatalogada("ERR-0065", "Forma possui lancamentos vinculados.");
    public static final MensagemCatalogada ERR_0066 = new MensagemCatalogada("ERR-0066", "Natureza de conta nao encontrada.");
    public static final MensagemCatalogada ERR_0067 = new MensagemCatalogada("ERR-0067", "Natureza da conta não identificada pelo ID: %s.");
    public static final MensagemCatalogada ERR_0068 = new MensagemCatalogada("ERR-0068", "Tipo lançamento (%s) não existente.");
    public static final MensagemCatalogada ERR_0069 = new MensagemCatalogada("ERR-0069", "Natureza de conta informada nula.");
    public static final MensagemCatalogada ERR_0070 = new MensagemCatalogada("ERR-0070", "Descrição da natureza de conta não informada");
    public static final MensagemCatalogada ERR_0071 = new MensagemCatalogada("ERR-0071", "Tipo de lançamento inválido ou não informado.");
    public static final MensagemCatalogada ERR_0072 = new MensagemCatalogada("ERR-0072", "Nome de natureza de conta (%s) já existente como o ID: %s.");
    public static final MensagemCatalogada ERR_0073 = new MensagemCatalogada("ERR-0073", "Natureza de conta não identificada pelo ID %s.");
    public static final MensagemCatalogada ERR_0074 = new MensagemCatalogada("ERR-0074", "Natureza de conta nula, não será possível verificar seus vínculos.");
    public static final MensagemCatalogada ERR_0075 = new MensagemCatalogada("ERR-0075", "Receita fixa não identificada pelo ID %s.");
    public static final MensagemCatalogada ERR_0076 = new MensagemCatalogada("ERR-0076", "Dia de recebimento (%s) inválido.");
    public static final MensagemCatalogada ERR_0077 = new MensagemCatalogada("ERR-0077", "Receita mensal não identificada pelo ID %s.");
    public static final MensagemCatalogada ERR_0078 = new MensagemCatalogada("ERR-0078", "Receita mensal (ID: %s) já liquidada não pode ser alterada.");
    public static final MensagemCatalogada ERR_0079 = new MensagemCatalogada("ERR-0079", "Receita mensal (ID: %s) já está liquidada.");
    public static final MensagemCatalogada ERR_0080 = new MensagemCatalogada("ERR-0080", "Receita mensal (ID: %s) já liquidada não pode ser excluída.");
    public static final MensagemCatalogada ERR_0081 = new MensagemCatalogada("ERR-0081", "Receita fixa informada nula.");
    public static final MensagemCatalogada ERR_0082 = new MensagemCatalogada("ERR-0082", "Descrição da receita fixa não informada.");
    public static final MensagemCatalogada ERR_0083 = new MensagemCatalogada("ERR-0083", "Valor da receita fixa não informado ou negativo.");
    public static final MensagemCatalogada ERR_0084 = new MensagemCatalogada("ERR-0084", "Receita mensal informada nula.");
    public static final MensagemCatalogada ERR_0085 = new MensagemCatalogada("ERR-0085", "Descrição da receita não informada.");
    public static final MensagemCatalogada ERR_0086 = new MensagemCatalogada("ERR-0086", "Valor da receita não informado ou negativo.");
    public static final MensagemCatalogada ERR_0087 = new MensagemCatalogada("ERR-0087", "Data de recebimento da receita não informada.");
    public static final MensagemCatalogada ERR_0088 = new MensagemCatalogada("ERR-0088", "Receita fixa vinculada (ID: %s) não encontrada.");
    public static final MensagemCatalogada ERR_0089 = new MensagemCatalogada("ERR-0089", "Usuário não identificado pelo ID %s.");
    public static final MensagemCatalogada ERR_0090 = new MensagemCatalogada("ERR-0090", "E-mail do usuário inválido.");
    public static final MensagemCatalogada ERR_0091 = new MensagemCatalogada("ERR-0091", "Já existe um usuário cadastrado com esse e-mail.");
    public static final MensagemCatalogada ERR_0092 = new MensagemCatalogada("ERR-0092", "Código de ativação não informado.");
    public static final MensagemCatalogada ERR_0093 = new MensagemCatalogada("ERR-0093", "E-mail ou código de ativação inválido.");
    public static final MensagemCatalogada ERR_0094 = new MensagemCatalogada("ERR-0094", "Código de ativação inválido ou expirado.");
    public static final MensagemCatalogada ERR_0095 = new MensagemCatalogada("ERR-0095", "Código de ativação inválido, expirado ou já utilizado.");
    public static final MensagemCatalogada ERR_0096 = new MensagemCatalogada("ERR-0096", "Senha do usuário não atende as critérios mínimos de segurança.");
    public static final MensagemCatalogada ERR_0097 = new MensagemCatalogada("ERR-0097", "Usuário informado nulo.");
    public static final MensagemCatalogada ERR_0098 = new MensagemCatalogada("ERR-0098", "Nome do usuário não informado.");
    public static final MensagemCatalogada ERR_0099 = new MensagemCatalogada("ERR-0099", "Senha do usuário não informada.");
    public static final MensagemCatalogada ERR_0100 = new MensagemCatalogada("ERR-0100", "Mês (%s) inválido.");

    public static final MensagemCatalogada ERRO_NEGOCIO_NAO_CATALOGADO = new MensagemCatalogada(
            "ERR-0101", "Não foi possível concluir a operação.");
    public static final MensagemCatalogada ERRO_INTERNO = new MensagemCatalogada(
            "ERR-0102", "Ocorreu um erro interno. Tente novamente mais tarde.");
    public static final MensagemCatalogada ERRO_AUTENTICACAO = new MensagemCatalogada(
            "ERR-0103", "Autenticação necessária ou inválida.");
    public static final MensagemCatalogada ERRO_PERMISSAO = new MensagemCatalogada(
            "ERR-0104", "Você não tem permissão para executar esta operação.");

    public static final MensagemCatalogada ERR_0105 = new MensagemCatalogada(
            "ERR-0105", "Canal de acesso invalido (%s). Valores permitidos: WEB, MOBILE ou NAO_INFORMADO.");
    public static final MensagemCatalogada ERR_0106 = new MensagemCatalogada(
            "ERR-0106", "Paginacao invalida. Use pagina >= 0 e limite entre 1 e 100.");

    public static final MensagemCatalogada ERR_0107 = new MensagemCatalogada(
            "ERR-0107", "Antecedência do alerta inválida (%s). Use 1, 2 ou 3 dias.");
    public static final MensagemCatalogada ERR_0108 = new MensagemCatalogada(
            "ERR-0108", "Hora do alerta inválida (%s). Use 9, 10, 11 ou 12.");

    public static final MensagemCatalogada ERR_0109 = new MensagemCatalogada(
            "ERR-0109", "Notificação não identificada pelo ID %s.");
    public static final MensagemCatalogada ERR_0110 = new MensagemCatalogada(
            "ERR-0110", "Informe de 1 a 100 notificações exibidas.");
    public static final MensagemCatalogada ERR_0111 = new MensagemCatalogada(
            "ERR-0111", "Informe as preferências de despesa, de receita ou de ambas.");

    public static final MensagemCatalogada ERR_0112 = new MensagemCatalogada(
            "ERR-0112", "Corpo da busca inválido. Envie um objeto JSON apenas com os campos previstos.");
    public static final MensagemCatalogada ERR_0113 = new MensagemCatalogada(
            "ERR-0113", "Informe ao menos um filtro para a busca.");
    public static final MensagemCatalogada ERR_0114 = new MensagemCatalogada(
            "ERR-0114", "O termo da busca deve ter de 2 a 100 caracteres.");
    public static final MensagemCatalogada ERR_0115 = new MensagemCatalogada(
            "ERR-0115", "Tipo inválido. Use DESPESA ou RECEITA.");
    public static final MensagemCatalogada ERR_0116 = new MensagemCatalogada(
            "ERR-0116", "Situação inválida. Use PENDENTE, LIQUIDADO ou VENCIDO.");
    public static final MensagemCatalogada ERR_0117 = new MensagemCatalogada(
            "ERR-0117", "Período inválido. Use datas yyyy-MM-dd, com a inicial até a final.");
    public static final MensagemCatalogada ERR_0118 = new MensagemCatalogada(
            "ERR-0118", "A situação VENCIDO vale somente para despesas.");
    public static final MensagemCatalogada ERR_0119 = new MensagemCatalogada(
            "ERR-0119", "Valor inválido. Informe um número positivo com até duas casas decimais.");

    public static final MensagemCatalogada ERR_0120 = new MensagemCatalogada(
            "ERR-0120", "Data de liquidação inválida. Use uma data existente no formato yyyy-MM-dd.");

    public static final MensagemCatalogada ERR_0121 = new MensagemCatalogada(
            "ERR-0121", "Arquivo do extrato não informado ou vazio.");
    public static final MensagemCatalogada ERR_0122 = new MensagemCatalogada(
            "ERR-0122", "O arquivo do extrato deve ter no máximo 2 MB.");
    public static final MensagemCatalogada ERR_0123 = new MensagemCatalogada(
            "ERR-0123", "Arquivo inválido. Envie o extrato de conta corrente no formato OFX.");
    public static final MensagemCatalogada ERR_0124 = new MensagemCatalogada(
            "ERR-0124", "Fatura de cartão de crédito ainda não é suportada.");
    public static final MensagemCatalogada ERR_0125 = new MensagemCatalogada(
            "ERR-0125", "O arquivo contém mais de uma conta. Envie um extrato por conta.");
    public static final MensagemCatalogada ERR_0126 = new MensagemCatalogada(
            "ERR-0126", "Somente extratos em reais são suportados.");
    public static final MensagemCatalogada ERR_0127 = new MensagemCatalogada(
            "ERR-0127", "A conta corrente escolhida é de outro banco.");
    public static final MensagemCatalogada ERR_0128 = new MensagemCatalogada(
            "ERR-0128", "Não é possível excluir a conta corrente pois existem extratos importados.");

    public static final MensagemCatalogada ERR_0129 = new MensagemCatalogada(
            "ERR-0129", "Informe de 1 a 200 lançamentos do extrato.");
    public static final MensagemCatalogada ERR_0130 = new MensagemCatalogada(
            "ERR-0130", "Ação inválida. Use CLASSIFICAR, MOVIMENTACAO ou IGNORAR.");
    public static final MensagemCatalogada ERR_0131 = new MensagemCatalogada(
            "ERR-0131", "Lançamento do extrato não encontrado ou já classificado.");
    public static final MensagemCatalogada ERR_0132 = new MensagemCatalogada(
            "ERR-0132", "Classifique entradas e saídas separadamente.");
    public static final MensagemCatalogada ERR_0133 = new MensagemCatalogada(
            "ERR-0133", "A natureza escolhida não corresponde ao tipo do lançamento.");

    public static final MensagemCatalogada ERR_0134 = new MensagemCatalogada(
            "ERR-0134", "Conta escolhida não encontrada, já liquidada ou de tipo diferente do lançamento.");
    public static final MensagemCatalogada ERR_0135 = new MensagemCatalogada(
            "ERR-0135", "Cada lançamento e cada conta só podem aparecer uma vez.");
    public static final MensagemCatalogada ERR_0136 = new MensagemCatalogada(
            "ERR-0136", "Informe a forma de lançamento.");

    public static final MensagemCatalogada ERR_0137 = new MensagemCatalogada(
            "ERR-0137", "Para criar uma conta fixa, classifique no máximo um lançamento por mês.");
    public static final MensagemCatalogada ERR_0138 = new MensagemCatalogada(
            "ERR-0138", "A transferência exige uma saída e uma entrada de mesmo valor em contas diferentes.");
    public static final MensagemCatalogada ERR_0139 = new MensagemCatalogada(
            "ERR-0139", "Importação não encontrada.");

    private CatalogoMensagensApi() {
    }
}
