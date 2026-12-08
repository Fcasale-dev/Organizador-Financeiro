-- =====================================================================================
-- Migração: ligar a nota fiscal ao pagamento dela (linha do extrato/fatura ou comprovante).
-- A nota é o detalhe de uma compra que também aparece no extrato ou na fatura. Com pagamento_id
-- preenchido a compra conta uma vez só, pela linha do pagamento, e a nota fica fora dos totais.
-- Se o pagamento for apagado (ex.: apagar o upload do extrato), o banco volta pagamento_id para
-- NULL e a nota passa a contar sozinha.
-- Só para um banco que JÁ EXISTE. Banco novo: use db/schema.sql, que já inclui isto.
--
-- Rodar uma única vez, nos DOIS PCs:
--   Ubuntu:  sudo mysql dashboard < db/migracoes/009_nota_ligada_ao_pagamento.sql
--   Windows: Workbench > File > Open SQL Script > este arquivo > Execute (banco dashboard selecionado)
-- =====================================================================================

ALTER TABLE transacoes
    ADD COLUMN pagamento_id BIGINT NULL,
    ADD CONSTRAINT fk_transacoes_pagamento FOREIGN KEY (pagamento_id) REFERENCES transacoes (id) ON DELETE SET NULL;
