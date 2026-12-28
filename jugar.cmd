@echo off
rem Juega contra el solver en http://localhost:8123 (necesita los libros de solver-output).
cd /d "%~dp0"
if not exist solver-output\juego\clases mkdir solver-output\juego\clases
set FUENTES=src\test\java\com\villo\truco\solver
javac -encoding UTF-8 -d solver-output\juego\clases %FUENTES%\Cards.java %FUENTES%\RoundState.java %FUENTES%\PolicyBook.java %FUENTES%\PlayPolicy.java %FUENTES%\PlayTable.java %FUENTES%\PlayServer.java || (pause & exit /b 1)
java -Xmx900m -cp solver-output\juego\clases com.villo.truco.solver.PlayServer %*
if errorlevel 1 pause
