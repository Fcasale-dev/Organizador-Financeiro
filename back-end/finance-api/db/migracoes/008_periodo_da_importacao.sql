-- =====================================================================================
-- Migração: guardar o período que cada extrato cobre (data da primeira e da última linha do
-- arquivo, contando também as linhas que não entraram por já existirem).
-- Serve para, ao apagar um upload, avisar quais extratos enviados depois têm datas em comum:
-- as linhas repetidas deles foram puladas e só existiam no upload apagado, então é preciso
-- reenviar esses arquivos para completar.
-- Comprovantes e notas não usam estas colunas: ficam NULL.
-- Só para um banco que JÁ EXISTE. Banco novo: use db/schema.sql, que já inclui isto.
--
-- Rodar uma única vez:  sudo mysql dashboard < db/migracoes/008_periodo_da_importacao.sql
-- =====================================================================================

ALTER TABLE importacoes
    ADD COLUMN periodo_inicio DATE NULL,
    ADD COLUMN periodo_fim    DATE NULL;
