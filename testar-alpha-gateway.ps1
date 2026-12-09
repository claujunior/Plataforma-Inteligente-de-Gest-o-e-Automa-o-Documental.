param(
    [uri]$Gateway = 'http://127.0.0.1:30080',
    [switch]$SemIA
)

$ErrorActionPreference = 'Stop'
if (-not $Gateway.IsAbsoluteUri -or $Gateway.Scheme -notin @('http', 'https')) {
    throw 'Informe o endereco HTTP ou HTTPS do Gateway em -Gateway.'
}
$curl = (Get-Command curl.exe -CommandType Application).Source
$alpha = $Gateway.AbsoluteUri.TrimEnd('/') + '/service-alpha'
$temporario = Join-Path ([IO.Path]::GetTempPath()) "alpha-gateway-$([guid]::NewGuid().ToString('N'))"
$arquivoResposta = Join-Path $temporario 'resposta'
$arquivoJson = Join-Path $temporario 'requisicao.json'
$arquivoTeste = Join-Path $temporario 'documento-alpha.txt'

function Testar-Rota {
    param(
        [string]$Metodo,
        [string]$Rota,
        [int[]]$Esperado,
        [hashtable]$Json,
        [string]$Arquivo,
        [scriptblock]$Validar,
        [int]$Tentativas = 1
    )

    $curlArgs = @('--disable', '--silent', '--show-error', '--connect-timeout', '5', '--max-time', '40',
        '--request', $Metodo, '--output', $arquivoResposta, '--write-out', '%{http_code}')
    if ($Json) {
        [IO.File]::WriteAllText($arquivoJson, ($Json | ConvertTo-Json -Compress))
        $curlArgs += @('--header', 'Content-Type: application/json', '--data-binary', "@$arquivoJson")
    }
    if ($Arquivo) {
        $curlArgs += @('--form', "arquivo=@$Arquivo;type=text/plain")
    }

    for ($tentativa = 1; $tentativa -le $Tentativas; $tentativa++) {
        $codigo = & $curl @curlArgs "$alpha$Rota"
        if ($LASTEXITCODE -ne 0) {
            throw "$Metodo $Rota falhou no curl (codigo $LASTEXITCODE)."
        }
        $resultado = "HTTP $codigo"
        if ($Esperado -contains [int]$codigo) {
            $corpoValido = $true
            if ($Validar) {
                try {
                    $corpoValido = & $Validar ([IO.File]::ReadAllText($arquivoResposta))
                } catch {
                    $corpoValido = $false
                }
            }
            if ($corpoValido) {
                Write-Host "OK $Metodo $Rota ($resultado)"
                return
            }
            $resultado += ', corpo fora do esperado'
        } elseif ([int]$codigo -notin @(200, 404)) {
            break
        }
        if ($tentativa -lt $Tentativas) { Start-Sleep -Milliseconds 500 }
    }
    throw "$Metodo $Rota retornou $resultado. Esperado: HTTP $($Esperado -join ' ou ')."
}

function Testar-CRUD {
    $cpf = '99999{0:D4}' -f (Get-Random -Maximum 9999)
    for ($digito = 0; $digito -lt 2; $digito++) {
        $soma = 0
        for ($posicao = 0; $posicao -lt $cpf.Length; $posicao++) {
            $soma += [int]$cpf.Substring($posicao, 1) * ($cpf.Length + 1 - $posicao)
        }
        $verificador = (11 - ($soma % 11)) % 11
        if ($verificador -eq 10) { $verificador = 0 }
        $cpf += $verificador
    }

    $id = [guid]::NewGuid().ToString('N')
    $nome = "Teste Gateway $id"
    $nomeAtualizado = "$nome atualizado"
    $rota = "/funcionarios/$cpf"
    $criado = $false
    try {
        Testar-Rota POST /funcionarios 201 -Json @{ cpf = $cpf; nome = $nome; salario = 1234.56 }
        $criado = $true

        # As leituras do Alpha usam o follower e podem chegar antes da replicacao.
        Testar-Rota GET $rota 200 -Tentativas 12 -Validar {
            param($corpo)
            $funcionario = ConvertFrom-Json -InputObject $corpo
            $funcionario.cpf -eq $cpf -and $funcionario.nome -eq $nome
        }
        Testar-Rota PUT $rota 200 -Json @{ nome = $nomeAtualizado; salario = 2345.67 } -Validar {
            param($corpo)
            $funcionario = ConvertFrom-Json -InputObject $corpo
            $funcionario.cpf -eq $cpf -and $funcionario.nome -eq $nomeAtualizado -and $funcionario.salario -eq 2345.67
        }
        Testar-Rota GET $rota 200 -Tentativas 12 -Validar {
            param($corpo)
            (ConvertFrom-Json -InputObject $corpo).nome -eq $nomeAtualizado
        }
        Testar-Rota DELETE $rota 204
        $criado = $false
        Testar-Rota GET $rota 404 -Tentativas 12
    } finally {
        if ($criado) {
            try {
                Testar-Rota DELETE $rota @(204, 404)
            } catch {
                Write-Warning "Falha ao remover o funcionario de teste ($cpf). $($_.Exception.Message)"
            }
        }
    }
}

$cenarios = @(
    { Testar-Rota GET /teste 200 -Validar { param($corpo) -not [string]::IsNullOrWhiteSpace($corpo) } }
    { Testar-Rota GET /funcionarios 200 -Validar { param($corpo) $corpo.TrimStart().StartsWith('[') } }
    { Testar-CRUD }
    { Testar-Rota GET /actuator 200 -Validar { param($corpo) [bool](ConvertFrom-Json -InputObject $corpo)._links.health } }
    { Testar-Rota GET /actuator/health 200 -Validar $validarSaude }
    { Testar-Rota GET /actuator/health/readiness 200 -Validar $validarSaude }
    { Testar-Rota GET /actuator/health/liveness 200 -Validar $validarSaude }
    { Testar-Rota GET /actuator/prometheus 200 -Validar { param($corpo) $corpo -match '(?m)^# (HELP|TYPE) ' } }
    { Testar-Rota POST /actuator/refresh 200 -Validar { param($corpo) $corpo.TrimStart().StartsWith('[') } }
)
$validarSaude = { param($corpo) (ConvertFrom-Json -InputObject $corpo).status -eq 'UP' }
if ($SemIA) {
    Write-Host 'Rotas de IA puladas por -SemIA.'
} else {
    $cenarios += @(
        {
            [IO.File]::WriteAllText($arquivoTeste, 'Este documento ficticio verifica o upload do Service Alpha pelo Gateway.')
            Testar-Rota POST /aiservice/documentos 201 -Arquivo $arquivoTeste -Validar {
                param($corpo)
                (ConvertFrom-Json -InputObject $corpo).chunks -gt 0
            }
        }
        {
            $pergunta = @{ pergunta = 'Responda somente com a palavra OK.' }
            Testar-Rota POST /aiservice/perguntas 200 -Json $pergunta -Validar {
                param($corpo)
                -not [string]::IsNullOrWhiteSpace((ConvertFrom-Json -InputObject $corpo).resposta)
            }
        }
    )
}

Write-Host "Testando $alpha"
[void][IO.Directory]::CreateDirectory($temporario)
$falhas = 0
try {
    foreach ($cenario in $cenarios) {
        try {
            & $cenario
        } catch {
            $falhas++
            Write-Host "FALHA $($_.Exception.Message)"
        }
    }
} finally {
    foreach ($arquivo in @($arquivoResposta, $arquivoJson, $arquivoTeste)) {
        [IO.File]::Delete($arquivo)
    }
    [IO.Directory]::Delete($temporario)
}

if ($falhas -gt 0) {
    Write-Host "$falhas cenario(s) com falha."
    exit 1
}
Write-Host 'Todos os cenarios selecionados passaram.'
exit 0
