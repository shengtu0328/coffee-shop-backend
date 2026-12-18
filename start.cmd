@echo off
setlocal

if defined JAVA_HOME if not exist "%JAVA_HOME%\bin\javac.exe" (
    if exist "C:\Program Files\Java\jdk1.8.0_201\bin\javac.exe" (
        set "JAVA_HOME=C:\Program Files\Java\jdk1.8.0_201"
    )
)

if not defined JAVA_HOME (
    if exist "C:\Program Files\Java\jdk1.8.0_201\bin\javac.exe" (
        set "JAVA_HOME=C:\Program Files\Java\jdk1.8.0_201"
    )
)

if not defined JAVA_HOME (
    echo JAVA_HOME is not set. Install JDK 8 and set JAVA_HOME to a JDK, not a JRE.
    exit /b 1
)

if not exist "%JAVA_HOME%\bin\javac.exe" (
    echo JAVA_HOME must point to a JDK 8 installation that contains bin\javac.exe.
    exit /b 1
)

set "PATH=%JAVA_HOME%\bin;%PATH%"
call "%~dp0mvnw.cmd" spring-boot:run %*
