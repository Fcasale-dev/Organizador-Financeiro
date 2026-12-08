#!/usr/bin/env bash
# Backup do banco do Organizador no Linux (PC do trabalho).
# Gera um arquivo .sql com tudo (estrutura + dados) que pode ser restaurado aqui ou no Windows.
#
# Uso:  ./backup-linux.sh                      -> salva em ~/backups-organizador
#       ./backup-linux.sh /media/usuario/PENDRIVE -> salva direto no pen drive
# Guarda só os 30 backups mais recentes da pasta (os mais antigos são apagados).
# Restaurar: sudo mysql < organizador-AAAA-MM-DD_HHMM.sql   (substitui o banco "dashboard" inteiro)
set -euo pipefail

DESTINO="${1:-$HOME/backups-organizador}"
mkdir -p "$DESTINO"
ARQUIVO="$DESTINO/organizador-$(date +%Y-%m-%d_%H%M).sql"

# --databases inclui o "CREATE DATABASE/USE dashboard" no arquivo, então a restauração recria o banco.
# --single-transaction tira uma foto consistente sem travar o banco enquanto a API está rodando.
sudo mysqldump --single-transaction --routines --default-character-set=utf8mb4 --databases dashboard > "$ARQUIVO"
chmod 600 "$ARQUIVO"   # tem dados financeiros: só o seu usuário lê

# Mantém os 30 mais recentes.
ls -1t "$DESTINO"/organizador-*.sql 2>/dev/null | tail -n +31 | xargs -r rm --

echo "Backup salvo em: $ARQUIVO ($(du -h "$ARQUIVO" | cut -f1))"
