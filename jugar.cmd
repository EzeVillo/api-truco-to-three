@echo off
rem Juega contra el solver en http://localhost:8123 (necesita solver-output\solver.bin).
cd /d "%~dp0"
if not exist solver-output\juego\clases mkdir solver-output\juego\clases
javac -encoding UTF-8 -proc:none -d solver-output\juego\clases -sourcepath src\main\java;src\test\java src\test\java\com\villo\truco\solver\PlayServer.java || (pause & exit /b 1)
java -Xmx200m -cp solver-output\juego\clases com.villo.truco.solver.PlayServer %*
if errorlevel 1 pause
