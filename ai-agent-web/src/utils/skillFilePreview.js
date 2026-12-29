/**
 * 工作台技能文件预览工具：
 * - 按扩展名识别 Markdown / 代码语言；
 * - 代码使用 highlight.js 高亮（按需注册语言，避免打进全量包）；
 * - Markdown 使用 marked 渲染，经 DOMPurify 清洗后再输出，防止用户上传文件中的脚本在审核页执行。
 */
import hljs from 'highlight.js/lib/highlight'
import bash from 'highlight.js/lib/languages/bash'
import cpp from 'highlight.js/lib/languages/cpp'
import css from 'highlight.js/lib/languages/css'
import diff from 'highlight.js/lib/languages/diff'
import dockerfile from 'highlight.js/lib/languages/dockerfile'
import go from 'highlight.js/lib/languages/go'
import ini from 'highlight.js/lib/languages/ini'
import java from 'highlight.js/lib/languages/java'
import javascript from 'highlight.js/lib/languages/javascript'
import json from 'highlight.js/lib/languages/json'
import kotlin from 'highlight.js/lib/languages/kotlin'
import lua from 'highlight.js/lib/languages/lua'
import makefile from 'highlight.js/lib/languages/makefile'
import markdown from 'highlight.js/lib/languages/markdown'
import php from 'highlight.js/lib/languages/php'
import python from 'highlight.js/lib/languages/python'
import ruby from 'highlight.js/lib/languages/ruby'
import rust from 'highlight.js/lib/languages/rust'
import scss from 'highlight.js/lib/languages/scss'
import sql from 'highlight.js/lib/languages/sql'
import swift from 'highlight.js/lib/languages/swift'
import typescript from 'highlight.js/lib/languages/typescript'
import xml from 'highlight.js/lib/languages/xml'
import yaml from 'highlight.js/lib/languages/yaml'
import DOMPurify from 'dompurify'
import { marked } from 'marked'

const LANGUAGE_MODULES = {
  bash,
  cpp,
  css,
  diff,
  dockerfile,
  go,
  ini,
  java,
  javascript,
  json,
  kotlin,
  lua,
  makefile,
  markdown,
  php,
  python,
  ruby,
  rust,
  scss,
  sql,
  swift,
  typescript,
  xml,
  yaml
}

Object.keys(LANGUAGE_MODULES).forEach((name) => {
  hljs.registerLanguage(name, LANGUAGE_MODULES[name])
})

/** Markdown 文件扩展名 */
const MARKDOWN_EXTS = new Set(['md', 'markdown'])

/** 扩展名 → highlight.js 语言名 */
const CODE_LANGUAGE_BY_EXT = {
  py: 'python',
  python: 'python',
  js: 'javascript',
  mjs: 'javascript',
  cjs: 'javascript',
  jsx: 'javascript',
  ts: 'typescript',
  tsx: 'typescript',
  json: 'json',
  ipynb: 'json',
  sh: 'bash',
  bash: 'bash',
  zsh: 'bash',
  yml: 'yaml',
  yaml: 'yaml',
  toml: 'ini',
  ini: 'ini',
  cfg: 'ini',
  conf: 'ini',
  properties: 'ini',
  java: 'java',
  kt: 'kotlin',
  kts: 'kotlin',
  go: 'go',
  rs: 'rust',
  sql: 'sql',
  html: 'xml',
  htm: 'xml',
  xml: 'xml',
  vue: 'xml',
  svg: 'xml',
  css: 'css',
  scss: 'scss',
  less: 'scss',
  dockerfile: 'dockerfile',
  diff: 'diff',
  patch: 'diff',
  md: 'markdown',
  markdown: 'markdown',
  c: 'cpp',
  h: 'cpp',
  cc: 'cpp',
  cpp: 'cpp',
  hpp: 'cpp',
  php: 'php',
  rb: 'ruby',
  swift: 'swift',
  lua: 'lua'
}

/** 取出小写扩展名（不含点） */
export function fileExt (path) {
  const name = String(path || '')
  const index = name.lastIndexOf('.')
  if (index < 0 || index === name.length - 1) return ''
  return name.substring(index + 1).toLowerCase()
}

/** 是否按 Markdown 渲染 */
export function isMarkdownPath (path) {
  return MARKDOWN_EXTS.has(fileExt(path))
}

/** 扩展名对应的 highlight.js 语言名；未知返回空串 */
export function codeLanguageOf (path) {
  const name = String(path || '')
  const base = name.substring(name.lastIndexOf('/') + 1).toLowerCase()
  // 无扩展名的常见配置文件按文件名识别
  if (base === 'dockerfile') return 'dockerfile'
  if (base === 'makefile') return 'makefile'
  return CODE_LANGUAGE_BY_EXT[fileExt(name)] || ''
}

function escapeHtml (text) {
  return String(text || '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;')
}

/** 高亮单段代码；语言未知时返回转义后的纯文本 */
function highlightText (code, language) {
  const lang = String(language || '').toLowerCase()
  if (lang && hljs.getLanguage(lang)) {
    try {
      return hljs.highlight(lang, code, true).value
    } catch (e) {
      return escapeHtml(code)
    }
  }
  return escapeHtml(code)
}

/**
 * 独立代码文件高亮。
 * @returns {{ html: string, language: string }}
 */
export function highlightSkillCode (code, path) {
  const language = codeLanguageOf(path)
  if (!language) {
    return { html: escapeHtml(code), language: '' }
  }
  return { html: highlightText(code, language), language }
}

/** 解析 Markdown 开头的 YAML frontmatter（仅处理简单的 key: value） */
export function splitFrontmatter (content) {
  // 去掉 BOM，避免文件首行是 --- 时被误判为正文
  const text = String(content || '').replace(/^\uFEFF/, '')
  const match = /^---[ \t]*\r?\n([\s\S]*?)\r?\n---[ \t]*(?:\r?\n|$)/.exec(text)
  if (!match) {
    return { meta: [], body: text }
  }
  const meta = []
  match[1].split(/\r?\n/).forEach((line) => {
    const trimmed = line.trim()
    if (!trimmed || trimmed.startsWith('#')) return
    const index = trimmed.indexOf(':')
    if (index <= 0) return
    const key = trimmed.substring(0, index).trim()
    let value = trimmed.substring(index + 1).trim()
    if (
      (value.startsWith('"') && value.endsWith('"')) ||
      (value.startsWith("'") && value.endsWith("'"))
    ) {
      value = value.substring(1, value.length - 1)
    }
    meta.push({ key, value })
  })
  return { meta, body: text.slice(match[0].length) }
}

/** 渲染后的 Markdown 里，把相对路径图片替换为占位文本，避免出现破图 */
function decorateMarkdownHtml (html) {
  const template = document.createElement('template')
  template.innerHTML = html
  template.content.querySelectorAll('a[href]').forEach((a) => {
    const href = (a.getAttribute('href') || '').trim()
    if (/^(https?:|\/\/|mailto:)/i.test(href)) {
      a.setAttribute('target', '_blank')
      a.setAttribute('rel', 'noopener noreferrer')
    }
  })
  template.content.querySelectorAll('img').forEach((img) => {
    const src = (img.getAttribute('src') || '').trim()
    if (/^(https?:|\/\/|data:image\/)/i.test(src)) return
    const alt = (img.getAttribute('alt') || '').trim()
    const placeholder = document.createElement('span')
    placeholder.className = 'sfp-image-placeholder'
    placeholder.textContent = alt ? `[图片：${alt}]` : '[图片]'
    img.replaceWith(placeholder)
  })
  return template.innerHTML
}

/**
 * 渲染技能 Markdown 文件。
 * @returns {{ html: string, meta: Array<{key: string, value: string}>, failed: boolean }}
 */
export function renderSkillMarkdown (content) {
  const { meta, body } = splitFrontmatter(content || '')
  let html = ''
  try {
    html = marked.parse(body, {
      gfm: true,
      breaks: false,
      highlight (code, lang) {
        return highlightText(code, lang)
      }
    })
  } catch (e) {
    return { html: '', meta, failed: true }
  }
  try {
    const clean = DOMPurify.sanitize(html, {
      ADD_ATTR: ['target', 'rel'],
      ALLOW_DATA_ATTR: false,
      FORBID_ATTR: ['style'],
      FORBID_TAGS: ['form', 'input', 'button', 'textarea', 'select', 'iframe', 'object', 'embed', 'style']
    })
    return { html: decorateMarkdownHtml(clean), meta, failed: false }
  } catch (e) {
    // 清洗失败时回退到源码视图，避免渲染异常导致整块空白
    return { html: '', meta, failed: true }
  }
}
