/**
 * Frontend Excel (xlsx/xls) -> el-table data. Loads SheetJS from public/vendor/xlsx.full.min.js.
 * @see https://cdn.sheetjs.com/ (Apache-2.0)
 */

const SCRIPT_REL = 'vendor/xlsx.full.min.js'

let loadXlsxPromise = null

function publicBaseUrl() {
  if (typeof process !== 'undefined' && process.env && process.env.BASE_URL) {
    const b = String(process.env.BASE_URL)
    return b.endsWith('/') ? b : `${b}/`
  }
  return '/'
}

/**
 * @returns {Promise<typeof import('xlsx')>}
 */
export function loadXlsxLib() {
  if (typeof window !== 'undefined' && window.XLSX) {
    return Promise.resolve(window.XLSX)
  }
  if (loadXlsxPromise) return loadXlsxPromise
  loadXlsxPromise = new Promise((resolve, reject) => {
    if (typeof document === 'undefined') {
      reject(new Error('Cannot load sheet engine outside browser'))
      return
    }
    const src = `${publicBaseUrl()}${SCRIPT_REL}`
    const s = document.createElement('script')
    s.src = src
    s.async = true
    s.dataset.xlsxLib = 'sheetjs'
    s.onload = () => {
      if (typeof window !== 'undefined' && window.XLSX) {
        resolve(window.XLSX)
      } else {
        reject(new Error('Script loaded but global XLSX is missing'))
      }
    }
    s.onerror = () => {
      loadXlsxPromise = null
      reject(new Error(`Failed to load sheet engine: ${src}`))
    }
    document.head.appendChild(s)
  })
  return loadXlsxPromise
}

const DEFAULT_MAX_ROWS = 2000

function normalizeCell(v) {
  if (v == null || v === '') return ''
  if (typeof v === 'object' && v instanceof Date) {
    return v.toISOString().slice(0, 19).replace('T', ' ')
  }
  if (typeof v === 'object') {
    if (v != null && typeof v.toString === 'function') {
      const s = v.toString()
      if (s !== '[object Object]') return s
    }
    return ''
  }
  return String(v)
}

/** Resolve merge master (top-left) for (row, col); SheetJS !merges */
function mergeMasterRC(merges, row, col) {
  if (!Array.isArray(merges) || merges.length === 0) return { r: row, c: col }
  for (let i = 0; i < merges.length; i++) {
    const m = merges[i]
    if (!m || !m.s || !m.e) continue
    if (row >= m.s.r && row <= m.e.r && col >= m.s.c && col <= m.e.c) {
      return { r: m.s.r, c: m.s.c }
    }
  }
  return { r: row, c: col }
}

/**
 * Read display text from worksheet cell (handles merged headers, format_cell, w vs v).
 */
function cellDisplayTextFromSheet(ws, XLSX, row, col) {
  if (!ws || !XLSX || !XLSX.utils || typeof XLSX.utils.encode_cell !== 'function') {
    return ''
  }
  const merges = ws['!merges']
  const { r, c } = mergeMasterRC(merges, row, col)
  const addr = XLSX.utils.encode_cell({ r, c })
  const cell = ws[addr]
  if (!cell || cell.t === 'z') return ''

  if (typeof cell.w === 'string' && cell.w.trim() !== '') {
    return cell.w.trim()
  }

  if (typeof cell.h === 'string' && cell.h.trim() !== '') {
    const plain = cell.h.replace(/<[^>]*>/g, '').trim()
    if (plain !== '') return plain
  }

  const fmt = XLSX.utils.format_cell
  if (typeof fmt === 'function') {
    try {
      const s = fmt(cell)
      if (typeof s === 'string' && s.trim() !== '') return s.trim()
    } catch (_) {
      /* ignore */
    }
  }

  // inline rich text: concatenate text runs if present
  if (cell.r && Array.isArray(cell.r)) {
    let t = ''
    for (let i = 0; i < cell.r.length; i++) {
      const run = cell.r[i]
      if (run && run.t != null) t += String(run.t)
    }
    if (t.trim() !== '') return t.trim()
  }

  return normalizeCell(cell.v).trim()
}

/**
 * @param {ArrayBuffer} ab
 * @param {{ maxRowsPerSheet?: number }} [options]
 */
export async function parseExcelWorkbookToTables(ab, options = {}) {
  const XLSX = await loadXlsxLib()
  const maxRows = options.maxRowsPerSheet != null ? options.maxRowsPerSheet : DEFAULT_MAX_ROWS
  const wb = XLSX.read(ab, { type: 'array', cellDates: true, cellNF: true })
  const sheetNames = wb.SheetNames || []
  const columnsBySheet = {}
  const rowsBySheet = {}
  let truncated = false

  for (const name of sheetNames) {
    const ws = wb.Sheets[name]
    if (!ws) continue

    const range = ws['!ref'] ? XLSX.utils.decode_range(ws['!ref']) : null
    const colOffset = range ? range.s.c : 0
    const headerRow = range ? range.s.r : 0
    const colsFromRef = range ? range.e.c - range.s.c + 1 : 0

    const matrix = XLSX.utils.sheet_to_json(ws, { header: 1, defval: '', raw: false })
    const rowCount = matrix.length
    if (rowCount > maxRows) truncated = true
    const slice = matrix.slice(0, maxRows)
    const maxCol = slice.reduce((m, row) => Math.max(m, Array.isArray(row) ? row.length : 0), 0)
    const n = Math.max(maxCol, colsFromRef, 0)

    const headerSource = slice.length > 0 && n > 0 ? (Array.isArray(slice[0]) ? slice[0] : []) : []
    const bodyRows = slice.length > 1 ? slice.slice(1) : []

    const columns = Array.from({ length: n }, (_, i) => {
      const fromMatrix = normalizeCell(headerSource[i]).trim()
      const fromCell = cellDisplayTextFromSheet(ws, XLSX, headerRow, colOffset + i)
      const label = fromCell || fromMatrix || `\u5217 ${i + 1}`
      return {
        prop: `c${i}`,
        label,
        minWidth: Math.min(280, 88 + (i === 0 ? 24 : 0))
      }
    })

    const tableData = bodyRows.map((row) => {
      const o = {}
      const r = Array.isArray(row) ? row : []
      for (let i = 0; i < n; i++) {
        o[`c${i}`] = normalizeCell(r[i])
      }
      return o
    })
    columnsBySheet[name] = columns
    rowsBySheet[name] = tableData
  }

  return { sheetNames, columnsBySheet, rowsBySheet, truncated }
}
