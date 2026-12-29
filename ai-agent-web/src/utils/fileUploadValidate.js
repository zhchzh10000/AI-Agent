/**
 * 前端上传内容级校验工具
 *  - 拒绝 Office 临时/锁文件（~$ 开头，如 ~$xxx.docx）
 *  - 拒绝 GIF（知识库文档不需要动图，且 GIF 多为无文字动图）
 *  - 魔数校验：声明的扩展名必须与文件真实字节头匹配（防“把 .txt 改名成 .docx”之类的假文件）
 */

/** Office 临时锁文件：~$ 开头 */
export function isOfficeTempFile(name) {
  return /^~\$/.test(name || '')
}

/** GIF 文件 */
export function isGifFile(name) {
  return /\.gif$/i.test(name || '')
}

/** 读取文件头前 n 字节（返回 Uint8Array） */
export function getFileHead(file, n = 8) {
  return new Promise((resolve, reject) => {
    if (!file || typeof file.slice !== 'function') {
      resolve(new Uint8Array(0))
      return
    }
    const reader = new FileReader()
    reader.onload = () => resolve(new Uint8Array(reader.result || []))
    reader.onerror = () => reject(new Error('读取文件内容失败'))
    reader.readAsArrayBuffer(file.slice(0, n))
  })
}

/** 各扩展名的合法字节头（魔数）。无匹配规则的扩展名不校验内容。 */
const MAGIC_BY_EXT = {
  // OOXML / ZIP 家族
  docx: [0x50, 0x4b, 0x03, 0x04], // PK\x03\x04
  xlsx: [0x50, 0x4b, 0x03, 0x04],
  pptx: [0x50, 0x4b, 0x03, 0x04],
  zip:  [0x50, 0x4b, 0x03, 0x04],
  // OLE2 二进制
  doc:  [0xd0, 0xcf, 0x11, 0xe0, 0xa1, 0xb1, 0x1a, 0xe1],
  xls:  [0xd0, 0xcf, 0x11, 0xe0, 0xa1, 0xb1, 0x1a, 0xe1],
  ppt:  [0xd0, 0xcf, 0x11, 0xe0, 0xa1, 0xb1, 0x1a, 0xe1],
  // PDF
  pdf:  [0x25, 0x50, 0x44, 0x46], // %PDF
  // 图片
  jpg:  [0xff, 0xd8, 0xff],
  jpeg: [0xff, 0xd8, 0xff],
  png:  [0x89, 0x50, 0x4e, 0x47],
  bmp:  [0x42, 0x4d]
}

/** 按扩展名比对文件头字节是否匹配魔数 */
export function checkMagic(ext, bytes) {
  const magic = MAGIC_BY_EXT[(ext || '').toLowerCase()]
  if (!magic) return true // 无规则不拦截
  if (!bytes || bytes.length < magic.length) return false
  return magic.every((b, i) => bytes[i] === b)
}

/**
 * 校验单个上传文件：~$ 临时文件 + GIF + 魔数。
 * 返回 Promise<{ ok: boolean, msg?: string }>
 */
export async function validateUploadFile(file, opts = {}) {
  const name = (file && file.name) || ''
  const ext = (opts && opts.ext) || name.split('.').pop().toLowerCase()

  if (isOfficeTempFile(name)) {
    return { ok: false, msg: '检测到 Office 临时文件（~$ 开头），请勿上传' }
  }
  if (isGifFile(name) || ext === 'gif') {
    return { ok: false, msg: '不支持 GIF 格式，请上传文档或可识别文字的静态图片' }
  }
  try {
    const head = await getFileHead(file, 8)
    if (!checkMagic(ext, head)) {
      return { ok: false, msg: '文件内容与扩展名不符，可能已损坏或为改扩展名的假文件，请核实后重传' }
    }
  } catch (e) {
    return { ok: false, msg: (e && e.message) || '读取文件内容失败' }
  }
  return { ok: true }
}
