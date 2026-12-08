-- =====================================================================================
-- Migração: identificar comprovantes e notas pelo próprio documento, não por data + valor +
-- descrição. Assim dois PIX iguais e legítimos (mesmo valor, mesma pessoa, mesmo dia) entram os
-- dois, e o mesmo comprovante enviado de novo continua sendo recusado.
--   hash_arquivo:  SHA-256 do arquivo enviado (o mesmo arquivo reenviado)
--   identificador: código único do documento (ID da transação do PIX, autenticação do boleto,
--                  chave de acesso da nota). NULL quando não há código legível.
-- Extratos (PDF/CSV) não usam estas colunas: ficam NULL.
-- Só para um banco que JÁ EXISTE. Banco novo: use db/schema.sql, que já inclui isto.
--
-- Rodar uma única vez:  sudo mysql dashboard < db/migracoes/007_identificador_documento.sql
-- =====================================================================================

ALTER TABLE importacoes
    ADD COLUMN hash_arquivo  CHAR(64)     NULL,
    ADD COLUMN identificador VARCHAR(100) NULL,
    ADD INDEX idx_importacoes_usuario_hash (usuario_id, hash_arquivo),
    ADD INDEX idx_importacoes_usuario_identificador (usuario_id, identificador);
