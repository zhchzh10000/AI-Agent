---
name: xlsx
description: 生成 Excel 报表（.xlsx）。当需要产出数据报表、统计表、清单等表格文档时使用。基于 openpyxl 编写脚本生成。
produces-files: true
---

# Excel 生成指南（openpyxl）

## 流程约定（必须遵守）

1. 输入数据自行准备：用户上传的文件在当前工作目录的 `uploads/` 子目录下（如有，用 Read 查看，file_path 用绝对路径）；素材不足时在回复中向用户追问，不要编造。把整理好的数据写到当前工作目录的 `data.json`（UTF-8），结构自定；内容很少时也可以直接在生成脚本中组织数据。
2. 用 Write 工具把生成脚本写到当前工作目录（Write 的 file_path 必须是绝对路径，如 <工作目录>/generate.py），如 `generate_xlsx.py`。
3. 用 Bash 工具运行：`python generate_xlsx.py`。
4. 成品保存到当前工作目录（Bash 命令的工作目录即任务目录，脚本内用相对路径即可），文件名用英文小写加下划线，如 `report.xlsx`。
5. 脚本结尾打印 `OUTPUT: <文件名>`。
6. 报错则阅读 stderr、修正后重跑。

## 版式要求

- 表头加粗、填充浅色背景、居中；数据行对齐方式与内容匹配（数字右对齐、文本左对齐）。
- 按内容设置列宽（`ws.column_dimensions["A"].width = 18`），避免文字截断。
- 冻结首行：`ws.freeze_panes = "A2"`。
- 数字用数值类型写入（不要写成字符串），需要千分位时设置 `cell.number_format`。

## 最小可用骨架

```python
import json
from openpyxl import Workbook
from openpyxl.styles import Font, PatternFill, Alignment

with open("data.json", encoding="utf-8") as f:
    data = json.load(f)

wb = Workbook()
ws = wb.active
ws.title = data.get("sheet_name", "报表")

headers = data.get("headers", [])
ws.append(headers)
for col, _ in enumerate(headers, start=1):
    cell = ws.cell(row=1, column=col)
    cell.font = Font(bold=True)
    cell.fill = PatternFill("solid", fgColor="D9E1F2")
    cell.alignment = Alignment(horizontal="center")
    ws.column_dimensions[cell.column_letter].width = 18

for row in data.get("rows", []):
    ws.append(row)

ws.freeze_panes = "A2"
wb.save("output.xlsx")
print("OUTPUT: output.xlsx")
```
