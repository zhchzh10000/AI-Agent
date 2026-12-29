@echo off
echo.
echo === 启动前端服务（Vue CLI）===
echo 端口: 80 (或环境变量指定的端口)
echo 后端代理: http://localhost:8001/
echo.
echo 正在启动...

cd /d %~dp0
cd ..

npm run dev

pause
