#!/bin/bash
# Tesseract OCR 前置安装脚本（Linux Debian/Ubuntu）
# 安装 tesseract-ocr 及中文语言包；若系统无 chi_sim 则尝试下载到系统 tessdata

set -e
TESSDATA_URL="https://github.com/tesseract-ocr/tessdata/raw/main/chi_sim.traineddata"

echo "安装 Tesseract-OCR..."
sudo apt-get update -qq
sudo apt-get install -y tesseract-ocr

# 尝试安装中文包（Debian/Ubuntu 包名）
if apt-cache show tesseract-ocr-chi-sim &>/dev/null; then
    echo "安装中文语言包 tesseract-ocr-chi-sim..."
    sudo apt-get install -y tesseract-ocr-chi-sim
else
    echo "未找到 tesseract-ocr-chi-sim 包，尝试下载 chi_sim.traineddata..."
    TESSDATA=$(tesseract --datapath 2>/dev/null || true)
    if [ -z "$TESSDATA" ]; then
        TESSDATA="/usr/share/tesseract-ocr/4.00/tessdata"
        [ ! -d "$TESSDATA" ] && TESSDATA="/usr/share/tessdata"
    fi
    if [ -d "$TESSDATA" ] && [ ! -f "$TESSDATA/chi_sim.traineddata" ]; then
        sudo wget -q -O "$TESSDATA/chi_sim.traineddata" "$TESSDATA_URL" || true
    fi
fi

echo "验证安装..."
tesseract --version
tesseract --list-langs 2>/dev/null || true
echo "Tesseract 前置完成。若需中文识别，请在 application.yml 中设置 ai.ocr.language: chi_sim+eng"
