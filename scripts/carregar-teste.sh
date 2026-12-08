#!/usr/bin/env bash
# Sobe os PDFs FICTÍCIOS dos testes (back-end/finance-api/src/test/resources/extratos) para a API que
# está rodando, pelos mesmos endpoints da tela. Serve para testar o app rápido, sem dados reais.
#
# Uso:  bash scripts/carregar-teste.sh conta|cartao|comprovantes|tudo
#       (ou pelos atalhos da raiz: carregar-teste-conta.sh, carregar-teste-cartao.sh, ...)
# A API precisa estar rodando. Outro endereço: API_URL=http://localhost:8099 bash scripts/carregar-teste.sh tudo
# Login e senha são pedidos na hora e não ficam salvos. Arquivo já enviado antes é recusado pela
# própria API ("já importado"), então rodar duas vezes não duplica nada.
set -u

TIPO="${1:-}"
API="${API_URL:-http://localhost:8080}"
RAIZ="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PASTA="$RAIZ/back-end/finance-api/src/test/resources/extratos"

case "$TIPO" in
    conta|cartao|comprovantes|tudo) ;;
    *) echo "Uso: bash scripts/carregar-teste.sh conta|cartao|comprovantes|tudo"; exit 1 ;;
esac
command -v curl >/dev/null || { echo "Precisa do curl instalado."; exit 1; }
command -v python3 >/dev/null || { echo "Precisa do python3 instalado."; exit 1; }
[ -d "$PASTA" ] || { echo "Pasta dos arquivos de teste não encontrada: $PASTA"; exit 1; }

# A API está no ar?
if ! curl -s -o /dev/null --max-time 5 "$API/api/usuarios/login"; then
    echo "A API não respondeu em $API. Suba ela antes (./mvnw spring-boot:run)."
    exit 1
fi

read -r -p "Login (e-mail ou nome): " LOGIN
read -r -s -p "Senha: " SENHA; echo
echo
echo "Os arquivos FICTÍCIOS ($TIPO) vão entrar na conta \"$LOGIN\" em $API."
echo "Eles se misturam com as transações que já estão nessa conta (dá para apagar depois pelo histórico de uploads)."
read -r -p "Continuar? (s/N) " RESPOSTA
[[ "$RESPOSTA" =~ ^[sS]$ ]] || { echo "Cancelado."; exit 0; }

COOKIES="$(mktemp)"
trap 'rm -f "$COOKIES"' EXIT
CABECALHO="X-Requested-With: XMLHttpRequest"

CORPO="$(LOGIN="$LOGIN" SENHA="$SENHA" python3 -c 'import json,os; print(json.dumps({"email": os.environ["LOGIN"], "senha": os.environ["SENHA"]}))')"
unset SENHA
CODIGO="$(curl -s -o /dev/null -w '%{http_code}' -c "$COOKIES" -H "$CABECALHO" -H 'Content-Type: application/json' \
    --data-binary "$CORPO" "$API/api/usuarios/login")"
unset CORPO
if [ "$CODIGO" != "200" ]; then
    echo "Login recusado (HTTP $CODIGO). Confira login e senha."
    exit 1
fi
echo "Login ok."
echo

ENVIADOS=0
FALHAS=0

# Mostra o resultado de um envio: quantas transações entraram, ou a mensagem de erro da API.
resumir() {
    local codigo="$1" corpo="$2"
    if [[ "$codigo" == 2* ]]; then
        printf '%s' "$corpo" | python3 -c '
import json, sys
try:
    d = json.load(sys.stdin)
except Exception:
    print("ok"); sys.exit()
if isinstance(d, list):
    print(f"ok, {len(d)} transações novas")
else:
    print("ok, " + str(d.get("descricao", "1 transação")))'
    else
        echo "não entrou (HTTP $codigo): $corpo"
    fi
}

# enviar <arquivo> <endpoint> [origem]
enviar() {
    local arquivo="$1" endpoint="$2" origem="${3:-}" resposta codigo corpo
    printf '  %-55s ' "$(basename "$arquivo")"
    if [ -n "$origem" ]; then
        resposta="$(curl -s -w $'\n%{http_code}' -b "$COOKIES" -H "$CABECALHO" \
            -F "file=@$arquivo;type=application/pdf" --form-string "origem=$origem" "$API$endpoint")"
    else
        resposta="$(curl -s -w $'\n%{http_code}' -b "$COOKIES" -H "$CABECALHO" \
            -F "file=@$arquivo;type=application/pdf" "$API$endpoint")"
    fi
    codigo="${resposta##*$'\n'}"
    corpo="${resposta%$'\n'*}"
    resumir "$codigo" "$corpo"
    if [[ "$codigo" == 2* ]]; then ENVIADOS=$((ENVIADOS + 1)); else FALHAS=$((FALHAS + 1)); fi
}

if [ "$TIPO" = conta ] || [ "$TIPO" = tudo ]; then
    echo "Extratos de conta:"
    for f in "$PASTA"/extrato-*.pdf; do enviar "$f" /api/transacoes/upload/pdf CONTA_BANCARIA; done
    echo
fi
if [ "$TIPO" = cartao ] || [ "$TIPO" = tudo ]; then
    echo "Faturas de cartão:"
    for f in "$PASTA"/fatura-*.pdf; do enviar "$f" /api/transacoes/upload/pdf CARTAO_CREDITO; done
    echo
fi
if [ "$TIPO" = comprovantes ] || [ "$TIPO" = tudo ]; then
    echo "Comprovantes:"
    for f in "$PASTA"/comprovante-*.pdf; do enviar "$f" /api/transacoes/upload; done
    echo
fi

curl -s -o /dev/null -b "$COOKIES" -H "$CABECALHO" -X POST "$API/api/usuarios/logout"
echo "Fim: $ENVIADOS arquivo(s) enviados, $FALHAS não entraram."
