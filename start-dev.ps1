# Convenience script to launch both backend (:8080) and frontend (:5173) for local demo/presentation.
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path

if (-not $env:JAVA_HOME -and (Test-Path "C:\Program Files\Java\jdk-27.0.1.1")) {
    $env:JAVA_HOME = "C:\Program Files\Java\jdk-27.0.1.1"
}

Write-Host "Starting Spring Boot backend on http://localhost:8080 ..." -ForegroundColor Cyan
Start-Process powershell -ArgumentList "-NoExit", "-Command", "Set-Location '$root\backend'; .\mvnw.cmd spring-boot:run"

Write-Host "Starting Vite React frontend on http://localhost:5173 ..." -ForegroundColor Green
Start-Process powershell -ArgumentList "-NoExit", "-Command", "Set-Location '$root\frontend'; npm run dev"
