-- =====================================================================================
-- Migração: idioma por usuário ('pt-BR' ou 'en'). Todos começam em português.
-- Só para um banco que JÁ EXISTE. Banco novo: use db/schema.sql, que já inclui isto.
--
-- Rodar uma única vez:  sudo mysql dashboard < db/migracoes/005_idioma.sql
-- Depois, para deixar um usuário em inglês (troque o e-mail):
--   sudo mysql dashboard -e "UPDATE usuarios SET idioma = 'en' WHERE email = 'email@do.usuario'"
-- =====================================================================================

ALTER TABLE usuarios
    ADD COLUMN idioma VARCHAR(5) NOT NULL DEFAULT 'pt-BR';
