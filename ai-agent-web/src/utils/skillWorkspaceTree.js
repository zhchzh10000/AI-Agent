/**
 * 技能工作区文件树（与 skillCenter create/detail 目录 Trie 一致）
 */

export function normVirtPath(path) {
  const p = String(path || '').trim().replace(/\\/g, '/')
  if (!p) return ''
  return p.startsWith('/') ? p : '/' + p
}

function fileItemToSource(f) {
  const p = normVirtPath(f.path)
  const segs = p.split('/').filter(Boolean)
  return {
    name: f.name || (segs.length ? segs[segs.length - 1] : 'file'),
    path: p,
    content: f.content != null ? f.content : ''
  }
}

export function isStandardWorkspaceState(st) {
  if (!st) return true
  return !(st.workspaceFiles && st.workspaceFiles.length)
}

function buildPathTrieAsTreeNodes(fileItems, pathPrefix) {
  const base = String(pathPrefix || '')
    .replace(/\\/g, '/')
    .replace(/\/+$/, '')
  const rootTrie = { _d: {}, _files: [] }
  for (const f of fileItems || []) {
    const p = normVirtPath(f.path)
    let rel = ''
    if (!base) {
      rel = p.replace(/^\/+/, '')
    } else if (p === base || p.startsWith(base + '/')) {
      rel = p === base ? '' : p.slice(base.length + 1)
    } else {
      continue
    }
    const parts = String(rel).split('/').filter(Boolean)
    if (!parts.length) continue
    let cur = rootTrie
    for (let i = 0; i < parts.length; i++) {
      const seg = parts[i]
      const isLast = i === parts.length - 1
      if (isLast) {
        cur._files.push({ seg, file: f })
      } else {
        if (!cur._d[seg]) cur._d[seg] = { _d: {}, _files: [] }
        cur = cur._d[seg]
      }
    }
  }
  return trieToElTreeChildren(rootTrie, base || '')
}

function trieToElTreeChildren(trie, cumPathForIds) {
  const children = []
  Object.keys(trie._d || {})
    .sort((a, b) => a.localeCompare(b))
    .forEach((d) => {
      const cum = cumPathForIds === '' ? '/' + d : cumPathForIds + '/' + d
      children.push({
        id: 'dir:' + cum,
        label: d,
        folder: true,
        path: cum,
        children: trieToElTreeChildren(trie._d[d], cum)
      })
    })
  ;(trie._files || [])
    .sort((a, b) => String(a.seg).localeCompare(String(b.seg)))
    .forEach(({ seg, file: fi }) => {
      children.push({
        id: fi.path || 'file:' + cumPathForIds + '/' + seg,
        label: fi.name || seg,
        folder: false,
        path: fi.path,
        content: fi.content != null ? fi.content : ''
      })
    })
  return children
}

/**
 * @param {object} st SkillWorkspaceState
 * @param {string} rootLabel 根节点展示名（一般为技能英文名或「工作区」）
 */
export function buildWorkspaceFileTree(st, rootLabel = '工作区') {
  if (!st) return []
  const skillMdNode = {
    id: 'skill-md',
    label: 'SKILL.md',
    folder: false,
    path: '/SKILL.md',
    content: st.skillMd || ''
  }
  if (!isStandardWorkspaceState(st)) {
    const items = (st.workspaceFiles || []).map(fileItemToSource)
    const children = buildPathTrieAsTreeNodes(items, '')
    children.push(skillMdNode)
    return [{ id: 'root', label: rootLabel, folder: true, children }]
  }
  const refChildren = buildPathTrieAsTreeNodes((st.refFiles || []).map(fileItemToSource), '/references')
  const scriptChildren = buildPathTrieAsTreeNodes((st.scriptFiles || []).map(fileItemToSource), '/scripts')
  const assetChildren = buildPathTrieAsTreeNodes((st.assetFiles || []).map(fileItemToSource), '/assets')
  return [
    {
      id: 'root',
      label: rootLabel,
      folder: true,
      children: [
        { id: 'folder-references', label: 'references', folder: true, path: '/references', children: refChildren },
        { id: 'folder-scripts', label: 'scripts', folder: true, path: '/scripts', children: scriptChildren },
        { id: 'folder-assets', label: 'assets', folder: true, path: '/assets', children: assetChildren },
        skillMdNode
      ]
    }
  ]
}

/** 默认仅展开根节点，二级及以下目录进入时收起 */
export function collectWorkspaceTreeExpandedKeys(treeData, standardLayout) {
  void treeData
  void standardLayout
  return ['root']
}

function emptyTrie() {
  return { _d: {}, _files: [] }
}

function ensureFolderPathInTrie(trie, folderPath) {
  const parts = normVirtPath(folderPath)
    .split('/')
    .filter(Boolean)
  if (!parts.length) return
  let cur = trie
  for (const seg of parts) {
    if (!cur._d[seg]) cur._d[seg] = emptyTrie()
    cur = cur._d[seg]
  }
}

function mergeTrieFromFiles(trie, fileItems) {
  for (const f of fileItems || []) {
    const p = normVirtPath(f.path)
    const parts = p.split('/').filter(Boolean)
    if (!parts.length) continue
    let cur = trie
    for (let i = 0; i < parts.length; i++) {
      const seg = parts[i]
      const isLast = i === parts.length - 1
      if (isLast) {
        cur._files.push({ seg, file: f })
      } else {
        if (!cur._d[seg]) cur._d[seg] = emptyTrie()
        cur = cur._d[seg]
      }
    }
  }
}

function applyInstanceFolderLabels(nodes, instanceMap) {
  if (!nodes || !nodes.length) return
  const skillsNode = nodes.find((n) => n.folder && n.label === 'skills')
  if (!skillsNode || !skillsNode.children) return
  skillsNode.children.forEach((node) => {
    if (!node.folder) return
    const path = normVirtPath(node.path)
    const m = path.match(/^\/skills\/([^/]+)$/)
    const key = m ? m[1] : node.label
    const inst = instanceMap && instanceMap[key]
    if (inst) {
      node.label = inst.displayName || inst.name || key
      node.instanceId = inst.instanceId
      node.catalogSkillId = inst.catalogSkillId
    }
  })
}

/**
 * 用户工作区根目录树（users/{user}/），合并空目录与文件路径。
 * @param {object} st 含 workspaceFiles、workspaceFolders
 * @param {string} rootLabel 根节点名（一般为用户昵称）
 * @param {object} instanceMap skills/{instanceId} -> 实例元数据
 */
export function buildUserRootWorkspaceTree(st, rootLabel = '工作区', instanceMap = {}) {
  if (!st) return []
  const trie = emptyTrie()
  const files = (st.workspaceFiles || []).map(fileItemToSource)
  mergeTrieFromFiles(trie, files)
  ;(st.workspaceFolders || []).forEach((fp) => ensureFolderPathInTrie(trie, fp))
  const children = trieToElTreeChildren(trie, '')
  applyInstanceFolderLabels(children, instanceMap)
  return [{ id: 'root', label: rootLabel, folder: true, children }]
}

/** 进入工作空间时仅展开根节点，二级目录默认收起 */
export function collectUserWorkspaceExpandedKeys(treeData) {
  void treeData
  return ['root']
}

/** 按关键词过滤工作区状态（路径 / 文件名），保留匹配文件的父级目录 */
export function filterUserWorkspaceState(st, keyword) {
  const k = (keyword || '').trim().toLowerCase()
  if (!k || !st) return st
  const matchedFiles = (st.workspaceFiles || []).filter((f) => {
    const parts = [f.name, f.path]
    return parts.some((p) => p && String(p).toLowerCase().includes(k))
  })
  const folderSet = new Set()
  matchedFiles.forEach((f) => {
    const parts = normVirtPath(f.path)
      .split('/')
      .filter(Boolean)
    if (parts.length > 1) {
      let cum = ''
      for (let i = 0; i < parts.length - 1; i++) {
        cum += '/' + parts[i]
        folderSet.add(cum)
      }
    }
  })
  ;(st.workspaceFolders || []).forEach((fp) => {
    const norm = normVirtPath(fp)
    if (norm.toLowerCase().includes(k)) {
      folderSet.add(norm)
    }
  })
  return {
    ...st,
    workspaceFiles: matchedFiles,
    workspaceFolders: Array.from(folderSet)
  }
}
