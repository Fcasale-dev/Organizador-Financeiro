#!/bin/bash
# Confere se banco antigo + db/migracoes/* fica igual a um banco novo criado pelo db/schema.sql.
# Local: sobe um MySQL descartável (Docker). Pipeline: usa o MySQL de MIG_DB_HOST.
# Não usa o .env nem o banco real. Uso: ./testar-migracoes.sh
set -euo pipefail
cd "$(dirname "$0")"

if [ -n "${MIG_DB_HOST:-}" ]; then
    export MYSQL_PWD="$MIG_DB_PASSWORD"
    sql() { mysql -h "$MIG_DB_HOST" -u root --batch --skip-column-names "$@"; }
else
    NOME="organizador-migracoes-$$"
    SENHA="$(head -c 18 /dev/urandom | base64 | tr -dc 'A-Za-z0-9')"
    trap 'docker rm -f "$NOME" >/dev/null 2>&1 || true' EXIT
    echo "Subindo MySQL descartável..."
    docker run -d --name "$NOME" -e MYSQL_ROOT_PASSWORD="$SENHA" mysql:8.4 >/dev/null
    sql() { docker exec -i -e MYSQL_PWD="$SENHA" "$NOME" mysql -h 127.0.0.1 -u root --batch --skip-column-names "$@"; }
fi

for _ in $(seq 1 60); do
    if echo "SELECT 1" | sql >/dev/null 2>&1; then break; fi
    sleep 2
done

estrutura() {
    sql <<SQL
SELECT 'coluna', TABLE_NAME, COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE, IFNULL(COLUMN_DEFAULT, 'NULL'), EXTRA
FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = '$1'
UNION ALL
SELECT 'indice', TABLE_NAME, INDEX_NAME, IF(NON_UNIQUE = 0, 'unico', 'normal'),
       GROUP_CONCAT(COLUMN_NAME ORDER BY SEQ_IN_INDEX), '', ''
FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = '$1'
GROUP BY TABLE_NAME, INDEX_NAME, NON_UNIQUE
UNION ALL
SELECT 'chave', k.TABLE_NAME, k.CONSTRAINT_NAME, k.COLUMN_NAME,
       CONCAT(k.REFERENCED_TABLE_NAME, '.', k.REFERENCED_COLUMN_NAME), r.DELETE_RULE, ''
FROM information_schema.KEY_COLUMN_USAGE k
JOIN information_schema.REFERENTIAL_CONSTRAINTS r
  ON r.CONSTRAINT_SCHEMA = k.CONSTRAINT_SCHEMA AND r.CONSTRAINT_NAME = k.CONSTRAINT_NAME
WHERE k.TABLE_SCHEMA = '$1'
ORDER BY 1, 2, 3;
SQL
}

echo "Criando banco novo com schema.sql..."
sql < db/schema.sql

echo "Criando banco antigo e rodando as migrações..."
echo "CREATE DATABASE migrado CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci" | sql
sql migrado < db/teste/base-antes-da-001.sql
for migracao in db/migracoes/*.sql; do
    echo "  $(basename "$migracao")"
    sql migrado < "$migracao" >/dev/null
done

# comm em vez de diff: a imagem mysql do pipeline não tem diff.
diferenca="$(LC_ALL=C comm -3 <(estrutura dashboard | LC_ALL=C sort) <(estrutura migrado | LC_ALL=C sort))"
if [ -n "$diferenca" ]; then
    echo "ERRO: schema.sql e migrações dão bancos diferentes (sem recuo: só no schema.sql; com recuo: só nas migrações):"
    echo "$diferenca"
    exit 1
fi

ERRADAS="$(echo "SELECT
    (SELECT COUNT(*) FROM transacoes t JOIN categorias c ON c.id = t.categoria_id WHERE c.usuario_id <> t.usuario_id)
  + (SELECT COUNT(*) FROM regras_categorizacao r JOIN categorias c ON c.id = r.categoria_id WHERE c.usuario_id <> r.usuario_id)
  + (SELECT COUNT(*) FROM transacoes WHERE categoria_id IS NULL)
  + (2 - (SELECT COUNT(*) FROM categorias WHERE usuario_id = 2))" | sql migrado)"
if [ "$ERRADAS" != "0" ]; then
    echo "ERRO: as migrações estragaram dados (categorias de um usuário apontando para outro): $ERRADAS"
    exit 1
fi

echo "Migrações: OK (mesma estrutura do schema.sql e dados preservados)"
