<template>
  <div>
    <el-upload
      :action="uploadUrl"
      :before-upload="handleBeforeUpload"
      :on-success="handleUploadSuccess"
      :on-error="handleUploadError"
      name="file"
      :show-file-list="false"
      :headers="headers"
      style="display: none"
      ref="upload"
      v-if="this.type == 'url'">
    </el-upload>
    <div
      class="editor"
      :class="{ 'editor--no-toolbar': toolbarPreset === 'none' }"
      ref="editor"
      :style="styles"
    ></div>
  </div>
</template>

<script>
import axios from "axios"
import Quill from "quill"
import "quill/dist/quill.core.css"
import "quill/dist/quill.snow.css"
import "quill/dist/quill.bubble.css"
import { getToken } from "@/utils/auth"
import {
  normalizeEditorContent,
  looksLikeMarkdown,
  markdownToHtml,
  isTrivialHtmlClipboard
} from "@/utils/editorMarkdown"

const FULL_TOOLBAR = [
  ["bold", "italic", "underline", "strike"],
  ["blockquote", "code-block"],
  [{ list: "ordered" }, { list: "bullet" }],
  [{ indent: "-1" }, { indent: "+1" }],
  [{ size: ["small", false, "large", "huge"] }],
  [{ header: [1, 2, 3, 4, 5, 6, false] }],
  [{ color: [] }, { background: [] }],
  [{ align: [] }],
  ["clean"],
  ["link", "image", "video"]
]

const IMAGE_ONLY_TOOLBAR = [["image"]]

export default {
  name: "Editor",
  props: {
    /* 编辑器的内容 */
    value: {
      type: String,
      default: "",
    },
    /* 高度 */
    height: {
      type: Number,
      default: null,
    },
    /* 最小高度 */
    minHeight: {
      type: Number,
      default: null,
    },
    /* 只读 */
    readOnly: {
      type: Boolean,
      default: false,
    },
    /* 上传文件大小限制(MB) */
    fileSize: {
      type: Number,
      default: 100,
    },
    /* 类型（base64格式、url格式） */
    type: {
      type: String,
      default: "url",
    },
    /** full=完整工具栏；image-only=仅图片；none=无工具栏（由外部按钮触发上传） */
    toolbarPreset: {
      type: String,
      default: "full",
      validator: (v) => ["full", "image-only", "none"].includes(v),
    },
  },
  data() {
    return {
      uploadUrl: process.env.VUE_APP_BASE_API + "/common/upload", // 上传的图片服务器地址
      headers: {
        Authorization: "Bearer " + getToken()
      },
      Quill: null,
      currentValue: "",
    }
  },
  computed: {
    styles() {
      let style = {}
      if (this.minHeight) {
        style.minHeight = `${this.minHeight}px`
      }
      if (this.height) {
        style.height = `${this.height}px`
      }
      return style
    }
  },
  watch: {
    value: {
      handler(val) {
        const raw = val === null || val === undefined ? "" : String(val)
        const normalized = normalizeEditorContent(raw)
        if (normalized !== this.currentValue) {
          this.currentValue = normalized
          if (this.Quill) {
            this.Quill.clipboard.dangerouslyPasteHTML(this.currentValue || "")
          }
        }
        // Markdown 源码转成 HTML 后回写父组件，便于保存为富文本
        if (normalized && raw && normalized !== raw) {
          this.$emit("input", normalized)
        }
      },
      immediate: true,
    },
  },
  mounted() {
    this.init()
  },
  beforeDestroy() {
    if (this.Quill && this.Quill.root && this._boundImageClick) {
      this.Quill.root.removeEventListener('click', this._boundImageClick)
    }
    this.Quill = null
  },
  methods: {
    buildQuillOptions() {
      const modules = this.toolbarPreset === "none"
        ? { toolbar: false }
        : {
          toolbar: this.toolbarPreset === "image-only" ? IMAGE_ONLY_TOOLBAR : FULL_TOOLBAR
        }
      return {
        theme: "snow",
        bounds: document.body,
        debug: "warn",
        modules,
        placeholder: "请输入内容",
        readOnly: this.readOnly,
      }
    },
    /** 供移动端自定义「插入图片」按钮调用 */
    openImageUpload() {
      if (this.type !== "url" || !this.$refs.upload) return
      const input = this.$refs.upload.$children && this.$refs.upload.$children[0]
        && this.$refs.upload.$children[0].$refs
        && this.$refs.upload.$children[0].$refs.input
      if (input) {
        input.click()
      }
    },
    init() {
      const editor = this.$refs.editor
      this.Quill = new Quill(editor, this.buildQuillOptions())
      // 如果设置了上传地址则自定义图片上传事件（无工具栏时由 openImageUpload 触发）
      if (this.type == 'url') {
        const toolbar = this.Quill.getModule('toolbar')
        if (toolbar) {
          toolbar.addHandler('image', (value) => {
            if (value) {
              this.$refs.upload.$children[0].$refs.input.click()
            } else {
              this.Quill.format('image', false)
            }
          })
        }
        this.Quill.root.addEventListener('paste', this.handlePasteCapture, true)
        // 添加拖拽上传支持
        this.Quill.root.addEventListener('drop', this.handleDrop, true)
        this.Quill.root.addEventListener('dragover', (e) => e.preventDefault())
      }
      this.Quill.clipboard.dangerouslyPasteHTML(this.currentValue || "")
      this.Quill.on("text-change", (delta, oldDelta, source) => {
        const html = this.$refs.editor.children[0].innerHTML
        const text = this.Quill.getText()
        const quill = this.Quill
        this.currentValue = html
        this.$emit("input", html)
        this.$emit("on-change", { html, text, quill })
      })
      this.Quill.on("text-change", (delta, oldDelta, source) => {
        this.$emit("on-text-change", delta, oldDelta, source)
      })
      this.Quill.on("selection-change", (range, oldRange, source) => {
        this.$emit("on-selection-change", range, oldRange, source)
      })
      this.Quill.on("editor-change", (eventName, ...args) => {
        this.$emit("on-editor-change", eventName, ...args)
      })
      // 图片点击放大预览
      this._boundImageClick = this.handleImageClick.bind(this)
      this.Quill.root.addEventListener('click', this._boundImageClick)
    },
    // 图片点击放大预览（传入 IMG 元素以解析 srcset / data-original 等高清地址）
    handleImageClick(e) {
      const target = e.target
      if (target && target.tagName === 'IMG') {
        e.preventDefault()
        e.stopPropagation()
        this.showImagePreview(target)
      }
    },
    _resolveEditorPreviewImgSrc (el) {
      if (!el || el.tagName !== 'IMG') return ''
      const ds = el.dataset || {}
      if (ds.originalSrc) return ds.originalSrc
      if (ds.original) return ds.original
      const srcset = el.getAttribute('srcset')
      if (srcset) {
        let bestUrl = ''
        let bestW = -1
        srcset.split(',').forEach(part => {
          const seg = part.trim().split(/\s+/).filter(Boolean)
          if (!seg.length) return
          const url = seg[0]
          const desc = seg[1] || ''
          const m = desc.match(/^(\d+)w$/i)
          const w = m ? parseInt(m[1], 10) : 0
          if (w > bestW) {
            bestW = w
            bestUrl = url
          }
        })
        if (bestUrl) return bestUrl
      }
      return el.currentSrc || el.src || ''
    },
    showImagePreview (srcOrImg) {
      const overlay = document.createElement('div')
      overlay.className = 'editor-image-preview-overlay'
      const inner = document.createElement('div')
      inner.className = 'editor-image-preview-inner'
      const img = document.createElement('img')
      const src = typeof srcOrImg === 'string'
        ? srcOrImg
        : this._resolveEditorPreviewImgSrc(srcOrImg)
      img.src = src || ''
      img.alt = '放大预览'
      img.className = 'editor-image-preview-img'
      img.decoding = 'async'
      inner.appendChild(img)
      const closeBtn = document.createElement('button')
      closeBtn.className = 'editor-image-preview-close'
      closeBtn.innerHTML = '<i class="el-icon-close"></i> 关闭'
      const hint = document.createElement('div')
      hint.className = 'editor-image-preview-hint'
      hint.textContent = 'PC: 滚轮缩放，拖拽移动 | 移动端: 双指缩放，单指拖动'
      overlay.appendChild(inner)
      overlay.appendChild(hint)
      overlay.appendChild(closeBtn)
      let scale = 1
      let offsetX = 0
      let offsetY = 0
      let minScale = 1
      let maxScale = 8
      let baseFitRef = 1
      let isDragging = false
      let dragStartX = 0
      let dragStartY = 0
      let touchMode = ''
      let lastPinchDistance = 0
      let lastPinchMid = null
      let wheelTimer = null
      const clamp = (v, min, max) => Math.min(max, Math.max(min, v))
      const getPoint = (clientX, clientY) => {
        const rect = inner.getBoundingClientRect()
        return {
          x: clientX - rect.left - rect.width / 2,
          y: clientY - rect.top - rect.height / 2
        }
      }
      const applyTransform = () => {
        img.style.transform = `translate(${offsetX}px, ${offsetY}px) scale(${scale})`
        const zoomedIn = scale > baseFitRef + 0.0001
        img.style.cursor = zoomedIn ? (isDragging ? 'grabbing' : 'grab') : 'zoom-in'
      }
      const zoomAt = (clientX, clientY, nextScale) => {
        const targetScale = clamp(nextScale, minScale, maxScale)
        const p = getPoint(clientX, clientY)
        const ratio = targetScale / scale
        offsetX = p.x - (p.x - offsetX) * ratio
        offsetY = p.y - (p.y - offsetY) * ratio
        scale = targetScale
        if (scale <= baseFitRef + 0.0001) {
          offsetX = 0
          offsetY = 0
        }
        applyTransform()
      }
      const getTouchDistance = (t1, t2) => {
        const dx = t1.clientX - t2.clientX
        const dy = t1.clientY - t2.clientY
        return Math.hypot(dx, dy)
      }
      const getTouchMid = (t1, t2) => ({
        x: (t1.clientX + t2.clientX) / 2,
        y: (t1.clientY + t2.clientY) / 2
      })
      const onWheel = (e) => {
        e.preventDefault()
        if (wheelTimer) clearTimeout(wheelTimer)
        img.style.transition = 'transform 0.06s linear'
        const factor = Math.exp(-e.deltaY * 0.002)
        zoomAt(e.clientX, e.clientY, scale * factor)
        wheelTimer = setTimeout(() => {
          img.style.transition = ''
        }, 80)
      }
      const onMouseDown = (e) => {
        if (scale <= baseFitRef + 0.0001) return
        e.preventDefault()
        isDragging = true
        dragStartX = e.clientX - offsetX
        dragStartY = e.clientY - offsetY
        applyTransform()
      }
      const onMouseMove = (e) => {
        if (!isDragging) return
        e.preventDefault()
        offsetX = e.clientX - dragStartX
        offsetY = e.clientY - dragStartY
        applyTransform()
      }
      const onMouseUp = () => {
        isDragging = false
        applyTransform()
      }
      const onTouchStart = (e) => {
        if (e.touches.length === 2) {
          touchMode = 'pinch'
          lastPinchDistance = getTouchDistance(e.touches[0], e.touches[1])
          lastPinchMid = getTouchMid(e.touches[0], e.touches[1])
          return
        }
        if (e.touches.length === 1 && scale > baseFitRef + 0.0001) {
          touchMode = 'drag'
          dragStartX = e.touches[0].clientX - offsetX
          dragStartY = e.touches[0].clientY - offsetY
        }
      }
      const onTouchMove = (e) => {
        if (e.touches.length === 2) {
          e.preventDefault()
          const dist = getTouchDistance(e.touches[0], e.touches[1])
          const mid = getTouchMid(e.touches[0], e.touches[1])
          if (lastPinchDistance > 0) {
            const factor = dist / lastPinchDistance
            zoomAt(mid.x, mid.y, scale * factor)
          }
          if (lastPinchMid && scale > baseFitRef + 0.0001) {
            offsetX += mid.x - lastPinchMid.x
            offsetY += mid.y - lastPinchMid.y
            applyTransform()
          }
          lastPinchDistance = dist
          lastPinchMid = mid
          return
        }
        if (e.touches.length === 1 && touchMode === 'drag' && scale > baseFitRef + 0.0001) {
          e.preventDefault()
          offsetX = e.touches[0].clientX - dragStartX
          offsetY = e.touches[0].clientY - dragStartY
          applyTransform()
        }
      }
      const onTouchEnd = () => {
        if (scale <= baseFitRef + 0.0001) {
          offsetX = 0
          offsetY = 0
        }
        if (touchMode === 'pinch') {
          lastPinchDistance = 0
          lastPinchMid = null
        }
        if (touchMode !== 'pinch') touchMode = ''
        applyTransform()
      }
      const close = () => {
        document.removeEventListener('mousemove', onMouseMove)
        document.removeEventListener('mouseup', onMouseUp)
        document.removeEventListener('keydown', onKeyDown)
        inner.removeEventListener('wheel', onWheel)
        inner.removeEventListener('mousedown', onMouseDown)
        inner.removeEventListener('touchstart', onTouchStart)
        inner.removeEventListener('touchmove', onTouchMove)
        inner.removeEventListener('touchend', onTouchEnd)
        inner.removeEventListener('touchcancel', onTouchEnd)
        if (wheelTimer) clearTimeout(wheelTimer)
        document.body.removeChild(overlay)
        document.body.style.overflow = ''
      }
      const onKeyDown = (e) => {
        if (e.key === 'Escape') close()
      }
      inner.addEventListener('wheel', onWheel, { passive: false })
      inner.addEventListener('mousedown', onMouseDown)
      inner.addEventListener('touchstart', onTouchStart, { passive: true })
      inner.addEventListener('touchmove', onTouchMove, { passive: false })
      inner.addEventListener('touchend', onTouchEnd)
      inner.addEventListener('touchcancel', onTouchEnd)
      document.addEventListener('mousemove', onMouseMove)
      document.addEventListener('mouseup', onMouseUp)
      document.addEventListener('keydown', onKeyDown)
      closeBtn.onclick = close
      overlay.onclick = (e) => { if (e.target === overlay) close() }
      document.body.style.overflow = 'hidden'
      document.body.appendChild(overlay)
      img.style.opacity = '0'
      let layoutDone = false
      const applyNaturalLayout = () => {
        if (layoutDone) return
        const nw = img.naturalWidth
        const nh = img.naturalHeight
        if (!nw || !nh) {
          img.style.opacity = '1'
          applyTransform()
          return
        }
        layoutDone = true
        img.style.width = nw + 'px'
        img.style.height = nh + 'px'
        img.style.maxWidth = 'none'
        img.style.maxHeight = 'none'
        const applyFit = () => {
          const vw = window.innerWidth
          const isNarrow = vw <= 768
          const maxUpscale = isNarrow ? 10 : 8
          let cw = inner.clientWidth
          let ch = inner.clientHeight
          if (cw < 2 || ch < 2) {
            const padX = isNarrow ? 16 : 96
            const padBottom = isNarrow ? 132 : 200
            cw = Math.max(100, vw - padX * 2)
            ch = Math.max(100, window.innerHeight - padBottom)
          }
          const fitW = cw / nw
          const fitH = ch / nh
          let fitContain = Math.min(fitW, fitH, maxUpscale)
          fitContain *= 0.998
          const baseFit = fitContain
          baseFitRef = baseFit
          scale = baseFit
          minScale = Math.min(baseFit * 0.35, baseFit)
          maxScale = baseFit * 8
          offsetX = 0
          offsetY = 0
          img.style.opacity = '1'
          applyTransform()
        }
        requestAnimationFrame(() => {
          requestAnimationFrame(applyFit)
        })
      }
      img.onload = applyNaturalLayout
      img.onerror = () => {
        img.style.opacity = '1'
        applyTransform()
      }
      if (img.complete && img.naturalWidth > 0) {
        applyNaturalLayout()
      }
      applyTransform()
    },
    // 上传前校检格式和大小
    handleBeforeUpload(file) {
      const type = ["image/jpeg", "image/jpg", "image/png", "image/svg"]
      const isJPG = type.includes(file.type)
      // 检验文件格式
      if (!isJPG) {
        this.$message.error(`图片格式错误!`)
        return false
      }
      // 校检文件大小
      if (this.fileSize) {
        const isLt = file.size / 1024 / 1024 < this.fileSize
        if (!isLt) {
          this.$message.error(`上传文件大小不能超过 ${this.fileSize} MB!`)
          return false
        }
      }
      return true
    },
    handleUploadSuccess(res, file) {
      // 如果上传成功
      if (res.code == 200) {
        // 获取富文本组件实例
        let quill = this.Quill
        // 获取光标所在位置
        let length = quill.getSelection().index
        // 插入图片  res.url为服务器返回的图片地址
        quill.insertEmbed(length, "image", process.env.VUE_APP_BASE_API + res.fileName)
        // 调整光标到最后
        quill.setSelection(length + 1)
      } else {
        this.$message.error("图片插入失败")
      }
    },
    handleUploadError() {
      this.$message.error("图片插入失败")
    },
    // 拖拽图片处理
    handleDrop(e) {
      e.preventDefault()
      e.stopPropagation()
      
      const files = e.dataTransfer?.files
      if (!files || files.length === 0) return
      
      for (let i = 0; i < files.length; i++) {
        const file = files[i]
        if (file.type.indexOf('image') !== -1) {
          this.insertImage(file)
        }
      }
    },
    // 复制粘贴图片处理；纯文本 Markdown 粘贴时转为富文本回显
    handlePasteCapture(e) {
      const clipboard = e.clipboardData || window.clipboardData
      if (!clipboard) return

      // 1. 检查是否有独立的图片文件（截图、单独复制图片）
      if (clipboard.items) {
        for (let i = 0; i < clipboard.items.length; i++) {
          const item = clipboard.items[i]
          if (item.type.indexOf('image') !== -1) {
            e.preventDefault()
            const file = item.getAsFile()
            this.insertImage(file)
            return
          }
        }
      }
      
      // 2. 检查 RTF 数据（从 Word/WPS 复制的图文混合内容）
      const rtfData = clipboard.getData('text/rtf')
      if (rtfData) {
        const images = this.extractImagesFromRtf(rtfData)
        if (images.length > 0) {
          // 先让默认粘贴发生（保持原始格式），延迟后再替换图片
          this.pendingImages = images
          setTimeout(() => {
            this.replaceLocalImages()
          }, 100)
          return
        }
      }
      
      // 3. 纯文本 Markdown → HTML（避免以源码形式回显）
      const plainText = clipboard.getData('text/plain')
      const htmlData = clipboard.getData('text/html')
      if (
        plainText &&
        looksLikeMarkdown(plainText) &&
        (!htmlData || isTrivialHtmlClipboard(htmlData, plainText))
      ) {
        e.preventDefault()
        e.stopPropagation()
        const html = markdownToHtml(plainText)
        const quill = this.Quill
        if (!quill || !html) return
        const range = quill.getSelection(true)
        const index = range ? range.index : quill.getLength()
        quill.clipboard.dangerouslyPasteHTML(index, html, 'user')
        return
      }

      // 4. 检查 HTML 数据（从飞书等软件复制的图文内容）
      if (htmlData) {
        // 延迟处理，让默认粘贴先发生
        setTimeout(() => {
          this.replaceExternalImages()
        }, 200)
      }
    },
    // 替换本地图片为上传后的图片
    replaceLocalImages() {
      if (!this.pendingImages || this.pendingImages.length === 0) return
      
      const quill = this.Quill
      const delta = quill.getContents()
      
      const imagePositions = []
      
      // 查找所有需要替换的图片位置
      let index = 0
      delta.ops.forEach(op => {
        if (op.insert && op.insert.image) {
          const src = op.insert.image
          // 匹配无效图片：本地文件路径、//:0、或非 http 开头的
          const isInvalid = src.startsWith('file:') || 
                           src.startsWith('//:') || 
                           src === '//:0' ||
                           (!src.startsWith('http') && !src.startsWith('data:'))
          if (isInvalid) {
            imagePositions.push(index)
          }
        }
        index += (typeof op.insert === 'string') ? op.insert.length : 1
      })
      
      const images = this.pendingImages
      this.pendingImages = null
      
      if (imagePositions.length === 0) {
        images.forEach(file => {
          this.insertImage(file)
        })
        return
      }
      
      // 串行上传并替换图片（等待每个完成后再处理下一个）
      this.uploadAndReplaceSequentially(images, imagePositions, 0)
    },
    // 串行上传并替换图片
    async uploadAndReplaceSequentially(images, positions, index) {
      
      if (index >= images.length || index >= positions.length) {
        return
      }
      
      const file = images[index]
      
      const formData = new FormData()
      formData.append("file", file)
      
      try {
        const res = await axios.post(this.uploadUrl, formData, { 
          headers: { 
            "Content-Type": "multipart/form-data", 
            Authorization: this.headers.Authorization 
          } 
        })
        
        if (res.data && res.data.code == 200) {
          const quill = this.Quill
          const imgUrl = process.env.VUE_APP_BASE_API + res.data.fileName
          
          // 重新查找当前第一个无效图片的位置
          const delta = quill.getContents()
          let currentPos = -1
          let idx = 0
          for (const op of delta.ops) {
            if (op.insert && op.insert.image) {
              const src = op.insert.image
              const isInvalid = src.startsWith('//:') || src === '//:0' || 
                               (!src.startsWith('http') && !src.startsWith('data:') && !src.startsWith('/prod-api'))
              if (isInvalid) {
                currentPos = idx
                break
              }
            }
            idx += (typeof op.insert === 'string') ? op.insert.length : 1
          }
          
          if (currentPos >= 0) {
            quill.deleteText(currentPos, 1)
            quill.insertEmbed(currentPos, "image", imgUrl)
          } else {
          }
        }
      } catch (err) {
      }
      await this.uploadAndReplaceSequentially(images, positions, index + 1)
    },
    // 从 RTF 中提取图片
    extractImagesFromRtf(rtf) {
      const images = []
      const regex = /(pngblip|jpegblip)\s*(?:\{\\\*\\blipuid\s*[a-f0-9]+\})?[\s]*([0-9a-fA-F]+)/gi
      let match
      
      while ((match = regex.exec(rtf)) !== null) {
        try {
          const type = match[1].toLowerCase()
          const hex = match[2]
        
          // 至少需要 100 字节的数据（200 个十六进制字符）
          if (hex.length < 200) continue
          
          // 十六进制转字节数组
          const bytes = new Uint8Array(hex.length / 2)
          for (let i = 0; i < hex.length; i += 2) {
            bytes[i / 2] = parseInt(hex.substr(i, 2), 16)
          }
          
          // 验证文件头
          // PNG: 89 50 4E 47 0D 0A 1A 0A
          // JPEG: FF D8 FF
          const isPng = bytes[0] === 0x89 && bytes[1] === 0x50 && bytes[2] === 0x4E && bytes[3] === 0x47
          const isJpeg = bytes[0] === 0xFF && bytes[1] === 0xD8 && bytes[2] === 0xFF
          
          if (!isPng && !isJpeg) {
            // console.log('文件头不匹配，跳过。头部:', bytes[0].toString(16), bytes[1].toString(16), bytes[2].toString(16))
            continue
          }
          
          const mimeType = isJpeg ? 'image/jpeg' : 'image/png'
          const ext = isJpeg ? 'jpg' : 'png'
          const file = new File([bytes], `paste_${Date.now()}_${images.length}.${ext}`, { type: mimeType })
          images.push(file)
        } catch (err) {
        }
      }
      return images
    },
    // 上传图片
    insertImage(file) {
      const formData = new FormData()
      formData.append("file", file)
      axios.post(this.uploadUrl, formData, { 
        headers: { 
          "Content-Type": "multipart/form-data", 
          Authorization: this.headers.Authorization 
        } 
      }).then(res => {
        if (res.data && res.data.code == 200) {
          const quill = this.Quill
          const length = quill.getLength()
          const imgUrl = process.env.VUE_APP_BASE_API + res.data.fileName
          quill.insertEmbed(length - 1, "image", imgUrl)
          quill.setSelection(length)
        } else {
          this.$message.error("图片插入失败")
        }
      }).catch((err) => {
        this.$message.error("图片上传失败")
      })
    },
    // 替换外部图片（从飞书等软件粘贴的图片）
    async replaceExternalImages() {
      const quill = this.Quill
      const delta = quill.getContents()
      const baseUrl = process.env.VUE_APP_BASE_API
      
      // 收集所有外部图片的位置和 URL
      const externalImages = []
      let index = 0
      
      delta.ops.forEach(op => {
        if (op.insert && op.insert.image) {
          const src = op.insert.image
          // 判断是否为外部图片：不是本服务器的 http 图片
          const isExternal = src.startsWith('http') && 
                            !src.startsWith(baseUrl) && 
                            !src.includes(window.location.host)
          if (isExternal) {
            externalImages.push({ index, src })
          }
        }
        index += (typeof op.insert === 'string') ? op.insert.length : 1
      })
      
      if (externalImages.length === 0) return
      
      // 串行处理每个外部图片
      for (const imgInfo of externalImages) {
        await this.uploadExternalImage(imgInfo.src)
      }
    },
    // 上传外部图片（通过后端代理下载）
    async uploadExternalImage(imageUrl) {
      try {
        // 调用后端代理接口下载并保存图片
        const res = await axios.get(
          process.env.VUE_APP_BASE_API + '/common/link',
          { 
            params: { link: imageUrl },
            headers: { Authorization: this.headers.Authorization } 
          }
        )
        
        if (res.data && res.data.code == 200) {
          const newUrl = process.env.VUE_APP_BASE_API + res.data.fileName
          // 替换编辑器中的图片 src
          this.replaceImageSrc(imageUrl, newUrl)
        }
      } catch (err) {
        console.warn('外部图片上传失败:', imageUrl, err)
      }
    },
    // 替换编辑器中的图片 src
    replaceImageSrc(oldSrc, newSrc) {
      const quill = this.Quill
      const delta = quill.getContents()
      
      let index = 0
      for (const op of delta.ops) {
        if (op.insert && op.insert.image === oldSrc) {
          quill.deleteText(index, 1)
          quill.insertEmbed(index, 'image', newSrc)
          return
        }
        index += (typeof op.insert === 'string') ? op.insert.length : 1
      }
    }
  }
}
</script>

<style>
.editor, .ql-toolbar {
  white-space: pre-wrap !important;
  line-height: normal !important;
}

.editor.editor--no-toolbar .ql-toolbar {
  display: none !important;
}

.editor.editor--no-toolbar .ql-container {
  border-top: none;
}
.quill-img {
  display: none;
}
.ql-snow .ql-tooltip[data-mode="link"]::before {
  content: "请输入链接地址:";
}
.ql-snow .ql-tooltip.ql-editing a.ql-action::after {
  border-right: 0px;
  content: "保存";
  padding-right: 0px;
}
.ql-snow .ql-tooltip[data-mode="video"]::before {
  content: "请输入视频地址:";
}
.ql-snow .ql-picker.ql-size .ql-picker-label::before,
.ql-snow .ql-picker.ql-size .ql-picker-item::before {
  content: "14px";
}
.ql-snow .ql-picker.ql-size .ql-picker-label[data-value="small"]::before,
.ql-snow .ql-picker.ql-size .ql-picker-item[data-value="small"]::before {
  content: "10px";
}
.ql-snow .ql-picker.ql-size .ql-picker-label[data-value="large"]::before,
.ql-snow .ql-picker.ql-size .ql-picker-item[data-value="large"]::before {
  content: "18px";
}
.ql-snow .ql-picker.ql-size .ql-picker-label[data-value="huge"]::before,
.ql-snow .ql-picker.ql-size .ql-picker-item[data-value="huge"]::before {
  content: "32px";
}
.ql-snow .ql-picker.ql-header .ql-picker-label::before,
.ql-snow .ql-picker.ql-header .ql-picker-item::before {
  content: "文本";
}
.ql-snow .ql-picker.ql-header .ql-picker-label[data-value="1"]::before,
.ql-snow .ql-picker.ql-header .ql-picker-item[data-value="1"]::before {
  content: "标题1";
}
.ql-snow .ql-picker.ql-header .ql-picker-label[data-value="2"]::before,
.ql-snow .ql-picker.ql-header .ql-picker-item[data-value="2"]::before {
  content: "标题2";
}
.ql-snow .ql-picker.ql-header .ql-picker-label[data-value="3"]::before,
.ql-snow .ql-picker.ql-header .ql-picker-item[data-value="3"]::before {
  content: "标题3";
}
.ql-snow .ql-picker.ql-header .ql-picker-label[data-value="4"]::before,
.ql-snow .ql-picker.ql-header .ql-picker-item[data-value="4"]::before {
  content: "标题4";
}
.ql-snow .ql-picker.ql-header .ql-picker-label[data-value="5"]::before,
.ql-snow .ql-picker.ql-header .ql-picker-item[data-value="5"]::before {
  content: "标题5";
}
.ql-snow .ql-picker.ql-header .ql-picker-label[data-value="6"]::before,
.ql-snow .ql-picker.ql-header .ql-picker-item[data-value="6"]::before {
  content: "标题6";
}
.ql-snow .ql-picker.ql-font .ql-picker-label::before,
.ql-snow .ql-picker.ql-font .ql-picker-item::before {
  content: "标准字体";
}
.ql-snow .ql-picker.ql-font .ql-picker-label[data-value="serif"]::before,
.ql-snow .ql-picker.ql-font .ql-picker-item[data-value="serif"]::before {
  content: "衬线字体";
}
.ql-snow .ql-picker.ql-font .ql-picker-label[data-value="monospace"]::before,
.ql-snow .ql-picker.ql-font .ql-picker-item[data-value="monospace"]::before {
  content: "等宽字体";
}

/* 图片点击放大预览 overlay（全局，挂载到 body） */
.editor-image-preview-overlay {
  position: fixed;
  inset: 0;
  z-index: 9999;
  background: rgba(0, 0, 0, 0.9);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 48px;
  box-sizing: border-box;
  cursor: pointer;
}
@media (max-width: 768px) {
  .editor-image-preview-overlay {
    padding: 12px 12px 20px;
  }
  .editor-image-preview-hint {
    font-size: 12px;
    padding: 0 8px;
  }
  .editor-image-preview-close {
    margin-top: 10px;
    padding: 10px 20px;
    font-size: 15px;
  }
}
.editor-image-preview-inner {
  flex: 1;
  min-width: 0;
  min-height: 0;
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: auto;
  -webkit-overflow-scrolling: touch;
  touch-action: none;
  user-select: none;
}
/* 尺寸由 JS 按 naturalWidth/Height 设置，仅用 transform 缩放，避免 CSS 压图后再放大发糊 */
.editor-image-preview-inner img.editor-image-preview-img {
  display: block;
  max-width: none;
  max-height: none;
  width: auto;
  height: auto;
  object-fit: contain;
  cursor: zoom-in;
  transform-origin: center center;
  will-change: transform;
  backface-visibility: hidden;
  -webkit-backface-visibility: hidden;
}
.editor-image-preview-hint {
  color: rgba(255, 255, 255, 0.85);
  font-size: 13px;
  line-height: 1.5;
  margin-top: 6px;
  text-align: center;
}
.editor-image-preview-close {
  margin-top: 16px;
  padding: 8px 24px;
  font-size: 14px;
  color: #fff;
  background: rgba(255, 255, 255, 0.2);
  border: 1px solid rgba(255, 255, 255, 0.4);
  border-radius: 6px;
  cursor: pointer;
  flex-shrink: 0;
}
.editor-image-preview-close:hover {
  background: rgba(255, 255, 255, 0.3);
}
/* 编辑器内图片可点击提示 */
.ql-editor img {
  cursor: pointer;
}
.ql-editor img:hover {
  outline: 2px solid rgba(64, 158, 255, 0.6);
  outline-offset: 2px;
}
</style>
