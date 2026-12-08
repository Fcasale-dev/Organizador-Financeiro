-- =====================================================================================
-- Migração: verificação em duas etapas (código do app autenticador, TOTP) e códigos de recuperação.
-- Só para um banco que JÁ EXISTE. Banco novo: use db/schema.sql, que já inclui isto.
--
-- Rodar uma única vez:  sudo mysql dashboard < db/migracoes/011_verificacao_duas_etapas.sql
-- Ninguém fica com a verificação ligada: cada usuário ativa no próprio menu.
-- =====================================================================================

ALTER TABLE usuarios
    ADD COLUMN totp_segredo      VARCHAR(255) NULL,
    ADD COLUMN totp_ativo        BOOLEAN      NOT NULL DEFAULT FALSE,
    ADD COLUMN totp_ultimo_passo BIGINT       NULL;

CREATE TABLE codigos_recuperacao (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    usuario_id  BIGINT      NOT NULL,
    codigo_hash CHAR(64)    NOT NULL,
    usado_em    DATETIME(6) NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_codigos_recuperacao_usuario FOREIGN KEY (usuario_id) REFERENCES usuarios (id)
);
