# Prompt para o agente do frontend — importação de extrato (Oxe, Gastei 1.1.0)

Implemente no frontend a importação de extrato bancário OFX. O backend está pronto. Preserve as alterações locais e as telas atuais, não altere o backend e não publique a aplicação.

## Ideia central

O extrato diz o que aconteceu; despesas e receitas mensais dizem o que era esperado. A tela ajuda a cruzar os dois. **Nada é liquidado, classificado ou marcado como transferência sem o usuário confirmar.**

## Convenções

- Base `/api/v1`, JWT no `Authorization: Bearer`, grupo `usuario`.
- Resposta: `{ "data": ..., "mensagens": [{ "tipo", "codigo", "mensagem" }] }`. Em erro 400, mostre `mensagens[0].mensagem`.
- Campos nulos são omitidos do JSON.
- Datas `yyyy-MM-dd`; valores numéricos. O `valor` de um lançamento do extrato é negativo nas saídas.
- Nos envios `multipart/form-data`, não defina o `Content-Type` manualmente.

## Fluxo

1. Enviar o arquivo e mostrar a prévia.
2. Confirmar a importação (cadastrando a conta, se preciso).
3. Revisar **nesta ordem**, para não duplicar lançamentos: transferências → conciliações → pendências.

## 1. Prévia — `POST /extratos/previa`

Multipart com `arquivo` (`.ofx`, até 2 MB). Não grava nada.

`data`: `numeroBanco`, `nomeBanco`, `numeroAgencia?`, `numeroContaCorrente`, `idContaCorrente?`, `dataInicial`, `dataFinal`, `saldoFinal?`, `dataSaldo?`, `quantidadeLancamentos`, `quantidadeNovos`, `quantidadeRepetidos`, `totalEntradas`, `totalSaidas`.

## 2. Importação — `POST /extratos/importacoes`

Multipart com o mesmo `arquivo` e, quando necessário:

- `idContaCorrente`: para escolher uma conta já cadastrada. Ofereça isso quando a prévia não trouxer `idContaCorrente`, pois o usuário pode ter cadastrado o número sem o dígito verificador (`GET /contas-correntes`).
- `nomeTitularConta`: obrigatório para cadastrar conta nova (o arquivo não informa).
- `numeroAgencia`: obrigatório para conta nova quando a prévia não trouxer `numeroAgencia` (caso do Mercado Pago).

`data`: `idImportacao?`, `idContaCorrente`, `quantidadeNovos`, `quantidadeRepetidos` e os dados do período. Sem `idImportacao`, nada era novo: informe isso ao usuário.

`GET /extratos/importacoes` lista o histórico (`idImportacao`, `idContaCorrente`, `dataInicial`, `dataFinal`, `quantidadeNovos`, `quantidadeRepetidos`, `dataHoraImportacao`).

## 3. Transferências — `GET /extratos/transferencias`

`data.pares[]`: `{ saida, entrada, preSelecionado }`; cada lado tem `idLancamento`, `idContaCorrente`, `data`, `valor`, `descricao`.

Confirmar: `POST /extratos/transferencias` com `{ "pares": [{ "idSaida", "idEntrada" }] }`. Marque por padrão só os `preSelecionado`; cada lançamento pode ser escolhido uma vez.

## 4. Conciliações — `GET /extratos/conciliacoes?idContaCorrente=`

`data.itens[]`: `idLancamento`, `idContaCorrente`, `tipo` (`DESPESA`/`RECEITA`), `data`, `valor`, `nome`, `idRegistroPreSelecionado?`, `candidatos[]` com `idRegistro`, `descricao`, `dataPrevista`, `valorPrevisto`, `diferenca`, `confianca` (`FORTE`/`PROVAVEL`), `idFormaLancamento?`.

Confirmar: `POST /extratos/conciliacoes`

```json
{ "itens": [{ "idLancamento": "", "idRegistro": "", "idFormaLancamento": "", "ajustarValor": false }], "lembrar": true }
```

- Marque apenas os itens com `idRegistroPreSelecionado`; permita desmarcar e trocar o candidato.
- Sem `idFormaLancamento` no candidato, peça a forma (`GET /formas-lancamento`, ativas e do mesmo tipo).
- Com `diferenca` diferente de zero em despesa, deixe escolher: "lançar como juros/desconto" (padrão) ou "ajustar o valor da conta" (`ajustarValor: true`, indicado para contas variáveis, como energia).
- Não permita a mesma conta em dois itens.

## 5. Pendências — `GET /extratos/pendencias?idContaCorrente=`

`data`: `quantidadeLancamentos` e `grupos[]` com `nome`, `tipo`, `quantidade`, `valorTotal`, `sugestao?` (`acao`, `idNaturezaConta?`, `idFormaLancamento?`) e `lancamentos[]` (`idLancamento`, `idContaCorrente`, `data`, `valor`, `descricao`, `possuiConciliacao`, `possuiTransferencia`).

Classificar: `POST /extratos/pendencias/classificacao`

```json
{ "idsLancamentos": [""], "acao": "CLASSIFICAR", "idNaturezaConta": "", "idFormaLancamento": "",
  "descricao": "", "recorrente": false, "lembrar": true }
```

- `acao`: `CLASSIFICAR` (cria despesa ou receita já paga), `MOVIMENTACAO` (transferência própria ou aplicação, fora dos totais) ou `IGNORAR`. As duas últimas não pedem natureza nem forma.
- Permita decidir o grupo inteiro ou só alguns lançamentos; 1 a 200 por envio.
- Preencha o formulário com a `sugestao`, sem enviar sozinho.
- Naturezas (`GET /natureza-conta`, `codigoTipoLancamentoConta`) e formas (`codigoLancamentoConta`): 1 para despesa, 2 para receita, somente ativas. Se não houver, leve o usuário a cadastrar.
- `recorrente: true` cria a conta fixa. Só habilite com no máximo um lançamento selecionado por mês.
- Se o lançamento tiver `possuiConciliacao` ou `possuiTransferencia`, avise e ofereça a revisão correspondente antes de classificar.

## 6. Desfazer — `DELETE /extratos/importacoes/{id}`

Peça confirmação explicando que os lançamentos criados serão excluídos e as contas liquidadas voltarão a pendentes. `data`: `quantidadeRemovidos`, `quantidadeReabertos`, `quantidadeExcluidos`, `quantidadePreservados` (liquidados de novo pelo usuário; ficam como estão).

## Erros que pedem tratamento

- `ERR-0131`, `ERR-0134`: os dados mudaram; recarregue a lista.
- `ERR-0027`, `ERR-0029`: falta agência ou titular.
- `ERR-0122` a `ERR-0126`: arquivo grande, inválido, fatura de cartão, várias contas ou outra moeda.
- Uma confirmação em lote pode falhar no meio por causa inesperada: sempre recarregue a lista depois de um erro.

## Experiência

- Use em celular e desktop; os envios serão feitos muitas vezes pelo celular.
- Mostre o progresso da revisão (quantos faltam em cada etapa) e um estado vazio claro quando tudo estiver resolvido.
- Descrições de extrato têm nomes e documentos de terceiros: não as registre em log, analytics ou armazenamento local.

## Testes

Cubra o fluxo com dados fictícios. Não coloque extratos reais no repositório.
