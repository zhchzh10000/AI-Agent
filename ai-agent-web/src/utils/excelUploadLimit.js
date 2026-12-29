/** 聊天附件与知识库：Excel（.xls/.xlsx）单文件大小上限 */
export const EXCEL_MAX_BYTES = 1024 * 1024

export function isExcelFile (file) {
  const name = file && file.name ? String(file.name) : ''
  return /\.(xlsx|xls)$/i.test(name)
}

/** @returns {{ ok: boolean, msg?: string }} */
export function validateExcelSize (file, msg = 'Excel 文件大小不能超过 1MB') {
  if (!file || !isExcelFile(file)) return { ok: true }
  if (file.size <= EXCEL_MAX_BYTES) return { ok: true }
  return { ok: false, msg }
}
