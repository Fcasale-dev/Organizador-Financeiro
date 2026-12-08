-- =====================================================================================
-- Migração: gasto lançado offline no app. Cada um leva um código gerado no aparelho; se o envio
-- for repetido (a conexão caiu antes da resposta), o banco não grava de novo.
-- Só para um banco que JÁ EXISTE. Banco novo: use db/schema.sql, que já inclui isto.
--
-- Rodar uma única vez:  sudo mysql dashboard < db/migracoes/012_lancamento_offline.sql
-- =====================================================================================

ALTER TABLE transacoes
    ADD COLUMN id_cliente CHAR(36) NULL,
    ADD CONSTRAINT uk_transacoes_usuario_id_cliente UNIQUE (usuario_id, id_cliente);
