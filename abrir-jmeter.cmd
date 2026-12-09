@echo off
setlocal
title Apache JMeter 5.6.3

if not defined JMETER_HOME (
    set "JMETER_HOME=%USERPROFILE%\Downloads\apache-jmeter-5.6.3"
    if exist "%USERPROFILE%\Downloads\apache-jmeter-5.6.3\apache-jmeter-5.6.3\bin\jmeter.bat" (
        set "JMETER_HOME=%USERPROFILE%\Downloads\apache-jmeter-5.6.3\apache-jmeter-5.6.3"
    )
)

if not exist "%JMETER_HOME%\bin\jmeter.bat" (
    echo JMeter nao encontrado em "%JMETER_HOME%".
    echo Defina JMETER_HOME com a pasta que contem bin\jmeter.bat.
    if "%~1"=="" pause
    exit /b 1
)

if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "PATH=%JAVA_HOME%\bin;%PATH%"
where java.exe >nul 2>&1
if errorlevel 1 if exist "%ProgramFiles%\Android\Android Studio\jbr\bin\java.exe" (
    set "PATH=%ProgramFiles%\Android\Android Studio\jbr\bin;%PATH%"
)
where java.exe >nul 2>&1
if errorlevel 1 (
    echo Java nao encontrado. Defina JAVA_HOME ou adicione o Java ao PATH.
    if "%~1"=="" pause
    exit /b 1
)

pushd "%~dp0" || exit /b 1
call "%JMETER_HOME%\bin\jmeter.bat" %*
set "jmeter_result=%ERRORLEVEL%"
popd
exit /b %jmeter_result%
