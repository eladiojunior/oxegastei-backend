# Persistência MongoDB

## Histórico de autenticação

Cada autenticação concluída é armazenada em `tb_acesso_usuario` com `idUsuario`, `dataHoraAcesso` (BSON Date em UTC), `ipOrigem`, `canal` e `metodoAutenticacao`. O histórico é a fonte de `dataUltimaAutenticacao` nos endpoints de perfil; usuários antigos sem eventos usam `dataUltimoAcessoUsuario` como fallback.

O script `docs/scripts/mongodb_acesso_usuario_index.js` cria o índice `{ idUsuario: 1, dataHoraAcesso: -1 }` para consultar o histórico e um índice TTL de 180 dias em `dataHoraAcesso` (`expireAfterSeconds: 15552000`). O MongoDB remove os documentos expirados em segundo plano; a exclusão pode ocorrer algum tempo depois do prazo. Aplicar o índice numa base com eventos antigos também agenda a remoção dos eventos que já passaram de 180 dias. O campo precisa ser BSON Date, formato usado pelo serviço.

## Aplicar e validar os índices e registros

Conecte o `mongosh` ao banco de desenvolvimento ou produção escolhido e aplique o script:

```powershell
mongosh "<URI-do-banco>" --file docs/scripts/mongodb_acesso_usuario_index.js
```

Dentro do `mongosh`, confirme os nomes e a duração configurada:

```javascript
db.tb_acesso_usuario.getIndexes()
```

O índice `ttl_tb_acesso_usuario_180d` deve mostrar `expireAfterSeconds: 15552000`. Depois de autenticar pela API, consulte os eventos mais recentes de um usuário:

```javascript
db.tb_acesso_usuario.find(
  { idUsuario: "<id-hexadecimal-do-usuario>" },
  { idUsuario: 1, dataHoraAcesso: 1, ipOrigem: 1, canal: 1, metodoAutenticacao: 1 }
).sort({ dataHoraAcesso: -1 }).limit(10)
```

Para verificar a expiração, faça o teste somente em desenvolvimento ou homologação:

```javascript
db.tb_acesso_usuario.insertOne({
  idUsuario: "teste-retencao-180d",
  dataHoraAcesso: new Date(Date.now() - 181 * 24 * 60 * 60 * 1000),
  ipOrigem: "127.0.0.1",
  canal: "WEB",
  metodoAutenticacao: "SENHA"
});

db.tb_acesso_usuario.findOne({ idUsuario: "teste-retencao-180d" });
```

Consulte novamente após o ciclo do monitor TTL: o documento deve desaparecer. A remoção é assíncrona e pode levar mais de um minuto; não use um registro real para esse teste.

A aplicação usa uma coleção por entity, nomeada como a antiga tabela SQL (`tb_usuario_sistema`, `tb_natureza_conta`, `tb_agenda_correntista`, `tb_conta_corrente`, `tb_cartao_credito`, `tb_despesa_fixa`, `tb_despesa_mensal`, `tb_historico_despesa_fixa`, `tb_receita_fixa`, `tb_receita_mensal`, `tb_historico_receita_fixa`) e as coleções de auditoria `tb_email_enviado` e `tb_acesso_usuario`. Os campos dos documentos correspondem aos nomes Java das entities, com `_id` BSON ObjectId. Referências são IDs escalares; MongoDB não aplica integridade referencial automaticamente.

`tb_email_enviado` guarda ID do usuário, destinatário, assunto, data/hora, zona horária, identificador hash e situação do envio. O conteúdo HTML e o texto das mensagens não são armazenados. A consulta do histórico do usuário usa o ID persistente, mantendo os registros associados mesmo após a alteração do e-mail.

O endpoint paginado de comunicações usa o índice `{ idUsuario: 1, dataHoraEnvio: -1 }`, criado pelo script `docs/scripts/mongodb_email_enviado_index.js`.

`tb_preferencia_notificacao` guarda a antecedência (1 a 3 dias) e a hora (9 a 12) dos alertas de despesa e de receita. O `_id` é o próprio ID do usuário. Sem documento, valem os padrões: 1 dia e 9h.

`tb_notificacao` guarda as notificações de qualquer origem, separadas por `categoria` (`VENCIMENTO`; `AVISO_SISTEMA` e `PUBLICIDADE` reservadas para uso futuro). O `_id` é derivado do usuário, da categoria e da chave do evento, o que impede duplicidade. Os horários são locais e acompanham `zonaHoraria`, como em `tb_email_enviado`. O script `docs/scripts/mongodb_notificacao_index.js` cria os índices de consulta, os de lançamentos pendentes por vencimento e a retenção de 180 dias.

`tb_resumo_email` controla o e-mail-resumo diário: situação, tentativas e chaves dos alertas incluídos. O `_id` é derivado do usuário e do dia, e a retenção é de 30 dias, criada pelo mesmo script das notificações.

Novos documentos recebem ObjectId; a API, o JWT e os campos de referência usam sua representação hexadecimal de 24 caracteres. Documentos antigos com IDs numéricos não são compatíveis e não são migrados automaticamente. Valores monetários das entidades usam `BigDecimal`; modelos da API ainda usam `double`.

A instância identificada como standalone não oferece transações entre documentos. Criação de parcelas e histórico podem ser parciais; a aplicação não implementa compensação. Trate consistência antes de usar em produção.

O backend filtra documentos pelo `idUsuario` do JWT, inclusive naturezas. Documentos antigos sem proprietário não aparecem; revise e migre-os explicitamente antes da troca. Novos históricos registram `idUsuario`.

Os nomes de cole??es s?o min?sculos e mant?m o prefixo `tb_`. MongoDB diferencia mai?sculas de min?sculas: cole??es antigas em mai?sculas n?o s?o renomeadas nem acessadas automaticamente.

## Busca de lançamentos

A busca (`POST /api/v1/busca/lancamentos`) exige MongoDB 4.4 ou superior, por causa de `$unionWith`. Aplique os índices de proprietário e data:

```powershell
mongosh "<URI-do-banco>" --file docs/scripts/mongodb_busca_index.js
```

Não há migração. A busca sem acentos usa uma expressão regular gerada a partir do termo (classes de letras acentuadas e marcas combinantes), então vale para registros antigos e novos sem campos normalizados. Essa expressão não usa índice no texto: o índice restringe por usuário e período, e o termo é testado nos documentos restantes.

Os testes da busca iniciam um MongoDB 8.0 temporário (`de.flapdoodle.embed.mongo`, somente teste), porque o servidor em memória dos demais testes não implementa `$unionWith`. A primeira execução baixa o binário e precisa de internet.

## Data efetiva de liquidação

`tb_despesa_mensal` e `tb_receita_mensal` guardam `dataLiquidacao` (BSON Date à meia-noite UTC, representando a data civil), também em cada item de `historicoEstornos`. É gravada na mesma atualização que liquida e removida no estorno. Não há migração: registros antigos têm a data derivada na leitura. Sem `versaoLiquidacao`, o registro é anterior ao estorno e o horário gravado já é o local.

## Extratos

- `tb_importacao_extrato`: um registro por envio que trouxe lançamentos novos.
- `tb_lancamento_extrato`: linhas como o banco informou, com `situacao` (`PENDENTE`, `CONCILIADO`, `MOVIMENTACAO`, `IGNORADO`). O `_id` deriva de usuário, conta, identificador do banco, data, valor e ordem entre linhas iguais, o que impede duplicidade.
- Índices: `docs/scripts/mongodb_extrato_index.js`.
- `tb_regra_classificacao`: última decisão do usuário por contraparte, usada só como sugestão.
