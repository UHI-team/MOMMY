# MOMMY 설치 (윈도우). PowerShell 에 아래 한 줄을 붙여 넣는다. 같은 줄을 다시 치면 최신판으로 바뀐다.
#   irm https://raw.githubusercontent.com/UHI-team/MOMMY-play/main/install.ps1 | iex
$ErrorActionPreference = 'Stop'
$repo = 'UHI-team/MOMMY-play'
$url  = "https://github.com/$repo/releases/latest/download/MOMMY-windows-x64.zip"
$dest = Join-Path $env:LOCALAPPDATA 'MOMMY'
$tmp  = Join-Path $env:TEMP ('mommy-' + [guid]::NewGuid())
New-Item -ItemType Directory -Path $tmp | Out-Null

Write-Host 'MOMMY 를 받는 중이에요 (약 160 MB, 1~3분)...'
$ProgressPreference = 'SilentlyContinue'   # 진행 표시를 끄면 훨씬 빨리 받는다
Invoke-WebRequest -Uri $url -OutFile (Join-Path $tmp 'MOMMY.zip') -UseBasicParsing
Get-Process MOMMY -ErrorAction SilentlyContinue | Stop-Process -Force   # 켜져 있으면 끄고 바꾼다
if (Test-Path $dest) { Remove-Item $dest -Recurse -Force }
Expand-Archive -Path (Join-Path $tmp 'MOMMY.zip') -DestinationPath $env:LOCALAPPDATA -Force   # zip 안에 MOMMY\ 폴더
Remove-Item $tmp -Recurse -Force

# 바탕화면·시작 메뉴에 바로 가기
$exe = Join-Path $dest 'MOMMY.exe'
$shell = New-Object -ComObject WScript.Shell
$dirs = @([Environment]::GetFolderPath('Desktop'), (Join-Path $env:APPDATA 'Microsoft\Windows\Start Menu\Programs'))
foreach ($d in $dirs) {
  $lnk = $shell.CreateShortcut((Join-Path $d 'MOMMY.lnk'))
  $lnk.TargetPath = $exe
  $lnk.WorkingDirectory = $dest
  $lnk.IconLocation = $exe
  $lnk.Save()
}
Write-Host ''
Write-Host '설치 끝! 바탕화면의 MOMMY 를 더블클릭하면 켜져요. 지금 바로 켤게요.'
Start-Process $exe
