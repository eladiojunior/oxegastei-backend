db.tb_email_enviado.createIndex(
  { idUsuario: 1, dataHoraEnvio: -1 },
  { name: "idx_tb_email_enviado_usuario_data" }
);
