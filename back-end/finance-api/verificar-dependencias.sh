#!/bin/bash
# Procura falhas conhecidas (CVE) nas bibliotecas do .jar com o Trivy (Docker). Uso: ./verificar-dependencias.sh
set -euo pipefail
cd "$(dirname "$0")"
./mvnw -B -q package -DskipTests
mkdir -p "$HOME/.cache/trivy"
# Git Bash (Windows) converteria /alvo e /cache em caminhos do Windows; lá o Docker quer E:/... e não precisa de -u.
if [ -n "${MSYSTEM:-}" ]; then
    export MSYS_NO_PATHCONV=1
    ALVO="$(cygpath -m "$PWD/target")"; CACHE="$(cygpath -m "$HOME/.cache/trivy")"; USUARIO=()
else
    ALVO="$PWD/target"; CACHE="$HOME/.cache/trivy"; USUARIO=(-u "$(id -u):$(id -g)")
fi
docker run --rm "${USUARIO[@]}" -v "$ALVO:/alvo:ro" -v "$CACHE:/cache" aquasec/trivy:0.77.0 \
    rootfs --cache-dir /cache --scanners vuln --severity HIGH,CRITICAL --exit-code 1 --no-progress /alvo/finance-api-0.0.1-SNAPSHOT.jar
echo "Dependências: nenhuma falha grave ou crítica conhecida."
