/**
 * Markdown 转 Word (docx)
 * 使用 marked 解析 + docx 生成，避免 @mohtasham/md-to-docx 的 vfile/#minpath 兼容问题
 * 支持表格、Mermaid 图表（以图片嵌入）
 */
import { Document, Packer, Paragraph, TextRun, Table, TableRow, TableCell, HeadingLevel, ImageRun, AlignmentType, LineRuleType, BorderStyle, TableLayoutType, VerticalAlign, WidthType } from 'docx'
import { marked } from 'marked'
import { finalizeGfmMarkdown } from '@/utils/markdownPreview'
marked.setOptions({ gfm: true, breaks: true })

// 与 markdownPreview.removeRefListFromMarkdown 一致：含 **参考来源：**、行首空格序号
const REF_BLOCK_RE = /(?:^|\n)(?:---\s*)?\*{0,2}\s*(?:参考来源|引用来源)\s*[：:]\s*\*{0,2}\s*\n((?:[ \t]*\d+[\.．]\s*[^\n]+\n?)+)/gm

const PARA_SPACING = { spacing: { line: 360, lineRule: LineRuleType.AUTO } } // 1.5倍行距
const TABLE_FONT_SIZE = 18
const TABLE_CELL_MARGIN = { top: 80, bottom: 80, left: 120, right: 120 }
const TABLE_BORDER = { style: BorderStyle.SINGLE, size: 1, color: 'BFBFBF' }
const TABLE_BORDERS = {
  top: TABLE_BORDER,
  bottom: TABLE_BORDER,
  left: TABLE_BORDER,
  right: TABLE_BORDER,
  insideHorizontal: TABLE_BORDER,
  insideVertical: TABLE_BORDER
}
const TABLE_CELL_BORDERS = {
  top: TABLE_BORDER,
  bottom: TABLE_BORDER,
  left: TABLE_BORDER,
  right: TABLE_BORDER
}

const HEADING_MAP = {
  1: HeadingLevel.HEADING_1,
  2: HeadingLevel.HEADING_2,
  3: HeadingLevel.HEADING_3,
  4: HeadingLevel.HEADING_4,
  5: HeadingLevel.HEADING_5,
  6: HeadingLevel.HEADING_6
}

function getInlineText (tokens) {
  if (!tokens || !Array.isArray(tokens)) return ''
  return tokens.map(t => t.raw || t.text || '').join('')
}

/** 去除 raw 中的 markdown 标记，避免 **、*、` 等泄露到正文 */
function stripMarkdownFromRaw (raw, type) {
  if (!raw || typeof raw !== 'string') return raw
  let s = raw
  if (type === 'strong') {
    return s.replace(/^\*\*|\*\*$/g, '').replace(/^__|__$/g, '').replace(/\*\*([^*]+)\*\*/g, '$1').replace(/__([^_]+)__/g, '$1')
  }
  if (type === 'em') {
    return s.replace(/^\*|\*$/g, '').replace(/^_|_$/g, '').replace(/\*([^*]+)\*/g, '$1').replace(/_([^_]+)_/g, '$1')
  }
  return s.replace(/\*\*([^*]+)\*\*/g, '$1').replace(/__([^_]+)__/g, '$1').replace(/\*([^*]+)\*/g, '$1').replace(/_([^_]+)_/g, '$1').replace(/`([^`]+)`/g, '$1')
}

function getCellText (cell) {
  if (!cell) return ''
  if (typeof cell === 'string') return cell
  if (cell.tokens && Array.isArray(cell.tokens)) return cell.tokens.map(t => t.raw || t.text || '').join('')
  return cell.text || ''
}

function isPipeTableRowText (text) {
  if (!text || typeof text !== 'string') return false
  const t = text.trim()
  if (!t.startsWith('|') || !t.includes('|', 1)) return false
  return (t.match(/\|/g) || []).length >= 2
}

function parsePipeRowCells (text) {
  if (!isPipeTableRowText(text)) return null
  const t = text.trim()
  const inner = t.replace(/^\|/, '').replace(/\|\s*$/, '')
  return inner.split('|').map(s => s.trim())
}

function isSeparatorCells (cells) {
  return cells.length >= 2 && cells.every(c => /^:?-{3,}:?$/.test(String(c).replace(/\s+/g, '')))
}

/** 合并 marked 未识别为 table 的连续 | 行段落，与预览侧 GFM 修复互补 */
function coalesceAdjacentPipeTableTokens (tokens) {
  if (!Array.isArray(tokens) || tokens.length === 0) return tokens
  const out = []
  let i = 0
  while (i < tokens.length) {
    const token = tokens[i]
    if (token.type === 'paragraph') {
      const rowTexts = []
      let j = i
      while (j < tokens.length && tokens[j].type === 'paragraph') {
        const text = stripMarkdownFromRaw(getCellText({ tokens: tokens[j].tokens, text: tokens[j].text }))
        if (!isPipeTableRowText(text)) break
        rowTexts.push(text)
        j++
      }
      if (rowTexts.length >= 2) {
        const parsed = rowTexts.map(parsePipeRowCells).filter(Boolean)
        if (parsed.length >= 2) {
          let header = parsed[0]
          let bodyStart = 1
          if (parsed.length >= 2 && isSeparatorCells(parsed[1])) {
            bodyStart = 2
          }
          const rows = parsed.slice(bodyStart)
          if (header.length >= 2 && rows.length > 0) {
            out.push({
              type: 'table',
              header: header.map(text => ({ text })),
              rows: rows.map(cells => cells.map(text => ({ text })))
            })
            i = j
            continue
          }
        }
      }
    }
    out.push(token)
    i++
  }
  return out
}

function parseHtmlTable (html) {
  if (!html || typeof html !== 'string' || typeof DOMParser === 'undefined') return null
  if (!/<table[\s>]/i.test(html)) return null
  try {
    const doc = new DOMParser().parseFromString(html, 'text/html')
    const table = doc.querySelector('table')
    if (!table) return null
    const header = []
    const rows = []
    const thead = table.querySelector('thead')
    if (thead) {
      const tr = thead.querySelector('tr')
      if (tr) {
        tr.querySelectorAll('th, td').forEach(cell => header.push((cell.textContent || '').trim()))
      }
    }
    const trList = table.querySelectorAll('tbody tr')
    const dataRows = trList.length ? Array.from(trList) : Array.from(table.querySelectorAll('tr')).filter(tr => !thead || !thead.contains(tr))
    for (const tr of dataRows) {
      if (thead && tr.closest('thead')) continue
      const cells = []
      tr.querySelectorAll('th, td').forEach(cell => cells.push((cell.textContent || '').trim()))
      if (cells.length) rows.push(cells)
    }
    if (!header.length && rows.length > 0) {
      return { header: rows[0].map(text => ({ text })), rows: rows.slice(1).map(r => r.map(text => ({ text }))) }
    }
    if (!header.length && !rows.length) return null
    return { header: header.map(text => ({ text })), rows: rows.map(r => r.map(text => ({ text }))) }
  } catch (e) {
    return null
  }
}

function buildTableCell (cell, opts = {}) {
  const tableRunOpts = { size: TABLE_FONT_SIZE }
  const text = getCellText(cell)
  const runs = cell && cell.tokens ? inlineToTextRuns(cell.tokens, tableRunOpts) : []
  const paraChildren = runs.length ? runs : [new TextRun({ ...tableRunOpts, text: stripMarkdownFromRaw(text), bold: !!opts.bold })]
  return new TableCell({
    borders: TABLE_CELL_BORDERS,
    margins: TABLE_CELL_MARGIN,
    verticalAlign: VerticalAlign.CENTER,
    ...(opts.shading ? { shading: opts.shading } : {}),
    children: [new Paragraph({ ...PARA_SPACING, children: paraChildren })]
  })
}

function buildDocxTable (header, rows) {
  const bodyRows = rows || []
  const headerTexts = (header || []).map(getCellText)
  const bodyCellTexts = bodyRows.map(row => (row || []).map(getCellText))
  const colCount = Math.max(
    headerTexts.length,
    ...bodyCellTexts.map(r => r.length),
    0
  )
  if (colCount < 1) return null

  const tableRows = []
  if (headerTexts.length > 0) {
    const headerCells = []
    for (let c = 0; c < colCount; c++) {
      const text = headerTexts[c] != null ? headerTexts[c] : ''
      headerCells.push(buildTableCell(
        { text },
        { bold: true, shading: { fill: 'E7E6E6' } }
      ))
    }
    tableRows.push(new TableRow({ children: headerCells }))
  }

  for (const row of bodyCellTexts) {
    const cells = []
    for (let c = 0; c < colCount; c++) {
      const text = row[c] != null ? row[c] : ''
      cells.push(buildTableCell({ text }))
    }
    tableRows.push(new TableRow({ children: cells }))
  }

  if (tableRows.length === 0) return null
  return new Table({
    rows: tableRows,
    width: { size: 100, type: WidthType.PERCENTAGE },
    layout: TableLayoutType.FIXED,
    borders: TABLE_BORDERS,
    columnWidths: Array(colCount).fill(Math.floor(9000 / colCount))
  })
}

function inlineToTextRuns (tokens, runOpts = {}) {
  if (!tokens || !Array.isArray(tokens)) return []
  const runs = []
  for (const t of tokens) {
    const raw = t.raw || t.text || ''
    if (t.type === 'text') {
      if (raw) runs.push(new TextRun({ ...runOpts, text: raw }))
    } else if (t.type === 'strong') {
      const text = getInlineText(t.tokens) || stripMarkdownFromRaw(raw, 'strong')
      if (text) runs.push(new TextRun({ ...runOpts, text, bold: true }))
    } else if (t.type === 'em') {
      const text = getInlineText(t.tokens) || stripMarkdownFromRaw(raw, 'em')
      if (text) runs.push(new TextRun({ ...runOpts, text, italics: true }))
    } else if (t.type === 'codespan') {
      const text = raw.replace(/^`|`$/g, '')
      if (text) runs.push(new TextRun({ ...runOpts, text, font: 'Consolas', size: runOpts.size || 18 }))
    } else if (t.type === 'link') {
      const text = getInlineText(t.tokens) || t.text || t.href || ''
      if (text) runs.push(new TextRun({ ...runOpts, text }))
    } else if (t.type === 'br') {
      runs.push(new TextRun({ break: 1 }))
    } else if (raw) {
      runs.push(new TextRun({ ...runOpts, text: stripMarkdownFromRaw(raw) }))
    }
  }
  return runs
}

const LIST_INDENT_STEP = 360

function listItemToElements (item, ordered, index, diagramImages, mermaidIndex, indentLeft = 0) {
  const els = []
  const task = item.task
  const checked = item.checked
  let prefix = ordered ? `${index + 1}. ` : '• '
  if (task) prefix = (checked ? '[x] ' : '[ ] ') + prefix
  const tokens = item.tokens || []
  let firstContentDone = false
  const paraOpts = { ...PARA_SPACING }
  if (indentLeft > 0) paraOpts.indent = { left: indentLeft }
  for (const t of tokens) {
    if (t.type === 'list') {
      const nestedItems = t.items || []
      const subIndent = indentLeft + LIST_INDENT_STEP
      for (let j = 0; j < nestedItems.length; j++) {
        els.push(...listItemToElements(nestedItems[j], t.ordered, j, diagramImages, mermaidIndex, subIndent))
      }
    } else if (t.type === 'text' || t.type === 'paragraph') {
      const runs = t.tokens ? inlineToTextRuns(t.tokens) : []
      const text = runs.length ? '' : stripMarkdownFromRaw(t.raw || t.text || '')
      const itemPrefix = firstContentDone ? '' : prefix
      firstContentDone = true
      const children = runs.length ? [new TextRun(itemPrefix), ...runs] : [new TextRun(itemPrefix + text)]
      els.push(new Paragraph({ ...paraOpts, children }))
    } else {
      els.push(...tokenToElements(t, diagramImages, mermaidIndex))
    }
  }
  if (!firstContentDone && (item.text || '')) {
    els.push(new Paragraph({ ...paraOpts, children: [new TextRun(prefix + stripMarkdownFromRaw(item.text))] }))
  }
  return els
}

function tokenToElements (token, diagramImages, mermaidIndex) {
  const els = []
  if (token.type === 'heading') {
    const depth = token.depth || 1
    const rawText = (token.tokens && token.tokens.length)
      ? getInlineText(token.tokens)
      : (token.text || '')
    const text = stripMarkdownFromRaw(rawText)
    els.push(new Paragraph({
      ...PARA_SPACING,
      text,
      heading: HEADING_MAP[depth] || HeadingLevel.HEADING_1
    }))
  } else if (token.type === 'paragraph') {
    const runs = inlineToTextRuns(token.tokens || [])
    if (runs.length > 0) {
      els.push(new Paragraph({ ...PARA_SPACING, children: runs }))
    } else if (token.text) {
      els.push(new Paragraph({ ...PARA_SPACING, text: stripMarkdownFromRaw(token.text) }))
    }
  } else if (token.type === 'list') {
    const items = token.items || []
    for (let i = 0; i < items.length; i++) {
      const item = items[i]
      els.push(...listItemToElements(item, token.ordered, i, diagramImages, mermaidIndex))
    }
  } else if (token.type === 'table') {
    const table = buildDocxTable(token.header || [], token.rows || [])
    if (table) els.push(table)
  } else if (token.type === 'code') {
    const lang = (token.lang || '').toLowerCase()
    const isMermaid = lang === 'mermaid' || lang === 'flowchart'
    if (isMermaid && diagramImages && diagramImages[mermaidIndex.current] && diagramImages[mermaidIndex.current].data) {
      const img = diagramImages[mermaidIndex.current]
      const w = Math.min(img.width || 500, 600)
      const h = Math.min(img.height || 300, 450)
      els.push(new Paragraph({
        ...PARA_SPACING,
        children: [new ImageRun({
          type: 'png',
          data: img.data,
          transformation: { width: w, height: h }
        })],
        alignment: AlignmentType.CENTER
      }))
      mermaidIndex.current++
    } else {
      const code = token.text || ''
      els.push(new Paragraph({
        ...PARA_SPACING,
        children: [new TextRun({ text: code, font: 'Consolas', size: 18 })]
      }))
    }
  } else if (token.type === 'blockquote') {
    for (const t of token.tokens || []) {
      els.push(...tokenToElements(t, diagramImages, mermaidIndex))
    }
  } else if (token.type === 'hr') {
    els.push(new Paragraph({ ...PARA_SPACING, text: '—'.repeat(20) }))
  } else if (token.type === 'html') {
    const html = token.text || token.raw || ''
    const parsed = parseHtmlTable(html)
    if (parsed) {
      const table = buildDocxTable(parsed.header, parsed.rows)
      if (table) {
        els.push(table)
        return els
      }
    }
    els.push(new Paragraph({ ...PARA_SPACING, text: stripMarkdownFromRaw(html) }))
  } else if (token.type === 'space') {
    // skip
  } else if (token.raw || token.text) {
    els.push(new Paragraph({ ...PARA_SPACING, text: stripMarkdownFromRaw(token.raw || token.text || '') }))
  }
  return els
}

function removeRefBlockFromMarkdown (md) {
  if (!md || typeof md !== 'string') return md
  let out = md.replace(REF_BLOCK_RE, '\n')
  out = out.replace(
    /(?:^|\n)(?:---\s*)?\*{0,2}\s*(?:参考来源|引用来源)\s*[：:]\s*\*{0,2}\s*(\d+[\.．]\s*[^\n]+(?:\n[ \t]*\d+[\.．]\s*[^\n]+)*)/gm,
    '\n'
  )
  return out.trim()
}

function referencesToElements (references) {
  const els = []
  if (!references || !Array.isArray(references) || references.length === 0) return els
  els.push(new Paragraph({
    ...PARA_SPACING,
    text: '参考来源',
    heading: HeadingLevel.HEADING_2
  }))
  const refFontOpts = { size: TABLE_FONT_SIZE }
  references.forEach((ref, i) => {
    const name = (ref.documentName || ref.document_name || ref.fileName || ref.title || '').trim() || '未知文档'
    els.push(new Paragraph({
      ...PARA_SPACING,
      indent: { left: 360 },
      children: [new TextRun({ ...refFontOpts, text: `${i + 1}. ${name}` })]
    }))
  })
  return els
}

/**
 * 将 Markdown 转为 docx Document
 * @param {string} md - Markdown 文本
 * @param {Array<{data: ArrayBuffer|Uint8Array, width?: number, height?: number}>} [diagramImages] - Mermaid 等图表导出的 PNG 数据（按文档中 mermaid 块出现顺序）
 * @param {Array<{documentName?: string, document_name?: string, fileName?: string, title?: string}>} [references] - 参考来源列表
 * @returns {Document}
 */
export function markdownToDocument (md, diagramImages, references) {
  if (!md || typeof md !== 'string') {
    return new Document({ sections: [{ children: [new Paragraph('')] }] })
  }
  const content = finalizeGfmMarkdown(removeRefBlockFromMarkdown(md))
  let tokens = marked.lexer(content)
  tokens = coalesceAdjacentPipeTableTokens(tokens)
  const children = []
  const mermaidIndex = { current: 0 }
  for (const token of tokens) {
    const els = tokenToElements(token, diagramImages, mermaidIndex)
    children.push(...els)
  }
  if (children.length === 0) {
    children.push(new Paragraph({ ...PARA_SPACING, text: stripMarkdownFromRaw(content.trim()) || '' }))
  }
  children.push(...referencesToElements(references))
  return new Document({
    sections: [{ children }]
  })
}

/**
 * 将 Markdown 转为 docx Blob（用于下载）
 * @param {string} md - Markdown 文本
 * @param {Array<{data: ArrayBuffer|Uint8Array, width?: number, height?: number}>} [diagramImages] - Mermaid 图表 PNG 数据
 * @param {Array} [references] - 参考来源列表
 * @returns {Promise<Blob>}
 */
export async function markdownToDocxBlob (md, diagramImages, references) {
  const doc = markdownToDocument(md, diagramImages, references)
  return Packer.toBlob(doc)
}

const MermaidCDN = 'https://cdn.jsdelivr.net/npm/mermaid@11/dist/mermaid.min.js'

function loadMermaidScript () {
  if (typeof window !== 'undefined' && window.mermaid) return Promise.resolve(window.mermaid)
  const exist = document.querySelector('script[src*="mermaid"]')
  if (exist) {
    return new Promise((resolve) => {
      const check = () => (window.mermaid ? resolve(window.mermaid) : setTimeout(check, 50))
      check()
    })
  }
  return new Promise((resolve, reject) => {
    const script = document.createElement('script')
    script.src = MermaidCDN
    script.onload = () => {
      const m = window.mermaid
      if (m) {
        m.initialize({ securityLevel: 'loose', startOnLoad: false })
        resolve(m)
      } else reject(new Error('Mermaid 加载失败'))
    }
    script.onerror = () => reject(new Error('Mermaid 脚本加载失败'))
    document.head.appendChild(script)
  })
}

/**
 * 从 Mermaid 代码渲染为 PNG（DOM 无图时的兜底，通过 CDN 加载）
 * @param {string} code - mermaid/flowchart 代码
 * @returns {Promise<{data: ArrayBuffer, width: number, height: number} | null>}
 */
export async function mermaidCodeToPngBuffer (code) {
  if (!code || !code.trim()) return null
  try {
    const mermaid = await loadMermaidScript()
    const id = 'mermaid-export-' + Date.now() + '-' + Math.random().toString(36).slice(2)
    const { svg } = await mermaid.render(id, code.trim())
    if (!svg) return null
    return svgStringToPngBuffer(svg)
  } catch (e) {
    console.warn('Mermaid 渲染失败', e)
    return null
  }
}

function svgStringToPngBuffer (svgStrOrEl) {
  return new Promise((resolve, reject) => {
    try {
      const svgEl = typeof svgStrOrEl === 'string'
        ? (new DOMParser().parseFromString(svgStrOrEl, 'image/svg+xml')).querySelector('svg')
        : svgStrOrEl
      if (!svgEl) {
        reject(new Error('无 SVG'))
        return
      }
      const serializer = new XMLSerializer()
      let svgStr = typeof svgStrOrEl === 'string' ? svgStrOrEl : serializer.serializeToString(svgEl)
      const bbox = svgEl.getBBox ? svgEl.getBBox() : { width: 800, height: 400 }
      const vb = svgEl.viewBox && svgEl.viewBox.baseVal
      const intrinsicW = svgEl.width?.baseVal?.value || (vb && vb.width) || bbox.width || 800
      const intrinsicH = svgEl.height?.baseVal?.value || (vb && vb.height) || bbox.height || 400
      const exportScale = Math.max(2, 1200 / intrinsicW, 600 / intrinsicH)
      const w = Math.ceil(intrinsicW * exportScale)
      const h = Math.ceil(intrinsicH * exportScale)
      if (!svgStr.includes('xmlns=')) {
        svgStr = svgStr.replace(/<svg/, '<svg xmlns="http://www.w3.org/2000/svg"')
      }
      svgStr = svgStr.replace(/<svg([^>]*)>/i, (m, attrs) => {
        const a = attrs.replace(/\s(width|height)=["'][^"']*["']/gi, '')
        return `<svg${a} width="${w}" height="${h}">`
      })
      const img = new Image()
      img.onload = () => {
        const canvas = document.createElement('canvas')
        canvas.width = w
        canvas.height = h
        const ctx = canvas.getContext('2d')
        ctx.fillStyle = '#fff'
        ctx.fillRect(0, 0, w, h)
        ctx.drawImage(img, 0, 0, w, h)
        canvas.toBlob(blob => {
          if (!blob) {
            reject(new Error('生成 PNG 失败'))
            return
          }
          blob.arrayBuffer().then(buf => {
            resolve({ data: buf, width: 500, height: Math.round(500 * h / w) })
          }).catch(reject)
        }, 'image/png')
      }
      img.onerror = () => reject(new Error('SVG 转 PNG 失败'))
      img.src = 'data:image/svg+xml;base64,' + btoa(unescape(encodeURIComponent(svgStr)))
    } catch (e) {
      reject(e)
    }
  })
}

/**
 * 从 DOM 中的 diagram-wrap 元素将 SVG 转为 PNG ArrayBuffer
 * @param {Element} wrap - .diagram-wrap 元素
 * @returns {Promise<{data: ArrayBuffer, width: number, height: number}>}
 */
export function svgWrapToPngBuffer (wrap) {
  const svg = wrap && (
    wrap.querySelector('.diagram-inner .mermaid svg') ||
    wrap.querySelector('.diagram-inner svg') ||
    wrap.querySelector('.mermaid svg') ||
    wrap.querySelector('svg')
  )
  if (!svg) return Promise.reject(new Error('无 SVG'))
  return svgStringToPngBuffer(svg)
}
