# API HTTP

IDs de documentos são strings hexadecimais de 24 caracteres (ObjectId), inclusive referências e o subject do JWT. Prefixo de todas as rotas abaixo: `/api/v1`. JSON é declarado em resources. Cadastro, ativação, login e solicitação de código são públicos; os demais resources exigem grupo JWT `usuario`. Envie `Authorization: Bearer <accessToken>`. O login recebe `emailUsuario` e exatamente um destes campos: `senhaUsuario` ou `codigoToken`. O login retorna `accessToken`, `tokenType`, `expiresIn`, `nomeUsuario`, `emailUsuario` e `dataUltimaAutenticacao` (instante do login atual, em ISO-8601 UTC). O token usa o ID do usuário como subject, o emissor configurado e expiração padrão de 3600 segundos.

`POST /auth/login` também aceita `canalAcesso` com `WEB` ou `MOBILE`; clientes antigos podem omitir o campo, que será armazenado como `NAO_INFORMADO`. Cada login concluído gera um registro com IP de origem, canal, método (`SENHA` ou `CODIGO_EMAIL`) e data/hora UTC. O perfil retornado por `GET /usuarios` e `GET /usuarios/{id}` inclui `dataUltimaAutenticacao` em ISO-8601 UTC. Solicitar um código ou falhar na autenticação não cria um registro de acesso.

`GET /usuarios/acessos` retorna o histórico paginado do usuário autenticado, sem aceitar ID de usuário na requisição. Os parâmetros opcionais `pagina` (padrão `0`) e `limite` (padrão `20`, máximo `100`) controlam a paginação; registros vêm do mais recente para o mais antigo e incluem `dataHoraAcesso` (UTC ISO-8601), `ipOrigem`, `canal` e `metodoAutenticacao`. A resposta usa o envelope padrão, com `data` contendo `pagina`, `limite`, `temProximaPagina` e `acessos`.

O IP é capturado do endereço remoto da requisição. O encaminhamento do Quarkus fica desativado por padrão. Atrás de proxy reverso, habilite `QUARKUS_HTTP_PROXY_PROXY_ADDRESS_FORWARDING=true` e configure `QUARKUS_HTTP_PROXY_TRUSTED_PROXIES` com os IPs/CIDRs exatos dos proxies. O padrão confiável local cobre `127.0.0.0/8` e `::1/128`. O proxy precisa substituir ou sanitizar `X-Forwarded-For` usando o IP real da conexão. O backend aceita esse cabeçalho somente quando o endereço do peer é confiável.

| Recurso | Rotas (relativas ao prefixo) |
|---|---|
| Autenticação | `POST /auth/login`; `POST /auth/codigo` |
| Usuários | `GET, POST /usuarios`; `GET /usuarios/acessos`; `GET /usuarios/comunicacoes-email`; `PUT /usuarios/ativar`; `GET, PUT, DELETE /usuarios/{id}` |
| Naturezas | `GET, POST /natureza-conta`; `GET, PUT, DELETE /natureza-conta/{id}` |
| Correntistas | `GET, POST /correntistas`; `GET, PUT, DELETE /correntistas/{id}` |
| Contas | `GET, POST /contas-correntes`; `GET, PUT, DELETE /contas-correntes/{id}`; `PATCH /contas-correntes/{id}/ativar` e `/desativar` |
| Cartões | `GET, POST /cartoes`; `GET, PUT, DELETE /cartoes/{id}`; `PATCH /cartoes/{id}/situacao/{codigoSituacao}` |
| Formas de lançamento | `GET, POST /formas-lancamento`; `GET, PUT, DELETE /formas-lancamento/{id}` |
| Despesas | `GET, POST /despesas/fixas`; `GET, PUT, DELETE /despesas/fixas/{id}`; `GET, POST /despesas/mensais`; `GET, PUT, DELETE /despesas/mensais/{id}`; `POST /despesas/mensais/{id}/liquidar` |
| Receitas | `GET, POST /receitas/fixas`; `GET, PUT, DELETE /receitas/fixas/{id}`; `GET, POST /receitas/mensais`; `GET, PUT, DELETE /receitas/mensais/{id}`; `POST /receitas/mensais/{id}/liquidar` |
| Busca | `POST /busca/lancamentos` |
| Notificações | `GET /notificacoes`; `GET /notificacoes/pendentes`; `POST /notificacoes/exibidas`; `GET /notificacoes/{id}`; `PUT /notificacoes/{id}/leitura`; `PUT /notificacoes/leitura`; `GET, PUT /notificacoes/preferencias` |

Listagens mensais recebem `mes` e `ano` na query. Edição de fixa aceita `hasGravarHistorico` (booleano). Consulte os models de edição e liquidação para campos e tipos; OpenAPI é gerada das anotações, mas não substitui a leitura das validações nos services. Data de vencimento/recebimento mensal usa `yyyy-MM-dd`; validade de cartão usa `MM/yyyy`. O POST de despesa mensal retorna lista, inclusive para uma parcela; POST de receita mensal retorna objeto.

`POST /usuarios` cria o cadastro com situação 3 (em validação) e envia um código de seis dígitos. Repetir o cadastro para um e-mail ainda pendente envia outro código. O corpo de `PUT /usuarios/ativar` contém `emailUsuario` e `codigoToken`. O código expira em 10 minutos e só pode ser usado uma vez; uma ativação bem-sucedida muda a situação para 1 (ativo).

Os e-mails de ativação e acesso têm versões HTML e texto simples, com a identidade visual GFIN. Cada tentativa de envio é registrada em `tb_email_enviado` com destinatário, assunto, data/hora, identificador e situação; o corpo do e-mail não é persistido. O identificador com data/hora e hash aparece no rodapé da mensagem para facilitar o rastreio.

Para entrar com código, primeiro chame `POST /auth/codigo` com `emailUsuario`, depois chame `POST /auth/login` com `emailUsuario` e `codigoToken`. O endpoint de solicitação responde com a mesma mensagem para e-mails aptos e não encontrados. Após três senhas incorretas, a situação muda para 4 (bloqueado); o usuário pode pedir um código e autenticar por ele, o que reativa a conta. Usuários em validação precisam concluir a ativação antes de entrar.

Todas as respostas dos endpoints sob `/api/v1` usam o envelope:

```json
{
  "data": {},
  "mensagens": [
    {
      "tipo": "INFO",
      "codigo": "INF-0001",
      "mensagem": "Operação realizada com sucesso."
    }
  ]
}
```

`data` contém o retorno original do endpoint ou `null`. Cada mensagem distinta de regra de negócio tem um código sequencial de `ERR-0001` a `ERR-0120`, definido junto do texto em `CatalogoMensagensApi`. `ERR-0101` identifica erros de negócio sem código específico; `ERR-0102` identifica falhas inesperadas (HTTP 500); `ERR-0103` e `ERR-0104` identificam, respectivamente, falhas de autenticação (HTTP 401) e autorização (HTTP 403). `ERR-0106` identifica parâmetros inválidos para paginação dos históricos de acessos, comunicações por e-mail e notificações. O envelope é montado por `RespostaApiHelper`. `ALT-0001` está reservado para respostas de sucesso com alerta.

PUT aplica atualizações parciais condicionais em vários services: valores ausentes ou zero podem ser ignorados. Não presuma semântica de substituição completa.

As operações autenticadas usam o subject do JWT como ID do proprietário. Listagens, consultas por ID, alterações, liquidações e exclusões são limitadas ao usuário; uma referência a documento de outro usuário é rejeitada. `GET /usuarios` retorna somente o usuário autenticado.

Formas de lançamento são particulares por usuário: `codigoLancamentoConta` é 1 (despesa) ou 2 (receita), `codigoSituacaoFormaLancamento` é 1 (ativa) ou 2 (inativa). O cadastro exige nome, tipo e situação. Lançamentos e liquidações usam `idFormaLancamento` em vez dos antigos códigos dos enums; uma forma precisa estar ativa, ser do tipo correto e pertencer ao usuário. Exclusão de forma vinculada a lançamentos a inativa.

Na criação de despesa mensal, `valorDespesa` é o valor total, com até duas casas decimais; quando há parcelas, o total é dividido em centavos e o restante fica na última. Valores já registrados não são alterados.

Quando a senha é alterada por `PUT /api/v1/usuarios/{id}`, o sistema envia um aviso de segurança para o e-mail cadastrado antes da alteração. A mensagem não contém a senha. O envio é registrado em `tb_email_enviado`; falhas ficam com situação `FALHA` e não desfazem a senha alterada.

## Histórico de comunicações por e-mail

`GET /api/v1/usuarios/comunicacoes-email` retorna as comunicações vinculadas ao ID do usuário autenticado. O vínculo permanece após a alteração do endereço de e-mail. Os parâmetros opcionais `pagina` (padrão `0`) e `limite` (padrão `20`, máximo `100`) controlam a paginação; os registros vêm do mais recente para o mais antigo. Cada item apresenta destinatário, assunto, data/hora conforme armazenada, fuso, identificador e situação (`ENVIADO`, `FALHA` ou `ENVIANDO`). O envelope contém `pagina`, `limite`, `temProximaPagina` e `comunicacoes` em `data`. O conteúdo das mensagens não é armazenado nem retornado.

## Notificações

Todas as rotas usam o usuário do JWT. Uma notificação inexistente, inválida ou de outro usuário retorna 400 com `ERR-0109`.

| Rota | Entrada | `data` da resposta |
|---|---|---|
| `GET /notificacoes/pendentes` | – | `totalNaoLidas`, `totalPendentes` e até 20 `notificacoes` ativas ainda não exibidas |
| `POST /notificacoes/exibidas` | `{ "idsNotificacoes": ["..."] }`, de 1 a 100 (`ERR-0110`) | `null` |
| `GET /notificacoes` | `pagina` (padrão `0`) e `limite` (padrão `20`, máximo `100`) | `pagina`, `limite`, `temProximaPagina` e `notificacoes`, da mais recente para a mais antiga, inclusive encerradas |
| `GET /notificacoes/{id}` | – | A notificação e `lancamento` |
| `PUT /notificacoes/{id}/leitura` | Sem corpo | `null` |
| `PUT /notificacoes/leitura` | Sem corpo; marca todas | `null` |
| `GET /notificacoes/preferencias` | – | Preferências e opções permitidas |
| `PUT /notificacoes/preferencias` | `despesa` e/ou `receita`; valores ausentes são mantidos | Preferências atualizadas |

Exemplo de `GET /notificacoes/{id}`. As listas trazem os mesmos campos, exceto `lancamento`:

```json
{
  "idNotificacao": "65f0c0a1b2c3d4e5f6a7b8c9",
  "categoria": "VENCIMENTO",
  "titulo": "Despesa vence hoje",
  "mensagem": "A despesa \"Aluguel\", no valor de R$ 1.250,50, vence em 10/03/2027.",
  "destino": "DESPESAS_MENSAIS",
  "situacao": "ATIVA",
  "tipoOrigem": "DESPESA_MENSAL",
  "idOrigem": "65f0c0a1b2c3d4e5f6a7b8d0",
  "tipoAlerta": "VENCE_HOJE",
  "dataVencimento": "2027-03-10",
  "valor": 1250.50,
  "dataHoraCriacao": "2027-03-10T09:00:12",
  "zonaHoraria": "America/Sao_Paulo",
  "lida": false,
  "lancamento": {
    "idLancamento": "65f0c0a1b2c3d4e5f6a7b8d0",
    "descricao": "Aluguel",
    "dataVencimento": "2027-03-10",
    "valor": 1250.50,
    "liquidado": false
  }
}
```

- `categoria`: `VENCIMENTO`; `AVISO_SISTEMA` e `PUBLICIDADE` estão reservadas. Nelas, os campos de origem e vencimento podem ser nulos.
- `tipoAlerta`: `A_VENCER`, `VENCE_HOJE` ou `VENCIDA` (somente despesa).
- `destino`: `DESPESAS_MENSAIS` ou `RECEITAS_MENSAIS`; o cliente deve tolerar valores novos.
- `situacao`: `ENCERRADA` indica alerta que perdeu a validade, por liquidação, exclusão, mudança de data ou passagem para a próxima etapa. Encerradas não entram nos totais, mesmo sem leitura.
- `lancamento` traz o estado atual e é `null` quando o lançamento foi excluído. Pode divergir do texto da notificação.
- `dataHoraCriacao` é horário local de `zonaHoraria`, sem sufixo de fuso; exiba sem converter.

Consultar o detalhe não marca como lida; use a rota de leitura, que também confirma a exibição. A confirmação em `/exibidas` vale para todos os dispositivos do usuário e ignora IDs que não sejam dele. Um lançamento estornado pode reativar a mesma notificação, que volta como pendente e não lida.

Preferências:

```json
{
  "despesa": { "diasAntecedencia": 1, "horaAviso": 9 },
  "receita": { "diasAntecedencia": 1, "horaAviso": 9 },
  "opcoesDiasAntecedencia": [1, 2, 3],
  "opcoesHoraAviso": [9, 10, 11, 12]
}
```

O `PUT` recebe apenas `despesa` e `receita`. Valores fora das opções retornam `ERR-0107` (antecedência) ou `ERR-0108` (hora); corpo sem preferências, `ERR-0111`.

## Estorno de liquidação

`POST /api/v1/despesas/mensais/{id}/estornar` e `POST /api/v1/receitas/mensais/{id}/estornar` não exigem corpo e retornam o lançamento atualizado com status 200. É preciso estar autenticado e ser proprietário; lançamento inexistente, de outro usuário, pendente ou alterado concorrentemente resulta em 400. Repetir o estorno de um lançamento pendente não cria outro histórico.

O frontend consulta `GET /api/v1/despesas/mensais/{id}/historico-estornos` ou `GET /api/v1/receitas/mensais/{id}/historico-estornos`; a resposta é uma lista, vazia se não houver estornos. Cada item contém `dataHoraEstorno`, `dataHoraLiquidacao` (UTC ISO-8601), `idFormaLancamento`, `codigoVinculoFormaLiquidacao`, `valorTotalLiquidacao`, `valorDescontoLiquidacao` e `valorMultaJurosLiquidacao`, quando disponíveis. O histórico é armazenado no lançamento, juntamente com a mudança para pendente. O lançamento conserva forma e vínculo; os campos da liquidação corrente são limpos. Exclusão física de lançamento com histórico de estorno é bloqueada.

## Busca de lançamentos

`POST /api/v1/busca/lancamentos` consulta despesas e receitas mensais do usuário do JWT, sem alterar dados. Usa POST para que termos e valores não apareçam na URL nem nos logs de acesso; o corpo não é registrado pela aplicação.

Todos os campos são opcionais e combinados com E. Informe ao menos um além de `pagina` e `limite`. Campos desconhecidos são recusados.

| Campo | Regra | Erro |
|---|---|---|
| `termo` | 2 a 100 caracteres, sem espaços nas pontas. Trecho literal da descrição ou do nome da natureza (inclusive inativa), sem distinguir maiúsculas ou acentos | `ERR-0114` |
| `tipo` | `DESPESA` ou `RECEITA`; omitido, os dois | `ERR-0115` |
| `situacao` | `PENDENTE` (não liquidados), `LIQUIDADO` ou `VENCIDO` | `ERR-0116` |
| `dataInicial`, `dataFinal` | `yyyy-MM-dd`, inclusivas e independentes, sobre o vencimento ou o recebimento previsto | `ERR-0117` |
| `valor` | Número positivo, até duas casas e 15 dígitos inteiros; igual ao valor da linha mensal (em parcelados, o da parcela) | `ERR-0119` |
| `pagina`, `limite` | Padrão `0` e `20`; limite de 1 a 100; `pagina × limite` até 2147483647 | `ERR-0106` |

Corpo que não seja um objeto JSON, ou com campo desconhecido, retorna `ERR-0112`; sem nenhum filtro, `ERR-0113`; `RECEITA` com `VENCIDO`, `ERR-0118`. Todos com HTTP 400. Campo `null` equivale a omitido.

`VENCIDO` vale para despesas não liquidadas com vencimento anterior ao dia atual em `GASTEI_PROCESSAMENTO_FUSO`; sem `tipo`, retorna só despesas.

Exemplo de consulta:

```json
{ "termo": "mercado", "tipo": "DESPESA", "situacao": "LIQUIDADO", "dataInicial": "2026-12-01", "dataFinal": "2026-12-31", "pagina": 0, "limite": 20 }
```

Resposta:

```json
{
  "data": {
    "pagina": 0,
    "limite": 20,
    "temProximaPagina": false,
    "totalRegistros": 1,
    "totais": { "despesasLancadas": 152.90, "despesasPagas": 150.00, "receitasLancadas": 0, "receitasRecebidas": 0 },
    "lancamentos": [
      {
        "idLancamento": "65f0c0a1b2c3d4e5f6a7b8d0",
        "tipo": "DESPESA",
        "descricao": "Mercado do bairro",
        "nomeNatureza": "Alimentação",
        "dataReferencia": "2026-12-18",
        "valor": 152.90,
        "liquidado": true,
        "valorLiquidado": 150.00,
        "vencido": false
      }
    ]
  },
  "mensagens": [ { "tipo": "INFO", "codigo": "INF-0001", "mensagem": "Operação realizada com sucesso." } ]
}
```

- Ordem: `dataReferencia` decrescente, depois `DESPESA` antes de `RECEITA` e ID decrescente.
- `totalRegistros` e `totais` cobrem todo o filtro, não só a página. Página além do fim vem vazia, com os mesmos totais.
- `valorLiquidado` é `null` nos pendentes. Liquidados sem valor de liquidação usam o valor lançado.
- `descricao`, `nomeNatureza` e `dataReferencia` podem ser `null` em registros incompletos.
- Só entram registros mensais existentes: modelos fixos, projeções e estornos não geram linhas.
- Para abrir o registro, use `tipo`, `idLancamento` e o mês de `dataReferencia`.

## Data efetiva de pagamento e recebimento

`POST /api/v1/despesas/mensais/{id}/liquidar` e `POST /api/v1/receitas/mensais/{id}/liquidar` aceitam o campo opcional `dataLiquidacao`, uma data civil `yyyy-MM-dd`, sem hora nem conversão de fuso.

```json
{ "idFormaLancamento": "<id>", "valorDesconto": 0, "valorMultaJuros": 5, "dataLiquidacao": "2026-08-15" }
```

```json
{ "idFormaLancamento": "<id>", "valorTotal": 150.00, "dataLiquidacao": "2026-08-15" }
```

A despesa também continua aceitando `codigoVinculoFormaLiquidacao`. A resposta é o lançamento atualizado (campos abreviados):

```json
{
  "data": {
    "idDespesaMensal": "65f0c0a1b2c3d4e5f6a7b8d0",
    "dataVencimentoDespesa": "01/08/2026",
    "hasDespesaLiquidada": true,
    "dataLiquidacao": "2026-08-15",
    "dataHoraLiquidacaoDespesa": "18/08/2026 14:30:00"
  },
  "mensagens": [ { "tipo": "INFO", "codigo": "INF-0001", "mensagem": "Operação realizada com sucesso." } ]
}
```

- Omitido ou `null`: vale o dia do registro em `GASTEI_PROCESSAMENTO_FUSO`.
- Formato ou data inexistente, inclusive texto vazio: HTTP 400 com `ERR-0120`, sem alterar o lançamento.
- Datas antes ou depois do vencimento são aceitas, inclusive em outro mês e **no futuro**; não há limite em relação ao dia atual.
- A data não muda vencimento, recebimento previsto nem o mês em que o lançamento é listado.
- Continuam valendo as regras de liquidação: lançamento do próprio usuário e ainda pendente, forma ativa, do tipo correto e do usuário, e vínculo válido na despesa.

Listagens e consultas mensais retornam `dataLiquidacao` em `yyyy-MM-dd`, ou `null` se pendente. Os demais campos de data mantêm o formato `dd/MM/yyyy`. `dataHoraLiquidacaoDespesa` e `dataHoraLiquidacaoReceita` continuam sendo o momento do registro (em UTC nas liquidações feitas com versionamento); não os use como data de pagamento.

Liquidações antigas sem data explícita têm a data derivada do momento do registro no fuso da aplicação; sem esse momento, `null`.

Ao estornar, a data vai para o histórico e é removida do lançamento. Os itens de `historico-estornos` incluem `dataLiquidacao`, ao lado de `dataHoraLiquidacao` e `dataHoraEstorno`, e uma nova liquidação pode ter outra data.

## Importação de extrato OFX

Conta corrente apenas, em reais, até 2 MB. As rotas exigem o grupo `usuario` e recebem `multipart/form-data`.

| Rota | Campos | Resultado |
|---|---|---|
| `POST /api/v1/extratos/previa` | `arquivo` | Banco, conta, período, saldo, totais, novos e repetidos. Não grava. `idContaCorrente` ausente indica conta não cadastrada. |
| `POST /api/v1/extratos/importacoes` | `arquivo`; opcionais `idContaCorrente`, `nomeTitularConta`, `numeroAgencia` | Grava os lançamentos novos como `PENDENTE`. Sem conta correspondente, cadastra uma: exige `nomeTitularConta` e, se o arquivo não trouxer agência, `numeroAgencia`. |
| `GET /api/v1/extratos/importacoes` | — | Importações do usuário. |

Enviar de novo um período já importado não duplica lançamentos. O arquivo original não é guardado nem registrado em log.

Erros: `ERR-0121` vazio, `ERR-0122` grande demais, `ERR-0123` inválido, `ERR-0124` fatura de cartão, `ERR-0125` várias contas, `ERR-0126` outra moeda, `ERR-0127` conta de outro banco, `ERR-0128` exclusão de conta com extratos.

### Pendências

| Rota | Entrada | Resultado |
|---|---|---|
| `GET /api/v1/extratos/pendencias` | opcional `idContaCorrente` | Pendentes agrupados por contraparte e sentido, com `sugestao` quando já houve decisão parecida. |
| `POST /api/v1/extratos/pendencias/classificacao` | JSON: `idsLancamentos` (1 a 200), `acao`, `idNaturezaConta`, `idFormaLancamento`, `descricao`, `lembrar` | `CLASSIFICAR` cria a despesa ou receita liquidada na data do extrato; `MOVIMENTACAO` e `IGNORAR` não criam lançamentos. |

A sugestão nunca é aplicada sozinha. Erros: `ERR-0129` quantidade inválida, `ERR-0130` ação inválida, `ERR-0131` lançamento não pendente, `ERR-0132` entradas e saídas juntas, `ERR-0133` natureza de outro tipo.

### Conciliação

| Rota | Entrada | Resultado |
|---|---|---|
| `GET /api/v1/extratos/conciliacoes` | opcional `idContaCorrente` | Pendentes que podem liquidar contas em aberto, com candidatos `FORTE` ou `PROVAVEL` e `idRegistroPreSelecionado` quando não há ambiguidade. Não altera nada. |
| `POST /api/v1/extratos/conciliacoes` | JSON: `itens` (`idLancamento`, `idRegistro`, `idFormaLancamento`, `ajustarValor`) e `lembrar` | Liquida na data do extrato. Diferença em despesa vira juros ou desconto; com `ajustarValor`, altera o valor previsto. |

São candidatas as contas pagas até 15 dias antes ou 30 depois da data prevista, com o mesmo valor ou diferença de até 20% quando há outro indício (nome, natureza ou ligação anterior). Cada lançamento das pendências informa `possuiConciliacao`.

Erros: `ERR-0134` conta indisponível, `ERR-0135` repetição no pedido, `ERR-0136` forma de lançamento não informada.

### Transferências, contas fixas e desfazer

| Rota | Resultado |
|---|---|
| `GET /api/v1/extratos/transferencias` | Pares de saída e entrada de mesmo valor, em contas diferentes, com até 3 dias entre si. |
| `POST /api/v1/extratos/transferencias` | Recebe `pares` (`idSaida`, `idEntrada`) e marca os dois como `MOVIMENTACAO`. |
| `DELETE /api/v1/extratos/importacoes/{id}` | Desfaz a importação: remove as linhas, reabre contas liquidadas, exclui o que foi criado. Conta liquidada de novo pelo usuário é preservada; a conta corrente permanece. |

Na classificação, `recorrente: true` cria também a despesa ou receita fixa, com o dia e o valor do lançamento mais recente, sem duplicar o mês já pago. As pendências informam `possuiTransferencia`.

Erros: `ERR-0137` mais de um lançamento no mês para conta fixa, `ERR-0138` par inválido, `ERR-0139` importação não encontrada.
