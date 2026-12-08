-- =====================================================================================
-- Migração: registro de uploads (para ver e desfazer o "último upload").
-- Só para um banco que JÁ EXISTE. Banco novo: use db/schema.sql, que já inclui isto.
--
-- Rodar uma única vez (depois da 002):  mysql -u <usuario> -p dashboard < 003_importacoes.sql
-- Transações importadas antes desta migração ficam sem importação (não aparecem no "último upload").
-- =====================================================================================

CREATE TABLE importacoes (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    usuario_id   BIGINT       NOT NULL,
    nome_arquivo VARCHAR(255) NOT NULL,
    tipo         VARCHAR(20)  NOT NULL,
    criada_em    DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_importacoes_usuario_data (usuario_id, criada_em),
    CONSTRAINT fk_importacoes_usuario FOREIGN KEY (usuario_id) REFERENCES usuarios (id)
);

ALTER TABLE transacoes
    ADD COLUMN importacao_id BIGINT NULL,
    ADD CONSTRAINT fk_transacoes_importacao FOREIGN KEY (importacao_id) REFERENCES importacoes (id);
