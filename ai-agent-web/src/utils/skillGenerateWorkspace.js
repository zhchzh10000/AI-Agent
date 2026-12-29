/**
 * ??????????/know/skill/generate-skill-md??????? data.files ??????淶????
 * ?????????????????path / name / content?????? serverPath????
 *
 * @param {unknown} files
 * @returns {{ name: string, path: string, serverPath: string, content: string }[]}
 */
export function normalizeSkillGenerateFileItems(files) {
  if (!Array.isArray(files) || files.length === 0) return []
  const out = []
  for (let i = 0; i < files.length; i++) {
    const it = files[i]
    if (!it || it.path == null) continue
    let path = String(it.path).replace(/\\/g, '/').trim()
    if (!path.startsWith('/')) path = '/' + path
    const segs = path.split('/').filter(Boolean)
    const name =
      it.name != null && String(it.name).trim() !== ''
        ? String(it.name).trim()
        : segs.length
          ? segs[segs.length - 1]
          : 'file'
    out.push({
      name,
      path,
      serverPath: '',
      content: it.content != null ? String(it.content) : ''
    })
  }
  return out
}

/**
 * ?????????????·???????д path???????????????
 * @param {string} path
 * @returns {'ref'|'script'|'asset'|'other'}
 */
export function skillWorkspaceBucketForPath(path) {
  const p = typeof path === 'string' ? path : ''
  if (!p) return 'other'
  const norm = p.startsWith('/') ? p : '/' + p
  if (norm.startsWith('/references/')) return 'ref'
  if (norm.startsWith('/scripts/')) return 'script'
  if (norm.startsWith('/assets/')) return 'asset'
  return 'other'
}

/** 虚拟包根 SKILL.md（与详情页 isSkillMdPath 一致），应由 data.content 承载，忽略 files 内重复项 */
export function isSkillPackSkillMdVirtualPath(path) {
  if (path == null) return false
  let s = String(path).replace(/\\/g, '/').trim()
  if (!s.startsWith('/')) s = '/' + s
  return /^\/skill\.md$/i.test(s)
}
