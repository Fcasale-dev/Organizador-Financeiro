-- =====================================================================================
-- Migração: ligar o reembolso (estorno, devolução) à compra que ele devolve.
-- Com estorno_de preenchido no reembolso, a compra e o reembolso se anulam: os dois ficam fora
-- dos totais, inclusive quando a compra é de um mês e o reembolso chega no seguinte.
-- Se a compra for apagada (ex.: apagar o upload da fatura), o banco volta estorno_de para NULL
-- e o reembolso passa a contar sozinho, como antes.
-- Só para um banco que JÁ EXISTE. Banco novo: use db/schema.sql, que já inclui isto.
--
-- Rodar uma única vez, nos DOIS PCs (depois da 009):
--   Ubuntu:  sudo mysql dashboard < db/migracoes/010_reembolso_ligado_a_compra.sql
--   Windows: Workbench > File > Open SQL Script > este arquivo > Execute (banco dashboard selecionado)
-- =====================================================================================

ALTER TABLE transacoes
    ADD COLUMN estorno_de BIGINT NULL,
    ADD CONSTRAINT fk_transacoes_estorno FOREIGN KEY (estorno_de) REFERENCES transacoes (id) ON DELETE SET NULL;
