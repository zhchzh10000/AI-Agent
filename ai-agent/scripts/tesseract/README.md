# Tesseract OCR 前置说明

附件图片解析（jpg/png 等）依赖 Tesseract-OCR。请先在本机安装并（可选）下载中文语言包。

## 一键脚本

**Windows（PowerShell）：**
```powershell
cd ai-agent-server/scripts/tesseract
.\setup-windows.ps1
```

**Linux：**
```bash
cd ai-agent-server/scripts/tesseract
chmod +x setup-linux.sh
./setup-linux.sh
```

## 手动安装

- **Windows**：`winget install UB-Mannheim.tesseractocr`，或从 GitHub UB-Mannheim/tesseract 下载安装包。中文包：将 chi_sim.traineddata 放到安装目录的 tessdata 下。
- **Linux**：`sudo apt install tesseract-ocr tesseract-ocr-chi-sim`
- **macOS**：`brew install tesseract tesseract-lang`

## 配置（可选）

在 application.yml 中可设置：
- `ai.ocr.tessdata-path`：tessdata 目录，不填用系统默认。
- `ai.ocr.language`：`eng` 仅英文，`chi_sim+eng` 中文+英文。

安装后执行 `tesseract --list-langs` 可查看已安装语言。
