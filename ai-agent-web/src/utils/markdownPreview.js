/**
 * 流式渲染时：仅将末尾未闭合的 mermaid/flowchart 块替换为占位符。
 * 已闭合（围栏配对）的块保留，让 Vditor 立即解析渲染——这样前面的图一写完就显示，
 * 只有正在输出的最后一张图占位。
 */
export function preprocessIncompleteMermaidForStreaming(md) {
  if (!md || typeof md !== 'string') return md
  const placeholder = '\n\n<div class="mermaid-streaming-placeholder"><span class="mermaid-placeholder-hint">图片绘制中</span></div>\n\n'
  const closedRe = /```(?:mermaid|flowchart)\s*\n[\s\S]*?\n```/gi
  // 把已闭合块切出来保护，剩余 text 片段里若还有 ```mermaid/flowchart 开头即为未闭合块
  const parts = []
  let cursor = 0
  let m
  while ((m = closedRe.exec(md)) !== null) {
    if (m.index > cursor) parts.push(md.slice(cursor, m.index))
    parts.push(m[0])
    cursor = m.index + m[0].length
  }
  if (cursor < md.length) parts.push(md.slice(cursor))
  return parts.map(seg => {
    if (/^```(?:mermaid|flowchart)\s*\n/i.test(seg)) return seg // 已闭合块，原样保留
    // text 片段：替换未闭合的 open（到片段末尾都视为未闭合内容）
    return seg.replace(/```(?:mermaid|flowchart)\s*\n[\s\S]*$/gi, placeholder)
  }).join('')
}

/**
 * 将 Markdown 按 ``` 围栏拆成片段，仅对围栏外文本执行 fn，避免误改代码块内的 #。
 */
export function preprocessOutsideCodeBlocks(md, fn) {
  if (!md || typeof md !== 'string') return md
  if (typeof fn !== 'function') return md
  const re = /(^```[\s\S]*?^```)/gm
  const parts = md.split(re)
  return parts.map((segment, idx) => (idx % 2 === 1 ? segment : fn(segment))).join('')
}

/**
 * 模型常把 GFM 表最后一格与 ATX 标题粘在同一行（如 …）|#### 二、），导致整段无法解析为表格+标题。
 * 仅在「| 与 # 标题之间无空格」时插入空行（真表头「| # 列名」不受影响）。
 */
export function preprocessGluedAtxHeadingAfterTableRow(md) {
  if (!md || typeof md !== 'string') return md
  return preprocessOutsideCodeBlocks(md, (s) =>
    s.replace(/\|(?=(#{1,6})(?:\s|$))/g, '|\n\n'))
}

/**
 * 合同/评审类长文常见结构粘连：标题与中文间无空格、分隔线与标题、表头与分隔行 ||、标题与表格同行等。
 * 在围栏外顺序修复，尽量不误伤代码块；与 preprocessGluedAtxHeadingAfterTableRow 互补。
 */
export function preprocessLlmReportGluedMarkdown(md) {
  if (!md || typeof md !== 'string') return md
  return preprocessOutsideCodeBlocks(md, (s) => {
    // 管道表内常见「…。| 下一列 |」「）| 下一列 |」，下文启发式会误插空行拆断整表；先占位，表级修复由 preprocessGluedGfmTableRows 等后续步骤处理
    const maskedTables = maskGfmPipeTableBlocks(s)
    const maskedCharts = maskChartDataBlocks(maskedTables.masked)
    const maskedVcharts = maskFeishuChartTags(maskedCharts.masked)
    let t = maskedVcharts.masked
    // 标题与 <chart-data> 粘在同一行时先拆开（占位符形态），避免后续标题启发式扫进 JSON
    t = t.replace(/(#{1,6}\s+[^\n]*?)(<chart-data>|<chart(?![\w-])|\uE002CHART_DATA_|\uE004FEISHU_CHART_)/gi, '$1\n\n$2')
    t = t.replace(/--->/g, '---\n\n>')
    t = t.replace(/([*\-_]{3,})\s*(#{1,6}\s)/g, '$1\n\n$2')
    // 正文句末与 GFM 管道表粘在同一行（如「…已生成完毕。| 项目 | 内容 |」）：GFM 要求表前有换行，否则整行当作普通文本
    t = t.replace(
      /([。！？…：；])([ \t]*)(\|(?:[^\n|]+\|){2,}[^\n]*)/g,
      '$1$2\n\n$3'
    )
    // 表数据行末尾与「📥 下载地址」类标题粘在同一行（如「…06:48 |📥 下载地址：」）：拆出后下一表/段落才能解析
    t = t.replace(/\|\s*(📥[^\n]*)$/gm, '|\n\n$1')
    // 句号/右括号后直接接 ATX（模型常写「等级。 ### 3. 小节」「维度） ### 下一节」）
    t = t.replace(/([。！？；…，])\s*(#{1,6}\s)/g, '$1\n\n$2')
    t = t.replace(/([）】])\s*(#{1,6}\s)/g, '$1\n\n$2')
    // 汉字后直接接「# + 空格」的 ATX（如「…5% - …条款#### 2. 验收」）
    t = t.replace(/([\u4e00-\u9fff])(#{1,6}\s)/g, '$1\n\n$2')
    // 「5%####」「100％###」等：百分号/全角％ 与 ATX 黏连
    t = t.replace(/([%％])(#{1,6}\s)/g, '$1\n\n$2')
    // 文段中与 ## 黏连（未换行）时 CommonMark 不认 ATX；与 preprocessLlmMarkdownLayout 首条等价，技能页关 llmLayoutFix 时靠此处补
    t = t.replace(/([^\n#])(#{1,6})(?=[^\s#\n])/g, '$1\n\n$2')
    // 行首 # 后必须有空格，否则 ##标题 不解析
    t = t.replace(/(^|\n)(#{1,6})(?=[^\s#\n])/gm, '$1$2 ')
    t = t.replace(/(#{1,6})([❌⚠️✅])/g, '$1 $2')
    t = t.replace(/([\u4e00-\u9fff\)\）」])(#{2,6})(?=[❌⚠️])/g, '$1\n\n$2')
    t = t.replace(/([\u4e00-\u9fff])(\d+\.\s*(?:\*\*|[【]))/g, '$1\n\n$2')
    // 列表项写成 -**…（- 与 ** 间无空格）时无法解析
    t = t.replace(/(^|\n)(\s*)(-)(\*\*)/gm, '$1$2$3 $4')
    // MySQL / 数据智能体：「`user`：4 条- `assistant`：6 条」应拆成两条列表
    t = t.replace(/(`[^`\n]+`\s*[：:\uFF1A]\s*\d+\s*条)\s*-\s*(`)/g, '$1\n- $2')
    t = t.replace(/([。！？；…])\s*(-)(\*\*)/g, '$1\n$2 $3')
    t = t.replace(/([：:\uFF1A])\s*(-\*\*)/g, '$1\n- **')
    // 例如：-上传一条（「例如：」后紧接列表）
    t = t.replace(/(例如[：:])\s*(-)(?=[\u4e00-\u9fff*])/g, '$1\n$2 ')
    // **粗体结束** 后紧跟下一列表项
    t = t.replace(/(\*\*)\s*(-)(\s*)(?=[\u4e00-\u9fff])/g, (_, a, dash, sp) => `${a}\n${dash}${sp || ' '}`)
    t = t.replace(/\|\s*\|\|(?=\s*:?-{2,})/g, '|\n|')
    t = t.replace(/\|\s*\|\|(?=\s*\*\*[\u4e00-\u9fff])/g, '|\n|')
    t = t.replace(/(\)|\uFF09)(\|)(\s*[\u4e00-\u9fff《【])/g, '$1\n$2$3')
    t = t.replace(/(#{1,6}\s+[^|\n]+)(\|)/g, '$1\n\n$2')
    t = t.replace(/([：:\uFF1A])\s*(-\s)(?=[\u4e00-\u9fff*•·【])/g, '$1\n$2')
    t = t.replace(/([\w\u4e00-\u9fff」\)\]])(>)\s*(-\s)(?=[\u4e00-\u9fff])/g, '$1\n$2 $3')
    // 同一行粘连两个 ATX：## 三、汇总### 下一节标题
    t = t.replace(/(#{1,6}\s+[^#\n]+?)(#{1,6}\s+)/g, '$1\n\n$2')
    // ### 小节#### 后仅换行、无空格（下一行直接以 1. 开头）
    t = t.replace(/(#{1,6}\s+[^#\n]+?)(#{2,6})(?=\s*\n)/g, '$1\n\n$2 ')
    // 表格末格结束后误接引用块 |...|> ⚠️（仅同行；勿用 \s* 以免跨行误伤「表末 |」+ 空行 + 「> 注」）
    t = t.replace(
      /\|[ \t]*>(?=\s*(?:⚠️|🔶|🔴|🟠|✅|❌|\*\*|[\u4e00-\u9fff]))/g,
      '\n\n> '
    )
    // 连续 **** 多为两段 **…** 黏连（如 ✅**通过****判断依据**）
    t = t.replace(/\*\*\*\*(?=(?:[\u4e00-\u9fffA-Za-z0-9（【「*]|\*\*))/g, '**\n\n**')
    // 粗体结束 + 句号 + 连续 >：「…错误**。>>建议」→ 句号后新引用段
    t = t.replace(
      /\*\*([。！？；…])\s*>+(?=\s*[\u4e00-\u9fff⚠️🔶🔴🟠✅❌]|\s*$|\n)/g,
      '**$1\n\n> '
    )
    // ** 后无句号直接接 > / >>：「…重新评审。**>」「…**>>」
    t = t.replace(
      /\*\*>+(?=\n|$|\s|[\u4e00-\u9fff⚠️🔶🔴🟠✅❌]|\*)/g,
      '**\n\n> '
    )
    // 句号后紧跟引用 >（无换行）
    t = t.replace(/([。！？])\s*(>\s*(?:⚠️|🔶|🔴|🟠|\*\*))/g, '$1\n\n$2')
    // 无句号时正文/列表项末字直接接引用：「…约束> ⚠️ **整改要求**」
    t = t.replace(
      /([\u4e00-\u9fff）\)\]」])\s*(>\s*(?:⚠️|🔶|🔴|🟠|✅|❌|\*\*))/g,
      '$1\n\n$2'
    )
    // 句号等后同行紧接 ---（分段线）：避免与正文糊在一行（跳过疑似表格行）
    t = t
      .split('\n')
      .map((line) => {
        if (/^\s*\|/.test(line) && line.includes('|')) return line
        return line.replace(/([。！？…」'".])\s*(-{3,})\s*$/g, '$1\n\n$2')
      })
      .join('\n')
    // 多级无序列表被写进同一行：「…系统- 下一项…」（- 后有空格）
    t = t.replace(/^(\s*)(-\s+)(.+)$/gm, (full, indent, _dash, body) => {
      const splitRe = /(?<=[\u4e00-\u9fff])-\s+(?=[\u4e00-\u9fff《【「*])/g
      if (!splitRe.test(body)) return full
      splitRe.lastIndex = 0
      const parts = body.split(splitRe)
      if (parts.length < 2) return full
      return parts.map((p) => `${indent}- ${p.trim()}`).join('\n')
    })
    // 行首误写 >>：「>>建议」→「> 建议」
    t = t.replace(/(^|\n)>>([\u4e00-\u9fff《【「⚠️🔶🔴🟠✅❌*])/gm, '$1> $2')
    // 引用标记 > 与正文黏连：「>主要问题」→「> 主要问题」
    t = t.replace(/(^|\n)>([\u4e00-\u9fff《【「⚠️🔶🔴🟠✅❌*])/gm, '$1> $2')
    // 模型用 <br> 分段却期望 Markdown 列表/标题：转成真实换行（仅限列表/有序项前）
    t = t.replace(/<br\s*\/?\s*>(?=\s*[-*]\s)/gi, '\n')
    t = t.replace(/<br\s*\/?\s*>(?=\s*\d+\.\s[^\n])/gi, '\n')
    // 标点或闭括号后同行紧跟围栏代码块：「如下：```python」
    t = t.replace(/([。！？；;：:\uFF1A])\s*(```[A-Za-z0-9]*)/g, '$1\n\n$2')
    t = t.replace(/([）】])\s*(```[A-Za-z0-9]*)/g, '$1\n\n$2')
    // 表行行尾 | 后直接接 ATX 标题（技能/SQL 报告常见「|…|## 结论」糊在一行）
    t = t.replace(/(\|[^\n#]*\|)\s*(#{1,6}\s)/g, '$1\n\n$2')
    // 中文后紧跟蛇形命名（库名/表名等）：「结论wanji_iot_up」→ 分段
    t = t.replace(
      /([\u4e00-\u9fff])([a-z][a-z0-9_]*(?:_[a-z0-9][a-z0-9_]*)+)/gi,
      '$1\n\n$2'
    )
    // --- 与前置内容黏连：「摘要：---」「**.md`---」「**…**---」
    t = t.replace(/([：:])\s*(-{3,})(?=\s*\n|$)/g, '$1\n\n$2')
    t = t.replace(/(\*\*)\s*(-{3,})(?=\s*\n|$)/g, '$1\n\n$2')
    t = t.replace(/(`)\s*(-{3,})(?=\s*\n|$)/g, '$1\n\n$2')
    // ATX 标题与后文 **粗体** 同行黏连：「## 转换完成**源文件**」
    t = t.replace(/(^#{1,6}\s[^\n*]+?)(\*\*[\u4e00-\u9fff【「/])/gm, '$1\n\n$2')
    // 粗体结束后误接列表：「**OBU**-2024年」→ 换行列表。
    // 勿误伤「为 **-46.57万元**」：相邻两段 **…** 时，前一段的闭 ** 与后一段的开 ** 会被
    // `[^*\n]+` 拼成伪粗体「**…为 **」，再把负数的「-」当成列表符拆断，导致页面 Markdown 错乱。
    t = t.replace(/(\*\*[^*\n]+\*\*)-([\u4e00-\u9fff0-9])/g, (full, bold, next, offset, str) => {
      const afterBold = str.slice(offset + bold.length)
      // 加粗负数：`**-12.3…**`（- 后是数字且其后仍有闭 **）
      if (/^-\d+(?:[.,]\d+)?[^\n*]*\*\*/.test(afterBold)) {
        return full
      }
      return `${bold}\n\n- ${next}`
    })
    // 引用块末黏连分隔线：「> **单位**：万元---」
    t = t.replace(/(>[^\n]*?[\u4e00-\u9fff0-9％%])(-{3,})/g, '$1\n\n$2')
    // 表末格后直接接引用：「|20.5%|>ETC事业部」
    t = t.replace(/(\|[^|\n]+\|)(>)(?=\S*[\u4e00-\u9fff⚠️🔶🔴🟠✅❌])/g, '$1\n\n$2 ')
    // 无序列表「- `↵↵## …」类：反引号误包标题（多行）
    t = t.replace(/^(\s*-\s+)`\s*\n+\s*(#{1,6}\s[^\n`]*?)\s*`/gm, '$1$2')
    // 无序列表同行「- `## …``」反引号包裹标题
    t = t.replace(/^(\s*-\s+)`(#{1,6}\s[^`\n]*)`+/gm, '$1$2')
    // 「：- `↵## …`」冒号后误接列表 + 反引号标题
    t = t.replace(/([：:])\s*-\s+`\s*\n+\s*(#{1,6}\s[^\n`]*?)\s*`/g, '$1\n\n- $2')
    // 孤立反引号 + 空行 + ATX（非围栏）
    t = t.replace(/`+\s*\n+(#{1,6}\s)/g, '\n\n$1')
    // ATX 与「章节号」被空行撕开：「##↵↵1↵↵1.质量保证」或「##↵↵1. 合同」
    t = t.replace(/(#{1,6})\s*\n+\s*\d+\s*\n+\s*(\d+\.\s*[^\n#]+)/g, '$1 $2')
    t = t.replace(/(#{1,6})\s*\n+\s*(\d+\.\s*[^\n#]+)/g, '$1 $2')
    t = unmaskFeishuChartTags(t, maskedVcharts.blocks)
    t = unmaskChartDataBlocks(t, maskedCharts.blocks)
    return unmaskGfmPipeTableBlocks(t, maskedTables.blocks)
  })
}

/**
 * 管道表（以 | 起行且含多列）在「布局启发式」中易被误改（如单元格内「题1.**」触发中文+序号补行）。
 * 先整体占位，跑完再还原；代码块外由 preprocessOutsideCodeBlocks 已隔离围栏。
 */
const GFM_PIPE_TABLE_GUARD_PRE = '\uE000GFM_TABLE_'
const GFM_PIPE_TABLE_GUARD_SUF = '_END\uE001'

function maskGfmPipeTableBlocks(s) {
  const lines = s.split('\n')
  const blocks = []
  const out = []
  let i = 0
  while (i < lines.length) {
    const raw = lines[i]
    const tr = raw.trim()
    if (tr.startsWith('|') && /^\|.+\|/.test(tr)) {
      const start = i
      while (i < lines.length) {
        const L = lines[i].trim()
        if (L.startsWith('|') && L.includes('|', 1)) {
          i++
        } else {
          break
        }
      }
      const idx = blocks.length
      blocks.push(lines.slice(start, i).join('\n'))
      out.push(`${GFM_PIPE_TABLE_GUARD_PRE}${idx}${GFM_PIPE_TABLE_GUARD_SUF}`)
      continue
    }
    out.push(lines[i])
    i++
  }
  return { masked: out.join('\n'), blocks }
}

function unmaskGfmPipeTableBlocks(text, blocks) {
  let t = text
  for (let i = 0; i < blocks.length; i++) {
    const ph = `${GFM_PIPE_TABLE_GUARD_PRE}${i}${GFM_PIPE_TABLE_GUARD_SUF}`
    t = t.split(ph).join(blocks[i])
  }
  return t
}

/** 保护 <chart-data>…</chart-data>，避免布局启发式把 JSON 里的「中文-中文」拆成列表 */
const CHART_DATA_GUARD_PRE = '\uE002CHART_DATA_'
const CHART_DATA_GUARD_SUF = '_END\uE003'

function maskChartDataBlocks (s) {
  if (!s || typeof s !== 'string' || !/<chart-data>/i.test(s)) {
    return { masked: s, blocks: [] }
  }
  const blocks = []
  const masked = s.replace(/<chart-data>\s*[\s\S]*?\s*<\/chart-data>/gi, (match) => {
    const idx = blocks.length
    blocks.push(match)
    return `${CHART_DATA_GUARD_PRE}${idx}${CHART_DATA_GUARD_SUF}`
  })
  return { masked, blocks }
}

function unmaskChartDataBlocks (text, blocks) {
  let t = text
  for (let i = 0; i < blocks.length; i++) {
    const ph = `${CHART_DATA_GUARD_PRE}${i}${CHART_DATA_GUARD_SUF}`
    t = t.split(ph).join(blocks[i])
  }
  return t
}

/** 保护飞书 Aily `<chart chartSpec={...} />`，避免布局启发式拆坏 VChart JSON */
const FEISHU_CHART_GUARD_PRE = '\uE004FEISHU_CHART_'
const FEISHU_CHART_GUARD_SUF = '_END\uE005'

function maskFeishuChartTags (s) {
  if (!s || typeof s !== 'string' || !/<chart(?![\w-])/i.test(s)) {
    return { masked: s, blocks: [] }
  }
  const blocks = []
  let masked = ''
  let last = 0
  const re = /<chart(?![\w-])/gi
  let m
  while ((m = re.exec(s)) !== null) {
    const parsed = parseFeishuChartTagAt(s, m.index)
    if (!parsed) continue
    masked += s.slice(last, m.index)
    const idx = blocks.length
    blocks.push(s.slice(m.index, parsed.end))
    masked += `${FEISHU_CHART_GUARD_PRE}${idx}${FEISHU_CHART_GUARD_SUF}`
    last = parsed.end
    re.lastIndex = parsed.end
  }
  masked += s.slice(last)
  return { masked, blocks }
}

function unmaskFeishuChartTags (text, blocks) {
  let t = text
  for (let i = 0; i < blocks.length; i++) {
    const ph = `${FEISHU_CHART_GUARD_PRE}${i}${FEISHU_CHART_GUARD_SUF}`
    t = t.split(ph).join(blocks[i])
  }
  return t
}

/**
 * 修正大模型常见 Markdown 排版，使 CommonMark/Vditor 能解析。
 */
export function preprocessLlmMarkdownLayout(md) {
  if (!md || typeof md !== 'string') return md
  return preprocessOutsideCodeBlocks(md, (s) => {
    const maskedTables = maskGfmPipeTableBlocks(s)
    const maskedCharts = maskChartDataBlocks(maskedTables.masked)
    const maskedVcharts = maskFeishuChartTags(maskedCharts.masked)
    let t = maskedVcharts.masked
    t = t.replace(/([^\n#])(#{1,6})(?=[^\s#\n])/g, '$1\n\n$2')
    t = t.replace(/(^|\n)(#{1,6})(?=[^\s#\n])/gm, '$1$2 ')
    t = t.replace(/(?<=[\u4e00-\u9fff\):：;；\]」）])(-\s*\*\*)/g, '\n\n$1')
    t = t.replace(/(^#{1,6}\s+使用方法)(要使用|你可以|请)/gm, '$1\n\n$2')
    t = t.replace(/(^#{1,6}\s+[^\n<]+?)(-\s*\*\*)/gm, '$1\n\n$2')
    // 勿跨越 HTML/<chart-data>：否则标题同行粘连的 chart JSON 会被「中文-中文」拆成列表
    t = t.replace(/(^#{1,6}\s+[^\n<]+?)-([\u4e00-\u9fff][^\n]*)$/gm, '$1\n\n- $2')
    // 仅当 ATX 标题正文（中文/字母等）后黏连「1. 」类有序项时才拆行；勿误伤「#### 12.2 小节」类章节号
    t = t.replace(/(^#{1,6}\s+[^\n<]*?[\u4e00-\u9fffA-Za-z\)\]」）])(\d+\.)/gm, '$1\n\n$2')
    t = t.replace(/([。！？；」「」)\]\>])([^\S\n]*)?(\d+\.)/g, '$1$2\n\n$3')
    t = t.replace(/([：:])([^\S\n]*)(\d+\.\s)/g, '$1$2\n\n$3')
    t = t.replace(/([\u4e00-\u9fff\)`」\)）])(\d+\.\s*\*\*)/g, '$1\n\n$2')
    t = t.replace(/([\u4e00-\u9fff])(\d+\.\*\*)/g, '$1\n\n$2')
    t = t.replace(/([\u4e00-\u9fff])(\d+\.(?!\d))(?=\*\*|[\u4e00-\u9fff])/g, '$1\n\n$2')
    t = t.replace(
      /^(- +)([^\n]+)$/gm,
      (full, prefix, body) => {
        const parts = body.split(/(?<=[\u4e00-\u9fff\)\]」）])-(?=[\u4e00-\u9fff])/g)
        if (parts.length < 2) return full
        return parts.map((p) => `${prefix.trimEnd()} ${p.trim()}`).join('\n')
      }
    )
    t = t.replace(/([\u4e00-\u9fff]{2,})(如果你想|如果你需要|如需使用)/g, '$1\n\n$2')
    t = t.replace(/(^|\n)(\s*-\s*)([`'"A-Za-z_\u4e00-\u9fff])/gm, (_, a, dash, nx) =>
      (/\s$/.test(dash) ? a + dash + nx : a + dash + ' ' + nx))
    t = t.replace(/(技能结构)(技能包含)/g, '$1\n\n$2')
    t = t.replace(/(使用方式)(当[\u4e00-\u9fff])/g, '$1\n\n$2')
    // #### 标题后换行接着「1. 小节」未写在同一行
    t = t.replace(/(^|\n)(#{4,6})\s*\n+(\d+\.\s*)/g, '$1$2 $3')
    t = unmaskFeishuChartTags(t, maskedVcharts.blocks)
    t = unmaskChartDataBlocks(t, maskedCharts.blocks)
    t = unmaskGfmPipeTableBlocks(t, maskedTables.blocks)
    return t
  })
}

export function extractMermaidCodeBlocks(md) {
    if (!md || typeof md !== 'string') return []
    const blocks = []
    const re = /```(mermaid|flowchart)\n([\s\S]*?)```/gi
    let m
    while ((m = re.exec(md)) !== null) {
        blocks.push(m[2].trim())
    }
    return blocks
}

/** 从 pre/code 的 class 中解析围栏语言（Vditor/hljs 可能把 language-* 挂在 pre 上） */
export function getMarkdownCodeBlockLang(pre, code) {
    const hay = `${(code && code.className) || ''} ${(pre && pre.className) || ''}`
    const m = hay.match(/(?:^|\s)language-([\w-]+)(?:\s|$)/i)
    return m ? m[1].toLowerCase() : ''
}

/** 是否像 ECharts option（含 series.type） */
export function isLikelyEchartsOption(opt) {
    if (!opt || typeof opt !== 'object' || Array.isArray(opt)) return false
    if (!Array.isArray(opt.series) || opt.series.length === 0) return false
    return opt.series.some((s) => s && typeof s === 'object' && s.type)
}

/** 提取 ```echarts / ```json（内容为 option）围栏内的 JSON 文本 */
export function extractEchartsCodeBlocks(md) {
    if (!md || typeof md !== 'string') return []
    const blocks = []
    const re = /```\s*(echarts|json)\s*\n?([\s\S]*?)```/gi
    let m
    while ((m = re.exec(md)) !== null) {
        const lang = (m[1] || '').toLowerCase()
        const body = (m[2] || '').trim()
        if (!body) continue
        if (lang === 'json') {
            const opt = parseEchartsOption(body)
            if (!isLikelyEchartsOption(opt)) continue
        }
        blocks.push(body)
    }
    return blocks
}

/** 解析 ECharts option（JSON）；失败时返回 null */
export function parseEchartsOption(raw) {
    if (raw == null) return null
    let s = String(raw).trim()
    if (!s) return null
    if (s.startsWith('```')) {
        s = s.replace(/^```(?:json|echarts)?\s*\n?/i, '').replace(/\n?```\s*$/, '').trim()
    }
    const tryParse = (text) => {
        try {
            const v = JSON.parse(text)
            return v && typeof v === 'object' ? v : null
        } catch (e) {
            return null
        }
    }
    let parsed = tryParse(s)
    if (parsed) return parsed
    // 模型偶发 trailing comma
    parsed = tryParse(s.replace(/,\s*([}\]])/g, '$1'))
    return parsed
}

/** 是否为 <chart-data> 简写（type + x/y，非完整 ECharts option） */
export function isLikelyChartDataShorthand (data) {
    if (!data || typeof data !== 'object' || Array.isArray(data)) return false
    if (isLikelyEchartsOption(data)) return false
    const type = (data.type || '').toLowerCase()
    if (!type || !['bar', 'line', 'pie'].includes(type)) return false
    if (Array.isArray(data.data) && data.data.length) return true
    return Array.isArray(data.x) && Array.isArray(data.y)
}

/** 将 <chart-data> 简写 JSON 转为 ECharts option */
export function chartDataToEchartsOption (data) {
    if (!data || typeof data !== 'object') return null
    if (isLikelyEchartsOption(data)) return data
    if (!isLikelyChartDataShorthand(data)) return null
    const type = (data.type || 'bar').toLowerCase()
    const title = data.title != null && String(data.title).trim()
        ? { text: String(data.title).trim(), left: 'center' }
        : undefined
    const base = {
        title,
        tooltip: { trigger: type === 'pie' ? 'item' : 'axis' }
    }
    if (type === 'pie') {
        let items = null
        if (Array.isArray(data.data) && data.data.length) {
            items = data.data.map((item) => {
                if (item && typeof item === 'object' && !Array.isArray(item)) {
                    return { name: item.name, value: item.value }
                }
                return null
            }).filter(Boolean)
        } else if (Array.isArray(data.x) && Array.isArray(data.y)) {
            items = data.x.map((name, i) => ({ name: String(name), value: data.y[i] }))
        }
        if (!items || !items.length) return null
        return {
            ...base,
            series: [{ type: 'pie', radius: '60%', data: items }]
        }
    }
    const x = data.x || data.categories || data.labels
    const y = data.y || data.values
    if (!Array.isArray(x) || !Array.isArray(y)) return null
    const seriesType = type === 'line' ? 'line' : 'bar'
    return {
        ...base,
        grid: { left: '3%', right: '4%', bottom: '3%', containLabel: true },
        xAxis: { type: 'category', data: x },
        yAxis: { type: 'value' },
        series: [{ type: seriesType, data: y }]
    }
}

/** 将 <chart-data>...</chart-data> 转为 ```echarts 围栏，供 Vditor + ECharts 渲染 */
export function preprocessChartDataTags (md) {
    if (!md || typeof md !== 'string') return md
    return preprocessOutsideCodeBlocks(md, (segment) =>
        segment.replace(/<chart-data>\s*([\s\S]*?)\s*<\/chart-data>/gi, (match, body) => {
            const parsed = parseEchartsOption(body.trim())
            const option = chartDataToEchartsOption(parsed)
            if (!option || !isLikelyEchartsOption(option)) return match
            return `\n\`\`\`echarts\n${JSON.stringify(option, null, 2)}\n\`\`\`\n`
        }))
}

/** 流式：未闭合的 <chart-data> 显示占位 */
export function preprocessIncompleteChartDataForStreaming (md) {
    if (!md || typeof md !== 'string') return md
    const lastOpen = md.toLowerCase().lastIndexOf('<chart-data>')
    if (lastOpen === -1) return md
    const tail = md.slice(lastOpen)
    if (/<\/chart-data>/i.test(tail)) return md
    const placeholder = '\n\n<div class="echarts-streaming-placeholder"><span class="mermaid-placeholder-hint">图表绘制中</span></div>\n\n'
    return md.slice(0, lastOpen) + placeholder
}

const VCHART_STREAM_PLACEHOLDER = '\n\n<div class="vchart-streaming-placeholder"><span class="mermaid-placeholder-hint">图表绘制中</span></div>\n\n'

function decodeBasicHtmlEntities (s) {
    if (!s || typeof s !== 'string') return s
    return s
        .replace(/&quot;/g, '"')
        .replace(/&#39;/g, "'")
        .replace(/&lt;/g, '<')
        .replace(/&gt;/g, '>')
        .replace(/&amp;/g, '&')
}

function unwrapJsxObjectExpression (s) {
    let t = String(s || '').trim()
    if (t.startsWith('{') && t.endsWith('}')) {
        const inner = t.slice(1, -1).trim()
        if (inner.startsWith('{') && inner.endsWith('}')) return inner
    }
    return t
}

function quoteBareJsonKeys (s) {
    let out = ''
    let quote = null
    let escape = false
    for (let i = 0; i < s.length; i++) {
        const c = s[i]
        if (quote) {
            out += c === "'" && quote === "'" && !escape ? '"' : c
            if (escape) {
                escape = false
                continue
            }
            if (c === '\\') {
                escape = true
                continue
            }
            if (c === quote) quote = null
            continue
        }
        if (c === '"' || c === "'") {
            quote = c
            out += '"'
            continue
        }
        if (c === '{' || c === ',') {
            out += c
            let j = i + 1
            while (j < s.length && /\s/.test(s[j])) {
                out += s[j]
                j++
            }
            if (j >= s.length || s[j] === '"' || s[j] === "'" || s[j] === '}' || s[j] === ']' || s[j] === '{') {
                i = j - 1
                continue
            }
            const km = /^([A-Za-z_][A-Za-z0-9_]*)\s*:/.exec(s.slice(j))
            if (km) {
                out += `"${km[1]}"`
                i = j + km[1].length - 1
                continue
            }
            i = j - 1
            continue
        }
        out += c
    }
    return out
}

function tryParseJsonObject (text) {
    if (text == null) return null
    const tryParse = (raw) => {
        try {
            const v = JSON.parse(raw)
            return v && typeof v === 'object' ? v : null
        } catch (e) {
            return null
        }
    }
    let parsed = tryParse(text)
    if (parsed) return parsed
    parsed = tryParse(text.replace(/,\s*([}\]])/g, '$1'))
    if (parsed) return parsed
    const quoted = quoteBareJsonKeys(text)
    parsed = tryParse(quoted)
    if (parsed) return parsed
    return tryParse(quoted.replace(/,\s*([}\]])/g, '$1'))
}

/** 飞书卡片外壳 `{ tag, chart_spec }` 解包为 VChart spec */
export function unwrapVchartSpec (opt) {
    if (!opt || typeof opt !== 'object' || Array.isArray(opt)) return opt
    if (opt.chart_spec && typeof opt.chart_spec === 'object' && !Array.isArray(opt.chart_spec)) {
        return unwrapVchartSpec(opt.chart_spec)
    }
    if (opt.chartSpec && typeof opt.chartSpec === 'object' && !Array.isArray(opt.chartSpec)) {
        return unwrapVchartSpec(opt.chartSpec)
    }
    return opt
}

/** 是否像 VChart spec（根级 type + data/字段映射）。不把 ECharts option 误判进来。 */
export function isLikelyVchartSpec (opt) {
    if (!opt || typeof opt !== 'object' || Array.isArray(opt)) return false
    if (opt.chart_spec || opt.chartSpec) return isLikelyVchartSpec(unwrapVchartSpec(opt))
    const type = typeof opt.type === 'string' ? opt.type.trim() : ''
    if (!type) return false
    // 典型 ECharts：xAxis/yAxis + series，无 VChart 字段
    if ((opt.xAxis || opt.yAxis) && Array.isArray(opt.series) && opt.xField == null && opt.yField == null && opt.categoryField == null) {
        return false
    }
    return opt.data != null
        || opt.xField != null
        || opt.yField != null
        || opt.categoryField != null
        || opt.valueField != null
        || (Array.isArray(opt.series) && opt.series.length > 0)
}

/** 解析 VChart spec（JSON / 飞书卡片 / 轻度 JS 对象字面量） */
export function parseVchartSpec (raw) {
    if (raw == null) return null
    let s = decodeBasicHtmlEntities(String(raw)).trim()
    if (!s) return null
    if (s.startsWith('```')) {
        s = s.replace(/^```(?:json|vchart|visactor|lark-vchart|larkchart)?\s*\n?/i, '').replace(/\n?```\s*$/, '').trim()
    }
    s = unwrapJsxObjectExpression(s)
    const parsed = tryParseJsonObject(s)
    if (!parsed) return null
    const spec = unwrapVchartSpec(parsed)
    return isLikelyVchartSpec(spec) ? spec : null
}

function findMatchingBrace (s, openIdx) {
    if (!s || s[openIdx] !== '{') return -1
    let depth = 0
    let quote = null
    let escape = false
    for (let i = openIdx; i < s.length; i++) {
        const c = s[i]
        if (quote) {
            if (escape) {
                escape = false
                continue
            }
            if (c === '\\') {
                escape = true
                continue
            }
            if (c === quote) quote = null
            continue
        }
        if (c === '"' || c === "'") {
            quote = c
            continue
        }
        if (c === '{') depth++
        else if (c === '}') {
            depth--
            if (depth === 0) return i
        }
    }
    return -1
}

function parseQuotedStringAt (s, start) {
    const q = s[start]
    if (q !== '"' && q !== "'") return null
    let escape = false
    for (let i = start + 1; i < s.length; i++) {
        const c = s[i]
        if (escape) {
            escape = false
            continue
        }
        if (c === '\\') {
            escape = true
            continue
        }
        if (c === q) {
            return { end: i, value: s.slice(start + 1, i) }
        }
    }
    return null
}

function extractChartSpecValue (tagText) {
    const attrRe = /(?:chartSpec|chart_spec|chart-spec)\s*=/i
    const am = attrRe.exec(tagText)
    if (!am) return null
    let i = am.index + am[0].length
    while (i < tagText.length && /\s/.test(tagText[i])) i++
    if (i >= tagText.length) return null
    if (tagText[i] === '{') {
        const close = findMatchingBrace(tagText, i)
        if (close < 0) return null
        return tagText.slice(i, close + 1)
    }
    if (tagText[i] === '"' || tagText[i] === "'") {
        const q = parseQuotedStringAt(tagText, i)
        return q ? q.value : null
    }
    return null
}

/**
 * 从 `<chart` 起始位置解析完整标签（自闭合或配对）。
 * 未写完时返回 null，供流式占位使用。
 */
export function parseFeishuChartTagAt (s, start) {
    if (!s || start == null || start < 0) return null
    const head = s.slice(start, start + 11)
    if (!/^<chart(?![\w-])/i.test(head + (s[start + 6] || ' '))) return null
    if (/^<chart-data/i.test(s.slice(start, start + 12))) return null
    let i = start + 6
    let quote = null
    let brace = 0
    let escape = false
    while (i < s.length) {
        const c = s[i]
        if (quote) {
            if (escape) {
                escape = false
                i++
                continue
            }
            if (c === '\\') {
                escape = true
                i++
                continue
            }
            if (c === quote) quote = null
            i++
            continue
        }
        if (brace > 0) {
            if (c === '"' || c === "'") {
                quote = c
                i++
                continue
            }
            if (c === '{') brace++
            else if (c === '}') brace--
            i++
            continue
        }
        if (c === '"' || c === "'") {
            quote = c
            i++
            continue
        }
        if (c === '{') {
            brace++
            i++
            continue
        }
        if (c === '/' && s[i + 1] === '>') {
            const end = i + 2
            const rawTag = s.slice(start, end)
            const rawSpec = extractChartSpecValue(rawTag)
            return { end, spec: parseVchartSpec(rawSpec), rawSpec }
        }
        if (c === '>') {
            const after = i + 1
            const close = /<\/chart\s*>/i.exec(s.slice(after))
            const end = close ? after + close.index + close[0].length : after
            const rawTag = s.slice(start, i + 1)
            const rawSpec = extractChartSpecValue(rawTag)
            return { end, spec: parseVchartSpec(rawSpec), rawSpec }
        }
        i++
    }
    return null
}

function replaceFeishuChartTagsInSegment (segment) {
    const re = /<chart(?![\w-])/gi
    let result = ''
    let last = 0
    let m
    while ((m = re.exec(segment)) !== null) {
        const parsed = parseFeishuChartTagAt(segment, m.index)
        if (!parsed) {
            result += segment.slice(last, m.index)
            result += segment.slice(m.index)
            return result
        }
        result += segment.slice(last, m.index)
        if (parsed.spec && isLikelyVchartSpec(parsed.spec)) {
            result += `\n\`\`\`vchart\n${JSON.stringify(parsed.spec, null, 2)}\n\`\`\`\n`
        } else {
            result += segment.slice(m.index, parsed.end)
        }
        last = parsed.end
        re.lastIndex = parsed.end
    }
    result += segment.slice(last)
    return result
}

/** 将飞书 Aily `<chart chartSpec={...} />` 转为 ```vchart 围栏，供 VChart 渲染。不改动 `<chart-data>`。 */
export function preprocessFeishuVchartTags (md) {
    if (!md || typeof md !== 'string') return md
    if (!/<chart(?![\w-])/i.test(md)) return md
    return preprocessOutsideCodeBlocks(md, (segment) => replaceFeishuChartTagsInSegment(segment))
}

/** 提取 ```vchart / visactor 围栏；```json 仅当是飞书卡片 `{ tag: chart, chart_spec }` 时收录 */
export function extractVchartCodeBlocks (md) {
    if (!md || typeof md !== 'string') return []
    const blocks = []
    const re = /```\s*(vchart|visactor|lark-vchart|larkchart|json)\s*\n?([\s\S]*?)```/gi
    let m
    while ((m = re.exec(md)) !== null) {
        const lang = (m[1] || '').toLowerCase()
        const body = (m[2] || '').trim()
        if (!body) continue
        if (lang === 'json') {
            const parsed = tryParseJsonObject(body)
            if (!parsed || (parsed.tag !== 'chart' && !parsed.chart_spec && !parsed.chartSpec)) continue
            if (!parseVchartSpec(body)) continue
        }
        blocks.push(body)
    }
    return blocks
}

/** 流式：未闭合的 `<chart>` 或 ```vchart 显示占位 */
export function preprocessIncompleteVchartForStreaming (md) {
    if (!md || typeof md !== 'string') return md
    let t = md
    const fenceRe = /```\s*(?:vchart|visactor|lark-vchart|larkchart)\s*\n?/gi
    let lastFence = -1
    let fm
    while ((fm = fenceRe.exec(t)) !== null) lastFence = fm.index
    if (lastFence !== -1) {
        const fromOpen = t.slice(lastFence)
        const closed = /\n```\s*$/.test(fromOpen) || (fromOpen.match(/```/g) || []).length >= 2
        if (!closed) {
            t = t.slice(0, lastFence) + VCHART_STREAM_PLACEHOLDER
        }
    }
    const re = /<chart(?![\w-])/gi
    let lastTag = -1
    let tm
    while ((tm = re.exec(t)) !== null) {
        if (/^<chart-data/i.test(t.slice(tm.index, tm.index + 12))) continue
        lastTag = tm.index
    }
    if (lastTag === -1) return t
    const parsed = parseFeishuChartTagAt(t, lastTag)
    if (parsed) return t
    return t.slice(0, lastTag) + VCHART_STREAM_PLACEHOLDER
}

/** 流式渲染时：末尾未闭合的 echarts 块替换为占位，避免解析半成品 JSON */
export function preprocessIncompleteEchartsForStreaming(md) {
    if (!md || typeof md !== 'string') return md
    const openRe = /```\s*(?:echarts|json)\s*\n?/gi
    let lastOpenIndex = -1
    let m
    while ((m = openRe.exec(md)) !== null) lastOpenIndex = m.index
    if (lastOpenIndex === -1) return md
    const fromOpen = md.slice(lastOpenIndex)
    if (/\n```\s*$/.test(fromOpen) || (fromOpen.match(/```/g) || []).length >= 2) return md
    const placeholder = '\n\n<div class="echarts-streaming-placeholder"><span class="mermaid-placeholder-hint">图表绘制中</span></div>\n\n'
    return md.slice(0, lastOpenIndex) + placeholder
}

/**
 * 棰勫鐞?Mermaid 浠ｇ爜鍧楋細灏嗗惈鎷彿銆佸啋鍙风瓑鐗规畩瀛楃鐨勮妭鐐规枃鏈敤鍙屽紩鍙峰寘瑁癸紝
 * 閬垮厤 Mermaid 瑙ｆ瀽鏃舵姤 "Parse error"锛堝 flowchart 涓?StepB[鎵ц鍛ㄦ湡鎬х洃鎺?濡? 姣?灏忔椂涓€娆?]锛? * 鍚屾椂灏?"1. "銆?2. " 绛夎浆涔変负 "1\. "锛岄伩鍏?Mermaid 11+ 瑙ｆ瀽涓?Markdown 鏈夊簭鍒楄〃瀵艰嚧 "Unsupported markdown: list"
 * 淇 subgraph 璇硶銆佽竟鏍囩涓殑鐗规畩瀛楃銆乪nd 涓庡悗缁鍙ョ矘杩炵瓑闂
 */
export function preprocessMermaid(md) {
    if (!md || typeof md !== 'string') return md
    return md.replace(/```(mermaid|flowchart)\n([\s\S]*?)```/gi, (match, lang, code) => {
        let c = code
        // 1) end 涓庡悗缁鍙ョ矘杩烇細end X --> Y 鎷嗘垚涓よ
        c = c.replace(/\bend\s+(\w+)\s*([\-=>]+)/g, 'end\n    $1 $2')
        // 1b) flowchart 澶氳竟鍚岃锛歁onitor --> Evaluate Evaluate --> Confirm 鎷嗘垚涓よ
        c = c.replace(/(\b\w+\b)\s+\1\s+-->/g, '$1\n    $1 -->')
        // 1c) sequenceDiagram alt/else 涓庡唴瀹瑰悓琛岋細alt 鏉′欢    Cloud-->> 鎷嗘垚 alt 鏉′欢 \n    鍐呭
        c = c.replace(/(\balt\s+[^\n]+?)\s{2,}(.+)$/gm, '$1\n        $2')
        c = c.replace(/(\belse\s+[^\n]+?)\s{2,}(.+)$/gm, '$1\n        $2')
        // 2) subgraph id[title] → subgraph id["title"]，避免标题含特殊字符时解析失败
        c = c.replace(/\bsubgraph\s+(\w+)\[([^"\]\n]+)\]/g, (_, id, title) => {
            const t = title.trim()
            const escaped = t.replace(/\\/g, '\\\\').replace(/"/g, '\\"')
            return `subgraph ${id}["${escaped}"]`
        })
        // 2b) 宓屽 subgraph 鍏煎锛氱埗 subgraph 鍚?direction 鍚庣揣璺熷瓙 subgraph 鏃讹紝鎻掑叆鍗犱綅鑺傜偣锛岄伩鍏?Mermaid 瑙ｆ瀽澶辫触
        c = c.replace(/(\bsubgraph\s+(\w+)[^\n]*\n\s*direction\s+\w+\s*\n)(\s*)(\bsubgraph\s+)/gm, (m, prefix, parentId, sp, subgraphWord) => {
            return prefix + sp + `${parentId}___ph([ ])\n` + sp + subgraphWord
        })
        // 3) 杈规爣绛惧惈 / 绛夌壒娈婂瓧绗︽椂鍔犲紩鍙凤細-- 涓€绾?浜岀骇 --> 杞负 -- "涓€绾?浜岀骇" -->
        c = c.replace(/--\s+([^"'\-]+?)\s+-->/g, (_, label) => {
            const trimmed = label.trim()
            if ((/[\u4e00-\u9fa5\/():"',]/.test(trimmed) || /\d+\.\s/.test(trimmed)) && !/^["']/.test(trimmed)) {
                const escaped = trimmed.replace(/\\/g, '\\\\').replace(/"/g, '\\"')
                return `-- "${escaped}" -->`
            }
            return '-- ' + trimmed + ' -->'
        })
        // 3b) 铏氱嚎绠ご鏍囩 -.鍙鍖?-> 杞负 -."鍙鍖?.->
        c = c.replace(/-\.\s*([^"'.\n\-]+?)\s*\.->/g, (_, label) => {
            const trimmed = label.trim()
            if ((/[\u4e00-\u9fa5\/():"',]/.test(trimmed) || /\d+\.\s/.test(trimmed)) && !/^["']/.test(trimmed)) {
                const escaped = trimmed.replace(/\\/g, '\\\\').replace(/"/g, '\\"')
                return `-."${escaped}".->`
            }
            return '-.' + trimmed + '.->'
        })
        // 3c) -.-> |label| → -.->|"label"|（Mermaid 要求）
        c = c.replace(/-\.->\s+\|([^|\n]+)\|/g, (_, label) => {
            const trimmed = label.trim()
            const escaped = trimmed.replace(/\\/g, '\\\\').replace(/"/g, '\\"')
            return `-.->|"${escaped}"|`
        })
        const lines = c.split('\n')
        const out = lines.map((line) => {
            // 4) 鑿卞舰鑺傜偣 id{鏂囨湰}锛氫腑鏂囨垨鐗规畩瀛楃闇€鍔犲紩鍙凤紝閬垮厤 Mermaid 11 "Expecting 'NEWLINE', got 'NODE_STRING'"
            line = line.replace(/\b(\w+)\{([^}\n]*?)\}/g, (full, id, text) => {
                const t = text.trim()
                const isQuoted = /^["'`]/.test(t)
                const inner = isQuoted ? t.slice(1, -1) : t
                const noList = inner.replace(/(\d+)\.\s/g, '$1\\. ')
                const needsQuote = !isQuoted && (/[\u4e00-\u9fa5():\/,]/.test(inner) || /\d+\.\s/.test(inner))
                const escaped = noList.replace(/\\/g, '\\\\').replace(/"/g, '\\"')
                return needsQuote ? `${id}{"${escaped}"}` : full
            })
            // 5) 体育场节点 id([text])：同上
            line = line.replace(/\b(\w+)\(\[([^\]\n]*?)\]\)/g, (full, id, text) => {
                const t = text.trim()
                const isQuoted = /^["'`]/.test(t)
                const inner = isQuoted ? t.slice(1, -1) : t
                const noList = inner.replace(/(\d+)\.\s/g, '$1\\. ')
                const needsQuote = !isQuoted && (/[\u4e00-\u9fa5():\/,]/.test(inner) || /\d+\.\s/.test(inner))
                const escaped = noList.replace(/\\/g, '\\\\').replace(/"/g, '\\"')
                return needsQuote ? `${id}(["${escaped}"])` : full
            })
            // 6) 鍖归厤 NodeId[鏂囨湰]锛屽惈 |銆?銆?-銆乕銆乚 绛夋槗琚В鏋愬櫒璇瘑鍒殑瀛楃鏃跺姞寮曞彿
            // 褰撴枃鏈唴鍚?] 鏃讹紝[^\]\n]*? 浼氶敊璇湴鍦ㄧ涓€涓?] 澶勬埅鏂紝鏁呯敤 [\s\S]*? 閰嶄互 lookahead 瀹氫綅鐪熸鐨勭粨鏉?]
            const bracketRe = /\b(\w+)\[([\s\S]*?)\](?=:::|\s*--|\s*-\.?->|[\s\n]*$|[\s\n]+\w)/g
            return line.replace(bracketRe, (full, id, text) => {
                const isQuoted = /^["'`]/.test(text.trim())
                const inner = isQuoted ? text.slice(1, -1) : text
                const noList = inner.replace(/(\d+)\.\s/g, '$1\\. ')
                const needsQuote = !isQuoted && (/[\u4e00-\u9fa5():,\/|\[\]]/.test(inner) || /\d+\.\s/.test(inner) || /--|\/\//.test(inner))
                const hasListLike = /\d+\.\s/.test(inner)
                const escaped = noList.replace(/\\/g, '\\\\').replace(/"/g, '\\"')
                if (needsQuote || (isQuoted && hasListLike)) {
                    return `${id}["${escaped}"]`
                }
                return full
            })
        })
        return '```' + (lang || 'mermaid') + '\n' + out.join('\n') + '```'
    })
}

/**
 * 鍏ㄨ绔栫嚎绛?鈫?ASCII |锛屽幓鎺?CR锛屽幓鎺?BOM锛堥伩鍏嶈〃鏍煎垪璁℃暟澶辫触锛? */
function normalizeTablePipes(line) {
    if (line == null || typeof line !== 'string') return ''
    const s = line.replace(/\uFEFF/g, '').replace(/\r/g, '')
    let out = ''
    for (let i = 0; i < s.length; i++) {
        const code = s.charCodeAt(i)
        if (code === 0xff5c) out += '|' // FULLWIDTH VERTICAL LINE
        else out += s[i]
    }
    return out
}

/**
 * SQL / 数据智能体报告：数据行未以 | 结尾，中间插入 ##、###、空行等，GFM 会把后续当新块导致整张表断掉。
 * 将续行并入上一行，行间插入 `<br>`（单行表格式，避免提前断表）。
 */
export function preprocessSqlAgentBrokenTableRows(md) {
  if (!md || typeof md !== 'string') return md
  return preprocessOutsideCodeBlocks(md, (raw) => {
    const lines = raw.replace(/\r\n/g, '\n').replace(/\r/g, '\n').split('\n')
    const out = []
    let i = 0

    const isSeparatorRow = (line) => {
      const t = normalizeTablePipes(line).trim()
      if (!t.startsWith('|') || !t.includes('|', 1)) return false
      const cells = t.split('|').map((s) => s.trim()).filter(Boolean)
      return cells.length >= 2 && cells.every((p) => /^:?-{2,}:?$/.test(p.replace(/\s+/g, '')))
    }

    const isPipeRowStart = (line) => {
      const t = (line || '').trim()
      return t.startsWith('|') && /^\|.+\|/.test(t)
    }

    const rowLooksComplete = (line) => {
      const t = line.trimEnd()
      if (!isPipeRowStart(t)) return true
      if (isSeparatorRow(t)) return true
      return t.endsWith('|')
    }

    /** 查询结果常见：首格为自增 id */
    const nextLineStartsNewSqlRecordRow = (line) => {
      const t = normalizeTablePipes(line).trim()
      return /^\|\s*\d+\s*\|/.test(t)
    }

    while (i < lines.length) {
      const line = lines[i]
      if (!isPipeRowStart(line) || isSeparatorRow(line)) {
        out.push(line)
        i++
        continue
      }
      if (rowLooksComplete(line)) {
        out.push(sqlAgentSanitizeTableLine(line))
        i++
        continue
      }
      let buf = sqlAgentSanitizeTableLine(line)
      i++
      while (i < lines.length && !buf.trimEnd().endsWith('|')) {
        const next = lines[i]
        const nt = next.trim()
        if (nt === '') break
        if (isSeparatorRow(next)) break
        if (nextLineStartsNewSqlRecordRow(next)) break
        if (isPipeRowStart(next) && rowLooksComplete(next)) break
        buf += '<br>' + sqlAgentSanitizeTableLine(next.replace(/\\+\s*$/, ''))
        i++
      }
      out.push(buf)
    }
    // 仅移除「伪表」占位 | --- |（短占位）；勿删 |---------| 等 LLM 单列分隔行，后续由 preprocessTableSeparator 按表头列数展开
    return out
      .join('\n')
      .replace(/^\|\s*---\s*\|\s*$/gm, '')
  })
}

/** 单元格内 \| 易干扰列解析；行尾多余反斜杠常见于截断 */
function sqlAgentSanitizeTableLine(line) {
  if (line == null || typeof line !== 'string') return line
  return line.replace(/\\+\|/g, '｜').replace(/\\\s*$/g, '')
}

/** 常见「评审表」首列词：用于识别上一数据行与下一行挤在同一行的 `||首列|` */
const GLUED_TABLE_NEXT_ROW_PREFIX =
  '合同管理|应收管理|财务总监|产品经理|运营专员|研发总监|法务|质量总监|知识产权|评审节点|综合评审|客户信用|风险等级|合同评审结果|项目|符合|不符合|无法识别|未约定|序号|合同名称|甲方|乙方|合同金额|签订日期|合同有效期|判定|分析|结果|企业名称|检查项|合同内容|万集|信用等级|最低预付款|合作建议|维度|类型|下载链接|下载地址|内网地址|公网地址|文件名|文件大小|生成时间|评审结论|重点关注|合计'

/**
 * 修复 LLM 把 GFM 表格多行挤在同一行：GFM 要求表头 / 分隔 / 各行数据各占一行，否则无法识别为表格。
 * 例：|列1|列2||:---|、|:--------||下一行首格|、###标题|列1|列2|、|单元|### 新标题、|---## 标题、。---# 标题、||2 |下一行|
 */
export function preprocessGluedGfmTableRows(md) {
    if (!md || typeof md !== 'string') return md
    return preprocessOutsideCodeBlocks(md, (raw) => {
        let t = normalizeTablePipes(raw.replace(/\r\n/g, '\n').replace(/\r/g, '\n'))
        // 分隔行末列漏写闭合 |，写成「| --- |--- | --- || 下一行」：补 | 并在两行表行间换行
        // （若已正确为「| ... | ||」，同样归一为「| ... |\n|」）
        t = t.replace(
            /(\|\s*:?\s*-{2,}(?:\s*\|\s*:?\s*-{2,})*)\s*\|\|/g,
            '$1 |\n|'
        )
        let prev = ''
        const nextRowRe = new RegExp(`\\|\\|(?=(?:${GLUED_TABLE_NEXT_ROW_PREFIX})\\|)`, 'g')
        for (let n = 0; n < 40 && t !== prev; n++) {
            prev = t
            // 多列表隔墙整段形如 |---| --- || 下一行数据（必须先于通用 || 规则）
            t = t.replace(/(\|\s*:?\s*-{2,}\s*\|(?:\s*:?\s*-{2,}\s*\|)+)\s*\|\|\s*/g, '$1\n|')
            // 表头与分隔行、分隔行与首条数据粘在同一行：| 项目 | 内容 || --- | --- || 合同名称 | …
            t = t.replace(/\|\|\s*(?=\|?\s*:?\s*-{2,}\s*\|)/g, '|\n|')
            // 下一格以 ** 加粗、中文、英文、数字等开头（含 |**合同名称** 类）；含 _ 的标识符（如 ai_agent_v4）
            t = t.replace(
              /\|\|\s*(?=\s*[\*\u4e00-\u9fffA-Za-z0-9_（【「])/g,
              '|\n|'
            )
            // 文首/换行后：--- 与 # 标题粘连（---#、---##）
            t = t.replace(/(^|\n)(-{3,})(#{1,6})/gm, '$1$2\n\n$3')
            // 行内：非表格语境下 --- 后紧跟 # 标题（避免匹配 |--- 表内）
            t = t.replace(/([^\n\s#|>])(-{3,})(#{1,6})/g, '$1$2\n\n$3')
            // 表单元或行尾 |---## 与水平线+标题粘连
            t = t.replace(/\|---\s*(#{1,6}\s*[^\n]*)/g, '\n\n---\n\n$1')
            t = t.replace(
                /(^|\n)(#{1,6}\s*[^\|\n]+?)(\|[^|\n][^\n|]*\|[^|\n][^\n|]*\|[^\n]*)/gm,
                '$1$2\n\n$3'
            )
            t = t.replace(/(\|(?:[^|\n]+\|)+)\|(\|\s*:\s*-{3,}[^\n]*)/g, '$1\n$2')
            t = t.replace(/(\|:\s*-{3,}\s*:?\s*\|)\|([^\n]+)/g, '$1\n|$2')
            t = t.replace(/(\|[^|\n]+\|)\|(#{1,6}\s*[^\|\n]*)/g, '$1\n\n$2')
            // 数据行序号列：|上一行||2 |、||7|知识产权|
            t = t.replace(/\|\|(\s*\d{1,3}\s*\|)/g, '|\n|$1')
            t = t.replace(nextRowRe, '|\n|')
        }
        // 表头行末尾缺 |、但下一行已是分隔行时，补上尾部管道
        t = t.replace(
            /(^|\n)(\|[^|\n]+(?:\|[^|\n]+)+)(?=\s*\n\|?\s*-{2,}\s*\|)/g,
            (full, pre, row) => {
                const r = String(row).trimEnd()
                if (r.endsWith('|')) return pre + row
                return pre + r + ' |'
            }
        )
        // 单独一行为 | 或 | |，无单元格内容，会使 GFM 表中断
        t = t.replace(/(^|\n)\|\s*(\|\s*)+(?=\n)/gm, '$1')
        t = t.replace(/(^|\n)\|\s*(?=\n\|[^\n]+\|)/gm, '$1')
        // 将 |---|---| 形式的分隔行收成 | --- | --- |，提高 GFM/Vditor 识别率
        t = t
            .split('\n')
            .map((line) => {
                const L = line.replace(/\s+$/, '')
                if (!/^\|.*---/.test(L)) return line
                const parts = L.split('|').map((s) => s.trim()).filter(Boolean)
                if (parts.length < 2) return line
                const allSep = parts.every((p) => /^:?-{2,}:?$/.test(p.replace(/\s+/g, '')))
                if (!allSep) return line
                return '| ' + parts.map(() => '---').join(' | ') + ' |'
            })
            .join('\n')
        return t
    })
}

function lastNonEmptyLineIndex(arr) {
    for (let i = arr.length - 1; i >= 0; i--) {
        if ((((arr[i] != null ? arr[i] : '') || '').toString()).trim() !== '') return i
    }
    return -1
}

/** 绠￠亾琛ㄦ牸鍒楁暟锛坾 a | b | 鈫?2锛?*/
function countGfmPipeTableColumns(line) {
    if (!line || typeof line !== 'string') return 0
    const chunks = normalizeTablePipes(line)
        .trim()
        .split('|')
        .map((s) => s.trim())
        .filter(Boolean)
    return chunks.length
}

/**
 * 鍗曞垪瀵归綈琛岋細`|:---|`銆乣| :--- |`锛圠LM 甯稿啓澶氬垪琛ㄥご鍗村彧缁欎竴鍒楀垎闅旂锛? */
function tableRowLooksLikeSingleSeparator(line) {
    const norm = normalizeTablePipes(line).trim()
    if (!norm.startsWith('|') || !norm.endsWith('|')) return false
    const cells = norm.split('|').map((s) => s.trim()).filter(Boolean)
    if (cells.length !== 1) return false
    const core = cells[0].replace(/\s+/g, '')
    return /^:?-{2,}:?$/.test(core)
}

/**
 * 娴佸紡/鍏跺畠姝ラ涔嬪悗鍐嶆灞曞紑銆屽崟鏍?:--- 銆嶅垎闅旇锛堝洖婧渶杩戦潪绌鸿浣滀负琛ㄥご锛? */
export function repairMisalignedPipeTableSeparators(md) {
    if (!md || typeof md !== 'string') return md
    const unified = md.replace(/\r\n/g, '\n').replace(/\r/g, '\n')
    const rawLines = unified.split('\n')
    const out = []
    for (let i = 0; i < rawLines.length; i++) {
        const lineNorm = normalizeTablePipes(rawLines[i])
        if (tableRowLooksLikeSingleSeparator(lineNorm)) {
            const pIdx = lastNonEmptyLineIndex(out)
            const prevLine = pIdx >= 0 ? out[pIdx] : ''
            const prevCols = countGfmPipeTableColumns(prevLine)
            if (prevCols >= 2) {
                out.push('| ' + Array(prevCols).fill('---').join(' | ') + ' |')
                continue
            }
        }
        out.push(lineNorm)
    }
    return out.join('\n')
}

/** 常见围栏语言标识（小写）；非此列表且形似路径/目录树时视为误用围栏。 */
const KNOWN_FENCE_LANG = new Set([
  'text', 'plaintext', 'bash', 'sh', 'shell', 'zsh', 'python', 'py', 'javascript', 'js',
  'typescript', 'ts', 'json', 'xml', 'html', 'css', 'sql', 'java', 'go', 'rust', 'mermaid',
  'flowchart', 'markdown', 'md', 'yaml', 'yml', 'ini', 'toml', 'php', 'ruby', 'rb', 'kotlin',
  'kt', 'swift', 'c', 'cpp', 'csharp', 'cs', 'none', 'diff', 'dockerfile', 'makefile'
])

function isPseudoPathFenceInfo(info) {
  const s = (info || '').trim()
  if (!s) return false
  const firstToken = s.split(/\s+/)[0]
  if (KNOWN_FENCE_LANG.has(firstToken.toLowerCase())) return false
  if (/^(references|scripts|assets)\//i.test(s)) return true
  if (/[├└│]/.test(s)) return true
  if (/\/[^\s`]+/.test(s) && /\.(json|xlsx|xls|md|py|js|ts|csv|txt|docx|yaml|yml)(\b|$)/i.test(s)) {
    return true
  }
  return false
}

function isGfmTableSeparatorRow(line) {
  const t = String(line || '').trim()
  if (!t.startsWith('|')) return false
  const cells = t.split('|').map((c) => c.trim()).filter(Boolean)
  return cells.length > 0 && cells.every((c) => /^:?-{2,}:?$/.test(c.replace(/\s/g, '')))
}

function rowIsCompleteGfmTableLine(line) {
  const t = String(line || '').trimEnd()
  return t.startsWith('|') && t.endsWith('|') && /^\|.+\|/.test(t)
}

/** 补齐管道表行末缺失的闭合 |，避免后续 merge 误把两行数据拼成一行 */
export function repairGfmTableRowTrailingPipe(md) {
  if (!md || typeof md !== 'string') return md
  return preprocessOutsideCodeBlocks(md, (s) => {
    return s
      .split('\n')
      .map((line) => {
        const tr = line.trim()
        if (!tr.startsWith('|') || !tr.includes('|', 1)) return line
        if (isGfmTableSeparatorRow(line)) return line
        if (countGfmPipeTableColumns(line) < 2) return line
        if (rowIsCompleteGfmTableLine(line)) return line
        return `${line.trimEnd()} |`
      })
      .join('\n')
  })
}

/**
 * BI 报告常见：表头被拆成两行且缺分隔行，如「|指标|当前累计(万元)」换行「| 去年同期 | 同比|」。
 * 勿合并两条均已闭合的管道行（`| … |`），否则会把多行数据拼成一行多列（如「采购订单数量|历年最低单价」）。
 */
export function mergeSplitGfmTableHeaderLines(md) {
  if (!md || typeof md !== 'string') return md
  return preprocessOutsideCodeBlocks(md, (s) => {
    const lines = s.split('\n')
    const out = []
    for (let i = 0; i < lines.length; i++) {
      const cur = lines[i]
      const tr = cur.trim()
      if (tr.startsWith('|') && tr.includes('|', 1) && !isGfmTableSeparatorRow(cur) && i + 1 < lines.length) {
        const nextLine = lines[i + 1]
        const nxt = nextLine.trim()
        const curCols = countGfmPipeTableColumns(cur)
        const nextCols = countGfmPipeTableColumns(nextLine)
        if (
          nxt.startsWith('|') &&
          nxt.includes('|', 1) &&
          !isGfmTableSeparatorRow(nextLine) &&
          !/^\|\s*:?-{2,}/.test(nxt) &&
          !(curCols >= 2 && nextCols >= 2 && curCols === nextCols) &&
          !(rowIsCompleteGfmTableLine(cur) && rowIsCompleteGfmTableLine(nextLine))
        ) {
          const merged = tr.endsWith('|') ? tr + nxt.replace(/^\|/, '') : `${tr}|${nxt.replace(/^\|/, '')}`
          out.push(merged)
          i++
          continue
        }
      }
      out.push(cur)
    }
    return out.join('\n')
  })
}

/**
 * 围栏语言与命令黏连：```bashcd、```python3query_xxx.py；并在 cd 与 python 命令间补换行。
 */
export function preprocessGluedFenceLangCommands(md) {
  if (!md || typeof md !== 'string') return md
  let t = md.replace(/\r\n/g, '\n').replace(/\r/g, '\n')
  t = t.replace(/```(bash|sh|shell|zsh)(cd\s)/gi, '```$1\n$2')
  t = t.replace(/```(python3?|py)(query_[a-z0-9_]+\.py)/gi, '```$1\n$2')
  t = t.replace(/^(cd\s+[^\n]+?)(python3?\s)/gim, '$1\n$2')
  t = t.replace(/^(python3?)(query_[a-z0-9_]+\.py)/gim, '$1 $2')
  return t
}

/**
 * 正文末尾孤立的 ``` 行（无配对开围栏时）移除，避免整段样式错乱。
 */
export function stripOrphanTrailingCodeFenceLine(md) {
  if (!md || typeof md !== 'string') return md
  const lines = md.replace(/\r/g, '').split('\n')
  let end = lines.length - 1
  while (end >= 0 && lines[end].trim() === '') end--
  if (end < 0 || !/^\s*```\s*$/.test(lines[end])) return md
  let countBefore = 0
  for (let i = 0; i < end; i++) {
    if (/^\s*```/.test(lines[i])) countBefore++
  }
  // 前文围栏已偶数次闭合时，末尾单独 ``` 为多余闭合行
  if (countBefore > 0 && countBefore % 2 === 0) {
    lines.splice(end, 1)
    while (lines.length && lines[lines.length - 1].trim() === '') lines.pop()
    return lines.join('\n')
  }
  return md
}

/**
 * 模型常把「references/cache/├──…」等目录树误写成围栏代码块开头（```references/…），
 * 语言位被当成路径，后续整篇被吞进未闭合代码块。拆成普通文本行。
 */
export function normalizePseudoPathFencedCodeBlocks(md) {
  if (!md || typeof md !== 'string') return md
  const lines = md.replace(/\r/g, '').split('\n')
  const out = []
  for (let i = 0; i < lines.length; i++) {
    const open = lines[i].match(/^(\s*)```([^\n`]*)$/)
    if (open && isPseudoPathFenceInfo(open[2])) {
      out.push(open[1] + open[2].trim())
      i++
      while (i < lines.length) {
        if (/^\s*```\s*$/.test(lines[i])) {
          i++
          break
        }
        const nextOpen = lines[i].match(/^(\s*)```([^\n`]*)$/)
        if (nextOpen && isPseudoPathFenceInfo(nextOpen[2])) {
          break
        }
        out.push(lines[i])
        i++
      }
      continue
    }
    out.push(lines[i])
  }
  return out.join('\n')
}

/**
 * 若正文末尾仍有未闭合的 ``` 围栏，补一行闭合，避免 Vditor/GFM 将后续误解析。
 * 仅统计行首围栏（与 CommonMark 围栏规则一致）。
 */
export function balanceTrailingFencedCodeBlocks(md) {
    if (!md || typeof md !== 'string') return md
    const lines = md.replace(/\r/g, '').split('\n')
    let inFence = false
    for (let i = 0; i < lines.length; i++) {
        if (/^\s*```/.test(lines[i])) {
            inFence = !inFence
        }
    }
    if (!inFence) return md
    const trimmedEnd = md.replace(/\s+$/, '')
    return trimmedEnd + '\n```\n'
}

/**
 * 流式结束或落库前对助手 Markdown 做一次 GFM 向归一化（与 MarkdownPreview 正文预处理链一致，并补齐未闭合代码围栏）。
 * 技能聊天等在保存与历史展示前调用；重复调用应近似幂等。
 *
 * @param {string} md
 * @param {{ llmLayoutFix?: boolean }} [options]
 */
export function finalizeGfmMarkdown(md, options = {}) {
    if (!md || typeof md !== 'string') return md
    const llmLayoutFix = options.llmLayoutFix !== false
    let t = md.replace(/\r\n/g, '\n').replace(/\r/g, '\n').replace(/\uFEFF/g, '')
    // 先把 <chart-data> 转成 ```echarts 围栏，避免后续布局启发式破坏 JSON
    t = preprocessChartDataTags(t)
    t = preprocessFeishuVchartTags(t)
    t = preprocessGluedFenceLangCommands(t)
    t = preprocessLlmReportGluedMarkdown(t)
    t = repairGfmTableRowTrailingPipe(t)
    t = mergeSplitGfmTableHeaderLines(t)
    t = preprocessSqlAgentBrokenTableRows(t)
    t = preprocessGluedAtxHeadingAfterTableRow(t)
    t = preprocessGluedGfmTableRows(t)
    t = preprocessTableSeparator(t)
    if (llmLayoutFix) {
        t = preprocessLlmMarkdownLayout(t)
    }
    t = repairMisalignedPipeTableSeparators(t)
    t = normalizePseudoPathFencedCodeBlocks(t)
    t = stripOrphanTrailingCodeFenceLine(t)
    t = balanceTrailingFencedCodeBlocks(t)
    return t
}

/**
 * Markdown 棰勮棰勫鐞嗭細淇 AI 甯歌緭鍑虹殑閿欒琛ㄦ牸鍒嗛殧绗︼紝浣?GFM 琛ㄦ牸鑳芥纭В鏋? * 渚嬪: |--- ---| 鎴?|--- --- ---| 杞负 | --- | --- | --- |
 * LLM 甯稿啓銆屽鍒楄〃澶?+ 鍗曞垪 |:---|銆嶏細鎸夎〃澶村垪鏁拌ˉ榻愶紱琛ㄥご涓庡垎闅旇涔嬮棿鍏佽绌鸿锛堝洖婧渶杩戦潪绌鸿锛? */
export function preprocessTableSeparator(md) {
    if (!md || typeof md !== 'string') return md
    const lines = md.replace(/\r\n/g, '\n').replace(/\r/g, '\n').split('\n')
    const out = []
    for (let i = 0; i < lines.length; i++) {
        let line = normalizeTablePipes(lines[i])
        // Markdown 的 --- / *** / ___ 会渲染成水平线；此类独立行改为空行
        if (/^\s*[-*_]{3,}\s*$/.test(line)) {
            out.push('')
            continue
        }
        if (tableRowLooksLikeSingleSeparator(line)) {
            const pIdx = lastNonEmptyLineIndex(out)
            const prevLine = pIdx >= 0 ? out[pIdx] : ''
            const prevCols = countGfmPipeTableColumns(prevLine)
            if (prevCols >= 2) {
                out.push('| ' + Array(prevCols).fill('---').join(' | ') + ' |')
                continue
            }
            out.push(line)
            continue
        }
        const trimmedPipe = line.trim()
        if (trimmedPipe.startsWith('|') && trimmedPipe.endsWith('|')) {
            const parts = line.split('|').map((s) => s.trim()).filter(Boolean)
            const eachSep = parts.every((p) => /^:?-{3,}:?$/.test(p.replace(/\s+/g, '')))
            if (parts.length >= 2 && eachSep) {
                out.push('| ' + parts.map(() => ' --- ').join('| ') + ' |')
                continue
            }
        }
        const sepLegacy = line.match(/^\s*\|[\s\-:|]+\|\s*$/) || line.match(/^\s*[\|\s\-:]+\s*$/)
        if (sepLegacy) {
            const partsLegacy = line.split('|').map((s) => s.trim()).filter(Boolean)
            if (partsLegacy.length > 0 && partsLegacy.every((p) => /^:?-{3,}:?$/.test(p.replace(/\s+/g, '')))) {
                out.push('| ' + partsLegacy.map(() => ' --- ').join('| ') + ' |')
                continue
            }
        }
        if (/^\s*[\-\s]+\s*$/.test(line) && line.trim().includes('-')) {
            const count = (line.match(/\-/g) || []).length
            const cols = Math.max(1, Math.ceil(count / 3))
            const fixed = '| ' + Array(cols).fill(' --- ').join('| ') + ' |'
            out.push(fixed)
            continue
        }
        out.push(line)
    }
    let merged = out.join('\n')
    merged = repairMisalignedPipeTableSeparators(merged)
    return merged
}

/**
 * 从 references 构建 title -> documentId 映射
 */
export function buildTitleToDocIdMap(references) {
    const map = {}
    if (!references || !Array.isArray(references)) return map
    references.forEach(ref => {
        const docId = ref.documentId || ref.document_id || ref.id
        const docName = ref.documentName || ref.document_name || ref.title || ref.name || ref.snippet
        if (docName && docId) {
            const title = String(docName).trim()
            const id = String(docId)
            map[title] = id
            const normalized = title.replace(/[^\w\u4e00-\u9fa5]/g, '')
            if (normalized && normalized !== title) map[normalized] = id
        }
    })
    return map
}

function escapeHtml(text) {
    if (!text) return ''
    const div = document.createElement('div')
    div.textContent = text
    return div.innerHTML
}

function findDocumentId(title, titleToDocIdMap) {
    if (!title || !titleToDocIdMap) return null
    const t = title.trim()
    if (titleToDocIdMap[t]) return titleToDocIdMap[t]
    const normalized = t.replace(/[^\w\u4e00-\u9fa5]/g, '')
    if (normalized && titleToDocIdMap[normalized]) return titleToDocIdMap[normalized]
    for (const [refTitle, id] of Object.entries(titleToDocIdMap)) {
        if (t.includes(refTitle) || refTitle.includes(t)) return id
    }
    return null
}

/**
 * 灏嗗弬鑰冩潵婧愪粠 <pre>/<code> 涓Щ鍑猴紝鍚﹀垯鍏朵腑鐨?<a> 浼氳褰撲綔鏂囨湰鏄剧ず
 */
/**
 * 将参考来源从 <pre>/<code> 中移出，否则其中的 <a> 会被当作文本显示
 */
function unwrapReferenceFromCodeBlocks(html) {
    const codeBlockRe = /<pre[^>]*>\s*<code[^>]*>([\s\S]*?)<\/code>\s*<\/pre>/gi
    return html.replace(codeBlockRe, (full, inner) => {
        const refMatch = inner.match(/((?:参考来源|引用来源)[：:]\s*\n)((?:\s*\d+\.\s*[^\n]+\n?)+)/i)
        if (!refMatch) return full
        const list = refMatch[2]
        const lines = list.split(/\n/).map(s => s.trim()).filter(Boolean)
        const withBr = lines.map(line => escapeHtml(line)).join('<br>')
        return `<p><strong>参考来源：</strong><br>${withBr}</p>`
    })
}

/**
 * 从可能已损坏的参考项文本中提取纯净标题
 * 如: 文档名" title="点击查看文档详情">文档名 → 文档名
 */
function extractCleanRefTitle(text) {
    if (!text || typeof text !== 'string') return ''
    const s = text.trim()
    const idx = s.indexOf('"')
    if (idx > 0) return s.slice(0, idx).trim()
    return s
}

/**
 * 清理已损坏的参考来源片段（支持纯文本/markdown 和 HTML）
 */
export function stripBrokenReference(text) {
    if (!text || typeof text !== 'string') return text
    text = text.replace(/([^"<]+)"\s*title="点击查看文档详情"\s*>\s*([^"<]*?)(?=\d+\.|"\s*title=|\s*<\/span>|$)/g, (_, p1) => p1 + '\n')
    text = text.replace(/([^"<]+)"\s*title="点击查看文档详情"\s*>/g, '$1')
    text = text.replace(/([^&<]+)&quot;\s*title=&quot;点击查看文档详情&quot;\s*&gt;\s*([^&]*?)(?=\s*\d+\.\s|&quot;\s*title=|$)/g, '$1')
    return text
}

function removeBrokenReferenceHtml(html) {
    return stripBrokenReference(html)
}

/**
 * 从 markdown 中移除「参考来源」列表（由外部卡片区块渲染，正文不再展示）
 */
export function removeRefListFromMarkdown(md) {
    if (!md || typeof md !== 'string') return md
    const refBlockRe = /(?:^|\n)(?:---\s*)?\*{0,2}\s*(?:参考来源|引用来源)\s*[：:]\s*\*{0,2}\s*\n((?:[ \t]*\d+[\.．]\s*[^\n]+\n?)+)/gm
    let out = md.replace(refBlockRe, '\n')
    out = out.replace(
        /(?:^|\n)(?:---\s*)?\*{0,2}\s*(?:参考来源|引用来源)\s*[：:]\s*\*{0,2}\s*(\d+[\.．]\s*[^\n]+(?:\n[ \t]*\d+[\.．]\s*[^\n]+)*)/gm,
        '\n'
    )
    return out
}

/**
 * 批量评测评分：去掉正文末尾附着的「参考来源 / 引用来源 / 联网参考来源」块
 */
export function stripReferenceAppendicesFromMarkdown(md) {
    if (!md || typeof md !== 'string') return md
    let out = removeRefListFromMarkdown(md)
    out = out.replace(
        /(?:^|\n)\s*---\s*\n\s*联网参考来源\s*[：:]\s*\n(?:[ \t]*\d+[\.．]\s*[^\n]+\n?)+/gm,
        '\n'
    )
    out = out.replace(
        /(?:^|\n)\s*联网参考来源\s*[：:]\s*\n(?:[ \t]*\d+[\.．]\s*[^\n]+\n?)+/gm,
        '\n'
    )
    return out.replace(/\n{3,}/g, '\n\n').replace(/[ \t]+\n/g, '\n').trimEnd()
}

/**
 * 在渲染后的 HTML 中插入可点击的参考来源链接
 */
export function replaceReferencesInHtml(html, references, options = {}) {
    const titleToDocIdMap = buildTitleToDocIdMap(references)
    const preserveRefList = options.preserveRefList === true

    html = removeBrokenReferenceHtml(html)

    html = unwrapReferenceFromCodeBlocks(html)

    const refListPatterns = [
        /(?:参考来源|引用来源)[：:]\s*(?:<br\s*\/?>|\n)\s*((?:\s*\d+[\.．]\s*[^<\n]+(?:<br\s*\/?>|\n)?\s*)+)/gi,
        /<p[^>]*>(?:参考来源|引用来源)[：:]\s*<\/p>\s*<ol[^>]*>[\s\S]*?<\/ol>/gi,
        /<p[^>]*>(?:参考来源|引用来源)[：:](?:<br\s*\/?>)?\s*((?:\s*\d+[\.．]\s*[^<]+(?:<br\s*\/?>)?\s*)+)<\/p>/gi,
        /<p[^>]*>\s*<strong[^>]*>(?:参考来源|引用来源)[：:]\s*<\/strong>\s*<\/p>\s*<ol[^>]*>[\s\S]*?<\/ol>/gi,
        /<p[^>]*>\s*<strong[^>]*>(?:参考来源|引用来源)[：:]\s*<\/strong>\s*(?:<br\s*\/?>\s*)*((?:\s*\d+[\.．]\s*[^<]+(?:<br\s*\/?>\s*)?)+)\s*<\/p>/gi,
        /<strong[^>]*>(?:参考来源|引用来源)[：:]\s*<\/strong>\s*(?:<br\s*\/?>)\s*((?:\s*\d+[\.．]\s*[^<]+(?:<br\s*\/?>)?\s*)+)/gi,
        // Vditor 常把每条参考渲染为独立 <p>1. xxx</p>，标题行与条目分离
        /(?:<hr[^>]*>\s*)?(?:<p[^>]*>\s*(?:<strong[^>]*>)?(?:参考来源|引用来源)[：:]\s*(?:<\/strong>)?\s*<\/p>\s*)+((?:<p[^>]*>\s*\d+[\.．]\s*[^<]*<\/p>\s*)+)/gi
    ]
    if (!preserveRefList) {
        refListPatterns.forEach(p => { html = html.replace(p, '') })
        // 聊天正文不内联 reference-link（由下方 ref-cards 展示）；避免 refListItemRe 误匹配标题内嵌序号（如「工艺1.偏移 2.抛料」）
        return stripBrokenReference(html)
    }

    if (Object.keys(titleToDocIdMap).length === 0) return html
    const rawTitles = Object.keys(titleToDocIdMap).filter(k => /[\u4e00-\u9fa5\w]/.test(k))

    const refListItemRe = /(\d+\.\s*)([^<\s][^<]*?)(?=<br\s*\/?>|<\/p>|<\/li>|\n|$)/gi
    html = html.replace(refListItemRe, (match, prefix, docTitle) => {
        if (match.includes('reference-link')) return match
        const title = docTitle.trim().replace(/<[^>]+>/g, '')
        const docId = findDocumentId(title, titleToDocIdMap)
        if (docId) {
            return `${prefix}<span class="reference-link" data-doc-id="${docId}" data-doc-title="${escapeHtml(title)}" title="点击查看文档详情">${escapeHtml(title)}</span>`
        }
        return match
    })
    html = html.replace(/<li>([^<]*?)<\/li>/gi, (match, content) => {
        if (content.includes('reference-link')) return match
        const title = content.trim().replace(/<[^>]+>/g, '')
        const docId = findDocumentId(title, titleToDocIdMap)
        if (docId) {
            return `<li><span class="reference-link" data-doc-id="${docId}" data-doc-title="${escapeHtml(title)}" title="点击查看文档详情">${escapeHtml(title)}</span></li>`
        }
        return match
    })

    rawTitles.forEach(title => {
        const escaped = title.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
        const pattern = new RegExp(`(《${escaped}》|${escaped})`, 'g')
        html = html.replace(pattern, (match) => {
            if (match.includes('reference-link')) return match
            const docId = titleToDocIdMap[title]
            if (!docId) return match
            const display = match.replace(/^《|》$/g, '')
            return `<span class="reference-link" data-doc-id="${docId}" data-doc-title="${escapeHtml(display)}" title="点击查看文档详情">${escapeHtml(display)}</span>`
        })
    })

    return html
}

/** 常见图片扩展名（路径末尾，可带 query/hash） */
const IMAGE_URL_PATH_EXT = /\.(png|jpe?g|gif|webp|bmp|svg|ico)(\?[^\s#]*)?(#.*)?$/i

/**
 * 判断 URL 是否指向图片资源（含 data:image/）
 */
export function isLikelyImageUrl (url) {
  if (!url || typeof url !== 'string') return false
  const u = url.trim()
  if (!u) return false
  if (/^data:image\//i.test(u)) return true
  let path = u
  try {
    path = decodeURIComponent(u.split('#')[0].split('?')[0])
  } catch (e) {
    path = u.split('#')[0].split('?')[0]
  }
  return IMAGE_URL_PATH_EXT.test(path)
}

export function normalizeUrlForCompare (u) {
  if (!u) return ''
  try {
    return decodeURIComponent(String(u).trim())
  } catch (e) {
    return String(u).trim()
  }
}

/**
 * 修复模型输出中 ](http:// 与 URL 主体被换行拆开的情况，恢复完整 ![](url) / [](url)。
 */
export function repairSplitMarkdownUrlParentheses (md) {
  if (!md || typeof md !== 'string') return md
  return preprocessOutsideCodeBlocks(md, (segment) => {
    let s = segment
    // ](http://<换行>host/...png) → 去掉协议后的换行/空白
    s = s.replace(/(\(\s*https?:\/\/)\s*\n+\s*/gi, '$1')
    // ![alt](<含换行的 url>) → 压平 URL 内空白
    s = s.replace(/!\[([^\]]*)\]\(\s*((?:https?:\/\/)[\s\S]*?)\)/gi, (match, alt, rawUrl) => {
      const url = String(rawUrl).replace(/[\r\n\t ]+/g, '')
      if (!/^https?:\/\//i.test(url)) return match
      return `![${alt}](${url})`
    })
    // [text](<含换行的 url>) 且为图片地址 → 转为图片语法（跳过已是 ![ 的图片）
    s = s.replace(/\[([^\]]+)\]\(\s*((?:https?:\/\/)[\s\S]*?)\)/gi, (match, text, rawUrl, offset, full) => {
      if (offset > 0 && full[offset - 1] === '!') return match
      const url = String(rawUrl).replace(/[\r\n\t ]+/g, '')
      if (!isLikelyImageUrl(url)) return match
      const t = String(text).trim()
      if (t === url || normalizeUrlForCompare(t) === normalizeUrlForCompare(url)) {
        return `![](${url})`
      }
      // 带描述 alt 的图片（如「入口图片(车头)」）保留 alt
      return `![${t}](${url})`
    })
    // 预处理重复叠加产生的 !![alt](url) → ![alt](url)
    s = s.replace(/!(?=!\[[^\]]*\]\(\s*https?:\/\/[^)]+\))/g, '')
    return s
  })
}

/**
 * 模型常输出纯图片 URL 或 [url](url)，Vditor 会渲染成 <a> 而非 <img>。
 * 在围栏外将此类 URL 转为 ![](url)，便于内联展示。
 */
export function preprocessMarkdownImageUrls (md) {
  if (!md || typeof md !== 'string') return md
  let s = repairSplitMarkdownUrlParentheses(md)
  return preprocessOutsideCodeBlocks(s, (segment) => {
    let s = segment
    // [text](href) 且 href 为图片：文本与 href 相同（或解码后相同）→ 图片语法（跳过已是 ![ 的）
    s = s.replace(/\[([^\]]+)\]\(\s*([^)]+?)\s*\)/g, (match, text, href, offset, full) => {
      if (offset > 0 && full[offset - 1] === '!') return match
      const h = href.trim()
      if (!isLikelyImageUrl(h)) return match
      const t = text.trim()
      if (t === h || normalizeUrlForCompare(t) === normalizeUrlForCompare(h)) {
        return `![](${h})`
      }
      return match
    })
    // GFM 表格单元格内的裸图片 URL
    s = s.replace(/(\|\s*)((?:https?:\/\/|\/\/)[^\s|<>[\]()]+)(\s*\|)/g, (match, before, url, after) => {
      const u = url.trim()
      return isLikelyImageUrl(u) ? `${before}![](${u})${after}` : match
    })
    // 独立一行的裸图片 URL
    s = s.replace(/^(\s*)((?:https?:\/\/|\/\/)[^\s<>\[\]|]+)(\s*)$/gm, (match, lead, url, trail) => {
      const u = url.trim()
      return isLikelyImageUrl(u) ? `${lead}![](${u})${trail}` : match
    })
    // 独立一行、仅 URL 片段 + 误留的右括号（上一行 ](http:// 被截断后的 orphan 行）
    s = s.replace(/^(\s*)((?:https?:\/\/)?[^\s|\[\]()]+?\.(?:png|jpe?g|gif|webp|bmp|svg|ico))\)(\s*)$/gim, (match, lead, url, trail) => {
      let u = url.trim()
      if (!/^https?:\/\//i.test(u)) u = 'http://' + u
      return isLikelyImageUrl(u) ? `${lead}![](${u})${trail}` : match
    })
    return s
  })
}

