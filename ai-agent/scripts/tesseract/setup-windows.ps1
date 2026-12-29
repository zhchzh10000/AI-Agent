# Tesseract OCR - Windows 一键安装（含 winget 失败时自动下载安装包静默安装）
# 请用 PowerShell 运行；若需安装到 Program Files 请“以管理员身份运行”
$ErrorActionPreference = "Stop"
$root = "${env:ProgramFiles}\Tesseract-OCR"
$tessdata = "$root\tessdata"
$exe = "$root\tesseract.exe"
$chiSimUrl = "https://github.com/tesseract-ocr/tessdata/raw/main/chi_sim.traineddata"
# 备用安装包（winget 失败时用）：5.4.0 官方安装程序
$installerUrl = "https://digi.bib.uni-mannheim.de/tesseract/tesseract-ocr-w64-setup-5.4.0.20240606.exe"
$installerTemp = "$env:TEMP\tesseract-ocr-setup.exe"

function Test-TesseractInstalled {
    try {
        $v = & tesseract --version 2>&1
        return $LASTEXITCODE -eq 0 -or $v -match "tesseract"
    } catch { return $false }
}

# 已安装则只补语言包
if (Test-Path $exe) {
    Write-Host "已检测到 Tesseract: $root" -ForegroundColor Green
} elseif (Test-TesseractInstalled) {
    Write-Host "Tesseract 已在 PATH 中，跳过安装。" -ForegroundColor Green
    $root = $null
} else {
    Write-Host "正在安装 Tesseract-OCR..." -ForegroundColor Yellow
    $wingetOk = $false
    try {
        $out = winget install UB-Mannheim.tesseractocr --accept-package-agreements --silent 2>&1
        if (Test-Path $exe) { $wingetOk = $true }
    } catch { }

    if (-not $wingetOk -and -not (Test-Path $exe)) {
        Write-Host "winget 安装未成功，改为下载安装包并静默安装..." -ForegroundColor Yellow
        [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
        try {
            Invoke-WebRequest -Uri $installerUrl -OutFile $installerTemp -UseBasicParsing
            Start-Process -FilePath $installerTemp -ArgumentList "/S" -Wait
            Remove-Item $installerTemp -Force -ErrorAction SilentlyContinue
        } catch {
            Write-Host "下载/安装失败: $_" -ForegroundColor Red
            Write-Host "请手动从以下地址下载并安装: https://github.com/UB-Mannheim/tesseract/wiki" -ForegroundColor Yellow
            exit 1
        }
    }

    if (-not (Test-Path $exe)) {
        Write-Host "安装后仍未找到: $exe" -ForegroundColor Red
        Write-Host "请手动安装后重新运行本脚本以下载中文包。" -ForegroundColor Yellow
        exit 1
    }
    Write-Host "Tesseract 安装完成: $root" -ForegroundColor Green
}

# 将 Tesseract 加入当前用户 PATH（当前会话 + 永久）
if ($root -and (Test-Path $exe)) {
    $pathVar = [Environment]::GetEnvironmentVariable("Path", "User")
    if ($pathVar -notlike "*Tesseract-OCR*") {
        [Environment]::SetEnvironmentVariable("Path", "$pathVar;$root", "User")
        $env:Path = "$env:Path;$root"
        Write-Host "已把 Tesseract 加入用户 PATH，新开终端即可使用 tesseract 命令。" -ForegroundColor Cyan
    }
}

# 下载中文语言包到 tessdata
if ($root -and (Test-Path $root)) {
    if (-not (Test-Path $tessdata)) { New-Item -ItemType Directory -Path $tessdata -Force | Out-Null }
    $chi = "$tessdata\chi_sim.traineddata"
    if (-not (Test-Path $chi)) {
        Write-Host "正在下载中文语言包 chi_sim.traineddata ..." -ForegroundColor Yellow
        [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
        try {
            Invoke-WebRequest -Uri $chiSimUrl -OutFile $chi -UseBasicParsing
            Write-Host "chi_sim.traineddata 已保存到: $chi" -ForegroundColor Green
        } catch {
            Write-Host "下载失败: $_" -ForegroundColor Red
            Write-Host "可手动下载 $chiSimUrl 放到 $tessdata" -ForegroundColor Yellow
        }
    } else {
        Write-Host "已存在 chi_sim.traineddata，跳过下载。" -ForegroundColor Green
    }
}

Write-Host ""
Write-Host "验证: 请在新开 PowerShell 中执行:" -ForegroundColor Cyan
Write-Host "  tesseract --version" -ForegroundColor White
Write-Host "  tesseract --list-langs" -ForegroundColor White
Write-Host "若需中文识别，在 application.yml 中设置: ai.ocr.language: chi_sim+eng" -ForegroundColor Cyan
