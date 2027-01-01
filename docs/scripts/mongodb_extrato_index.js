// Consultas por usuário. A duplicidade de lançamentos já é impedida pelo _id.
db.tb_importacao_extrato.createIndex({ idUsuario: 1, dataHoraImportacao: -1 });
db.tb_lancamento_extrato.createIndex({ idUsuario: 1, situacao: 1, data: -1 });
db.tb_lancamento_extrato.createIndex({ idUsuario: 1, idContaCorrente: 1 });
