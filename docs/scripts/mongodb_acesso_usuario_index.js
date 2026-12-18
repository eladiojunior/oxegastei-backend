db.tb_acesso_usuario.createIndex(
  { idUsuario: 1, dataHoraAcesso: -1 },
  { name: "idx_tb_acesso_usuario_data" }
);

db.tb_acesso_usuario.createIndex(
  { dataHoraAcesso: 1 },
  {
    name: "ttl_tb_acesso_usuario_180d",
    expireAfterSeconds: 15552000
  }
);
