@echo off
rem 한 PC에서 서버 1개 + 클라이언트 2개를 띄운다 (윈도우, 시연·통합 테스트용)
rem   scripts\local-demo.bat         사람이 직접 조작
rem   scripts\local-demo.bat auto    자동 진행 (접속부터 엔딩까지 스스로)
rem 윈도우 명령 프롬프트에서 한글 인자가 깨질 수 있어 닉네임은 영어로 둔다.
chcp 65001 > nul
cd /d "%~dp0\.."

call gradlew.bat -q installDist
if errorlevel 1 exit /b 1
set BIN=build\install\mommy-client\bin

set A1=
set A2=
if /i "%1"=="auto" (
  set A1=--auto create --room demo --role MOM --auto-climb --scene-ms 3000
  set A2=--auto join --room demo --role DAD --auto-climb --scene-ms 3500
)

start "MOMMY server" cmd /c "%BIN%\mommy-server.bat --port 30000"
timeout /t 3 > nul
start "MOMMY mom" cmd /c "%BIN%\mommy-client.bat --host 127.0.0.1 --nick mom --pos left %A1%"
timeout /t 1 > nul
start "MOMMY dad" cmd /c "%BIN%\mommy-client.bat --host 127.0.0.1 --nick dad --pos right %A2%"
