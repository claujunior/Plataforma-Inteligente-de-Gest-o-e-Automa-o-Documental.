@echo off
setlocal
title Iniciar projeto com Docker Compose
pushd "%~dp0" || exit /b 1
set "servicos_resultado=1"
set "servicos_docker_exe=docker"
where docker >nul 2>&1
if errorlevel 1 (
    if exist "%LOCALAPPDATA%\Programs\DockerDesktop\resources\bin\docker.exe" (
        set "servicos_docker_exe=%LOCALAPPDATA%\Programs\DockerDesktop\resources\bin\docker.exe"
    ) else if exist "%ProgramFiles%\Docker\Docker\resources\bin\docker.exe" (
        set "servicos_docker_exe=%ProgramFiles%\Docker\Docker\resources\bin\docker.exe"
    ) else (
        echo Docker nao encontrado. Instale ou abra o Docker Desktop.
        goto encerrar
    )
)
"%servicos_docker_exe%" info >nul 2>&1
if errorlevel 1 (
    echo Abra o Docker Desktop e aguarde o mecanismo Docker iniciar.
    goto encerrar
)
where curl.exe >nul 2>&1
if errorlevel 1 (
    echo curl.exe nao encontrado. Ele e necessario para conferir a rota do Alpha no Gateway.
    goto encerrar
)

"%servicos_docker_exe%" compose -f compose.yaml config --quiet
if errorlevel 1 goto falha

echo Construindo as imagens Java dos servicos habilitados...
"%servicos_docker_exe%" compose -f compose.yaml build
if errorlevel 1 goto falha

echo Iniciando Config Server, Eureka, PostgreSQL e Redis...
"%servicos_docker_exe%" compose -f compose.yaml up -d --no-build --wait --wait-timeout 600 postgres redis
if errorlevel 1 goto falha

echo Preparando a replica do PostgreSQL...
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0docker\iniciar-replicacao.ps1" -DockerExe "%servicos_docker_exe%"
if errorlevel 1 goto falha

echo Iniciando o projeto com o MCP Server...
"%servicos_docker_exe%" compose -f compose.yaml up -d --no-build --wait --wait-timeout 600
if errorlevel 1 goto falha

set "servicos_gateway_url=http://127.0.0.1:30080/service-alpha"
echo Aguardando o Gateway localizar o Service Alpha no Eureka...
curl.exe --disable --fail --silent --output NUL --connect-timeout 2 --max-time 5 --retry 30 --retry-all-errors --retry-delay 2 --retry-max-time 100 "%servicos_gateway_url%/actuator/health/readiness"
if errorlevel 1 (
    echo O Service Alpha nao respondeu pelo Gateway em %servicos_gateway_url%.
    goto falha
)

set "servicos_ai_habilitado="
for /F "delims=" %%S in ('""%servicos_docker_exe%" compose -f compose.yaml config --services"') do (
    if "%%S"=="ai-service" set "servicos_ai_habilitado=1"
)
if defined servicos_ai_habilitado (
    echo Aguardando o Service Alpha localizar o AIservice no Eureka...
    call :aguardar_aiservice
    if errorlevel 1 (
        echo O AIservice nao respondeu pela rota do Service Alpha em %servicos_gateway_url%.
        goto falha
    )
)

echo.
echo Gateway: %servicos_gateway_url%/teste
echo Eureka: http://127.0.0.1:30761
echo MCP Server: http://127.0.0.1:8081/mcp
echo Prometheus: http://127.0.0.1:30900/targets
echo Grafana: http://127.0.0.1:30300
set "servicos_resultado=0"
goto encerrar

:falha
echo.
echo Falha ao preparar, iniciar ou verificar o projeto.
echo Consulte: docker compose ps -a
echo Consulte: docker compose logs --tail 80

:encerrar
popd
if /i not "%~1"=="--sem-pausa" pause
exit /b %servicos_resultado%

:aguardar_aiservice
rem Um arquivo vazio deve receber o 400 de /documentos no AIservice.
for /L %%A in (1,1,40) do (
    curl.exe --disable --silent --connect-timeout 2 --max-time 5 --form "arquivo=@NUL;filename=readiness.txt;type=text/plain" "%servicos_gateway_url%/aiservice/documentos" | findstr.exe /R /C:"\"status\":400,.*\"path\":\"/documentos\"" >nul
    if not errorlevel 1 exit /b 0
    if not %%A==40 powershell.exe -NoProfile -Command "Start-Sleep -Seconds 2"
)
exit /b 1
