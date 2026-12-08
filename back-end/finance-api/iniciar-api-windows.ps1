# Sobe a API no Windows lendo o .env (no Linux o equivalente é: set -a; source .env; set +a; ./mvnw spring-boot:run).
# Uso: dois cliques no iniciar-api-windows.bat (que chama este script), ou no PowerShell, dentro de
# back-end\finance-api:  powershell -ExecutionPolicy Bypass -File .\iniciar-api-windows.ps1
# Precisa do JDK 21 instalado. Na primeira vez o mvnw.cmd baixa o Maven (precisa de internet).
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

if (-not (Test-Path .env)) {
    Write-Host 'Arquivo .env nao encontrado em back-end\finance-api. Copie o .env.exemplo para .env e preencha.'
    exit 1
}

# Lê cada linha NOME=valor do .env (ignora comentários e linhas vazias) e tira as aspas simples ou
# duplas em volta do valor, do mesmo jeito que o "source" do Linux faz.
Get-Content .env -Encoding UTF8 | ForEach-Object {
    $linha = $_.Trim()
    if ($linha -eq '' -or $linha.StartsWith('#')) { return }
    $igual = $linha.IndexOf('=')
    if ($igual -lt 1) { return }
    $nome = $linha.Substring(0, $igual).Trim()
    $valor = $linha.Substring($igual + 1).Trim()
    if ($valor.Length -ge 2 -and (($valor.StartsWith("'") -and $valor.EndsWith("'")) -or ($valor.StartsWith('"') -and $valor.EndsWith('"')))) {
        $valor = $valor.Substring(1, $valor.Length - 2)
    }
    [Environment]::SetEnvironmentVariable($nome, $valor, 'Process')
}

.\mvnw.cmd spring-boot:run
