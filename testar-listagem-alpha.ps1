param(
    [ValidateRange(1, 2147483647)]
    [int]$Total = 90
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Net.Http

$endpoint = 'http://127.0.0.1:30080/service-alpha/funcionarios'
$intervaloMs = [Math]::Ceiling(1000.0 / 9)
$handler = [System.Net.Http.HttpClientHandler]::new()
$handler.AllowAutoRedirect = $false
$cliente = [System.Net.Http.HttpClient]::new($handler)
$cliente.Timeout = [TimeSpan]::FromSeconds(5)

$concluidas = 0
$proximoEnvioMs = 0
$cronometro = [System.Diagnostics.Stopwatch]::StartNew()
try {
    while ($concluidas -lt $Total) {
        $esperaMs = $proximoEnvioMs - $cronometro.Elapsed.TotalMilliseconds
        if ($esperaMs -gt 0) {
            Start-Sleep -Milliseconds ([int][Math]::Ceiling($esperaMs))
            continue
        }

        $proximoEnvioMs = $cronometro.Elapsed.TotalMilliseconds + $intervaloMs
        $resposta = $cliente.GetAsync($endpoint).GetAwaiter().GetResult()
        try {
            $status = [int]$resposta.StatusCode
            if ($status -ne 200) {
                throw "HTTP $status na chamada $($concluidas + 1). Teste interrompido."
            }
            $concluidas++
        } finally {
            $resposta.Dispose()
        }
    }
} finally {
    $cronometro.Stop()
    $cliente.Dispose()
    Write-Host ('HTTP 200: {0}/{1} em {2:N2} s' -f $concluidas, $Total, $cronometro.Elapsed.TotalSeconds)
}
