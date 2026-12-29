---
name: docx
description: 生成 Word 文档（.docx）。当需要产出摘要、报告、纪要等文字类文档时使用。基于 python-docx 编写脚本生成。
produces-files: true
---

# Word 生成指南（python-docx）

## 流程约定（必须遵守）

1. 输入数据自行准备：用户上传的文件在当前工作目录的 `uploads/` 子目录下（如有，用 Read 查看，file_path 用绝对路径）；素材不足时在回复中向用户追问，不要编造。把整理好的数据写到当前工作目录的 `data.json`（UTF-8），结构自定；内容很少时也可以直接在生成脚本中组织数据。
2. 用 Write 工具把生成脚本写到当前工作目录（Write 的 file_path 必须是绝对路径，如 <工作目录>/generate.py），如 `generate_docx.py`。
3. 用 Bash 工具运行：`python generate_docx.py`。
4. 成品保存到当前工作目录（Bash 命令的工作目录即任务目录，脚本内用相对路径即可），文件名用英文小写加下划线，如 `summary.docx`。
5. 脚本结尾打印 `OUTPUT: <文件名>`。
6. 报错则阅读 stderr、修正后重跑。

## 版式要求

- 使用标题层级（Heading 1/2/3）组织内容，不要全部用正文。
- 中文字体：正文 "Microsoft YaHei" 或 "SimSun"，通过 `run.font.name` 与 `rPr.rFonts` 的 eastAsia 设置。
- 表格列宽合计不得超过页宽（A4 约 6.3 英寸可用宽度）。
- 段落行距建议 1.5 倍：`paragraph.paragraph_format.line_spacing = 1.5`。

## 最小可用骨架

```python
import json
from docx import Document
from docx.shared import Pt
from docx.oxml.ns import qn

with open("data.json", encoding="utf-8") as f:
    data = json.load(f)

doc = Document()
doc.add_heading(data.get("title", "摘要"), level=0)

for section in data.get("sections", []):
    doc.add_heading(section["heading"], level=1)
    for point in section.get("points", []):
        p = doc.add_paragraph(point, style="List Bullet")
        p.paragraph_format.line_spacing = 1.5

# 中文字体全局设置
style = doc.styles["Normal"]
style.font.name = "Microsoft YaHei"
style.font.size = Pt(11)
style.element.rPr.rFonts.set(qn("w:eastAsia"), "Microsoft YaHei")

doc.save("output.docx")
print("OUTPUT: output.docx")
```
