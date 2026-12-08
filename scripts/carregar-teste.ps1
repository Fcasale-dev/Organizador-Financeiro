# Sobe os PDFs FICTÍCIOS dos testes (back-end\finance-api\src\test\resources\extratos) para a API que
# está rodando, pelos mesmos endpoints da tela. Versão Windows do scripts/carregar-teste.sh.
#
# Uso: pelos atalhos da raiz (carregar-teste-conta.bat, ...-cartao.bat, ...-comprovantes.bat, ...-tudo.bat)
#      ou: powershell -ExecutionPolicy Bypass -File scripts\carregar-teste.ps1 tudo
# Outro endereço: defina API_URL antes (set API_URL=http://localhost:8099).
# Login e senha são pedidos na hora e não ficam salvos. Arquivo já enviado é recusado pela API.
param([string]$Tipo = "")

$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

if ($Tipo -notin @("conta", "cartao", "comprovantes", "tudo")) {
    Write-Host "Uso: carregar-teste.ps1 conta|cartao|comprovantes|tudo"; exit 1
}
$api = if ($env:API_URL) { $env:API_URL } else { "http://localhost:8080" }
$raiz = Split-Path -Parent $PSScriptRoot
$pasta = Join-Path $raiz "back-end\finance-api\src\test\resources\extratos"
# curl.exe já vem no Windows 10/11 (o "curl" do PowerShell é outro comando, por isso o .exe).
if (-not (Get-Command curl.exe -ErrorAction SilentlyContinue)) { Write-Host "Precisa do curl.exe (Windows 10 ou mais novo)."; exit 1 }
if (-not (Test-Path $pasta)) { Write-Host "Pasta dos arquivos de teste não encontrada: $pasta"; exit 1 }

$teste = & curl.exe -s -o NUL -w "%{http_code}" --max-time 5 "$api/api/usuarios/login"
if ($teste -eq "000") { Write-Host "A API não respondeu em $api. Suba ela antes (mvnw spring-boot:run)."; exit 1 }

$login = Read-Host "Login (e-mail ou nome)"
$senhaSegura = Read-Host "Senha" -AsSecureString
$ponteiro = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($senhaSegura)
$senha = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ponteiro)
[Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ponteiro)

Write-Host ""
Write-Host "Os arquivos FICTÍCIOS ($Tipo) vão entrar na conta `"$login`" em $api."
Write-Host "Eles se misturam com as transações que já estão nessa conta (dá para apagar depois pelo histórico de uploads)."
$resposta = Read-Host "Continuar? (s/N)"
if ($resposta -notmatch '^[sS]$') { Write-Host "Cancelado."; exit 0 }

$cookies = [IO.Path]::GetTempFileName()
$corpoLogin = [IO.Path]::GetTempFileName()
$saida = [IO.Path]::GetTempFileName()
$cabecalho = "X-Requested-With: XMLHttpRequest"
try {
    # Corpo do login num arquivo temporário (evita problemas de aspas na senha); apagado logo depois.
    $json = @{ email = $login; senha = $senha } | ConvertTo-Json -Compress
    [IO.File]::WriteAllText($corpoLogin, $json, (New-Object System.Text.UTF8Encoding $false))
    $senha = $null; $json = $null
    $codigo = & curl.exe -s -o NUL -w "%{http_code}" -c $cookies -H $cabecalho -H "Content-Type: application/json" --data-binary "@$corpoLogin" "$api/api/usuarios/login"
    Remove-Item $corpoLogin -ErrorAction SilentlyContinue
    if ($codigo -ne "200") { Write-Host "Login recusado (HTTP $codigo). Confira login e senha."; exit 1 }
    Write-Host "Login ok."; Write-Host ""

    $script:enviados = 0; $script:falhas = 0

    function Enviar($arquivo, $endpoint, $origem) {
        Write-Host ("  {0,-55} " -f $arquivo.Name) -NoNewline
        $argumentos = @("-s", "-o", $saida, "-w", "%{http_code}", "-b", $cookies, "-H", $cabecalho,
                        "-F", "file=@$($arquivo.FullName);type=application/pdf")
        if ($origem) { $argumentos += @("--form-string", "origem=$origem") }
        $codigo = & curl.exe @argumentos "$api$endpoint"
        $corpo = [IO.File]::ReadAllText($saida, [Text.Encoding]::UTF8)
        if ($codigo -like "2*") {
            $script:enviados++
            try {
                $dados = $corpo | ConvertFrom-Json
                if ($dados -is [array]) { Write-Host "ok, $($dados.Count) transações novas" }
                else { Write-Host "ok, $($dados.descricao)" }
            } catch { Write-Host "ok" }
        } else {
            $script:falhas++
            Write-Host "não entrou (HTTP $codigo): $corpo"
        }
    }

    if ($Tipo -in @("conta", "tudo")) {
        Write-Host "Extratos de conta:"
        Get-ChildItem $pasta -Filter "extrato-*.pdf" | Sort-Object Name | ForEach-Object { Enviar $_ "/api/transacoes/upload/pdf" "CONTA_BANCARIA" }
        Write-Host ""
    }
    if ($Tipo -in @("cartao", "tudo")) {
        Write-Host "Faturas de cartão:"
        Get-ChildItem $pasta -Filter "fatura-*.pdf" | Sort-Object Name | ForEach-Object { Enviar $_ "/api/transacoes/upload/pdf" "CARTAO_CREDITO" }
        Write-Host ""
    }
    if ($Tipo -in @("comprovantes", "tudo")) {
        Write-Host "Comprovantes:"
        Get-ChildItem $pasta -Filter "comprovante-*.pdf" | Sort-Object Name | ForEach-Object { Enviar $_ "/api/transacoes/upload" $null }
        Write-Host ""
    }

    & curl.exe -s -o NUL -b $cookies -H $cabecalho -X POST "$api/api/usuarios/logout" | Out-Null
    Write-Host "Fim: $($script:enviados) arquivo(s) enviados, $($script:falhas) não entraram."
} finally {
    Remove-Item $cookies, $corpoLogin, $saida -ErrorAction SilentlyContinue
}
