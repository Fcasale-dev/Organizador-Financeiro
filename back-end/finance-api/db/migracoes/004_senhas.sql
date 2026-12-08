-- =====================================================================================
-- Migração: "Esqueceu a senha?" e "Alterar senha".
-- Só para um banco que JÁ EXISTE (como o que você criou com o schema.sql antes desta mudança).
-- Banco novo: use db/schema.sql, que já inclui isto.
--
-- Rodar uma única vez:  sudo mysql dashboard < db/migracoes/004_senhas.sql
-- Depois, todos precisam entrar de novo (os logins abertos deixam de valer).
-- =====================================================================================

ALTER TABLE usuarios
    ADD COLUMN versao_token INT NOT NULL DEFAULT 0;

CREATE TABLE tokens_redefinicao_senha (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    usuario_id BIGINT      NOT NULL,
    token_hash CHAR(64)    NOT NULL,
    expira_em  DATETIME(6) NOT NULL,
    usado_em   DATETIME(6) NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_tokens_redefinicao_hash UNIQUE (token_hash),
    CONSTRAINT fk_tokens_redefinicao_usuario FOREIGN KEY (usuario_id) REFERENCES usuarios (id)
);
