Write-Host "`n=== 启动前端服务（Vue CLI）===" -ForegroundColor Green
Write-Host "端口: 80 (或环境变量指定的端口)" -ForegroundColor Cyan
Write-Host "后端代理: http://localhost:8001/" -ForegroundColor Cyan
Write-Host "`n正在启动..." -ForegroundColor Yellow

Set-Location $PSScriptRoot
Set-Location ..

npm run dev
