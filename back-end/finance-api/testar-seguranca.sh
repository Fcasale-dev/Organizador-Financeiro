#!/bin/bash
# Testes de segurança: sobe a API contra um MySQL descartável (Docker), ataca por HTTP e apaga o banco no fim.
# Não usa o .env nem o banco real. Uso: ./testar-seguranca.sh
set -euo pipefail
cd "$(dirname "$0")"

NOME="organizador-seguranca-$$"
SENHA="$(head -c 18 /dev/urandom | base64 | tr -dc 'A-Za-z0-9')"
trap 'docker rm -f "$NOME" >/dev/null 2>&1 || true' EXIT

echo "Subindo MySQL descartável..."
docker run -d --name "$NOME" -e MYSQL_ROOT_PASSWORD="$SENHA" -p 127.0.0.1::3306 mysql:8.4 >/dev/null
PORTA="$(docker port "$NOME" 3306/tcp | head -1 | sed 's/.*://')"

for _ in $(seq 1 60); do
    if docker exec "$NOME" mysqladmin ping -h 127.0.0.1 -uroot -p"$SENHA" --silent >/dev/null 2>&1; then break; fi
    sleep 2
done

echo "Rodando os testes de segurança..."
SEG_DB_HOST=127.0.0.1 SEG_DB_PORT="$PORTA" SEG_DB_USER=root SEG_DB_PASSWORD="$SENHA" \
    ./mvnw -B -q test -Dtestes.grupos=seguranca -Dtestes.excluidos=
echo "Testes de segurança: OK"
