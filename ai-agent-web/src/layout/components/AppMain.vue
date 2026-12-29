<template>
  <section class="app-main" :class="{ 'app-main--skill-fill': isSkillUseRoute }">
    <transition name="fade-transform" mode="out-in" @after-enter="pruneAgentChatCache">
      <keep-alive ref="agentChatKeepAlive" :include="cachedViews">
        <router-view v-if="!$route.meta.link" :key="key" />
      </keep-alive>
    </transition>
    <iframe-toggle />
    <copyright />
  </section>
</template>

<script>
import { Notification } from "element-ui"
import copyright from "./Copyright/index"
import iframeToggle from "./IframeToggle/index"

export default {
  name: 'AppMain',
  components: { iframeToggle, copyright },
  data() {
    return {
      // 最多缓存多少个智能体对话实例；运行中的实例不会被淘汰
      agentChatCacheLimit: Math.max(1, Number(process.env.VUE_APP_AGENT_CHAT_CACHE_LIMIT || 3))
    }
  },
  computed: {
    cachedViews() {
      const views = this.$store.state.tagsView.cachedViews || []
      // 本布局未挂载 TagsView 时 cachedViews 可能一直为空；智能体对话必须常驻缓存，
      // 否则切到技能管理等页面会触发 beforeDestroy 中断正在执行的 SSE。
      return views.includes('agentChat') ? views : [...views, 'agentChat']
    },
    key() {
      const rawPath = this.$route.path || ''
      // 统一去掉末尾斜杠，避免 /agentChat 与 /agentChat/ 被当成两个缓存实例
      const p = rawPath.length > 1 ? rawPath.replace(/\/+$/, '') : rawPath
      if (p === '/agentChat' || p.startsWith('/agentChat/') || p === '/public/chat') {
        // 每个智能体保留独立实例：切走时任务继续跑，切回可恢复实时进度
        return p + '::' + this.agentChatInstanceKey(this.$route)
      }
      return p
    },
    /** 技能使用页：router-view 根节点需参与纵向 flex；路由名兜底 path（防止 keep-alive/命名异常） */
    isSkillUseRoute() {
      const n = this.$route.name
      const p = this.$route.path || ''
      // skillCenter 独立 create/detail 仍排除；partner settings 子页已嵌套在布局内滚动
      if (n === 'SkillCreate' || n === 'SkillDetail') {
        return false
      }
      return n === 'SkillUse' || n === 'Partner' || n === 'PartnerUse' || n === 'PartnerSettings'
        || n === 'PartnerSettingsSkills' || n === 'PartnerSkillCreate' || n === 'PartnerSkillDetail'
        || n === 'agentChat'
        || /\/skillCenter\/use(?:\/|$)/.test(p)
        || /^\/partner\/?$/.test(p)
        || /^\/partner\/use\//.test(p)
        || /^\/partner\/settings(?:\/|$)/.test(p)
        || /^\/agentChat(?:\/|$)/.test(p)
    }
  },
  watch: {
    $route() {
      this.addIframe()
      this.$nextTick(this.pruneAgentChatCache)
      // out-in 过渡约 500ms，新实例挂载后再执行一次 LRU 淘汰
      if (this._agentChatPruneTimer) clearTimeout(this._agentChatPruneTimer)
      this._agentChatPruneTimer = setTimeout(() => {
        this._agentChatPruneTimer = null
        this.pruneAgentChatCache()
      }, 650)
    }
  },
  mounted() {
    this.addIframe()
    window.addEventListener('agent-chat-run-finished', this.onAgentChatRunFinished)
    window.addEventListener('agent-chat-background-complete', this.onAgentChatBackgroundComplete)
    this.$nextTick(this.pruneAgentChatCache)
  },
  beforeDestroy() {
    if (this._agentChatPruneTimer) {
      clearTimeout(this._agentChatPruneTimer)
      this._agentChatPruneTimer = null
    }
    window.removeEventListener('agent-chat-run-finished', this.onAgentChatRunFinished)
    window.removeEventListener('agent-chat-background-complete', this.onAgentChatBackgroundComplete)
  },
  methods: {
    agentChatInstanceKey(route) {
      const q = (route && route.query) || {}
      const pick = (v) => (Array.isArray(v) ? v[0] : v)
      const id = pick(q.id)
      const uniqueKey = pick(q.uniqueKey)
      if (id != null && String(id) !== '') return 'id-' + String(id)
      if (uniqueKey != null && String(uniqueKey) !== '') return 'key-' + String(uniqueKey)
      return 'default'
    },
    addIframe() {
      const { name } = this.$route
      if (name && this.$route.meta.link) {
        this.$store.dispatch('tagsView/addIframeView', this.$route)
      }
    },
    _findAgentChatKeepAlive() {
      const ref = this.$refs.agentChatKeepAlive
      if (ref && ref.cache && Array.isArray(ref.keys)) return ref
      // keep-alive 是抽象组件，不进入 $refs/$children，需从 vnode 树兜底查找
      const candidates = []
      const seen = new Set()
      const walk = (vnode, depth) => {
        if (!vnode || seen.has(vnode) || depth > 12) return
        seen.add(vnode)
        const instance = vnode.componentInstance
        if (instance && instance.cache && Array.isArray(instance.keys)) {
          candidates.push(instance)
        }
        if (instance && instance._vnode) walk(instance._vnode, depth + 1)
        if (Array.isArray(vnode.children)) {
          vnode.children.forEach(child => walk(child, depth + 1))
        }
      }
      walk(this._vnode, 0)
      return candidates.find(ka => Object.keys(ka.cache).some(key => {
        const vnode = ka.cache[key]
        const instance = vnode && vnode.componentInstance
        return instance && instance.$options && instance.$options.name === 'agentChat'
      })) || candidates[0] || null
    },
    _hasActiveAgentRun(instance) {
      return !!(instance && Array.isArray(instance.streamingSessionIds) && instance.streamingSessionIds.length > 0)
    },
    /** 按 LRU 淘汰空闲智能体实例；运行中的实例不淘汰，允许临时超过上限 */
    pruneAgentChatCache() {
      const ka = this._findAgentChatKeepAlive()
      if (!ka) return
      const entries = []
      for (const key of ka.keys.slice()) {
        const vnode = ka.cache[key]
        const instance = vnode && vnode.componentInstance
        if (instance && instance.$options && instance.$options.name === 'agentChat') {
          entries.push({ key, instance })
        }
      }
      const limit = Math.max(1, Number(this.agentChatCacheLimit) || 3)
      let excess = entries.length - limit
      if (excess <= 0) return
      for (const entry of entries) {
        if (excess <= 0) break
        if (entry.instance._isActivated) continue
        if (this._hasActiveAgentRun(entry.instance)) continue
        try {
          if (typeof ka.pruneCacheEntry === 'function') {
            ka.pruneCacheEntry(entry.key)
          } else {
            // Vue 2.6 的 pruneCacheEntry 是 render 内部闭包，这里按同样语义手动淘汰
            const cached = ka.cache[entry.key]
            if (cached && cached.componentInstance) {
              cached.componentInstance.$destroy()
            }
            ka.cache[entry.key] = null
            const idx = ka.keys.indexOf(entry.key)
            if (idx !== -1) ka.keys.splice(idx, 1)
          }
          excess -= 1
        } catch (e) {
          console.warn('[AppMain] 淘汰智能体缓存失败', entry.key, e)
        }
      }
    },
    onAgentChatRunFinished() {
      this.$nextTick(this.pruneAgentChatCache)
    },
    onAgentChatBackgroundComplete(event) {
      const d = (event && event.detail) || {}
      Notification({
        title: '后台任务已完成',
        message: (d.agentName || '智能体') + '：' + (d.sessionTitle || '会话'),
        type: 'success',
        duration: 5000,
        position: 'bottom-right'
      })
    }
  }
}
</script>

<style lang="scss" scoped>
.app-main {
  /* 50= navbar  50  */
  min-height: calc(100vh - 50px);
  width: 100%;
  position: relative;
  overflow: hidden;
}

.fixed-header + .app-main {
  overflow-y: auto;
  scrollbar-gutter: auto;
  height: calc(100vh - 50px);
  min-height: 0px;
  /* 隐藏滚动条，保留滚轮/触控滑动 */
  scrollbar-width: none;
  -ms-overflow-style: none;
}

.fixed-header + .app-main::-webkit-scrollbar {
  width: 0;
  height: 0;
  display: none;
}

.app-main:has(.copyright) {
  padding-bottom: 36px;
}

.fixed-header + .app-main {
  margin-top: 50px;
}

/*
 * 技能「使用技能」页：主区域作为 flex 容器。
 * 不能用 `.fixed-header + .app-main`：关闭「固定 Header」时导航外层无 .fixed-header，整条选择器不匹配，等于样式从未生效。
 */
section.app-main.app-main--skill-fill {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  min-height: 0;
  /* 不要用 overflow:hidden：会把整块底部（含输入区）裁掉；外层滚动由 layout/main-container 约束 */
}

section.app-main.app-main--skill-fill > :first-child {
  flex: 1 1 0%;
  min-height: 0;
  min-width: 0;
  /* 切勿 overflow:hidden：会裁掉整块底部（含输入条）；滚动交给 .su-messages-wrap */
}

.hasTagsView {
  .app-main {
    /* 84 = navbar + tags-view = 50 + 34 */
    min-height: 100%;
  }

  .fixed-header + .app-main {
    height: 100%;
  }

  /* 技能使用页：勿用 height:100%（与 margin-top:50px 叠加会裁切视口底边）；改为显式视口高度 */
  .fixed-header + section.app-main.app-main--skill-fill {
    height: calc(100vh - 50px);
    max-height: calc(100vh - 50px);
    min-height: 0;
    box-sizing: border-box;
    /* 纵向滚动只发生在 .su-messages-wrap，避免与外层 app-main 双滚动叠加 */
    overflow-y: hidden;
    overflow-x: hidden;
  }
}

/* 移动端fixed-header优化 */
@media screen and (max-width: 991px) {
  .fixed-header + .app-main {
    padding-bottom: max(60px, calc(constant(safe-area-inset-bottom) + 40px));
    padding-bottom: max(60px, calc(env(safe-area-inset-bottom) + 40px));
    overscroll-behavior-y: none;
  }

  .hasTagsView .fixed-header + .app-main {
    padding-bottom: max(60px, calc(constant(safe-area-inset-bottom) + 40px));
    padding-bottom: max(60px, calc(env(safe-area-inset-bottom) + 40px));
    overscroll-behavior-y: none;
  }
}

@supports (-webkit-touch-callout: none) {
  @media screen and (max-width: 991px) {
    .fixed-header + .app-main {
      padding-bottom: max(17px, calc(constant(safe-area-inset-bottom) + 10px));
      padding-bottom: max(17px, calc(env(safe-area-inset-bottom) + 10px));
      height: calc(100svh - 50px);
      height: calc(100dvh - 50px);
    }

    .hasTagsView .fixed-header + .app-main {
      padding-bottom: max(17px, calc(constant(safe-area-inset-bottom) + 10px));
      padding-bottom: max(17px, calc(env(safe-area-inset-bottom) + 10px));
      height: calc(100svh - 84px);
      height: calc(100dvh - 84px);
    }
  }
}
</style>

<style lang="scss">
::-webkit-scrollbar {
  width: 6px;
  height: 6px;
}

::-webkit-scrollbar-track {
  background-color: #f1f1f1;
}

::-webkit-scrollbar-thumb {
  background-color: #c0c0c0;
  border-radius: 3px;
}
</style>
