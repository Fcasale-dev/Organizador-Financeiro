-- =====================================================================================
-- Migração: orçamento guardado por mês (o Dashboard mostra a barra dos meses passados que
-- tinham orçamento). Só para um banco que JÁ EXISTE. Banco novo: use db/schema.sql, que já inclui isto.
--
-- Não altera nenhuma tabela existente: só cria orcamentos_mensais e copia para ela o orçamento
-- que cada usuário já tinha (usuarios.orcamento_mensal), como orçamento do mês atual.
-- A coluna usuarios.orcamento_mensal deixa de ser usada pela API, mas continua no banco.
--
-- Rodar uma única vez:  mysql dashboard < db/migracoes/006_orcamento_por_mes.sql
-- =====================================================================================

CREATE TABLE orcamentos_mensais (
    id         BIGINT        NOT NULL AUTO_INCREMENT,
    usuario_id BIGINT        NOT NULL,
    mes        CHAR(7)       NOT NULL,
    valor      DECIMAL(10,2) NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_orcamentos_usuario_mes UNIQUE (usuario_id, mes),
    CONSTRAINT fk_orcamentos_usuario FOREIGN KEY (usuario_id) REFERENCES usuarios (id)
);

INSERT INTO orcamentos_mensais (usuario_id, mes, valor)
SELECT id, DATE_FORMAT(CURDATE(), '%Y-%m'), orcamento_mensal
FROM usuarios
WHERE orcamento_mensal IS NOT NULL;
