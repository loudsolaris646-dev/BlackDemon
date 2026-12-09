# Публикация APK на свой сервис обновлений BlackDemon из Windows PowerShell (без GitHub и gh).
#   $env:BD_RELEASE_URL   = "https://blackdemon.online/<PANEL_PATH>/release-api"
#   $env:BD_RELEASE_TOKEN = "<RELEASE_TOKEN из .env сервера>"
#   .\scripts\publish.ps1 -Apk .\BlackDemon-0.7.120b.apk -Name 0.7.120b -Code 120 -Notes "Что нового"
#   (по умолчанию канал beta; -Channel stable — сразу всем; -Mandatory — обязательное обновление)
param(
  [Parameter(Mandatory = $true)][string]$Apk,
  [Parameter(Mandatory = $true)][string]$Name,
  [Parameter(Mandatory = $true)][int]$Code,
  [string]$Notes = "Улучшения и исправления",
  [ValidateSet("beta", "stable")][string]$Channel = "beta",
  [switch]$Mandatory
)
if (-not $env:BD_RELEASE_URL -or -not $env:BD_RELEASE_TOKEN) { throw "Задай BD_RELEASE_URL и BD_RELEASE_TOKEN" }
# curl.exe есть в Windows 10/11 — он надёжно отправляет большие файлы
& curl.exe -fsS --retry 2 -H "Authorization: Bearer $($env:BD_RELEASE_TOKEN)" `
  -F "file=@$Apk" --form-string "version_name=$Name" --form-string "version_code=$Code" `
  --form-string "changelog=$Notes" --form-string "channel=$Channel" `
  --form-string "mandatory=$(if ($Mandatory) { 'true' } else { 'false' })" `
  "$($env:BD_RELEASE_URL)/app"
if ($LASTEXITCODE -eq 0) { Write-Host "`n✔ $Name ($Code) опубликован в канал $Channel" } else { throw "Публикация не удалась" }
