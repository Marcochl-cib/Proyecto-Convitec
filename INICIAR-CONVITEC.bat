@echo off
chcp 65001 >nul
setlocal enabledelayedexpansion
title ConviTEC - Iniciar
cd /d "%~dp0"

echo ==========================================
echo    ConviTEC - Inicio automatico
echo ==========================================
echo.

where mvn >nul 2>nul
if errorlevel 1 (
    echo ERROR: no se encontro Maven ^(mvn^). Instalelo o agreguelo al PATH.
    pause
    exit /b 1
)

echo Preguntas rapidas. Si solo presiona ENTER se usa lo normal.
echo.
set "SEDES=LIB,ALA,SJO,LIM"
set /p "SEDES=Sedes a levantar en ESTA computadora [ENTER = LIB,ALA,SJO,LIM]: "
if "%SEDES%"=="" set "SEDES=LIB,ALA,SJO,LIM"

set "HOST=localhost"
set /p "HOST=Computadora donde corre RabbitMQ [ENTER = esta computadora]: "
if "%HOST%"=="" set "HOST=localhost"

set "OPCIONES_RABBIT="
if /i not "%HOST%"=="localhost" (
    set "USUARIO=convitec"
    set /p "USUARIO=Usuario de RabbitMQ [ENTER = convitec]: "
    if "!USUARIO!"=="" set "USUARIO=convitec"
    set "CLAVE="
    set /p "CLAVE=Clave de RabbitMQ: "
    set "OPCIONES_RABBIT=--rabbit-host !HOST! --usuario !USUARIO! --clave !CLAVE!"
)

set "OPCIONES_SALIDA="
set "SALIDAS="
set /p "SALIDAS=Hora(s) de salida de PRUEBA, formato HH:mm separadas por coma [ENTER = 11:00 y 15:00]: "
if not "%SALIDAS%"=="" set "OPCIONES_SALIDA=--salidas %SALIDAS%"

set "LIMPIAR=N"
set /p "LIMPIAR=Empezar con datos limpios, borrando inventario y pedidos de esas sedes? [S/N, ENTER = N]: "

echo.
if /i "%HOST%"=="localhost" (
    sc query RabbitMQ | findstr /C:"RUNNING" >nul
    if errorlevel 1 (
        echo RabbitMQ no esta corriendo. Intentando iniciarlo...
        net start RabbitMQ >nul 2>nul
        sc query RabbitMQ | findstr /C:"RUNNING" >nul
        if errorlevel 1 (
            echo ERROR: no se pudo iniciar RabbitMQ. Ejecute este archivo como administrador o inicie el servicio a mano.
            pause
            exit /b 1
        )
    )
    echo RabbitMQ listo.
)

set "OCUPADO="
for %%S in (%SEDES:,= %) do (
    set "P=8080"
    if /i "%%S"=="ALA" set "P=8081"
    if /i "%%S"=="LIB" set "P=8082"
    if /i "%%S"=="LIM" set "P=8083"
    netstat -ano | findstr /C:":!P! " | findstr LISTENING >nul
    if not errorlevel 1 (
        echo La sede %%S ya esta corriendo ^(puerto !P! ocupado^).
        set "OCUPADO=1"
    )
)
if defined OCUPADO (
    echo.
    echo Cierre las ventanas negras de ConviTEC que quedaron abiertas y vuelva a ejecutar este archivo.
    pause
    exit /b 1
)

if /i "%LIMPIAR%"=="S" (
    for %%S in (%SEDES:,= %) do (
        if exist "datos\%%S" (
            rmdir /s /q "datos\%%S"
            echo Datos de %%S borrados.
        )
    )
)

echo.
echo Compilando el proyecto ^(solo la primera vez tarda^)...
call mvn -q compile
if errorlevel 1 (
    echo ERROR: no compilo. Revise los mensajes de arriba.
    pause
    exit /b 1
)

echo.
echo Levantando sedes...
set "PAGINAS="
for %%S in (%SEDES:,= %) do (
    set "PUERTO=8080"
    if /i "%%S"=="ALA" set "PUERTO=8081"
    if /i "%%S"=="LIB" set "PUERTO=8082"
    if /i "%%S"=="LIM" set "PUERTO=8083"
    start "ConviTEC sede %%S" cmd /k mvn -q exec:java "-Dexec.args=--sede %%S !OPCIONES_RABBIT! !OPCIONES_SALIDA!"
    set "PAGINAS=!PAGINAS! !PUERTO!"
    timeout /t 3 /nobreak >nul
)

echo.
echo Esperando que las sedes terminen de arrancar...
timeout /t 8 /nobreak >nul

for %%P in (!PAGINAS!) do (
    start "" "http://127.0.0.1:%%P/"
)

echo.
echo ==========================================
echo  Listo. Cada sede tiene su ventana negra
echo  y su pagina en el navegador:
echo    SJO 8080 - ALA 8081 - LIB 8082 - LIM 8083
echo  Para terminar, cierre las ventanas negras.
echo ==========================================
echo.
pause
