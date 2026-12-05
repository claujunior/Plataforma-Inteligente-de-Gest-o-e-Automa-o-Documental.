@echo off
setlocal

set "endpoint=http://127.0.0.1:30080/service-alpha/funcionarios"
if not "%~1"=="" set "endpoint=%~1"
set "cadastrados=0"
set "ignorados=0"

where curl.exe >nul 2>&1
if errorlevel 1 (
    echo curl.exe nao encontrado.
    exit /b 1
)

call :cadastrar 99999910173 "Ana Lima (Teste)" 3150.00 +550000000001 funcionario01@example.invalid || exit /b 1
call :cadastrar 99999910254 "Bruno Rocha (Teste)" 4200.00 +550000000002 funcionario02@example.invalid || exit /b 1
call :cadastrar 99999910335 "Carla Mendes (Teste)" 2875.50 "" funcionario03@example.invalid || exit /b 1
call :cadastrar 99999910416 "Diego Alves (Teste)" 5600.00 +550000000004 funcionario04@example.invalid || exit /b 1
call :cadastrar 99999910505 "Elisa Martins (Teste)" 3980.00 "" funcionario05@example.invalid || exit /b 1
call :cadastrar 99999910688 "Felipe Costa (Teste)" 6450.75 +550000000006 funcionario06@example.invalid || exit /b 1
call :cadastrar 99999910769 "Gabriela Ramos (Teste)" 4720.00 +550000000007 funcionario07@example.invalid || exit /b 1
call :cadastrar 99999910840 "Hugo Ribeiro (Teste)" 2550.00 "" "" || exit /b 1
call :cadastrar 99999910920 "Isabela Freitas (Teste)" 7250.00 +550000000009 funcionario09@example.invalid || exit /b 1
call :cadastrar 99999911064 "Jonas Duarte (Teste)" 3480.25 "" funcionario10@example.invalid || exit /b 1

echo Cadastrados: %cadastrados%. Conflitos ignorados: %ignorados%.
exit /b 0

:cadastrar
set "nome=%~2"
set "nome=%nome:(=\u0028%"
set "nome=%nome:)=\u0029%"
set "telefone=null"
if not "%~4"=="" set "telefone=\"%~4\""
set "email=null"
if not "%~5"=="" set "email=\"%~5\""
set "status=000"
for /f "delims=" %%H in ('curl.exe --silent --show-error --max-time 15 --output NUL --write-out "%%{http_code}" --request POST "%endpoint%" --header "Content-Type: application/json" --data-raw "{\"cpf\":\"%~1\",\"nome\":\"%nome%\",\"salario\":%~3,\"numeroTelefone\":%telefone%,\"email\":%email%}"') do set "status=%%H"
if "%status%"=="201" (
    set /a cadastrados+=1 >nul
    exit /b 0
)
if "%status%"=="409" (
    set /a ignorados+=1 >nul
    exit /b 0
)
echo Falha ao cadastrar o CPF %~1 ^(HTTP %status%^).
exit /b 1
