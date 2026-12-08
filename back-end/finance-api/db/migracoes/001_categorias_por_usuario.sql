-- =====================================================================================
-- Migração: categorias passam a pertencer a um usuário (antes eram compartilhadas).
--
-- O que faz:
--   1. Adiciona categorias.usuario_id.
--   2. As categorias que já existem ficam com o PRIMEIRO usuário (menor id).
--   3. Cada um dos outros usuários recebe uma CÓPIA de todas elas (mesmo nome/cor/limite).
--   4. Transações e regras de categorização de cada usuário passam a apontar para a cópia
--      DELE (casando pelo nome da categoria) — nenhuma transação perde a categoria.
--   5. Torna usuario_id obrigatório, cria a chave estrangeira e troca a unicidade do nome
--      (que era global) por "nome único por usuário".
--
-- ANTES DE RODAR: faça backup.   mysqldump -u <usuario> -p dashboard > backup_dashboard.sql
-- Rodar uma única vez:           mysql -u <usuario> -p dashboard < 001_categorias_por_usuario.sql
-- Depois disso, suba a versão nova da API (ela já espera a coluna usuario_id).
-- =====================================================================================

-- 1. Coluna nova (nula por enquanto, para dar tempo de preencher), com o MESMO tipo de usuarios.id
--    (BIGINT, INT, UNSIGNED...) — tipos diferentes impedem a chave estrangeira do passo 5.
SET @tipo_id := (
    SELECT COLUMN_TYPE FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'usuarios' AND COLUMN_NAME = 'id'
);
SET @sql := CONCAT('ALTER TABLE categorias ADD COLUMN usuario_id ', @tipo_id, ' NULL');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 2. Se existir um índice único só em nome_categoria, ele impediria as cópias do passo 3: remove.
SET @indice_nome := (
    SELECT s.INDEX_NAME
    FROM information_schema.STATISTICS s
    WHERE s.TABLE_SCHEMA = DATABASE()
      AND s.TABLE_NAME = 'categorias'
      AND s.NON_UNIQUE = 0
      AND s.INDEX_NAME <> 'PRIMARY'
    GROUP BY s.INDEX_NAME
    HAVING COUNT(*) = 1 AND MAX(s.COLUMN_NAME) = 'nome_categoria'
    LIMIT 1
);
SET @sql := IF(@indice_nome IS NULL, 'SELECT 1', CONCAT('ALTER TABLE categorias DROP INDEX `', @indice_nome, '`'));
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 3. Categorias existentes ficam com o primeiro usuário...
SET @dono := (SELECT MIN(id) FROM usuarios);
UPDATE categorias SET usuario_id = @dono WHERE usuario_id IS NULL;

-- ...e cada outro usuário recebe uma cópia delas
INSERT INTO categorias (nome_categoria, limite_alerta, cor_hex, usuario_id)
SELECT c.nome_categoria, c.limite_alerta, c.cor_hex, u.id
FROM categorias c
CROSS JOIN usuarios u
WHERE c.usuario_id = @dono
  AND u.id <> @dono;

-- 4. Transações que apontam para a categoria de OUTRO usuário passam para a cópia do dono da transação
UPDATE transacoes t
JOIN categorias antiga ON antiga.id = t.categoria_id
JOIN categorias nova   ON nova.usuario_id = t.usuario_id AND nova.nome_categoria = antiga.nome_categoria
SET t.categoria_id = nova.id
WHERE antiga.usuario_id <> t.usuario_id;

-- Mesmo ajuste para as regras de categorização aprendidas
UPDATE regras_categorizacao r
JOIN categorias antiga ON antiga.id = r.categoria_id
JOIN categorias nova   ON nova.usuario_id = r.usuario_id AND nova.nome_categoria = antiga.nome_categoria
SET r.categoria_id = nova.id
WHERE antiga.usuario_id <> r.usuario_id;

-- 5. Restrições finais
SET @sql := CONCAT('ALTER TABLE categorias MODIFY COLUMN usuario_id ', @tipo_id, ' NOT NULL');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

ALTER TABLE categorias
    ADD CONSTRAINT fk_categorias_usuario FOREIGN KEY (usuario_id) REFERENCES usuarios (id),
    ADD CONSTRAINT uk_categorias_usuario_nome UNIQUE (usuario_id, nome_categoria);

-- Conferência: cada usuário deve ter as mesmas categorias, e nenhuma transação/regra
-- pode apontar para categoria de outro usuário (as duas consultas abaixo devem voltar 0).
SELECT COUNT(*) AS transacoes_com_categoria_de_outro_usuario
FROM transacoes t JOIN categorias c ON c.id = t.categoria_id
WHERE c.usuario_id <> t.usuario_id;

SELECT COUNT(*) AS regras_com_categoria_de_outro_usuario
FROM regras_categorizacao r JOIN categorias c ON c.id = r.categoria_id
WHERE c.usuario_id <> r.usuario_id;
