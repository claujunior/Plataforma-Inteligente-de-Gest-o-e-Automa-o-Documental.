# Inicie o Vault neste terminal e deixe-o aberto:
#   .\iniciar-vault.ps1 -Endereco 0.0.0.0:8200
# Em outro terminal, cadastre a chave sem grava-la neste arquivo:
#   .\iniciar-vault.ps1 -CadastrarApiKey
# O segundo comando pedira o token do Vault e a nova OPENAI_API_KEY sem exibi-los.

param(
    [string]$Endereco = '127.0.0.1:8200',
    [string]$VaultExe,
    [switch]$CadastrarApiKey
)

$ErrorActionPreference = 'Stop'

function Converter-SecureString {
    param([Security.SecureString]$Valor)

    $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($Valor)
    try {
        [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr)
    } finally {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr)
    }
}

if ($CadastrarApiKey) {
    $baseUrl = "http://$Endereco"
    $tokenSeguro = Read-Host 'Token do Vault' -AsSecureString
    $chaveSegura = Read-Host 'Nova OPENAI_API_KEY' -AsSecureString
    $token = Converter-SecureString $tokenSeguro
    $chave = Converter-SecureString $chaveSegura

    try {
        $payload = @{ data = @{ OPENAI_API_KEY = $chave } } | ConvertTo-Json -Depth 4 -Compress
        Invoke-RestMethod -Method Post `
            -Uri "$baseUrl/v1/secret/data/AIservice" `
            -Headers @{ 'X-Vault-Token' = $token } `
            -ContentType 'application/json' `
            -Body $payload | Out-Null
        Write-Host 'OPENAI_API_KEY gravada no Vault em secret/AIservice.'
    } catch {
        throw 'Nao foi possivel gravar a chave. Confira se o Vault esta ativo, se o token e valido e se o KV v2 esta montado em secret/.'
    } finally {
        $token = $null
        $chave = $null
        $payload = $null
        $tokenSeguro.Dispose()
        $chaveSegura.Dispose()
    }

    return
}

if (-not $VaultExe) {
    $comando = Get-Command vault.exe -CommandType Application -ErrorAction SilentlyContinue
    $VaultExe = if ($comando) {
        $comando.Source
    } else {
        Join-Path $env:USERPROFILE 'Downloads\vault_2.1.1_windows_amd64\vault.exe'
    }
}

if (-not (Test-Path -LiteralPath $VaultExe -PathType Leaf)) {
    throw "vault.exe nao encontrado em '$VaultExe'. Informe o caminho com -VaultExe."
}

& $VaultExe server -dev -dev-no-store-token "-dev-listen-address=$Endereco"
exit $LASTEXITCODE
