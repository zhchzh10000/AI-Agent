<template>
  <div class="partner-page-fill skill-use-fill" :style="partnerFillStyle">
    <div class="partner-page">
      <header class="partner-header">
      <h1 class="partner-header__title">我的智能伙伴</h1>
      <div class="partner-header__actions">
        <el-tooltip content="新话题（下一条不带历史上下文）" placement="top">
          <button
            type="button"
            class="partner-icon-btn"
            :class="{ 'is-active': newTopicPending }"
            @click="startNewTopic"
          >
            <svg class="partner-clear-icon" viewBox="0 0 24 24" fill="none" aria-hidden="true">
              <path d="M12 5v14M5 12h14" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" />
            </svg>
          </button>
        </el-tooltip>
        <el-tooltip content="清空上下文" placement="top">
          <button type="button" class="partner-icon-btn" @click="handleClearContext">
            <svg class="partner-clear-icon" viewBox="0 0 24 24" fill="none" aria-hidden="true">
              <path d="M3 6h18" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" />
              <path d="M8 6V4.5A1.5 1.5 0 0 1 9.5 3h5A1.5 1.5 0 0 1 16 4.5V6" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" />
              <path d="M10 11v6M14 11v6" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" />
              <path d="M6 6l1 14.5A1.5 1.5 0 0 0 8.5 22h7a1.5 1.5 0 0 0 1.5-1.5L18 6" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" />
            </svg>
          </button>
        </el-tooltip>
        <el-tooltip content="刷新" placement="top">
          <button type="button" class="partner-icon-btn" @click="handleRefresh">
            <i class="el-icon-refresh" />
          </button>
        </el-tooltip>
        <el-tooltip :content="isFullscreen ? '退出全屏' : '全屏'" placement="top">
          <button type="button" class="partner-icon-btn" @click="toggleFullscreen">
            <i :class="isFullscreen ? 'el-icon-copy-document' : 'el-icon-full-screen'" />
          </button>
        </el-tooltip>
        <el-tooltip content="设置" placement="top">
          <button type="button" class="partner-icon-btn" @click="goSettings">
            <i class="el-icon-setting" />
          </button>
        </el-tooltip>
        <el-tooltip content="帮助" placement="top">
          <button type="button" class="partner-icon-btn" @click="showHelp">
            <span class="partner-help-icon">?</span>
          </button>
        </el-tooltip>
      </div>
    </header>

    <main class="partner-main" ref="mainArea">
      <div class="partner-messages-outer">
        <div class="partner-messages-wrap" ref="messagesContainer" @scroll="onMessagesScroll">
          <div
            class="partner-messages-column"
            ref="messagesColumn"
            :class="{
              'is-welcome': showWelcome,
              'has-thread': !showWelcome && !threadLoading,
              'is-loading': threadLoading
            }"
          >
            <div v-if="threadLoading" class="partner-thread-loading">
              <div class="partner-thread-loading__icon">
                <i class="el-icon-loading" />
              </div>
              <p class="partner-thread-loading__text">正在加载对话…</p>
            </div>

            <div v-else-if="threadLoadFailed" class="partner-thread-error">
              <div class="partner-thread-error__icon">
                <i class="el-icon-warning-outline" />
              </div>
              <p class="partner-thread-error__text">对话加载失败，请检查网络后重试</p>
              <button type="button" class="partner-thread-error__retry" @click="retryLoadThread">
                重新加载
              </button>
            </div>

            <div v-else-if="showWelcome" class="partner-welcome">
              <div class="partner-welcome__icon">
                <svg viewBox="0 0 48 48" width="40" height="40" aria-hidden="true">
                  <path
                    fill="#fff"
                    d="M24 6l3.2 9.8h10.3L28.5 22l3.2 9.8L24 26.6l-9.7 3.2L19.5 22 10.5 15.8h10.3L24 6z"
                  />
                </svg>
              </div>
              <h2 class="partner-welcome__title">您好！我是您的智能伙伴</h2>
              <p class="partner-welcome__desc">我可以帮助您处理各种任务，请告诉我您需要什么帮助</p>
              <p class="partner-welcome__tip">
                <i class="el-icon-info" />
                可在输入框左侧选择技能或知识库 Agent，获得更专业的帮助
              </p>
            </div>

            <div v-else class="partner-messages-list">
              <template v-for="(m, index) in messages">
              <div
                v-if="index > 0 && m.isNewTopic"
                :key="'topic-' + (m.id || index)"
                class="partner-topic-divider"
                aria-label="新话题"
              >
                <span class="partner-topic-divider__line" />
                <span class="partner-topic-divider__label">新话题</span>
                <span class="partner-topic-divider__line" />
              </div>
              <div
                :key="m.id || 'm-' + index"
                class="partner-msg-row"
                :class="m.role"
              >
                <template v-if="m.role === 'assistant'">
                  <div class="partner-msg-bubble assistant">
                    <div
                      v-if="m.replyToMessageId || m.quotePreview || m.elapsedMs"
                      class="partner-reply-meta"
                      :title="m.quotePreview || ''"
                    >
                      <span class="partner-reply-meta-label">↳ 回复</span>
                      <span class="partner-reply-meta-quote">{{ m.quotePreview || '您的问题' }}</span>
                      <span v-if="m.elapsedMs != null" class="partner-reply-meta-time">· 用时 {{ formatSkillElapsed(m.elapsedMs) }}</span>
                    </div>
                    <div
                      v-if="m.streaming && !(m.content || '').trim()"
                      class="partner-typing-inline"
                    >
                      <span class="dots"><span /><span /><span /></span>
                    </div>
                    <MarkdownPreview
                      v-else
                      :key="'asst-' + (m.id || index) + (m.streaming ? '-stream' : '-echo')"
                      :content="m.content || ''"
                      :references="m.streaming ? [] : (m.references || [])"
                      :lazy="false"
                      :mermaid-lazy-mode="m.streaming ? 'streaming' : 'echo'"
                      @rendered="onPartnerMarkdownRendered"
                      @diagramRendered="onPartnerMarkdownRendered"
                    />
                  </div>
                  <ChatAttachmentPreview
                    v-if="m.attachments && m.attachments.length"
                    class="partner-msg-attachments is-assistant"
                    :attachments="m.attachments"
                    :removable="false"
                    linkable
                    :link-resolver="resolvePartnerFileHref"
                  />
                  <div
                    v-if="canShowAssistantMessageActions(m)"
                    class="partner-msg-actions-row partner-msg-actions-row--assistant"
                  >
                    <div class="partner-msg-actions assistant-actions">
                      <el-button
                        type="text"
                        size="mini"
                        class="action-icon-btn"
                        :title="copySuccessKey === (m.id || 'msg-' + index) ? '已复制' : '复制'"
                        @click="copyMessage(m.content, m, index)"
                      >
                        <svg v-if="copySuccessKey === (m.id || 'msg-' + index)" class="action-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M20 6L9 17l-5-5"/></svg>
                        <svg v-else class="action-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><rect x="9" y="9" width="13" height="13" rx="2" ry="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/></svg>
                      </el-button>
                      <el-button
                        v-if="canDeleteMessage(m)"
                        type="text"
                        size="mini"
                        class="action-icon-btn"
                        title="删除"
                        @click.stop="deleteMessage(m)"
                      >
                        <i class="el-icon-delete" />
                      </el-button>
                    </div>
                  </div>
                </template>
                <template v-else>
                  <div class="partner-msg-bubble user">
                    <p v-if="m.content" class="partner-msg-text">{{ m.content }}</p>
                  </div>
                  <ChatAttachmentPreview
                    v-if="m.attachments && m.attachments.length"
                    class="partner-msg-attachments is-user"
                    :attachments="m.attachments"
                    :removable="false"
                  />
                  <div
                    v-if="isPendingUserMessage(m)"
                    class="partner-stream-ack"
                    title="已收到"
                    role="img"
                    aria-label="已收到"
                  >
                    <svg class="partner-stream-get-sticker" viewBox="0 0 48 40" fill="none" xmlns="http://www.w3.org/2000/svg" aria-hidden="true">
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
                    v-if="canShowUserMessageActions(m)"
                    class="partner-msg-actions-row partner-msg-actions-row--user"
                  >
                    <div class="partner-msg-actions user-actions">
                      <el-button
                        v-if="(m.content || '').trim()"
                        type="text"
                        size="mini"
                        class="action-icon-btn"
                        :title="copySuccessKey === (m.id || 'msg-' + index) ? '已复制' : '复制'"
                        @click.stop="copyMessage(m.content, m, index)"
                      >
                        <svg v-if="copySuccessKey === (m.id || 'msg-' + index)" class="action-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M20 6L9 17l-5-5"/></svg>
                        <svg v-else class="action-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><rect x="9" y="9" width="13" height="13" rx="2" ry="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/></svg>
                      </el-button>
                      <el-button
                        type="text"
                        size="mini"
                        class="action-icon-btn"
                        title="删除"
                        @click.stop="deleteMessage(m)"
                      >
                        <i class="el-icon-delete" />
                      </el-button>
                    </div>
                  </div>
                </template>
              </div>
              </template>
            </div>
          </div>
        </div>
        <transition name="scroll-btn-fade">
          <button
            v-show="showScrollToBottom && !showWelcome"
            type="button"
            class="partner-scroll-to-bottom-btn"
            title="回到底部"
            @click="onScrollToBottomClick"
          >
            <i class="el-icon-arrow-down" />
          </button>
        </transition>
      </div>
    </main>

    <footer class="partner-footer">
      <div class="partner-compose-wrap">
        <div class="partner-compose-inner">
        <div v-if="newTopicPending" class="partner-newtopic-tag" title="下一条消息不带历史上下文">
          <i class="el-icon-magic-stick" />
          <span>新话题</span>
          <i class="el-icon-close partner-newtopic-tag__close" @click="cancelNewTopic" />
        </div>
        <div v-if="activeInstance || activeAgent" class="partner-chips-row">
          <div v-if="activeInstance" class="partner-skill-chip">
            <i class="el-icon-magic-stick" />
            <span>{{ activeInstance.displayName || activeInstance.name }}</span>
            <i class="el-icon-close partner-skill-chip__close" @click="clearSkill" />
          </div>
          <div v-if="activeAgent" class="partner-agent-chip">
            <i class="el-icon-cpu" />
            <span>{{ activeAgent.name }}</span>
            <i class="el-icon-close partner-agent-chip__close" @click="clearAgent" />
          </div>
        </div>

        <ChatAttachmentPreview
          v-if="attachments.length"
          :attachments="attachments"
          @remove="removeAttachment"
        />

        <div class="partner-compose-bar">
          <div class="partner-compose-left">
            <button
              type="button"
              class="partner-plus-btn"
              :class="{ 'is-open': composeMenuOpen }"
              @click="toggleComposeMenu"
            >
              <i :class="composeMenuOpen ? 'el-icon-close' : 'el-icon-plus'" />
            </button>

            <transition name="partner-menu-fade">
              <div v-show="composeMenuOpen" class="partner-compose-popup" @mousedown.prevent>
                <div class="partner-compose-menu">
                  <button type="button" class="partner-menu-item" @click="triggerFileUpload">
                    <i class="el-icon-upload2" />
                    <span>上传文件或图片</span>
                  </button>
                  <button
                    type="button"
                    class="partner-menu-item"
                    :class="{ 'is-active': skillSubmenuOpen }"
                    @click="openSkillFlyout"
                  >
                    <i class="el-icon-magic-stick" />
                    <span>技能</span>
                    <i class="el-icon-arrow-right partner-menu-arrow" />
                  </button>
                  <button
                    type="button"
                    class="partner-menu-item"
                    :class="{ 'is-active': agentSubmenuOpen }"
                    @click="openAgentFlyout"
                  >
                    <i class="el-icon-cpu" />
                    <span>知识库 Agent</span>
                    <i class="el-icon-arrow-right partner-menu-arrow" />
                  </button>
                </div>

                <transition name="partner-flyout-slide">
                  <div v-if="skillSubmenuOpen" class="partner-compose-flyout">
                    <div class="partner-compose-flyout__title">选择技能</div>
                    <div class="partner-compose-flyout__body">
                      <div v-if="instancesLoading" class="partner-compose-flyout__empty">加载中…</div>
                      <template v-else-if="instances.length">
                        <button
                          v-for="item in instances"
                          :key="item.instanceId"
                          type="button"
                          class="partner-skill-option"
                          :class="{ 'is-active': activeInstance && activeInstance.instanceId === item.instanceId }"
                          @click="selectInstance(item)"
                        >
                          <span class="partner-skill-option__name">{{ item.displayName || item.name }}</span>
                          <span class="partner-skill-option__tag">
                            {{ item.instanceType === 'installed' ? '已安装' : '自建' }}
                          </span>
                        </button>
                      </template>
                      <div v-else class="partner-compose-flyout__empty">
                        暂无可用技能
                        <el-button type="text" size="mini" @click="goManage">去安装</el-button>
                      </div>
                    </div>
                  </div>
                </transition>

                <transition name="partner-flyout-slide">
                  <div v-if="agentSubmenuOpen" class="partner-compose-flyout partner-compose-flyout--agent">
                    <div class="partner-compose-flyout__title">选择知识库 Agent</div>
                    <div class="partner-compose-flyout__body">
                      <div v-if="agentsLoading" class="partner-compose-flyout__empty">加载中…</div>
                      <template v-else-if="agents.length">
                        <button
                          v-for="item in agents"
                          :key="item.uniqueKey"
                          type="button"
                          class="partner-skill-option"
                          :class="{ 'is-active': activeAgent && activeAgent.uniqueKey === item.uniqueKey }"
                          @click="selectAgent(item)"
                        >
                          <span class="partner-skill-option__name">{{ item.name }}</span>
                        </button>
                      </template>
                      <div v-else class="partner-compose-flyout__empty">暂无可用 Agent</div>
                    </div>
                  </div>
                </transition>
              </div>
            </transition>
          </div>

          <textarea
            ref="inputEl"
            v-model="input"
            class="partner-input"
            rows="1"
            placeholder="问我任何问题..."
            @keydown="onInputKeydown"
            @input="resizeInput"
          />

          <button
            type="button"
            class="partner-send-btn"
            :disabled="!canSend"
            @click="send"
          >
            <i class="el-icon-s-promotion" />
          </button>
        </div>
        </div>
      </div>
    </footer>

    <input
      ref="fileInput"
      type="file"
      class="partner-file-input"
      multiple
      accept="image/*,.pdf,.doc,.docx,.xls,.xlsx,.ppt,.pptx,.txt,.md,.zip"
      @change="onFileChange"
    />
    </div>
  </div>
</template>

<script>
import MarkdownPreview from '@/components/MarkdownPreview'
import ChatAttachmentPreview from '@/components/agentChat/ChatAttachmentPreview.vue'
import { listMyInstances, listPartnerAgents, partnerChatGetThread, partnerChatAppendMessage, partnerChatSend, partnerAgentStreamUrl, partnerChatDeleteMessage, partnerChatClearThread } from '@/api/partner'
import { loadAgentChatLastContext, partnerSettingsQueryFromAgent } from '@/utils/agentChatContext'
import { getToken } from '@/utils/auth'
import { finalizeGfmMarkdown } from '@/utils/markdownPreview'
import { stripSkillAssistantLeakMarkup } from '@/utils/skillAssistantSanitize'
import { consumeFetchSse, resolveSseEventType, extractSseChunkContent } from '@/utils/consumeFetchSse'
import {
  parseSkillChatAssistantMessageContent,
  parseSkillChatUserMessageContent,
  resolveSkillWorkspaceFileHref
} from '@/utils/skillChatMessageParse'
import {
  resolveNewTopicOnSend,
  applyIdleNewTopicDividers,
  getLastConversationActivityAt
} from '@/utils/chatNewTopic'

const ATTACHMENT_MARKER = /\n<<<skill-chat-attachments>>>[\s\S]*$/
const PARTNER_LAST_INSTANCE_KEY = 'partner:lastInstanceId'
const PARTNER_LAST_AGENT_KEY = 'partner:lastAgentUniqueKey'

export default {
  name: 'Partner',
  components: { MarkdownPreview, ChatAttachmentPreview },
  data() {
    return {
      instances: [],
      instancesLoading: false,
      agents: [],
      agentsLoading: false,
      activeInstance: null,
      activeAgent: null,
      currentSessionId: null,
      messages: [],
      /** 首次进入 / 刷新时拉取对话主线 */
      threadLoading: false,
      threadInitialLoaded: false,
      threadLoadFailed: false,
      input: '',
      attachments: [],
      pendingUserMessageIds: [],
      agentStreamControllers: {},
      streamAssistantKey: null,
      composeMenuOpen: false,
      skillSubmenuOpen: false,
      agentSubmenuOpen: false,
      isFullscreen: false,
      showScrollToBottom: false,
      partnerStickToBottom: true,
      copySuccessKey: null,
      copySuccessTimer: null,
      /** 下一条消息按新话题发送（手动点击「新话题」入口触发） */
      newTopicPending: false,
      /** 最近一次对话活动时间戳，用于 30 分钟空闲自动新话题（消息无时间戳时兜底） */
      partnerLastActivityAt: null,
      /** 递增后作废进行中的 loadThread，避免晚到的快照覆盖 send 后的本地消息 */
      _partnerThreadInvalidateSeq: 0,
      /** 发送失败且未落库助手消息时保留错误文案，避免轮询把 pending 状态恢复 */
      partnerSendFailedErrors: {}
    }
  },
  computed: {
    partnerFillStyle() {
      const footerReserve = this.$store.state.settings.footerVisible ? 36 : 0
      const bottom = 8 + footerReserve
      return {
        padding: `8px 8px ${bottom}px 8px`,
        boxSizing: 'border-box'
      }
    },
    showWelcome() {
      if (this.threadLoading || this.threadLoadFailed) return false
      return !this.messages.length && !this.pendingUserMessageIds.length
    },
    hasAttachmentUploading() {
      return (this.attachments || []).some((a) => a && a.status === 'uploading')
    },
    canSend() {
      const hasText = !!(this.input || '').trim()
      const hasReady = (this.attachments || []).some((a) => a && a.accessUrl && a.status !== 'failed')
      return (hasText || hasReady) && !this.hasAttachmentUploading && !(this.threadLoading && !this.currentSessionId)
    }
  },
  watch: {
    showWelcome(val) {
      if (val) return
      this.$nextTick(() => {
        this.syncPartnerMessagesColumnMinHeight()
        this.finishPartnerMessagesScrollToEnd()
      })
    },
    messages: {
      handler() {
        if (this.showWelcome) return
        this.$nextTick(() => {
          this.syncPartnerMessagesColumnMinHeight()
          if (this.partnerStickToBottom) {
            this.scrollToBottom()
          }
        })
      },
      deep: true
    }
  },
  created() {
    this._partnerNeedsInitialScroll = true
    /** 本实例进行中的发送（用户消息 id），用于区分「本地正在发」与「需轮询的孤儿消息」 */
    this._partnerActiveSendIds = new Set()
    this._partnerPendingPollTimer = null
    this._partnerResizeHandler = () => {
      this.syncPartnerMessagesColumnMinHeight()
      if (this.partnerStickToBottom && !this.showWelcome) {
        this.scrollToBottom(true)
      }
    }
    window.addEventListener('resize', this._partnerResizeHandler)
    this.fetchInstances()
    this.fetchAgents()
    document.addEventListener('click', this.onDocumentClick)
  },
  mounted() {
    this.scheduleInitialPartnerThreadLoad()
  },
  activated() {
    if (!this.threadInitialLoaded) return
    this.refreshPartnerThreadOnShow()
  },
  deactivated() {
    // keep-alive 缓存下离开页面：停掉轮询，返回时由 activated 重新校准
    this.stopPartnerReplyPoll()
  },
  beforeDestroy() {
    window.removeEventListener('resize', this._partnerResizeHandler)
    document.removeEventListener('click', this.onDocumentClick)
    this.stopPartnerReplyPoll()
    Object.keys(this.agentStreamControllers || {}).forEach((key) => {
      const ctrl = this.agentStreamControllers[key]
      if (ctrl) {
        try {
          ctrl.abort()
        } catch (e) { /* ignore */ }
      }
    })
    this.agentStreamControllers = {}
  },
  methods: {
    bumpPartnerThreadLoads() {
      this._partnerThreadInvalidateSeq = (this._partnerThreadInvalidateSeq || 0) + 1
    },
    partnerReplyPlaceholderKey(userMsgId) {
      return `pending-reply-${userMsgId}`
    },
    partnerErrorReplyKey(userMsgId) {
      return `error-reply-${userMsgId}`
    },
    isTerminalAssistantReply(m) {
      if (!m || m.role !== 'assistant' || m.streaming) return false
      if (this.isPersistedMessageId(m.id)) return true
      const id = String(m.id || '')
      return id.startsWith('error-reply-')
    },
    userMessageHasTerminalReply(messages, userMsgId) {
      return (messages || []).some(
        (m) =>
          m.role === 'assistant' &&
          m.replyToMessageId != null &&
          m.replyToMessageId == userMsgId &&
          this.isTerminalAssistantReply(m)
      )
    },
    injectPartnerSendFailedErrorReplies() {
      const failed = this.partnerSendFailedErrors || {}
      const keys = Object.keys(failed)
      if (!keys.length) return
      let next = [...this.messages]
      for (const key of keys) {
        const userMsgId = key
        if (this.userMessageHasTerminalReply(next, userMsgId)) {
          this.$delete(this.partnerSendFailedErrors, key)
          continue
        }
        const userIdx = next.findIndex((m) => m.id != null && m.id == userMsgId)
        if (userIdx < 0) continue
        const errKey = this.partnerErrorReplyKey(userMsgId)
        if (next.some((m) => m.id === errKey)) continue
        const errText = failed[key]
        next.splice(userIdx + 1, 0, {
          id: errKey,
          role: 'assistant',
          content: errText,
          replyToMessageId: userMsgId,
          streaming: false,
          isError: true
        })
      }
      this.messages = next
    },
    recordPartnerSendFailure(userMsgId, errText) {
      if (userMsgId == null) return
      this.$set(this.partnerSendFailedErrors, String(userMsgId), errText)
      this.injectPartnerSendFailedErrorReplies()
    },
    clearPartnerSendFailure(userMsgId) {
      if (userMsgId == null) return
      const key = String(userMsgId)
      if (this.partnerSendFailedErrors[key]) {
        this.$delete(this.partnerSendFailedErrors, key)
      }
      const errKey = this.partnerErrorReplyKey(userMsgId)
      this.messages = this.messages.filter((m) => m.id !== errKey)
    },
    /**
     * 进入/回到智能伙伴页时拉取主线（keep-alive 下 created 只跑一次）。
     * 无进行中的 send/流式时不覆盖本地占位；空闲时 force 刷新历史。
     */
    scheduleInitialPartnerThreadLoad() {
      if (this._partnerInitialLoadScheduled) return
      this._partnerInitialLoadScheduled = true
      // 等路由 replace / keep-alive 挂载稳定后再拉 thread，避免首请求被导航取消
      this.$nextTick(() => {
        requestAnimationFrame(() => {
          this.refreshPartnerThreadOnShow({ initial: true })
        })
      })
    },
    refreshPartnerThreadOnShow(options = {}) {
      if (this._partnerThreadRefreshPromise) {
        return this._partnerThreadRefreshPromise
      }
      const isInitial = options.initial === true
      if (isInitial || !this.threadInitialLoaded) {
        this.threadLoading = true
        this.threadLoadFailed = false
      }
      this._partnerThreadRefreshPromise = (async () => {
        const hasLocalSend =
          (this._partnerActiveSendIds && this._partnerActiveSendIds.size > 0) ||
          Object.keys(this.agentStreamControllers || {}).length > 0
        // 仅当本实例没有正在进行的发送时才重拉（避免覆盖本地流式/占位）
        if (!hasLocalSend) {
          const ok = await this.loadThread({
            force: true,
            retries: isInitial ? 2 : 0,
            retryDelayMs: 350
          })
          if (isInitial && !ok && !this.messages.length) {
            this.threadLoadFailed = true
          } else if (ok) {
            this.threadLoadFailed = false
          }
        }
        if (this.messages.length) {
          this.$nextTick(() => {
            this.syncPartnerMessagesColumnMinHeight()
            this.finishPartnerMessagesScrollToEnd()
            this._partnerNeedsInitialScroll = false
          })
        }
        // 离开页面期间（或在别处）生成的回答：若存在未回复的用户消息则轮询补齐
        this.reconcilePartnerReplyPoll()
      })().finally(() => {
        this.threadLoading = false
        this.threadInitialLoaded = true
        this._partnerThreadRefreshPromise = null
      })
      return this._partnerThreadRefreshPromise
    },
    async retryLoadThread() {
      this.threadLoadFailed = false
      this.threadLoading = true
      try {
        const ok = await this.loadThread({ force: true, retries: 2, retryDelayMs: 350 })
        if (!ok && !this.messages.length) {
          this.threadLoadFailed = true
        } else if (ok) {
          this.threadLoadFailed = false
          if (this.messages.length) {
            this.$nextTick(() => {
              this.syncPartnerMessagesColumnMinHeight()
              this.finishPartnerMessagesScrollToEnd()
            })
          }
        }
        this.reconcilePartnerReplyPoll()
      } finally {
        this.threadLoading = false
        this.threadInitialLoaded = true
      }
    },
    /** 仍缺回复且非本实例正在发送的用户消息（需轮询补齐） */
    partnerOrphanPendingIds() {
      const pending = this.computePendingFromMessages(this.messages)
      return pending.filter((id) => !this._partnerActiveSendIds || !this._partnerActiveSendIds.has(id))
    },
    reconcilePartnerReplyPoll() {
      const orphan = this.partnerOrphanPendingIds()
      if (orphan.length && this.currentSessionId) {
        this.startPartnerReplyPoll()
      } else {
        this.stopPartnerReplyPoll()
      }
    },
    startPartnerReplyPoll() {
      if (this._partnerPendingPollTimer != null) return
      // 最多轮询约 2 分钟（40 次 × 3s），避免回复确实未生成时无限轮询
      this._partnerPendingPollLeft = 40
      this._partnerPendingPollTimer = setInterval(async () => {
        // 本实例正在发送时让位给发送流程，避免覆盖占位/流式
        if (this._partnerActiveSendIds && this._partnerActiveSendIds.size > 0) return
        if (this.partnerOrphanPendingIds().length === 0 || this._partnerPendingPollLeft-- <= 0) {
          this.stopPartnerReplyPoll()
          return
        }
        await this.loadThread({ force: true, skipScroll: true })
        if (this.partnerOrphanPendingIds().length === 0) {
          this.stopPartnerReplyPoll()
          if (this.partnerStickToBottom) {
            this.$nextTick(() => this.finishPartnerMessagesScrollToEnd())
          }
        }
      }, 3000)
    },
    stopPartnerReplyPoll() {
      if (this._partnerPendingPollTimer != null) {
        clearInterval(this._partnerPendingPollTimer)
        this._partnerPendingPollTimer = null
      }
    },
    onDocumentClick(e) {
      if (!this.composeMenuOpen) return
      const popup = this.$el && this.$el.querySelector('.partner-compose-left')
      if (popup && !popup.contains(e.target)) {
        this.closeComposePopup()
      }
    },
    closeComposePopup() {
      this.composeMenuOpen = false
      this.skillSubmenuOpen = false
      this.agentSubmenuOpen = false
    },
    openSkillFlyout() {
      if (this.skillSubmenuOpen) {
        this.skillSubmenuOpen = false
        return
      }
      this.skillSubmenuOpen = true
      this.agentSubmenuOpen = false
    },
    openAgentFlyout() {
      if (this.agentSubmenuOpen) {
        this.agentSubmenuOpen = false
        return
      }
      this.agentSubmenuOpen = true
      this.skillSubmenuOpen = false
    },
    async fetchInstances() {
      this.instancesLoading = true
      try {
        const res = await listMyInstances()
        if (res && res.code === 200) {
          this.instances = res.data || []
          await this.restoreSkillChipFromStorage()
        }
      } finally {
        this.instancesLoading = false
      }
    },
    async fetchAgents() {
      this.agentsLoading = true
      try {
        const res = await listPartnerAgents()
        if (res && res.code === 200) {
          this.agents = res.data || []
          await this.restoreAgentChipFromStorage()
        } else {
          this.agents = []
          this.$message.error((res && res.msg) || '加载 Agent 列表失败')
        }
      } catch (e) {
        this.agents = []
        console.error('fetchAgents failed', e)
        this.$message.error('加载 Agent 列表失败')
      } finally {
        this.agentsLoading = false
      }
    },
    /**
     * 非流式 send 返回后合并助手消息；与技能使用页一致，缺回复时走 loadThread 重拉（等同刷新）。
     */
    mergeAssistantFromSendResponse(data, userMsgId, placeholderKey = null) {
      const assistantRow = data && data.assistantMessage
      let base = this.messages
      if (placeholderKey) {
        base = base.filter((m) => m.id !== placeholderKey)
      }
      if (!assistantRow) {
        this.messages = base
        return false
      }
      const mapped = this.mapApiMessage(assistantRow)
      mapped.streaming = false
      const withoutDup = base.filter((m) => m.id !== mapped.id)
      this.messages = [...withoutDup, mapped]
      return this.messages.some(
        (m) => m.role === 'assistant' && m.replyToMessageId != null && m.replyToMessageId == userMsgId
      )
    },
    async ensurePartnerReplyLoaded(userMsgId, placeholderKey = null) {
      for (let attempt = 0; attempt < 6; attempt++) {
        await this.loadThread({ skipScroll: true, skipPendingRecompute: true, force: true })
        if (placeholderKey) {
          this.messages = this.messages.filter((m) => m.id !== placeholderKey)
        }
        const hasReply = this.messages.some(
          (m) => m.role === 'assistant' && m.replyToMessageId != null && m.replyToMessageId == userMsgId
        )
        if (hasReply) {
          this.pendingUserMessageIds = this.computePendingFromMessages(this.messages)
          return true
        }
        if (attempt < 5) {
          await new Promise((r) => setTimeout(r, 250))
        }
      }
      if (placeholderKey) {
        this.messages = this.messages.filter((m) => m.id !== placeholderKey)
      }
      return false
    },
    onPartnerMarkdownRendered() {
      if (this.partnerStickToBottom && !this.showWelcome) {
        this.scrollToBottom()
      }
    },
    async fetchThreadSnapshot(options = {}) {
      const retries = Number(options.retries) || 0
      const retryDelayMs = Number(options.retryDelayMs) || 400
      if (!options.bypassDedup && this._partnerThreadFetchPromise) {
        return this._partnerThreadFetchPromise
      }
      const task = this._executeThreadFetch(retries, retryDelayMs)
      if (options.bypassDedup) {
        return task
      }
      this._partnerThreadFetchPromise = task
      try {
        return await task
      } finally {
        if (this._partnerThreadFetchPromise === task) {
          this._partnerThreadFetchPromise = null
        }
      }
    },
    async _executeThreadFetch(retries, retryDelayMs) {
      let lastError = null
      for (let attempt = 0; attempt <= retries; attempt++) {
        try {
          const res = await partnerChatGetThread()
          if (res && res.code === 200 && res.data) {
            return {
              threadId: res.data.threadId,
              messages: (res.data.messages || []).map((m) => this.mapApiMessage(m))
            }
          }
          lastError = new Error((res && res.msg) || '加载对话失败')
        } catch (e) {
          lastError = e
          console.warn(`fetchThreadSnapshot attempt ${attempt + 1} failed`, e)
        }
        if (attempt < retries) {
          await new Promise((r) => setTimeout(r, retryDelayMs * (attempt + 1)))
        }
      }
      if (lastError) {
        console.error('fetchThreadSnapshot failed', lastError)
      }
      return null
    },
    /**
     * 从服务端拉取主线并等待助手回复落库（同步重试期间不覆盖本地流式占位，避免回复框闪没）。
     */
    async syncPartnerThreadAfterReply(userMsgId, options = {}) {
      const {
        removeStreamKey = null,
        streamingRefs = null,
        skipPendingRecompute = false,
        skipScroll = false
      } = options
      for (let attempt = 0; attempt < 6; attempt++) {
        const snapshot = await this.fetchThreadSnapshot()
        if (snapshot) {
          this.currentSessionId = snapshot.threadId
          const hasReply = snapshot.messages.some(
            (m) => m.role === 'assistant' && m.replyToMessageId != null && m.replyToMessageId == userMsgId
          )
          if (hasReply) {
            let next = snapshot.messages
            if (removeStreamKey) {
              next = next.filter((m) => m.id !== removeStreamKey)
            }
            this.messages = next
            this.clearPartnerSendFailure(userMsgId)
            if (streamingRefs) {
              const replied = this.messages.find(
                (m) => m.role === 'assistant' && m.replyToMessageId != null && m.replyToMessageId == userMsgId
              )
              if (replied) {
                const li = this.messages.findIndex((m) => m.id === replied.id)
                if (li >= 0) this.$set(this.messages[li], 'references', streamingRefs)
              }
            }
            if (!skipPendingRecompute) {
              this.pendingUserMessageIds = this.computePendingFromMessages(this.messages)
            } else {
              this.pendingUserMessageIds = this.pendingUserMessageIds.filter((id) => id != userMsgId)
            }
            if (!skipScroll) {
              this.$nextTick(() => this.scrollToBottom(true))
            }
            return true
          }
        }
        if (attempt < 5) {
          await new Promise((r) => setTimeout(r, 250))
        }
      }
      return false
    },
    async loadThread(options = {}) {
      const skipPendingRecompute = options.skipPendingRecompute === true
      const skipScroll = options.skipScroll === true
      const force = options.force === true
      const invalidateAtStart = this._partnerThreadInvalidateSeq || 0
      const snapshot = await this.fetchThreadSnapshot({
        retries: options.retries,
        retryDelayMs: options.retryDelayMs
      })
      if (!snapshot) return false
      if (!force && invalidateAtStart !== this._partnerThreadInvalidateSeq) {
        return false
      }
      this.currentSessionId = snapshot.threadId
      this.messages = applyIdleNewTopicDividers(snapshot.messages)
      this.injectPartnerSendFailedErrorReplies()
      this.partnerLastActivityAt = getLastConversationActivityAt(this.messages, this.partnerLastActivityAt)
      if (!skipPendingRecompute) {
        this.pendingUserMessageIds = this.computePendingFromMessages(this.messages)
      }
      if (this.messages.length && !skipScroll) {
        this.finishPartnerMessagesScrollToEnd()
        this._partnerNeedsInitialScroll = false
      }
      return true
    },
    startNewTopic() {
      if (!this.messages.length) {
        this.$message.info('当前已是新话题')
        return
      }
      this.newTopicPending = true
      this.$nextTick(() => {
        const el = this.$refs.inputEl
        if (el && typeof el.focus === 'function') el.focus()
      })
    },
    cancelNewTopic() {
      this.newTopicPending = false
    },
    async restoreSkillChipFromStorage() {
      if (!this.instances.length) return
      let targetId = null
      const q = this.$route.query.instanceId
      if (q != null && q !== '') {
        const n = Number(q)
        if (!Number.isNaN(n)) targetId = n
      }
      if (!targetId) {
        try {
          const raw = localStorage.getItem(PARTNER_LAST_INSTANCE_KEY)
          if (raw) {
            const n = Number(raw)
            if (!Number.isNaN(n)) targetId = n
          }
        } catch (e) {
          /* ignore */
        }
      }
      if (!targetId) return
      const item = this.instances.find((i) => i.instanceId === targetId)
      if (item) {
        this.activeInstance = item
        this.activeAgent = null
      }
    },
    async restoreAgentChipFromStorage() {
      if (!this.agents.length) return
      let targetKey = null
      try {
        const raw = localStorage.getItem(PARTNER_LAST_AGENT_KEY)
        if (raw) targetKey = raw
      } catch (e) {
        /* ignore */
      }
      if (!targetKey) return
      const item = this.agents.find((a) => a.uniqueKey === targetKey)
      if (item) {
        this.activeAgent = item
        this.activeInstance = null
      }
    },
    syncInstanceRouteQuery(instanceId) {
      const current = String(this.$route.query.instanceId || '')
      const next = instanceId != null && instanceId !== '' ? String(instanceId) : ''
      if (current === next) return
      const q = { ...this.$route.query }
      if (next) q.instanceId = next
      else delete q.instanceId
      this.$router.replace({ path: this.$route.path, query: q })
    },
    async handleRefresh() {
      this.threadLoading = true
      this.threadLoadFailed = false
      try {
        await this.fetchInstances()
        await this.fetchAgents()
        this.bumpPartnerThreadLoads()
        const ok = await this.loadThread({ force: true, retries: 1, retryDelayMs: 300 })
        if (!ok && !this.messages.length) {
          this.threadLoadFailed = true
          this.$message.error('对话加载失败')
          return
        }
        this.$message.success('已刷新')
      } finally {
        this.threadLoading = false
        this.threadInitialLoaded = true
      }
    },
    async handleClearContext() {
      if (this.pendingUserMessageIds.length) {
        this.$message.warning('仍有消息等待回复，请稍后再清空')
        return
      }
      if (Object.keys(this.agentStreamControllers || {}).length) {
        this.$message.warning('仍有流式回复进行中，请稍后再清空')
        return
      }
      if (!this.messages.length) {
        this.$message.info('当前没有对话内容')
        return
      }
      try {
        await this.$confirm('确定清空当前对话上下文？此操作不可恢复。', '清空上下文', {
          confirmButtonText: '清空',
          cancelButtonText: '取消',
          type: 'warning'
        })
      } catch (e) {
        return
      }
      try {
        const res = await partnerChatClearThread()
        if (!res || res.code !== 200) {
          throw new Error((res && res.msg) || '清空失败')
        }
        this.messages = []
        this.pendingUserMessageIds = []
        this.partnerSendFailedErrors = {}
        this.partnerStickToBottom = true
        this.showScrollToBottom = false
        this.newTopicPending = false
        this.partnerLastActivityAt = null
        this.$message.success('已清空上下文')
      } catch (e) {
        this.$message.error(e.message || '清空失败')
      }
    },
    toggleFullscreen() {
      const el = this.$el
      if (!document.fullscreenElement) {
        el.requestFullscreen && el.requestFullscreen().then(() => {
          this.isFullscreen = true
        }).catch(() => {})
      } else {
        document.exitFullscreen().then(() => {
          this.isFullscreen = false
        }).catch(() => {})
      }
    },
    goSettings() {
      const ctx = loadAgentChatLastContext()
      this.$router.push({
        path: '/partner/settings',
        query: partnerSettingsQueryFromAgent(ctx, { section: 'skills' })
      })
    },
    showHelp() {
      this.$alert(
        '在输入框左侧可选择技能、知识库 Agent 或上传附件。公开技能需先在「技能管理」中安装到个人工作空间。',
        '使用说明',
        { confirmButtonText: '知道了' }
      )
    },
    goManage() {
      this.closeComposePopup()
      const ctx = loadAgentChatLastContext()
      this.$router.push({
        path: '/partner/settings',
        query: partnerSettingsQueryFromAgent(ctx, { section: 'skills', tab: 'mine' })
      })
    },
    toggleComposeMenu() {
      this.composeMenuOpen = !this.composeMenuOpen
      if (!this.composeMenuOpen) {
        this.skillSubmenuOpen = false
        this.agentSubmenuOpen = false
      }
    },
    triggerFileUpload() {
      this.closeComposePopup()
      this.$refs.fileInput && this.$refs.fileInput.click()
    },
    async selectInstance(item) {
      this.closeComposePopup()
      const hadAgent = !!this.activeAgent
      const hadOtherSkill = this.activeInstance && this.activeInstance.instanceId !== item.instanceId
      if ((hadAgent || hadOtherSkill) && this.messages.length) {
        this.newTopicPending = true
      }
      this.activeAgent = null
      this.activeInstance = item
      this.syncInstanceRouteQuery(item.instanceId)
      try {
        localStorage.setItem(PARTNER_LAST_INSTANCE_KEY, String(item.instanceId))
        localStorage.removeItem(PARTNER_LAST_AGENT_KEY)
      } catch (e) {
        /* ignore */
      }
    },
    async selectAgent(item) {
      this.closeComposePopup()
      const hadSkill = !!this.activeInstance
      const hadOtherAgent = this.activeAgent && this.activeAgent.uniqueKey !== item.uniqueKey
      if ((hadSkill || hadOtherAgent) && this.messages.length) {
        this.newTopicPending = true
      }
      this.activeInstance = null
      this.activeAgent = item
      this.syncInstanceRouteQuery(null)
      try {
        localStorage.setItem(PARTNER_LAST_AGENT_KEY, item.uniqueKey)
        localStorage.removeItem(PARTNER_LAST_INSTANCE_KEY)
      } catch (e) {
        /* ignore */
      }
    },
    clearSkill() {
      if (this.activeInstance && this.messages.length) {
        this.newTopicPending = true
      }
      this.activeInstance = null
      try {
        localStorage.removeItem(PARTNER_LAST_INSTANCE_KEY)
      } catch (e) {
        /* ignore */
      }
      this.syncInstanceRouteQuery(null)
    },
    clearAgent() {
      if (this.activeAgent && this.messages.length) {
        this.newTopicPending = true
      }
      this.activeAgent = null
      try {
        localStorage.removeItem(PARTNER_LAST_AGENT_KEY)
      } catch (e) {
        /* ignore */
      }
    },
    mapApiMessage(m) {
      let content = m.content || ''
      let attachments
      if (m.role === 'assistant') {
        const parsed = parseSkillChatAssistantMessageContent(content)
        content = finalizeGfmMarkdown(stripSkillAssistantLeakMarkup(parsed.content), { llmLayoutFix: true })
        attachments = parsed.attachments && parsed.attachments.length ? parsed.attachments : undefined
      }
      if (m.role === 'user') {
        const p = parseSkillChatUserMessageContent(content)
        content = p.content
        attachments = p.attachments
      }
      return {
        id: m.id,
        role: m.role,
        content,
        attachments,
        replyToMessageId: m.replyToMessageId,
        quotePreview: m.quotePreview,
        elapsedMs: m.elapsedMs,
        references: m.references || [],
        createTime: m.createTime || m.create_time || null,
        isNewTopic: m.newTopic === 1 || m.newTopic === true || m.isNewTopic === true
      }
    },
    buildQuotePreview(storedUserContent) {
      const raw = String(storedUserContent || '')
      const visible = ATTACHMENT_MARKER.test(raw) ? raw.replace(ATTACHMENT_MARKER, '').trim() : raw.trim()
      if (!visible) return '（附带文件）'
      const collapsed = visible.replace(/\s+/g, ' ')
      if (collapsed.length <= 48) return collapsed
      return collapsed.substring(0, 48) + '…'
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
    parseStoredUserContent(raw) {
      const marker = ATTACHMENT_MARKER
      const content = marker.test(raw) ? raw.replace(marker, '').trimEnd() : raw
      let attachments = []
      const match = raw.match(/\n<<<skill-chat-attachments>>>\n([\s\S]*)$/)
      if (match) {
        try {
          const parsed = JSON.parse(match[1])
          if (Array.isArray(parsed)) attachments = parsed
        } catch (e) { /* ignore */ }
      }
      return { content, attachments }
    },
    computePendingFromMessages(messages) {
      const replied = new Set()
      for (const m of messages) {
        // 流式中/本地占位的助手消息不算「已回复」，否则用户消息的等待态会被提前清除
        if (m.role === 'assistant' && m.replyToMessageId != null && this.isTerminalAssistantReply(m)) {
          replied.add(String(m.replyToMessageId))
        }
      }
      const pending = []
      for (let i = 0; i < messages.length; i++) {
        const m = messages[i]
        if (m.role !== 'user' || m.id == null) continue
        if (replied.has(String(m.id))) continue
        if (this.partnerSendFailedErrors[String(m.id)]) continue
        const next = messages[i + 1]
        if (next && next.role === 'assistant' && this.isTerminalAssistantReply(next)) continue
        pending.push(m.id)
      }
      return pending
    },
    isPendingUserMessage(m) {
      return m && m.id != null && this.pendingUserMessageIds.some((x) => x == m.id)
    },
    isPersistedMessageId(id) {
      if (id == null) return false
      const s = String(id)
      return !s.startsWith('stream-') && !s.startsWith('temp') && !s.startsWith('pending-reply-')
    },
    canShowAssistantMessageActions(m) {
      if (!m || m.streaming) return false
      return !!(m.content || '').trim()
    },
    canDeleteMessage(m) {
      return m && this.isPersistedMessageId(m.id)
    },
    canShowUserMessageActions(m) {
      if (!m || !this.isPersistedMessageId(m.id)) return false
      if (this.isPendingUserMessage(m)) return false
      return !!(m.content || '').trim() || (m.attachments && m.attachments.length)
    },
    copyMessage(content, msg, index) {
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
        if (ok) onSuccess()
        else this.$message.error('复制失败')
      }
    },
    async deleteMessage(msg) {
      if (!msg || !this.canDeleteMessage(msg)) return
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
        const res = await partnerChatDeleteMessage(msg.id)
        if (!res || res.code !== 200) {
          throw new Error((res && res.msg) || '删除失败')
        }
        this.$message.success('已删除')
        await this.loadThread({ force: true })
      } catch (e) {
        this.$message.error(e.message || '删除失败')
      }
    },
    buildPersistedUserContent(textRaw, atts) {
      const list = Array.isArray(atts) ? atts.filter(Boolean) : []
      let visible = String(textRaw || '').trim()
      if (!visible && list.length) {
        visible = `（附带文件：${list.map((a) => a.name).join('、')}）`
      }
      if (!visible.trim()) return ''
      if (!list.length) return visible
      const payload = JSON.stringify(
        list.map((a) => ({
          name: a.name,
          type: a.type || 'file',
          accessUrl: a.accessUrl
        }))
      )
      return `${visible}\n<<<skill-chat-attachments>>>\n${payload}`
    },
    async send() {
      const textRaw = (this.input || '').trim()
      const readyAttachments = (this.attachments || []).filter((a) => a && a.accessUrl && a.status !== 'failed')
      const textForModel =
        textRaw || (readyAttachments.length ? `（附带文件：${readyAttachments.map((a) => a.name).join('、')}）` : '')
      if (!textForModel) return

      if (!this.currentSessionId) {
        await this.loadThread({ force: true, retries: 2, retryDelayMs: 350 })
        if (!this.currentSessionId) {
          this.$message.error('加载对话失败')
          return
        }
      }

      const persistUser = this.buildPersistedUserContent(textRaw, readyAttachments)
      if (!persistUser) return

      const wasWelcome = this.showWelcome

      // 手动「新话题」或距上次对话超过 30 分钟空闲 → 本条按新话题发送（截断历史上下文）
      const topicDecision = resolveNewTopicOnSend(
        textRaw,
        this.newTopicPending,
        this.messages,
        Date.now(),
        this.partnerLastActivityAt
      )
      const isNewTopic = !!topicDecision.newTopic && this.messages.length > 0

      const appendRes = await partnerChatAppendMessage({
        sessionId: this.currentSessionId,
        role: 'user',
        content: persistUser,
        contextInstanceId: this.activeInstance ? this.activeInstance.instanceId : null,
        contextAgentUniqueKey: this.activeAgent ? this.activeAgent.uniqueKey : null,
        newTopic: isNewTopic
      })
      if (!appendRes || appendRes.code !== 200) {
        this.$message.error((appendRes && appendRes.msg) || '保存消息失败')
        return
      }
      const userMsg = this.mapApiMessage(appendRes.data)
      if (isNewTopic) userMsg.isNewTopic = true
      this.newTopicPending = false
      this.partnerLastActivityAt = Date.now()
      this._partnerActiveSendIds.add(userMsg.id)
      this.stopPartnerReplyPoll()
      this.bumpPartnerThreadLoads()
      this.messages = [...this.messages, userMsg]
      this.pendingUserMessageIds = [...this.pendingUserMessageIds, userMsg.id]
      this.input = ''
      this.attachments = []
      this.resizeInput()
      this.partnerStickToBottom = true
      if (wasWelcome) {
        this.finishPartnerMessagesScrollToEnd()
      } else {
        this.scrollToBottom(true)
      }

      const attachmentUrls = readyAttachments.map((a) => a.accessUrl).filter(Boolean)

      if (this.activeAgent) {
        this.sendAgentStream({
          userMsg,
          textForModel,
          attachmentUrls,
          persistUser
        })
        return
      }

      const placeholderKey = this.partnerReplyPlaceholderKey(userMsg.id)
      const quotePreview = this.buildQuotePreview(persistUser)
      this.messages = [
        ...this.messages,
        {
          id: placeholderKey,
          role: 'assistant',
          content: '',
          streaming: true,
          quotePreview,
          replyToMessageId: userMsg.id
        }
      ]
      this.finishPartnerMessagesScrollToEnd()

      try {
        const res = await partnerChatSend({
          sessionId: this.currentSessionId,
          userMessageId: userMsg.id,
          message: textForModel,
          instanceId: this.activeInstance ? this.activeInstance.instanceId : null,
          agentUniqueKey: this.activeAgent ? this.activeAgent.uniqueKey : null,
          attachmentUrls
        })
        if (!res || res.code !== 200) {
          throw new Error((res && res.msg) || '对话失败')
        }
        const data = res.data || {}
        let replyVisible = this.mergeAssistantFromSendResponse(data, userMsg.id, placeholderKey)
        if (!replyVisible) {
          replyVisible = await this.ensurePartnerReplyLoaded(userMsg.id, placeholderKey)
        }
        if (!replyVisible) {
          this.$message.warning('回复已生成但页面同步失败，请点刷新')
        }
        this.clearPartnerSendFailure(userMsg.id)
        this.pendingUserMessageIds = this.pendingUserMessageIds.filter((id) => id !== userMsg.id)
      } catch (e) {
        this.messages = this.messages.filter((m) => m.id !== placeholderKey)
        const errText = '⚠️ ' + (e.message || '发送失败')
        this.recordPartnerSendFailure(userMsg.id, errText)
        this.$message.error(e.message || '发送失败')
        this.pendingUserMessageIds = this.pendingUserMessageIds.filter((id) => id !== userMsg.id)
      } finally {
        this._partnerActiveSendIds.delete(userMsg.id)
        this.reconcilePartnerReplyPoll()
        this.syncPartnerMessagesColumnMinHeight()
        this.finishPartnerMessagesScrollToEnd()
      }
    },
    async sendAgentStream({ userMsg, textForModel, attachmentUrls, persistUser }) {
      const streamKey = 'stream-ai-' + Date.now()
      this.streamAssistantKey = streamKey
      this._partnerAgentStreamFinishedKey = null
      const quotePreview = this.buildQuotePreview(persistUser)
      this.messages = [
        ...this.messages,
        {
          id: streamKey,
          role: 'assistant',
          content: '',
          references: [],
          streaming: true,
          quotePreview,
          replyToMessageId: userMsg.id
        }
      ]
      this.partnerStickToBottom = true
      this.finishPartnerMessagesScrollToEnd()

      const controller = new AbortController()
      this.$set(this.agentStreamControllers, streamKey, controller)

      const body = {
        sessionId: this.currentSessionId,
        userMessageId: userMsg.id,
        message: textForModel,
        agentUniqueKey: this.activeAgent.uniqueKey,
        attachmentUrls
      }

      try {
        const token = getToken()
        const headers = { 'Content-Type': 'application/json', Accept: 'text/event-stream' }
        if (token) headers.Authorization = 'Bearer ' + token

        const response = await fetch(partnerAgentStreamUrl(), {
          method: 'POST',
          headers,
          body: JSON.stringify(body),
          signal: controller.signal
        })
        if (!response.ok) {
          throw new Error(`HTTP ${response.status}`)
        }

        const reader = response.body.getReader()
        let streamingRefs = null

        await consumeFetchSse(reader, {
          onEvent: async (eventType, data) => {
            const type = resolveSseEventType(eventType, data)
            if (type === 'error') {
              const msg = (data && data.message) || '流式对话失败'
              throw new Error(msg)
            }
            if (type === 'references' && data && Array.isArray(data.references)) {
              streamingRefs = data.references
              const idx = this.messages.findIndex((m) => m.id === streamKey)
              if (idx >= 0) {
                this.$set(this.messages[idx], 'references', data.references)
              }
              return
            }
            if (type === 'chunk' || type === 'complete') {
              const idx = this.messages.findIndex((m) => m.id === streamKey)
              if (idx < 0) return
              const msg = this.messages[idx]
              const chunk = extractSseChunkContent(data)
              if (type === 'complete') {
                if (chunk) {
                  this.$set(msg, 'content', chunk)
                }
                this.$set(msg, 'streaming', false)
                this.pendingUserMessageIds = this.pendingUserMessageIds.filter((id) => id !== userMsg.id)
              } else if (chunk) {
                this.$set(msg, 'content', (msg.content || '') + chunk)
              }
              this.$nextTick(() => this.scrollToBottom())
            }
          }
        })

        await this.finishPartnerAgentStream(userMsg, streamKey, streamingRefs)
      } catch (e) {
        if (e.name !== 'AbortError') {
          const errText = '⚠️ ' + (e.message || '发送失败')
          this.recordPartnerSendFailure(userMsg.id, errText)
          this.$message.error(e.message || '发送失败')
        }
        this.messages = this.messages.filter((m) => m.id !== streamKey)
        this.pendingUserMessageIds = this.pendingUserMessageIds.filter((id) => id !== userMsg.id)
      } finally {
        this.$delete(this.agentStreamControllers, streamKey)
        if (this.streamAssistantKey === streamKey) {
          this.streamAssistantKey = null
        }
        this._partnerActiveSendIds.delete(userMsg.id)
        this.reconcilePartnerReplyPoll()
        this.syncPartnerMessagesColumnMinHeight()
        this.finishPartnerMessagesScrollToEnd()
      }
    },
    /**
     * Agent 流结束：先本地结束 streaming，再带重试同步服务端（避免 complete 早于事务提交导致 GET 贴纸不消失）
     */
    async finishPartnerAgentStream(userMsg, streamKey, streamingRefs) {
      if (this._partnerAgentStreamFinishedKey === streamKey) return
      this._partnerAgentStreamFinishedKey = streamKey

      const idx = this.messages.findIndex((m) => m.id === streamKey)
      if (idx >= 0) {
        const raw = this.messages[idx].content || ''
        this.$set(this.messages[idx], 'streaming', false)
        this.$set(
          this.messages[idx],
          'content',
          finalizeGfmMarkdown(stripSkillAssistantLeakMarkup(raw), { llmLayoutFix: true })
        )
        if (streamingRefs) {
          this.$set(this.messages[idx], 'references', streamingRefs)
        }
      }

      const synced = await this.syncPartnerThreadAfterReply(userMsg.id, {
        removeStreamKey: streamKey,
        streamingRefs,
        skipPendingRecompute: true,
        skipScroll: true
      })

      if (!synced) {
        const idx = this.messages.findIndex((m) => m.id === streamKey)
        if (idx < 0) {
          await this.syncPartnerThreadAfterReply(userMsg.id, { skipScroll: true })
        }
      }

      this.clearPartnerSendFailure(userMsg.id)
      this.pendingUserMessageIds = this.pendingUserMessageIds.filter((id) => id !== userMsg.id)
      this.syncPartnerMessagesColumnMinHeight()
      this.finishPartnerMessagesScrollToEnd()
    },
    onInputKeydown(e) {
      if (e.key === 'Enter' && !e.shiftKey) {
        e.preventDefault()
        this.send()
      }
    },
    resizeInput() {
      const el = this.$refs.inputEl
      if (!el) return
      el.style.height = 'auto'
      el.style.height = Math.min(el.scrollHeight, 120) + 'px'
    },
    syncPartnerMessagesColumnMinHeight() {
      const wrap = this.$refs.messagesContainer
      const col = this.$refs.messagesColumn
      if (!wrap || !col) return
      const h = wrap.clientHeight
      if (h <= 0) return
      col.style.minHeight = `${h}px`
    },
    applyPartnerScrollToEnd() {
      const el = this.$refs.messagesContainer
      if (!el) return
      this.syncPartnerMessagesColumnMinHeight()
      this._partnerProgrammaticScrollLock = true
      el.scrollTop = el.scrollHeight
      const lastRow = el.querySelector('.partner-msg-row:last-child')
      if (lastRow && typeof lastRow.scrollIntoView === 'function') {
        lastRow.scrollIntoView({ block: 'end', inline: 'nearest' })
      }
      el.scrollTop = el.scrollHeight
    },
    scrollToBottom(force = false) {
      if (!force && !this.partnerStickToBottom) return
      if (force) this.partnerStickToBottom = true
      const applyScroll = () => {
        this.applyPartnerScrollToEnd()
        const el = this.$refs.messagesContainer
        if (!el) return
        requestAnimationFrame(() => {
          this._partnerProgrammaticScrollLock = false
          this._partnerScrollPrevTop = el.scrollTop
          this.onMessagesScroll()
        })
      }
      this.$nextTick(applyScroll)
    },
    /** 首次进入 / 加载历史后：等 DOM 与 Markdown 增高后再滚底（与技能使用页一致） */
    finishPartnerMessagesScrollToEnd() {
      this.partnerStickToBottom = true
      const apply = () => {
        this.applyPartnerScrollToEnd()
      }
      const releaseLock = () => {
        const el = this.$refs.messagesContainer
        this._partnerProgrammaticScrollLock = false
        if (el) {
          this._partnerScrollPrevTop = el.scrollTop
          this.onMessagesScroll()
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
    onScrollToBottomClick() {
      this.scrollToBottom(true)
    },
    onMessagesScroll() {
      const el = this.$refs.messagesContainer
      if (!el) return
      const scrollTop = el.scrollTop
      const prevTop = this._partnerScrollPrevTop
      this._partnerScrollPrevTop = scrollTop

      const distBottom = el.scrollHeight - scrollTop - el.clientHeight
      const stickResumePx = 80
      if (!this._partnerProgrammaticScrollLock) {
        if (typeof prevTop === 'number' && scrollTop < prevTop - 1) {
          this.partnerStickToBottom = false
        } else if (distBottom <= stickResumePx) {
          this.partnerStickToBottom = true
        }
      }

      const threshold = 120
      const nearBottom = el.scrollTop + el.clientHeight >= el.scrollHeight - threshold
      this.showScrollToBottom = !nearBottom && el.scrollHeight > el.clientHeight + threshold
    },
    async onFileChange(ev) {
      const files = ev.target.files
      if (!files || !files.length) return
      for (const file of files) {
        await this.uploadAttachment(file)
      }
      ev.target.value = ''
    },
    async uploadAttachment(file) {
      const tempId = 'temp_' + Date.now() + '_' + Math.random().toString(36).slice(2)
      const mimeRoot = String(file.type || '').split('/')[0] || 'file'
      this.attachments.push({
        tempId,
        id: tempId,
        name: file.name,
        type: mimeRoot,
        status: 'uploading',
        uploadProgress: 0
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
            const idx = this.attachments.findIndex((a) => a.tempId === tempId)
            if (idx >= 0) this.$set(this.attachments[idx], 'uploadProgress', pct)
          }
        })
        if (!res || res.code !== 200) throw new Error((res && res.msg) || '上传失败')
        const rel = res.fileName || (res.data && res.data.fileName) || ''
        const accessUrl = this.buildPublicFileUrl(rel)
        const idx = this.attachments.findIndex((a) => a.tempId === tempId)
        if (idx >= 0) {
          this.$set(this.attachments, idx, {
            ...this.attachments[idx],
            accessUrl,
            status: undefined,
            uploadProgress: 100
          })
        }
      } catch (e) {
        const idx = this.attachments.findIndex((a) => a.tempId === tempId)
        if (idx >= 0) this.$set(this.attachments[idx], 'status', 'failed')
        this.$message.error('附件上传失败')
      }
    },
    resolvePartnerFileHref(pathOrUrl) {
      return resolveSkillWorkspaceFileHref(pathOrUrl)
    },
    buildPublicFileUrl(rel) {
      if (!rel) return ''
      const apiBase = (process.env.VUE_APP_BASE_API || '').replace(/\/+$/, '')
      let path = String(rel).trim()
      if (!path.startsWith('/')) path = '/' + path
      if (typeof window !== 'undefined' && window.location && window.location.origin) {
        return `${window.location.origin.replace(/\/+$/, '')}${apiBase}${path}`
      }
      return `${apiBase}${path}`
    },
    removeAttachment(id) {
      const ix = this.attachments.findIndex((a) => (a.id || a.tempId) === id)
      if (ix >= 0) this.attachments.splice(ix, 1)
    }
  }
}
</script>

<style lang="scss" scoped>
/* 与 skillCenter/use.vue .skill-use-fill 一致：外层 8px，内层白卡片 */
.partner-page-fill {
  flex: 1 1 0%;
  align-self: stretch;
  min-height: 0;
  min-width: 0;
  width: 100%;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  box-sizing: border-box;
  background: #f0f2f5;
}

.partner-page {
  --partner-thread-width: min(768px, 100%);
  flex: 1 1 0%;
  min-height: 0;
  display: flex;
  flex-direction: column;
  position: relative;
  box-sizing: border-box;
  background: #fff;
  border-radius: 12px;
  overflow: hidden;
  border: 1px solid rgba(226, 232, 240, 0.9);
  box-shadow:
    0 4px 6px -1px rgba(15, 23, 42, 0.06),
    0 12px 28px -8px rgba(15, 23, 42, 0.1);
}

.partner-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  min-height: 52px;
  padding: 8px 14px;
  flex-shrink: 0;
  background: #fff;
  border-bottom: 1px solid #e2e8f0;
}

.partner-header__title {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: #1f2329;
}

.partner-header__actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.partner-icon-btn {
  width: 32px;
  height: 32px;
  border: none;
  border-radius: 8px;
  background: transparent;
  color: #646a73;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
  transition: background 0.15s;

  &:hover {
    background: rgba(0, 0, 0, 0.06);
    color: #1f2329;
  }

  &.is-active {
    background: rgba(124, 58, 237, 0.12);
    color: #7c3aed;
  }
}

.partner-clear-icon {
  width: 18px;
  height: 18px;
  display: block;
}

.partner-newtopic-tag {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  align-self: flex-start;
  margin-bottom: 8px;
  padding: 4px 10px;
  font-size: 12px;
  color: #7c3aed;
  background: rgba(124, 58, 237, 0.1);
  border: 1px solid rgba(124, 58, 237, 0.25);
  border-radius: 14px;

  .partner-newtopic-tag__close {
    cursor: pointer;
    font-size: 12px;
    opacity: 0.7;

    &:hover {
      opacity: 1;
    }
  }
}

.partner-main {
  flex: 1 1 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.partner-welcome {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  width: 100%;
  padding: 24px;
  text-align: center;
  box-sizing: border-box;
}

.partner-welcome__icon {
  width: 72px;
  height: 72px;
  border-radius: 50%;
  background: linear-gradient(135deg, #7c3aed 0%, #ec4899 100%);
  display: flex;
  align-items: center;
  justify-content: center;
  margin-bottom: 24px;
  box-shadow: 0 8px 24px rgba(124, 58, 237, 0.25);
}

.partner-welcome__title {
  margin: 0 0 12px;
  font-size: 22px;
  font-weight: 600;
  color: #1f2329;
}

.partner-welcome__desc {
  margin: 0 0 20px;
  font-size: 14px;
  color: #8f959e;
  max-width: 420px;
}

.partner-welcome__tip {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: #8f959e;
  background: #fff;
  padding: 10px 16px;
  border-radius: 8px;
  border: 1px solid #e5e6eb;

  .el-icon-info {
    color: #7c3aed;
  }
}

.partner-messages-wrap {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overflow-x: hidden;
  padding: 0 14px;
  scrollbar-width: thin;
  scrollbar-color: rgba(15, 23, 42, 0.15) transparent;

  &::-webkit-scrollbar {
    width: 6px;
  }

  &::-webkit-scrollbar-thumb {
    background: rgba(15, 23, 42, 0.12);
    border-radius: 3px;
  }
}

.partner-messages-outer {
  flex: 1;
  min-height: 0;
  position: relative;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.partner-scroll-to-bottom-btn {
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
  box-shadow: 0 2px 12px rgba(0, 0, 0, 0.12), 0 0 0 1px rgba(124, 58, 237, 0.15);
  color: #7c3aed;
  cursor: pointer;
  transition: box-shadow 0.2s, transform 0.2s;
  outline: none;

  i {
    font-size: 18px;
    font-weight: 600;
  }

  &:hover {
    box-shadow: 0 4px 16px rgba(124, 58, 237, 0.25), 0 0 0 1px rgba(124, 58, 237, 0.3);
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

.partner-messages-column {
  width: 100%;
  max-width: var(--partner-thread-width);
  margin: 0 auto;
  min-height: 100%;
  padding: 16px 0 10px;
  box-sizing: border-box;
}

.partner-messages-column.is-welcome {
  display: flex;
  flex-direction: column;
  justify-content: center;
}

.partner-messages-column.is-loading {
  display: flex;
  flex-direction: column;
  justify-content: center;
}

.partner-thread-loading,
.partner-thread-error {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  padding: 48px 24px;
  text-align: center;
  user-select: none;
}

.partner-thread-loading__icon,
.partner-thread-error__icon {
  width: 48px;
  height: 48px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 24px;
}

.partner-thread-loading__icon {
  background: linear-gradient(135deg, #6366f1 0%, #8b5cf6 100%);
  color: #fff;
}

.partner-thread-error__icon {
  background: #fef2f2;
  color: #ef4444;
  font-size: 28px;
}

.partner-thread-loading__text,
.partner-thread-error__text {
  margin: 0;
  font-size: 14px;
  color: #64748b;
  line-height: 1.5;
}

.partner-thread-error__retry {
  margin-top: 4px;
  padding: 8px 20px;
  border: none;
  border-radius: 8px;
  background: #6366f1;
  color: #fff;
  font-size: 14px;
  cursor: pointer;
  transition: background 0.15s ease;

  &:hover {
    background: #4f46e5;
  }
}

.partner-messages-column.has-thread {
  display: flex;
  flex-direction: column;
  justify-content: flex-end;
}

.partner-messages-list {
  flex: 0 0 auto;
  width: 100%;
}

.partner-topic-divider {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: 14px 0 18px;
  user-select: none;

  &__line {
    flex: 1 1 auto;
    height: 1px;
    background: #e2e8f0;
  }

  &__label {
    flex: 0 0 auto;
    font-size: 12px;
    color: #94a3b8;
    padding: 2px 10px;
    border-radius: 10px;
    background: #f1f5f9;
  }
}

.partner-msg-row {
  width: 100%;
  box-sizing: border-box;

  &.user {
    display: flex;
    flex-direction: column;
    align-items: flex-end;
    margin-bottom: 10px;
  }

  &.assistant {
    display: flex;
    flex-direction: column;
    align-items: stretch;
    margin-bottom: 14px;

    &:last-child {
      margin-bottom: 0;
    }
  }

  &:hover .partner-msg-actions-row .partner-msg-actions {
    opacity: 1;
    pointer-events: auto;
  }
}

.partner-msg-actions-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 6px;
  width: 100%;
  min-height: 28px;

  &--user {
    width: fit-content;
    max-width: 100%;
    align-self: flex-end;
    justify-content: flex-end;
  }

  &--assistant {
    width: 100%;
  }
}

.partner-msg-actions {
  display: flex;
  align-items: center;
  gap: 2px;
  opacity: 0;
  transition: opacity 0.15s ease;

  &.user-actions {
    justify-content: flex-end;
  }

  &.assistant-actions {
    justify-content: flex-start;
  }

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

.partner-msg-attachments {
  margin-top: 6px;
  max-width: min(85%, 520px);

  &.is-user {
    align-self: flex-end;
  }
}

.partner-msg-bubble {
  box-sizing: border-box;
  font-size: 14px;
  line-height: 1.6;

  &.user {
    max-width: min(85%, 520px);
    padding: 10px 14px;
    border-radius: 16px 16px 4px 16px;
    background: #7c3aed;
    color: #fff;
  }

  &.assistant {
    width: 100%;
    max-width: 100%;
    padding: 14px 16px;
    border-radius: 12px;
    background: #f8fafc;
    color: #1f2329;
    border: 1px solid #e8eaed;
  }

  &.assistant :deep(.markdown-body) {
    font-size: 14px;
    line-height: 1.65;
    color: #1f2329;
  }

  &.assistant :deep(.markdown-body > :first-child) {
    margin-top: 0;
  }

  &.assistant :deep(.markdown-body > :last-child) {
    margin-bottom: 0;
  }

  &.assistant :deep(.markdown-body p) {
    margin: 0 0 10px;
  }

  &.assistant :deep(.markdown-body ul),
  &.assistant :deep(.markdown-body ol) {
    margin: 0 0 10px;
    padding-left: 1.25em;
  }
}

.partner-typing-inline {
  margin-top: 4px;
  min-height: 20px;
  display: flex;
  align-items: center;

  .dots {
    display: inline-flex;
    gap: 4px;
    align-items: center;

    span {
      width: 6px;
      height: 6px;
      border-radius: 50%;
      background: #9ca3af;
      animation: partner-typing-bounce 1.4s infinite ease-in-out both;

      &:nth-child(2) {
        animation-delay: 0.2s;
      }

      &:nth-child(3) {
        animation-delay: 0.4s;
      }
    }
  }
}

@keyframes partner-typing-bounce {
  0%,
  80%,
  100% {
    transform: scale(0.6);
    opacity: 0.5;
  }

  40% {
    transform: scale(1);
    opacity: 1;
  }
}

.partner-msg-text {
  margin: 0;
  white-space: pre-wrap;
}

.partner-reply-meta {
  margin: 0 0 8px;
  padding: 6px 10px;
  font-size: 12px;
  line-height: 1.45;
  color: #64748b;
  background: #f1f5f9;
  border-radius: 8px;
  border-left: 3px solid #94a3b8;
}

.partner-reply-meta-label {
  font-weight: 600;
  color: #475569;
  margin-right: 4px;
}

.partner-reply-meta-quote {
  color: #334155;
}

.partner-reply-meta-time {
  color: #64748b;
  white-space: nowrap;
}

.partner-stream-ack {
  display: flex;
  justify-content: flex-end;
  align-self: flex-end;
  margin-top: 8px;
  margin-bottom: 2px;
  padding-right: 2px;
  line-height: 1;
  user-select: none;
}

.partner-stream-get-sticker {
  display: block;
  width: 36px;
  height: auto;
  flex-shrink: 0;
  transform-origin: bottom right;
  animation:
    partner-receipt-pop 0.52s cubic-bezier(0.34, 1.35, 0.64, 1) forwards,
    partner-stream-ack-float 2.35s ease-in-out 0.52s infinite;
  filter: drop-shadow(0 2px 8px rgba(249, 115, 22, 0.25));
}

@keyframes partner-receipt-pop {
  0% {
    opacity: 0;
    transform: scale(0.4) translateY(6px);
  }
  100% {
    opacity: 1;
    transform: scale(1) translateY(0);
  }
}

@keyframes partner-stream-ack-float {
  0%,
  100% {
    transform: translateY(0);
  }
  50% {
    transform: translateY(-3px);
  }
}

.partner-footer {
  flex-shrink: 0;
  padding: 10px 14px 14px;
  background: #fafbfc;
  border-top: 1px solid rgba(15, 23, 42, 0.06);
}

.partner-compose-wrap {
  width: 100%;
  max-width: var(--partner-thread-width);
  margin: 0 auto;
  box-sizing: border-box;
}

.partner-compose-inner {
  width: 100%;
  box-sizing: border-box;
}

.partner-chips-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}

.partner-skill-chip,
.partner-agent-chip {
  margin-bottom: 0;
}

.partner-skill-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 10px;
  background: #f3e8ff;
  color: #6d28d9;
  border-radius: 16px;
  font-size: 12px;

  .partner-skill-chip__close {
    cursor: pointer;
    font-size: 12px;

    &:hover {
      color: #4c1d95;
    }
  }
}

.partner-agent-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 10px;
  background: #e0f2fe;
  color: #0369a1;
  border-radius: 16px;
  font-size: 12px;

  .partner-agent-chip__close {
    cursor: pointer;
    font-size: 12px;

    &:hover {
      color: #0c4a6e;
    }
  }
}

.partner-compose-bar {
  display: flex;
  align-items: flex-end;
  gap: 8px;
  padding: 8px;
  background: #fff;
  border: 1px solid rgba(15, 23, 42, 0.08);
  border-radius: 12px;
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.05);
}

.partner-compose-left {
  position: relative;
  flex-shrink: 0;
}

.partner-plus-btn {
  width: 36px;
  height: 36px;
  border: none;
  border-radius: 10px;
  background: #f5f6f8;
  color: #646a73;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
  transition: all 0.15s;

  &:hover,
  &.is-open {
    background: #ede9fe;
    color: #7c3aed;
  }
}

.partner-compose-popup {
  position: absolute;
  bottom: calc(100% + 8px);
  left: 0;
  display: flex;
  align-items: flex-end;
  gap: 8px;
  z-index: 20;
}

.partner-compose-menu {
  min-width: 200px;
  background: #fff;
  border: 1px solid #e5e6eb;
  border-radius: 12px;
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.1);
  padding: 6px;
  flex-shrink: 0;
}

.partner-compose-flyout {
  width: 240px;
  max-height: 280px;
  background: #fff;
  border: 1px solid #e5e6eb;
  border-radius: 12px;
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.1);
  display: flex;
  flex-direction: column;
  overflow: hidden;
  flex-shrink: 0;
}

.partner-compose-flyout__title {
  padding: 10px 12px 8px;
  font-size: 13px;
  font-weight: 600;
  color: #1f2329;
  border-bottom: 1px solid #f0f0f0;
  flex-shrink: 0;
}

.partner-compose-flyout__body {
  padding: 4px;
  overflow-y: auto;
  max-height: 240px;
}

.partner-compose-flyout__empty {
  padding: 16px 12px;
  font-size: 13px;
  color: #8f959e;
  text-align: center;
}

.partner-menu-item {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  padding: 10px 12px;
  border: none;
  background: transparent;
  border-radius: 8px;
  font-size: 14px;
  color: #1f2329;
  cursor: pointer;
  text-align: left;

  &:hover,
  &.is-active {
    background: #f5f6f8;
  }

  &.is-active {
    color: #7c3aed;

    i:first-child {
      color: #7c3aed;
    }
  }

  i:first-child {
    font-size: 16px;
    color: #646a73;
  }
}

.partner-menu-arrow {
  margin-left: auto;
  font-size: 12px;
  color: #8f959e;
}

.partner-skill-option {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  padding: 8px 10px;
  border: none;
  background: transparent;
  border-radius: 6px;
  cursor: pointer;
  font-size: 13px;
  text-align: left;

  &:hover,
  &.is-active {
    background: #f3e8ff;
  }
}

.partner-compose-flyout .partner-skill-option.is-active {
  background: #f3e8ff;
  color: #6d28d9;
}

.partner-compose-flyout--agent .partner-skill-option.is-active {
  background: #e0f2fe;
  color: #0369a1;
}

.partner-skill-option__tag {
  font-size: 11px;
  color: #8f959e;
  flex-shrink: 0;
  margin-left: 8px;
}

.partner-skill-option__name {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.partner-input {
  flex: 1;
  min-width: 0;
  border: none;
  outline: none;
  resize: none;
  font-size: 15px;
  line-height: 1.5;
  max-height: 120px;
  padding: 6px 4px;
  background: transparent;
  color: #1f2329;

  &::placeholder {
    color: #bbbfc4;
  }
}

.partner-help-icon {
  font-size: 14px;
  font-weight: 600;
  line-height: 1;
}

.partner-send-btn {
  width: 40px;
  height: 40px;
  flex-shrink: 0;
  border: none;
  border-radius: 50%;
  background: linear-gradient(135deg, #7c3aed 0%, #a855f7 100%);
  color: #fff;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
  transition: opacity 0.15s;

  &:disabled {
    opacity: 0.45;
    cursor: not-allowed;
  }

  &:not(:disabled):hover {
    filter: brightness(1.05);
  }
}

.partner-file-input {
  display: none;
}

.partner-menu-fade-enter-active,
.partner-menu-fade-leave-active {
  transition: opacity 0.15s, transform 0.15s;
}

.partner-menu-fade-enter,
.partner-menu-fade-leave-to {
  opacity: 0;
  transform: translateY(4px);
}

.partner-flyout-slide-enter-active,
.partner-flyout-slide-leave-active {
  transition: opacity 0.2s ease, transform 0.2s ease;
}

.partner-flyout-slide-enter,
.partner-flyout-slide-leave-to {
  opacity: 0;
  transform: translateX(-12px);
}

@media (max-width: 768px) {
  .partner-msg-row .partner-msg-actions-row .partner-msg-actions {
    opacity: 1;
  }
}
</style>
