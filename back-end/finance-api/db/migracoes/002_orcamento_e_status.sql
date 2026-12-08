-- =====================================================================================
-- Migração: orçamento mensal por usuário + status das transações (Central de Validação).
-- Só para um banco que JÁ EXISTE. Banco novo: use db/schema.sql, que já inclui isto.
--
-- Rodar uma única vez (depois da 001):  mysql -u <usuario> -p dashboard < 002_orcamento_e_status.sql
-- As transações que já existem ficam CONFIRMADAS.
-- =====================================================================================

ALTER TABLE usuarios
    ADD COLUMN orcamento_mensal DECIMAL(10,2) NULL;

ALTER TABLE transacoes
    ADD COLUMN status VARCHAR(10) NOT NULL DEFAULT 'CONFIRMADA';
