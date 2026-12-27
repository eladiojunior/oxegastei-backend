// Busca de lançamentos: restringe por proprietário e período nas duas coleções.
db.tb_despesa_mensal.createIndex(
  { idUsuario: 1, dataVencimentoDespesa: -1 },
  { name: "idx_tb_despesa_mensal_usuario_vencimento" }
);

db.tb_receita_mensal.createIndex(
  { idUsuario: 1, dataRecebimentoReceita: -1 },
  { name: "idx_tb_receita_mensal_usuario_recebimento" }
);

db.tb_natureza_conta.createIndex(
  { idUsuario: 1 },
  { name: "idx_tb_natureza_conta_usuario" }
);
