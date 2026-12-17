@echo off
setlocal EnableExtensions DisableDelayedExpansion
chcp 65001 >nul
pushd "%~dp0" || exit /b 1
set "rc=1"
set "JDK25="
if not exist "gradlew.bat" (
    echo [错误] 请将脚本放在包含 gradlew.bat 的项目根目录。
    goto finish
)
if defined JAVA_HOME call :checkJdk "%JAVA_HOME%"
if defined JDK25 goto ready
call :checkJdk "%USERPROFILE%\.jdks\jbr-25.0.2"
for /d %%D in ("%USERPROFILE%\.jdks\*25*" "%ProgramFiles%\Java\*25*" "%ProgramFiles%\Eclipse Adoptium\*25*") do call :checkJdk "%%~fD"
if not defined JDK25 for %%J in (javac.exe) do if not "%%~$PATH:J"=="" call :checkJdk "%%~dp$PATH:J.."
if not defined JDK25 (
    echo [错误] 未找到 JDK 25。请安装 JDK 25 并将 JAVA_HOME 指向其安装目录。
    goto finish
)
:ready
set "JAVA_HOME=%JDK25%"
set "PATH=%JAVA_HOME%\bin;%PATH%"
echo [Chessboard] JAVA_HOME=%JAVA_HOME%
set "mode=build"
if /i "%~1"=="--check" set "mode=check"
if /i "%~1"=="--compile" set "mode=compileJava"
"%JAVA_HOME%\bin\java.exe" -Dfile.encoding=UTF-8 "tools\IsolatedBuild.java" %mode%
set "rc=%errorlevel%"
:finish
popd
if not "%rc%"=="0" echo [错误] 构建检查或执行失败，退出码 %rc%。
if "%~1"=="" pause
exit /b %rc%

:checkJdk
if defined JDK25 exit /b 0
if not exist "%~1\bin\javac.exe" exit /b 0
if not exist "%~1\bin\java.exe" exit /b 0
"%~1\bin\javac.exe" -version 2>&1 | findstr /r /b /c:"javac 25[.]" /c:"javac 25$" >nul
if not errorlevel 1 set "JDK25=%~f1"
exit /b 0
