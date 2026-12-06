@echo off
rem MH4U-Project Zax 0.2.0-beta (Zax, 29-11-2026: "estamos regresando al alpha pero en este caso se llamara beta").
rem Compila el motor de esa linea (Project-ZAX-port\motor, el del alpha 0.4.75) con el NDK r27c, el mismo con que
rem se compilo y se probo el alpha: asi el motor es el mismo salvo lo que se le cambie a proposito.
rem Deja el resultado en build\motor, como COMPILAR-MOTOR-0475.bat (que es quien hace el trabajo).
set "MOTOR_NDK=r27c"
call "%~dp0COMPILAR-MOTOR-0475.bat"
