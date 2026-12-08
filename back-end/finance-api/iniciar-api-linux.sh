#!/usr/bin/env bash
# =====================================================================================
# Sobe a API no Ubuntu (equivalente ao iniciar-api-windows.bat): le o .env e roda o mvnw.
# Fica na mesma pasta do iniciar-api-windows.bat.
# Uso: menu de aplicativos -> "Organizador - Iniciar API" (criado pelo instalar-atalhos-ubuntu.sh
#      do pen drive), ou no terminal:  bash iniciar-api-linux.sh
# Antes de subir confere se o usuario do .env entra no MySQL; se nao entrar, acerta com sudo.
# Para parar a API: Ctrl+C no terminal (ou feche a janela).
# =====================================================================================

# Aberto sem terminal (ex.: pelo Arquivos): reabre num terminal para mostrar a API rodando.
if [ ! -t 1 ] && command -v gnome-terminal >/dev/null; then
    exec gnome-terminal -- bash "$0" "$@"
fi

PROJETO="$HOME/Downloads/dashboard-financeiro-main"

# Acha a pasta da API a partir de onde o script esta (pasta da API ou raiz do projeto).
AQUI="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
if [ -f "$AQUI/mvnw" ]; then
    API="$AQUI"
elif [ -f "$AQUI/back-end/finance-api/mvnw" ]; then
    API="$AQUI/back-end/finance-api"
else
    API="$PROJETO/back-end/finance-api"
fi

passo() { printf '\n\033[36m==> %s\033[0m\n' "$1"; }
aviso() { printf '\033[33m   %s\033[0m\n' "$1"; }
fim() {
    echo
    read -r -p "Aperte Enter para fechar..." _
    exit "${1:-0}"
}

if [ ! -d "$API" ]; then
    echo "Nao achei a pasta da API: $API"
    echo "Rode antes o \"Organizador - Trazer para este PC\" (ou: bash sincronizar-linux.sh trazer, no pen drive)."
    fim 1
fi
cd "$API" || fim 1

if [ ! -f .env ]; then echo "Falta o arquivo .env em $API"; fim 1; fi
if [ ! -f mvnw ]; then echo "Falta o mvnw em $API"; fim 1; fi
if ! command -v java >/dev/null; then
    echo "Java nao encontrado. Instale com:  sudo apt install openjdk-21-jdk"
    fim 1
fi

# Projeto vindo do pen drive (Windows/FAT32): tira o \r e devolve a permissao do mvnw.
sed -i 's/\r$//' .env mvnw
chmod +x mvnw

set -a
# shellcheck disable=SC1091
source .env
set +a
DB_NAME="${DB_NAME:-dashboard}"
# O nome do banco entra direto nos comandos SQL abaixo: só letras, números e "_" (nada de aspas ou ;).
if [[ ! $DB_NAME =~ ^[A-Za-z0-9_]+$ ]]; then
    aviso "DB_NAME invalido no .env ('$DB_NAME'): use so letras, numeros e _."
    exit 1
fi

sql_texto() { local s=${1//\\/\\\\}; s=${s//\'/\'\'}; printf '%s' "$s"; }

# Testa o login do usuario do .env no banco (senha num arquivo temporario, fora da linha de comando).
login_ok() {
    local cnf s r=1
    cnf=$(mktemp); chmod 600 "$cnf"
    s=${DB_PASSWORD//\\/\\\\}; s=${s//\"/\\\"}
    printf '[client]\nuser=%s\npassword="%s"\nhost=%s\nport=%s\n' "$DB_USER" "$s" "${DB_HOST:-localhost}" "${DB_PORT:-3306}" > "$cnf"
    # --defaults-file (e nao -extra-file): senao o ~/.my.cnf entra depois e troca o usuario do teste.
    # TCP como a API (JDBC) faz, e nao pelo socket.
    if mysql --defaults-file="$cnf" --protocol=TCP -N -e 'SELECT 1' "$DB_NAME" >/dev/null 2>&1; then r=0; fi
    rm -f "$cnf"
    return $r
}

# O usuario do .env nao entrou: cria o banco (se faltar) e cria/acerta o usuario com a senha do .env.
acertar_banco() {
    local u p r
    aviso "O usuario '$DB_USER' do .env nao entrou no banco '$DB_NAME' (usuario nao existe, senha diferente ou banco nao existe)."
    read -r -p "   Acertar agora com sudo? [S/n] " r
    case "$r" in n | N) return 1 ;; esac
    if ! sudo -v; then aviso 'Sem sudo: nao consegui acertar.'; return 1; fi
    if [ "$(sudo mysql -N -e "SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name='$DB_NAME'")" != 1 ]; then
        echo "   Banco '$DB_NAME' nao existe: criando com db/schema.sql (ja inclui todas as migracoes)."
        sudo mysql < db/schema.sql || return 1
    fi
    u=$(sql_texto "$DB_USER"); p=$(sql_texto "$DB_PASSWORD")
    sudo mysql <<SQL || return 1
CREATE USER IF NOT EXISTS '$u'@'localhost' IDENTIFIED BY '$p';
ALTER USER '$u'@'localhost' IDENTIFIED BY '$p';
GRANT SELECT, INSERT, UPDATE, DELETE ON \`$DB_NAME\`.* TO '$u'@'localhost';
CREATE USER IF NOT EXISTS '$u'@'127.0.0.1' IDENTIFIED BY '$p';
ALTER USER '$u'@'127.0.0.1' IDENTIFIED BY '$p';
GRANT SELECT, INSERT, UPDATE, DELETE ON \`$DB_NAME\`.* TO '$u'@'127.0.0.1';
FLUSH PRIVILEGES;
SQL
    echo "   Usuario '$DB_USER' acertado com a senha do .env."
}

passo 'Banco de dados'
if ! command -v mysql >/dev/null; then
    aviso 'Cliente mysql nao encontrado: nao deu para conferir o banco (sudo apt install mysql-server).'
else
    if ! systemctl is-active --quiet mysql 2>/dev/null; then
        aviso 'O MySQL esta parado. Ligando (pede a senha do sudo)...'
        sudo systemctl start mysql || { echo 'Nao consegui ligar o MySQL.'; fim 1; }
    fi
    if login_ok; then
        echo "   Ok: o usuario '$DB_USER' entra no banco '$DB_NAME'."
    elif acertar_banco && login_ok; then
        echo "   Ok: agora o usuario '$DB_USER' entra no banco '$DB_NAME'."
    else
        aviso 'O banco continua sem aceitar o usuario do .env: a API vai falhar ao conectar.'
        read -r -p "   Subir mesmo assim? [s/N] " r
        case "$r" in s | S) ;; *) fim 1 ;; esac
    fi
fi

passo "Subindo a API em $API"
echo "   Quando aparecer \"Started FinanceApiApplication\", ela esta no ar (porta 8080)."
echo "   Para parar: Ctrl+C"
echo
./mvnw spring-boot:run
fim $?
