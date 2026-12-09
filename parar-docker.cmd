@echo off
setlocal
title Parar projeto Docker Compose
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
echo Parando os servicos do projeto Docker Compose...
"%servicos_docker_exe%" compose -f compose.yaml --profile ai stop
set "servicos_resultado=%errorlevel%"
echo.
if "%servicos_resultado%"=="0" (
    echo Todos os servicos do Compose foram parados. Os volumes foram preservados.
) else (
    echo Falha ao parar o projeto. Confira a mensagem do Docker Compose acima.
)

:encerrar
popd
if /i not "%~1"=="--sem-pausa" pause
exit /b %servicos_resultado%
