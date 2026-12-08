#!/bin/bash
# Testes das regras do front (Node em Docker, sem instalar nada). Uso: ./testar-front.sh
set -euo pipefail
cd "$(dirname "$0")/.."
# Git Bash (Windows) converteria /app num caminho do Windows; lá o Docker quer a pasta como E:/... e não precisa de -u.
if [ -n "${MSYSTEM:-}" ]; then
    export MSYS_NO_PATHCONV=1
    PASTA="$(pwd -W)"; USUARIO=()
else
    PASTA="$PWD"; USUARIO=(-u "$(id -u):$(id -g)")
fi
docker run --rm "${USUARIO[@]}" -v "$PASTA:/app:ro" -w /app node:22-alpine node --test 'front/testes/*.test.mjs'
