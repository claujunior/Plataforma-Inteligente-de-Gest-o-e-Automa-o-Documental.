param([string]$DockerExe = 'docker')

$ErrorActionPreference = 'Stop'
$projeto = Split-Path -Parent $PSScriptRoot
$composePrincipal = Join-Path $projeto 'compose.yaml'
$pastaDados = '/var/lib/postgresql/data'

function Invoke-Compose {
    & $DockerExe compose --project-directory $projeto -f $composePrincipal @args
    if ($LASTEXITCODE -ne 0) { throw 'Falha no Docker Compose. Confira a mensagem acima.' }
}

$verificarVolume = "if test -s $pastaDados/PG_VERSION && test -f $pastaDados/standby.signal; then echo replica; elif ls -A $pastaDados | grep -q .; then echo ocupado; else echo vazio; fi"
$estado = Invoke-Compose run --rm --no-deps -T --entrypoint sh postgres-follower -ec $verificarVolume
if ($estado -eq 'ocupado') {
    throw 'O volume do follower tem arquivos, mas nao esta configurado como replica. Os arquivos foram preservados.'
}

if ($estado -eq 'vazio') {
    Write-Host 'Configurando o follower e copiando os dados do lider...'
    $senhaReplica = [Guid]::NewGuid().ToString('N')
    $sql = @'
SET password_encryption = 'scram-sha-256';
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'replicador_compose') THEN
        CREATE ROLE replicador_compose WITH LOGIN REPLICATION;
    END IF;
END;
$$;
ALTER ROLE replicador_compose PASSWORD '__SENHA_REPLICA__';
'@.Replace('__SENHA_REPLICA__', $senhaReplica)
    $sql | & $DockerExe compose --project-directory $projeto -f $composePrincipal exec -T postgres psql -X -q -v ON_ERROR_STOP=1 -U postgres -d distribuidos3
    if ($LASTEXITCODE -ne 0) { throw 'Falha ao configurar o usuario de replicacao.' }

    $regra = 'host replication replicador_compose samenet scram-sha-256'
    $arquivoHba = "$pastaDados/pg_hba.conf"
    Invoke-Compose exec -T -u postgres postgres sh -ec "grep -Fxq '$regra' $arquivoHba || echo '$regra' >> $arquivoHba"
    Invoke-Compose exec -T postgres psql -X -q -v ON_ERROR_STOP=1 -U postgres -d distribuidos3 -c 'SELECT pg_reload_conf();' | Out-Null

    $senhaAnterior = $env:PGPASSWORD
    try {
        $env:PGPASSWORD = $senhaReplica
        $copiarDados = "chown postgres:postgres $pastaDados && chmod 700 $pastaDados && exec gosu postgres pg_basebackup -h postgres -U replicador_compose -D $pastaDados -X stream -R -w"
        Invoke-Compose run --rm --no-deps -T -e PGPASSWORD --entrypoint sh postgres-follower -ec $copiarDados
    } finally {
        $env:PGPASSWORD = $senhaAnterior
    }
} elseif ($estado -ne 'replica') {
    throw 'Nao foi possivel identificar o estado do volume do follower.'
}

Invoke-Compose up -d --no-deps --wait --wait-timeout 100 postgres-follower
Write-Host 'A replica do PostgreSQL esta recebendo as alteracoes do lider.'
