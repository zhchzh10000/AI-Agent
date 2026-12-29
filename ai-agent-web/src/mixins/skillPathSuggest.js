/**
 * SKILL.md 源码中 / 与 { 路径补全（与 create 第二步、detail 可编辑时共用）
 * 需实现：_pathSuggestScopeOk()；form.skillMd；isSkillMdActive；skillEditorMode；refFiles/scriptFiles/assetFiles/workspaceFlatFiles（含 path）
 */
export default {
  data() {
    return {
      pathSuggestOpen: false,
      pathSuggestList: [],
      pathSuggestIndex: 0,
      _pathSuggestCloseTimer: null,
      _pathSuggestTextarea: null,
      _pathSuggestInputHandler: null,
      _pathSuggestCompositionEndHandler: null
    }
  },
  beforeDestroy() {
    this.unbindPathSuggestNativeListeners()
    if (this._pathSuggestCloseTimer) {
      clearTimeout(this._pathSuggestCloseTimer)
    }
  },
  methods: {
    _pathSuggestScopeOk() {
      return true
    },
    pathSuggestContextActive() {
      return this.skillEditorMode === 'source' && this.isSkillMdActive && this._pathSuggestScopeOk()
    },
    getSkillMdTextarea() {
      const ref = this.$refs.skillMdInput
      if (!ref || !ref.$refs) {
        return null
      }
      return ref.$refs.textarea || null
    },
    bindPathSuggestNativeListeners() {
      this.unbindPathSuggestNativeListeners()
      if (!this.pathSuggestContextActive()) {
        return
      }
      this.$nextTick(() => {
        if (!this.pathSuggestContextActive()) {
          return
        }
        const ta = this.getSkillMdTextarea()
        if (!ta) {
          return
        }
        this._pathSuggestTextarea = ta
        const onInput = () => {
          this.syncPathSuggest()
        }
        const onCompEnd = () => {
          this.$nextTick(() => this.syncPathSuggest())
        }
        this._pathSuggestInputHandler = onInput
        this._pathSuggestCompositionEndHandler = onCompEnd
        ta.addEventListener('input', onInput, { passive: true })
        ta.addEventListener('compositionend', onCompEnd)
      })
    },
    unbindPathSuggestNativeListeners() {
      const ta = this._pathSuggestTextarea
      if (ta) {
        if (this._pathSuggestInputHandler) {
          ta.removeEventListener('input', this._pathSuggestInputHandler)
        }
        if (this._pathSuggestCompositionEndHandler) {
          ta.removeEventListener('compositionend', this._pathSuggestCompositionEndHandler)
        }
      }
      this._pathSuggestTextarea = null
      this._pathSuggestInputHandler = null
      this._pathSuggestCompositionEndHandler = null
    },
    isPathSuggestToken(token) {
      return !!token && (token[0] === '/' || token[0] === '{')
    },
    pathSuggestFilterPrefix(token) {
      if (!this.isPathSuggestToken(token)) {
        return null
      }
      if (token[0] === '/') {
        return token
      }
      let rest = token.slice(1)
      if (rest.endsWith('}')) {
        rest = rest.slice(0, -1)
      }
      if (rest === '') {
        return ''
      }
      if (!rest.startsWith('/')) {
        return '/' + rest
      }
      return rest
    },
    pathSuggestIsExactComplete(token, allPaths) {
      if (!token || !this.isPathSuggestToken(token)) {
        return false
      }
      if (token[0] === '/') {
        return allPaths.includes(token)
      }
      let inner = token.slice(1)
      if (inner.endsWith('}')) {
        inner = inner.slice(0, -1)
      }
      return !!inner && allPaths.includes(inner)
    },
    wordAtCursorLeft(text, pos) {
      if (pos < 0) {
        return { start: 0, token: '' }
      }
      const t = text == null ? '' : String(text)
      let s = pos
      while (s > 0) {
        const c = t[s - 1]
        if (/\s/.test(c)) {
          break
        }
        s--
      }
      return { start: s, token: t.slice(s, pos) }
    },
    allWorkspaceVirtualPaths() {
      const out = new Set()
      out.add('/SKILL.md')
      ;(this.refFiles || []).forEach((f) => {
        if (f && f.path) {
          out.add(f.path)
        }
      })
      ;(this.scriptFiles || []).forEach((f) => {
        if (f && f.path) {
          out.add(f.path)
        }
      })
      ;(this.assetFiles || []).forEach((f) => {
        if (f && f.path) {
          out.add(f.path)
        }
      })
      ;(this.workspaceFlatFiles || []).forEach((f) => {
        if (f && f.path) {
          out.add(f.path)
        }
      })
      return Array.from(out).sort((a, b) => a.localeCompare(b, 'en'))
    },
    syncPathSuggest() {
      if (!this.pathSuggestContextActive()) {
        this.pathSuggestOpen = false
        return
      }
      const el = this.getSkillMdTextarea()
      if (!el) {
        return
      }
      const text = el.value == null ? '' : String(el.value)
      const rawPos = el.selectionStart
      const pos = Math.min(
        text.length,
        Math.max(0, rawPos == null ? text.length : rawPos)
      )
      const { start, token } = this.wordAtCursorLeft(text, pos)
      if (!this.isPathSuggestToken(token)) {
        this.pathSuggestOpen = false
        return
      }
      const allPaths = this.allWorkspaceVirtualPaths()
      if (this.pathSuggestIsExactComplete(token, allPaths)) {
        this.pathSuggestOpen = false
        return
      }
      const prefix = this.pathSuggestFilterPrefix(token)
      if (prefix == null) {
        this.pathSuggestOpen = false
        return
      }
      const lower = prefix.toLowerCase()
      const filtered = allPaths
        .filter((p) => p.toLowerCase().startsWith(lower))
        .slice(0, 40)
      if (!filtered.length) {
        this.pathSuggestOpen = false
        return
      }
      this.pathSuggestList = filtered
      this.pathSuggestIndex = 0
      this.pathSuggestOpen = true
    },
    onSkillMdBlur() {
      if (this._pathSuggestCloseTimer) {
        clearTimeout(this._pathSuggestCloseTimer)
      }
      this._pathSuggestCloseTimer = setTimeout(() => {
        this._pathSuggestCloseTimer = null
        this.pathSuggestOpen = false
      }, 200)
    },
    onSkillMdKeydown(e) {
      if (!this.pathSuggestOpen || !this.pathSuggestList.length) {
        return
      }
      if (e.key === 'ArrowDown') {
        e.preventDefault()
        const n = this.pathSuggestList.length
        this.pathSuggestIndex = (this.pathSuggestIndex + 1) % n
      } else if (e.key === 'ArrowUp') {
        e.preventDefault()
        const n = this.pathSuggestList.length
        this.pathSuggestIndex = (this.pathSuggestIndex + n - 1) % n
      } else if (e.key === 'Enter' && !e.shiftKey) {
        e.preventDefault()
        this.insertPathFromSuggest(this.pathSuggestList[this.pathSuggestIndex])
      } else if (e.key === 'Escape') {
        e.preventDefault()
        this.pathSuggestOpen = false
      }
    },
    insertPathFromSuggest(p) {
      if (this._pathSuggestCloseTimer) {
        clearTimeout(this._pathSuggestCloseTimer)
        this._pathSuggestCloseTimer = null
      }
      const el = this.getSkillMdTextarea()
      if (!el) {
        return
      }
      const text = el.value == null ? '' : String(el.value)
      const rawEnd = el.selectionStart
      const end = Math.min(text.length, Math.max(0, rawEnd == null ? text.length : rawEnd))
      const { start, token } = this.wordAtCursorLeft(text, end)
      if (!this.isPathSuggestToken(token)) {
        this.pathSuggestOpen = false
        return
      }
      this.form.skillMd = text.slice(0, start) + p + text.slice(end)
      this.pathSuggestOpen = false
      this.$nextTick(() => {
        const ta = this.getSkillMdTextarea()
        if (ta) {
          const np = start + p.length
          ta.focus()
          ta.setSelectionRange(np, np)
        }
        this.syncPathSuggest()
      })
    }
  }
}
