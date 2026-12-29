<template>
  <div
    class="skill-use-fill"
    :class="{
      'skill-use-fill--workspace-max': skillWorkspaceExpanded,
      'is-publish-page': isPublishPage
    }"
    :style="skillUseFillOuterStyle"
  >
    <div
      class="skill-use-root agent-chat-page"
      :class="{ 'is-publish-page': isPublishPage }"
      v-loading="loadingDetail"
    >
    <div
      v-if="isPublishPage && !publishLoggedIn"
      class="su-publish-login-bar"
    >
      <span>使用此技能需先登录平台账号</span>
      <el-button type="primary" size="small" @click="goPublishLogin">登录</el-button>
    </div>
    <template v-if="skillUseReady">
      <div
        class="su-layout"
        :class="{ 'su-layout--sidebar-collapsed': sessionSidebarCollapsed }"
      >
        <!-- 左侧会话列表（与智能体聊天页同源：按用户隔离、服务端列表） -->
        <aside class="su-sidebar" v-loading="loadingSessions">
          <div class="su-sidebar-head">
            <el-button type="text" class="su-icon-btn" @click="goBack">
              <i class="el-icon-arrow-left" />
            </el-button>
            <h2 class="su-sidebar-title">会话历史</h2>
            <el-button
              type="text"
              class="su-icon-btn"
              title="新会话"
              :loading="createSessionSubmitting"
              :disabled="createSessionSubmitting"
              @click="createSession"
            >
              <i class="el-icon-plus" />
            </el-button>
          </div>
          <div class="su-search-wrap">
            <el-input
              v-model="searchQuery"
              size="small"
              placeholder="搜索会话..."
              clearable
              prefix-icon="el-icon-search"
              class="su-search-input"
            />
          </div>
          <div class="su-session-list">
            <div
              v-for="s in filteredSessions"
              :key="s.id"
              :class="['su-session-item', { 'is-active': s.id === currentSessionId }]"
              @click="onSessionClick(s.id)"
            >
              <div class="su-session-row">
                <div class="su-session-main">
                  <div class="su-session-title-line">
                    <i
                      :class="[
                        'el-icon-chat-line-round',
                        'su-msg-ico',
                        s.id === currentSessionId ? 'is-active' : ''
                      ]"
                    />
                    <h3 class="su-session-title">{{ s.title }}</h3>
                  </div>
                  <p class="su-session-meta">
                    {{
                      (s.messageCount != null ? s.messageCount : 0) > 0
                        ? `${s.messageCount} 条消息`
                        : '暂无消息'
                    }}
                  </p>
                </div>
                <button
                  type="button"
                  class="su-session-del"
                  @click.stop="deleteSession(s.id)"
                >
                  <i class="el-icon-delete" />
                </button>
              </div>
            </div>
          </div>
        </aside>

        <button
          type="button"
          class="su-sidebar-toggle"
          :class="{ 'su-sidebar-toggle--collapsed': sessionSidebarCollapsed }"
          :title="sessionSidebarCollapsed ? '展开会话历史' : '收起会话历史'"
          :aria-label="sessionSidebarCollapsed ? '展开会话历史' : '收起会话历史'"
          :aria-expanded="sessionSidebarCollapsed ? 'false' : 'true'"
          @click="sessionSidebarCollapsed = !sessionSidebarCollapsed"
        >
          <i :class="sessionSidebarCollapsed ? 'el-icon-d-arrow-right' : 'el-icon-d-arrow-left'" />
        </button>

        <!-- 右侧对话区 -->
        <div class="su-main">
          <header class="su-main-head">
            <button
              v-if="!isPublishPage"
              type="button"
              class="su-main-back-btn"
              :title="backNavTitle"
              :aria-label="backNavTitle"
              @click="goBack"
            >
              <i class="el-icon-arrow-left" />
            </button>
            <div class="su-head-brand">
              <img
                v-if="showSkillIconImage"
                :src="skillIconSrc"
                :alt="detail.name || ''"
                class="su-head-logo"
                @error="onSkillIconImgError"
              >
              <img
                v-else
                :src="skillPlaceholderLogo"
                alt=""
                class="su-head-logo su-head-logo--placeholder"
              >
              <div class="su-head-texts">
                <h1 class="su-head-title">{{ detail.displayName || '使用技能' }}</h1>
                <p class="su-head-desc" :title="(detail.description || '').trim() || undefined">{{ detail.description || '—' }}</p>
              </div>
            </div>
            <button
              type="button"
              class="su-workspace-max-btn"
              :title="skillWorkspaceExpanded ? '退出放大' : '放大工作区'"
              :aria-label="skillWorkspaceExpanded ? '退出放大工作区' : '放大工作区（聊天与画布）'"
              :aria-pressed="skillWorkspaceExpanded ? 'true' : 'false'"
              @click="skillWorkspaceExpanded = !skillWorkspaceExpanded"
            >
              <i :class="skillWorkspaceExpanded ? 'el-icon-copy-document' : 'el-icon-full-screen'" />
            </button>
          </header>

          <div class="su-messages-outer">
          <div
            ref="msgScroll"
            class="su-messages-wrap"
            v-loading="loadingMessages"
            @scroll.passive="handleSkillMessagesScroll"
          >
            <div class="su-messages-inner">
              <div
                v-if="currentMessages.length === 0 && !pendingUserMessageIds.length"
                class="su-empty"
              >
                <div class="su-empty-visual">
                  <img
                    v-if="showSkillIconImage"
                    :src="skillIconSrc"
                    alt=""
                    class="su-empty-icon"
                    @error="onSkillIconImgError"
                  >
                  <img
                    v-else
                    :src="skillPlaceholderLogo"
                    alt=""
                    class="su-empty-icon su-empty-icon--placeholder"
                  >
                </div>
                <h3 class="su-empty-title">开始使用 {{ detail.displayName }}</h3>
                <p class="su-empty-hint">输入您的问题或需求，我会使用该技能为您提供帮助</p>
                <div v-if="suggestedPrompts.length" class="su-empty-prompts">
                  <span class="su-empty-prompts-label">试试这样问</span>
                  <div class="su-empty-prompts-list">
                    <button
                      v-for="(line, pi) in suggestedPrompts"
                      :key="pi"
                      type="button"
                      class="su-prompt-chip"
                      @click="applySuggestedPrompt(line)"
                    >
                      {{ line }}
                    </button>
                  </div>
                </div>
              </div>

              <div ref="messagesContainer" class="chat-messages skill-chat-messages">
                <div
                  v-for="(m, index) in currentMessages"
                  :key="m.id || 'msg-' + index"
                  class="message-item"
                  :class="m.role"
                >
                  <template v-if="m.role === 'assistant'">
                    <div class="message-avatar assistant">
                      <i class="el-icon-service" />
                    </div>
                    <div class="message-wrapper">
                      <div class="message-content assistant-content">
                        <ChatAttachmentPreview
                          v-if="m.attachments && m.attachments.length"
                          class="chat-att-preview--inline su-msg-att-preview"
                          :attachments="m.attachments"
                          :removable="false"
                          linkable
                          :link-resolver="resolveSkillAttachmentHref"
                        />
                        <div
                          v-if="m.replyToMessageId || m.quotePreview || m.elapsedMs"
                          class="su-reply-meta"
                          :title="m.quotePreview || ''"
                        >
                          <span class="su-reply-meta-label">↳ 回复</span>
                          <span class="su-reply-meta-quote">{{ m.quotePreview || '您的问题' }}</span>
                          <span v-if="m.elapsedMs != null" class="su-reply-meta-time">· 用时 {{ formatSkillElapsed(m.elapsedMs) }}</span>
                        </div>
                        <div class="answer-block">
                          <div
                            class="message-text markdown-body reference-container"
                          >
                            <MarkdownPreview
                              :key="'main-' + (m.id || index) + '-echo'"
                              :content="m.content || ''"
                              :references="[]"
                              mermaid-lazy-mode="echo"
                              @rendered="onAssistantMarkdownLayout"
                              @diagramRendered="onAssistantMarkdownLayout"
                            />
                          </div>
                        </div>
                      </div>
                      <div
                        v-if="(m.content || '').trim()"
                        class="message-actions-row message-actions-row--assistant"
                      >
                        <div class="message-actions assistant-actions">
                          <el-button
                            type="text"
                            size="mini"
                            class="action-icon-btn"
                            @click="copyMessage(m.content, m, index)"
                            :title="copySuccessKey === (m.id || 'msg-' + index) ? '已复制' : '复制'"
                          >
                            <svg v-if="copySuccessKey === (m.id || 'msg-' + index)" class="action-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M20 6L9 17l-5-5"/></svg>
                            <svg v-else class="action-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><rect x="9" y="9" width="13" height="13" rx="2" ry="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/></svg>
                          </el-button>
                          <el-button
                            type="text"
                            size="mini"
                            class="action-icon-btn"
                            @click.stop="downloadToWord(m, index)"
                            title="下载为 Word"
                          >
                            <svg class="action-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="7 10 12 15 17 10"/><line x1="12" y1="15" x2="12" y2="3"/></svg>
                          </el-button>
                        </div>
                      </div>
                    </div>
                  </template>
                  <template v-else>
                    <div class="su-user-line-1">
                      <div class="su-user-bubble-track">
                        <div
                          v-if="(m.content || '').trim()"
                          class="message-content"
                        >
                          <div class="message-text user-text">
                            {{ m.content }}
                          </div>
                        </div>
                      </div>
                      <div class="message-avatar user">
                        <i class="el-icon-user" />
                      </div>
                    </div>
                    <div class="su-user-stack">
                      <ChatAttachmentPreview
                        v-if="m.attachments && m.attachments.length"
                        class="chat-att-preview--inline su-msg-att-preview su-msg-att-preview--user"
                        :attachments="m.attachments"
                        :removable="false"
                        linkable
                        align="end"
                        :link-resolver="resolveSkillAttachmentHref"
                      />
                      <div
                        v-if="isPendingUserMessage(m)"
                        class="su-stream-ack-under-bubble"
                        title="已收到"
                        role="img"
                        aria-label="已收到"
                      >
                        <!-- 小尺寸「GET」贴纸风：黄脸 + 橙条，对标常见「收到」表情包 -->
                        <svg class="su-stream-get-sticker" viewBox="0 0 48 40" fill="none" xmlns="http://www.w3.org/2000/svg" aria-hidden="true">
                          <ellipse cx="24" cy="15" rx="14" ry="12" fill="#fde047" stroke="#eab308" stroke-width="1" />
                          <circle cx="19" cy="13" r="2.25" fill="#1f2937" />
                          <circle cx="29" cy="13" r="2.25" fill="#1f2937" />
                          <path d="M18.5 18.5h14" stroke="#1f2937" stroke-width="2.2" stroke-linecap="round" />
                          <rect x="8" y="24" width="32" height="14" rx="6" fill="#f97316" stroke="#c2410c" stroke-width="0.8" />
                          <text
                            x="24"
                            y="34.5"
                            text-anchor="middle"
                            fill="#ffffff"
                            font-size="12"
                            font-weight="800"
                            font-style="italic"
                            font-family="system-ui, -apple-system, 'Segoe UI', sans-serif"
                          >GET</text>
                        </svg>
                      </div>
                      <div
                        v-if="(m.content || '').trim() || (m.attachments && m.attachments.length)"
                        class="message-actions-row message-actions-row--user"
                      >
                        <div class="message-actions user-actions">
                          <el-button
                            v-if="(m.content || '').trim()"
                            type="text"
                            size="mini"
                            class="action-icon-btn"
                            @click.stop="copyMessage(m.content, m, index)"
                            :title="copySuccessKey === (m.id || 'msg-' + index) ? '已复制' : '复制'"
                          >
                            <svg v-if="copySuccessKey === (m.id || 'msg-' + index)" class="action-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M20 6L9 17l-5-5"/></svg>
                            <svg v-else class="action-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><rect x="9" y="9" width="13" height="13" rx="2" ry="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/></svg>
                          </el-button>
                          <el-button
                            type="text"
                            size="mini"
                            class="action-icon-btn"
                            title="删除"
                            @click.stop="deleteUserMessage(m)"
                          >
                            <i class="el-icon-delete" />
                          </el-button>
                        </div>
                      </div>
                    </div>
                  </template>
                </div>
              </div>
              <div ref="msgsEnd" />
            </div>
          </div>
          <transition name="scroll-btn-fade">
            <button
              v-show="showScrollToBottom"
              type="button"
              class="skill-scroll-to-bottom-btn"
              title="回到底部"
              @click="onSkillScrollToBottomClick"
            >
              <i class="el-icon-arrow-down" />
            </button>
          </transition>
          </div>

          <footer class="su-input-bar">
            <div class="su-input-track">
            <div class="su-input-inner">
              <div class="su-compose">
                <ChatAttachmentPreview
                  :attachments="attachments"
                  @remove="removeAttachById"
                />
                  <div class="su-compose-row">
                <input
                  ref="fileInput"
                  type="file"
                  multiple
                  class="su-file-input"
                  @change="onFileChange"
                >
                <el-button
                  type="text"
                  class="su-pin-btn"
                  title="添加附件"
                  @click="$refs.fileInput.click()"
                >
                  <svg class="su-pin-ico" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg" aria-hidden="true">
                    <path
                      d="M21.44 11.05l-9.19 9.19a6 6 0 01-8.49-8.49l9.19-9.19a4 4 0 015.66 5.66l-9.2 9.19a2 2 0 01-2.83-2.83l8.49-8.48"
                      stroke="currentColor"
                      stroke-width="1.75"
                      stroke-linecap="round"
                      stroke-linejoin="round"
                    />
                  </svg>
                </el-button>
                <el-input
                  ref="composeInput"
                  v-model="input"
                  type="textarea"
                  :autosize="{ minRows: 1, maxRows: 12 }"
                  placeholder="输入消息…（可粘贴含表格、链接、引用等 Markdown，Shift + Enter 换行）"
                  class="su-textarea"
                  @keydown.native="onKey"
                />
                <el-button
                  type="primary"
                  class="su-send-btn"
                  :disabled="!canSendSkillMessage"
                  title="发送"
                  @click="send"
                >
                  <i class="el-icon-s-promotion" />
                </el-button>
                  </div>
                </div>
            </div>
            </div>
          </footer>
        </div>
      </div>
    </template>
    <div v-else-if="!loadingDetail" class="su-missing">
      <p>{{ isPublishPage ? '技能未发布或已下线' : '未找到技能' }}</p>
      <el-button v-if="!isPublishPage" type="text" @click="goBack">{{ backNavTitle }}</el-button>
    </div>
    </div>
  </div>
</template>

<script>
import skillPlaceholderLogo from '@/assets/images/skill-placeholder-logo.svg'
import { resolveSkillIconUrl } from '@/utils/skillIcon'
import MarkdownPreview from '@/components/MarkdownPreview'
import ChatAttachmentPreview from '@/components/agentChat/ChatAttachmentPreview.vue'
import { markdownToDocxBlob, svgWrapToPngBuffer, mermaidCodeToPngBuffer } from '@/utils/mdToDocx'
import { extractMermaidCodeBlocks, preprocessMermaid, finalizeGfmMarkdown } from '@/utils/markdownPreview'
import { getToken } from '@/utils/auth'
import {
  getSkill,
  getPublicSkillInfo,
  getPublicSkillDetail,
  skillChatSend,
  skillChatListSessions,
  skillChatCreateSession,
  skillChatDeleteSession,
  skillChatUpdateSessionTitle,
  skillChatGetMessages,
  skillChatAppendMessage,
  skillChatDeleteMessage,
  publicSkillChatSend,
  publicSkillChatListSessions,
  publicSkillChatCreateSession,
  publicSkillChatDeleteSession,
  publicSkillChatUpdateSessionTitle,
  publicSkillChatGetMessages,
  publicSkillChatAppendMessage,
  publicSkillChatDeleteMessage
} from '@/api/skill'
import request from '@/utils/request'
import { stripSkillAssistantLeakMarkup } from '@/utils/skillAssistantSanitize'
import {
  parseSkillChatAssistantMessageContent,
  resolveSkillWorkspaceFileHref
} from '@/utils/skillChatMessageParse'

export default {
  name: 'SkillUse',
  components: { MarkdownPreview, ChatAttachmentPreview },
  data() {
    return {
      loadingDetail: false,
      loadingSessions: false,
      loadingMessages: false,
      detail: {},
      sessions: [],
      messages: [],
      currentSessionId: null,
      input: '',
      attachments: [],
      /** 等待整包回复的用户消息 id（GET 表情直到对应 send 完成） */
      pendingUserMessageIds: [],
      /** userMessageId -> Promise，后台 send；切会话/新会话不等待 */
      pendingSendPromises: {},
      createSessionSubmitting: false,
      /** 重进页面后：尚无助手回复时轮询拉取（离开页时内存 pending 会丢） */
      _pendingReplyPollTimer: null,
      searchQuery: '',
      copySuccessKey: null,
      copySuccessTimer: null,
      skillIconBroken: false,
      skillPlaceholderLogo,
      skillStreamScrollRaf: null,
      /** 与智能体聊天一致：离开底部时显示「回到底部」 */
      showScrollToBottom: false,
      /** 流式输出时是否自动跟到底（用户上滑后为 false） */
      skillStickToBottom: true,
      _skillScrollPrevTop: null,
      _skillProgrammaticScrollLock: false,
      /** 会话历史侧栏收起（加宽主对话区）；进入「立即使用」页时默认收起 */
      sessionSidebarCollapsed: true,
      /** 工作区放大：固定层铺满主视图，加宽正文列（含 Markdown 画布/图表） */
      skillWorkspaceExpanded: false
    }
  },
  computed: {
    isPublishPage() {
      return !!(this.$route.meta && this.$route.meta.publishPage)
    },
    isPartnerPage() {
      return !!(this.$route.meta && this.$route.meta.partnerPage)
    },
    backNavTitle() {
      if (this.isPartnerPage) return '返回技能详情'
      return this.detail && this.detail.id ? '返回技能详情' : '返回技能中心'
    },
    partnerInstanceId() {
      const q = this.$route.query.instanceId
      return q != null && q !== '' ? Number(q) : null
    },
    publishKey() {
      return this.isPublishPage ? (this.$route.params.publishKey || '') : ''
    },
    publishLoggedIn() {
      return this.isPublishPage && !!getToken()
    },
    skillUseReady() {
      if (this.isPublishPage) {
        return !!(this.detail && (this.detail.displayName || this.detail.name))
      }
      return !!(this.detail && this.detail.id)
    },
    skillIconSrc() {
      return resolveSkillIconUrl(this.detail.iconUrl)
    },
    showSkillIconImage() {
      return !!this.skillIconSrc && !this.skillIconBroken
    },
    suggestedPrompts() {
      const raw = this.detail && this.detail.suggestedPrompts
      let list = []
      if (Array.isArray(raw) && raw.length) {
        list = raw.map((s) => String(s).trim()).filter(Boolean)
      } else if (raw != null && typeof raw === 'string') {
        const t = raw.trim()
        if (t.startsWith('[')) {
          try {
            const parsed = JSON.parse(t)
            if (Array.isArray(parsed)) {
              list = parsed.map((s) => String(s).trim()).filter(Boolean)
            }
          } catch (e) {
            /* ignore */
          }
        }
      }
      if (list.length) {
        return list.slice(0, 5)
      }
      return this.buildSkillSuggestedPrompts()
    },
    filteredSessions() {
      const q = (this.searchQuery || '').trim().toLowerCase()
      if (!q) return this.sessions
      return this.sessions.filter((s) => (s.title && s.title.toLowerCase().includes(q)))
    },
    hasAttachmentUploading () {
      return (this.attachments || []).some(a => a && a.status === 'uploading')
    },
    canSendSkillMessage () {
      const hasText = !!(this.input || '').trim()
      const hasReadyAttach = (this.attachments || []).some(a => a && a.accessUrl && a.status !== 'failed')
      return (hasText || hasReadyAttach) && !this.hasAttachmentUploading
    },
    currentMessages() {
      return this.messages || []
    },
    /** 底部 padding：基础 8px；开启底部版权条时再留出与 fixed footer 同高。放大模式：fixed 铺满整个视口（含顶栏区域），内边距见 .skill-use-fill--workspace-max */
    skillUseFillOuterStyle() {
      if (this.isPublishPage) {
        return { boxSizing: 'border-box' }
      }
      const footerReserve = this.$store.state.settings.footerVisible ? 36 : 0
      const bottom = 8 + footerReserve
      const base = {
        padding: `8px 8px ${bottom}px 8px`,
        boxSizing: 'border-box'
      }
      if (!this.skillWorkspaceExpanded) return base
      /* 铺满整窗（含原顶栏/标签栏区域）；z-index 需高于 TagsView(3000)。padding 用样式表（安全区） */
      return {
        boxSizing: 'border-box',
        position: 'fixed',
        zIndex: 10050,
        left: 0,
        right: 0,
        top: 0,
        bottom: 0,
        width: '100%',
        maxWidth: '100%'
      }
    },
  },
  watch: {
    'detail.iconUrl'() {
      this.skillIconBroken = false
    },
    skillWorkspaceExpanded(val) {
      if (typeof document === 'undefined') return
      document.body.style.overflow = val ? 'hidden' : ''
    }
  },
  created() {
    this.load()
  },
  async beforeDestroy() {
    this.detachInFlightSkillSends()
    if (typeof document !== 'undefined') {
      document.body.style.overflow = ''
    }
    if (this.skillStreamScrollRaf != null) {
      cancelAnimationFrame(this.skillStreamScrollRaf)
      this.skillStreamScrollRaf = null
    }
    if (this.copySuccessTimer) {
      clearTimeout(this.copySuccessTimer)
      this.copySuccessTimer = null
    }
    this.stopPendingReplyPoll()
  },
  methods: {
    onSkillIconImgError() {
      this.skillIconBroken = true
    },
    applySuggestedPrompt(text) {
      const t = (text || '').trim()
      if (!t) return
      this.input = t
      this.$nextTick(() => {
        const comp = this.$refs.composeInput
        if (comp && typeof comp.focus === 'function') comp.focus()
      })
    },
    /** 无服务端 suggestedPrompts 时，按当前技能的名称 / 说明 / 标签生成示例问题 */
    buildSkillSuggestedPrompts() {
      const d = this.detail || {}
      const title = String(d.displayName || d.name || '').trim() || '本技能'
      const desc = String(d.description || '').trim()
      const hint = desc.length > 96 ? desc.slice(0, 96) + '…' : desc
      const tagFirst = String(d.tags || '')
        .split(/[,，;；]/)
        .map((x) => x.trim())
        .filter(Boolean)[0]

      const first = `我想使用「${title}」，请先明确本次任务的目标与您希望的输出形式。`
      let second
      if (hint) {
        second = `结合技能说明：${hint} —— 请给出可直接执行的下一步或提问范例。`
      } else {
        second = `请结合「${title}」的能力，列出我需要事先准备的输入信息或检查项。`
      }
      let third
      if (tagFirst) {
        third = `（标签：${tagFirst}）请演示「${title}」的一次完整协作流程（从提问到结构化输出）。`
      } else {
        third = `请演示「${title}」的一次完整协作流程：从澄清需求到给出结构化结果（可用占位示例）。`
      }
      return [first, second, third]
    },
    inferAttachmentTypeFromName(name) {
      const ext = String(name || '')
        .split('.')
        .pop()
        .toLowerCase()
      if (['png', 'jpg', 'jpeg', 'gif', 'webp', 'bmp', 'svg'].includes(ext)) return 'image'
      return 'file'
    },
    normalizeStoredAttachmentEntries(rawList) {
      if (!Array.isArray(rawList)) return []
      return rawList
        .map((x) => {
          if (!x || typeof x !== 'object') return null
          const name = String(x.name || '').trim()
          const n = name || '附件'
          return {
            name: n,
            type: x.type === 'image' ? 'image' : this.inferAttachmentTypeFromName(n),
            accessUrl: String(x.accessUrl || '').trim()
          }
        })
        .filter(Boolean)
    },
    stripLegacyAttachmentLinesFromUserText(text) {
      const lines = String(text || '').split('\n')
      const kept = []
      const attachments = []
      const re = /^\s*\[附件\]\s*(.+?)\s*$/
      for (const line of lines) {
        const mm = re.exec(line)
        if (mm) {
          const name = mm[1].trim()
          attachments.push({
            name,
            type: this.inferAttachmentTypeFromName(name),
            accessUrl: ''
          })
        } else {
          kept.push(line)
        }
      }
      return { content: kept.join('\n').trimEnd(), attachments }
    },
    /** 拆分 DB 正文：可读问题 + JSON 附件；兼容旧格式中的 [附件] 行 */
    parseStoredUserMessageContent(full) {
      const marker = /\n<<<skill-chat-attachments>>>\n([\s\S]*)$/
      let base = String(full || '')
      let fromJson = []
      const mh = marker.exec(base)
      if (mh) {
        base = base.slice(0, mh.index)
        try {
          const parsed = JSON.parse(mh[1])
          fromJson = this.normalizeStoredAttachmentEntries(parsed)
        } catch (_) {
          fromJson = []
        }
      }
      const legacy = this.stripLegacyAttachmentLinesFromUserText(base)
      let content = legacy.content
      let attachments = fromJson.length ? fromJson : legacy.attachments
      const trimmed = content.trim()
      const onlyAttachPlaceholder = /^（附带文件：[\s\S]+）$/.test(trimmed)
      if ((onlyAttachPlaceholder || !trimmed) && attachments.length > 0) {
        content = ''
      }
      return { content: content.trimEnd(), attachments }
    },
    /**
     * 持久化用户消息：可读正文 + 不可见后缀 JSON（满足服务端「内容不能为空」）。
     * 气泡内仅展示正文；附件排在气泡下方、仍在气泡外。
     */
    buildPersistedSkillUserContent(textRaw, atts) {
      const list = Array.isArray(atts) ? atts.filter(Boolean) : []
      const joinedNames = list
        .map((a) => String(a.name || '').trim())
        .filter(Boolean)
        .join('、')
      let visible = String(textRaw || '').trim()
      if (!visible && list.length) {
        visible = `（附带文件：${joinedNames}）`
      }
      if (!visible.trim()) return ''
      if (!list.length) return visible
      const payload = JSON.stringify(
        list.map((a) => ({
          name: String(a.name || '').trim(),
          type: a.type === 'image' ? 'image' : this.inferAttachmentTypeFromName(a.name),
          accessUrl: String(a.accessUrl || '').trim()
        }))
      )
      return `${visible}\n<<<skill-chat-attachments>>>\n${payload}`
    },
    mapApiMessage(m) {
      let t = Date.now()
      if (m.createTime) {
        const d = new Date(m.createTime)
        if (!isNaN(d.getTime())) t = d.getTime()
      }
      let content = m.content || ''
      let attachments
      if (m.role === 'assistant') {
        const parsed = parseSkillChatAssistantMessageContent(content)
        content = finalizeGfmMarkdown(stripSkillAssistantLeakMarkup(parsed.content), {
          llmLayoutFix: true
        })
        attachments = parsed.attachments && parsed.attachments.length ? parsed.attachments : undefined
      }
      if (m.role === 'user') {
        const p = this.parseStoredUserMessageContent(content)
        content = p.content
        attachments = p.attachments && p.attachments.length ? p.attachments : undefined
      }
      return {
        id: m.id,
        role: m.role,
        content,
        attachments,
        replyToMessageId: m.replyToMessageId,
        quotePreview: m.quotePreview,
        elapsedMs: m.elapsedMs,
        ts: t
      }
    },
    formatSkillElapsed(ms) {
      const n = Number(ms)
      if (!n || n < 0) return '—'
      if (n < 1000) return `${n} 毫秒`
      const sec = Math.round(n / 1000)
      if (sec < 60) return `${sec} 秒`
      const min = Math.floor(sec / 60)
      const rem = sec % 60
      return rem > 0 ? `${min} 分 ${rem} 秒` : `${min} 分`
    },
    isPendingUserMessage(m) {
      const id = m && m.id
      if (id == null) return false
      return this.pendingUserMessageIds.some((x) => x == id)
    },
    /**
     * 根据已加载消息推断「仍等待助手回复」的用户消息（重进页面、刷新会话时恢复 GET）。
     */
    computePendingUserMessageIdsFromMessages(messages) {
      const list = messages || []
      const repliedUserIds = new Set()
      for (const m of list) {
        if (m.role === 'assistant' && m.replyToMessageId != null) {
          repliedUserIds.add(String(m.replyToMessageId))
        }
      }
      const pending = []
      for (let i = 0; i < list.length; i++) {
        const m = list[i]
        if (m.role !== 'user' || m.id == null) continue
        if (repliedUserIds.has(String(m.id))) continue
        const next = list[i + 1]
        if (next && next.role === 'assistant') continue
        pending.push(m.id)
      }
      return pending
    },
    syncPendingUserMessagesFromHistory() {
      const fromHistory = this.computePendingUserMessageIdsFromMessages(this.messages)
      const fromFlight = Object.keys(this.pendingSendPromises || {})
      const merged = []
      const seen = new Set()
      for (const id of [...fromHistory, ...fromFlight]) {
        const key = String(id)
        if (seen.has(key)) continue
        seen.add(key)
        merged.push(id)
      }
      this.pendingUserMessageIds = merged
      this.reconcilePendingReplyPoll()
    },
    reconcilePendingReplyPoll() {
      const orphan = (this.pendingUserMessageIds || []).filter(
        (id) => !this.pendingSendPromises[id]
      )
      if (orphan.length && this.currentSessionId) {
        this.startPendingReplyPoll()
      } else {
        this.stopPendingReplyPoll()
      }
    },
    startPendingReplyPoll() {
      if (this._pendingReplyPollTimer != null) return
      this._pendingReplyPollTimer = setInterval(() => {
        if (!this.currentSessionId) {
          this.stopPendingReplyPoll()
          return
        }
        const stillOrphan = (this.pendingUserMessageIds || []).filter(
          (id) => !this.pendingSendPromises[id]
        )
        if (!stillOrphan.length) {
          this.stopPendingReplyPoll()
          return
        }
        this.loadMessages(this.currentSessionId, { silent: true })
      }, 4000)
    },
    stopPendingReplyPoll() {
      if (this._pendingReplyPollTimer != null) {
        clearInterval(this._pendingReplyPollTimer)
        this._pendingReplyPollTimer = null
      }
    },
    addPendingUserMessage(id) {
      if (id == null) return
      if (!this.pendingUserMessageIds.some((x) => x == id)) {
        this.pendingUserMessageIds = [...this.pendingUserMessageIds, id]
      }
      this.reconcilePendingReplyPoll()
    },
    removePendingUserMessage(id) {
      if (id == null) return
      this.pendingUserMessageIds = this.pendingUserMessageIds.filter((x) => x != id)
      if (this.pendingSendPromises[id]) {
        const next = { ...this.pendingSendPromises }
        delete next[id]
        this.pendingSendPromises = next
      }
      this.reconcilePendingReplyPoll()
    },
    scrollToBottom(force = false) {
      if (!force && !this.skillStickToBottom) return
      if (force) this.skillStickToBottom = true

      const applyScroll = () => {
        const el = this.$refs.msgScroll
        if (!el) return
        this._skillProgrammaticScrollLock = true
        el.scrollTop = el.scrollHeight
        requestAnimationFrame(() => {
          this._skillProgrammaticScrollLock = false
          this._skillScrollPrevTop = el.scrollTop
          this.handleSkillMessagesScroll()
        })
      }

      if (this.skillStreamScrollRaf != null) {
        cancelAnimationFrame(this.skillStreamScrollRaf)
        this.skillStreamScrollRaf = null
      }
      this.$nextTick(applyScroll)
    },
    /** 进入页 / 切换会话后：等 DOM 与 Markdown 增高后再滚底（与智能体 _finishSessionSwitch 一致） */
    finishSkillMessagesScrollToEnd() {
      this.skillStickToBottom = true
      const apply = () => {
        const el = this.$refs.msgScroll
        if (!el) return
        this._skillProgrammaticScrollLock = true
        el.scrollTop = el.scrollHeight
      }
      const releaseLock = () => {
        const el = this.$refs.msgScroll
        this._skillProgrammaticScrollLock = false
        if (el) {
          this._skillScrollPrevTop = el.scrollTop
          this.handleSkillMessagesScroll()
        }
      }
      this.$nextTick(() => {
        requestAnimationFrame(() => {
          setTimeout(() => {
            apply()
            releaseLock()
            setTimeout(() => {
              apply()
              releaseLock()
            }, 350)
          }, 180)
        })
      })
    },
    scrollToBottomIfNearBottom(threshold = 120) {
      const el = this.$refs.msgScroll
      if (!el) return
      const nearBottom = el.scrollTop + el.clientHeight >= el.scrollHeight - threshold
      if (!nearBottom) return
      this._skillProgrammaticScrollLock = true
      el.scrollTop = el.scrollHeight
      requestAnimationFrame(() => {
        this._skillProgrammaticScrollLock = false
        this._skillScrollPrevTop = el.scrollTop
      })
    },
    handleSkillMessagesScroll() {
      const el = this.$refs.msgScroll
      if (!el) return
      const scrollTop = el.scrollTop
      const prevTop = this._skillScrollPrevTop
      this._skillScrollPrevTop = scrollTop

      const distBottom = el.scrollHeight - scrollTop - el.clientHeight
      const stickResumePx = 80
      if (!this._skillProgrammaticScrollLock) {
        if (typeof prevTop === 'number' && scrollTop < prevTop - 1) {
          this.skillStickToBottom = false
        } else if (distBottom <= stickResumePx) {
          this.skillStickToBottom = true
        }
      }

      const threshold = 120
      const nearBottom = el.scrollTop + el.clientHeight >= el.scrollHeight - threshold
      this.showScrollToBottom = !nearBottom && el.scrollHeight > el.clientHeight + threshold
    },
    onSkillScrollToBottomClick() {
      this.scrollToBottom(true)
    },
    /** 与智能体页一致：MD/Mermaid 渲染后滚动跟随 */
    onAssistantMarkdownLayout() {
      this.$nextTick(() => {
        if (this.skillStickToBottom) {
          this.scrollToBottom(false)
        } else {
          this.scrollToBottomIfNearBottom(160)
        }
      })
    },
    async refreshSessionList() {
      if (!this.detail.id) return
      const res = await this.apiListSessions()
      if (res && res.code === 200) {
        this.sessions = res.data || []
      }
    },
    apiListSessions() {
      if (this.isPublishPage) {
        return publicSkillChatListSessions(this.publishKey)
      }
      return skillChatListSessions(this.detail.id)
    },
    apiCreateSession(title) {
      if (this.isPublishPage) {
        return publicSkillChatCreateSession(this.publishKey, title)
      }
      return skillChatCreateSession(this.detail.id, title)
    },
    apiDeleteSession(sessionId) {
      if (this.isPublishPage) {
        return publicSkillChatDeleteSession(sessionId)
      }
      return skillChatDeleteSession(sessionId)
    },
    apiUpdateSessionTitle(sessionId, title) {
      if (this.isPublishPage) {
        return publicSkillChatUpdateSessionTitle(sessionId, title)
      }
      return skillChatUpdateSessionTitle(sessionId, title)
    },
    apiGetMessages(sessionId) {
      if (this.isPublishPage) {
        return publicSkillChatGetMessages(sessionId)
      }
      return skillChatGetMessages(sessionId)
    },
    apiAppendMessage(data) {
      if (this.isPublishPage) {
        return publicSkillChatAppendMessage(data)
      }
      return skillChatAppendMessage(data)
    },
    apiDeleteMessage(messageId) {
      if (this.isPublishPage) {
        return publicSkillChatDeleteMessage(messageId)
      }
      return skillChatDeleteMessage(messageId)
    },
    apiSend(data) {
      if (this.isPublishPage) {
        return publicSkillChatSend(this.publishKey, data)
      }
      return skillChatSend(data)
    },
    goPublishLogin() {
      const redirect = this.$route.fullPath || `/publish/skill/${this.publishKey}`
      this.$router.push({ path: '/login', query: { redirect } })
    },
    mapPublicDetailToSkill(d) {
      if (!d) return {}
      return {
        displayName: d.displayName,
        description: d.description,
        name: d.skillName || d.name
      }
    },
    async loadPublishPage() {
      const key = this.publishKey
      if (!key) return
      const res = await getPublicSkillDetail(key)
      if (res && res.code === 200 && res.data) {
        this.detail = this.mapPublicDetailToSkill(res.data)
        if (getToken()) {
          const info = await getPublicSkillInfo(key)
          if (info && info.code === 200 && info.data) {
            this.detail = info.data
            await this.bootstrapSessionsFromServer()
          }
        }
        return
      }
      if (res && res.code === 404) {
        this.detail = {}
        return
      }
      this.$message.error((res && res.msg) || '无法加载技能')
    },
    async load() {
      if (this.isPublishPage) {
        this.loadingDetail = true
        try {
          await this.loadPublishPage()
        } finally {
          this.loadingDetail = false
        }
        return
      }
      const id = this.$route.params.id
      if (!id) return
      this.loadingDetail = true
      try {
        const res = await getSkill(id)
        if (res && res.code === 200 && res.data) {
          this.detail = res.data
          await this.bootstrapSessionsFromServer()
        } else {
          this.$message.error((res && res.msg) || '无法加载技能')
        }
      } finally {
        this.loadingDetail = false
      }
    },
    async bootstrapSessionsFromServer() {
      this.loadingSessions = true
      try {
        const res = await this.apiListSessions()
        if (!res || res.code !== 200) {
          this.$message.error((res && res.msg) || '加载会话失败')
          return
        }
        this.sessions = res.data || []
        if (this.sessions.length === 0) {
          const cre = await this.apiCreateSession('新会话')
          if (cre && cre.code === 200 && cre.data) {
            this.sessions = [cre.data]
            this.currentSessionId = cre.data.id
          }
        } else {
          this.currentSessionId = this.sessions[0].id
        }
        if (this.currentSessionId) {
          await this.loadMessages(this.currentSessionId)
        }
      } finally {
        this.loadingSessions = false
      }
    },
    async onSessionClick(sessionId) {
      if (sessionId === this.currentSessionId) return
      this.detachInFlightSkillSends()
      this.currentSessionId = sessionId
      await this.loadMessages(sessionId)
    },
    async loadMessages(sessionId, opts) {
      if (!sessionId) return
      const silent = opts && opts.silent === true
      if (!silent) this.loadingMessages = true
      try {
        const res = await this.apiGetMessages(sessionId)
        if (res && res.code === 200) {
          const list = res.data || []
          this.messages = list.map((m) => this.mapApiMessage(m))
        } else {
          this.$message.error((res && res.msg) || '加载消息失败')
        }
      } finally {
        if (!silent) this.loadingMessages = false
        this.syncPendingUserMessagesFromHistory()
        if (silent) {
          this.$nextTick(() => this.scrollToBottomIfNearBottom(160))
        } else {
          this.skillStickToBottom = true
          this.finishSkillMessagesScrollToEnd()
        }
      }
    },
    goBack() {
      if (this.isPublishPage) {
        if (window.history.length > 1) {
          this.$router.back()
        }
        return
      }
      if (this.isPartnerPage) {
        const id = (this.detail && this.detail.id) || this.$route.params.id
        if (id) {
          this.$router.push('/partner/settings/detail/' + id)
        } else {
          this.$router.push({ path: '/partner/settings', query: { section: 'skills' } })
        }
        return
      }
      const id = (this.detail && this.detail.id) || this.$route.params.id
      if (id) {
        this.$router.push('/skillCenter/detail/' + id)
      } else {
        this.$router.push('/skillCenter')
      }
    },
    async createSession() {
      if (!this.detail.id || this.createSessionSubmitting) return
      this.detachInFlightSkillSends()
      this.createSessionSubmitting = true
      try {
        const res = await this.apiCreateSession('新会话')
        if (res && res.code === 200 && res.data) {
          this.currentSessionId = res.data.id
          this.messages = []
          this.pendingUserMessageIds = []
          this.stopPendingReplyPoll()
          await this.refreshSessionList()
        } else {
          this.$message.error((res && res.msg) || '创建会话失败')
        }
      } catch (e) {
        this.$message.error((e && e.message) || '创建会话失败')
      } finally {
        this.createSessionSubmitting = false
      }
    },
    deleteSession(sid) {
      this.$confirm('确定删除该会话？会话内消息将一并无法在此查看。', '提示', {
        confirmButtonText: '删除',
        cancelButtonText: '取消',
        type: 'warning'
      })
        .then(async () => {
          const res = await this.apiDeleteSession(sid)
          if (!(res && res.code === 200)) {
            this.$message.error((res && res.msg) || '删除失败')
            return
          }
          this.$message.success('已删除')
          await this.refreshSessionList()
          if (this.currentSessionId === sid) {
            if (this.sessions.length) {
              this.currentSessionId = this.sessions[0].id
              await this.loadMessages(this.currentSessionId)
            } else {
              const cre = await this.apiCreateSession('新会话')
              if (cre && cre.code === 200 && cre.data) {
                this.sessions = [cre.data]
                this.currentSessionId = cre.data.id
                this.messages = []
              }
            }
          }
        })
        .catch(() => {})
    },
    onKey(e) {
      if (e.key === 'Enter' && !e.shiftKey) {
        e.preventDefault()
        this.send()
      }
    },
    /**
     * 切换会话 / 新会话 / 离开页：不等待进行中的 send（可在后台跑完并落库）。
     * 当前视图 pending 由 loadMessages / syncPendingUserMessagesFromHistory 按会话重建。
     */
    detachInFlightSkillSends() {
      this.pendingUserMessageIds = []
      this.stopPendingReplyPoll()
    },
    titleFromFirstUserMessage(text) {
      const t = (text || '').trim()
      if (!t) return '新会话'
      return t.length > 30 ? t.slice(0, 30) + '…' : t
    },
    async send() {
      if (this.isPublishPage && !this.publishLoggedIn) {
        this.goPublishLogin()
        return
      }
      const textRaw = (this.input || '').trim()
      if (this.hasAttachmentUploading) {
        this.$message.warning('附件正在上传中，请稍候')
        return
      }
      const readyAttachments = (this.attachments || []).filter(a => a && a.accessUrl && a.status !== 'failed')
      const atts = readyAttachments.length ? readyAttachments : undefined
      const extraNames = atts ? atts.map((a) => a.name).join('、') : ''
      const textForModel =
        textRaw || (extraNames ? `（附带文件：${extraNames}）` : '')
      if (!textForModel || !this.currentSessionId) return
      if (!this.isPublishPage && !this.detail.id) return

      const persistUser = this.buildPersistedSkillUserContent(textRaw, atts)
      if (!persistUser) return

      const attachmentUrls = (atts || []).map((a) => a.accessUrl).filter(Boolean)
      const wasEmpty = this.messages.length === 0
      const sendSessionId = this.currentSessionId

      const appendUser = await this.apiAppendMessage({
        sessionId: sendSessionId,
        role: 'user',
        content: persistUser
      })
      if (!appendUser || appendUser.code !== 200) {
        this.$message.error((appendUser && appendUser.msg) || '保存消息失败')
        return
      }

      let userMessageId = appendUser.data && appendUser.data.id
      if (appendUser.data) {
        this.messages = [...this.messages, this.mapApiMessage(appendUser.data)]
        userMessageId = appendUser.data.id
      } else {
        await this.loadMessages(sendSessionId)
        const lastUser = [...this.messages].reverse().find((m) => m.role === 'user')
        userMessageId = lastUser && lastUser.id
      }
      if (userMessageId == null) {
        this.$message.error('无法定位用户消息')
        return
      }

      this.addPendingUserMessage(userMessageId)
      this.skillStickToBottom = true
      this.scrollToBottom(true)

      ;(async () => {
        try {
          if (wasEmpty && textRaw) {
            const title = this.titleFromFirstUserMessage(textRaw)
            await this.apiUpdateSessionTitle(sendSessionId, title)
          }
          await this.refreshSessionList()
        } catch (e) {
          console.warn('send sidebar sync', e)
        }
      })()

      this.input = ''
      this.attachments = []

      const runSend = async () => {
        try {
          const payload = {
            skillId: this.detail.id,
            sessionId: sendSessionId,
            userMessageId,
            message: textForModel,
            attachmentUrls
          }
          if (this.isPartnerPage && this.partnerInstanceId) {
            payload.instanceId = this.partnerInstanceId
          }
          const res = await this.apiSend(payload)
          if (!res || res.code !== 200) {
            throw new Error((res && res.msg) || '对话失败')
          }
          const data = res.data || {}
          const assistantRow = data.assistantMessage
          if (sendSessionId === this.currentSessionId) {
            if (assistantRow) {
              const mapped = this.mapApiMessage(assistantRow)
              const exists = this.messages.some((m) => m.id === mapped.id)
              if (!exists) {
                this.messages = [...this.messages, mapped]
              } else {
                await this.loadMessages(sendSessionId, { silent: true })
              }
            } else {
              await this.loadMessages(sendSessionId, { silent: true })
            }
            if (this.skillStickToBottom) {
              this.finishSkillMessagesScrollToEnd()
            }
          }
          await this.refreshSessionList()
        } catch (e) {
          console.warn('skill chat send', e)
          if (sendSessionId === this.currentSessionId) {
            this.$message.error('对话失败：' + (e && e.message ? e.message : '网络错误'))
          }
        } finally {
          this.removePendingUserMessage(userMessageId)
        }
      }

      const p = runSend()
      this.pendingSendPromises = { ...this.pendingSendPromises, [userMessageId]: p }
    },
    /**
     * 附件访问路径（根相对）：固定用 /profile 与后端返回的路径拼接。
     * 若返回完整 http(s) 链接，去掉协议与主机后再拼接。
     */
    buildPublicFileUrl(rel) {
      if (rel == null) return ''
      let pathPart = String(rel).trim()
      if (!pathPart) return ''

      if (/^https?:\/\//i.test(pathPart)) {
        pathPart = pathPart.replace(/^https?:\/\/[^/?#]+/i, '') || '/'
      }
      if (!pathPart.startsWith('/')) pathPart = '/' + pathPart
      pathPart = pathPart.replace(/\/{2,}/g, '/')

      const profilePrefix = '/profile'
      if (pathPart === profilePrefix || pathPart.startsWith(profilePrefix + '/')) {
        return pathPart
      }
      return (profilePrefix + pathPart).replace(/\/{2,}/g, '/')
    },
    /**
     * 浏览器打开附件时的完整 URL：origin + VUE_APP_BASE_API + /profile/upload/...
     * 与前端 devServer 将 /prod-api 代理到后端一致；已为 http(s) 的则原样返回。
     */
    resolveSkillAttachmentHref(pathOrUrl) {
      return resolveSkillWorkspaceFileHref(pathOrUrl)
    },
    async uploadSkillUseAttachment(file) {
      const tempId = 'temp_' + Date.now() + '_' + Math.random().toString(36).slice(2)
      const fileType = file.name.includes('.') ? file.name.split('.').pop().toLowerCase() : ''
      const mimeRoot = String(file.type || '').split('/')[0] || 'file'
      this.attachments.push({
        tempId,
        id: tempId,
        name: file.name,
        fileName: file.name,
        fileType,
        fileSize: file.size,
        type: mimeRoot,
        uploadProgress: 0,
        status: 'uploading'
      })
      const formData = new FormData()
      formData.append('file', file)
      try {
        const res = await request({
          url: '/common/upload',
          method: 'post',
          data: formData,
          onUploadProgress: (e) => {
            const pct = e.total ? Math.round((e.loaded / e.total) * 100) : 0
            this.updateSkillAttachmentProgress(tempId, pct)
          }
        })
        if (!res || res.code !== 200) {
          this.markSkillAttachmentFailed(tempId)
          this.$message.error((res && res.msg) || '上传失败')
          return
        }
        const rel = res.fileName != null ? res.fileName : (res.data && res.data.fileName) ? res.data.fileName : ''
        const accessUrl = this.buildPublicFileUrl(rel)
        if (!accessUrl) {
          this.markSkillAttachmentFailed(tempId)
          this.$message.error('未返回文件访问路径')
          return
        }
        const idx = this.attachments.findIndex(a => a.tempId === tempId)
        if (idx >= 0) {
          this.$set(this.attachments, idx, {
            ...this.attachments[idx],
            name: file.name,
            fileName: file.name,
            fileType,
            fileSize: file.size,
            type: mimeRoot,
            accessUrl,
            uploadProgress: 100,
            status: undefined
          })
        }
      } catch (e) {
        console.error(e)
        this.markSkillAttachmentFailed(tempId)
        this.$message.error('附件上传失败')
      }
    },
    updateSkillAttachmentProgress (tempId, pct) {
      const idx = this.attachments.findIndex(a => a.tempId === tempId)
      if (idx >= 0) {
        this.$set(this.attachments[idx], 'uploadProgress', pct)
      }
    },
    markSkillAttachmentFailed (tempId) {
      const idx = this.attachments.findIndex(a => a.tempId === tempId)
      if (idx >= 0) {
        this.$set(this.attachments[idx], 'status', 'failed')
      }
    },
    async onFileChange(ev) {
      const files = ev.target && ev.target.files
      if (!files || !files.length) return
      const list = Array.from(files)
      ev.target.value = ''
      for (const file of list) {
        await this.uploadSkillUseAttachment(file)
      }
    },
    removeAttachById (id) {
      const ix = this.attachments.findIndex(a => (a.id || a.tempId) === id)
      if (ix >= 0) this.removeAttach(ix)
    },
    removeAttach(ix) {
      this.attachments = this.attachments.filter((_, i) => i !== ix)
    },
    async deleteUserMessage(msg) {
      if (!msg || !msg.id || !this.currentSessionId) return
      try {
        await this.$confirm('确定删除该条消息？', '提示', {
          confirmButtonText: '删除',
          cancelButtonText: '取消',
          type: 'warning'
        })
      } catch (e) {
        return
      }
      try {
        const res = await this.apiDeleteMessage(msg.id)
        if (res && res.code === 200) {
          this.$message.success('已删除')
          await this.loadMessages(this.currentSessionId)
          await this.refreshSessionList()
        } else {
          this.$message.error((res && res.msg) || '删除失败')
        }
      } catch (e) {
        this.$message.error(e.message || '删除失败')
      }
    },
    copyMessage (content, msg, index) {
      if (!content) return
      const text = typeof content === 'string' ? content : JSON.stringify(content)
      const key = msg != null ? (msg.id || 'msg-' + index) : null
      const onSuccess = () => {
        if (key != null) {
          if (this.copySuccessTimer) clearTimeout(this.copySuccessTimer)
          this.copySuccessKey = key
          this.copySuccessTimer = setTimeout(() => {
            this.copySuccessKey = null
            this.copySuccessTimer = null
          }, 3000)
        }
      }
      if (navigator.clipboard && navigator.clipboard.writeText) {
        navigator.clipboard.writeText(text).then(onSuccess).catch(() => {
          this.$message.error('复制失败')
        })
      } else {
        const textarea = document.createElement('textarea')
        textarea.value = text
        document.body.appendChild(textarea)
        textarea.select()
        const ok = document.execCommand('copy')
        document.body.removeChild(textarea)
        if (ok) {
          onSuccess()
        } else {
          this.$message.error('复制失败')
        }
      }
    },
    async downloadToWord (msg, index) {
      if (!msg) return
      const content = (msg.content || '').trim()
      if (!content) {
        this.$message.warning('无内容可导出')
        return
      }
      const loading = this.$loading({ text: '正在导出 Word...', background: 'rgba(0,0,0,0.6)' })
      try {
        const diagramImages = []
        const container = this.$refs.messagesContainer
        if (container) {
          const items = container.querySelectorAll('.message-item')
          const msgEl = items[index]
          if (msgEl) {
            const scope = msgEl.querySelector('.answer-block') || msgEl
            let wraps = scope.querySelectorAll('.diagram-wrap')
            if (wraps.length === 0) {
              const mermaidParents = scope.querySelectorAll('.language-mermaid, .language-flowchart')
              wraps = Array.from(mermaidParents).filter(el => el.querySelector('svg'))
            }
            for (const wrap of wraps) {
              try {
                const img = await svgWrapToPngBuffer(wrap)
                diagramImages.push(img)
              } catch (e) {
                console.warn('图表转 PNG 失败，将尝试 Mermaid 渲染', e)
              }
            }
          }
        }
        const mermaidBlocks = extractMermaidCodeBlocks(content)
        const processedMd = preprocessMermaid(content)
        const processedBlocks = (processedMd.match(/```(?:mermaid|flowchart)\n([\s\S]*?)```/gi) || []).map(m => m.replace(/```(?:mermaid|flowchart)\n?/i, '').trim())
        for (let i = diagramImages.length; i < mermaidBlocks.length; i++) {
          try {
            const code = processedBlocks[i] || mermaidBlocks[i]
            const img = await mermaidCodeToPngBuffer(code)
            if (img) diagramImages.push(img)
          } catch (e) {
            console.warn('Mermaid 兜底渲染失败', e)
          }
        }
        const blob = await markdownToDocxBlob(content, diagramImages, [])
        const ts = new Date().toISOString().replace(/[:.]/g, '-').slice(0, 19)
        const base = (this.detail && this.detail.displayName) ? this.detail.displayName : '技能回复'
        const filename = `${base}-${ts}.docx`
        const url = URL.createObjectURL(blob)
        const a = document.createElement('a')
        a.href = url
        a.download = filename
        a.click()
        URL.revokeObjectURL(url)
      } catch (e) {
        console.error('downloadToWord', e)
        this.$message.error('导出失败：' + (e.message || '未知错误'))
      } finally {
        loading.close()
      }
    }
  }
}
</script>

<style scoped lang="scss">
/*
 * 撑满 app-main：flex-basis:0 吃满剩余高度；勿单独 calc(100vh - Npx)。
 * overflow:hidden 仅本层；AppMain 首子节点勿再加 overflow:hidden。
 */
.skill-use-fill {
  flex: 1 1 0%;
  align-self: stretch;
  min-height: 0;
  min-width: 0;
  width: 100%;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  box-sizing: border-box;
}

/* 发布使用页无 Layout/app-main，需自行占满视口（对齐 agentChat is-public-page） */
.skill-use-fill.is-publish-page {
  flex: none;
  height: 100vh;
  height: 100dvh;
  min-height: 100vh;
  min-height: 100dvh;
  padding: 12px 16px;
  background: #f0f2f5;
}

.skill-use-fill.is-publish-page .skill-use-root.agent-chat-page.is-publish-page {
  flex: 1 1 auto;
  min-height: 0;
  height: 100%;
}

.su-publish-login-bar {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  padding: 10px 16px;
  background: #ecf5ff;
  border-bottom: 1px solid #d9ecff;
  color: #606266;
  font-size: 14px;
}

.skill-use-fill--workspace-max {
  background: #e8eaed;
  /* 内边距：兼顾刘海/底部安全区；全屏仍从视口顶开始 */
  padding: max(8px, env(safe-area-inset-top, 0px)) 12px max(8px, env(safe-area-inset-bottom, 0px)) 12px;
  box-sizing: border-box;
  min-height: 100vh;
  min-height: 100dvh;

  .skill-use-root.agent-chat-page {
    --skill-chat-answer-col-width: min(1200px, calc(100vw - 80px));
    --skill-chat-thread-max-width: min(1420px, calc(100vw - 48px));
    flex: 1 1 0%;
    min-height: 0;
    /* 固定层已给出明确高度，保证侧栏+主区纵向撑满 */
    height: 100%;
    max-height: 100%;
  }

  .su-layout {
    border-radius: 8px;
    flex: 1 1 0%;
    min-height: 0;
    height: 100%;
    max-height: 100%;
  }

  .su-workspace-max-btn {
    background: #e2ebf9;
    border-color: rgba(37, 99, 235, 0.35);
    color: #1d4ed8;
  }
}

.skill-use-root.agent-chat-page {
  flex: 1;
  flex-basis: 0;
  min-height: 0;
  width: 100%;
  min-width: 0;
  margin: 0;
  box-sizing: border-box;
  background: #f0f2f5;
  padding: 0;
  display: flex;
  flex-direction: column;
  /* 与 .message-avatar 同源：横向占位 = margin + 圆 + margin；助手气泡宽；总跨度 = 占位 + 气泡 */
  --skill-chat-avatar-margin-x: 10px;
  --skill-chat-avatar-size: 32px;
  --skill-chat-assistant-gutter: calc(
    var(--skill-chat-avatar-margin-x) + var(--skill-chat-avatar-size) + var(--skill-chat-avatar-margin-x)
  );
  --skill-chat-answer-col-width: 940px;
  --skill-chat-thread-max-width: 1160px;
  --skill-chat-assistant-reply-font-size: 16px;
  --skill-chat-assistant-reply-line-height: 1.75;
  /* 助手回复气泡：白底卡片 + 中性阴影 + 单色左边线 */
  --skill-assistant-bubble-bg: #ffffff;
  --skill-assistant-bubble-border: rgba(15, 23, 42, 0.09);
  --skill-assistant-bubble-shadow:
    0 1px 2px rgba(15, 23, 42, 0.05),
    0 8px 24px -6px rgba(15, 23, 42, 0.1);
  --skill-assistant-bubble-accent: var(--skill-primary-hover);

  @media (max-width: 768px) {
    --skill-chat-avatar-margin-x: 0px;
    --skill-chat-assistant-gutter: 0px;
  }
}

.su-layout {
  flex: 1;
  flex-basis: 0;
  min-height: 0;
  position: relative;
  display: flex;
  flex-direction: row;
  align-items: stretch;
  align-content: stretch;
  width: 100%;
  background: #fff;
  border-radius: 12px;
  overflow: hidden;
  box-shadow:
    0 4px 6px -1px rgba(15, 23, 42, 0.06),
    0 12px 28px -8px rgba(15, 23, 42, 0.1);
  border: 1px solid rgba(226, 232, 240, 0.9);

  /* 子项默认 min-height:auto 会按内容撑满整列，把右侧对话区撑出父级 → 底部输入条被顶出视口 */
  & > .su-sidebar,
  & > .su-main {
    min-height: 0;
  }
}

.su-sidebar {
  flex: 0 0 272px;
  width: 272px;
  max-width: 272px;
  min-width: 0;
  transition:
    flex-basis 0.22s ease,
    max-width 0.22s ease,
    width 0.22s ease,
    border-width 0.18s ease,
    opacity 0.18s ease;
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
  background: #fff;
  border-right: 1px solid #e2e8f0;
}

.su-layout--sidebar-collapsed .su-sidebar {
  flex-basis: 0;
  width: 0;
  max-width: 0;
  opacity: 0;
  pointer-events: none;
  border-right-width: 0;
  overflow: hidden;
}

.su-sidebar-toggle {
  position: absolute;
  left: 272px;
  top: 50%;
  z-index: 8;
  width: 34px;
  height: 52px;
  padding: 0;
  margin: 0;
  border: 1px solid rgba(15, 23, 42, 0.1);
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.97);
  box-shadow:
    0 2px 10px rgba(15, 23, 42, 0.08),
    0 1px 2px rgba(15, 23, 42, 0.05);
  color: #475569;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  transform: translate(-50%, -50%);
  transition:
    left 0.22s ease,
    transform 0.22s ease,
    background 0.15s ease,
    color 0.15s ease,
    box-shadow 0.15s ease,
    border-radius 0.18s ease;

  i {
    font-size: 14px;
    font-weight: 600;
  }

  &:hover {
    background: #fff;
    color: #2563eb;
    box-shadow:
      0 2px 12px rgba(37, 99, 235, 0.12),
      0 2px 6px rgba(15, 23, 42, 0.06);
  }

  &:focus {
    outline: none;
  }

  &:focus-visible {
    outline: 2px solid rgba(37, 99, 235, 0.45);
    outline-offset: 2px;
  }
}

.su-sidebar-toggle--collapsed {
  left: 0;
  transform: translate(0, -50%);
  border-radius: 0 10px 10px 0;
  border-left: none;
  box-shadow:
    2px 0 10px rgba(15, 23, 42, 0.08),
    0 1px 2px rgba(15, 23, 42, 0.05);

  &:hover {
    box-shadow:
      2px 0 12px rgba(37, 99, 235, 0.12),
      0 2px 6px rgba(15, 23, 42, 0.06);
  }
}

@media (prefers-reduced-motion: reduce) {
  .su-sidebar {
    transition: none;
  }

  .su-sidebar-toggle {
    transition:
      background 0.15s ease,
      color 0.15s ease,
      box-shadow 0.15s ease;
  }
}

/* 右侧对话区：用纵向 flex + 中间 flex:1 + min-height:0，避免行高随消息列表无限增高顶掉输入条 */
.su-main {
  flex: 1 1 0%;
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  overflow: hidden;
  background: #f0f2f5;
}

.su-sidebar-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 10px;
  border-bottom: 1px solid #e2e8f0;
  gap: 6px;

  .su-sidebar-title {
    flex: 1 1 0;
    min-width: 0;
    text-align: center;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
}

.su-icon-btn {
  padding: 8px;
  font-size: 16px;
  color: #606266;
}

.su-sidebar-title {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
  letter-spacing: 0.02em;
  color: #1e293b;
}

.su-search-wrap {
  padding: 8px 10px;
}

.su-search-input ::v-deep .el-input__inner {
  background: #fff;
  border-radius: 8px;
  border-color: #e2e8f0;

  &:focus {
    border-color: #93c5fd;
  }
}

.su-session-list {
  flex: 1;
  overflow-y: auto;
  padding: 6px;
}

.su-session-item {
  padding: 9px 10px;
  margin-bottom: 6px;
  border-radius: 10px;
  cursor: pointer;
  border: 1px solid transparent;
  transition: background 0.18s ease, box-shadow 0.18s ease;

  &:hover {
    background: rgba(241, 245, 249, 0.95);
    box-shadow: 0 1px 2px rgba(15, 23, 42, 0.04);

    .su-session-del {
      opacity: 1;
    }
  }

  &.is-active {
    background: #e2ebf9;
    border-color: rgba(37, 99, 235, 0.28);
    box-shadow: none;

    .su-session-title {
      color: #1e3a8a;
    }

    .su-msg-ico.is-active {
      color: #2563eb;
    }
  }
}

.su-session-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
}

.su-session-main {
  flex: 1;
  min-width: 0;
}

.su-session-title-line {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 4px;
}

.su-msg-ico {
  font-size: 14px;
  color: #c0c4cc;
}

.su-session-title {
  margin: 0;
  font-size: 13px;
  font-weight: 500;
  color: #303133;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.su-session-meta {
  margin: 0;
  font-size: 12px;
  color: #909399;
}

.su-session-del {
  opacity: 0;
  flex-shrink: 0;
  border: none;
  background: transparent;
  cursor: pointer;
  padding: 4px;
  border-radius: 4px;
  transition: opacity 0.15s;

  &:hover:not(:disabled) {
    background: #fde2e2;
    .el-icon-delete {
      color: #f56c6c;
    }
  }

  .el-icon-delete {
    font-size: 14px;
    color: #909399;
  }

  .el-icon-delete.is-disabled {
    color: #e4e7ed;
    cursor: not-allowed;
  }
}

/* 右侧对话区样式续：头部、消息区等 */
.su-main-head {
  flex-shrink: 0;
  min-height: 52px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 8px 14px;
  background: #fff;
  border-bottom: 1px solid #e2e8f0;
  box-shadow: none;
}

.su-head-brand {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
  flex: 1 1 0;
}

.su-main-back-btn {
  flex-shrink: 0;
  width: 36px;
  height: 36px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 0;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  background: #f8fafc;
  color: #475569;
  cursor: pointer;
  transition: background 0.15s ease, border-color 0.15s ease, color 0.15s ease;

  &:hover {
    background: #f1f5f9;
    border-color: #cbd5e1;
    color: #334155;
  }

  .el-icon-arrow-left {
    font-size: 16px;
    font-weight: 600;
  }
}

.su-workspace-max-btn {
  flex-shrink: 0;
  width: 36px;
  height: 36px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 0;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  background: #f8fafc;
  color: #475569;
  cursor: pointer;
  transition:
    background 0.15s ease,
    color 0.15s ease,
    border-color 0.15s ease,
    box-shadow 0.15s ease;

  i {
    font-size: 16px;
  }

  &:hover {
    background: #fff;
    color: #2563eb;
    border-color: #cbd5e1;
    box-shadow: 0 1px 4px rgba(15, 23, 42, 0.06);
  }

  &:focus {
    outline: none;
  }

  &:focus-visible {
    outline: 2px solid rgba(37, 99, 235, 0.35);
    outline-offset: 2px;
  }
}

.su-head-logo {
  width: 36px;
  height: 36px;
  border-radius: 10px;
  object-fit: cover;
  flex-shrink: 0;
  border: 1px solid #e5e7eb;
  box-shadow: 0 2px 8px rgba(15, 23, 42, 0.08);
}

/* 无 iconUrl 或远程图标加载失败时：使用内置技能占位图（与设计稿一致） */
.su-head-logo--placeholder {
  object-fit: cover;
}

.su-head-texts {
  min-width: 0;
}

.su-head-title {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  letter-spacing: -0.02em;
  color: #0f172a;
  line-height: 1.35;
}

.su-head-desc {
  margin: 4px 0 0;
  font-size: 12px;
  line-height: 1.45;
  color: #64748b;
  min-width: 0;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 100%;
}

.su-messages-outer {
  flex: 1 1 0%;
  min-height: 0;
  position: relative;
  display: flex;
  flex-direction: column;
}

.su-messages-wrap {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overflow-x: hidden;
  padding: 12px 14px;
  /* 隐藏滚动条，保留滚轮/触控滑动（与 .fixed-header + .app-main 一致） */
  scrollbar-width: none;
  -ms-overflow-style: none;

  &::-webkit-scrollbar {
    width: 0;
    height: 0;
    display: none;
  }
}

.skill-scroll-to-bottom-btn {
  position: absolute;
  left: 50%;
  bottom: 24px;
  transform: translateX(-50%);
  z-index: 8;
  width: 40px;
  height: 40px;
  padding: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #fff;
  border: 1px solid rgba(0, 0, 0, 0.08);
  border-radius: 50%;
  box-shadow: 0 2px 12px rgba(0, 0, 0, 0.12), 0 0 0 1px rgba(59, 130, 246, 0.15);
  color: #409eff;
  cursor: pointer;
  transition: box-shadow 0.2s, transform 0.2s;
  outline: none;

  i {
    font-size: 18px;
    font-weight: 600;
  }

  &:hover {
    box-shadow: 0 4px 16px rgba(59, 130, 246, 0.25), 0 0 0 1px rgba(59, 130, 246, 0.3);
    transform: translateX(-50%) scale(1.05);
  }

  &:active {
    transform: translateX(-50%) scale(0.98);
  }
}

.scroll-btn-fade-enter-active,
.scroll-btn-fade-leave-active {
  transition: opacity 0.2s;
}

.scroll-btn-fade-enter,
.scroll-btn-fade-leave-to {
  opacity: 0;
}

.su-messages-inner {
  max-width: var(--skill-chat-thread-max-width);
  margin: 0 auto;
}

.su-empty {
  text-align: center;
  padding: 28px 12px 32px;
  max-width: 560px;
  margin: 0 auto;
}

.su-empty-visual {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  margin-bottom: 22px;
  padding: 10px;
  border-radius: 28px;
  transition: transform 0.4s cubic-bezier(0.34, 1.3, 0.64, 1);

  &::before {
    content: '';
    position: absolute;
    width: 128px;
    height: 128px;
    border-radius: 50%;
    z-index: 0;
    /* 空状态光晕：单层柔和灰，避免多重心渐变 */
    background: radial-gradient(ellipse 85% 85% at 48% 42%, rgba(225, 229, 234, 0.65) 0%, transparent 58%);
    filter: blur(10px);
    opacity: 0.88;
    animation: su-empty-halo-breathe 5s ease-in-out infinite;
    pointer-events: none;
  }

  &::after {
    content: '';
    position: absolute;
    inset: 14px;
    border-radius: 22px;
    border: 1px solid rgba(148, 163, 184, 0.14);
    z-index: 0;
    opacity: 0;
    transition: opacity 0.35s ease;
    pointer-events: none;
  }

  &:hover {
    transform: translateY(-3px);

    &::before {
      opacity: 1;
    }

    &::after {
      opacity: 1;
    }

    .su-empty-icon {
      transform: scale(1.05);
      box-shadow:
        0 12px 36px rgba(15, 23, 42, 0.14),
        0 4px 12px rgba(15, 23, 42, 0.08),
        0 0 0 1px rgba(255, 255, 255, 0.65) inset;
    }
  }
}

.su-empty-icon {
  position: relative;
  z-index: 1;
  width: 72px;
  height: 72px;
  border-radius: 18px;
  object-fit: cover;
  border: 1px solid rgba(226, 232, 240, 0.95);
  transition:
    transform 0.45s cubic-bezier(0.34, 1.25, 0.64, 1),
    box-shadow 0.35s ease,
    border-color 0.25s ease;
  box-shadow:
    0 10px 28px rgba(15, 23, 42, 0.1),
    0 2px 8px rgba(15, 23, 42, 0.06),
    0 0 0 1px rgba(255, 255, 255, 0.55) inset;

  &.su-empty-icon--placeholder {
    object-fit: cover;
  }
}

@keyframes su-empty-halo-breathe {
  0%,
  100% {
    transform: scale(1);
    opacity: 0.82;
  }

  50% {
    transform: scale(1.06);
    opacity: 0.98;
  }
}

@media (prefers-reduced-motion: reduce) {
  .su-empty-visual {
    transition: none;

    &::before {
      animation: none;
    }

    &:hover {
      transform: none;

      .su-empty-icon {
        transform: none;
      }
    }
  }

  .su-empty-icon {
    transition: none;
  }
}

.su-empty-title {
  margin: 0 0 10px;
  font-size: 19px;
  font-weight: 600;
  letter-spacing: -0.03em;
  color: #0f172a;
}

.su-empty-hint {
  margin: 0;
  font-size: 14px;
  line-height: 1.55;
  color: #64748b;
}

.su-empty-prompts {
  margin-top: 28px;
  text-align: left;
}

.su-empty-prompts-label {
  display: block;
  font-size: 11px;
  font-weight: 600;
  text-transform: uppercase;
  letter-spacing: 0.06em;
  color: #94a3b8;
  margin-bottom: 10px;
}

.su-empty-prompts-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.su-prompt-chip {
  width: 100%;
  text-align: left;
  padding: 10px 14px;
  font-size: 13px;
  line-height: 1.45;
  color: #334155;
  background: #fff;
  border: 1px solid #e2e8f0;
  border-radius: 12px;
  cursor: pointer;
  transition:
    border-color 0.15s ease,
    box-shadow 0.15s ease,
    background 0.15s ease;

  &:hover:not(:disabled) {
    border-color: #93c5fd;
    box-shadow: 0 4px 14px rgba(37, 99, 235, 0.1);
    background: #f8fafc;
  }

  &:disabled {
    opacity: 0.55;
    cursor: not-allowed;
  }
}

.chat-messages.skill-chat-messages {
  width: 100%;
  padding-top: 14px;
}

.skill-chat-messages {
  ::v-deep .markdown-preview-root .markdown-preview {
    background: transparent;
    font-size: var(--skill-chat-assistant-reply-font-size);
    line-height: var(--skill-chat-assistant-reply-line-height);
  }

  /* MarkdownPreview 内 table 默认 13px，此处与助手正文字号统一 */
  ::v-deep .markdown-preview-root .markdown-preview table {
    font-size: var(--skill-chat-assistant-reply-font-size);
  }

  ::v-deep .markdown-preview-root .markdown-preview th,
  ::v-deep .markdown-preview-root .markdown-preview td {
    font-size: inherit;
    padding-top: 13px;
    padding-bottom: 13px;
  }

  .message-item {
    display: grid;
    align-items: flex-start;
    margin-bottom: 20px;
    transition: background 0.15s;
    position: relative;

    &.assistant {
      grid-template-columns:
        var(--skill-chat-assistant-gutter)
        minmax(0, var(--skill-chat-answer-col-width))
        minmax(0, 1fr);

      .message-avatar {
        grid-column: 1;
        justify-self: center;
        margin-left: 0;
        margin-right: 0;
      }

      .message-wrapper {
        grid-column: 2;
        min-width: 0;
        max-width: 100%;
        align-items: flex-start;
      }

      .message-content {
        margin-left: 0;
        margin-right: auto;
      }
    }

    &.user {
      /* 与助手同款三列轨：第 2 列放提问气泡（右缘与回复框一致），头像在第 3 列（回复区域右侧） */
      grid-template-columns:
        var(--skill-chat-assistant-gutter)
        minmax(0, var(--skill-chat-answer-col-width))
        minmax(0, 1fr);

      .su-user-line-1 {
        display: contents;
      }

      .su-user-bubble-track {
        grid-column: 2;
        grid-row: 1;
        display: flex;
        justify-content: flex-end;
        align-items: center;
        min-width: 0;
      }

      .su-user-bubble-track .message-content {
        flex: 0 1 auto;
        min-width: 0;
        max-width: 100%;
      }

      .message-avatar.user {
        grid-column: 3;
        grid-row: 1;
        justify-self: start;
        align-self: center;
        margin-left: 6px;
        margin-right: 0;
      }

      .su-user-stack {
        grid-column: 2;
        grid-row: 2;
        display: flex;
        flex-direction: column;
        align-items: flex-end;
        width: 100%;
        max-width: 100%;
        min-width: 0;
        margin-top: 6px;
        box-sizing: border-box;

        .su-user-attach-row {
          margin-top: 0;
        }
      }

      .message-avatar {
        flex-shrink: 0;
      }

      .message-content {
        margin-left: 0;
        margin-right: 0;
      }
    }
  }

  .message-item .message-avatar {
    margin-left: 0;
    margin-right: 0;
  }

  .message-avatar {
    width: var(--skill-chat-avatar-size);
    height: var(--skill-chat-avatar-size);
    border-radius: 50%;
    display: flex;
    align-items: center;
    justify-content: center;
    margin: 0 var(--skill-chat-avatar-margin-x);
    flex-shrink: 0;
    font-size: 16px;

    &.user {
      background: #dbeafe;
      color: #2563eb;
    }

    &.assistant {
      background: #f3f4f6;
      color: #6b7280;
    }

    @media (max-width: 768px) {
      display: none;
      margin: 0;
      width: 0;
      height: 0;
    }
  }

  .message-wrapper {
    flex: 1;
    min-width: 0;
    display: flex;
    flex-direction: column;
    max-width: 100%;
  }

  .message-content {
    padding: 10px 14px;
    border-radius: 12px;
    word-wrap: break-word;
    word-break: break-word;
    box-shadow: none;
    width: fit-content;
    max-width: 100%;

    .message-text {
      font-size: 14px;
      line-height: 1.5;
    }
  }

  .message-item.user .message-content {
    background: rgba(37, 99, 235, 0.9);
    border: 1px solid rgba(255, 255, 255, 0.32);
    border-radius: 16px 16px 4px 16px;
    margin-left: 0;
    margin-right: 0;
    box-shadow: 0 2px 8px rgba(15, 23, 42, 0.12);
    backdrop-filter: blur(8px);
    -webkit-backdrop-filter: blur(8px);
    /* 宽度随内容；满宽时左缘与助手回复正文左缘对齐（同属 Grid 第 2 列） */
    width: fit-content;
    max-width: 100%;
    box-sizing: border-box;

    .message-text.user-text {
      color: #ffffff;
      white-space: pre-wrap;
    }
  }

  /* 本轮用户消息下方：ack 已收到（与输入条解耦） */
  /* 签收表情：在用户蓝色气泡外侧正下方（不在气泡内）、无文案 */
  .su-stream-ack-under-bubble {
    display: flex;
    justify-content: flex-start;
    width: 100%;
    align-self: flex-start;
    margin-top: 8px;
    margin-bottom: 2px;
    padding-left: 2px;
    line-height: 1;
    user-select: none;
  }

  .message-item.user .su-stream-ack-under-bubble {
    justify-content: flex-end;
    align-self: flex-end;
    padding-right: 2px;
    padding-left: 0;
    width: auto;
  }

  .su-stream-get-sticker {
    display: block;
    width: 36px;
    height: auto;
    flex-shrink: 0;
    transform-origin: bottom left;
    animation:
      su-receipt-pop 0.52s cubic-bezier(0.34, 1.35, 0.64, 1) forwards,
      su-stream-ack-float 2.35s ease-in-out 0.52s infinite;
    filter: drop-shadow(0 2px 8px rgba(249, 115, 22, 0.25));
  }

  .su-reply-meta {
    margin: 0 0 8px;
    padding: 6px 10px;
    font-size: 12px;
    line-height: 1.45;
    color: #64748b;
    background: #f1f5f9;
    border-radius: 8px;
    border-left: 3px solid #94a3b8;
  }

  .su-reply-meta-label {
    font-weight: 600;
    color: #475569;
    margin-right: 4px;
  }

  .su-reply-meta-quote {
    color: #334155;
  }

  .su-reply-meta-time {
    color: #64748b;
    white-space: nowrap;
  }

  .message-item.assistant .message-content {
    background: transparent;
    border-radius: 0;
    padding: 0;
    /* 与 Grid 第 2 列同宽，避免正文列宽 + border 与输入条视觉差 1～2px */
    width: 100%;
    max-width: 100%;
    min-width: 0;
    box-sizing: border-box;

    .message-text.markdown-body {
      width: 100%;
      padding: 18px 20px;
      box-sizing: border-box;
      background: var(--skill-assistant-bubble-bg);
      border: 1px solid var(--skill-assistant-bubble-border);
      border-radius: 16px;
      border-left: 4px solid var(--skill-assistant-bubble-accent);
      box-shadow: var(--skill-assistant-bubble-shadow);
      font-size: var(--skill-chat-assistant-reply-font-size);
      line-height: var(--skill-chat-assistant-reply-line-height);
      color: #1e293b;
    }

    .message-text {
      width: 100%;
    }
  }

  @media (max-width: 768px) {
    .message-item .message-actions-row .message-actions {
      opacity: 1;
    }

    .message-item.assistant {
      grid-template-columns: minmax(0, 1fr);
    }

    .message-item.assistant .message-wrapper {
      grid-column: 1;
    }

    /* 用户消息：单列；首行仍為氣泡+頭像 flex，與助手同寬 */
    .message-item.user {
      margin-left: 0;
      width: 100%;
      max-width: 100%;
      grid-template-columns: minmax(0, 1fr);

      .su-user-line-1 {
        grid-column: 1;
        grid-row: 1;
        display: flex;
        flex-direction: row;
        flex-wrap: nowrap;
        align-items: center;
        justify-content: flex-end;
        width: 100%;
        column-gap: 6px;
        box-sizing: border-box;
      }

      .su-user-bubble-track {
        flex: 1 1 auto;
        min-width: 0;
        max-width: calc(100% - var(--skill-chat-avatar-size) - 6px);
      }

      .message-avatar.user {
        margin-left: 0;
      }

      .su-user-stack {
        grid-column: 1;
        grid-row: 2;
        max-width: 100%;
      }

      .message-avatar {
        display: flex !important;
        width: var(--skill-chat-avatar-size) !important;
        height: var(--skill-chat-avatar-size) !important;
        margin: 0 var(--skill-chat-avatar-margin-x);
      }
    }
  }

  .message-actions-row {
    display: flex;
    align-items: center;
    gap: 8px;
    margin-top: 6px;
    width: 100%;
    min-height: 28px;
    position: relative;
  }

  .message-actions {
    display: flex;
    align-items: center;
    gap: 2px;
    opacity: 0;
    transition: opacity 0.15s ease;
    margin-top: 6px;
    justify-content: flex-start;

    .el-button {
      padding: 0;
      width: 24px;
      height: 24px;
      min-height: 24px;
      border-radius: 6px;
      color: #6b7280;
      background: transparent;
      transition: all 0.2s ease;

      &:hover {
        background: #f3f4f6;
        color: #374151;
      }

      &.action-icon-btn {
        width: 24px;
        height: 24px;
        min-width: 24px;
        padding: 0;

        .action-icon {
          width: 15px;
          height: 15px;
          vertical-align: middle;
          display: inline-block;
        }
      }
    }
  }

  .message-actions.assistant-actions {
    justify-content: flex-start;
  }

  .message-actions.user-actions {
    margin-left: 0;
    justify-content: flex-end;
  }

  .message-item.user .message-actions-row--user {
    width: fit-content;
    max-width: 100%;
    align-self: flex-end;
    justify-content: flex-end;
  }

  .message-item.assistant .message-actions-row--assistant {
    width: 100%;
  }

  .message-item:hover .message-actions-row .message-actions {
    opacity: 1;
    pointer-events: auto;
  }

  .typing-inline .dots,
  .message-text.typing-inline .dots {
    display: inline-flex;
    gap: 4px;
    align-items: center;

    span {
      width: 6px;
      height: 6px;
      border-radius: 50%;
      background: #9ca3af;
      animation: skill-bounce 1.4s infinite ease-in-out both;

      &:nth-child(2) {
        animation-delay: 0.2s;
      }

      &:nth-child(3) {
        animation-delay: 0.4s;
      }
    }
  }

  .typing-inline {
    margin-top: 4px;
    min-height: 20px;
    display: flex;
    align-items: center;
    gap: 6px;

    .typing-stage-text {
      color: #6b7280;
      font-size: 13px;
    }
  }
}

@keyframes su-receipt-pop {
  0% {
    transform: scale(0.6);
    opacity: 0;
  }

  70% {
    transform: scale(1.08);
    opacity: 1;
  }

  100% {
    transform: scale(1);
  }
}

@keyframes su-stream-ack-float {
  0%,
  100% {
    transform: scale(1) translateY(0) rotate(-2deg);
  }

  50% {
    transform: scale(1.05) translateY(-3px) rotate(3deg);
  }
}

@keyframes skill-bounce {
  0%,
  80%,
  100% {
    transform: scale(0);
  }

  40% {
    transform: scale(1);
  }
}

@media (prefers-reduced-motion: reduce) {
  .skill-chat-messages .su-stream-get-sticker {
    animation: su-receipt-pop 0.52s cubic-bezier(0.34, 1.35, 0.64, 1) forwards;
  }
}

.su-msg-att-preview {
  margin-bottom: 8px;
  width: 100%;
}

.su-msg-att-preview--user {
  margin-top: 6px;
}

.su-input-bar {
  flex-shrink: 0;
  border-top: 1px solid rgba(15, 23, 42, 0.06);
  /* 与 .su-messages-wrap 左右 padding 一致，保证轨道与消息区同宽居中 */
  padding: 10px 14px;
  background: #fafbfc;
  box-shadow: 0 -4px 20px rgba(15, 23, 42, 0.05);
}

.su-input-track {
  max-width: var(--skill-chat-thread-max-width);
  margin: 0 auto;
  width: 100%;
  box-sizing: border-box;
}

.su-input-inner {
  box-sizing: border-box;
  /* 与 Grid 正文列一致：左轨 + 正文宽度；width 勿用 100%+margin-left 否则会撑破轨道 */
  margin-left: var(--skill-chat-assistant-gutter);
  margin-right: auto;
  width: calc(100% - var(--skill-chat-assistant-gutter));
  max-width: var(--skill-chat-answer-col-width);
}

.su-compose {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 6px;
  box-sizing: border-box;
  width: 100%;
  padding: 8px;
  border: 1px solid rgba(15, 23, 42, 0.08);
  border-radius: 12px;
  background: #ffffff;
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.05);
}

.su-compose-row {
  display: flex;
  align-items: flex-end;
  gap: 8px;
}

.su-file-input {
  display: none;
}

.su-pin-btn {
  flex-shrink: 0;
  width: 36px !important;
  height: 36px !important;
  min-width: 36px !important;
  padding: 0 !important;
  margin: 0 !important;
  border-radius: 10px !important;
  border: none !important;
  outline: none !important;
  background: #ffffff !important;
  color: #64748b !important;
  box-shadow:
    0 1px 2px rgba(15, 23, 42, 0.05),
    0 2px 6px rgba(15, 23, 42, 0.06);
  transition:
    color 0.15s ease,
    background 0.15s ease,
    box-shadow 0.15s ease;

  &:hover:not(.is-disabled):not([disabled]) {
    color: #334155 !important;
    border: none !important;
    background: #fff !important;
    box-shadow:
      0 2px 6px rgba(15, 23, 42, 0.07),
      0 4px 14px rgba(15, 23, 42, 0.08);
  }

  &:focus {
    color: #334155 !important;
    border: none !important;
  }

  &:focus-visible {
    outline: 2px solid rgba(148, 163, 184, 0.55);
    outline-offset: 2px;
  }

  &.is-disabled,
  &[disabled] {
    opacity: 0.5;
    cursor: not-allowed;
  }
}

.su-pin-btn.el-button--text {
  border-color: transparent !important;
}

.su-pin-ico {
  width: 18px;
  height: 18px;
  display: block;
  margin: 0 auto;
  pointer-events: none;
}

.su-textarea {
  flex: 1;
  min-width: 0;

  ::v-deep .el-textarea__inner {
    border: none;
    background: transparent;
    padding: 8px 6px;
    resize: none;
    box-shadow: none;
    font-size: 14px;
    line-height: 1.55;
    color: #1e293b;
    scrollbar-width: none;
    -ms-overflow-style: none;
    &::-webkit-scrollbar {
      width: 0;
      height: 0;
      display: none;
    }
    &::placeholder {
      color: #94a3b8;
    }

    &:focus {
      box-shadow: none;
    }
  }
}

.su-send-btn {
  flex-shrink: 0;
  width: 40px;
  height: 40px;
  padding: 0 !important;
  min-width: 40px;
  border: none;
  border-radius: 12px !important;
  background: var(--skill-primary) !important;
  border-color: transparent !important;
  box-shadow: 0 3px 10px rgba(37, 99, 235, 0.28);

  &:hover,
  &:focus {
    background: #1d4ed8 !important;
    box-shadow: 0 5px 14px rgba(37, 99, 235, 0.32);
  }

  &.is-disabled,
  &[disabled] {
    opacity: 0.55;
    box-shadow: none;
  }
}

/* 与 agentChat .btn-interrupt-wrap / .btn-interrupt-icon 对齐，尺寸按本页 40px 发送钮微调 */
.su-interrupt-wrap {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  border-radius: 50%;
  cursor: default;
  opacity: 0.5;
  transition: opacity 0.2s;

  &.is-loading {
    cursor: pointer;
    opacity: 1;

    &:hover .su-interrupt-icon svg circle:first-child {
      fill: #c4b5fd;
    }
  }

  &:focus {
    outline: none;
  }

  &:focus-visible {
    box-shadow: 0 0 0 2px rgba(124, 58, 237, 0.45);
    border-radius: 50%;
  }
}

.su-interrupt-icon {
  display: inline-flex;
  width: 27px;
  height: 27px;

  svg {
    width: 100%;
    height: 100%;
    display: block;
  }
}

.su-missing {
  padding: 48px;
  text-align: center;
  color: #909399;
}
</style>

<style lang="scss">
/* 非 scoped：会话列表隐藏滚动条，保留滚轮/触控滚动（覆盖 AppMain 全局 webkit 条样式） */
.skill-use-root.agent-chat-page .su-session-list {
  scrollbar-width: none;
  -ms-overflow-style: none;
}

.skill-use-root.agent-chat-page .su-session-list::-webkit-scrollbar {
  width: 0;
  height: 0;
  display: none;
}
</style>
