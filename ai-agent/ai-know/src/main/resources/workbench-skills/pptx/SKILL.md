---
name: pptx
description: 生成 PowerPoint 演示文稿（.pptx）。当需要产出汇报、总结、方案等 PPT 文档时使用。基于 python-pptx 编写脚本生成。
produces-files: true
---

# PPT 生成指南（python-pptx）

## 流程约定（必须遵守）

1. 输入数据自行准备：用户上传的文件在当前工作目录的 `uploads/` 子目录下（如有，用 Read 查看，file_path 用绝对路径）；素材不足时在回复中向用户追问，不要编造。把整理好的数据写到当前工作目录的 `data.json`（UTF-8），结构自定，随后脚本从该文件读取；内容很少时也可以直接在生成脚本中组织数据。
2. 用 Write 工具把生成脚本写到当前工作目录（Write 的 file_path 必须是绝对路径，如 <工作目录>/generate.py），如 `generate_pptx.py`。
3. 用 Bash 工具运行脚本：`python generate_pptx.py`。
4. 脚本必须把成品保存到当前工作目录（脚本内用相对路径即可），文件名用英文小写加下划线，如 `quarterly_report.pptx`。
5. 脚本结尾打印一行 `OUTPUT: <文件名>`，便于确认产物。
6. 若运行报错，阅读 stderr 修正脚本后重跑（属于正常迭代）。

## 版式要求（避免后续视觉检查返工）

- 每页文字量适中：标题 ≤ 30 字，正文每点 ≤ 40 字，每页要点 ≤ 6 条。
- 文本框必须设置足够宽高，避免文字溢出；中文使用常见字体（如 "Microsoft YaHei"）。
- 元素不得超出幻灯片画布（默认 16:9，宽 13.333 英寸 × 高 7.5 英寸）。
- 标题与正文保持对齐与统一留白。

## 最小可用骨架

```python
import json
from pptx import Presentation
from pptx.util import Inches, Pt

with open("data.json", encoding="utf-8") as f:
    data = json.load(f)

prs = Presentation()  # 默认 4:3；16:9 用 prs.slide_width = Inches(13.333); prs.slide_height = Inches(7.5)

# 标题页
slide = prs.slides.add_slide(prs.slide_layouts[0])
slide.shapes.title.text = data.get("title", "汇报")
slide.placeholders[1].text = data.get("subtitle", "")

# 内容页
for section in data.get("sections", []):
    slide = prs.slides.add_slide(prs.slide_layouts[1])  # 标题+内容版式
    slide.shapes.title.text = section["heading"]
    body = slide.placeholders[1].text_frame
    body.clear()
    for i, point in enumerate(section.get("points", [])[:6]):
        p = body.paragraphs[0] if i == 0 else body.add_paragraph()
        p.text = point
        p.font.size = Pt(18)

prs.save("output.pptx")
print("OUTPUT: output.pptx")
```

注意：`prs.slide_layouts` 的索引因模板而异，若版式无占位符会抛 IndexError——改用 `slide_layouts[6]`（空白版式）+ `slide.shapes.add_textbox(...)` 手动布局更稳妥。
