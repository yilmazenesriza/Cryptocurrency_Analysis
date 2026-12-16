# Tek komut: frontend derle + docker compose up
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

Write-Host "==> Frontend build"
Push-Location frontend
if (-not (Test-Path node_modules)) { npm ci }
npm run build
Pop-Location

Write-Host "==> docker compose up --build"
docker compose up --build @args
