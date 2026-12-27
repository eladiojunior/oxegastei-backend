db.tb_notificacao.createIndex(
  { idUsuario: 1, dataHoraCriacao: -1 },
  { name: "idx_tb_notificacao_usuario_data" }
);

db.tb_notificacao.createIndex(
  { idUsuario: 1, situacao: 1, dataHoraExibicao: 1 },
  { name: "idx_tb_notificacao_usuario_pendente" }
);

db.tb_notificacao.createIndex(
  { "origem.idOrigem": 1, situacao: 1 },
  { name: "idx_tb_notificacao_origem" }
);

db.tb_notificacao.createIndex(
  { dataHoraCriacao: 1 },
  {
    name: "ttl_tb_notificacao_180d",
    expireAfterSeconds: 15552000
  }
);

db.tb_despesa_mensal.createIndex(
  { hasDespesaLiquidada: 1, dataVencimentoDespesa: 1 },
  { name: "idx_tb_despesa_mensal_pendente_vencimento" }
);

db.tb_receita_mensal.createIndex(
  { isReceitaLiquidada: 1, dataRecebimentoReceita: 1 },
  { name: "idx_tb_receita_mensal_pendente_recebimento" }
);

db.tb_resumo_email.createIndex(
  { idUsuario: 1, dataReferencia: -1 },
  { name: "idx_tb_resumo_email_usuario_data" }
);

db.tb_resumo_email.createIndex(
  { dataReferencia: 1 },
  {
    name: "ttl_tb_resumo_email_30d",
    expireAfterSeconds: 2592000
  }
);
