<template>
  <div
    class="agent-chat-page"
    :class="{
      'is-public-page': isPublicPage,
      'is-access-denied': publicAccessDenied,
      'sidebar-open': sidebarVisible,
      'is-compact-layout': isCompactLayout,
      'session-sidebar-collapsed': sessionSidebarCollapsed && !useDrawerSidebar,
      'is-resizing': dragMode !== ''
    }"
  >
    <div v-if="publicAccessDenied" class="public-access-denied">
      <div class="public-access-denied-card">
        <i
          class="public-access-denied-icon"
          :class="publicAccessDeniedReason === 'NO_PERMISSION' ? 'el-icon-warning-outline' : 'el-icon-info'"
        ></i>
        <h2 class="public-access-denied-title">{{ publicAccessDeniedTitle || '智能体暂不可用' }}</h2>
        <p class="public-access-denied-msg">{{ publicAccessDeniedMsg }}</p>
        <div class="public-access-denied-actions">
          <el-button v-if="!isPublicPage" type="primary" @click="retryGeneralChat">重新检查</el-button>
          <el-button
            v-if="publicAccessDeniedReason === 'NO_PERMISSION'"
            type="primary"
            @click="switchAccountForPublicAccess"
          >切换账号登录</el-button>
        </div>
      </div>
    </div>
    <template v-else>
    <!-- 窄屏/手机端：侧边栏遮罩，点击关闭 -->
    <div
      v-if="sidebarVisible && useDrawerSidebar"
      class="mobile-sidebar-overlay"
      @click="sidebarVisible = false"
    ></div>
    <!-- 左侧：会话列表 -->
    <div
      ref="sidebar"
      class="sidebar"
      :class="{ 'mobile-visible': sidebarVisible && useDrawerSidebar }"
    >
      <div class="sidebar-header">
        <div class="sidebar-agent">
          <div class="agent-icon">
            <img v-if="agentLogoSrc" :src="agentLogoSrc" class="agent-icon-img" :alt="agentInfo.name || '智能体'">
            <svg v-else viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
              <!-- 天线 -->
              <path d="M12 8V4.5" stroke="#ffffff" stroke-width="1.8" stroke-linecap="round"/>
              <circle cx="12" cy="3.4" r="1.2" fill="#ffffff"/>
              <!-- 头部 -->
              <rect x="4.8" y="8" width="14.4" height="11" rx="3.4" fill="#ffffff"/>
              <!-- 眼睛 -->
              <circle cx="9.3" cy="13" r="1.5" fill="#6d28d9"/>
              <circle cx="14.7" cy="13" r="1.5" fill="#6d28d9"/>
              <!-- 嘴巴 -->
              <rect x="9.6" y="15.7" width="4.8" height="1.4" rx="0.7" fill="#a78bfa"/>
            </svg>
          </div>
          <div class="agent-name">{{ agentInfo.name || '智能体对话' }}</div>
        </div>
      </div>

      <button
        type="button"
        class="btn-new-chat"
        :disabled="createSessionSubmitting"
        @click="openNewSessionDialog"
      >
        <svg class="btn-new-chat-icon" viewBox="0 0 24 24" width="16" height="16" xmlns="http://www.w3.org/2000/svg" aria-hidden="true">
          <path d="M12 5v14M5 12h14" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"/>
        </svg>
        <span class="btn-new-chat-label">开启新会话</span>
      </button>

      <button
        v-if="canUseSchedule"
        type="button"
        class="btn-schedule-entry"
        :class="{ active: scheduleOpen }"
        title="定时任务"
        aria-label="定时任务"
        @click="openSchedulePanel"
      >
        <i class="el-icon-time"></i>
        <span class="btn-schedule-label">定时任务</span>
        <span v-if="scheduleUnreadTotal" class="schedule-entry-badge">
          {{ scheduleUnreadTotal > 99 ? '99+' : scheduleUnreadTotal }}
        </span>
      </button>

      <template v-if="!useDrawerSidebar">
        <button
          v-if="!sessionSidebarCollapsed"
          type="button"
          class="sidebar-toggle-btn"
          title="收起会话栏"
          aria-label="收起会话栏"
          @click="sessionSidebarCollapsed = true"
        >
          <svg class="sidebar-toggle-icon" viewBox="0 0 24 24" width="18" height="18" xmlns="http://www.w3.org/2000/svg" aria-hidden="true">
            <rect x="3.5" y="4.5" width="17" height="15" rx="3.5" fill="none" stroke="currentColor" stroke-width="1.8"/>
            <line x1="9.5" y1="4.5" x2="9.5" y2="19.5" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/>
          </svg>
        </button>
        <button
          v-else
          type="button"
          class="sidebar-toggle-btn"
          title="展开会话栏"
          aria-label="展开会话栏"
          @click="sessionSidebarCollapsed = false"
        >
          <svg class="sidebar-toggle-icon" viewBox="0 0 24 24" width="18" height="18" xmlns="http://www.w3.org/2000/svg" aria-hidden="true">
            <rect x="3.5" y="4.5" width="17" height="15" rx="3.5" fill="none" stroke="currentColor" stroke-width="1.8"/>
            <line x1="14.5" y1="4.5" x2="14.5" y2="19.5" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/>
          </svg>
        </button>
      </template>

      <div class="agent-desc" v-if="agentInfo.description">{{ agentInfo.description }}</div>

      <div class="session-list-wrap">
        <div ref="sessionListEl" class="session-list" :class="{ 'is-scrolling': sessionListScrolling }" @scroll="handleSessionListScroll">
          <div
            v-for="group in sessionGroups"
            :key="group.key"
            class="session-group"
          >
            <div class="session-group-label">{{ group.label }}</div>
            <div
              v-for="item in group.items"
              :key="item.id"
              class="session-item"
              :class="{ active: isSessionActive(item.id) }"
              @click="handleSessionClick(item.id)"
            >
              <div class="session-item-body">
                <div class="session-item-row session-item-row--head">
                  <div class="session-title-wrap">
                    <i
                      v-if="scheduleTaskBySession[item.id]"
                      class="el-icon-time session-schedule-icon"
                      title="定时任务"
                    ></i>
                    <span class="session-title" :title="item.title">{{ item.title || '未命名会话' }}</span>
                    <span
                      class="session-mode-badge"
                      :class="scheduleSessionBadgeClass(item)"
                    >{{ scheduleSessionBadge(item) }}</span>
                    <span
                      v-if="scheduleRedDotForSession(item.id)"
                      class="session-streaming-dot"
                      :title="scheduleRedDotTitle(item.id)"
                    />
                  </div>
                  <div class="session-item-actions" @click.stop>
                    <el-dropdown
                      trigger="click"
                      placement="bottom-end"
                      popper-class="session-item-dropdown"
                      @command="cmd => handleSessionAction(cmd, item)"
                    >
                      <span class="session-action-btn session-action-more" title="更多操作">
                        <svg class="session-action-more__icon" viewBox="0 0 16 16" width="14" height="14" xmlns="http://www.w3.org/2000/svg" aria-hidden="true">
                          <g fill="currentColor">
                            <circle cx="3" cy="8" r="1.5"/>
                            <circle cx="8" cy="8" r="1.5"/>
                            <circle cx="13" cy="8" r="1.5"/>
                          </g>
                        </svg>
                      </span>
                      <el-dropdown-menu slot="dropdown">
                        <el-dropdown-item v-if="item.source !== 'workbench'" command="top">
                          <i class="el-icon-top"></i> {{ item.isTop ? '取消置顶' : '置顶' }}
                        </el-dropdown-item>
                        <el-dropdown-item command="edit">
                          <i class="el-icon-edit"></i> 重命名
                        </el-dropdown-item>
                        <el-dropdown-item command="delete" class="session-action-delete-item">
                          <i class="el-icon-delete"></i> 删除会话
                        </el-dropdown-item>
                      </el-dropdown-menu>
                    </el-dropdown>
                  </div>
                </div>
              </div>
            </div>
          </div>
          <div v-if="!sessions.length" class="session-empty">
            <div class="session-empty-icon">💬</div>
            <div class="session-empty-text">暂无会话</div>
            <div class="session-empty-hint">点击「开启新对话」开始与 AI 交流</div>
          </div>
        </div>
      </div>

      <!-- 发布页：侧栏底部当前用户 + 退出（与账号身份强关联，避免与顶部智能体标题抢焦点） -->
      <div v-if="isPublicPage" class="sidebar-footer-logout">
        <button
          v-if="showPublishButton"
          type="button"
          class="sidebar-publish-btn"
          :title="agentInfo.publishButtonText"
          @click.stop="openPublishButton"
        >
          <svg class="sidebar-publish-btn__icon" viewBox="0 0 16 16" width="14" height="14" xmlns="http://www.w3.org/2000/svg" aria-hidden="true">
            <rect x="1.5" y="1.5" width="5.2" height="5.2" rx="1.2" fill="none" stroke="currentColor" stroke-width="1.5"/>
            <rect x="9.3" y="1.5" width="5.2" height="5.2" rx="1.2" fill="none" stroke="currentColor" stroke-width="1.5"/>
            <rect x="1.5" y="9.3" width="5.2" height="5.2" rx="1.2" fill="none" stroke="currentColor" stroke-width="1.5"/>
            <rect x="9.3" y="9.3" width="5.2" height="5.2" rx="1.2" fill="none" stroke="currentColor" stroke-width="1.5"/>
          </svg>
          <span class="sidebar-publish-btn__text">{{ agentInfo.publishButtonText }}</span>
        </button>
        <div v-if="publicUserLabel()" class="sidebar-footer-user" :title="publicUserLabel()">
          <i class="el-icon-user" aria-hidden="true"></i>
          <span class="sidebar-footer-user-name">{{ publicUserLabel() }}</span>
        </div>
        <button
          type="button"
          class="sidebar-logout-btn"
          title="退出登录"
          aria-label="退出登录"
          @click.stop="handlePublicLogout"
        >
          <i class="el-icon-switch-button"></i>
        </button>
      </div>
    </div>

    <!-- 会话列表 / 聊天区 的分隔条：桌面端可拖拽调整左栏宽度 -->
    <div
      v-if="!isNarrowViewport && !sessionSidebarCollapsed"
      class="pane-resizer sidebar-resizer"
      :class="{ dragging: dragMode === 'sidebar' }"
      title="拖拽调整会话列表宽度"
      @mousedown="startSidebarResize"
    ></div>

    <!-- 右侧：技能管理（v-show 保留聊天 DOM，仅切换可见性） -->
    <div v-show="skillPanelActive" class="chat-area chat-area--skill-panel skill-center">
      <keep-alive>
        <PartnerSettingsSkillsPage v-if="skillPanelMounted" v-show="skillPanelView === 'list'" />
      </keep-alive>
      <SkillCreate v-if="skillPanelMounted && skillPanelView === 'create'" />
      <SkillDetail
        v-if="skillPanelMounted && skillPanelView === 'detail'"
        :key="skillPanelSkillId || 'detail'"
        :embedded-skill-id="skillPanelSkillId"
      />
    </div>
    <!-- 右侧：定时任务面板（v-show 保留聊天 DOM） -->
    <div v-show="scheduleOpen" class="chat-area chat-area--schedule">
      <SchedulePanel
        :visible="scheduleOpen"
        :tasks="isPublicPage ? scheduleTasksForCurrentAgent : scheduleTasks"
        :current-agent-id="agentInfo.id"
        :lock-agent-id="isPublicPage ? agentInfo.id : null"
        :quota="{
          total: scheduleTaskCount,
          enabled: scheduleEnabledCount,
          workEnabled: scheduleWorkEnabledCount
        }"
        @close="closeSchedulePanel"
        @refresh="scheduleRefreshSoon"
        @open-session="openScheduleSession"
      />
    </div>
    <!-- 右侧：聊天区域（统一宽度包裹层，上下一致、居中） -->
    <div
      ref="chatArea"
      v-show="!skillPanelActive && !scheduleOpen"
      class="chat-area"
    >
      <div class="chat-main">
      <!-- 窄屏：会话列表开关（发布页 ≤768px；管理端 ≤992px） -->
      <div
        v-if="useDrawerSidebar"
        class="mobile-sidebar-toggle"
        :class="{ 'is-open': sidebarVisible }"
        @click="sidebarVisible = !sidebarVisible"
      >
        <svg
          class="mobile-sidebar-toggle-icon"
          viewBox="0 0 24 24"
          width="18"
          height="18"
          xmlns="http://www.w3.org/2000/svg"
          aria-hidden="true"
        >
          <rect x="3.5" y="4.5" width="17" height="15" rx="3.5" fill="none" stroke="currentColor" stroke-width="1.8"/>
          <line v-if="sidebarVisible" x1="9.5" y1="4.5" x2="9.5" y2="19.5" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/>
          <line v-else x1="14.5" y1="4.5" x2="14.5" y2="19.5" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/>
        </svg>
      </div>
      <button
        v-if="useDrawerSidebar"
        type="button"
        class="mobile-new-chat"
        :disabled="createSessionSubmitting"
        title="开启新会话"
        aria-label="开启新会话"
        @click="openNewSessionDialog"
      >
        <svg viewBox="0 0 24 24" xmlns="http://www.w3.org/2000/svg" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
          <path d="M12 20h9"/>
          <path d="M16.5 3.5a2.12 2.12 0 0 1 3 3L7 19l-4 1 1-4L16.5 3.5z"/>
        </svg>
      </button>
      <div v-if="currentSessionId" class="chat-session-header">
        <div class="chat-session-title">{{ currentSessionTitle }}</div>
        <div class="chat-session-hint">AI生成可能有误，请核实</div>
        <span
          class="chat-session-mode"
          :class="{
            'is-work': isWorkMode && !isScheduleSession,
            'is-schedule': isScheduleSession,
            'is-schedule-work': isScheduleSession && currentScheduleMode === 'work'
          }"
        >{{ scheduleModeBadgeText }}</span>
      </div>
      <div class="chat-content-width">
        <div class="chat-messages-wrap">
          <!-- 会话切换 loading：等消息和图表渲染完成后再显示 -->
          <transition name="session-switch-fade">
            <div v-show="sessionSwitchLoading" class="session-switch-loading">
              <div class="session-switch-spinner">
                <span class="spinner-dot"></span>
                <span class="spinner-dot"></span>
                <span class="spinner-dot"></span>
              </div>
              <span class="session-switch-text">加载中...</span>
            </div>
          </transition>
          <div class="chat-messages" ref="messagesContainer" :class="{ 'is-loading': sessionSwitchLoading }" @scroll="handleMessagesScroll">
            <div v-if="scheduleProposalSyncError" class="schedule-proposal-sync-error">
              <i class="el-icon-warning-outline"></i>
              <span>{{ scheduleProposalSyncError }}</span>
              <el-button type="text" size="mini" @click="retryScheduleProposalSync">重试</el-button>
            </div>
            <!-- 上滑加载更多：接近顶部时显示 -->
            <div v-if="hasMoreMessages && (loadingMoreOlder || messages.length > 0)" class="load-more-trigger">
              <span v-if="loadingMoreOlder" class="load-more-text"><i class="el-icon-loading"></i> 加载更早消息...</span>
              <span v-else class="load-more-text">上滑加载更早消息</span>
            </div>
            <div
              v-for="(msg, index) in messages"
              :key="msg.id || 'msg-' + index"
              class="message-entry"
            >
              <div v-if="msg.isNewTopic" class="chat-topic-divider" aria-label="新话题">
                <span class="chat-topic-divider-line"></span>
                <span class="chat-topic-divider-label">新话题</span>
                <span class="chat-topic-divider-line"></span>
              </div>
              <div
                class="message-item"
                :class="[msg.role, { 'feedback-form-open': isFeedbackFormForMessage(msg) }]"
                :data-toc-index="tocIndexByMessage[index]"
              >
          <div class="message-wrapper" :class="msg.role">
            <div class="message-content" :class="{ 'assistant-content': msg.role === 'assistant' }">
              <!-- AI 回复：解析 <think> 后分别渲染思考区块 + 主回答 -->
              <template v-if="msg.role === 'assistant'">
                  <!-- 任务模式：步骤计划回显（规划→执行→完成），折叠块置于思考区之前；单步计划不展示（与普通问答一致） -->
                  <div
                    v-if="!isSkillSourceMessage(msg) && getTaskSteps(msg, index).length > 1"
                    class="task-steps-block"
                  >
                    <div class="task-steps-toggle-row" @click.stop="toggleTaskStepsExpand(msg, index)">
                      <span class="task-steps-summary">
                        <i
                          class="task-steps-icon"
                          :class="taskStepsIconClass(msg, index)"
                        ></i>
                        {{ taskStepsSummaryText(msg, index) }}
                      </span>
                      <i
                        :class="isTaskStepsExpanded(msg, index) ? 'el-icon-arrow-up' : 'el-icon-arrow-down'"
                        class="task-steps-arrow"
                      ></i>
                    </div>
                    <transition name="task-steps-expand">
                      <div v-if="isTaskStepsExpanded(msg, index)" class="task-steps-list">
                        <div
                          v-for="(s, si) in getTaskSteps(msg, index)"
                          :key="'ts-' + si"
                          class="task-step-item"
                          :class="{ running: isTaskStepRunning(msg, index, si), done: isTaskStepDone(msg, index, si) }"
                        >
                          <span class="task-step-num">{{ si + 1 }}</span>
                          <span class="task-step-label">{{ s.label || s.query }}</span>
                          <span v-if="isTaskStepRunning(msg, index, si)" class="task-step-status running">执行中</span>
                          <span v-else-if="isTaskStepDone(msg, index, si)" class="task-step-status done">✓</span>
                        </div>
                      </div>
                    </transition>
                  </div>
                  <!-- 有执行步骤时即便正文还没开始，也要先渲染执行过程，避免工具阶段没有任何反馈 -->
                  <template v-if="getDisplayContent(msg) || (isWorkMode && ((msg.workSteps && msg.workSteps.length) || (msg.workStepsCleaned && msg.workStepsCount > 0)))">
                  <template v-if="!isSkillSourceMessage(msg) && shouldShowThinkBlock(msg, index)">
                    <!-- 思考区块：流式思考中默认展开并跟底；思考结束标签出现后自动折叠 -->
                    <div class="think-block">
                      <div
                        class="think-header"
                        :class="{ 'think-header--thinking': isAssistantThinkingStream(msg, index) }"
                        @click="toggleThinkExpand(msg, index)"
                      >
                        <span class="think-header-main">
                          <i class="el-icon-cpu think-header-icon" aria-hidden="true"></i>
                          <ThinkElapsedLabel
                            :think-start-time="msg.thinkStartTime"
                            :think-duration="msg.thinkDuration"
                            :is-streaming="isAssistantThinkingStream(msg, index)"
                            :has-think-close="hasThinkCloseInContent(msg)"
                            :char-count="getThinkCharCount(msg, index)"
                          />
                        </span>
                      </div>
                      <transition name="think-expand">
                        <div v-if="isThinkExpanded(msg, index)" class="think-content markdown-body reference-container" @click="handleReferenceClick($event, msg, index)">
                          <div
                            v-for="(part, pi) in getParsedThinkBlocks(msg, index).thinkParts"
                            :key="'think-' + pi"
                            class="think-part-preview"
                          >
                            <MarkdownPreview
                              :key="'think-' + (msg.id || index) + '-' + pi + '-' + (msg.currentVersionIndex != null ? msg.currentVersionIndex : 0) + '-' + ((isCurrentSessionStreaming && index === currentAiMessageIndex) ? 'streaming' : 'done')"
                              :content="part"
                              :references="getStableReferences(msg, index)"
                              :image-hint-mode="(isCurrentSessionStreaming && index === currentAiMessageIndex) ? 'streaming' : 'echo'"
                              :mermaid-lazy-mode="(isCurrentSessionStreaming && index === currentAiMessageIndex) ? 'streaming' : 'echo'"
                              :stream-throttle-ms="120"
                              :pause-heavy-render="isCurrentSessionStreaming && index === currentAiMessageIndex && !chatStickToBottom"
                              @referenceClick="openReferenceDoc($event, msg, index)"
                              @rendered="onStreamingMarkdownRendered(index)"
                              @diagramRendered="onThinkMarkdownDiagramRendered(index)"
                            />
                          </div>
                        </div>
                      </transition>
                    </div>
                  </template>
                  <!-- 工作模式执行过程：置于正文之前；流式执行时展开，完成后折叠为摘要行 -->
                  <div
                    v-if="isWorkMode && msg.workSteps && msg.workSteps.length"
                    class="work-steps-block"
                  >
                    <div class="work-steps-toggle-row" @click.stop="toggleWorkStepsExpand(msg, index)">
                      <span class="work-steps-summary">
                        <i
                          class="work-steps-icon"
                          :class="workStepsIconClass(msg, index)"
                        ></i>
                        {{ workStepsSummaryText(msg, index) }}
                      </span>
                      <i
                        :class="isWorkStepsExpanded(msg, index) ? 'el-icon-arrow-up' : 'el-icon-arrow-down'"
                        class="work-steps-arrow"
                      ></i>
                    </div>
                    <transition name="think-expand">
                      <div
                        v-if="isWorkStepsExpanded(msg, index)"
                        :ref="'workStepList-' + index"
                        class="work-step-list"
                      >
                        <div
                          v-for="(step, stepIndex) in msg.workSteps"
                          :key="'work-step-' + (step.stepId || step.id || step.toolName + '-' + stepIndex)"
                          class="work-step-row"
                          :class="{
                            'is-running': step.status === 'RUNNING' && !msg.streamDisconnected,
                            'is-failed': step.status === 'FAILED' || (msg.streamDisconnected && step.status === 'RUNNING')
                          }"
                        >
                          <i
                            class="work-step-icon"
                            :class="workStepIconClass(step, msg)"
                          ></i>
                          <span class="work-step-text">{{ workStepLabel(step, msg.streamDisconnected) }}</span>
                          <span v-if="step.status === 'DONE' && step.elapsedMs" class="work-step-duration">{{ (Number(step.elapsedMs) / 1000).toFixed(1) }}s</span>
                        </div>
                      </div>
                    </transition>
                  </div>
                  <!-- 步骤明细超过保留期后的归档提示：不展开、不请求，保持正文位置稳定 -->
                  <div
                    v-if="isWorkMode && (!msg.workSteps || !msg.workSteps.length) && msg.workStepsCleaned && msg.workStepsCount > 0"
                    class="work-steps-block work-steps-block--archived"
                  >
                    <div class="work-steps-toggle-row is-static">
                      <span class="work-steps-summary">
                        <i class="el-icon-time work-steps-icon"></i>
                        执行过程 · 明细已归档
                      </span>
                    </div>
                  </div>
                  <!-- 主回答（开源组件 MarkdownPreview：文字、表格、图表如 Mermaid 渲染） -->
                  <div
                    v-if="getAssistantAnswerContent(msg, index) && !isAssistantThinkingStream(msg, index)"
                    class="answer-block"
                    :class="{ 'answer-block--streaming': isCurrentSessionStreaming && index === currentAiMessageIndex && hasThinkCloseInContent(msg) }"
                  >
                    <div
                      class="message-text markdown-body reference-container"
                      @click="handleReferenceClick($event, msg, index)"
                    >
                      <template v-if="getSentenceCiteSegments(msg, index)">
                        <template v-for="(seg, si) in getSentenceCiteSegments(msg, index)">
                          <div :key="'sce-seg-' + si" class="sentence-cite-segment">
                            <MarkdownPreview
                              :key="'main-' + (msg.id || index) + '-' + (msg.currentVersionIndex != null ? msg.currentVersionIndex : 0) + '-sce-' + si + '-done'"
                              :content="seg.text"
                              :references="getStableReferences(msg, index)"
                              image-hint-mode="echo"
                              mermaid-lazy-mode="echo"
                              @referenceClick="openReferenceDoc($event, msg, index)"
                              @rendered="onStreamingMarkdownRendered(index)"
                              @diagramRendered="onDiagramRendered(index)"
                            />
                            <div
                              v-for="(cite, ci) in (seg.citations || [])"
                              :key="'sce-cite-' + si + '-' + ci"
                              class="sentence-cite-inline"
                              :class="{ 'sentence-cite-inline--open': isSentenceCiteOpen(msg, index, si, ci) }"
                            >
                              <div class="sentence-cite-header" @click.stop="toggleSentenceCite(msg, index, si, ci)">
                                <span class="sentence-cite-doc">
                                  <svg class="sentence-cite-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M4 19.5A2.5 2.5 0 0 1 6.5 17H20"/><path d="M6.5 2H20v20H6.5A2.5 2.5 0 0 1 4 19.5v-15A2.5 2.5 0 0 1 6.5 2z"/><path d="M8 7h8M8 11h4"/></svg>
                                  原文 · {{ cite.documentName }}
                                </span>
                                <span class="sentence-cite-toggle">
                                  {{ isSentenceCiteOpen(msg, index, si, ci) ? '收起' : '展开' }}
                                </span>
                              </div>
                              <div v-show="isSentenceCiteOpen(msg, index, si, ci)" class="sentence-cite-quote" @click.stop>
                                <div v-if="cite.quote" class="sentence-cite-quote-body" v-html="renderSentenceQuoteHtml(cite)"></div>
                                <p v-else class="sentence-cite-quote-empty">暂无原文摘录</p>
                                <div class="sentence-cite-quote-foot">
                                  <span class="sentence-cite-page" v-if="cite.pageNumber">第 {{ cite.pageNumber }} 页</span>
                                  <span class="sentence-cite-open" @click.stop="openSentenceCiteDoc(cite, msg, index)">查看原文档</span>
                                </div>
                              </div>
                            </div>
                          </div>
                        </template>
                      </template>
                      <MarkdownPreview
                        v-else
                        :key="'main-' + (msg.id || index) + '-' + (msg.currentVersionIndex != null ? msg.currentVersionIndex : 0) + '-' + ((isCurrentSessionStreaming && index === currentAiMessageIndex) ? 'streaming' : 'done')"
                        :content="getStableContent(msg, index)"
                        :references="getStableReferences(msg, index)"
                        :image-hint-mode="(isCurrentSessionStreaming && index === currentAiMessageIndex) ? 'streaming' : 'echo'"
                        :mermaid-lazy-mode="(isCurrentSessionStreaming && index === currentAiMessageIndex) ? 'streaming' : 'echo'"
                        :pause-heavy-render="isCurrentSessionStreaming && index === currentAiMessageIndex && !chatStickToBottom"
                        @referenceClick="openReferenceDoc($event, msg, index)"
                        @rendered="onStreamingMarkdownRendered(index)"
                        @diagramRendered="onDiagramRendered(index)"
                      />
                    </div>
                    <!-- 工作模式图片产物：直接内联在回答正文之后，点击放大 -->
                    <div
                      v-if="isWorkMode && workImageArtifacts(msg).length"
                      class="work-inline-image-list"
                    >
                      <div
                        v-for="a in workImageArtifacts(msg)"
                        :key="'work-inline-image-' + a.id"
                        class="work-inline-image-item"
                      >
                        <el-image
                          v-if="a.inlineUrl"
                          :src="a.inlineUrl"
                          :preview-src-list="[a.inlineUrl]"
                          fit="contain"
                          class="work-inline-image"
                          :alt="a.name"
                        />
                        <div v-else class="work-inline-image-placeholder" @click.stop="previewWorkArtifact(a)">
                          <i :class="a._inlineLoading ? 'el-icon-loading' : 'el-icon-picture-outline'"></i>
                          <span>{{ a.name }}</span>
                        </div>
                        <div class="work-inline-image-caption">
                          <span :title="a.name">{{ a.name }}</span>
                          <span class="work-inline-image-download" title="下载" @click.stop="downloadWorkArtifact(a)">
                            <i class="el-icon-download"></i>
                          </span>
                        </div>
                      </div>
                    </div>
                    <!-- 技能分支文件产物（artifacts）：复用 ChatAttachmentPreview，与伙伴页同款卡片 + 下载/预览 -->
                    <ChatAttachmentPreview
                      v-if="isSkillSourceMessage(msg) && getSkillArtifacts(msg).length"
                      class="chat-att-preview--inline skill-msg-artifacts"
                      :attachments="getSkillArtifacts(msg)"
                      :removable="false"
                      linkable
                      :link-resolver="resolveSkillFileHref"
                    />
                    <!-- 工作模式产物：内联卡片，点击走鉴权下载 -->
                    <div
                      v-if="isWorkMode && workFileArtifacts(msg).length"
                      class="work-artifact-list"
                    >
                      <div
                        v-for="a in workFileArtifacts(msg)"
                        :key="'work-artifact-' + a.id"
                        class="work-artifact-card"
                        :title="'点击预览 ' + a.name"
                        @click.stop="previewWorkArtifact(a)"
                      >
                        <i class="el-icon-document work-artifact-icon"></i>
                        <span class="work-artifact-name">{{ a.name }}</span>
                        <span class="work-artifact-action">{{ a.action === 'overwritten' ? '覆盖' : '新建' }}</span>
                        <span class="work-artifact-download" title="下载" @click.stop="downloadWorkArtifact(a)">
                          <i class="el-icon-download"></i>
                        </span>
                      </div>
                    </div>
                    <!-- 工作模式定时任务草案：卡片确认后才真正创建任务 -->
                    <div
                      v-if="msg.scheduleProposals && msg.scheduleProposals.length"
                      class="schedule-proposal-list"
                    >
                      <ScheduleProposalCard
                        v-for="p in msg.scheduleProposals"
                        :key="'schedule-proposal-' + p.id"
                        :proposal="p"
                        @confirm="confirmScheduleProposal"
                        @cancel="cancelScheduleProposal"
                        @view="viewScheduleProposalTask"
                      />
                    </div>
                    <!-- 参考来源：紧邻正文之后的折叠摘要，默认收起，点击展开并可跳转 -->
                    <div v-if="msg.role === 'assistant' && getDisplayReferences(msg, index).length > 0" class="ref-cards-block">
                      <div class="ref-cards-toggle-row" @click.stop="toggleRefExpand(msg, index)">
                        <span class="ref-cards-summary">
                          <i class="el-icon-document ref-cards-icon"></i>
                          {{ refSummaryText(msg, index) }}
                        </span>
                        <i :class="isRefExpanded(msg, index) ? 'el-icon-arrow-up' : 'el-icon-arrow-down'" class="ref-cards-arrow"></i>
                      </div>
                      <div v-show="isRefExpanded(msg, index)" class="ref-cards-list">
                        <div
                          v-for="(ref, idx) in getDisplayReferences(msg, index)"
                          :key="idx"
                          class="ref-card-item"
                          :class="{ 'ref-card-web': isWebRef(ref) }"
                          @click="handleReferenceItemClick(ref)"
                          :title="ref.documentName || ref.document_name || ref.fileName || ref.title || '未知文档'"
                        >
                          <span class="ref-card-badge" :class="{ 'ref-card-badge-web': isWebRef(ref) }">
                            <svg v-if="isWebRef(ref)" class="ref-card-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6"/><polyline points="15 3 21 3 21 9"/><line x1="10" y1="14" x2="21" y2="3"/></svg>
                            <svg v-else class="ref-card-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M4 19.5A2.5 2.5 0 0 1 6.5 17H20"/><path d="M6.5 2H20v20H6.5A2.5 2.5 0 0 1 4 19.5v-15A2.5 2.5 0 0 1 6.5 2z"/><path d="M8 7h8M8 11h4"/></svg>
                            <span class="ref-card-type-label">{{ isWebRef(ref) ? '网络' : '知识库' }}</span>
                            <span class="ref-card-num-text">{{ idx + 1 }}</span>
                          </span>
                          <span class="ref-card-title">{{ ref.documentName || ref.document_name || ref.fileName || ref.title || '未知文档' }}</span>
                        </div>
                      </div>
                    </div>
                    <!-- 附件处理摘要不再用独立框：回显到对应用户消息的附件 chip 上（见 ChatAttachmentPreview） -->
                  </div>
                  <!-- 仅有 think 无主回答时（思考流式阶段不展示占位，避免与上方思考区重复） -->
                  <div
                    v-else-if="getParsedThinkBlocks(msg, index).thinkParts.length && !isAssistantThinkingStream(msg, index)"
                    class="message-text markdown-body think-only-hint"
                  >
                    暂无主回答内容
                  </div>
                </template>
                <!-- 流式：有任意已写入正文时隐藏 typing，避免移动端「三点一直在、正文像没出来」（mainContent 未就绪时 answer-block 可能仍为空） -->
                <div
                  v-if="isCurrentSessionStreaming && index === currentAiMessageIndex && !hasAssistantStreamText(msg)"
                  class="message-text typing-inline"
                >
                  <span v-if="displayStreamStageLabel" class="typing-stage-text">{{ displayStreamStageLabel }}</span>
                  <StreamStageFallbackLabel
                    v-else-if="streamStageStartTime > 0"
                    :start-time="streamStageStartTime"
                    :active="isCurrentSessionStreaming && index === currentAiMessageIndex"
                  />
                  <!-- 模板填充：字段检索进度条 -->
                  <span
                    v-if="currentStreamStage === 'template_field' && currentStageExtra"
                    class="template-field-progress"
                  >{{ currentStageExtra.index + 1 }}/{{ currentStageExtra.total }} · {{ currentStageExtra.field }}</span>
                  <span class="dots"><span></span><span></span><span></span></span>
                  <!-- 任务步骤回显已迁移到消息内 task-steps-block 折叠块，内联清单移除 -->
                  <!-- 模板填充：retrieval_done 后展示字段命中清单 -->
                  <div
                    v-if="currentStreamStage === 'retrieval_done' && currentTemplateFields && currentTemplateFields.length"
                    class="template-fields-list"
                  >
                    <div
                      v-for="(f, fi) in currentTemplateFields"
                      :key="'tf-' + fi"
                      class="template-field-item"
                      :class="{ hit: f.hit, miss: !f.hit }"
                    >
                      <span class="tf-icon">{{ f.hit ? '✓' : '✗' }}</span>
                      <span class="tf-label">{{ f.label }}</span>
                      <span v-if="f.hit && f.sourceDocTitle" class="tf-src">{{ f.sourceDocTitle }}</span>
                    </div>
                  </div>
                </div>
              </template>
              <!-- 用户提问：普通文本 -->
              <div v-else class="message-text user-text">
                {{ msg.content }}
              </div>
            </div>

            <ChatAttachmentPreview
              v-if="msg.role === 'user' && msg.attachments && msg.attachments.length"
              class="chat-att-preview--inline user-msg-att-preview"
              :attachments="msg.attachments"
              :removable="false"
              linkable
              align="end"
              :link-resolver="resolveAgentAttachmentHref"
            />

            <!-- 操作按钮与版本分页同一行 -->
            <div
              class="message-actions-row"
              :class="{ 'feedback-actions-visible': isFeedbackFormForMessage(msg) }"
              v-if="msg.role === 'assistant' || getDisplayContent(msg)"
            >
              <div
                class="message-actions"
                :class="[msg.role + '-actions', { 'is-feedback-open': isFeedbackFormForMessage(msg) }]"
              >
                <el-button
                  type="text"
                  size="mini"
                  class="action-icon-btn"
                  @click="copyMessage(getCopyContent(msg), msg, index)"
                  :title="copySuccessKey === (msg.id || 'msg-' + index) ? '已复制' : '复制'"
                >
                  <svg v-if="copySuccessKey === (msg.id || 'msg-' + index)" class="action-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M20 6L9 17l-5-5"/></svg>
                  <svg v-else class="action-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><rect x="9" y="9" width="13" height="13" rx="2" ry="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/></svg>
                </el-button>
                <el-button
                  v-if="msg.role === 'assistant'"
                  type="text"
                  size="mini"
                  class="action-icon-btn"
                  @click.stop="downloadToWord(msg, index)"
                  title="下载为 Word"
                >
                  <svg class="action-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="7 10 12 15 17 10"/><line x1="12" y1="15" x2="12" y2="3"/></svg>
                </el-button>
                <template v-if="msg.role === 'assistant'">
                  <el-button
                    v-if="!isWorkMode && isLastAssistantMessage(index)"
                    type="text"
                    size="mini"
                    class="action-icon-btn"
                    @click.stop="regenerateMessage(msg)"
                    :disabled="isCurrentSessionStreaming"
                    title="重新生成"
                    :class="{ 'action-active': msg.regenerating }"
                  >
                    <svg class="action-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M23 4v6h-6M1 20v-6h6"/><path d="M3.51 9a9 9 0 0 1 14.85-3.36L23 10M1 14l4.64 4.36A9 9 0 0 0 20.49 15"/></svg>
                  </el-button>
                  <el-button
                    v-if="!isWorkMode"
                    type="text"
                    size="mini"
                    class="action-icon-btn feedback-icon-btn feedback-like"
                    data-feedback-btn
                    @click.stop="handleFeedbackClick(msg, 'like')"
                    title="点赞"
                    :class="{ 'action-active': getDisplayLiked(msg) }"
                  >
                    <svg class="action-icon icon-thumb" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M14 9V5a3 3 0 0 0-3-3l-4 9v11h11.28a2 2 0 0 0 2-1.7l1.38-9a2 2 0 0 0-2-2.3zM7 22H4a2 2 0 0 1-2-2v-7a2 2 0 0 1 2-2h3"/></svg>
                  </el-button>
                  <el-button
                    v-if="!isWorkMode"
                    type="text"
                    size="mini"
                    class="action-icon-btn feedback-icon-btn feedback-dislike"
                    data-feedback-btn
                    @click.stop="handleFeedbackClick(msg, 'dislike')"
                    title="点踩"
                    :class="{ 'action-active': getDisplayDisliked(msg) }"
                  >
                    <svg class="action-icon icon-thumb" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><g transform="scale(1 -1) translate(0 -24)"><path d="M14 9V5a3 3 0 0 0-3-3l-4 9v11h11.28a2 2 0 0 0 2-1.7l1.38-9a2 2 0 0 0-2-2.3zM7 22H4a2 2 0 0 1-2-2v-7a2 2 0 0 1 2-2h3"/></g></svg>
                  </el-button>
                  <el-button
                    v-if="!isWorkMode && knowledgeBases.length > 0"
                    type="text"
                    size="mini"
                    class="action-icon-btn kb-supplement-btn"
                    :class="getKbSupplementBtnUi(msg).btnClass"
                    :title="getKbSupplementBtnUi(msg).title"
                    @click.stop="openKbSupplementDialog(msg)"
                  >
                    <i :class="[getKbSupplementBtnUi(msg).icon, 'action-icon-el']" />
                  </el-button>
                </template>
              <template v-else>
                <el-button
                  type="text"
                  size="mini"
                  icon="el-icon-delete"
                  @click="deleteMessage(msg)"
                  title="删除"
                ></el-button>
              </template>
              </div>
              <!-- 版本分页：仅 AI 回复且有历史版本时显示；点击页码直接定位到对应页，视角跟踪在页码按钮处 -->
              <div v-if="msg.role === 'assistant' && getAnswerTotalPages(msg) > 1" class="version-pagination">
                <el-button type="text" size="mini" icon="el-icon-arrow-left" :disabled="getAnswerCurrentPage(msg) <= 1" @click="goToAnswerPage(msg, getAnswerCurrentPage(msg) - 1)"></el-button>
                <el-dropdown trigger="click" @command="(p) => goToAnswerPage(msg, p)">
                  <span class="version-page-info version-page-clickable">{{ getAnswerCurrentPage(msg) }} / {{ getAnswerTotalPages(msg) }}</span>
                  <el-dropdown-menu slot="dropdown">
                    <el-dropdown-item v-for="p in getAnswerTotalPages(msg)" :key="p" :command="p">{{ p === getAnswerTotalPages(msg) ? '最新' : '第' + p + '页' }}</el-dropdown-item>
                  </el-dropdown-menu>
                </el-dropdown>
                <el-button type="text" size="mini" icon="el-icon-arrow-right" :disabled="getAnswerCurrentPage(msg) >= getAnswerTotalPages(msg)" @click="goToAnswerPage(msg, getAnswerCurrentPage(msg) + 1)"></el-button>
              </div>
            </div>
            <!-- 内联反馈：放在操作栏（复制/赞/踩）下一行，按钮始终在上一行可见 -->
            <transition :name="isTrialAgent && feedbackFormTrialEntry === 'auto' ? 'feedback-instant' : 'feedback-fade'">
              <div
                v-if="msg.role === 'assistant' && isFeedbackFormForMessage(msg)"
                ref="feedbackFormRef"
                class="feedback-form-panel feedback-form-panel--below-actions"
                :class="{ 'feedback-form-panel--trial-auto': isTrialAgent && feedbackFormTrialEntry === 'auto' }"
                @click.stop
              >
                <div class="feedback-form-header">
                  <span class="feedback-form-title">{{ isTrialAgent ? trialInlineFeedbackTitle : (feedbackFormType === 'like' ? '你觉得什么让你满意？' : '请填写拉踩原因') }}</span>
                  <span class="feedback-form-close" @click="closeFeedbackForm"><i class="el-icon-close"></i></span>
                </div>
                <div v-if="isTrialAgent" class="feedback-form-score-block">
                  <p class="feedback-form-score-hint">{{ trialTrialScoreHint }}</p>
                  <div class="feedback-form-score-select">
                    <span
                      v-for="n in trialInlineScoreOptions"
                      :key="'fb-sc-' + n"
                      class="feedback-form-score-num"
                      :class="{ active: feedbackFormScore === n }"
                      @click="onTrialInlineScoreSelect(n)"
                    >{{ n }}</span>
                  </div>
                </div>
                <div v-if="isTrialAgent ? trialFeedbackShowDislikeBlock : feedbackFormType === 'dislike'" class="feedback-form-dislike-block">
                  <p class="feedback-form-dislike-hint">请选择内置原因（至少一项，可多选）</p>
                  <div class="feedback-form-tags">
                    <span
                      v-for="tag in dislikeFeedbackTagList"
                      :key="'dl-' + tag"
                      class="feedback-tag"
                      :class="{ selected: feedbackFormDislikeTags.includes(tag) }"
                      @click="toggleDislikeFeedbackTag(tag)"
                    >{{ tag }}</span>
                  </div>
                </div>
                <p
                  v-if="(isTrialAgent ? trialFeedbackShowDislikeBlock : feedbackFormType === 'dislike') && trialFeedbackShowOptionalTextarea"
                  class="feedback-form-extra-label"
                >补充说明</p>
                <el-input
                  v-if="trialFeedbackShowOptionalTextarea"
                  v-model="feedbackFormExtraContent"
                  type="textarea"
                  :rows="2"
                  :placeholder="trialFeedbackTextareaPlaceholder"
                  maxlength="500"
                  show-word-limit
                  class="feedback-form-input"
                  :class="{ 'is-required': inlineFeedbackTextareaRequired }"
                />
                <div class="feedback-form-row">
                  <el-button type="primary" size="small" class="feedback-submit-btn" :disabled="!canSubmitInlineFeedback" @click="submitFeedbackForm">提交</el-button>
                </div>
              </div>
            </transition>
          </div>
        </div>
            </div>

        <div v-if="isScheduleRunningForCurrentSession" class="schedule-progress-block">
          <div class="schedule-progress-head">
            <i class="el-icon-loading"></i>
            <span>定时任务执行中</span>
          </div>
          <pre class="schedule-progress-text">{{ currentScheduleProgress || '任务规划中…' }}</pre>
        </div>

        <!-- 用户上滑看历史时显示：点击回到底部 -->
        <transition name="scroll-btn-fade">
          <button
            v-show="showScrollToBottom"
            type="button"
            class="scroll-to-bottom-btn"
            title="回到底部"
            @click="scrollToBottom"
          >
            <svg class="scroll-to-bottom-icon" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
              <path d="M6 6l6 6 6-6" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"/>
              <path d="M6 13l6 6 6-6" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"/>
            </svg>
          </button>
        </transition>

        <!-- 不再单独渲染 loading 块，避免与流式消息重复出现俩框；typing 动画已合并到流式消息内 -->
      </div>
      </div>
      <!-- 底部输入区域（与聊天记录同宽） -->
      <div class="chat-input-container">
        <!-- 上下文高占用提示条：超80%时引导新建会话/触发新话题/压缩上下文（50%仍宽裕，到高占用才提示） -->
        <div v-if="showContextHighTip" class="ctx-high-tip">
          <i class="el-icon-data-line ctx-high-tip-icon"></i>
          <span class="ctx-high-tip-text">当前会话上下文超过 80%，您可以<em class="ctx-high-tip-action" @click="createSession">创建新会话</em>、<em class="ctx-high-tip-action" @click="applySlashNewTopic">触发新话题</em>或<em class="ctx-high-tip-action" @click="onToggleCompact">压缩上下文</em></span>
        </div>
        <!-- 输入框：支持拖拽上传附件 -->
        <div
          class="chat-input-wrapper"
          :class="chatInputWrapperClasses"
          @dragover.prevent="handleDragOver"
          @dragleave="handleDragLeave"
          @drop.prevent="handleDrop"
        >
          <ChatAttachmentPreview
            :attachments="attachments"
            @remove="removeAttachment"
          />
          <div
            v-if="showSlashMenu"
            class="slash-command-menu"
            @mousedown.prevent
          >
            <div class="slash-command-item" @click="applySlashNewTopic">
              <span class="slash-command-key">新话题</span>
              <span class="slash-command-desc slash-command-desc--full">不带上文，重新检索知识库</span>
              <span class="slash-command-desc slash-command-desc--short">不带上文</span>
            </div>
          </div>
          <div class="chat-input-compose" :class="{ 'has-compose-tag': newTopicPending || hasAnyActiveEchoTag }">
            <!-- 模板填充一次性提示条：检测到附件+开知识库时出现，注入提示词或关闭后消失 -->
            <div v-if="!isWorkMode && showTemplateFillHint" class="template-fill-hint">
              <i class="el-icon-document template-fill-hint-icon"></i>
              <span class="template-fill-hint-text">检测到模板附件，可按模板从知识库逐项填充</span>
              <span class="template-fill-hint-btn" @click="fillTemplatePrompt">按模板填充</span>
              <i class="el-icon-close template-fill-hint-close" @click="templateFillDismissed = true"></i>
            </div>
            <span v-if="newTopicPending" class="compose-mode-tag" title="下一条消息不带上文">
              新话题
              <i class="compose-mode-tag-close el-icon-close" @click.stop="cancelNewTopicPending"></i>
            </span>
            <el-input
              ref="mainChatInput"
              v-model="inputMessage"
              type="textarea"
              :rows="mainChatTextareaRows"
              :autosize="mainChatTextareaAutosize"
              :maxlength="5000"
              :placeholder="mainChatPlaceholder"
              @keydown.native="handleKeyDown"
              @input="onMainChatInput"
              @paste.native="handlePaste"
              :disabled="isCurrentSessionStreaming"
              class="chat-input-textarea"
            ></el-input>
          </div>
          
          <!-- 操作栏：附件、联网、知识库、补充录入、发送（移动端单行） -->
          <div class="input-action-bar">
            <div class="input-action-bar-tools compose-toolbar">
              <!-- F3 豆包式：「＋」号菜单，收进附件上传 / 联网检索 -->
              <div class="compose-plus-wrap">
                <button
                  ref="composePlusRef"
                  type="button"
                  class="compose-plus-trigger"
                  :class="{ 'is-open': composeMenuOpen }"
                  :title="composeMenuOpen ? '收起菜单' : '更多工具'"
                  @click="toggleComposeMenu"
                >
                  <i :class="composeMenuOpen ? 'el-icon-close' : 'el-icon-plus'"></i>
                </button>
                <transition name="compose-menu-fade">
                  <div v-show="composeMenuOpen" ref="composeMenuRef" class="compose-menu-popover" @mousedown.prevent>
                    <div class="compose-menu-item" @click="triggerComposeUpload">
                      <i class="el-icon-upload2"></i>
                      <span>上传附件 / 图片</span>
                    </div>
                    <div
                      v-if="showWebSearchEntry"
                      class="compose-menu-item"
                      :class="{ 'is-active': enableWebSearch, 'is-disabled': webSearchDisabled }"
                      @click="composeToggleWebSearch"
                    >
                      <i class="el-icon-aim"></i>
                      <span>联网检索</span>
                      <span v-if="webSearchQuotaLabel" class="compose-menu-item-quota">{{ webSearchQuotaLabel }}</span>
                      <i v-if="webSearchDisabled" class="el-icon-lock compose-menu-lock"></i>
                    </div>
                    <div
                      v-if="!isWorkMode"
                      class="compose-menu-item"
                      :class="{ 'is-disabled': !showKbSupplementStatsBar }"
                      :title="showKbSupplementStatsBar ? '向知识库补充录入内容' : (isPublicPage && !isLoggedIn ? '需登录' : '当前智能体未绑定知识库')"
                      @click="openKbSupplementFromToolbar(); composeMenuOpen = false"
                    >
                      <i class="el-icon-edit-outline"></i>
                      <span>补充录入</span>
                      <span
                        v-if="kbSupplementAgentRejectedCount > 0"
                        class="compose-menu-item-badge"
                        :title="'本智能体已驳回 ' + kbSupplementAgentRejectedCount + ' 条'"
                      >{{ kbSupplementAgentRejectedCount > 99 ? '99+' : kbSupplementAgentRejectedCount }}</span>
                      <i v-else-if="!showKbSupplementStatsBar" class="el-icon-lock compose-menu-lock"></i>
                    </div>
                    <div
                      v-if="!isWorkMode"
                      class="compose-menu-item"
                      :class="{ 'is-disabled': !canSubmitSuggestionFeedback }"
                      :title="suggestionFeedbackMenuTitle"
                      @click="openSuggestionFeedbackDialog"
                    >
                      <i class="el-icon-chat-line-square"></i>
                      <span>建议反馈</span>
                      <i v-if="!canSubmitSuggestionFeedback" class="el-icon-lock compose-menu-lock"></i>
                    </div>
                  </div>
                </transition>
              </div>

              <!-- 隐藏的 el-upload：由「＋」菜单「上传附件」触发 -->
              <el-upload
                v-if="currentSessionId"
                ref="composeUploadInput"
                class="compose-hidden-upload"
                :action="uploadUrl"
                :headers="uploadHeaders"
                :before-upload="beforeUpload"
                :http-request="handleHttpRequest"
                :show-file-list="false"
                multiple
                accept=".pdf,.doc,.docx,.ppt,.pptx,.xls,.xlsx,.jpg,.jpeg,.png,.bmp,.gif"
              >
                <span></span>
              </el-upload>

              <!-- 可横向滚动的 chip 区：overflow hidden 防止盖住右侧发送按钮 -->
              <div class="compose-toolbar-chips">
              <!-- 知识库开关（直接平铺） -->
              <div
                v-if="knowledgeBases.length > 0 && kbVisible"
                class="knowledge-base-tag web-search-tag"
                :class="{ active: enableKnowledge }"
                :title="isPublicPage && isGeneralAgent ? '启用或关闭知识库检索（发布页固定使用全部可访问知识库）' : '启用或关闭知识库检索'"
                @click="toggleKnowledge()"
              >
                <i class="el-icon-folder-opened knowledge-icon-inline"></i>
                <span class="kb-tag-text">知识库</span>
                <el-popover
                  v-if="isGeneralAgent && !isPublicPage"
                  v-model="kbSelectorVisible"
                  placement="top-start"
                  width="360"
                  trigger="click"
                  popper-class="kb-selector-popper"
                >
                  <div class="kb-selector">
                    <div class="kb-selector-head">
                      <el-checkbox :value="kbAllSelected" @change="onKbAllChange">全部可访问知识库</el-checkbox>
                      <span class="kb-selector-count">{{ selectedKnowledgeIds.length }}/{{ knowledgeBases.length }}</span>
                    </div>
                    <div class="kb-selector-groups">
                      <div v-for="group in kbGroups" :key="group.key" class="kb-selector-group">
                        <div class="kb-selector-group-title">{{ group.parentName }}</div>
                        <el-checkbox
                          v-for="kb in group.items"
                          :key="kb.id"
                          :value="isKbChecked(kb.id)"
                          @change="onKbItemChange(kb.id, $event)"
                        >{{ kb.name }}</el-checkbox>
                      </div>
                    </div>
                    <div class="kb-selector-foot">
                      <el-button size="mini" @click="clearKbSelection">清空</el-button>
                      <el-button size="mini" @click="selectAllKb">全选</el-button>
                    </div>
                  </div>
                  <div slot="reference" class="kb-caret" title="选择知识库" @click.stop>
                    <i class="el-icon-arrow-down"></i>
                  </div>
                </el-popover>
              </div>

              <!-- 发布页通用智能体：知识库固定使用全部可访问库，超过上限自动截断并提示 -->
              <span
                v-if="publicKbCapInfo && publicKbCapInfo.truncated"
                class="kb-cap-tip"
                :title="`可访问知识库共 ${publicKbCapInfo.total} 个，超过上限 ${publicKbCapInfo.cap} 个，已自动保留前 ${publicKbCapInfo.cap} 个`"
              >知识库超过上限，已保留前 {{ publicKbCapInfo.cap }} 个</span>

              <!-- 工作模式：技能统一在技能管理中开启/关闭，本轮自动携带全部已开启技能 -->
              <button
                v-if="isWorkMode"
                type="button"
                class="work-skill-manage"
                title="管理技能开启状态"
                @click.stop="openWorkbenchSkills"
              >管理技能</button>

              </div>

            </div>

            <el-tooltip placement="top" :content="ctxUsageTooltip">
              <div v-if="currentContextUsage || isCompactedState" class="ctx-usage-ring"
                :class="{
                  'is-high': currentContextUsage && currentContextUsage.percent >= 80,
                  'clickable': !isWorkMode && canToggleCompact,
                  'is-compacting': compactingContext,
                  'is-compacted': isCompactedState
                }"
                @click="!isWorkMode && onToggleCompact()">
                <svg class="ctx-usage-ring-svg" viewBox="0 0 36 36">
                  <circle class="ctx-usage-ring-track" cx="18" cy="18" r="15.91549" />
                  <circle class="ctx-usage-ring-fill" cx="18" cy="18" r="15.91549"
                    :stroke-dasharray="ringDashArray" />
                </svg>
                <span class="ctx-usage-ring-text">
                  <i v-if="compactingContext" class="el-icon-loading"></i>
                  <i v-else-if="isCompactedState && !currentContextUsage" class="el-icon-check"></i>
                  <template v-else>{{ currentContextUsage.percent }}%</template>
                </span>
              </div>
            </el-tooltip>

            <div class="input-action-bar-send">
              <!-- 同一位置三选一：中断 > 语音(无文字) > 发送(有文字) -->
              <div
                v-if="canAbortStream"
                class="btn-interrupt-wrap is-loading"
                @click="abortGeneration()"
                title="中断回答"
              >
                <span class="btn-interrupt-icon">
                  <svg viewBox="0 0 24 24" xmlns="http://www.w3.org/2000/svg">
                    <defs>
                      <linearGradient id="abortBtnGradIdx" x1="0%" y1="0%" x2="100%" y2="100%">
                        <stop offset="0%" style="stop-color:#c4b5fd"/>
                        <stop offset="100%" style="stop-color:#6d28d9"/>
                      </linearGradient>
                    </defs>
                    <circle cx="12" cy="12" r="11.5" fill="url(#abortBtnGradIdx)"/>
                    <rect x="8" y="8" width="8" height="8" rx="2" fill="#ffffff"/>
                  </svg>
                </span>
              </div>
              <FeishuVoiceInputButton
                v-else-if="showVoiceInputButton && !hasInputText"
                :voice-ready="voiceInputReady"
                :public-page="isPublicPage"
                @partial="onVoicePartial"
                @transcribed="onVoiceTranscribed"
                @cancel="onVoiceCancel"
                @init-request="onVoiceInitRequest"
              />
              <div v-else class="btn-send-wrap" :class="{ 'is-send-disabled': isSendActionDisabled }" @click.stop="sendMessage" :title="sendButtonTitle">
                <span class="btn-send-icon">
                  <svg viewBox="0 0 24 24" xmlns="http://www.w3.org/2000/svg">
                    <defs>
                      <linearGradient id="sendBtnGradIdx" x1="0%" y1="0%" x2="100%" y2="100%">
                        <stop offset="0%" style="stop-color:#a78bfa"/>
                        <stop offset="100%" style="stop-color:#7c3aed"/>
                      </linearGradient>
                    </defs>
                    <circle cx="12" cy="12" r="11.5" fill="url(#sendBtnGradIdx)"/>
                    <path d="M12 3 L7 11 L10.5 11 L10.5 20 L13.5 20 L13.5 11 L17 11 Z" fill="#ffffff"/>
                  </svg>
                </span>
              </div>
            </div>
          </div>
        </div>
        
      </div>
      </div>
      <!-- 对话目录：最左侧居中常驻细黑线，不改动布局；无边框/阴影/背景；悬停一行看问题+三行答案 -->
      <div v-if="showChatToc" class="chat-toc" ref="chatToc">
        <div ref="tocList" class="chat-toc-list">
          <button
            v-for="g in tocGroups"
            :key="g.globalIndex"
            type="button"
            class="chat-toc-item"
            :class="{ 'is-active': activeTocIndex === g.globalIndex }"
            @mouseenter="onTocItemHover(g, $event)"
            @mouseleave="onTocItemLeave"
            @click="jumpToToc(g.globalIndex)"
          >
            <span class="chat-toc-line"></span>
          </button>
        </div>
        <transition name="toc-tip-fade">
          <div
            v-if="tocHoverGroup"
            class="chat-toc-tip"
            :style="{ top: tocTipTop + 'px' }"
            @mouseenter="cancelTocTipHide"
            @mouseleave="onTocItemLeave"
          >
            <div class="chat-toc-tip-q">{{ tocHoverGroup.question }}</div>
            <div v-if="tocHoverGroup.answer" class="chat-toc-tip-a">{{ tocHoverGroup.answer }}</div>
          </div>
        </transition>
      </div>
    </div>

    <!-- 编辑会话标题对话框 -->
    <el-dialog
      title="编辑会话"
      :visible.sync="editSessionDialogVisible"
      width="450px"
      append-to-body
      custom-class="edit-session-dialog-mobile agent-chat-dialog--admin-desktop"
      :before-close="handleEditSessionDialogClose"
    >
      <el-input
        v-model="editSessionTitle"
        placeholder="请输入会话标题"
        maxlength="50"
        show-word-limit
        clearable
        class="edit-session-title-input"
      />
      <span slot="footer" class="dialog-footer edit-session-dialog-footer">
        <el-button @click="handleEditSessionDialogClose">取 消</el-button>
        <el-button type="primary" :loading="editSessionSubmitting" :disabled="editSessionSubmitting" @click="editSessionConfirm">确 定</el-button>
      </span>
    </el-dialog>

    <!-- 开启新会话：选择对话/工作模式 -->
    <el-dialog
      title="开启新会话"
      :visible.sync="newSessionModeVisible"
      width="460px"
      append-to-body
      custom-class="new-session-mode-dialog"
      :close-on-click-modal="false"
    >
      <div class="new-session-mode-options">
        <button type="button" class="new-session-mode-card" @click="chooseNewSessionMode('chat')">
          <i class="el-icon-chat-dot-round new-session-mode-icon"></i>
          <span class="new-session-mode-title">对话</span>
          <span class="new-session-mode-desc">知识库问答、联网检索、附件总结</span>
        </button>
        <button
          type="button"
          class="new-session-mode-card is-work"
          :class="{ 'is-disabled': !canUseWorkbench }"
          :disabled="!canUseWorkbench"
          @click="chooseNewSessionMode('work')"
        >
          <i class="el-icon-suitcase new-session-mode-icon"></i>
          <span class="new-session-mode-title">工作</span>
          <span class="new-session-mode-desc">
            {{ canUseWorkbench ? '调用技能生成 Word、Excel、PPT' : (isLoggedIn ? '当前账号无工作台权限' : '登录后可用') }}
          </span>
        </button>
      </div>
    </el-dialog>

    <!-- 删除会话确认：与编辑会话同为 el-dialog，避免 $confirm(MessageBox) 关闭顺序导致的穿透 -->
    <el-dialog
      title="删除会话"
      :visible.sync="deleteConfirmVisible"
      width="450px"
      append-to-body
      custom-class="edit-session-dialog-mobile agent-chat-dialog--admin-desktop"
      :close-on-click-modal="false"
      :before-close="handleDeleteConfirmClose"
    >
      <p class="delete-confirm-msg">确定删除该会话吗？删除后无法恢复。</p>
      <span slot="footer" class="dialog-footer">
        <el-button @click="handleDeleteConfirmCancel">取 消</el-button>
        <el-button type="danger" :loading="deleteConfirmSubmitting" :disabled="deleteConfirmSubmitting" @click="deleteConfirmExecute">删 除</el-button>
      </span>
    </el-dialog>

    <!-- 发布页：注销确认（同上，不用 MessageBox） -->
    <el-dialog
      title="提示"
      :visible.sync="logoutConfirmVisible"
      width="450px"
      append-to-body
      custom-class="edit-session-dialog-mobile agent-chat-dialog--admin-desktop"
      :close-on-click-modal="false"
      :before-close="handleLogoutConfirmClose"
    >
      <p class="delete-confirm-msg">确定注销并退出系统吗？</p>
      <span slot="footer" class="dialog-footer">
        <el-button @click="handleLogoutConfirmCancel">取 消</el-button>
        <el-button type="primary" :loading="logoutConfirmSubmitting" :disabled="logoutConfirmSubmitting" @click="logoutConfirmExecute">确 定</el-button>
      </span>
    </el-dialog>

    <!-- 建议反馈 -->
    <el-dialog
      v-if="!isWorkMode"
      title="建议反馈"
      :visible.sync="suggestionFeedbackVisible"
      width="480px"
      append-to-body
      custom-class="suggestion-feedback-dialog-mobile agent-chat-dialog--admin-desktop"
      :close-on-click-modal="false"
      @open="onSuggestionFeedbackOpen"
    >
      <div class="suggestion-feedback-body">
        <div class="suggestion-feedback-form">
          <div class="suggestion-feedback-label">反馈类型</div>
          <el-radio-group v-model="suggestionFeedbackForm.presetType" class="suggestion-feedback-radios">
            <el-radio label="experience">靠经验解决</el-radio>
            <el-radio label="none">暂无建议</el-radio>
            <el-radio label="other">其他</el-radio>
          </el-radio-group>
          <div v-if="suggestionFeedbackForm.presetType === 'other'" class="suggestion-feedback-label">建议内容（必填）</div>
          <el-input
            v-if="suggestionFeedbackForm.presetType === 'other'"
            v-model="suggestionFeedbackForm.content"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-word-limit
            placeholder="请输入您的建议"
          />
          <div v-else class="suggestion-feedback-label">补充说明（选填）</div>
          <el-input
            v-if="suggestionFeedbackForm.presetType !== 'other'"
            v-model="suggestionFeedbackForm.content"
            type="textarea"
            :rows="2"
            maxlength="500"
            show-word-limit
            placeholder="可补充说明"
          />
        </div>
        <div class="suggestion-feedback-history">
          <div class="suggestion-feedback-label">我的历史反馈</div>
          <div v-loading="suggestionFeedbackHistoryLoading" class="suggestion-feedback-history-scroll">
            <div v-if="!(suggestionFeedbackHistory || []).length && !suggestionFeedbackHistoryLoading" class="suggestion-feedback-empty">暂无反馈记录</div>
            <div
              v-for="item in suggestionFeedbackHistory"
              :key="item.id"
              class="suggestion-feedback-history-item"
            >
              <div class="suggestion-feedback-history-time">{{ parseTime(item.createTime) }}</div>
              <div class="suggestion-feedback-history-text">{{ item.displayText || item.presetLabel || '—' }}</div>
            </div>
          </div>
        </div>
      </div>
      <span slot="footer" class="dialog-footer">
        <el-button @click="suggestionFeedbackVisible = false">取 消</el-button>
        <el-button type="primary" :loading="suggestionFeedbackSubmitting" @click="submitSuggestionFeedback">提 交</el-button>
      </span>
    </el-dialog>

    <!-- 试运营打分弹框 -->
    <el-dialog
      v-if="!isWorkMode"
      title="对上条回复进行打分后可进行新的提问"
      :visible.sync="scoreDialogVisible"
      width="450px"
      :close-on-click-modal="false"
      :show-close="true"
      class="score-feedback-dialog"
      append-to-body
      custom-class="score-feedback-dialog-mobile agent-chat-dialog--admin-desktop"
      @close="closeScoreDialog"
    >
      <div class="score-feedback-body">
        <p class="score-hint">1-10 分，6 分及以上为满意，6 分以下为不满意</p>
        <div class="score-select">
          <span
            v-for="n in 10"
            :key="n"
            class="score-num"
            :class="{ active: scoreDialogScore === n }"
            @click="scoreDialogScore = n"
          >{{ n }}</span>
        </div>
        <template v-if="scoreDialogScore !== null">
          <!-- 低于 6 分：与内联拉踩相同的多选原因 -->
          <div v-if="scoreDialogScore < 6" class="score-dialog-dislike-block">
            <p class="score-dialog-dislike-hint">请选择内置原因（至少一项，可多选）</p>
            <div class="score-dialog-feedback-tags">
              <span
                v-for="tag in dislikeFeedbackTagList"
                :key="'sd-dl-' + tag"
                class="score-dialog-feedback-tag"
                :class="{ selected: scoreDialogDislikeTags.includes(tag) }"
                @click="toggleScoreDialogDislikeTag(tag)"
              >{{ tag }}</span>
            </div>
            <p class="reason-title">补充说明</p>
            <el-input
              v-model="scoreDialogExtraContent"
              type="textarea"
              :rows="2"
              :placeholder="scoreDialogDislikeTextareaPlaceholder"
              maxlength="500"
              show-word-limit
              class="score-extra-input"
              :class="{ 'is-required': scoreDialogDislikeTags.includes('其他') }"
            />
          </div>
          <template v-if="scoreDialogScore >= 6">
            <p class="reason-title">你觉得什么让你满意？</p>
            <el-input
              v-model="scoreDialogExtraContent"
              type="textarea"
              :rows="2"
              placeholder="(可选)告诉我们更多关于你的使用体验"
              class="score-extra-input"
            />
          </template>
        </template>
      </div>
      <div slot="footer" class="dialog-footer score-dialog-footer">
        <el-button @click="closeScoreDialog">取 消</el-button>
        <el-button type="primary" :loading="scoreDialogSubmitting" @click="submitScoreFeedback" :disabled="!canSubmitScoreDialogFeedback || scoreDialogSubmitting">提 交</el-button>
      </div>
    </el-dialog>

    <ChatKbSupplementDialog
      v-if="!isWorkMode"
      :visible.sync="kbSupplementVisible"
      :chat-api="currentChatApi"
      :knowledge-bases="knowledgeBases"
      :agent-id="agentInfo.id"
      :session-id="currentSessionId"
      :message-id="kbSupplementMessageId"
      :version-order="kbSupplementVersionOrder"
      :user-question="kbSupplementUserQuestion"
      :initial-record="kbSupplementInitialRecord"
      :question-options="kbSupplementQuestionOptions"
      :selected-question-key="kbSupplementSelectedKey"
      @success="onKbSupplementSuccess"
      @refreshed="onKbSupplementRefreshed"
      @withdrawn="onKbSupplementWithdrawn"
      @question-change="onKbSupplementQuestionChange"
    />

    <!-- 发布页工作模式：右侧技能抽屉，不跳转后台布局 -->
    <WorkbenchSkillDrawer
      v-if="isPublicPage"
      :visible.sync="workSkillDrawerVisible"
      :mobile="isNarrowViewport"
      @changed="loadWorkSkills"
      @closed="loadWorkSkills"
    />
      </div>

    <!-- 聊天区 / 参考面板 的分隔条：桌面端可拖拽调整面板宽度 -->
    <div
      v-if="(refPanelOpen || refPanelClosing) && !isNarrowViewport"
      class="pane-resizer ref-panel-resizer"
      :class="{ dragging: dragMode === 'refPanel' }"
      title="拖拽调整参考面板宽度"
      @mousedown="startRefPanelResize"
    ></div>

    <!-- 电脑端：参考文献右侧内联面板（豆包式布局）。手机端不渲染，仍走新标签打开 -->
    <transition name="ref-panel-slide" @after-leave="onRefPanelLeft">
      <div v-if="refPanelOpen && !isNarrowViewport" ref="refPanel" class="ref-panel">
        <div class="ref-panel-header">
          <div class="ref-panel-tabs" ref="refPanelTabs">
            <button
              v-for="tab in refTabs"
              :key="tab.id"
              type="button"
              class="ref-panel-tab"
              :class="{ active: tab.id === activeRefTabId }"
              :title="tab.title"
              @click="activateRefTab(tab.id)"
            >
              <span class="ref-panel-tab-title">{{ tab.title }}</span>
              <span
                class="ref-panel-tab-close"
                role="button"
                :aria-label="'关闭 ' + tab.title"
                @click.stop="closeRefTab(tab.id)"
              >
                <svg viewBox="0 0 24 24" xmlns="http://www.w3.org/2000/svg" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
                  <line x1="18" y1="6" x2="6" y2="18"/>
                  <line x1="6" y1="6" x2="18" y2="18"/>
                </svg>
              </span>
            </button>
          </div>
          <div class="ref-panel-header-actions">
            <button
              type="button"
              class="ref-panel-action"
              title="在新标签打开"
              aria-label="在新标签打开"
              @click="openCurrentRefInNewTab"
            >
              <svg viewBox="0 0 24 24" xmlns="http://www.w3.org/2000/svg" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
                <path d="M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6"/>
                <path d="M15 3h6v6"/>
                <path d="M10 14L21 3"/>
              </svg>
            </button>
            <button
              type="button"
              class="ref-panel-action ref-panel-action--close"
              title="关闭预览"
              aria-label="关闭预览"
              @click="closeReferencePanel"
            >
              <svg viewBox="0 0 24 24" xmlns="http://www.w3.org/2000/svg" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
                <line x1="18" y1="6" x2="6" y2="18"/>
                <line x1="6" y1="6" x2="18" y2="18"/>
              </svg>
            </button>
          </div>
        </div>
        <div class="ref-panel-body">
          <!-- 每个标签一个 iframe，v-show 切显示：已在 DOM 中的编辑器保留滚动/选中状态，切换即时 -->
          <iframe
            v-for="tab in refTabs"
            v-show="tab.id === activeRefTabId"
            :key="tab.id"
            :src="tab.url"
            class="ref-panel-iframe"
            :title="tab.title"
            loading="eager"
            referrerpolicy="same-origin"
          ></iframe>
        </div>
      </div>
    </transition>

    <!-- 拖拽引导线：跟随光标移动的一条竖线，拖拽中不改变任何实际宽度（避免每像素触发布局回流导致卡顿），松开鼠标才落定 -->
    <div v-if="dragMode !== ''" ref="resizeGuide" class="resize-guide"></div>
    </template>
  </div>
</template>

<script>
import { chatApi, publicChatApi, getWebSearchQuota, getWebSearchAgentFlags } from '@/api/knowledgeBaseManagement'
import {
  workbenchChatApi,
  workbenchStreamUrl,
  cancelRun as cancelWorkbenchRun,
  getRun as getWorkbenchRun,
  getActiveRun as getWorkbenchActiveRun,
  getRunEvents as getWorkbenchRunEvents,
  listSkills as listWorkbenchSkills,
  listArtifacts as listWorkbenchArtifacts,
  downloadArtifact as downloadWorkbenchArtifact
} from '@/api/agentWorkbench'
import { consumeFetchSse } from '@/utils/consumeFetchSse'
import { saveAgentChatLastContext, loadAgentChatLastContext } from '@/utils/agentChatContext'
import {
  agentChatSkillPanelMode,
  agentChatSkillDetailId,
  backToAgentChatFromSkills,
  isAgentChatSkillPanelRoute
} from '@/utils/skillsPanelRoute'
import PartnerSettingsSkillsPage from '@/views/partner/settings/SkillsPage.vue'
import SkillCreate from '@/views/skillCenter/create.vue'
import SkillDetail from '@/views/skillCenter/detail.vue'
import { resolveResourceUrl } from '@/utils/resourceUrl'
import { checkPermi } from '@/utils/permission'
import {
  listScheduleProposals,
  confirmScheduleProposal as confirmScheduleProposalApi,
  cancelScheduleProposal as cancelScheduleProposalApi
} from '@/api/schedule'
import scheduleSync from './mixins/scheduleSync'
import SchedulePanel from './schedule/SchedulePanel.vue'
import ScheduleProposalCard from './schedule/ScheduleProposalCard.vue'
import ChatKbSupplementDialog from '@/components/agentChat/ChatKbSupplementDialog.vue'
import ChatKbSupplementStatsBar from '@/components/agentChat/ChatKbSupplementStatsBar.vue'
import WorkbenchSkillDrawer from '@/components/agentChat/WorkbenchSkillDrawer.vue'
import ChatAttachmentPreview from '@/components/agentChat/ChatAttachmentPreview.vue'
import FeishuVoiceInputButton from '@/components/agentChat/FeishuVoiceInputButton.vue'
import { initFeishuVoiceJsapi, isFeishuMobileApp, getLastFeishuVoiceInitError } from '@/utils/feishuEnv'
import { isBrowserVoiceSupported, getBrowserVoiceBlockReason } from '@/utils/browserVoice'
import { buildKbSupplementQuestionOptions, buildManualKbSupplementOption, emptyKbSupplementStatsGrouped, findUserQuestionBeforeAssistant, getKbSupplementStatsForSession, getKbSupplementStatusUi, isManualKbSupplementMessageId, isManualKbSupplementNewOption, isManualKbSupplementOption, KB_SUPPLEMENT_MANUAL_VALUE, kbSupplementMapKey, nextManualKbSupplementVersionOrder, normalizeKbSupplementStatsGrouped } from '@/utils/chatKbSupplement'
import { getToken } from '@/utils/auth'
import request from '@/utils/request'
import hljs from 'highlight.js'
import { marked } from 'marked'
import 'highlight.js/styles/atom-one-dark.css'
import MarkdownPreview from '@/components/MarkdownPreview'
import ThinkElapsedLabel from '@/components/agentChat/ThinkElapsedLabel'
import StreamStageFallbackLabel from '@/components/agentChat/StreamStageFallbackLabel'
import { markdownToDocxBlob, svgWrapToPngBuffer, mermaidCodeToPngBuffer } from '@/utils/mdToDocx'
import { extractMermaidCodeBlocks, preprocessMermaid, removeRefListFromMarkdown, stripBrokenReference, finalizeGfmMarkdown } from '@/utils/markdownPreview'
import {
  THINK_OPEN_RE,
  THINK_CLOSE_RE,
  extractSseChunkContent,
  parseThinkBlocks as parseThinkBlocksUtil,
  appendThinkDeltaToContent
} from '@/utils/thinkBlocks'
import { stripSkillAssistantLeakMarkup } from '@/utils/skillAssistantSanitize'
import { parseSkillChatAssistantMessageContent, resolveSkillWorkspaceFileHref } from '@/utils/skillChatMessageParse'
import { enterPublicChatFlow } from '@/utils/publicChatSession'
import { openEditorInNewTab, buildEditorUrl } from '@/utils/openEditorDocument'
import { validateExcelSize } from '@/utils/excelUploadLimit'
import {
  snapshotSentAttachments,
  mergeMessageAttachments,
  splitSessionAttachments,
  resolveChatAttachmentHref,
  startAttachmentParsePoll,
  applyAttachmentUploadComplete,
  hasUnreadyAttachments,
  getAttachmentSendBlockMessage
} from '@/utils/chatAttachment'
import {
  shouldShowSlashMenu,
  isSlashNewTopicComplete,
  resolveNewTopicOnSend,
  applyIdleNewTopicDividers,
  getLastConversationActivityAt
} from '@/utils/chatNewTopic'

/** 流式未结束前 MarkdownPreview 不传 references，避免 replaceReferencesInHtml 在正文内反复包 reference-link 引发布局跳动；下方 ref-cards 仍用 getDisplayReferences */
const MARKDOWN_PREVIEW_EMPTY_REFS = []

/** 将路由/接口返回的 stage 统一为 trial | official，避免大小写或空格导致试运营判断失效 */
function normalizeAgentStage (raw) {
  if (raw == null || String(raw).trim() === '') return null
  return String(raw).trim().toLowerCase() === 'trial' ? 'trial' : 'official'
}

// 全局配置 marked
marked.setOptions({
  breaks: true,
  gfm: true,
  highlight (code, lang) {
    if (lang && hljs.getLanguage(lang)) {
      try {
        return hljs.highlight(lang, code).value
      } catch (e) {
        return hljs.highlightAuto(code).value
      }
    }
    return hljs.highlightAuto(code).value
  }
})

/** 流程节点文案映射（后端 SSE stage 事件；retrieval_done 等优先用事件内 label） */
const STAGE_LABELS = {
  knowledge_retrieval: '知识库搜索中',
  kb_retrieved: '已检索到候选资源',
  kb_filtering: '正在筛选相关资源',
  kb_filtered: '已筛出相关资源',
  doc_summary_expand: '正在扩展文档上下文',
  web_retrieval: '网络资源搜索中',
  web_retrieved: '已检索网络资源',
  retrieval_done: '检索完成',
  generating: '大模型回答中',
  thinking: '思考中',
  formatting: '格式化中',
  attachment_mode: '识别附件意图',
  attachment_loaded: '已加载附件',
  attachment_fallback: '附件过长，已抽取相关片段',
  template_field: '模板字段检索中',
  template_fields_done: '模板字段检索完成',
  tool_calling: '正在调用工具',
  tool_result: '工具执行完成',
  artifact_scan: '整理产出文件',
  artifact_rerun: '补跑产出',
  task_plan: '任务规划中',
  task_step: '任务执行中'
}

/** 拉踩内置原因（至少选一项）；补充说明选填；选「其他」时下方说明必填 */
const DISLIKE_FEEDBACK_TAGS = ['逻辑不清晰', '回答不准确', '回答不完整', '其他']

export default {
  name: 'agentChat',
  mixins: [scheduleSync],
  components: {
    MarkdownPreview,
    ThinkElapsedLabel,
    StreamStageFallbackLabel,
    ChatKbSupplementDialog,
    ChatKbSupplementStatsBar,
    WorkbenchSkillDrawer,
    ChatAttachmentPreview,
    FeishuVoiceInputButton,
    PartnerSettingsSkillsPage,
    SkillCreate,
    SkillDetail,
    SchedulePanel,
    ScheduleProposalCard
  },
  provide () {
    return {
      agentChatSkillPanelApi: {
        isEmbedded: true,
        close: () => this.closeSkillPanel(),
        openList: () => this.openSkillPanel('list'),
        openCreate: () => this.openSkillPanel('create'),
        openDetail: (id) => this.openSkillPanel('detail', id)
      }
    }
  },
  data () {
    return {
      agentInfo: {
        id: null,
        name: '',
        description: '',
        /** 智能体 Logo（相对路径）；为空时展示默认机器人图标 */
        logo: '',
        uniqueKey: '',
        /** 须预声明，Vue2 才能在 created 里赋值后保持响应式，否则 isTrialAgent 可能一直为 false */
        stage: 'official',
        /** 智能体类型：NORMAL 普通 / GENERAL 通用；由 agent-info 合并 */
        agentType: 'NORMAL',
        /** 知识库范围模式：FIXED 固定 / DYNAMIC 动态 */
        scopeMode: 'FIXED',
        /** 通用智能体联网能力位（来自配置） */
        webSearchVisible: null,
        webSearchDefault: null,
        /** 通用智能体单次最多选择知识库数 */
        maxKbIds: null,
        /** 通用智能体是否开放工作模式 */
        workModeEnabled: false,
        /** 通用智能体是否可创建定时任务 */
        scheduleEnabled: false,
        /** 发布页按钮配置 */
        publishButtonText: '',
        publishButtonUrl: '',
        publishButtonVisible: false
      },
      /** 发布页：不可用/无权限/不存在时的友好状态 */
      publicAccessDenied: false,
      publicAccessDeniedMsg: '',
      publicAccessDeniedReason: '',
      publicAccessDeniedTitle: '',
      sessions: [],
      currentSessionId: null,
      /** 当前模式：chat=普通智能体对话；work=工作台（技能/工具/产物） */
      agentMode: 'chat',
      /** 工作模式技能列表（新工作台技能实例） */
      workSkillList: [],
      /** 工作模式当前运行 ID，用于停止时调用 cancel */
      scheduleProposalSyncError: '',
      workRunIds: {},
      /** 上下文手动压缩：压缩后的用量（覆盖圆环显示）；切换会话/新一轮流式收到 context_usage 时清除 */
      compactedUsage: null,
      /** 正在压缩的会话 id 列表（per-session 隔离）：compactingContext 由它 + currentSessionId 派生。
       *  压缩是按会话一一对应的——会话 A 压缩中不应影响切到会话 B 时的圆环/发送可用性。 */
      compactingSessionIds: [],
      /** 从库中加载到的压缩态（session.historySummary 非空）：刷新/切走再切回时前端据此感知"已压缩"，
       *  避免误显示压缩前旧百分比、避免重复触发压缩。撤销时置 false。 */
      historySummaryLoaded: false,
      /** 本次会话加载后是否已收到本轮真实 context_usage：未收到时不回退显示压缩前旧用量 */
      hasFreshUsageThisLoad: false,
      /** 右侧技能面板：本地状态切换，不走路由，避免整页重载 */
      skillPanelOpen: false,
      skillPanelView: 'list',
      skillPanelSkillId: null,
      messages: [],
      inputMessage: '',
      /** 下一条发送按新话题处理（不带上文/working set） */
      newTopicPending: false,
      loading: false,
      loadingStartTime: 0, // 用于保证 loading 最小显示时长
      /** 工作台/任务执行计时用的秒级时钟，仅在存在流式会话时更新 */
      workClockNow: Date.now(),
      workClockTimer: null,
      // 知识库相关（按会话持久化到 Redis，跨浏览器有效）
      knowledgeBases: [],
      selectedKnowledgeIds: [],
      /** 通用智能体知识库三态：ALL 默认全部 / EXPLICIT 显式子集 / NONE 明确空选择 */
      kbSelectionMode: 'ALL',
      /** 通用智能体知识库逐库选择弹层 */
      kbSelectorVisible: false,
      enableKnowledge: true,
      // 智能体知识库策略：kbVisible=是否展示知识库开关；kbDefaultEnabled=开关默认状态（隐藏时 enableKnowledge 被钳到该值）
      kbVisible: true,
      kbDefaultEnabled: true,
      // 句子溯源：创建时绑定的回答模板属性，仅知识库问答时句末渲染「原文」块
      sentenceCiteEnabled: false,
      enableWebSearch: false, // 会话级联网检索开关；默认关，仅用户开启或 Redis 真实记录恢复为开
      templateFillDismissed: false, // 模板填充提示条：注入提示词或手动关闭后置 true，附件清空时重置以再次出现
      // F3 豆包式输入区状态
      composeMenuOpen: false, // 「＋」号下拉菜单（附件/联网）展开
      suggestionFeedbackVisible: false,
      suggestionFeedbackSubmitting: false,
      suggestionFeedbackHistoryLoading: false,
      suggestionFeedbackHistory: [],
      suggestionFeedbackForm: { presetType: 'experience', content: '' },
      // 以下 _ 前缀属性为非响应式内部状态（MediaQuery 引用、Observer、raf、缓存、计数器等），
      // Vue 2 不对 _ 前缀 data 属性做响应式代理（this 上取到 undefined），故不放在 data 里，统一在 created 初始化。
      /** 本次从 Redis 恢复到真实会话偏好（hasSelection=true）时为 true */
      webSearchPreferenceFromRedis: false,
      userManuallyEnabledWebSearch: false, // 仅用户点击智能检索按钮开启时置 true；打 6 分及以上且未主动开启过则自动关闭
      webSearchQuota: null, // { canUse, used, quota, remaining } 登录用户额度
      agentWebSearchEnabled: null, // 当前智能体是否支持联网（按所属部门配置），null=未拉取
      // 附件相关
      attachments: [], // 输入区待发送附件
      /** 当前会话有效对话模型能力（多模态 / OCR 可用性），用于历史 skipped 图片提示 */
      sessionModelCapability: null,
      boundSessionAttachments: [], // 已绑定用户消息的会话附件（用于历史展示）
      uploadUrl: process.env.VUE_APP_BASE_API + '/common/upload',
      // SSE 相关（支持多会话并发流，上一流不中断）
      streamingControllers: {}, // { [sessionId]: AbortController } 每会话一个，互不中断
      currentStreamController: null, // 当前正在进行的流式请求的 AbortController，用于中断时直接引用
      streamingRequestId: 0, // 当前流式请求 ID，用于区分不同请求
      streamingSessionIds: [], // 正在接收流式回答的会话 ID 列表（仅用于是否更新 UI、是否允许发送）
      sessionIdsWithRedDot: [], // 显示红点的会话：有流在推数据即显示，仅当用户点击该会话后红点才消失
      hasMoreMessages: false, // 当前会话是否还有更早消息可加载
      loadingMoreOlder: false, // 是否正在加载更早消息（上滑加载更多）
      currentAiMessageIndex: -1, // 当前正在流式渲染的 AI 消息索引
      // 反馈相关（内联表单）
      feedbackFormMsg: null,
      feedbackFormType: 'like',
      feedbackFormExtraContent: '',
      /** 拉踩可选标签列表（与 DISLIKE_FEEDBACK_TAGS 同步） */
      dislikeFeedbackTagList: DISLIKE_FEEDBACK_TAGS,
      /** 拉踩：已选原因标签（多选） */
      feedbackFormDislikeTags: [],
      /** 试运营内联反馈：1-10 分（低于 6 分须选拉踩原因，与点踩一致） */
      feedbackFormScore: null,
      /** 试运营内联来源：auto=流式结束自动展开(1-10)；like=点赞(6-10)；dislike=拉踩(1-5)；非试运营为 null */
      feedbackFormTrialEntry: null,
      /** 本地反馈状态缓存 key: `${messageId}_${versionOrder}` value: 'like'|'dislike' */
      feedbackStateMap: {},
      /** 试运营：流式结束后已自动展开过内联反馈的消息 id，避免同一轮重复弹出 */
      /** 当前打开内联反馈的消息 id（字符串，与列表项 id 对齐；不依赖 feedbackFormMsg 引用） */
      feedbackFormOpenMessageId: null,
      /** 将当前问答补充录入知识库（TEXT） */
      kbSupplementVisible: false,
      kbSupplementMessageId: null,
      kbSupplementVersionOrder: 0,
      kbSupplementUserQuestion: '',
      kbSupplementInitialRecord: null,
      kbSupplementSelectedKey: '',
      /** 当前用户对助手消息的补充记录 key: messageId_versionOrder */
      kbSupplementMap: {},
      kbSupplementStatsGrouped: emptyKbSupplementStatsGrouped(),
      kbSupplementStatsLoading: false,
      /** 试运营：流结束 loadMessages 后跳过 _finishSessionSwitch 的滚底，避免与反馈框 scrollIntoView 争抢导致乱跳 */
      /** 程序化设置 scrollTop 期间：忽略 handleMessagesScroll 里「上滑则取消跟底」误判，避免先被顶到上面再滚底 */
      // 开启新会话：先选择对话/工作模式
      newSessionModeVisible: false,
      /** 发布页工作模式：右侧技能抽屉 */
      workSkillDrawerVisible: false,
      // 编辑会话标题
      editSessionDialogVisible: false,
      editSessionTitle: '',
      editSessionItem: null,
      // 删除会话确认（el-dialog，与编辑一致）
      deleteConfirmVisible: false,
      deleteConfirmItem: null,
      deleteConfirmSubmitting: false,
      // 发布页注销确认（el-dialog）
      logoutConfirmVisible: false,
      logoutConfirmSubmitting: false,
      // 发布页手机端：会话列表展开状态，默认收起以优先展示聊天
      sidebarVisible: false,
      /** 桌面端：收起左侧会话列表，扩大聊天区 */
      sessionSidebarCollapsed: false,
      /** 无会话时首次发送：正在 createSession，仅阻塞「无会话」发送入口 */
      creatingSessionForChat: false,
      /** 按会话防抖发送（避免 A 流式时误伤 B，亦防同会话连点） */
      lastSendMessageAtBySession: {},
      /** 各会话最后一条消息时间（用于 30 分钟空闲自动新话题） */
      sessionLastActivityAt: {},
      /** 同一次流式请求内 finishStreamForRequest 可能被 references/complete/读流结束 多次调用，去重避免重复 abort+loadMessages */
      createSessionSubmitting: false,
      /** 飞书手机 App 内 H5 语音：JSAPI 鉴权成功后可用 */
      feishuVoiceReady: false,
      feishuVoiceError: '',
      /** 是否飞书手机环境（用于展示麦克风入口） */
      isFeishuMobileEnv: false,
      /** 浏览器是否支持麦克风录音 */
      isBrowserVoiceEnv: false,
      editSessionSubmitting: false,
      feedbackFormSubmitting: false,
      scoreDialogSubmitting: false,
      // 会话切换 loading：等消息和图表渲染完成后再显示，避免卡顿感
      sessionSwitchLoading: false,
      /** 会话切换请求序号：防止连点导致旧请求覆盖新会话 */
      // 注意：_sessionLoadSeq 不放在 data 里——Vue 2 不对 _ 前缀 data 属性做响应式代理，
      // this._sessionLoadSeq 会取到 undefined，++得 NaN，NaN!==NaN 导致 _isSessionLoadStale 永真，接口结果被丢弃。
      // 改在 created 里作为普通实例属性初始化。
      /** 会话视图内存缓存：切回已访问会话时先 instant 展示，再后台刷新（同上，created 初始化）*/
      // 用户上滑看历史时显示「回到底部」按钮
      showScrollToBottom: false,
      // 会话栏滚动条：滚动时为 true，停止后延时置 false（macOS 风格淡出）
      sessionListScrolling: false,
      /** 流式输出时是否自动滚到底：用户主动上滑后置 false，回到底部附近再 true */
      chatStickToBottom: true,
      // 历史消息 content/references 缓存，流式时避免父组件重渲染导致历史 MarkdownPreview 闪烁
      expandedThink: {},
      expandedRefs: {},
      expandedTaskSteps: {},
      expandedWorkSteps: {},
      // 句内溯源「原文」块的展开状态：key = msgId|version|seg|cite
      expandedSentenceCite: {},
      // 电脑端参考文献右侧内联面板（豆包式）；手机端恒为 false，走新标签
      refPanelOpen: false,
      // 面板内多文档标签：每个元素 { id, url, title, docId }，activeRefTabId 为当前激活标签
      refTabs: [],
      activeRefTabId: null,
      // 面板关闭时保持「行布局」到滑出动画结束，避免在 leave 期间面板塌回聊天区下方
      refPanelClosing: false,
      // 三栏可拖拽宽度：会话列表宽、参考面板宽；拖拽时记录起点供 mousemove 计算
      sidebarWidthPx: 260,
      refPanelWidthPx: 440,
      dragMode: '',          // '' | 'sidebar' | 'refPanel'
      dragStartX: 0,
      dragStartWidth: 0,
      dragAreaWidth: 0,      // 拖拽起点时的聊天区宽度，用于 clamp，避免拖拽中反复测量导致抖动
      // 流式 50ms 节流，避免浏览器卡顿
      streamChunkBuffer: '',
      streamFlushTimer: null,
      /** 思考链 SSE 合并节流（仍走 MarkdownPreview，保留表格/图） */
      thinkChunkBuffer: '',
      thinkFlushTimer: null,
      _thinkFlushAiMsg: null,
      THINK_FLUSH_MS: 80,
      _thinkParseCache: {},
      isDragOver: false, // 拖拽文件到输入区时的视觉反馈
      /** 视口 ≤768px：主输入框用更少行数，降低整块输入区高度 */
      isNarrowViewport: false,
      /** 管理端视口 ≤992px：会话侧栏改抽屉，与平台导航收起断点对齐 */
      isCompactLayout: false,
      // 流程节点回显（方案 A：后端 SSE stage 事件）
      currentStreamStage: null,
      currentStreamStageLabel: null,
      streamStageStartTime: 0,
      // stage 事件队列：后端边跑边推时按真实时序到达；replay 缓冲仍可能在订阅瞬间连发，
      // 用队列 + 最小展示间隔依次轮播，避免节点一闪而过。
      stageQueue: [],
      stageFlushing: false,
      STAGE_MIN_INTERVAL: 280, // 每个中间节点至少展示 ms（边跑边推时后端步骤本身已有间隔）
      // 模板填充：当前字段检索进度（index/total/field/hit）与 retrieval_done 字段命中清单
      currentStageExtra: null,
      currentTemplateFields: [],
      // 任务模式：当前规划步骤列表（task_plan 事件下发）与步骤进度（task_step 事件）
      currentTaskPlan: null,
      copySuccessKey: null,
      copySuccessTimer: null,
      // 试运营打分弹框
      scoreDialogVisible: false,
      scoreDialogTargetMsg: null,
      scoreDialogVersionOrderOverride: null,
      scoreDialogFromRegenerateIntent: false, // 弹框来自点击重新生成被拦截
      scoreDialogRegenerateTargetMsg: null, // 提交反馈后要执行重新生成的目标消息
      scoreDialogScore: null,
      /** 打分弹框：低于 6 分时的拉踩原因（多选，与内联一致） */
      scoreDialogDislikeTags: [],
      scoreDialogExtraContent: '',
      /** 对话目录（TOC）：当前高亮的问答组索引（0 起始；-1 表示暂无） */
      activeTocIndex: -1,
      /** 对话目录：鼠标悬停的问答组索引（用于「问题+三行答案」预览），-1 表示无 */
      tocHoverIndex: -1,
      /** 目录预览浮层相对目录面板顶部的垂直位移（px） */
      tocTipTop: 0,
      /** 聊天区容器宽度：用于判断是否给目录让位（引用面板打开时聊天区变窄则隐藏，避免遮挡） */
      chatAreaWidth: 0
    }
  },
  watch: {
    '$route.query.channelId' () {
      this._initFeishuVoiceIfNeeded()
    },
    '$route.query.uniqueKey' () {
      if (this.isFeishuMobileEnv) {
        this._initFeishuVoiceIfNeeded(true)
      }
    },
    currentSessionId () {
      this._stableContentCache = {}
      this._stableRefsCache = {}
      this._thinkParseCache = {}
      this._messagesScrollPrevTop = null
      this.chatStickToBottom = true
      this.templateFillDismissed = false // 换会话重置模板填充提示条状态
      this._persistAgentChatContext()
      this.loadSessionModelCapability()
    },
    // 附件清空时重置模板填充提示条 dismissed，下次重新上传附件可再次出现
    'attachments.length' (len) {
      if (!len) this.templateFillDismissed = false
    },
    // 仅在存在流式会话时启动秒级时钟，避免空闲页面每秒重渲染
    'streamingSessionIds.length' (len) {
      if (len > 0) {
        this._ensureWorkClock()
      } else {
        this._stopWorkClock()
      }
    },
    scoreDialogVisible (val) {
      if (val) {
        this.scoreDialogScore = null
        this.scoreDialogDislikeTags = []
        this.scoreDialogExtraContent = ''
      }
    },
    scoreDialogScore (v) {
      if (v == null) return
      if (v >= 6) {
        this.scoreDialogDislikeTags = []
      }
    },
    /** 同一路由组件复用时（仅 query 变更）同步 stage，否则仍按上一智能体正式/试运营判断 */
    '$route' (to) {
      if (to.name !== 'agentChat' && to.path !== '/public/chat') return
      // keep-alive 下每个智能体一个实例：非本实例的路由变化直接忽略，避免旧实例重置自身
      if (!this._isRouteForThisInstance(to)) return
      const prevId = this.agentInfo.id
      const prevUniqueKey = this.agentInfo.uniqueKey
      this._syncAgentInfoFromRoute()
      const agentChanged = String(prevId == null ? '' : prevId) !== String(this.agentInfo.id == null ? '' : this.agentInfo.id)
        || String(prevUniqueKey || '') !== String(this.agentInfo.uniqueKey || '')
      if (agentChanged) {
        this._resetForAgentChange()
      }
      this._trialAutoFeedbackOpenedForId = null
    },
    /** 试运营「自动」内联：分数 ≥6 时清空不满意标签（保留可选补充说明）；点赞/拉踩入口不由此清空 */
    feedbackFormScore (v) {
      if (!this.isTrialAgent || v == null || this.feedbackFormTrialEntry !== 'auto') return
      if (v >= 6) {
        this.feedbackFormDislikeTags = []
      }
    },
  },
  computed: {
    /** 历史用户消息中是否存在原图直传（skipped）图片 */
    hasHistoricalSkippedImage () {
      return (this.messages || []).some(m => m && m.role === 'user' && Array.isArray(m.attachments)
        && m.attachments.some(a => a && a.parseStatus === 'skipped'))
    },
    /** 当前选中会话的名称（聊天区顶部标题用） */
    currentSessionTitle () {
      const s = this.sessions.find(x => x.id != null && String(x.id) === String(this.currentSessionId))
      const raw = s ? (s.title || '未命名会话') : (this.agentInfo ? (this.agentInfo.name || '智能体对话') : '智能体对话')
      return raw.length > 20 ? raw.slice(0, 20) + '...' : raw
    },
    /** 当前会话是否正在压缩：由 compactingSessionIds + currentSessionId 派生，per-session 隔离。
     *  切到别的会话时本值自动为 false，不影响其他会话的圆环/发送；切回正在压缩的会话自动恢复 loading。 */
    compactingContext () {
      return this.currentSessionId != null
        && this.compactingSessionIds.indexOf(this.currentSessionId) !== -1
    },
    /** 当前会话上下文用量：压缩后用 compactedUsage 覆盖；否则取最后一条 assistant 消息的 contextUsage。 */
    currentContextUsage () {
      // 手动压缩后的用量优先（压缩/撤销后没有新 assistant 消息，靠它驱动圆环）
      if (this.compactedUsage) return this.compactedUsage
      // 流式进行中：若正在生成的那条 assistant 尚未收到 context_usage 事件，
      // 隐藏进度条，避免显示上一轮的旧值（新话题后旧用量不应残留）。
      // 已压缩态例外：刷新/切回后 compactedUsage 为空，流式中回退显示最近一条 assistant 的用量，
      // 让圆环保持数值（而非对勾占位）——压缩后用户提问，进度条应显示数值，不要一直卡对勾。
      // context_usage 事件在流式结束才发，若此处返回 null，整个流式期间都会显示对勾。
      if (this.isCurrentSessionStreaming && this.currentAiMessageIndex >= 0) {
        const cur = this.messages[this.currentAiMessageIndex]
        if (cur && cur.role === 'assistant' && !cur.contextUsage && !this.isCompactedState) {
          return null
        }
      }
      for (let i = this.messages.length - 1; i >= 0; i--) {
        const m = this.messages[i]
        if (m.role === 'assistant' && m.contextUsage) return m.contextUsage
      }
      return null
    },
    /** 是否处于已压缩态：本次压缩(compactedUsage) 或 从库加载到的压缩标记(historySummaryLoaded) */
    isCompactedState () {
      return !!this.compactedUsage || this.historySummaryLoaded
    },
    /** 圆环是否可点击：
     *  - 压缩中 → 可点（=中断）
     *  - 未压缩 ≥50% → 可点（=开始压缩）
     *  - 已压缩且占用再次涨到 ≥50% → 可点（=再次压缩；压缩过的会话继续提问后上下文会涨回来）
     *  - 已压缩但占用仍低（刚压完） → 不可点（防误触撤销，此时圆环显示对勾/低百分比）
     *  流式进行中一律不可点。 */
    canToggleCompact () {
      if (this.isWorkMode) return false
      if (this.isCurrentSessionStreaming) return false
      if (this.compactingContext) return true // 压缩中点击=中断
      const u = this.currentContextUsage
      return !!(u && u.percent >= 50) // 已压缩态只要再次 ≥50% 也能点（再次压缩），未压缩 ≥50% 同理
    },
    /** 上下文用量 hover 提示：按压缩状态分流 */
    ctxUsageTooltip () {
      if (this.isWorkMode) {
        const usage = this.currentContextUsage
        if (!usage) return ''
        return `${this.formatChars(usage.usedChars)} / ${this.formatChars(usage.maxChars)} · ~${usage.usedTokens} token`
      }
      if (this.compactingContext) {
        const u = this.currentContextUsage
        const base = u ? `${this.formatChars(u.usedChars)} / ${this.formatChars(u.maxChars)} · ~${u.usedTokens} token` : ''
        return base + '（点击中断，恢复压缩前）'
      }
      if (this.isCompactedState) {
        const u = this.currentContextUsage
        if (u) {
          const base = `${this.formatChars(u.usedChars)} / ${this.formatChars(u.maxChars)} · ~${u.usedTokens} token`
          // 已压缩态：占用再次涨到≥50%可再次压缩；否则提示已压缩、继续提问即可
          return u.percent >= 50 ? '已压缩 · ' + base + '（点击再次压缩）' : '已压缩 · ' + base + '（直接提问继续对话）'
        }
        return '已压缩（直接提问继续对话）'
      }
      const u = this.currentContextUsage
      if (!u) return ''
      const base = `${this.formatChars(u.usedChars)} / ${this.formatChars(u.maxChars)} · ~${u.usedTokens} token`
      return u.percent >= 50 ? base + '（点击压缩到 10% 以内）' : base + '（达 50% 可压缩）'
    },
    /** 圆环进度 dash-array：周长约 100，按 percent 留出填充段与空白段 */
    ringDashArray () {
      const p = this.currentContextUsage ? this.currentContextUsage.percent : 0
      return `${p} 100`
    },
    /** 飞书 App 或支持 getUserMedia 的浏览器展示麦克风 */
    showVoiceInputButton () {
      return this.isFeishuMobileEnv || this.isBrowserVoiceEnv
    },
    /** 输入框是否有非空文字（控制发送/语音按钮在同一位置切换） */
    hasInputText () {
      return !!(this.inputMessage || '').trim()
    },
    voiceInputReady () {
      if (this.isFeishuMobileEnv) return this.feishuVoiceReady
      return this.isBrowserVoiceEnv
    },
    isPublicPage () {
      return this.$route.path === '/public/chat'
    },
    /** 智能体 Logo 地址：上传后拼 API 基础路径，未设置时为空（展示默认图标） */
    agentLogoSrc () {
      const logo = this.agentInfo && this.agentInfo.logo
      return logo ? resolveResourceUrl(logo) : ''
    },
    isLoggedIn () {
      return !!getToken()
    },
    /** 是否通用智能体：决定通用态分支、三态知识库与入口隐藏 */
    isGeneralAgent () {
      return !!(this.agentInfo && this.agentInfo.agentType === 'GENERAL')
    },
    /** 逐库选择弹层：按一级目录分组 */
    kbGroups () {
      const groups = new Map()
      for (const kb of (this.knowledgeBases || [])) {
        const key = kb.parentId != null ? String(kb.parentId) : '__root'
        if (!groups.has(key)) {
          groups.set(key, { key, parentName: kb.parentName || '未分组', items: [] })
        }
        groups.get(key).items.push(kb)
      }
      return Array.from(groups.values())
    },
    /** 是否已选中全部可访问库 */
    kbAllSelected () {
      const all = this._allBoundKnowledgeIds()
      return all.length > 0 && (this.selectedKnowledgeIds || []).length === all.length
    },
    /** 发布页通用智能体：知识库固定使用全部可访问库；超过 maxKbIds 时只保留前 N 个 */
    publicKbCapInfo () {
      if (!this.isPublicPage || !this.isGeneralAgent || !this.enableKnowledge) return null
      const total = this._allBoundKnowledgeIds().length
      const max = Number(this.agentInfo.maxKbIds)
      const cap = Number.isFinite(max) && max > 0 ? Math.floor(max) : 0
      return {
        total,
        cap,
        truncated: cap > 0 && total > cap
      }
    },
    /** 工作台/工作模式：普通智能体用 know:workbench:use；GENERAL 用工作模式开关 + know:general:work */
    /** 发布页侧栏底部按钮：仅发布页、已开启显示且名称与地址都非空时渲染 */
    showPublishButton () {
      if (!this.isPublicPage || this.agentInfo.publishButtonVisible !== true) return false
      return !!(String(this.agentInfo.publishButtonText || '').trim()
        && String(this.agentInfo.publishButtonUrl || '').trim())
    },
    canUseWorkbench () {
      if (this.isGeneralAgent) {
        return this.isLoggedIn && !!this.agentInfo.workModeEnabled
          && checkPermi(['know:general:work'])
      }
      return this.isLoggedIn && checkPermi(['know:workbench:use'])
    },
    canSubmitSuggestionFeedback () {
      return !!(this.agentInfo && this.agentInfo.id) && (!this.isPublicPage || this.isLoggedIn)
    },
    suggestionFeedbackMenuTitle () {
      if (!(this.agentInfo && this.agentInfo.id)) return '请先选择智能体'
      if (this.isPublicPage && !this.isLoggedIn) return '需登录后反馈'
      return '对智能体提出建议反馈'
    },
    /** 当前用户标识（发布页已登录，用用户名；与 know/chat 一致） */
    currentUserKey () {
      return (this.$store && this.$store.state && this.$store.state.user && this.$store.state.user.name) || ''
    },
    currentChatApi () {
      return this.isPublicPage ? publicChatApi : chatApi
    },
    /** 当前是否工作模式；公开页已登录且具备工作台权限时同样可用 */
    isWorkMode () {
      return this.agentMode === 'work' && this.canUseWorkbench
    },
    /** 当前会话是否定时任务会话（用于标题模式徽标） */
    isScheduleSession () {
      if (this.currentScheduleTask) return true
      const session = this.sessions.find(
        item => String(item.id) === String(this.currentSessionId)
      )
      return !!(session && session.source === 'schedule')
    },
    /** 当前定时会话的执行模式：chat/work；非定时会话为空 */
    currentScheduleMode () {
      if (this.currentScheduleTask && this.currentScheduleTask.mode) {
        return this.currentScheduleTask.mode
      }
      const session = this.sessions.find(
        item => String(item.id) === String(this.currentSessionId)
      )
      if (!session || session.source !== 'schedule') return ''
      const task = this.scheduleTasks.find(
        item => String(item.sessionId) === String(session.id)
      )
      return task && task.mode ? task.mode : 'chat'
    },
    scheduleModeBadgeText () {
      if (this.isScheduleSession) {
        return this.currentScheduleMode === 'work' ? '定时 · 工作' : '定时'
      }
      return this.isWorkMode ? '工作' : '对话'
    },

    /** 会话/消息读取按模式切换；附件、知识库、反馈等仍走 currentChatApi */
    currentModeApi () {
      return this.isWorkMode ? workbenchChatApi : this.currentChatApi
    },
    /** 右侧技能面板是否展示（仅本地 state，不依赖路由） */
    skillPanelActive () {
      return this.skillPanelOpen
    },
    skillPanelMounted () {
      return this.skillPanelOpen
    },
    streamUrl () {
      const base = process.env.VUE_APP_BASE_API || ''
      return this.isPublicPage ? base + '/public/chat/stream' : base + '/know/chat/stream'
    },
    /** 上下文高占用提示：≥80%、非流式、非压缩中时引导新建会话/触发新话题/压缩上下文。
     *  已压缩态也保留引导——压缩后继续提问上下文会涨回来，达到80%仍可再次压缩。 */
    showContextHighTip () {
      if (!this.currentSessionId) return false
      if (this.isCurrentSessionStreaming) return false
      if (this.compactingContext) return false
      const u = this.currentContextUsage
      return !!(u && u.percent >= 80)
    },
    /** 是否有任意选中项回显标签，决定输入框 has-compose-tag 收窄（上方仅保留「新话题」回显） */
    hasAnyActiveEchoTag () {
      return false
    },
    /** 模板填充提示条是否显示：有附件 + 开知识库 + 未被关闭/注入过 */
    showTemplateFillHint () {
      return !!this.attachments
        && this.attachments.length > 0
        && !!this.enableKnowledge
        && !this.templateFillDismissed
    },
    regenerateStreamUrl () {
      const base = process.env.VUE_APP_BASE_API || ''
      return this.isPublicPage ? base + '/public/chat' : base + '/know/chat'
    },
    /** 通用智能体：webSearchVisible=false 时直接隐藏联网入口；普通智能体保持原展示逻辑 */
    showWebSearchEntry () {
      if (this.isGeneralAgent) return !!this.agentInfo.webSearchVisible
      return true
    },
    /** 智能检索是否禁用：智能体所属部门未开启、用户部门未启用/超限、或未拉取完成时置灰 */
    webSearchDisabled () {
      if (this.agentWebSearchEnabled === false) return true // 智能体所属部门未开启联网
      if (this.agentInfo.id && this.agentWebSearchEnabled === null && !this.isPublicPage) return true // 有智能体 id 但 AgentFlags 未返回前先置灰
      if (!this.isPublicPage && !this.webSearchQuota) return true // 管理端未拉取到额度时先置灰
      if (!this.webSearchQuota) return false // 公开页未拉取额度时由后端校验
      return !this.webSearchQuota.canUse
    },
    webSearchDisabledTip () {
      if (this.agentWebSearchEnabled === false) return '该智能体所属部门暂未开启联网检索'
      if (!this.webSearchQuota) return ''
      if (!this.webSearchQuota.canUse) {
        return this.webSearchQuota.reason || '您所在部门暂未开启联网检索'
      }
      if (this.webSearchQuota.remaining !== undefined && this.webSearchQuota.remaining <= 0) {
        return '本月联网检索次数已用完'
      }
      return ''
    },
    /** 联网检索剩余次数回显文本：quota===0 表示不限，否则显示剩余次数；额度未拉取或部门未开启时为空 */
    webSearchQuotaLabel () {
      if (this.agentWebSearchEnabled !== true) return ''
      if (!this.webSearchQuota) return ''
      if (this.webSearchQuota.quota === 0) return '不限'
      const r = this.webSearchQuota.remaining != null ? this.webSearchQuota.remaining : 0
      return r + '次'
    },
    /** 点赞表单可提交：不再使用标签，可直接提交（文字选填） */
    canSubmitLikeFeedback () {
      return true
    },
    /** 拉踩：至少选一项内置原因；选「其他」须填写具体说明（补充说明否则选填） */
    canSubmitDislikeFeedback () {
      const tags = this.feedbackFormDislikeTags
      if (!tags || tags.length === 0) return false
      if (tags.includes('其他')) {
        return !!(this.feedbackFormExtraContent || '').trim()
      }
      return true
    },
    /** 强反馈弹框：不满意须选内置原因；选「其他」须填具体说明；补充说明否则选填 */
    canSubmitScoreDialogFeedback () {
      if (this.scoreDialogScore === null) return false
      if (this.scoreDialogScore >= 6) return true
      const tags = this.scoreDialogDislikeTags
      if (!tags.length) return false
      if (tags.includes('其他')) {
        return !!(this.scoreDialogExtraContent || '').trim()
      }
      return true
    },
    /** 强反馈弹框不满意侧：补充说明占位（选「其他」时必填具体说明） */
    scoreDialogDislikeTextareaPlaceholder () {
      if (this.scoreDialogDislikeTags.includes('其他')) {
        return '请填写具体说明（必填）'
      }
      return '补充说明（选填）'
    },
    /** 试运营：自动展开 1-10；点赞 6-10；拉踩 1-5；非试运营同原逻辑 */
    trialInlineScoreOptions () {
      if (this.isTrialAgent) {
        if (this.feedbackFormTrialEntry === 'auto') {
          return [1, 2, 3, 4, 5, 6, 7, 8, 9, 10]
        }
        if (this.feedbackFormTrialEntry === 'like') {
          return [6, 7, 8, 9, 10]
        }
        if (this.feedbackFormTrialEntry === 'dislike') {
          return [1, 2, 3, 4, 5]
        }
        return [1, 2, 3, 4, 5, 6, 7, 8, 9, 10]
      }
      if (this.feedbackFormType === 'like') {
        return [6, 7, 8, 9, 10]
      }
      return [1, 2, 3, 4, 5]
    },
    trialTrialScoreHint () {
      if (!this.isTrialAgent) return '请评分'
      if (this.feedbackFormTrialEntry === 'like') return '请评分（6-10）'
      if (this.feedbackFormTrialEntry === 'dislike') return '请评分（1-5）'
      // 流结束自动划出：与赞/踩映射一致（<6 视为拉踩侧，≥6 视为赞侧）
      if (this.feedbackFormTrialEntry === 'auto') {
        return '请评分（1-10），6分及以上为满意，6分以下为不满意'
      }
      return '请评分（1-10）'
    },
    /** 试运营：自动且低于 6 分、或点拉踩时展示与拉踩一致的原因标签 */
    trialFeedbackShowDislikeBlock () {
      if (!this.isTrialAgent) {
        return this.feedbackFormType === 'dislike'
      }
      if (this.feedbackFormTrialEntry === 'auto') {
        return this.feedbackFormScore !== null && this.feedbackFormScore < 6
      }
      if (this.feedbackFormTrialEntry === 'dislike') {
        return true
      }
      return false
    },
    trialInlineFeedbackTitle () {
      if (!this.isTrialAgent) return ''
      if (this.feedbackFormTrialEntry === 'like') {
        if (this.feedbackFormScore === null) return '点赞评分（6-10）'
        return '你觉得什么让你满意？'
      }
      if (this.feedbackFormTrialEntry === 'dislike') {
        return '请填写拉踩原因（1-5）'
      }
      if (this.feedbackFormScore === null) return '满意度评分（1-10）'
      if (this.feedbackFormScore < 6) return '不满意请说明原因'
      return '你觉得什么让你满意？'
    },
    /** 点赞/满意侧展示想法；不满意侧始终展示补充说明（选填），选「其他」时该框为必填具体说明 */
    trialFeedbackShowOptionalTextarea () {
      if (!this.isTrialAgent) {
        return this.feedbackFormType === 'like' || this.feedbackFormType === 'dislike'
      }
      if (this.feedbackFormTrialEntry === 'auto') {
        return this.feedbackFormScore !== null
      }
      if (this.feedbackFormTrialEntry === 'like') {
        return true
      }
      if (this.feedbackFormTrialEntry === 'dislike') {
        return true
      }
      return false
    },
    inlineFeedbackTextareaRequired () {
      if (!this.isTrialAgent) {
        return this.feedbackFormType === 'dislike' && this.feedbackFormDislikeTags.includes('其他')
      }
      if (this.feedbackFormTrialEntry === 'auto') {
        return this.feedbackFormScore != null && this.feedbackFormScore < 6 && this.feedbackFormDislikeTags.includes('其他')
      }
      return this.feedbackFormTrialEntry === 'dislike' && this.feedbackFormDislikeTags.includes('其他')
    },
    trialFeedbackTextareaPlaceholder () {
      if (!this.isTrialAgent) {
        if (this.feedbackFormType === 'like') return '请直接输入你的想法（可选）'
        if (this.feedbackFormType === 'dislike') {
          return this.feedbackFormDislikeTags.includes('其他')
            ? '请填写具体说明（必填）'
            : '补充说明（选填）'
        }
        return ''
      }
      if (this.feedbackFormTrialEntry === 'like') {
        return '请直接输入你的想法（可选）'
      }
      if (this.feedbackFormTrialEntry === 'dislike') {
        return this.feedbackFormDislikeTags.includes('其他')
          ? '请填写具体说明（必填）'
          : '补充说明（选填）'
      }
      if (this.feedbackFormTrialEntry === 'auto') {
        if (this.feedbackFormScore === null) return ''
        if (this.feedbackFormScore >= 6) return '请直接输入你的想法（可选）'
        return this.feedbackFormDislikeTags.includes('其他')
          ? '请填写具体说明（必填）'
          : '补充说明（选填）'
      }
      return '请直接输入你的想法（可选）'
    },
    /**
     * 内联反馈提交：试运营自动=1-10 映射赞踩；点赞=6-10；拉踩=1-5+标签
     */
    canSubmitInlineFeedback () {
      if (this.isTrialAgent) {
        if (this.feedbackFormScore === null) return false
        const s = this.feedbackFormScore
        if (this.feedbackFormTrialEntry === 'auto') {
          if (s < 6) return this.canSubmitDislikeFeedback
          return true
        }
        if (this.feedbackFormTrialEntry === 'like') {
          return s >= 6 && s <= 10
        }
        if (this.feedbackFormTrialEntry === 'dislike') {
          return s >= 1 && s <= 5 && this.canSubmitDislikeFeedback
        }
        return false
      }
      return this.feedbackFormType === 'like' ? this.canSubmitLikeFeedback : this.canSubmitDislikeFeedback
    },
    /** 当前会话是否正在接收流（用于中断按钮、typing 显示） */
    isCurrentSessionStreaming () {
      return this.currentSessionId != null && this.streamingSessionIds.indexOf(this.currentSessionId) !== -1
    },
    /** 当前查看的会话是否暂不可发（本会话正在流式 / 正在创建首个会话） */
    isCurrentSessionSendBusy () {
      if (this.creatingSessionForChat) return true
      const sid = this.currentSessionId
      if (!sid) return false
      return this.streamingSessionIds.indexOf(sid) !== -1
        || this.isScheduleRunningForCurrentSession
    },
    /** 输入区附件未全部解析成功时禁止发送 */
    isAttachmentBlockingSend () {
      return hasUnreadyAttachments(this.attachments)
    },
    attachmentSendBlockHint () {
      return getAttachmentSendBlockMessage(this.attachments)
    },
    isSendActionDisabled () {
      return this.isCurrentSessionSendBusy || this.isAttachmentBlockingSend || this.compactingContext
    },
    /** 发送按钮 title：压缩中/附件阻塞/默认 */
    sendButtonTitle () {
      if (this.compactingContext) return '上下文压缩中，请稍候'
      if (this.isScheduleRunningForCurrentSession) return '定时任务执行中，请稍候'
      return this.attachmentSendBlockHint || '发送'
    },
    /** 仅当前查看的会话在流式回答时可中断（避免其他会话后台流式时误显「中断」、无法发送） */
    canAbortStream () {
      return this.isCurrentSessionStreaming
    },
    /** 试运营智能体（需强制打分） */
    isTrialAgent () {
      return normalizeAgentStage(this.agentInfo.stage) === 'trial'
    },
    /** 上一条 AI 回复且尚未评价（需弹框打分）；多版本时始终针对最新版本（versionOrder 0）反馈 */
    lastAssistantMessageNeedsFeedback () {
      if (this.isCurrentSessionStreaming) return null
      const last = [...this.messages].reverse().find(m => m.role === 'assistant')
      if (!last) return null
      // 最新版本已评价的，不再弹框（多版本时仍只看最新版本是否有反馈）
      if (this._latestVersionHasFeedback(last)) return null
      if (!last.id && !(last.content && String(last.content).trim())) return null
      return last
    },
    /** 发送前需先完成打分 */
    requiresFeedbackBeforeSend () {
      return this.isTrialAgent && !!this.lastAssistantMessageNeedsFeedback
    },
    /** 回复框内展示的流程节点文案（方案 A 优先，方案 B 时间兜底） */
    displayStreamStageLabel () {
      if (this.currentStreamStage) {
        const label = this.currentStreamStageLabel || STAGE_LABELS[this.currentStreamStage]
        return (label || this.currentStreamStage) + '...'
      }
      return ''
    },
    uploadHeaders() {
      return {
        Authorization: 'Bearer ' + getToken()
      }
    },
    mainChatTextareaRows () {
      return this.isNarrowViewport ? 2 : 1
    },
    mainChatTextareaAutosize () {
      return this.isNarrowViewport
        ? { minRows: 2, maxRows: 6 }
        : { minRows: 1, maxRows: 5 }
    },
    /** 会话按「置顶 / 今天 / 年月」分组（组内按已排序的 this.sessions 顺序保留） */
    sessionGroups () {
      const now = new Date()
      const pinned = []
      const today = []
      const monthMap = new Map() // 'YYYY-MM' -> { key, label, items }
      const ensureMonth = (key, label) => {
        if (!monthMap.has(key)) monthMap.set(key, { key, label, items: [] })
        return monthMap.get(key)
      }
      for (const s of this.sessions) {
        if (s.isTop) { pinned.push(s); continue }
        const gt = s.updateTime || s.createTime
        if (!gt) {
          ensureMonth('__earlier', '更早').items.push(s)
          continue
        }
        const d = new Date(gt)
        if (isNaN(d.getTime())) {
          ensureMonth('__earlier', '更早').items.push(s)
          continue
        }
        if (this._isSameDay(d, now)) { today.push(s); continue }
        const key = d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0')
        ensureMonth(key, d.getFullYear() + '年' + (d.getMonth() + 1) + '月').items.push(s)
      }
      const groups = []
      if (pinned.length) groups.push({ key: 'pinned', label: '置顶', items: pinned })
      if (today.length) groups.push({ key: 'today', label: '今天', items: today })
      const months = [...monthMap.values()]
      months.sort((a, b) => {
        if (a.key === '__earlier') return 1
        if (b.key === '__earlier') return -1
        return b.key.localeCompare(a.key)
      })
      groups.push(...months)
      return groups
    },
    /** 会话侧栏以抽屉展示（管理端 ≤992px；发布页 ≤768px） */
    useDrawerSidebar () {
      if (!this.isPublicPage && this.isCompactLayout) return true
      return !!(this.isPublicPage && this.isNarrowViewport)
    },
    showKbSupplementStatsBar () {
      if (!this.knowledgeBases || !this.knowledgeBases.length) return false
      if (this.isPublicPage && !getToken()) return false
      return !!(this.agentInfo && this.agentInfo.id)
    },
    kbSupplementQuestionOptions () {
      return buildKbSupplementQuestionOptions(
        this.messages,
        this.kbSupplementMap,
        (msg) => this.getVersionOrderForFeedback(msg),
        this.currentSessionId
      )
    },
    kbSupplementAgentRejectedCount () {
      const agent = (this.kbSupplementStatsGrouped && this.kbSupplementStatsGrouped.agent) || {}
      return Number(agent.rejectedCount) || 0
    },
    /** 当前会话补充录入已驳回条数（输入栏「补充录入」角标） */
    kbSupplementSessionRejectedCount () {
      if (this.currentSessionId == null) return 0
      const s = getKbSupplementStatsForSession(this.kbSupplementStatsGrouped, this.currentSessionId)
      return Number(s.rejectedCount) || 0
    },
    hasKbSupplementProcessing () {
      return Object.values(this.kbSupplementMap || {}).some(
        r => r && r.submitted && r.documentStatus === 'processing'
      )
    },
    showSlashMenu () {
      if (this.messages.length === 0 || this.isCurrentSessionStreaming || this.newTopicPending) {
        return false
      }
      return shouldShowSlashMenu(this.inputMessage)
    },
    mainChatPlaceholder () {
      if (this.compactingContext) {
        return '上下文压缩中，约需 1～2 分钟，完成后自动恢复…'
      }
      if (this.newTopicPending) {
        return '输入新问题…'
      }
      if (this.messages.length > 0) {
        return this.isNarrowViewport ? '发消息' : '发消息，输入 / 可切换新话题'
      }
      return '发消息'
    },
    chatInputWrapperClasses () {
      return {
        'is-drag-over': this.isDragOver && this.currentSessionId
      }
    },
    /** 对话目录：一组问答（一条用户提问 + 其后的首个助手回答）对应一个目录项 */
    tocGroups () {
      const msgs = this.messages || []
      const groups = []
      for (let i = 0; i < msgs.length; i++) {
        const msg = msgs[i]
        if (!msg || msg.role !== 'user') continue
        let answer = ''
        for (let j = i + 1; j < msgs.length; j++) {
          const m2 = msgs[j]
          if (!m2) continue
          if (m2.role === 'user') break
          if (m2.role === 'assistant') {
            const displayed = this.getDisplayContent(m2) || m2.content || ''
            answer = this._tocPlainText(this.parseThinkBlocks(displayed).mainContent)
            break
          }
        }
        groups.push({
          globalIndex: groups.length,
          userIndex: i,
          question: this._tocPlainText(msg.content || ''),
          answer
        })
      }
      return groups
    },
    /** 与 messages 对齐的数组：用户消息 → 所在目录组索引；其余为 null（用于给消息 DOM 打 data-toc-index 锚点） */
    tocIndexByMessage () {
      const msgs = this.messages || []
      const arr = new Array(msgs.length)
      let idx = 0
      for (let i = 0; i < msgs.length; i++) {
        const m = msgs[i]
        arr[i] = (m && m.role === 'user') ? idx++ : null
      }
      return arr
    },
    /** 目录预览：当前悬停的问答组 */
    tocHoverGroup () {
      const idx = this.tocHoverIndex
      if (idx < 0) return null
      return this.tocGroups[idx] || null
    },
    /** 是否显示对话目录：仅桌面端 + 有会话 + 聊天区不太窄 + 已有问答组（引用面板打开导致过窄时隐藏，避免遮挡正文） */
    showChatToc () {
      return !this.isNarrowViewport && !!this.currentSessionId && this.chatAreaWidth >= 480 && this.tocGroups.length > 0
    }
  },
  mounted () {
    this._onChatPageVisibleRefresh = this._onChatPageVisibleRefresh.bind(this)
    this._bindGlobalChatListeners()
    this._setupChatInputViewportMql()
    this._setupCompactLayoutMql()
    if (this.streamingSessionIds.length > 0) {
      this._ensureWorkClock()
    }
    // 对话目录：观察聊天区宽度变化（引用面板开合/拖拽改宽/会话栏收起）决定是否显示目录
    this._chatAreaObserver = null
    if (typeof ResizeObserver !== 'undefined') {
      this._chatAreaObserver = new ResizeObserver(() => this._syncChatAreaWidth())
    }
    this.$nextTick(() => {
      this._resizeMainChatTextarea()
      this._syncChatAreaWidth()
      if (this._chatAreaObserver && this.$refs.chatArea) {
        this._chatAreaObserver.observe(this.$refs.chatArea)
      }
    })
  },
  async created () {
    this.isFeishuMobileEnv = isFeishuMobileApp()
    this.isBrowserVoiceEnv = isBrowserVoiceSupported()
    // _ 前缀的实例属性 Vue 2 不做响应式代理，必须手动初始化（非响应式计数器/缓存本就无需响应式）
    this._sessionLoadSeq = 0
    this._isActivated = false
    this._activeRunPollTimer = null
    this._activeRunSessionId = null
    this._activeRunEventSeq = 0
    // 按会话维护当前/最近一次运行的耗时状态，避免切换会话时依赖全局消息索引
    this._sessionRunState = {}
    this._refTabSeq = 0 // 参考面板标签自增 id 计数器
    if (this._sessionViewCache == null) this._sessionViewCache = {}
    if (this._scheduleProposalCache == null) this._scheduleProposalCache = {}
    this._kbRefreshTimer = null
    this._sessionListScrollTimer = null
    this._messagesScrollRaf = null
    this._stickScrollRaf = null
    this._programmaticScrollLock = false
    this._messagesScrollPrevTop = null
    // 对话目录：预览隐藏缓冲定时器
    this._tocTipHideTimer = null
    // 压缩：本实例发起、axios 在途的会话 id 集合。与"重进恢复的压缩"区分：    // 本实例发起的靠 axios 回调收敛；重进恢复的（session.compacting=true，无在途 axios）靠轮询收敛。
    if (!this._compactInFlight) this._compactInFlight = new Set()
    // 压缩完成轮询定时器 + 起始时间（超时兜底）
    this._compactPollTimer = null
    this._compactPollStartedAt = 0
    /* 须在首屏渲染前同步窄屏状态：否则 el-input 首次 autosize 按桌面 minRows 计算，且 Element 不会在 autosize 变更时重算高度 */
    this._setupChatInputViewportMql()
    this._setupCompactLayoutMql()
    this._syncAgentInfoFromRoute()
    // 路由无 query 时（直接访问/刷新书签），从 sessionStorage 恢复上次聊天上下文，否则 fetchSessions 会因缺 id/uniqueKey 直接 return，页面停在 loading
    if (!this.agentInfo.id && !this.agentInfo.uniqueKey) {
      const last = loadAgentChatLastContext()
      if (last) {
        this.agentInfo.id = last.id
        this.agentInfo.uniqueKey = last.uniqueKey
        this.agentInfo.name = last.name || ''
        this.agentInfo.description = last.description || ''
        this.agentInfo.stage = last.stage || 'official'
        this.kbVisible = last.kbVisible != null ? !!last.kbVisible : true
        this.kbDefaultEnabled = last.kbDefaultEnabled != null ? !!last.kbDefaultEnabled : true
        this.sentenceCiteEnabled = last.sentenceCiteEnabled != null ? !!last.sentenceCiteEnabled : false
      }
    }

    // 管理端：从 agent-info 补齐 agentType/联网/工作模式能力位；普通未发布智能体失败时保持 NORMAL
    if (!this.isPublicPage && this.agentInfo.uniqueKey === 'general_kb') {
      if (!await this.checkGeneralChat()) return
    } else if (!this.isPublicPage && this.agentInfo.uniqueKey) {
      try {
        const res = await publicChatApi.getAgentInfo(this.agentInfo.uniqueKey, { skipErrorHandler: true })
        if (res && res.code === 200 && res.data && res.data.available !== false) {
          this._applyAgentInfoPayload(res.data)
        }
      } catch (e) {}
    }

    // 发布页已登录，userKey 使用用户名（在 currentUserKey 中）
    if (this.isPublicPage) {
      // 发布页强反馈：若 URL 无 stage，从后端拉取 agent 信息以获取 stage
      if (this.agentInfo.uniqueKey) {
        try {
          const res = await publicChatApi.getAgentInfo(this.agentInfo.uniqueKey, { skipErrorHandler: true })
          const data = res && res.code === 200 ? res.data : null
          if (data && data.available !== false) {
            this.publicAccessDenied = false
            this.publicAccessDeniedReason = ''
            this.publicAccessDeniedTitle = ''
            this.publicAccessDeniedMsg = ''
            this._applyAgentInfoPayload(data)
          } else if (data && data.available === false) {
            this._applyPublicUnavailable(data.reason)
            return
          } else {
            // 兼容旧后端：不再展示原始“无法访问”
            this._applyPublicUnavailable('UNAVAILABLE')
            return
          }
        } catch (e) {
          // 网络或旧后端异常：统一友好状态，不展示“无法访问”
          this._applyPublicUnavailable('UNAVAILABLE')
          return
        }
      }
    }
    // 管理端 /agentChat：stage 等以路由 query 为准（从智能体管理「访问」带入），不请求 /know/chat/agent/{uniqueKey}
    this._absorbSkillPanelFromRoute()
    this.fetchSessions()
    this.fetchKnowledgeBases()
    this._initFeishuVoiceIfNeeded()
  },
  activated () {
    this._isActivated = true
    // keep-alive 回来立即校准时钟：离开期间定时器跳过了更新，
    // 不先刷新 workClockNow 会短暂显示切走前的耗时。
    if (this.streamingSessionIds.length > 0) {
      this.workClockNow = Date.now()
      this._ensureWorkClock()
      if (this.currentSessionId && !this.messages.length) {
        this._applyRunStatePlaceholder(this.currentSessionId)
      }
    }
    // 重新查询当前会话是否有运行中的任务（刷新、切智能体回来）
    if (this.currentSessionId) {
      this._syncActiveRun(this.currentSessionId)
    }
    this._bindGlobalChatListeners()
    this.refreshKbSupplementStats()
    this._scheduleKnowledgeBasesRefresh()
    if (this.isCurrentSessionStreaming) {
      this.$nextTick(() => this._scrollSessionToEnd(true))
    }
    // keep-alive 回来：若离开期间后端压缩已完成，此处拉一次列表收敛；若仍在压则启动轮询
    this._syncCompactingPoll()
  },
  deactivated () {
    // keep-alive 切走：停轮询/全局监听并暂停媒体，但不 abort 流式 SSE（后台继续生成，回来可接着看）
    this._isActivated = false
    this._stopActiveRunPoll()
    this.workSkillDrawerVisible = false
    this._unbindGlobalChatListeners()
    this._pauseInstanceMedia()
    this.stopKbSupplementStatusPoll()
    this.stopCompactingPoll()
  },
  beforeDestroy () {
    this._stopWorkClock()
    this._stopActiveRunPoll()
    if (this._workImageObjectUrls && this._workImageObjectUrls.length) {
      this._workImageObjectUrls.forEach(url => {
        try { URL.revokeObjectURL(url) } catch (e) {}
      })
      this._workImageObjectUrls = []
    }
    // 清理三栏拖拽的 window 级监听，避免组件销毁后仍触发 mousemove
    window.removeEventListener('mousemove', this._onDragMove)
    window.removeEventListener('mouseup', this._onDragEnd)
    if (this._chatAreaObserver) {
      this._chatAreaObserver.disconnect()
      this._chatAreaObserver = null
    }
    if (this._tocTipHideTimer) {
      clearTimeout(this._tocTipHideTimer)
      this._tocTipHideTimer = null
    }
    document.body.style.userSelect = ''
    document.body.style.cursor = ''
    if (this._messagesScrollRaf != null) {
      cancelAnimationFrame(this._messagesScrollRaf)
      this._messagesScrollRaf = null
    }
    if (this._stickScrollRaf != null) {
      cancelAnimationFrame(this._stickScrollRaf)
      this._stickScrollRaf = null
    }
    if (this._chatInputMql && this._syncChatInputViewport) {
      if (this._chatInputMql.removeEventListener) {
        this._chatInputMql.removeEventListener('change', this._syncChatInputViewport)
      } else if (this._chatInputMql.removeListener) {
        this._chatInputMql.removeListener(this._syncChatInputViewport)
      }
    }
    this._chatInputMql = null
    this._syncChatInputViewport = null
    if (this._compactLayoutMql && this._syncCompactLayout) {
      if (this._compactLayoutMql.removeEventListener) {
        this._compactLayoutMql.removeEventListener('change', this._syncCompactLayout)
      } else if (this._compactLayoutMql.removeListener) {
        this._compactLayoutMql.removeListener(this._syncCompactLayout)
      }
    }
    this._compactLayoutMql = null
    this._syncCompactLayout = null
    document.removeEventListener('click', this.handleClickOutsideFeedback)
    document.removeEventListener('click', this.onComposeClickOutside)
    if (this._onChatPageVisibleRefresh) {
      document.removeEventListener('visibilitychange', this._onChatPageVisibleRefresh)
      window.removeEventListener('focus', this._onChatPageVisibleRefresh)
    }
    if (this._kbRefreshTimer) {
      clearTimeout(this._kbRefreshTimer)
      this._kbRefreshTimer = null
    }
    if (this.copySuccessTimer) {
      clearTimeout(this.copySuccessTimer)
      this.copySuccessTimer = null
    }
    if (this._sessionListScrollTimer != null) {
      clearTimeout(this._sessionListScrollTimer)
      this._sessionListScrollTimer = null
    }
    this.stopKbSupplementStatusPoll()
    this.stopCompactingPoll()
    this._abortAllStreamingRequests()
    this.sessionIdsWithRedDot = []
  },
  methods: {
    async _initFeishuVoiceIfNeeded (forceRetry) {
      if (!this.isFeishuMobileEnv) return false
      if (this.feishuVoiceReady && !forceRetry) return true
      const q = (this.$route && this.$route.query) || {}
      const uniqueKey = (this.agentInfo && this.agentInfo.uniqueKey) || this._pickQueryString(q.uniqueKey)
      try {
        const ok = await initFeishuVoiceJsapi({
          uniqueKey: uniqueKey || undefined,
          publicPage: this.isPublicPage
        })
        this.feishuVoiceReady = !!ok
        this.feishuVoiceError = ok ? '' : (getLastFeishuVoiceInitError() || '初始化失败')
        return this.feishuVoiceReady
      } catch (e) {
        const msg = (e && e.message) || getLastFeishuVoiceInitError() || '飞书语音初始化失败'
        console.warn('[feishu-voice] init failed', e)
        this.feishuVoiceReady = false
        this.feishuVoiceError = msg
        return false
      }
    },
    async onVoiceInitRequest () {
      if (this.isBrowserVoiceEnv && !this.isFeishuMobileEnv) {
        const reason = getBrowserVoiceBlockReason()
        this.$message.info(reason || '请按住麦克风说话，首次使用需允许浏览器访问麦克风')
        return
      }
      await this.onFeishuVoiceInitRequest()
    },
    async onFeishuVoiceInitRequest () {
      const ok = await this._initFeishuVoiceIfNeeded(true)
      if (!ok) {
        const detail = this.feishuVoiceError || getLastFeishuVoiceInitError()
        const pageHost = typeof window !== 'undefined' ? (window.location.host || '') : ''
        this.$message.warning({
          message: detail
            ? `语音功能未就绪：${detail}${pageHost ? `（当前页面：${pageHost}）` : ''}`
            : '语音功能未就绪：请在外部渠道配置「应用跳转」类型并绑定当前智能体',
          duration: 8000,
          showClose: true
        })
      }
    },
    onVoicePartial (text) {
      const t = (text || '').trim()
      if (!t) return
      this.inputMessage = t
    },
    onVoiceCancel () {
      this.inputMessage = ''
    },
    onVoiceTranscribed (text) {
      const t = (text || '').trim()
      if (!t) return
      this.inputMessage = t
      this.focusMainChatInput()
    },
    /** 流式结束后把光标拉回主输入框（需等 disabled 解除） */
    focusMainChatInput () {
      this.$nextTick(() => {
        if (this.isCurrentSessionStreaming) return
        const input = this.$refs.mainChatInput
        if (!input) return
        if (typeof input.focus === 'function') {
          input.focus()
          return
        }
        const textarea = input.$el && input.$el.querySelector('textarea')
        if (textarea && !textarea.disabled) textarea.focus()
      })
    },
    /** 组件真正销毁时中断所有在途 SSE（切菜单 keep-alive 缓存时不调用） */
    _abortAllStreamingRequests () {
      if (this.streamFlushTimer != null) {
        clearTimeout(this.streamFlushTimer)
        this.streamFlushTimer = null
      }
      Object.keys(this.streamingControllers || {}).forEach(sid => {
        try { this.streamingControllers[sid].abort() } catch (e) {}
      })
      this.streamingControllers = {}
      this.currentStreamController = null
      this.streamingSessionIds = []
    },
    /** 路由 query 可能是 string 或 string[]（重复键），统一成单字符串 */
    _pickQueryString (v) {
      if (v == null) return ''
      return Array.isArray(v) ? (v[0] != null ? String(v[0]) : '') : String(v)
    },
    /** 当前路由是否属于本智能体实例（keep-alive 多实例隔离） */
    _isRouteForThisInstance (to) {
      const q = (to && to.query) || {}
      const id = this._pickQueryString(q.id)
      const uniqueKey = this._pickQueryString(q.uniqueKey)
      if (!id && !uniqueKey) {
        return this.agentInfo.id == null && !this.agentInfo.uniqueKey
      }
      if (id) {
        if (this.agentInfo.id != null) return String(this.agentInfo.id) === id
        return !!this.agentInfo.uniqueKey && !!uniqueKey && this.agentInfo.uniqueKey === uniqueKey
      }
      return !!this.agentInfo.uniqueKey && this.agentInfo.uniqueKey === uniqueKey
    },
    _bindGlobalChatListeners () {
      if (this._globalChatListenersBound) return
      document.addEventListener('click', this.handleClickOutsideFeedback)
      document.addEventListener('click', this.onComposeClickOutside)
      document.addEventListener('visibilitychange', this._onChatPageVisibleRefresh)
      window.addEventListener('focus', this._onChatPageVisibleRefresh)
      this._globalChatListenersBound = true
    },
    _unbindGlobalChatListeners () {
      if (!this._globalChatListenersBound) return
      document.removeEventListener('click', this.handleClickOutsideFeedback)
      document.removeEventListener('click', this.onComposeClickOutside)
      document.removeEventListener('visibilitychange', this._onChatPageVisibleRefresh)
      window.removeEventListener('focus', this._onChatPageVisibleRefresh)
      this._globalChatListenersBound = false
    },
    /** 隐藏实例暂停视频/音频，避免多个智能体后台同时播放 */
    _pauseInstanceMedia () {
      const root = this.$el
      if (!root || !root.querySelectorAll) return
      root.querySelectorAll('video, audio').forEach(media => {
        try { media.pause() } catch (e) {}
      })
    },
    /** 发布页不可用状态：按后端 reason 展示友好标题/文案 */
    _applyPublicUnavailable (reason) {
      const map = {
        NOT_PUBLISHED: {
          title: '智能体暂未开放',
          msg: '该智能体暂未发布或已下线，请联系管理员。'
        },
        NO_PERMISSION: {
          title: '无访问权限',
          msg: '您不属于该智能体所属部门，请切换账号后重试。'
        },
        NOT_FOUND: {
          title: '智能体不存在',
          msg: '请确认访问链接是否正确。'
        },
        UNAVAILABLE: {
          title: '智能体暂不可用',
          msg: '该智能体当前暂不可用，请稍后再试或联系管理员。'
        }
      }
      const info = map[reason] || map.UNAVAILABLE
      this.publicAccessDenied = true
      this.publicAccessDeniedReason = reason || 'UNAVAILABLE'
      this.publicAccessDeniedTitle = info.title
      this.publicAccessDeniedMsg = info.msg
    },
    retryGeneralChat () {
      window.location.reload()
    },
    async checkGeneralChat () {
      const key = this.agentInfo.uniqueKey
      try {
        const res = await publicChatApi.getAgentInfo(key, { skipErrorHandler: true })
        if (this.agentInfo.uniqueKey !== key) return false
        if (res && res.code === 200 && res.data && res.data.available === true) {
          this._applyAgentInfoPayload(res.data)
          return true
        }
        this._applyPublicUnavailable('UNAVAILABLE')
        this.publicAccessDeniedTitle = '通用问答暂不可用'
        this.publicAccessDeniedMsg = checkPermi(['know:general:config'])
          ? '请在「通用智能体设置」中检查对话模型和启用开关，保存后重新检查。'
          : '请联系管理员检查通用智能体是否已启用。'
      } catch (e) {
        if (this.agentInfo.uniqueKey === key) this._applyPublicUnavailable('UNAVAILABLE')
      }
      return false
    },
    /** 合并 agent-info 响应：普通智能体与通用智能体共用 */
    _applyAgentInfoPayload (d) {
      if (!d) return
      if (d.id != null) this.agentInfo.id = Number(d.id)
      if (d.name != null) this.agentInfo.name = d.name
      if (d.description != null) this.agentInfo.description = d.description
      if (d.logo != null) this.agentInfo.logo = d.logo
      if (d.stage != null) {
        const ns = normalizeAgentStage(d.stage)
        if (ns != null) this.agentInfo.stage = ns
      }
      if (d.kbVisible != null) this.kbVisible = !!d.kbVisible
      if (d.kbDefaultEnabled != null) this.kbDefaultEnabled = !!d.kbDefaultEnabled
      if (d.sentenceCiteEnabled != null) this.sentenceCiteEnabled = !!d.sentenceCiteEnabled
      this.agentInfo.agentType = d.agentType || 'NORMAL'
      this.agentInfo.scopeMode = d.scopeMode || 'FIXED'
      this.agentInfo.webSearchVisible = d.webSearchVisible != null ? !!d.webSearchVisible : null
      this.agentInfo.webSearchDefault = d.webSearchDefault != null ? !!d.webSearchDefault : null
      this.agentInfo.maxKbIds = d.maxKbIds != null ? Number(d.maxKbIds) : null
      this.agentInfo.workModeEnabled = !!d.workModeEnabled
      this.agentInfo.publishButtonText = d.publishButtonText || ''
      this.agentInfo.publishButtonUrl = d.publishButtonUrl || ''
      this.agentInfo.publishButtonVisible = d.publishButtonVisible === true
      if (this.isGeneralAgent) {
        // 通用任务入口由 scheduleEnabled 控制；工作入口由 workModeEnabled + know:general:work 控制；知识库默认全选
        this.agentInfo.taskModeEnabled = false
        this.agentInfo.scheduleEnabled = d.scheduleEnabled === true
        this.kbVisible = true
        this.kbDefaultEnabled = true
        this.agentWebSearchEnabled = !!this.agentInfo.webSearchVisible
        if (!this.agentWebSearchEnabled) this.enableWebSearch = false
      }
      this._persistAgentChatContext()
    },
    /** 从当前 $route.query 同步智能体 id/name/stage（试运营依赖 stage 响应式） */
    _syncAgentInfoFromRoute () {
      const q = this.$route.query || {}
      const idStr = this._pickQueryString(q.id)
      const name = this._pickQueryString(q.name)
      const description = this._pickQueryString(q.description)
      const uniqueKey = this._pickQueryString(q.uniqueKey)
      const stageRaw = this._pickQueryString(q.stage)
      const idNum = idStr ? Number(idStr) : null
      this.agentInfo.id = idNum != null && !isNaN(idNum) ? idNum : null
      this.agentInfo.name = name || ''
      this.agentInfo.description = description || ''
      this.agentInfo.uniqueKey = uniqueKey || ''
      this.agentInfo.stage = normalizeAgentStage(stageRaw) || 'official'
      this.agentInfo.agentType = 'NORMAL'
      this.agentInfo.scopeMode = 'FIXED'
      this.agentInfo.webSearchVisible = null
      this.agentInfo.webSearchDefault = null
      this.agentInfo.maxKbIds = null
      this.agentInfo.workModeEnabled = false
      this.agentInfo.publishButtonText = ''
      this.agentInfo.publishButtonUrl = ''
      this.agentInfo.publishButtonVisible = false
      this.kbSelectionMode = 'ALL'
      const kv = this._pickQueryString(q.kbVisible)
      const kde = this._pickQueryString(q.kbDefaultEnabled)
      this.kbVisible = kv === '' ? true : kv === '1'
      this.kbDefaultEnabled = kde === '' ? true : kde === '1'
      const ksc = this._pickQueryString(q.sentenceCiteEnabled)
      this.sentenceCiteEnabled = ksc === '1'
      this._persistAgentChatContext()
    },
    /** 同一 keep-alive 实例切换到另一个智能体：清空上一智能体的会话/消息/流式状态并重新加载 */
    async _resetForAgentChange () {
      this.publicAccessDenied = false
      this._abortAllStreamingRequests()
      this._clearStreamChunkBuffers()
      this.stopKbSupplementStatusPoll()
      this.stopCompactingPoll()
      // 切换智能体：先清空上一智能体的 Logo，避免新智能体 agent-info 返回前误用
      this.agentInfo.logo = ''
      this.sessionIdsWithRedDot = []
      this.workRunIds = {}
      this._sessionViewCache = {}
      this._stableContentCache = {}
      this._stableRefsCache = {}
      this._thinkParseCache = {}
      this._streamFinishedKeys = {}
      this._streamTerminalRequests = {}
      this._streamLastEvents = {}
      this._sessionRunState = {}
      this._compactInFlight = new Set()
      this.sessions = []
      this.currentSessionId = null
      this.messages = []
      this.hasMoreMessages = false
      this.currentAiMessageIndex = -1
      this.loading = false
      this.sessionSwitchLoading = false
      this.agentMode = 'chat'
      this.currentStreamStage = null
      this.currentStreamStageLabel = null
      this.streamStageStartTime = null
      this.currentTaskPlan = null
      this.attachments = []
      this.boundSessionAttachments = []
      this.knowledgeBases = []
      this.selectedKnowledgeIds = []
      this.enableKnowledge = this.kbDefaultEnabled
      this.enableWebSearch = false
      this.inputMessage = ''
      this.newTopicPending = false
      this.expandedThink = {}
      this.expandedWorkSteps = {}
      this.expandedTaskSteps = {}
      this.compactedUsage = null
      this.historySummaryLoaded = false
      this.hasFreshUsageThisLoad = false
      this.compactingSessionIds = []
      this.skillPanelOpen = false
      this.skillPanelView = 'list'
      this.skillPanelSkillId = null
      this.workSkillDrawerVisible = false
      this.workSkillList = []
      this.closeReferencePanel()
      this._persistAgentChatContext()
      if (!this.isPublicPage && this.agentInfo.uniqueKey === 'general_kb' && !await this.checkGeneralChat()) return
      this._absorbSkillPanelFromRoute()
      await Promise.all([this.fetchSessions(), this.fetchKnowledgeBases()])
      this._initFeishuVoiceIfNeeded()
    },
    _persistAgentChatContext () {
      if (!this.agentInfo.id && !this.agentInfo.uniqueKey) return
      saveAgentChatLastContext({
        id: this.agentInfo.id,
        uniqueKey: this.agentInfo.uniqueKey,
        name: this.agentInfo.name,
        description: this.agentInfo.description,
        stage: this.agentInfo.stage,
        kbVisible: this.kbVisible,
        kbDefaultEnabled: this.kbDefaultEnabled,
        sentenceCiteEnabled: this.sentenceCiteEnabled,
        sessionId: this.currentSessionId,
        returnQuery: {
          id: this.agentInfo.id != null ? String(this.agentInfo.id) : undefined,
          uniqueKey: this.agentInfo.uniqueKey || undefined,
          name: this.agentInfo.name || undefined,
          description: this.agentInfo.description || undefined,
          stage: this.agentInfo.stage || undefined,
          kbVisible: this.kbVisible ? 1 : 0,
          kbDefaultEnabled: this.kbDefaultEnabled ? 1 : 0,
          sentenceCiteEnabled: this.sentenceCiteEnabled ? 1 : 0
        }
      })
    },
    _setupChatInputViewportMql () {
      if (this._chatInputMql || typeof window === 'undefined' || !window.matchMedia) return
      this._chatInputMql = window.matchMedia('(max-width: 768px)')
      this._syncChatInputViewport = () => {
        this.isNarrowViewport = this._chatInputMql.matches
        if (!this._chatInputMql.matches) this.sidebarVisible = false
        this.$nextTick(() => this._resizeMainChatTextarea())
      }
      this.isNarrowViewport = this._chatInputMql.matches
      if (this._chatInputMql.addEventListener) {
        this._chatInputMql.addEventListener('change', this._syncChatInputViewport)
      } else {
        this._chatInputMql.addListener(this._syncChatInputViewport)
      }
    },
    _setupCompactLayoutMql () {
      if (this._compactLayoutMql || typeof window === 'undefined' || !window.matchMedia) return
      this._compactLayoutMql = window.matchMedia('(max-width: 992px)')
      this._syncCompactLayout = () => {
        this.isCompactLayout = this._compactLayoutMql.matches
        if (!this._compactLayoutMql.matches) this.sidebarVisible = false
      }
      this.isCompactLayout = this._compactLayoutMql.matches
      if (this._compactLayoutMql.addEventListener) {
        this._compactLayoutMql.addEventListener('change', this._syncCompactLayout)
      } else {
        this._compactLayoutMql.addListener(this._syncCompactLayout)
      }
    },
    _resizeMainChatTextarea () {
      const inst = this.$refs.mainChatInput
      if (inst && typeof inst.resizeTextarea === 'function') {
        inst.resizeTextarea()
      }
    },
    /** 发布页侧栏：优先昵称再用户名（方法实现，避免部分环境下 computed 未挂上实例的告警） */
    publicUserLabel () {
      if (!this.isPublicPage) return ''
      const u = this.$store && this.$store.state && this.$store.state.user
      if (!u) return ''
      return String(u.nickName != null && u.nickName !== '' ? u.nickName : u.name || '').trim()
    },
    /** 知识库回显名：一级目录/二级目录（有 parentName 时） */
    kbDisplayName (kb) {
      if (!kb) return ''
      const p = (kb.parentName || '').trim()
      const n = (kb.name || '').trim()
      return p ? `${p}/${n}` : n
    },
    /** 公开页：获取或生成访客身份（存 localStorage），同一浏览器多次访问会话列表一致 */
    getOrCreateGuestUserKey () {
      const STORAGE_KEY = 'public_chat_guest_id'
      try {
        let key = localStorage.getItem(STORAGE_KEY)
        if (!key) {
          key = 'guest_' + Date.now() + '_' + Math.random().toString(36).slice(2, 15)
          localStorage.setItem(STORAGE_KEY, key)
        }
        return key
      } catch (e) {
        return 'guest_' + Date.now()
      }
    },
    /** 绑定知识库的全部二级叶子 ID（开关开启时使用；不含一级父目录） */
    _allBoundKnowledgeIds () {
      return (this.knowledgeBases || [])
        .filter(k => k && k.id != null && k.id !== '' && (k.level == null || Number(k.level) === 2))
        .map(k => String(k.id))
    },
    /** 发送聊天请求时使用的知识库 ID（字符串，避免雪花 ID 精度丢失） */
    _kbIdsForRequest () {
      if (this.isGeneralAgent) {
        // 通用智能体：ALL 提交 null（默认全部，豁免手动上限）；NONE 提交 []（本轮不使用知识库）；EXPLICIT 提交显式数组
        if (!this.enableKnowledge) return []
        // 发布页固定使用全部可访问知识库，不提供逐库选择；超过 maxKbIds 时只保留前 N 个
        if (this.isPublicPage) {
          const all = this._allBoundKnowledgeIds()
          const max = Number(this.agentInfo.maxKbIds)
          const cap = Number.isFinite(max) && max > 0 ? Math.floor(max) : 0
          return cap > 0 ? all.slice(0, cap) : all
        }
        if (this.kbSelectionMode === 'NONE') return []
        if (this.kbSelectionMode === 'EXPLICIT') {
          return (this.selectedKnowledgeIds || [])
            .filter(id => id != null && id !== '' && !String(id).startsWith('p-'))
            .map(id => String(id))
        }
        return null
      }
      return (this.selectedKnowledgeIds || [])
        .filter(id => id != null && id !== '' && !String(id).startsWith('p-'))
        .map(id => String(id))
    },
    /** 发布页通用智能体：知识库超过 maxKbIds 时一次性提示用户已自动截断 */
    _warnPublicKbCapIfNeeded () {
      const info = this.publicKbCapInfo
      if (!info || !info.truncated) return
      const key = `${this.agentInfo.id}:${info.total}:${info.cap}`
      if (this._publicKbCapWarnedKey === key) return
      this._publicKbCapWarnedKey = key
      this.$message.warning(`可访问知识库共 ${info.total} 个，超过上限 ${info.cap} 个，已自动保留前 ${info.cap} 个`)
    },
    /** 按 enableKnowledge 同步 selectedKnowledgeIds；通用智能体维护 ALL/EXPLICIT/NONE 三态 */
    _applyKnowledgeToggleState () {
      if (this.isGeneralAgent) {
        if (this.isPublicPage) {
          // 发布页固定使用全部可访问知识库，不保留逐库选择
          this.kbSelectionMode = this.enableKnowledge ? 'ALL' : 'NONE'
          this.selectedKnowledgeIds = this.enableKnowledge ? this._allBoundKnowledgeIds() : []
          return
        }
        if (!this.enableKnowledge) {
          this.selectedKnowledgeIds = []
          this.kbSelectionMode = 'NONE'
          return
        }
        // 显式子集与明确空选择在持久化/切换时保持，不被“全选”覆盖
        if (this.kbSelectionMode === 'EXPLICIT' || this.kbSelectionMode === 'NONE') return
        this.selectedKnowledgeIds = this._allBoundKnowledgeIds()
        this.kbSelectionMode = 'ALL'
        return
      }
      if (this.enableKnowledge) {
        this.selectedKnowledgeIds = this._allBoundKnowledgeIds()
      } else {
        this.selectedKnowledgeIds = []
      }
    },
    /** 单个知识库是否勾选 */
    isKbChecked (id) {
      const sid = String(id)
      return (this.selectedKnowledgeIds || []).some(x => String(x) === sid)
    },
    /** 勾选/取消“全部可访问知识库” */
    onKbAllChange (checked) {
      if (checked) {
        this.selectAllKb()
        return
      }
      this.kbSelectionMode = 'NONE'
      this.enableKnowledge = false
      this.selectedKnowledgeIds = []
      this._persistKnowledgeSelection()
      this.$message.info('已清空知识库，本轮不使用知识库检索')
    },
    /** 勾选/取消单个知识库：自动在 ALL/EXPLICIT/NONE 间切换 */
    onKbItemChange (id, checked) {
      const sid = String(id)
      let selected = (this.selectedKnowledgeIds || []).map(String)
      if (checked) {
        if (!selected.includes(sid)) selected.push(sid)
        const max = this.agentInfo.maxKbIds
        if (max != null && Number(max) > 0 && selected.length > Number(max)) {
          this.$message.warning('单次最多选择 ' + max + ' 个知识库')
          return
        }
      } else {
        selected = selected.filter(x => x !== sid)
      }
      const all = this._allBoundKnowledgeIds()
      this.selectedKnowledgeIds = selected
      this.enableKnowledge = true
      this.kbSelectionMode = selected.length === 0
        ? 'NONE'
        : (selected.length === all.length && all.every(x => selected.includes(x)) ? 'ALL' : 'EXPLICIT')
      if (this.kbSelectionMode === 'NONE') {
        // 取消最后一个库：视为本轮不使用知识库，关闭知识库开关
        this.enableKnowledge = false
        this.$message.info('已清空知识库，本轮不使用知识库检索')
      }
      this._persistKnowledgeSelection()
    },
    /** 全选：提交 null（默认全部） */
    selectAllKb () {
      this.kbSelectionMode = 'ALL'
      this.enableKnowledge = true
      this.selectedKnowledgeIds = this._allBoundKnowledgeIds()
      this._persistKnowledgeSelection()
    },
    /** 清空：提交 []，表示本轮不使用知识库，正常回答 */
    clearKbSelection () {
      this.kbSelectionMode = 'NONE'
      this.enableKnowledge = false
      this.selectedKnowledgeIds = []
      this._persistKnowledgeSelection()
      this.$message.info('已清空知识库，本轮不使用知识库检索')
    },
    /** 绑定知识库后从管理页返回：切回标签页 / 窗口获焦 / keep-alive 激活时刷新列表 */
    _onChatPageVisibleRefresh () {
      if (typeof document !== 'undefined' && document.visibilityState === 'hidden') return
      this._scheduleKnowledgeBasesRefresh()
    },
    _scheduleKnowledgeBasesRefresh () {
      if (!this.agentInfo || !this.agentInfo.uniqueKey) return
      if (this._kbRefreshTimer) clearTimeout(this._kbRefreshTimer)
      this._kbRefreshTimer = setTimeout(() => {
        this._kbRefreshTimer = null
        this.fetchKnowledgeBases(true)
      }, 300)
    },
    /** 从 Redis 恢复当前会话的知识库选择、联网检索与技能选中（跨浏览器有效） */
    async _restoreKnowledgeSelectionForSession (sessionId) {
      const res = await this._fetchKnowledgeSelection(sessionId)
      await this._applyKnowledgeSelection(sessionId, res)
    },
    _fetchKnowledgeSelection (sessionId) {
      const api = this.currentChatApi
      return this.isPublicPage
        ? api.getKnowledgeSelection(sessionId, this.currentUserKey)
        : api.getKnowledgeSelection(sessionId)
    },
    async _applyKnowledgeSelection (sessionId, res) {
      const sid = this._normalizeSessionId(sessionId)
      if (this._normalizeSessionId(this.currentSessionId) !== sid) return
      const validIds = this._allBoundKnowledgeIds()
      this.webSearchPreferenceFromRedis = false
      try {
        if (res && res.code === 200) {
          const data = res.data
          const hasRecord = Array.isArray(data)
            ? true
            : (data && typeof data === 'object' && data.hasSelection === true)
          if (validIds.length > 0) {
            if (hasRecord && data && typeof data === 'object' && !Array.isArray(data) && 'enableKnowledge' in data) {
              this.enableKnowledge = !!data.enableKnowledge
            } else if (hasRecord) {
              const savedIds = Array.isArray(data)
                ? data
                : (data && Array.isArray(data.selectedKnowledgeIds) ? data.selectedKnowledgeIds : [])
              this.enableKnowledge = savedIds.length > 0
            } else {
              this.enableKnowledge = this.kbDefaultEnabled
            }
          }
          // 仅 hasSelection=true 时才视为真实会话偏好；空 Redis 时接口也会带 enableWebSearch:false，不能当成「已存偏好」
          if (hasRecord && data && typeof data === 'object' && !Array.isArray(data) && 'enableWebSearch' in data) {
            this.webSearchPreferenceFromRedis = true
            this.enableWebSearch = !!data.enableWebSearch
          } else {
            this.enableWebSearch = false
            this.webSearchPreferenceFromRedis = false
          }
        } else if (validIds.length > 0) {
          this.enableKnowledge = this.kbDefaultEnabled
          this.enableWebSearch = false
          this.webSearchPreferenceFromRedis = false
        }
      } catch (e) {
        if (validIds.length > 0) {
          this.enableKnowledge = this.kbDefaultEnabled
        }
        this.enableWebSearch = false
        this.webSearchPreferenceFromRedis = false
      }
      // 通用智能体未开放联网时，即使 Redis 有旧偏好也强制关闭并保持入口隐藏
      if (this.isGeneralAgent && !this.agentInfo.webSearchVisible) {
        this.enableWebSearch = false
        this.webSearchPreferenceFromRedis = false
      }
      if (validIds.length > 0) {
        // 通用智能体：按 Redis 三态恢复；无记录时默认 ALL
        if (this.isGeneralAgent) {
          if (this.isPublicPage) {
            // 发布页固定使用全部可访问知识库，不恢复逐库选择；仅保留知识库开关与联网偏好
            this.kbSelectionMode = 'ALL'
            this.selectedKnowledgeIds = this._allBoundKnowledgeIds()
          } else {
            const data = res && res.code === 200 ? res.data : null
            const mode = data && !Array.isArray(data) ? data.selectionMode : null
            const savedIds = data && !Array.isArray(data) && Array.isArray(data.selectedKnowledgeIds)
              ? data.selectedKnowledgeIds.map(String)
              : []
            if (mode === 'EXPLICIT' && savedIds.length > 0) {
              this.kbSelectionMode = 'EXPLICIT'
              this.selectedKnowledgeIds = savedIds
              this.enableKnowledge = true
            } else if (mode === 'NONE') {
              this.kbSelectionMode = 'NONE'
              this.enableKnowledge = false
            } else {
              this.kbSelectionMode = 'ALL'
              this.enableKnowledge = true
            }
          }
        }
        this._applyKbVisibilityPolicy()
        this._applyKnowledgeToggleState()
      }
    },
    _normalizeSessionId (id) {
      if (id == null || id === '') return null
      const n = Number(id)
      return Number.isNaN(n) ? id : n
    },
    isSessionActive (sessionId) {
      return this._normalizeSessionId(sessionId) === this._normalizeSessionId(this.currentSessionId)
    },
    _isSessionInStreamingList (sessionId) {
      const sid = this._normalizeSessionId(sessionId)
      return this.streamingSessionIds.some(id => this._normalizeSessionId(id) === sid)
    },
    _isSessionLoadStale (loadSeq, sessionId) {
      const sid = this._normalizeSessionId(sessionId)
      const cur = this._normalizeSessionId(this.currentSessionId)
      return loadSeq !== this._sessionLoadSeq || cur !== sid
    },
    _saveSessionViewCache (sessionId) {
      if (sessionId == null) return
      if (!this._sessionViewCache || typeof this._sessionViewCache !== 'object') {
        this._sessionViewCache = {}
      }
      const key = String(sessionId)
      // _sessionViewCache 以 _ 开头，Vue 2 不对其做响应式代理，$set 会报 "Cannot set reactive property on undefined"；
      // 此缓存仅作内存快照，无需触发视图更新，直接赋值即可。
      this._sessionViewCache[key] = {
        messages: (this.messages || []).slice(),
        hasMoreMessages: this.hasMoreMessages,
        boundSessionAttachments: (this.boundSessionAttachments || []).slice(),
        attachments: (this.attachments || []).slice(),
        enableKnowledge: this.enableKnowledge,
        enableWebSearch: this.enableWebSearch,
        webSearchPreferenceFromRedis: this.webSearchPreferenceFromRedis,
        // 压缩态随会话绑定：切回缓存会话时恢复，否则 currentContextUsage 会用上个会话的标记算错
        compactedUsage: this.compactedUsage,
        historySummaryLoaded: this.historySummaryLoaded,
        hasFreshUsageThisLoad: this.hasFreshUsageThisLoad
      }
    },
    _applySessionViewCache (entry) {
      if (!entry) return
      this.messages = entry.messages || []
      this.hasMoreMessages = !!entry.hasMoreMessages
      this.boundSessionAttachments = (entry.boundSessionAttachments || []).slice()
      this.attachments = (entry.attachments || []).slice()
      if (entry.enableKnowledge != null) this.enableKnowledge = entry.enableKnowledge
      if (entry.enableWebSearch != null) this.enableWebSearch = entry.enableWebSearch
      if (entry.webSearchPreferenceFromRedis != null) {
        this.webSearchPreferenceFromRedis = entry.webSearchPreferenceFromRedis
      }
      // 恢复压缩态：否则 currentContextUsage/canToggleCompact 会沿用上个会话的标记，圆环不随会话变化
      this.compactedUsage = entry.compactedUsage || null
      this.historySummaryLoaded = !!entry.historySummaryLoaded
      this.hasFreshUsageThisLoad = !!entry.hasFreshUsageThisLoad
      this._applyKnowledgeToggleState()
      this.currentAiMessageIndex = -1
      this._stableContentCache = {}
      this._stableRefsCache = {}
    },
    /** 压缩/撤销成功后同步视图缓存中的压缩字段，避免切走再切回时 _applySessionViewCache 恢复过期旧值。
     *  usage 显式传入：响应回来时会话可能已切走，this.compactedUsage 属于当前会话，不能拿来填目标会话缓存。 */
    _syncCompactStateToViewCache (sessionId, compacted, usage) {
      if (sessionId == null || !this._sessionViewCache) return
      const key = String(sessionId)
      const entry = this._sessionViewCache[key]
      if (!entry) return
      entry.historySummaryLoaded = !!compacted
      entry.compactedUsage = compacted ? (usage != null ? usage : entry.compactedUsage || null) : null
      // 压缩态变更后，旧的 hasFreshUsageThisLoad 不再适用（撤销后需重新等真实用量）
      entry.hasFreshUsageThisLoad = compacted ? !!entry.hasFreshUsageThisLoad : false
    },
    /** 标记某会话是否处于压缩中（per-session）。compactingContext 由 compactingSessionIds 派生，
     *  不再直接赋值，避免会话 A 压缩中切到 B 时把 loading/禁用态串到 B。 */
    _setCompacting (sessionId, on) {
      if (sessionId == null) return
      const sid = this._normalizeSessionId(sessionId)
      const idx = this.compactingSessionIds.findIndex(id => this._normalizeSessionId(id) === sid)
      if (on) {
        if (idx === -1) this.compactingSessionIds.push(sid)
      } else {
        if (idx !== -1) this.compactingSessionIds.splice(idx, 1)
      }
    },
    /** per-session 压缩 epoch：每个会话独立计数，避免 A 的压缩/中断与 B 的互相干扰。
     *  非响应式（仅用于过期响应判定，无需触发视图更新）。 */
    _compactEpochOf (sessionId) {
      if (!this._compactEpochMap) this._compactEpochMap = {}
      const key = String(this._normalizeSessionId(sessionId))
      const next = (this._compactEpochMap[key] || 0) + 1
      this._compactEpochMap[key] = next
      return next
    },
    _compactEpochEq (sessionId, epoch) {
      if (!this._compactEpochMap) return false
      const key = String(this._normalizeSessionId(sessionId))
      return this._compactEpochMap[key] === epoch
    },
    /** 从会话列表同步压缩中态（重进/刷新恢复）：session.compacting 由后端 Redis 标志回填。
     *  - compacting=true 且不在 in-flight → 加入 compactingSessionIds（显示压缩中，等轮询收敛）
     *  - compacting=false 且在 compactingSessionIds 且不在 in-flight → 后端已完成，移除并转已压缩态
     *    （in-flight 的由 _doCompact 的 axios 回调自己处理，不在此处动） */
    _absorbCompactingFromSessions () {
      if (!this.sessions || !this.sessions.length) return
      const inFlight = this._compactInFlight || new Set()
      const isInf = (sid) => inFlight.has(String(this._normalizeSessionId(sid)))
      this.sessions.forEach(s => {
        const sid = this._normalizeSessionId(s.id)
        if (sid == null) return
        const idx = this.compactingSessionIds.findIndex(id => this._normalizeSessionId(id) === sid)
        const inList = idx !== -1
        if (s.compacting === true) {
          if (!inList) this.compactingSessionIds.push(sid)
        } else if (inList && !isInf(sid)) {
          // 后端已清标志（finally），压缩结束。按 historySummary 落库情况转已压缩态
          this.compactingSessionIds.splice(idx, 1)
          this._onCompactingFinishedRestored(sid, s)
        }
      })
    },
    /** 重进恢复的压缩结束时（轮询发现 compacting=false）：转已压缩态并提示。
     *  compactedUsage 数值拿不到（axios 回调已失效），置 null 走已压缩标记，下次提问由 context_usage 刷新真实值。 */
    _onCompactingFinishedRestored (sid, session) {
      if (this._normalizeSessionId(this.currentSessionId) === this._normalizeSessionId(sid)) {
        if (session && session.historySummary) {
          this.historySummaryLoaded = true
          this.compactedUsage = null // 圆环走 isCompactedState，回退显示最近 assistant 用量
          this.$message.success('上下文已压缩完成')
        } else {
          // 后端清了标志但 historySummary 未落库：压缩失败/中断，恢复未压缩态
          this.historySummaryLoaded = false
          this.compactedUsage = null
        }
      }
      this._syncCompactStateToViewCache(sid, !!(session && session.historySummary), null)
    },
    /** 压缩完成轮询：仅在"重进恢复"的压缩（compactingSessionIds 含、但不在 in-flight）时启动。
     *  本实例发起的压缩有 axios 回调兜底，不轮询。照搬 syncKbSupplementStatusPoll 模式。 */
    _syncCompactingPoll () {
      const cur = this._normalizeSessionId(this.currentSessionId)
      const inFlight = this._compactInFlight || new Set()
      const needPoll = cur != null
        && this.compactingSessionIds.some(id => this._normalizeSessionId(id) === cur)
        && !inFlight.has(String(cur))
      if (!needPoll) {
        this.stopCompactingPoll()
        return
      }
      if (this._compactPollTimer) return
      this._compactPollStartedAt = Date.now()
      this._compactPollTimer = setInterval(async () => {
        // 超时兜底：10 分钟仍未结束，视为异常中断，停止 loading
        if (Date.now() - this._compactPollStartedAt > 10 * 60 * 1000) {
          this.stopCompactingPoll()
          this._setCompacting(cur, false)
          if (this._normalizeSessionId(this.currentSessionId) === cur) {
            this.$message.warning('压缩超时，请稍后重试')
          }
          return
        }
        await this.fetchSessions()
        // fetchSessions 内已调 _absorbCompactingFromSessions；若当前会话已不在压缩态则停轮询
        const stillCompacting = this.compactingSessionIds.some(id => this._normalizeSessionId(id) === cur)
        if (!stillCompacting) {
          this.stopCompactingPoll()
        }
      }, 8000)
    },
    stopCompactingPoll () {
      if (this._compactPollTimer) {
        clearInterval(this._compactPollTimer)
        this._compactPollTimer = null
      }
      this._compactPollStartedAt = 0
    },
    /** 将会话知识库选择与联网检索保存到 Redis（技能调用已下线，技能 key 固定传空以清理历史值） */
    _persistKnowledgeSelection () {
      if (this.currentSessionId == null) return
      this._applyKnowledgeToggleState()
      const ids = this._kbIdsForRequest()
      const selectionMode = this.isGeneralAgent ? this.kbSelectionMode : null
      const api = this.currentChatApi
      const enableWebSearch = this.enableWebSearch
      const enableKnowledge = this.enableKnowledge
      // 空字符串表示清除后端已保存的技能选中，避免历史会话残留
      const selectedSkillKey = ''
      if (this.isPublicPage) {
        api.saveKnowledgeSelection(this.currentSessionId, ids, this.currentUserKey, enableWebSearch, enableKnowledge, selectedSkillKey, selectionMode).catch(() => {})
      } else {
        api.saveKnowledgeSelection(this.currentSessionId, ids, enableWebSearch, enableKnowledge, selectedSkillKey, selectionMode).catch(() => {})
      }
    },
    /** 隐藏知识库开关时，启用状态被钳制到默认值；展示时交由用户/Redis 决定 */
    _applyKbVisibilityPolicy () {
      if (!this.kbVisible) this.enableKnowledge = this.kbDefaultEnabled
    },
    toggleKnowledge () {
      if (!this.kbVisible) return // 隐藏知识库开关时不允许切换
      this.enableKnowledge = !this.enableKnowledge
      // 通用智能体重新打开知识库时恢复“全部可访问库”；显式子集在关闭后不保留
      if (this.isGeneralAgent && this.enableKnowledge && this.kbSelectionMode === 'NONE') {
        this.kbSelectionMode = 'ALL'
        this.selectedKnowledgeIds = this._allBoundKnowledgeIds()
      }
      this._persistKnowledgeSelection()
      this._warnPublicKbCapIfNeeded()
    },
    /** F3：「＋」号菜单开关 */
    toggleComposeMenu () {
      this.composeMenuOpen = !this.composeMenuOpen
    },
    openSuggestionFeedbackDialog () {
      if (!this.canSubmitSuggestionFeedback) {
        if (this.isPublicPage && !this.isLoggedIn) {
          this.$message.warning('请先登录后再提交建议反馈')
        }
        return
      }
      this.composeMenuOpen = false
      this.suggestionFeedbackForm = { presetType: 'experience', content: '' }
      this.suggestionFeedbackVisible = true
    },
    async onSuggestionFeedbackOpen () {
      await this.loadSuggestionFeedbackHistory()
    },
    async loadSuggestionFeedbackHistory () {
      if (!(this.agentInfo && this.agentInfo.id)) {
        this.suggestionFeedbackHistory = []
        return
      }
      this.suggestionFeedbackHistoryLoading = true
      try {
        const res = await this.currentChatApi.listSuggestionFeedback({
          agentId: this.agentInfo.id,
          limit: 50
        })
        this.suggestionFeedbackHistory = (res && res.data) || []
      } catch (e) {
        this.suggestionFeedbackHistory = []
      } finally {
        this.suggestionFeedbackHistoryLoading = false
      }
    },
    async submitSuggestionFeedback () {
      if (!(this.agentInfo && this.agentInfo.id)) {
        this.$message.warning('请先选择智能体')
        return
      }
      const presetType = this.suggestionFeedbackForm.presetType
      const content = (this.suggestionFeedbackForm.content || '').trim()
      if (!presetType) {
        this.$message.warning('请选择反馈类型')
        return
      }
      if (presetType === 'other' && !content) {
        this.$message.warning('选择「其他」时必须填写建议内容')
        return
      }
      this.suggestionFeedbackSubmitting = true
      try {
        const res = await this.currentChatApi.submitSuggestionFeedback({
          agentId: this.agentInfo.id,
          presetType,
          content: content || undefined
        })
        if (res && res.code === 200) {
          this.$message.success('提交成功')
          this.suggestionFeedbackForm = { presetType: 'experience', content: '' }
          await this.loadSuggestionFeedbackHistory()
        } else {
          this.$message.error((res && res.msg) || '提交失败')
        }
      } catch (e) {
        this.$message.error((e && e.message) || '提交失败')
      } finally {
        this.suggestionFeedbackSubmitting = false
      }
    },
    /** F3：「＋」菜单内「上传附件」——触发隐藏的 el-upload，不关菜单（等上传完成） */
    triggerComposeUpload () {
      const el = this.$refs.composeUploadInput && this.$refs.composeUploadInput.$el
      if (el) {
        const input = el.querySelector('input[type="file"]')
        if (input) input.click()
      }
    },
    /** F3：「＋」菜单内「联网检索」——复用 toggleWebSearch，不关菜单（让用户看到回显 chip） */
    composeToggleWebSearch () {
      if (!this.webSearchDisabled) this.toggleWebSearch()
    },
    openSkillPanel (view = 'list', skillId = null) {
      this.closeReferencePanel()
      this.scheduleOpen = false
      this.skillPanelOpen = true
      this.skillPanelView = view || 'list'
      this.skillPanelSkillId = skillId != null && skillId !== '' ? String(skillId) : null
    },
    closeSkillPanel () {
      this.skillPanelOpen = false
      this.skillPanelView = 'list'
      this.skillPanelSkillId = null
    },
    /** 仅首次进入：消费 URL 中的 panel=skills 后立刻清掉 query，后续只靠本地 state */
    _absorbSkillPanelFromRoute () {
      if (this.isPublicPage || !isAgentChatSkillPanelRoute(this.$route)) return
      const mode = agentChatSkillPanelMode(this.$route)
      const sid = agentChatSkillDetailId(this.$route)
      this.openSkillPanel(
        mode === 'create' ? 'create' : mode === 'detail' ? 'detail' : 'list',
        sid || null
      )
      this.$nextTick(() => {
        this.$router.replace(backToAgentChatFromSkills(this.$route)).catch(() => {})
      })
    },
    /** F3：外部点击关闭「＋」菜单 */
    onComposeClickOutside (e) {
      if (this.composeMenuOpen) {
        const menu = this.$refs.composeMenuRef
        const trigger = this.$refs.composePlusRef
        if (menu && !menu.contains(e.target) && trigger && !trigger.contains(e.target)) {
          this.composeMenuOpen = false
        }
      }
    },
    /** 模板填充：回填标准问法到输入框，稳定命中后端 TEMPLATE_FILL 意图。
     *  不自动发送——让用户可微调（如指定要填的字段）。 */
    fillTemplatePrompt () {
      if (!this.attachments || this.attachments.length === 0) {
        this.$message.warning('请先上传作为模板的附件')
        return
      }
      if (!this.enableKnowledge) {
        this.$message.warning('请先开启知识库')
        return
      }
      const prompt = '请按附件模板的字段结构，从知识库中逐项抽取相关信息填充，按模板结构生成完整文档。要求：'
        + '\n1. 严格按附件模板原有结构逐字段填写；'
        + '\n2. 每个字段优先使用知识库资料取值，未命中的字段标注「知识库未找到」，不要编造；'
        + '\n3. 保留模板中的标题、表格、编号等格式骨架。'
      this.inputMessage = prompt
      this.templateFillDismissed = true // 注入完成，提示条退场（一次性）
      this.$nextTick(() => {
        if (this.$refs.mainChatInput && this.$refs.mainChatInput.focus) {
          this.$refs.mainChatInput.focus()
        }
      })
    },
    toggleWebSearch () {
      if (this.webSearchDisabled) return
      this.enableWebSearch = !this.enableWebSearch
      if (this.enableWebSearch) this.userManuallyEnabledWebSearch = true // 仅用户点击按钮开启时置 true
      this._persistKnowledgeSelection()
    },
    isWorkSession (session) {
      return !!(session && session.source === 'workbench')
    },
    _sessionIsWork (sessionId) {
      const session = this.sessions.find(s => s.id != null && String(s.id) === String(sessionId))
      return this.isWorkSession(session)
    },
    apiForSession (sessionId) {
      return this._sessionIsWork(sessionId) ? workbenchChatApi : this.currentChatApi
    },
    async loadWorkSkills () {
      if (!this.isWorkMode) return
      try {
        const res = await listWorkbenchSkills()
        this.workSkillList = (res && res.data) || []
      } catch (e) {
        console.error('加载工作台技能失败', e)
      }
    },
    async attachWorkArtifacts (sessionId) {
      if (!this._sessionIsWork(sessionId)) return
      try {
        const res = await listWorkbenchArtifacts(sessionId)
        const list = (res && res.data) || []
        const byMessage = {}
        for (const artifact of list) {
          if (artifact.messageId == null) continue
          const key = String(artifact.messageId)
          if (!byMessage[key]) byMessage[key] = []
          byMessage[key].push(artifact)
        }
        for (const msg of this.messages) {
          if (msg.role !== 'assistant' || msg.id == null) continue
          this.$set(msg, 'workArtifacts', byMessage[String(msg.id)] || [])
          this.loadWorkInlineImages(msg)
        }
      } catch (e) {
        console.error('加载工作台产物失败', e)
      }
    },
    _parseScheduleProposalPayload (data) {
      if (!data) return null
      let value = data
      if (typeof data === 'string') {
        try { value = JSON.parse(data) } catch (e) { return null }
      }
      if (!value || typeof value !== 'object') return null
      if (value.id == null || value.sessionId == null || value.messageId == null) return null
      return value
    },
    _mergeProposalFields (target, incoming) {
      if (!target || !incoming) return target
      for (const key of Object.keys(incoming)) {
        if (key === '_submitting' || key === '_error') continue
        this.$set(target, key, incoming[key])
      }
      return target
    },
    _cacheScheduleProposal (sessionId, proposal) {
      if (!this._scheduleProposalCache) this._scheduleProposalCache = {}
      const key = String(sessionId)
      const list = Array.isArray(this._scheduleProposalCache[key]) ? this._scheduleProposalCache[key] : []
      const existing = list.find(p => p && String(p.id) === String(proposal.id))
      if (existing) {
        this._mergeProposalFields(existing, proposal)
      } else {
        list.push(proposal)
      }
      this._scheduleProposalCache[key] = list
      return existing || proposal
    },
    _attachProposalToMessages (messages, proposal) {
      if (!Array.isArray(messages) || !proposal || proposal.messageId == null) return false
      const target = messages.find(m => m && m.role === 'assistant' && m.id != null
        && String(m.id) === String(proposal.messageId))
      if (!target) return false
      if (!Array.isArray(target.scheduleProposals)) {
        this.$set(target, 'scheduleProposals', [])
      }
      const existing = target.scheduleProposals.find(p => p && String(p.id) === String(proposal.id))
      if (existing) {
        this._mergeProposalFields(existing, proposal)
        if (existing !== proposal) {
          // 让缓存与消息挂载共用同一对象，确认/取消状态修改两边同步
          const sid = this._normalizeSessionId(proposal.sessionId)
          const list = (this._scheduleProposalCache && this._scheduleProposalCache[String(sid)]) || []
          const idx = list.findIndex(p => p && String(p.id) === String(proposal.id))
          if (idx >= 0) list[idx] = existing
        }
      } else {
        target.scheduleProposals.push(proposal)
      }
      return true
    },
    _attachAllScheduleProposals (sessionId) {
      const sid = this._normalizeSessionId(sessionId)
      if (sid == null) return
      const list = (this._scheduleProposalCache && this._scheduleProposalCache[String(sid)]) || []
      if (!Array.isArray(list) || !list.length) return
      if (this._normalizeSessionId(this.currentSessionId) === sid) {
        for (const p of list) this._attachProposalToMessages(this.messages, p)
        return
      }
      const entry = this._sessionViewCache && this._sessionViewCache[String(sid)]
      if (entry && Array.isArray(entry.messages)) {
        for (const p of list) this._attachProposalToMessages(entry.messages, p)
      }
    },
    _appendScheduleProposal (sessionId, proposal) {
      const sid = this._normalizeSessionId(sessionId)
      if (sid == null || !proposal) return
      if (proposal.sessionId != null && String(proposal.sessionId) !== String(sid)) return
      const canonical = this._cacheScheduleProposal(sid, proposal)
      if (this._normalizeSessionId(this.currentSessionId) === sid) {
        this._attachProposalToMessages(this.messages, canonical)
        return
      }
      const entry = this._sessionViewCache && this._sessionViewCache[String(sid)]
      if (entry && Array.isArray(entry.messages)) {
        this._attachProposalToMessages(entry.messages, canonical)
      }
    },
    async _syncScheduleProposals (sessionId, loadSeq) {
      if (!this.canUseSchedule) return
      const sid = this._normalizeSessionId(sessionId)
      if (sid == null) return
      if (loadSeq != null && loadSeq !== this._sessionLoadSeq) return
      if (loadSeq != null ? loadSeq === this._sessionLoadSeq
        : this._normalizeSessionId(this.currentSessionId) === sid) {
        this.scheduleProposalSyncError = ''
      }
      let beforeId = null
      let pages = 0
      const all = []
      try {
        while (pages < 200) {
          pages++
          const res = await listScheduleProposals(sid, beforeId)
          if (loadSeq != null && loadSeq !== this._sessionLoadSeq) return
          if (!res || res.code !== 200) throw new Error('加载草案失败')
          const data = res.data || {}
          const list = Array.isArray(data.list) ? data.list : []
          for (const item of list) {
            if (item) all.push(item)
          }
          if (!data.hasMore || data.nextBeforeId == null) break
          if (beforeId != null && String(data.nextBeforeId) === String(beforeId)) break
          beforeId = data.nextBeforeId
        }
      } catch (e) {
        if (loadSeq != null && loadSeq !== this._sessionLoadSeq) return
        if (loadSeq != null ? loadSeq === this._sessionLoadSeq
          : this._normalizeSessionId(this.currentSessionId) === sid) {
          this.scheduleProposalSyncError = '草案加载失败'
        }
        return
      }
      if (loadSeq != null && loadSeq !== this._sessionLoadSeq) return
      for (const item of all) {
        this._cacheScheduleProposal(sid, item)
      }
      this._attachAllScheduleProposals(sid)
    },
    retryScheduleProposalSync () {
      if (!this.canUseSchedule) return
      this.scheduleProposalSyncError = ''
      this._syncScheduleProposals(this.currentSessionId, this._sessionLoadSeq)
    },
    _scheduleActionErrorMessage (e, fallback) {
      let msg = (e && e.message) || (typeof e === 'string' ? e : '') || ''
      if (!msg || msg === 'error') return fallback
      if (/Request failed with status code/i.test(msg)
        || /Network Error|timeout|ECONNREFUSED|服务未启动/i.test(msg)) {
        return '网络异常或服务不可用，请稍后重试'
      }
      return msg
    },
    async confirmScheduleProposal (proposal) {
      if (!proposal || proposal._submitting) return
      this.$set(proposal, '_submitting', true)
      this.$set(proposal, '_error', '')
      try {
        const res = await confirmScheduleProposalApi(proposal.id)
        const data = (res && res.data) || {}
        this.$set(proposal, 'state', 'confirmed')
        if (data.taskId != null) this.$set(proposal, 'taskId', data.taskId)
        this.$set(proposal, 'taskState', data.taskState || null)
        if (data.nextRun) this.$set(proposal, 'nextRun', data.nextRun)
        if (data.title && proposal.spec) this.$set(proposal.spec, 'title', data.title)
        this.$message.success('定时任务已创建')
        this.scheduleRefreshSoon(0)
        if (typeof this.fetchSessions === 'function') this.fetchSessions()
      } catch (e) {
        this.$set(proposal, '_error', this._scheduleActionErrorMessage(e, '创建失败，请稍后重试'))
      } finally {
        this.$set(proposal, '_submitting', false)
      }
    },
    async cancelScheduleProposal (proposal) {
      if (!proposal || proposal._submitting) return
      this.$set(proposal, '_submitting', true)
      this.$set(proposal, '_error', '')
      try {
        await cancelScheduleProposalApi(proposal.id)
        this.$set(proposal, 'state', 'cancelled')
      } catch (e) {
        this.$set(proposal, '_error', this._scheduleActionErrorMessage(e, '取消失败，请稍后重试'))
      } finally {
        this.$set(proposal, '_submitting', false)
      }
    },
    viewScheduleProposalTask () {
      this.openSchedulePanel()
      this.scheduleRefreshSoon(0)
    },
    isWorkImageArtifact (artifact) {
      if (!artifact) return false
      if (artifact.type === 'image') return true
      return /\.(png|jpe?g|gif|bmp|webp)$/i.test(String(artifact.name || ''))
    },
    workImageArtifacts (msg) {
      return ((msg && msg.workArtifacts) || []).filter(a => this.isWorkImageArtifact(a))
    },
    workFileArtifacts (msg) {
      return ((msg && msg.workArtifacts) || []).filter(a => !this.isWorkImageArtifact(a))
    },
    /** 图片产物走鉴权接口取 Blob，再以内联图片展示；避免 <img> 直接请求缺少 Authorization 头 */
    async loadWorkInlineImages (msg) {
      if (!msg || !Array.isArray(msg.workArtifacts)) return
      const images = msg.workArtifacts.filter(a => this.isWorkImageArtifact(a) && !a.inlineUrl && !a._inlineLoading)
      for (const artifact of images) {
        this.$set(artifact, '_inlineLoading', true)
        try {
          const blob = await downloadWorkbenchArtifact(artifact.id)
          const url = URL.createObjectURL(blob)
          if (!this._workImageObjectUrls) this._workImageObjectUrls = []
          this._workImageObjectUrls.push(url)
          this.$set(artifact, 'inlineUrl', url)
        } catch (e) {
          this.$set(artifact, '_inlineError', true)
        } finally {
          this.$set(artifact, '_inlineLoading', false)
        }
      }
    },
    async downloadWorkArtifact (artifact) {
      if (!artifact) return
      try {
        const blob = await downloadWorkbenchArtifact(artifact.id)
        const url = URL.createObjectURL(blob)
        const link = document.createElement('a')
        link.href = url
        link.download = artifact.name
        document.body.appendChild(link)
        link.click()
        document.body.removeChild(link)
        URL.revokeObjectURL(url)
      } catch (e) {
        this.$message.error('下载失败：' + (e.message || '未知错误'))
      }
    },
    _ensureWorkClock () {
      if (this.workClockTimer) return
      this.workClockNow = Date.now()
      this.workClockTimer = setInterval(() => {
        // 隐藏实例不刷新计时，避免后台智能体每秒触发一次隐藏 DOM 重渲染
        if (!this._isActivated) return
        this.workClockNow = Date.now()
      }, 1000)
    },
    _stopWorkClock () {
      if (!this.workClockTimer) return
      clearInterval(this.workClockTimer)
      this.workClockTimer = null
    },
    _runStateKey (sessionId) {
      const sid = this._normalizeSessionId(sessionId)
      return sid == null ? null : String(sid)
    },
    _setRunState (sessionId, patch) {
      const key = this._runStateKey(sessionId)
      if (!key) return null
      if (!this._sessionRunState) this._sessionRunState = {}
      const next = { ...(this._sessionRunState[key] || {}), ...(patch || {}) }
      this._sessionRunState[key] = next
      return next
    },
    _getRunState (sessionId) {
      const key = this._runStateKey(sessionId)
      return key ? (this._sessionRunState || {})[key] || null : null
    },
    _clearRunState (sessionId) {
      const key = this._runStateKey(sessionId)
      if (key && this._sessionRunState) delete this._sessionRunState[key]
    },
    _restoreRunMessageIndex (sessionId) {
      const state = this._getRunState(sessionId)
      if (!state || !Array.isArray(this.messages) || !this.messages.length) return
      let idx = -1
      if (state.messageId != null) {
        idx = this.messages.findIndex(m => m && String(m.id) === String(state.messageId))
      }
      if (idx < 0 && state.localMessageId != null) {
        idx = this.messages.findIndex(m => m && String(m.id) === String(state.localMessageId))
      }
      if (idx < 0 && (state.status === 'RUNNING' || state.status === 'CANCELLING')) {
        for (let i = this.messages.length - 1; i >= 0; i--) {
          if (this.messages[i] && this.messages[i].role === 'assistant') {
            idx = i
            break
          }
        }
      }
      if (idx >= 0) this.currentAiMessageIndex = idx
    },
    /** 有 live SSE 但消息缓存为空时，用运行态补一条占位消息，保证流事件有目标 */
    _applyRunStatePlaceholder (sessionId) {
      const state = this._getRunState(sessionId)
      if (!state || (state.status !== 'RUNNING' && state.status !== 'CANCELLING')) return
      if (!Array.isArray(this.messages)) this.messages = []
      let idx = -1
      if (state.messageId != null) {
        idx = this.messages.findIndex(m => m && String(m.id) === String(state.messageId))
      }
      if (idx < 0 && state.localMessageId != null) {
        idx = this.messages.findIndex(m => m && String(m.id) === String(state.localMessageId))
      }
      if (idx < 0 && this.messages.length) {
        const last = this.messages[this.messages.length - 1]
        // 只有明确的占位消息才复用，避免把流事件写到历史 assistant 上
        if (last && last.role === 'assistant' && last._recoveredRun) idx = this.messages.length - 1
      }
      if (idx < 0) {
        const startedAt = Number(state.startedAt) || Date.now()
        const placeholder = {
          id: state.messageId != null ? state.messageId : state.localMessageId,
          role: 'assistant',
          content: '',
          createTime: new Date(startedAt),
          streamStartTime: startedAt,
          streamDisconnected: false,
          streamDisconnectedAt: null,
          workSteps: [],
          _runId: state.runId || null,
          _recoveredRun: true
        }
        this.messages.push(placeholder)
        idx = this.messages.length - 1
      }
      this.currentAiMessageIndex = idx
    },
    _finishRunState (sessionId, status, elapsedMs) {
      const state = this._getRunState(sessionId) || {}
      const end = Number(elapsedMs)
      return this._setRunState(sessionId, {
        status,
        elapsedMs: Number.isFinite(end) && end >= 0
          ? end
          : (state.startedAt ? Math.max(0, Date.now() - Number(state.startedAt)) : 0),
        finishedAt: Date.now()
      })
    },
    /** 刷新/重进后恢复正在运行的任务：查询 active-run，插入占位消息并轮询状态 */
    async _syncActiveRun (sessionId) {
      const sid = this._normalizeSessionId(sessionId)
      if (sid == null) return
      // 本页面已有 SSE 在消费该会话时，以 SSE 为准，不重复轮询
      if (this._isSessionInStreamingList(sid)) return
      if (this._activeRunPollTimer && this._activeRunSessionId === sid) return
      try {
        const res = await getWorkbenchActiveRun(sid)
        if (this._normalizeSessionId(this.currentSessionId) !== sid) return
        const data = res && res.code === 200 ? res.data : null
        if (!data || !data.runId) return
        this._activeRunSessionId = sid
        this._applyActiveRunPlaceholder(sid, data)
        this._startActiveRunPoll(sid, data.runId)
      } catch (e) {
        // active-run 查询失败不阻塞页面，最多表现为没有恢复占位
      }
    },
    _applyActiveRunPlaceholder (sessionId, run) {
      if (!Array.isArray(this.messages)) return
      let idx = this.messages.findIndex(m => m && m.role === 'assistant' && m._recoveredRun)
      if (run.assistantMessageId != null) {
        const existed = this.messages.findIndex(m => m && String(m.id) === String(run.assistantMessageId))
        if (existed >= 0) idx = existed
      }
      const startedAt = Number(run.startedAt) || Date.now()
      this._setRunState(sessionId, {
        runId: run.runId,
        status: run.status || 'RUNNING',
        startedAt,
        elapsedMs: null,
        messageId: run.assistantMessageId != null ? run.assistantMessageId : null,
        localMessageId: null,
        disconnected: false
      })
      if (idx < 0) {
        const placeholder = {
          id: run.assistantMessageId != null ? run.assistantMessageId : null,
          role: 'assistant',
          content: '',
          createTime: new Date(startedAt),
          streamStartTime: startedAt,
          streamDisconnected: false,
          streamDisconnectedAt: null,
          workSteps: [],
          _runId: run.runId,
          _recoveredRun: true
        }
        this.messages.push(placeholder)
        idx = this.messages.length - 1
        this._setRunState(sessionId, { localMessageId: placeholder.id })
      } else {
        const msg = this.messages[idx]
        this.$set(msg, 'streamStartTime', startedAt)
        this.$set(msg, 'streamDisconnected', false)
        this.$set(msg, 'streamDisconnectedAt', null)
        if (run.runId) this.$set(msg, '_runId', run.runId)
        this._setRunState(sessionId, { localMessageId: msg.id })
      }
      this.currentAiMessageIndex = idx
      if (!this._isSessionInStreamingList(sessionId)) {
        this.streamingSessionIds.push(sessionId)
        this.loading = this.streamingSessionIds.length > 0
        this._ensureWorkClock()
        this.$set(this.workRunIds, String(sessionId), run.runId)
      }
    },
    _startActiveRunPoll (sessionId, runId) {
      this._stopActiveRunPoll()
      this._activeRunSessionId = this._normalizeSessionId(sessionId)
      this._activeRunEventSeq = 0
      const tick = async () => {
        if (this._normalizeSessionId(this.currentSessionId) !== this._normalizeSessionId(sessionId)) {
          this._stopActiveRunPoll()
          return
        }
        try {
          const eventsRes = await getWorkbenchRunEvents(runId, this._activeRunEventSeq || 0)
          if (eventsRes && eventsRes.code === 200 && eventsRes.data
              && this._normalizeSessionId(this.currentSessionId) === this._normalizeSessionId(sessionId)) {
            this._applyRunEvents(sessionId, eventsRes.data.events || [])
            this._activeRunEventSeq = Number(eventsRes.data.nextSeq)
              || (Number(eventsRes.data.lastSeq) + 1)
              || this._activeRunEventSeq
          }
        } catch (e) {
          // 事件续传失败不阻塞状态轮询
        }
        try {
          const res = await getWorkbenchRun(runId)
          const data = res && res.code === 200 ? res.data : null
          if (!data) {
            this._finishRunState(sessionId, 'DISCONNECTED')
            await this._finishActiveRun(sessionId)
            return
          }
          if (data.status === 'RUNNING' || data.status === 'CANCELLING') {
            const patch = {
              status: data.status,
              elapsedMs: null,
              messageId: data.assistantMessageId != null ? data.assistantMessageId : undefined
            }
            const nextStartedAt = Number(data.startedAt)
            if (Number.isFinite(nextStartedAt) && nextStartedAt > 0) patch.startedAt = nextStartedAt
            this._setRunState(sessionId, patch)
            const idx = this.messages.findIndex(m => m && m.role === 'assistant' && m._recoveredRun)
            if (idx >= 0 && data.startedAt) {
              this.$set(this.messages[idx], 'streamStartTime', nextStartedAt)
            }
            return
          }
          if (data.assistantMessageId != null) {
            this._setRunState(sessionId, { messageId: data.assistantMessageId })
          }
          this._finishRunState(sessionId, data.status, data.elapsedMs)
          await this._finishActiveRun(sessionId)
        } catch (e) {
          // 单次查询失败继续轮询；任务真正结束时会返回最终状态
        }
      }
      this._activeRunPollTimer = setInterval(tick, 2000)
      tick()
    },
    _findRunMessage (sessionId) {
      const state = this._getRunState(sessionId)
      if (!Array.isArray(this.messages) || !this.messages.length) return null
      let idx = -1
      if (state && state.messageId != null) {
        idx = this.messages.findIndex(m => m && String(m.id) === String(state.messageId))
      }
      if (idx < 0 && state && state.localMessageId != null) {
        idx = this.messages.findIndex(m => m && String(m.id) === String(state.localMessageId))
      }
      if (idx < 0) {
        for (let i = this.messages.length - 1; i >= 0; i--) {
          if (this.messages[i] && this.messages[i].role === 'assistant' && this.messages[i]._recoveredRun) {
            idx = i
            break
          }
        }
      }
      return idx >= 0 ? this.messages[idx] : null
    },
    _parseReplayEvent (event) {
      if (!event) return null
      let data = event.data
      if (typeof data === 'string') {
        try { data = JSON.parse(data) } catch (e) { /* 保留原始字符串 */ }
      }
      return { eventType: event.eventType, data }
    },
    _applyRunEvents (sessionId, events) {
      if (!Array.isArray(events) || !events.length) return
      const aiMsg = this._findRunMessage(sessionId)
      for (const raw of events) {
        const event = this._parseReplayEvent(raw)
        if (!event) continue
        const type = event.eventType
        const data = event.data
        if (type === 'start') {
          if (data && data.runId) {
            this._setRunState(sessionId, { runId: data.runId, status: 'RUNNING' })
            if (aiMsg) this.$set(aiMsg, '_runId', data.runId)
          }
          if (data && data.assistantMessageId != null) {
            this._setRunState(sessionId, { messageId: data.assistantMessageId })
            if (aiMsg && aiMsg.id == null) this.$set(aiMsg, 'id', data.assistantMessageId)
          }
          continue
        }
        if (type === 'tool_step') {
          if (aiMsg) this._applyToolStep(aiMsg, data)
          continue
        }
        if (type === 'artifact') {
          if (aiMsg) {
            if (!Array.isArray(aiMsg.workArtifacts)) this.$set(aiMsg, 'workArtifacts', [])
            aiMsg.workArtifacts.push(data)
          }
          continue
        }
        if (type === 'schedule_proposal') {
          const proposal = this._parseScheduleProposalPayload(data)
          if (proposal) this._appendScheduleProposal(sessionId, proposal)
          continue
        }
        if (type === 'references' && data && Array.isArray(data.references) && aiMsg) {
          this.$set(aiMsg, 'references',
            data.references.map(r => this._normalizeReference(r)).filter(Boolean))
          continue
        }
        if (type === 'complete' || type === 'cancelled' || type === 'error') {
          const status = type === 'complete' ? 'DONE' : (type === 'cancelled' ? 'CANCELLED' : 'FAILED')
          const elapsed = data && Number(data.elapsedMs)
          this._finishRunState(sessionId, status, elapsed)
          if (aiMsg && Number.isFinite(elapsed) && elapsed >= 0) {
            this.$set(aiMsg, 'workElapsedMs', elapsed)
            this.$set(aiMsg, 'streamDuration', elapsed / 1000)
          }
        }
      }
    },
    _stopActiveRunPoll () {
      if (this._activeRunPollTimer) {
        clearInterval(this._activeRunPollTimer)
        this._activeRunPollTimer = null
      }
      this._activeRunSessionId = null
    },
    async _finishActiveRun (sessionId) {
      this._stopActiveRunPoll()
      const sid = this._normalizeSessionId(sessionId)
      const idx = this.streamingSessionIds.findIndex(id => this._normalizeSessionId(id) === sid)
      if (idx !== -1) this.streamingSessionIds.splice(idx, 1)
      this.loading = this.streamingSessionIds.length > 0
      if (this._normalizeSessionId(this.currentSessionId) !== sid) return
      this.currentAiMessageIndex = -1
      await this.loadMessages(sid)
      if (this._normalizeSessionId(this.currentSessionId) === sid) {
        this.attachWorkArtifacts(sid)
      }
    },
    _parseMessageTime (value) {
      if (!value) return 0
      if (value instanceof Date) return value.getTime()
      const ts = Date.parse(String(value).replace(/-/g, '/'))
      return Number.isFinite(ts) ? ts : 0
    },
    /** 执行耗时统一显示为 mm:ss，超过一小时显示 hh:mm:ss */
    formatWorkDuration (ms) {
      const totalSeconds = Math.max(0, Math.round((Number(ms) || 0) / 1000))
      const hours = Math.floor(totalSeconds / 3600)
      const minutes = Math.floor((totalSeconds % 3600) / 60)
      const seconds = totalSeconds % 60
      const mm = String(minutes).padStart(2, '0')
      const ss = String(seconds).padStart(2, '0')
      return hours > 0 ? `${String(hours).padStart(2, '0')}:${mm}:${ss}` : `${mm}:${ss}`
    },
    isWorkMessageStreaming (msg, index) {
      const state = this._getRunState(this.currentSessionId)
      if (state && state.status && state.status !== 'RUNNING' && state.status !== 'CANCELLING') {
        return false
      }
      if (!this.isCurrentSessionStreaming) return false
      if (state && msg) {
        if (state.messageId != null && msg.id != null) {
          return String(msg.id) === String(state.messageId)
        }
        if (state.localMessageId != null && msg.id != null) {
          return String(msg.id) === String(state.localMessageId)
        }
      }
      return index === this.currentAiMessageIndex
    },
    /** 执行耗时：优先用按会话维护的 run 状态，避免切会话后依赖全局消息索引 */
    workStepsElapsedMs (msg, index) {
      const state = this._getRunState(this.currentSessionId)
      const start = Number(msg && msg.streamStartTime) || Number(state && state.startedAt) || 0
      const sameRun = !!(state && (
        this.isWorkMessageStreaming(msg, index) ||
        (state.runId && msg && msg._runId && String(state.runId) === String(msg._runId)) ||
        (state.messageId != null && msg && msg.id != null && String(state.messageId) === String(msg.id)) ||
        (state.localMessageId != null && msg && msg.id != null && String(state.localMessageId) === String(msg.id))
      ))
      if (sameRun) {
        if (state.status === 'RUNNING' || state.status === 'CANCELLING') {
          if (start) return Math.max(0, this.workClockNow - start)
        }
        if (state.elapsedMs != null && Number.isFinite(Number(state.elapsedMs))) {
          return Math.max(0, Number(state.elapsedMs))
        }
      }
      if (msg && msg.streamDisconnectedAt && start) {
        return Math.max(0, Number(msg.streamDisconnectedAt) - start)
      }
      if (this.isWorkMessageStreaming(msg, index) && start) {
        return Math.max(0, this.workClockNow - start)
      }
      if (msg && msg.streamDuration != null) {
        return Math.max(0, Number(msg.streamDuration) * 1000)
      }
      if (msg && Number(msg.workElapsedMs) > 0) {
        return Number(msg.workElapsedMs)
      }
      // 工作台不再用相邻消息时间差兜底：那会显示占位消息创建时间，导致“计时停止/累计异常”
      if (!this.isWorkMode && typeof index === 'number' && index > 0) {
        const prev = this.messages[index - 1]
        const startMs = this._parseMessageTime(prev && prev.createTime)
        const endMs = this._parseMessageTime(msg && msg.createTime)
        if (startMs > 0 && endMs > startMs) {
          return endMs - startMs
        }
      }
      const steps = (msg && msg.workSteps) || []
      return steps.reduce((sum, step) => sum + (Number(step.elapsedMs) || 0), 0)
    },
    workStepsIconClass (msg, index) {
      if (this.isWorkMessageStreaming(msg, index)) return 'el-icon-loading is-running'
      if (msg && msg.streamDisconnected) return 'el-icon-warning-outline is-disconnected'
      return 'el-icon-cpu'
    },
    workStepIconClass (step, msg) {
      if (msg && msg.streamDisconnected && step && step.status === 'RUNNING') {
        return 'el-icon-warning-outline is-disconnected'
      }
      if (!step) return 'el-icon-circle-check'
      if (step.status === 'RUNNING') return 'el-icon-loading'
      return step.status === 'FAILED' ? 'el-icon-warning-outline' : 'el-icon-circle-check'
    },
    taskStepsIconClass (msg, index) {
      if (msg && msg.streamDisconnected) return 'el-icon-warning-outline is-disconnected'
      return 'el-icon-s-operation'
    },
    _workStepsKey (msg, index) {
      return msg.id || msg.msgId || 'msg-' + (typeof index === 'number' ? index : this.messages.indexOf(msg))
    },
    hasRunningWorkStep (msg) {
      return ((msg && msg.workSteps) || []).some(step => step.status === 'RUNNING')
    },
    toggleWorkStepsExpand (msg, index) {
      if (!msg || !(msg.workSteps || []).length) return
      const key = this._workStepsKey(msg, index)
      this.$set(this.expandedWorkSteps, key, !this.isWorkStepsExpanded(msg, index))
    },
    isWorkStepsExpanded (msg, index) {
      if (!msg || !(msg.workSteps || []).length) return false
      const override = this.expandedWorkSteps[this._workStepsKey(msg, index)]
      if (typeof override === 'boolean') return override
      // 默认：执行中展开看实时进度；执行结束后自动折叠为摘要行（与思考过程一致）
      const isCur = this.isCurrentSessionStreaming && index === this.currentAiMessageIndex
      return isCur || this.hasRunningWorkStep(msg)
    },
    workStepsSummaryText (msg, index) {
      const isLive = this.isWorkMessageStreaming(msg, index)
      const disconnected = !!(msg && msg.streamDisconnected)
      const elapsed = this.workStepsElapsedMs(msg, index)
      let text = '执行过程'
      if (disconnected) {
        text += ' · 连接已断开'
      } else if (isLive) {
        text += ' · 执行中'
      }
      if (elapsed > 0) {
        text += ' · ' + this.formatWorkDuration(elapsed)
      }
      return text
    },
    _scrollWorkStepsToEnd (index) {
      const ref = this.$refs['workStepList-' + index]
      const el = Array.isArray(ref) ? ref[0] : ref
      if (el) {
        el.scrollTop = el.scrollHeight
      }
    },
    /** 历史步骤兜底：run 收尾时写入失败会留下 RUNNING，历史回显时按已结束展示，避免一直转圈 */
    _normalizeHistoryWorkStep (step) {
      if (!step) return step
      if (step.status === 'RUNNING') {
        return { ...step, status: 'DONE', elapsedMs: 0, statusUnknown: true }
      }
      return step
    },
    workStepLabel (step, disconnected) {
      if (!step) return ''
      let detail = ''
      // 实时事件用 input，历史回显（ai_agent_run_step）用 inputSummary
      const rawInput = step.input || step.inputSummary
      try {
        const input = typeof rawInput === 'string' ? JSON.parse(rawInput) : rawInput
        detail = input && (input.command || input.file_path || input.query || input.name) || ''
      } catch (e) {
        detail = rawInput || ''
      }
      if (!detail) detail = step.toolName || ''
      if (detail.length > 90) detail = detail.slice(0, 90) + '...'
      if (step.status === 'RUNNING') {
        return (disconnected ? '连接断开时正在执行 ' : '正在执行 ') + detail
      }
      if (step.status === 'FAILED') return '执行失败 ' + detail
      return '已运行 ' + detail
    },
    previewWorkArtifact (artifact) {
      if (!artifact) return
      const resolved = this.$router.resolve({
        path: '/workArtifactPreview',
        query: { id: String(artifact.id), name: artifact.name || '' }
      })
      let href = resolved.href || ''
      if (!href) {
        this.$message.warning('预览地址解析失败')
        return
      }
      if (!/^https?:\/\//i.test(href)) {
        href = window.location.origin + (href.startsWith('/') ? href : '/' + href)
      }
      if (this.isNarrowViewport) {
        window.open(href, '_blank')
        return
      }
      this._openPanelTab('artifact-' + artifact.id, href, artifact.name || '产物预览')
    },
    async fetchSessions () {
      if (this.publicAccessDenied) return
      if (!this.agentInfo.id && !this.agentInfo.uniqueKey) return
      const requestAgentId = this.agentInfo.id
      const requestUniqueKey = this.agentInfo.uniqueKey
      try {
        const params = {
          agentId: this.agentInfo.id,
          uniqueKey: this.agentInfo.uniqueKey
        }
        if (this.isPublicPage && this.currentUserKey) {
          params.userKey = this.currentUserKey
        }
        const res = await this.currentChatApi.getSessions(params)
        // 智能体在请求期间切换时丢弃旧响应，避免旧智能体会话覆盖新智能体
        if (String(requestAgentId == null ? '' : requestAgentId) !== String(this.agentInfo.id == null ? '' : this.agentInfo.id)
            || String(requestUniqueKey || '') !== String(this.agentInfo.uniqueKey || '')) {
          return
        }
        if (res.code === 200) {
          this.sessions = res.data || []
          this.refreshKbSupplementStats()
          // 从后端 Redis 标志恢复压缩中态（刷新/重进场景），并按需启动完成轮询
          this._absorbCompactingFromSessions()
          this._syncCompactingPoll()
          const qSessionId = this._pickQueryString(this.$route.query.sessionId)
          const preferredId = qSessionId ? Number(qSessionId) : null
          const hasPreferred = preferredId != null && !Number.isNaN(preferredId)
            && this.sessions.some((s) => String(s.id) === String(preferredId))
          if (this.sessions.length && !this.currentSessionId) {
            const target = (hasPreferred
              ? this.sessions.find((s) => String(s.id) === String(preferredId))
              : null) || this.sessions[0]
            // 模式由会话自身的 source 决定，不再由页面上的模式开关决定
            this.agentMode = this.isWorkSession(target) ? 'work' : 'chat'
            if (this.isWorkMode) {
              await this.loadWorkSkills()
            }
            this.loadMessages(target.id)
          } else if (!this.sessions.length) {
            this.currentSessionId = null
            this.messages = []
          }
        }
      } catch (e) {
        console.error(e)
      }
    },
    /** 会话切换完成：首帧滚底并关闭 loading */
    _finishSessionSwitch (forceScroll = true, loadSeq, sessionId) {
      const sid = this._normalizeSessionId(sessionId != null ? sessionId : this.currentSessionId)
      if (this._normalizeSessionId(this.currentSessionId) !== sid) return
      if (loadSeq != null && loadSeq < this._sessionLoadSeq) return
      if (this._sessionIsWork(sid)) {
        this.attachWorkArtifacts(sid)
      }
      if (this._suppressFinishScrollForTrialFeedback) {
        this._suppressFinishScrollForTrialFeedback = false
        this.sessionSwitchLoading = false
        return
      }
      this.$nextTick(() => {
        if (loadSeq != null && loadSeq < this._sessionLoadSeq) return
        if (this._normalizeSessionId(this.currentSessionId) !== sid) return
        requestAnimationFrame(() => {
          this._scrollSessionToEnd(forceScroll)
          this.sessionSwitchLoading = false
          // 目录：消息就位后初始化一次高亮，并刷新聊天区宽度（会话切换也会引起布局变化）
          this.updateActiveToc()
          this._syncChatAreaWidth()
          if (forceScroll) {
            requestAnimationFrame(() => this._scrollSessionToEnd(true))
          }
        })
      })
    },
    _scrollSessionToEnd (forceScroll = true) {
      const el = this.$refs.messagesContainer
      if (!el) return
      if (forceScroll) {
        this.chatStickToBottom = true
        el.scrollTop = el.scrollHeight
      } else {
        const nearBottom = el.scrollTop + el.clientHeight >= el.scrollHeight - 200
        if (nearBottom) {
          this.chatStickToBottom = true
          el.scrollTop = el.scrollHeight
        }
      }
    },
    /** 切走前：刷流式缓冲并将当前视图写入内存快照 */
    _persistSessionBeforeLeave (prevSessionId) {
      const prev = this._normalizeSessionId(prevSessionId)
      if (prev == null) return
      this._saveSessionViewCache(prev)
      if (this._isSessionInStreamingList(prev)) {
        if (this.streamFlushTimer != null) {
          clearTimeout(this.streamFlushTimer)
          this.streamFlushTimer = null
        }
        const prevAiMsg = this.currentAiMessageIndex >= 0 && this.messages[this.currentAiMessageIndex]
          ? this.messages[this.currentAiMessageIndex]
          : null
        if (prevAiMsg) this.flushStreamChunk(prevAiMsg)
      }
    },
    /** 用户点击会话：立刻切换选中态 + loading，内容异步从缓存/接口填充 */
    _beginInstantSessionSwitch (sid, prevSessionId) {
      const target = this._normalizeSessionId(sid)
      const prev = this._normalizeSessionId(prevSessionId)
      if (prev != null && prev !== target) {
        this._persistSessionBeforeLeave(prev)
      }
      this._clearStreamChunkBuffers()
      this.currentSessionId = target
      this.newTopicPending = false
      this.currentStreamController = this.streamingControllers[target]
        || this.streamingControllers[String(target)]
        || null
      this.sessionSwitchLoading = true
      this.messages = []
      this.hasMoreMessages = false
      this.currentAiMessageIndex = -1
      this.activeTocIndex = -1
      this.tocHoverIndex = -1
    },
    handleSessionClick (sessionId) {
      if (this.scheduleOpen) this.scheduleOpen = false
      const sid = this._normalizeSessionId(sessionId)
      const session = this.sessions.find(s => s.id != null && String(s.id) === String(sid))
      if (session) {
        const targetMode = this.isWorkSession(session) ? 'work' : 'chat'
        if (targetMode !== this.agentMode) {
          this.agentMode = targetMode
          if (targetMode === 'work') {
            this.loadWorkSkills()
          }
        }
      }
      if (this.skillPanelActive) {
        this.closeSkillPanel()
        if (sid === this._normalizeSessionId(this.currentSessionId)) return
      }
      if (sid === this._normalizeSessionId(this.currentSessionId)) return
      this.closeReferencePanel()
      const prevSessionId = this._normalizeSessionId(this.currentSessionId)
      this._beginInstantSessionSwitch(sid, prevSessionId)
      if (!this._isSessionInStreamingList(sid)) {
        const dotIdx = this.sessionIdsWithRedDot.findIndex(id => this._normalizeSessionId(id) === sid)
        if (dotIdx !== -1) this.sessionIdsWithRedDot.splice(dotIdx, 1)
      }
      if (this.useDrawerSidebar) this.sidebarVisible = false
      this.$nextTick(() => {
        this.loadMessages(sid, { prevSessionId, instantSwitch: true })
      })
    },
    async loadMessages (sessionId, opts = {}) {
      sessionId = this._normalizeSessionId(sessionId)
      if (sessionId == null) return
      const loadSeq = ++this._sessionLoadSeq
      // 每次会话激活都从数据库同步草案（缓存命中或活跃运行提前返回时也执行）
      this._syncScheduleProposals(sessionId, loadSeq)
      const instantSwitch = !!(opts && opts.instantSwitch)
      const prevSessionId = this._normalizeSessionId(
        opts.prevSessionId != null ? opts.prevSessionId : this.currentSessionId
      )
      let sessionSwitched = prevSessionId !== sessionId

      if (!instantSwitch) {
        if (prevSessionId && sessionSwitched) {
          this._persistSessionBeforeLeave(prevSessionId)
        }
        this._clearStreamChunkBuffers()
        this.currentSessionId = sessionId
        this.compactedUsage = null
        this.hasFreshUsageThisLoad = false
        // compactingContext 不再重置：它由 compactingSessionIds + currentSessionId 派生，
        // 切到此会话若它在压缩中则自动显示 loading，否则正常——不会串其他会话的压缩态
        // 从会话列表恢复压缩态：session.historySummary 非空表示该会话已压缩（刷新/切走再切回场景），
        // 据此让圆环显示"已压缩"标记；占用再次涨到≥50%时可再次压缩（canToggleCompact 已处理）
        const sess = sessionId != null
          ? (this.sessions.find(s => String(s.id) === String(sessionId)) || null)
          : null
        this.historySummaryLoaded = !!(sess && sess.historySummary)
        // 从后端 Redis 标志恢复"压缩中"态：sess.compacting=true 表示后端仍在压缩（刷新/重进场景）。
        // 仅恢复非 in-flight 的会话（in-flight 由 _doCompact axios 回调自管）。
        if (sess && sess.compacting === true) {
          const inFlight = this._compactInFlight || new Set()
          if (!inFlight.has(String(this._normalizeSessionId(sessionId)))) {
            this._setCompacting(sessionId, true)
          }
        }
        // 切到压缩中的会话（重进恢复）时启动完成轮询；本实例发起的压缩(in-flight)不轮询
        this._syncCompactingPoll()
        this.newTopicPending = false
        this.currentStreamController = this.streamingControllers[sessionId]
          || this.streamingControllers[String(sessionId)]
          || null
        if (sessionSwitched) {
          this.sessionSwitchLoading = true
        }
      } else {
        sessionSwitched = true
      }

      const cached = sessionSwitched ? (this._sessionViewCache || {})[String(sessionId)] : null
      const hadCache = !!cached
      if (sessionSwitched && !instantSwitch && !hadCache) {
        this.messages = []
        this.hasMoreMessages = false
      }

      const apiPromise = Promise.all([
        this._fetchKnowledgeSelection(sessionId),
        // 首次加载放大到 30 条（约 15 组问答），让对话目录一进来就能显示到上限约 10 条横线；
        // 更早的仍靠上滑按 10 条一页加载。
        this.currentModeApi.getMessages(sessionId, { pageSize: 30 })
      ])

      if (hadCache && sessionSwitched) {
        await this.$nextTick()
        if (!this._isSessionLoadStale(loadSeq, sessionId)) {
          this._applySessionViewCache(cached)
          this._attachAllScheduleProposals(sessionId)
          // 优先按 run 状态里的 messageId 恢复当前消息；找不到时保留 -1，
          // 计时已经不再依赖这个全局索引。
          this._restoreRunMessageIndex(sessionId)
          if (!this._isSessionInStreamingList(sessionId)) {
            await new Promise(resolve => requestAnimationFrame(resolve))
            if (!this._isSessionLoadStale(loadSeq, sessionId)) {
              this._finishSessionSwitch(true, loadSeq, sessionId)
            }
          }
        }
      }

      try {
        const [kbRes, msgRes] = await apiPromise
        if (this._isSessionLoadStale(loadSeq, sessionId)) return

        await this._applyKnowledgeSelection(sessionId, kbRes)
        if (this._isSessionLoadStale(loadSeq, sessionId)) return

        if (msgRes.code !== 200) {
          this.$message.error((msgRes && msgRes.msg) || '加载消息失败')
          this._finishSessionSwitch(sessionSwitched, loadSeq, sessionId)
          return
        }

        const payload = msgRes.data
        const list = Array.isArray(payload) ? payload : (payload && payload.list) || []
        const hasMore = Array.isArray(payload) ? false : (payload && payload.hasMore === true)
        if (this._isSessionInStreamingList(sessionId)) {
          this._applyRunStatePlaceholder(sessionId)
          this._finishSessionSwitch(sessionSwitched, loadSeq, sessionId)
          return
        }

        this.loadAttachments(sessionId, loadSeq)

        let mapped = applyIdleNewTopicDividers(this._mapApiMessagesToList(list))
        mapped = mergeMessageAttachments(mapped, this.boundSessionAttachments)
        // mergeMessageAttachments 会整块替换 user 消息的 attachments，丢掉内存里注入的 processStat（附件字数）。
        // mapped 中 assistant 已带 attachmentSummary（后端 attachment_summary_json 反序列化），此处同步重注入，
        // 不依赖 loadAttachments 异步回调，消除"切走再切回时附件字数先显示后消失"的窗口。
        this.messages = mapped
        this._attachAllScheduleProposals(sessionId)
        this._reinjectAttachmentSummaryToUserMsgs()
        this._thinkParseCache = {}
        this._stableContentCache = {}
        this._stableRefsCache = {}
        this._touchSessionLastActivity(sessionId, mapped)
        if (this.feedbackFormOpenMessageId != null) {
          const fid = String(this.feedbackFormOpenMessageId)
          const fm = mapped.find(x => x.role === 'assistant' && x.id != null && String(x.id) === fid)
          if (fm) this.feedbackFormMsg = fm
        }
        this._syncFeedbackStateFromMessages(mapped)
        this._lastSubmittedFeedback = null
        this.hasMoreMessages = hasMore
        this.currentAiMessageIndex = -1
        this._saveSessionViewCache(sessionId)

        this._finishSessionSwitch(sessionSwitched, loadSeq, sessionId)

        this.refreshKbSupplementMap()
        this.refreshKbSupplementStats()
        // 刷新/重进/切回会话：如果后端仍有运行中的任务，恢复占位与轮询
        this._syncActiveRun(sessionId)
      } catch (e) {
        console.error(e)
        if (!this._isSessionLoadStale(loadSeq, sessionId)) {
          this.currentAiMessageIndex = -1
          this._finishSessionSwitch(sessionSwitched, loadSeq, sessionId)
        }
      }
    },
    _syncFeedbackStateFromMessages (messages) {
      const map = {}
      for (const m of (messages || [])) {
        if (m.role !== 'assistant' || !m.id) continue
        const mid = typeof m.id === 'number' ? m.id : Number(m.id)
        if (isNaN(mid)) continue
        const versions = m.versions || []
        if (versions.length > 0) {
          for (let i = 0; i < versions.length; i++) {
            const v = versions[i]
            const vo = (v && v.versionOrder != null) ? v.versionOrder : i + 1
            const k = `${mid}_${vo}`
            if (v && v.liked) map[k] = 'like'
            else if (v && v.disliked) map[k] = 'dislike'
            else map[k] = null
          }
        }
        const k0 = `${mid}_0`
        if (m.liked) map[k0] = 'like'
        else if (m.disliked) map[k0] = 'dislike'
        else map[k0] = null
      }
      // 本地已提交的反馈优先；messageId_0 需软迁移：regenerate 后反馈已迁到上一版本，将本地 messageId_0 映射到最后一版的 versionOrder
      for (const [k, v] of Object.entries(this.feedbackStateMap || {})) {
        if (v !== 'like' && v !== 'dislike') continue
        if (k.endsWith('_0')) {
          const mid = k.replace(/_0$/, '')
          const m = (messages || []).find(x => x.role === 'assistant' && String(x.id) === mid)
          const vers = (m && m.versions) || []
          if (vers.length > 0) {
            const last = vers[vers.length - 1]
            const lastVo = (last && last.versionOrder != null) ? last.versionOrder : vers.length
            map[`${mid}_${lastVo}`] = v
          } else {
            map[k] = v
          }
        } else {
          map[k] = v
        }
      }
      this.feedbackStateMap = map
    },
    /** 将 API 返回的消息列表映射为组件格式，含 messageOrder 用于上滑加载更多 */
    _mapApiMessagesToList (list) {
      const mapRef = (refs) => (refs && refs.length) ? refs.map(r => this._normalizeReference(r)).filter(Boolean) : []
      const mapSteps = (steps) => {
        if (!steps) return []
        let arr = steps
        if (typeof steps === 'string') {
          try { arr = JSON.parse(steps) } catch (e) { return [] }
        }
        return Array.isArray(arr) ? arr : []
      }
      return (list || []).map(m => {
        const mainContent = (m.content || m.messageContent || '').trim()
        let versions = (m.versions && m.versions.length)
          ? m.versions.map(v => ({
            versionOrder: v.versionOrder ?? v.version_order ?? null,
            content: v.content || '',
            references: mapRef(v.references),
            sentenceRefs: this._normalizeSentenceRefs(v.sentenceRefs || v.sentence_refs),
            liked: v.liked || false,
            disliked: v.disliked || false,
            usedWebSearch: !!(v.usedWebSearch || v.used_web_search)
          }))
          : []
        // 防护：versions 仅历史版本，不含当前 content
        if (versions.length > 0 && mainContent) {
          versions = versions.filter(v => (v.content || '').trim() !== mainContent)
        }
        // 防护：后端可能重复写入同一内容，按 content 去重保留首次出现，避免出现 3 页但只点过一次重新回答
        if (versions.length > 1) {
          const seen = new Set()
          versions = versions.filter(v => {
            const key = (v.content || '').trim()
            if (!key || seen.has(key)) return false
            seen.add(key)
            return true
          })
        }
        return {
          id: m.id ? (typeof m.id === 'number' ? m.id : Number(m.id)) : null,
          role: m.role || m.messageRole || 'assistant',
          content: m.content || m.messageContent || '',
          liked: m.liked || false,
          disliked: m.disliked || false,
          references: mapRef(m.references),
          sentenceRefs: this._normalizeSentenceRefs(m.sentenceRefs || m.sentence_refs),
          attachmentSummary: m.attachmentSummary || null,
          contextUsage: m.contextUsage || null,
          workSteps: (m.workSteps || []).map(step => this._normalizeHistoryWorkStep(step)),
          workElapsedMs: Number(m.workElapsedMs != null ? m.workElapsedMs : (m.work_elapsed_ms || 0)) || 0,
          workStepsCount: Number(m.workStepsCount != null ? m.workStepsCount : (m.work_steps_count || 0)) || 0,
          workStepsCleaned: Number(m.workStepsCleaned != null ? m.workStepsCleaned : (m.work_steps_cleaned || 0)) === 1,
          taskSteps: mapSteps(m.taskSteps || m.task_steps),
          documentIds: m.documentIds || null,
          versions,
          currentVersionIndex: versions.length,
          messageOrder: m.messageOrder != null ? m.messageOrder : (m.message_order != null ? m.message_order : null),
          createTime: m.createTime || m.create_time || null,
          usedWebSearch: !!(m.usedWebSearch || m.used_web_search)
        }
      })
    },
    /** 消息区域滚动：接近顶部时触发加载更早消息；更新「回到底部」按钮显隐；维护流式是否跟底 */
    handleSessionListScroll () {
      // macOS 风格：滚动时显示滚动条，停止 600ms 后淡出隐藏
      if (!this.sessionListScrolling) this.sessionListScrolling = true
      if (this._sessionListScrollTimer != null) {
        clearTimeout(this._sessionListScrollTimer)
      }
      this._sessionListScrollTimer = setTimeout(() => {
        this.sessionListScrolling = false
        this._sessionListScrollTimer = null
      }, 600)
    },
    handleMessagesScroll () {
      // rAF 合批：避免滚动每帧写 Vue 响应式导致掉帧
      if (this._messagesScrollRaf != null) return
      this._messagesScrollRaf = requestAnimationFrame(() => {
        this._messagesScrollRaf = null
        this._applyMessagesScrollState()
      })
    },
    _applyMessagesScrollState () {
      const el = this.$refs.messagesContainer
      if (!el) return
      const scrollTop = el.scrollTop
      const prevTop = this._messagesScrollPrevTop
      this._messagesScrollPrevTop = scrollTop

      const distBottom = el.scrollHeight - scrollTop - el.clientHeight
      const stickResumePx = 80
      if (!this._programmaticScrollLock) {
        if (typeof prevTop === 'number' && scrollTop < prevTop - 1) {
          if (this.chatStickToBottom) this.chatStickToBottom = false
        } else if (distBottom <= stickResumePx) {
          if (!this.chatStickToBottom) this.chatStickToBottom = true
        }
      }

      const threshold = 120
      const showBtn = distBottom > threshold && el.scrollHeight > el.clientHeight + threshold
      if (this.showScrollToBottom !== showBtn) {
        this.showScrollToBottom = showBtn
      }
      if (this.hasMoreMessages && !this.loadingMoreOlder && this.messages.length > 0 && scrollTop < 100) {
        this.loadMoreOlderMessages()
      }
      this.updateActiveToc()
    },
    /** 对话目录：将消息内容转成可读纯文本（去代码块/HTML/Markdown 标记，压缩空白） */
    _tocPlainText (str) {
      if (!str) return ''
      return String(str)
        .replace(/```[\s\S]*?```/g, ' ')
        .replace(/<[^>]+>/g, ' ')
        .replace(/[*_`#>~|]/g, ' ')
        .replace(/\s+/g, ' ')
        .trim()
    },
    /** 对话目录：鼠标悬停某条，记录目标组并计算预览浮层的垂直位置 */
    onTocItemHover (g, event) {
      if (this._tocTipHideTimer) {
        clearTimeout(this._tocTipHideTimer)
        this._tocTipHideTimer = null
      }
      this.tocHoverIndex = g.globalIndex
      const toc = this.$refs.chatToc
      const item = event && event.currentTarget
      if (toc && item) {
        const tocRect = toc.getBoundingClientRect()
        const itemRect = item.getBoundingClientRect()
        this.tocTipTop = Math.max(0, itemRect.top - tocRect.top)
      }
    },
    /** 对话目录：离开条目/浮层时延迟隐藏（给 120ms 缓冲，允许从条目滑到预览浮层） */
    onTocItemLeave () {
      if (this._tocTipHideTimer) clearTimeout(this._tocTipHideTimer)
      this._tocTipHideTimer = setTimeout(() => {
        this.tocHoverIndex = -1
        this._tocTipHideTimer = null
      }, 120)
    },
    /** 对话目录：鼠标进入预览浮层，取消隐藏 */
    cancelTocTipHide () {
      if (this._tocTipHideTimer) {
        clearTimeout(this._tocTipHideTimer)
        this._tocTipHideTimer = null
      }
    },
    /** 对话目录：点击某条，把聊天区滚动到对应问答组 */
    jumpToToc (idx) {
      if (this._tocTipHideTimer) {
        clearTimeout(this._tocTipHideTimer)
        this._tocTipHideTimer = null
      }
      this.tocHoverIndex = -1
      const c = this.$refs.messagesContainer
      const a = c && c.querySelector('[data-toc-index="' + idx + '"]')
      if (a) {
        // 向上跳转会自然触发「上滑则取消跟底」，无需程序化滚动锁；smooth 落点即对应问答组
        a.scrollIntoView({ behavior: 'smooth', block: 'start' })
      }
      this.activeTocIndex = idx
      this._autoScrollTocToActive()
    },
    /** 对话目录：把目录面板内选中项滚动到面板垂直居中 */
    _autoScrollTocToActive () {
      const list = this.$refs.tocList
      if (!list) return
      const active = list.querySelector('.chat-toc-item.is-active')
      if (!active) return
      const listRect = list.getBoundingClientRect()
      const itemRect = active.getBoundingClientRect()
      const targetTop = (list.scrollTop + (itemRect.top - listRect.top)) - (list.clientHeight - itemRect.height) / 2
      list.scrollTop = Math.max(0, targetTop)
    },
    /** 对话目录：滚动侦测——当前可见的问答组高亮，并把选中项居中 */
    updateActiveToc () {
      const c = this.$refs.messagesContainer
      if (!c) return
      const groups = this.tocGroups
      if (!groups.length) {
        if (this.activeTocIndex !== -1) this.activeTocIndex = -1
        return
      }
      const anchors = c.querySelectorAll('[data-toc-index]')
      if (!anchors.length) {
        if (this.activeTocIndex !== 0) {
          this.activeTocIndex = 0
          this._autoScrollTocToActive()
        }
        return
      }
      const cRectTop = c.getBoundingClientRect().top
      let active = 0
      let found = false
      for (let i = 0; i < anchors.length; i++) {
        const a = anchors[i]
        const idx = Number(a.getAttribute('data-toc-index'))
        const top = a.getBoundingClientRect().top - cRectTop
        // 该问答组已滚到/越过触发线：取最靠下的一组作为当前高亮
        if (top <= 90) {
          if (idx > active) active = idx
          found = true
        }
      }
      if (found && this.activeTocIndex !== active) {
        this.activeTocIndex = active
        this._autoScrollTocToActive()
      } else if (!found && this.activeTocIndex !== 0) {
        this.activeTocIndex = 0
        this._autoScrollTocToActive()
      }
    },
    /** 测量聊天区宽度，用于判断是否显示对话目录（引用面板开合会导致变化） */
    _syncChatAreaWidth () {
      const el = this.$refs.chatArea
      this.chatAreaWidth = el ? el.clientWidth : 0
    },
    async loadMoreOlderMessages () {
      const sessionId = this.currentSessionId
      if (!sessionId || !this.hasMoreMessages || this.loadingMoreOlder) return
      const first = this.messages[0]
      const beforeOrder = first && (first.messageOrder != null ? first.messageOrder : first.message_order)
      if (beforeOrder == null) return
      this.loadingMoreOlder = true
      const container = this.$refs.messagesContainer
      const oldScrollHeight = container ? container.scrollHeight : 0
      const oldScrollTop = container ? container.scrollTop : 0
      try {
        const res = await this.apiForSession(sessionId).getMessages(sessionId, { beforeMessageOrder: beforeOrder, pageSize: 10 })
        if (res.code !== 200 || this.currentSessionId !== sessionId) return
        const payload = res.data
        const list = Array.isArray(payload) ? payload : (payload && payload.list) || []
        const hasMore = Array.isArray(payload) ? false : (payload && payload.hasMore === true)
        const mapped = this._mapApiMessagesToList(list)
        if (mapped.length > 0) {
          this.messages = mergeMessageAttachments(
            applyIdleNewTopicDividers([...mapped, ...this.messages]),
            this.boundSessionAttachments
          )
          this._attachAllScheduleProposals(sessionId)
          this._reinjectAttachmentSummaryToUserMsgs()
          this._syncFeedbackStateFromMessages(this.messages)
          this.refreshKbSupplementMap()
        }
        this.hasMoreMessages = hasMore
        this.$nextTick(() => {
          if (container) {
            const newScrollHeight = container.scrollHeight
            container.scrollTop = oldScrollTop + (newScrollHeight - oldScrollHeight)
          }
        })
      } catch (e) {
        console.error(e)
      } finally {
        this.loadingMoreOlder = false
      }
    },
    openWorkbenchSkills () {
      if (this.isPublicPage) {
        if (!this.canUseWorkbench) return
        this.closeReferencePanel()
        this.workSkillDrawerVisible = true
        return
      }
      this.$router.push({
        path: '/workbenchSkills',
        query: { returnTo: this.$route.fullPath, generalWork: this.isGeneralAgent ? '1' : '0' }
      })
    },
    /** 开启新会话：模式只在此时选择，之后由会话自身的 source 决定 */
    openNewSessionDialog () {
      if (this.createSessionSubmitting) return
      this.newSessionModeVisible = true
    },
    chooseNewSessionMode (mode) {
      if (mode === 'work' && !this.canUseWorkbench) return
      if (mode !== 'chat' && mode !== 'work') return
      this.newSessionModeVisible = false
      if (this.useDrawerSidebar) this.sidebarVisible = false
      this.createSession(mode)
    },
    async createSession (mode) {
      if (this.createSessionSubmitting) return
      const targetMode = mode === 'chat' || mode === 'work'
        ? mode
        : (this.isWorkMode ? 'work' : 'chat')
      if (targetMode === 'work' && !this.canUseWorkbench) return
      this.createSessionSubmitting = true
      this.closeReferencePanel()
      const defaultTitle = '新会话'
      try {
        // 切走前先持久化当前会话视图缓存（含压缩态），与 loadMessages 的 _persistSessionBeforeLeave 一致，
        // 避免新会话创建后旧会话压缩态在缓存里丢成旧值
        const prevSessionId = this._normalizeSessionId(this.currentSessionId)
        if (prevSessionId) this._persistSessionBeforeLeave(prevSessionId)
        const params = {
          agentId: this.agentInfo.id,
          uniqueKey: this.agentInfo.uniqueKey,
          title: defaultTitle
        }
        if (this.isPublicPage && this.currentUserKey) {
          params.userKey = this.currentUserKey
        }
        const api = targetMode === 'work' ? workbenchChatApi : this.currentChatApi
        const res = await api.createSession(params)
        if (res.code === 200) {
          const session = res.data
          this.agentMode = targetMode
          this.sessions.unshift(session)
          this.currentSessionId = session.id
          this.messages = []
          this.newTopicPending = false
          this.attachments = []
          this.boundSessionAttachments = []
          // 新会话是空会话，必须清空上个会话残留的压缩态，否则 compactedUsage/historySummaryLoaded
          // 泄漏进来导致进度条误显「已压缩/对勾」或错误百分比。与 loadMessages 切换路径的复位一致。
          this.compactedUsage = null
          this.historySummaryLoaded = false
          this.hasFreshUsageThisLoad = false
          // 新会话默认：开知识库、关联网（不继承上一会话联网状态）
          this.enableKnowledge = this.kbDefaultEnabled
          this.enableWebSearch = false
          this.webSearchPreferenceFromRedis = false
          this.userManuallyEnabledWebSearch = false
          this._applyKnowledgeToggleState()
          this._persistKnowledgeSelection()
          if (targetMode === 'work') {
            await this.loadWorkSkills()
          }
        }
      } catch (e) {
        console.error(e)
      } finally {
        this.createSessionSubmitting = false
      }
    },
    editSession (item) {
      this.editSessionItem = item
      this.editSessionTitle = (item.title || '未命名会话').slice(0, 50)
      this.editSessionDialogVisible = true
    },
    /**
     * el-dialog 的 before-close 会传入 done（即 hide），必须调用 done() 才能正确关闭。
     */
    handleEditSessionDialogClose (done) {
      this.editSessionItem = null
      this.editSessionTitle = ''
      if (typeof done === 'function') {
        done()
      } else {
        this.editSessionDialogVisible = false
      }
    },
    deleteSession (item) {
      this.deleteConfirmItem = item
      this.deleteConfirmVisible = true
    },
    handleSessionAction (cmd, item) {
      if (cmd === 'top') this.toggleSessionTop(item)
      else if (cmd === 'edit') this.editSession(item)
      else if (cmd === 'delete') this.deleteSession(item)
    },
    async toggleSessionTop (item) {
      if (!item || item.id == null) return
      if (this.isWorkSession(item)) {
        this.$message.info('工作会话暂不支持置顶')
        return
      }
      const target = !item.isTop
      try {
        await this.currentChatApi.setSessionTop(item.id, target)
        item.isTop = target
        this._sortSessions()
      } catch (e) {
        console.error(e)
        this.$message.error(target ? '置顶失败' : '取消置顶失败')
      }
    },
    _sortSessions () {
      // 与后端一致：置顶优先，其次最后活跃（updateTime）倒序，再按创建时间倒序
      const ts = v => { const n = v ? new Date(v).getTime() : 0; return isNaN(n) ? 0 : n }
      this.sessions = this.sessions.slice().sort((a, b) => {
        const at = a.isTop ? 1 : 0
        const bt = b.isTop ? 1 : 0
        if (at !== bt) return bt - at
        const d = ts(b.updateTime) - ts(a.updateTime)
        if (d !== 0) return d
        return ts(b.createTime) - ts(a.createTime)
      })
    },
    // 提问自动置顶：流式结束后把当前会话的最后活跃时间刷到本地最新，使其跳到未置顶组最前
    _touchSessionActive (sessionId) {
      if (sessionId == null) return
      const item = this.sessions.find(s => s.id != null && String(s.id) === String(sessionId))
      if (!item) return
      item.updateTime = new Date().toISOString()
      this._sortSessions()
    },
    _isSameDay (a, b) {
      return a && b && a.getFullYear() === b.getFullYear()
        && a.getMonth() === b.getMonth()
        && a.getDate() === b.getDate()
    },
    handleDeleteConfirmClose (done) {
      this.deleteConfirmItem = null
      if (typeof done === 'function') {
        done()
      } else {
        this.deleteConfirmVisible = false
      }
    },
    handleDeleteConfirmCancel () {
      this.deleteConfirmItem = null
      this.deleteConfirmVisible = false
    },
    async deleteConfirmExecute () {
      const item = this.deleteConfirmItem
      if (!item || this.deleteConfirmSubmitting) return
      this.deleteConfirmSubmitting = true
      try {
        await this.apiForSession(item.id).deleteSession(item.id)
        this.deleteConfirmVisible = false
        this.deleteConfirmItem = null
        if (item.id != null) {
          if (this._sessionViewCache) delete this._sessionViewCache[String(item.id)]
        }
        this.sessions = this.sessions.filter(s => String(s.id) !== String(item.id))
        if (String(this.currentSessionId) === String(item.id)) {
          const target = this.sessions.find(s => this.isWorkSession(s) === this.isWorkMode)
          this.currentSessionId = target ? target.id : null
          this.messages = []
          this.currentAiMessageIndex = -1
          this.attachments = []
          this.boundSessionAttachments = []
          if (target) {
            this.loadMessages(target.id)
          }
          // 没有剩余会话时保持空态：新模式只在「开启新会话」时选择
        }
      } catch (e) {
        console.error(e)
        this.$message.error('删除失败')
      } finally {
        this.deleteConfirmSubmitting = false
      }
    },
    openPublishButton () {
      const url = String(this.agentInfo.publishButtonUrl || '').trim()
      if (!/^https?:\/\/\S+$/i.test(url)) {
        this.$message.warning('发布页按钮跳转地址无效')
        return
      }
      const win = window.open(url, '_blank', 'noopener,noreferrer')
      if (win) win.opener = null
    },
    handlePublicLogout () {
      this.logoutConfirmVisible = true
    },
    handleLogoutConfirmClose (done) {
      if (typeof done === 'function') {
        done()
      } else {
        this.logoutConfirmVisible = false
      }
    },
    handleLogoutConfirmCancel () {
      this.logoutConfirmVisible = false
    },
    logoutConfirmExecute () {
      if (this.logoutConfirmSubmitting) return
      this.logoutConfirmSubmitting = true
      this.logoutConfirmVisible = false
      const returnPath = this.$route.fullPath && this.$route.fullPath.startsWith('/public/chat')
        ? this.$route.fullPath
        : '/public/chat'
      this.$store.dispatch('LogOut').then(() => {
        enterPublicChatFlow(returnPath)
        location.href = `/login?redirect=${encodeURIComponent(returnPath)}`
      }).catch(() => {}).finally(() => {
        this.logoutConfirmSubmitting = false
      })
    },
    /** 发布页无权访问时：退出当前账号并重新登录 */
    switchAccountForPublicAccess () {
      const returnPath = this.$route.fullPath || '/public/chat'
      const goLogin = () => {
        enterPublicChatFlow(returnPath)
        location.href = `/login?redirect=${encodeURIComponent(returnPath)}`
      }
      if (!getToken()) {
        goLogin()
        return
      }
      this.$store.dispatch('LogOut').then(goLogin).catch(goLogin)
    },
    async editSessionConfirm () {
      if (this.editSessionSubmitting) return
      const title = (this.editSessionTitle || '').trim()
      if (!title) {
        this.$message.warning('标题不能为空')
        return
      }
      if (title.length > 50) {
        this.$message.warning('标题不能超过50个字符')
        return
      }
      const item = this.editSessionItem
      this.handleEditSessionDialogClose()
      if (!item) return
      this.editSessionSubmitting = true
      try {
        const res = await this.apiForSession(item.id).updateSession(item.id, title)
        if (res.code === 200) {
          const idx = this.sessions.findIndex(s => s.id === item.id)
          if (idx !== -1) this.$set(this.sessions[idx], 'title', title)
        } else {
          this.$message.error(res.msg || '更新失败')
        }
      } catch (e) {
        console.error(e)
        this.$message.error('更新失败')
      } finally {
        this.editSessionSubmitting = false
      }
    },
    /**
     * @param {{ force?: boolean }} [opts] force=true 时跳过短防抖（仅评分弹窗等程序化发送使用）
     */
    applySlashNewTopic () {
      this.newTopicPending = true
      this.inputMessage = ''
      // 仅清对话上下文（new_topic → 后端不带上文）；知识库/联网/技能选择保持当前状态不变
      this.$nextTick(() => {
        const el = this.$refs.mainChatInput && this.$refs.mainChatInput.$el
        const textarea = el && el.querySelector('textarea')
        if (textarea) textarea.focus()
      })
    },
    cancelNewTopicPending () {
      this.newTopicPending = false
    },
    onMainChatInput (val) {
      if (isSlashNewTopicComplete(val)) {
        this.applySlashNewTopic()
      }
    },
    _touchSessionLastActivity (sessionId, messages) {
      if (!sessionId) return
      const at = getLastConversationActivityAt(messages) || Date.now()
      this.$set(this.sessionLastActivityAt, sessionId, at)
    },
    resolveOutgoingMessage (raw) {
      const sid = this.currentSessionId
      const fallback = sid ? this.sessionLastActivityAt[sid] : null
      return resolveNewTopicOnSend(raw, this.newTopicPending, this.messages, Date.now(), fallback)
    },
    /** 加载当前会话有效模型能力；失败时静默降级，不阻塞聊天 */
    async loadSessionModelCapability () {
      const sid = this.currentSessionId
      if (!sid || !this.currentChatApi || !this.currentChatApi.getSessionCapability) {
        this.sessionModelCapability = null
        return
      }
      try {
        const res = await this.currentChatApi.getSessionCapability(sid)
        if (String(this.currentSessionId) !== String(sid)) return
        this.sessionModelCapability = res && res.code === 200 ? res.data : null
      } catch (e) {
        if (String(this.currentSessionId) === String(sid)) this.sessionModelCapability = null
      }
    },
    /** 非多模态模型 + 历史存在 skipped 图片：发送前提示历史图片不在上下文中 */
    warnHistoricalSkippedImagesIfNeeded () {
      const cap = this.sessionModelCapability
      if (!cap || cap.multimodal) return
      if (!this.hasHistoricalSkippedImage) return
      const key = `${this.currentSessionId}:${cap.modelId}`
      if (this._historicalSkipWarnedKey === key) return
      this._historicalSkipWarnedKey = key
      this.$message.warning('历史图片未包含在当前模型上下文中。请重新上传图片，或切换支持多模态的模型')
    },
    async sendWorkMessage (opts) {
      const force = opts && opts.force === true
      const rawContent = (this.inputMessage || '').trim()
      if (!rawContent) return
      this.warnHistoricalSkippedImagesIfNeeded()
      let sessionIdForThisStream = this.currentSessionId
      if (!sessionIdForThisStream || !this._sessionIsWork(sessionIdForThisStream)) {
        // 注意：createSession 内部用 createSessionSubmitting 防重入，这里不能再占用同一标志，
        // 否则 createSession 会直接 return，导致工作模式空态下发送无法建会话。
        if (this.creatingSessionForChat) return
        this.creatingSessionForChat = true
        try {
          await this.createSession()
          sessionIdForThisStream = this.currentSessionId
        } finally {
          this.creatingSessionForChat = false
        }
        if (!sessionIdForThisStream) return
      }
      if (this.streamingSessionIds.indexOf(sessionIdForThisStream) !== -1) return

      const nowTs = Date.now()
      const lastAt = this.lastSendMessageAtBySession[sessionIdForThisStream] || 0
      if (!force && nowTs - lastAt < 320) return
      this.$set(this.lastSendMessageAtBySession, sessionIdForThisStream, nowTs)

      const ourRequestId = Date.now()
      this._streamFinishedKeys = {}
      if (this._streamTerminalRequests) {
        delete this._streamTerminalRequests[this._streamRequestKey(sessionIdForThisStream, ourRequestId)]
      }
      if (this._streamLastEvents) {
        delete this._streamLastEvents[this._streamRequestKey(sessionIdForThisStream, ourRequestId)]
      }
      this.streamingRequestId = ourRequestId
      this.loadingStartTime = Date.now()
      this.streamingSessionIds.push(sessionIdForThisStream)
      if (this.sessionIdsWithRedDot.indexOf(sessionIdForThisStream) === -1) {
        this.sessionIdsWithRedDot.push(sessionIdForThisStream)
      }
      this.loading = this.streamingSessionIds.length > 0
      const ctrl = new AbortController()
      this.$set(this.streamingControllers, sessionIdForThisStream, ctrl)
      this.currentStreamController = ctrl
      this.$delete(this.workRunIds, String(sessionIdForThisStream))

      const sentAttachments = snapshotSentAttachments(this.attachments)
      const attachmentIds = sentAttachments.map(a => a.attachmentId || a.id)
      const userMsg = {
        id: 'temp-user-' + Date.now(),
        role: 'user',
        content: rawContent,
        attachments: sentAttachments.length ? sentAttachments : undefined
      }
      this.messages.push(userMsg)
      this._touchSessionLastActivity(sessionIdForThisStream, this.messages)
      this.inputMessage = ''
      this._removeSentAttachmentsFromComposer(sentAttachments)

      const aiMsg = {
        id: 'temp-ai-' + Date.now(),
        role: 'assistant',
        content: '',
        references: [],
        taskSteps: [],
        workArtifacts: [],
        workSteps: [],
        versions: [],
        currentVersionIndex: 0,
        streamStartTime: Date.now(),
        sourceChannel: 'work'
      }
      this.messages.push(aiMsg)
      this.currentAiMessageIndex = this.messages.length - 1
      this._setRunState(sessionIdForThisStream, {
        status: 'RUNNING',
        startedAt: aiMsg.streamStartTime,
        elapsedMs: null,
        runId: null,
        messageId: null,
        localMessageId: aiMsg.id,
        disconnected: false
      })
      this.$nextTick(this.scrollToBottom)

      const aiMsgIndexForThisRequest = this.currentAiMessageIndex
      try {
        if (!this.workSkillList.length) {
          await this.loadWorkSkills()
        }
        const enabledSkillIds = this.workSkillList
          .filter(skill => skill.enabled)
          .map(skill => skill.instanceId)
        const body = {
          sessionId: sessionIdForThisStream,
          uniqueKey: this.agentInfo.uniqueKey,
          message: rawContent,
          skillIds: enabledSkillIds,
          enableKnowledge: !!this.enableKnowledge,
          selectedKnowledgeIds: this._kbIdsForRequest(),
          enableWebSearch: (this.enableWebSearch || false) && !this.webSearchDisabled,
          attachmentIds: attachmentIds || []
        }
        const headers = {
          'Content-Type': 'application/json',
          Accept: 'text/event-stream'
        }
        const token = getToken()
        if (token) headers.Authorization = 'Bearer ' + token
        const response = await fetch(workbenchStreamUrl(), {
          method: 'POST',
          headers,
          body: JSON.stringify(body),
          signal: ctrl.signal
        })
        if (!response.ok) {
          throw new Error('HTTP ' + response.status)
        }
        await consumeFetchSse(response.body.getReader(), {
          onEvent: async (eventType, data) => {
            await this.handleSSEEvent(eventType, data, ourRequestId, sessionIdForThisStream)
          }
        })
        const terminal = this._isStreamNaturallyEnded(sessionIdForThisStream, ourRequestId)
        await this.finishStreamForRequest(ourRequestId, sessionIdForThisStream)
        // 连接被服务端/网络直接关闭时，SSE 读取可能正常 EOF 而不是抛错；没有终态事件即视为断连
        if (!terminal) {
          this._markStreamDisconnected(sessionIdForThisStream, -1)
        }
      } catch (e) {
        if (e.name === 'AbortError') {
          console.log('工作台 SSE 请求已中断')
        } else {
          console.error('工作台 SSE 流式接收失败:', e)
          this.$message.error('发送消息失败: ' + (e.message || '未知错误'))
          this._markStreamDisconnected(sessionIdForThisStream, aiMsgIndexForThisRequest)
        }
        if (sessionIdForThisStream === this.currentSessionId
            && aiMsgIndexForThisRequest >= 0 && this.messages[aiMsgIndexForThisRequest]) {
          const msg = this.messages[aiMsgIndexForThisRequest]
          if (!this._keepInterruptedMessage(msg)) {
            this.messages.splice(aiMsgIndexForThisRequest, 1)
          }
        }
        this._endStreamForSession(sessionIdForThisStream)
      } finally {
        this._endStreamForSession(sessionIdForThisStream)
      }
    },
    async sendMessage (opts) {
      if (this.isWorkMode) {
        return this.sendWorkMessage(opts)
      }
      const force = opts && opts.force === true
      const rawContent = this.inputMessage.trim()
      if (!rawContent) return
      this.warnHistoricalSkippedImagesIfNeeded()
      // 上下文压缩中统一拦截（发送按钮、回车、重新生成等所有入口），避免压缩未落库时提问读到全文
      if (!force && this.compactingContext) {
        this.$message.info('上下文压缩中，请稍候')
        return
      }
      const { message: content, newTopic } = this.resolveOutgoingMessage(rawContent)
      if (!content) {
        this.$message.warning('请输入问题内容')
        return
      }
      if (this.isAttachmentBlockingSend) {
        const hint = this.attachmentSendBlockHint
        if (hint) this.$message.warning(hint)
        return
      }
      // 试运营智能体：上条 AI 回复无反馈时，弹框打分（多版本时仍对最新版本 versionOrder 0 反馈）
      if (this.requiresFeedbackBeforeSend) {
        const last = this.lastAssistantMessageNeedsFeedback
        this.scoreDialogTargetMsg = last
        this.scoreDialogVersionOrderOverride = 0
        this.scoreDialogFromRegenerateIntent = false
        this.scoreDialogRegenerateTargetMsg = null // 发送按钮弹框，非重新生成
        this.scoreDialogVisible = true
        this.$message.warning('请先对以上回复进行评分后再继续')
        return
      }
      let sessionIdForThisStream = this.currentSessionId
      if (!sessionIdForThisStream) {
        if (this.creatingSessionForChat) return
        this.creatingSessionForChat = true
        try {
          await this.createSession()
          sessionIdForThisStream = this.currentSessionId
          if (!sessionIdForThisStream) return
        } finally {
          this.creatingSessionForChat = false
        }
      }
      // 仅限制「本会话」并发发送；其他会话互不干扰
      if (this.streamingSessionIds.indexOf(sessionIdForThisStream) !== -1) return

      const nowTs = Date.now()
      const lastAt = this.lastSendMessageAtBySession[sessionIdForThisStream] || 0
      if (!force && nowTs - lastAt < 320) {
        return
      }
      this.$set(this.lastSendMessageAtBySession, sessionIdForThisStream, nowTs)

      const ourRequestId = Date.now()
      this._streamFinishedKeys = {}
      if (this._streamTerminalRequests) {
        delete this._streamTerminalRequests[this._streamRequestKey(sessionIdForThisStream, ourRequestId)]
      }
      if (this._streamLastEvents) {
        delete this._streamLastEvents[this._streamRequestKey(sessionIdForThisStream, ourRequestId)]
      }
      this.streamingRequestId = ourRequestId
      this.loadingStartTime = Date.now()

      this.streamingSessionIds.push(sessionIdForThisStream)
      if (this.sessionIdsWithRedDot.indexOf(sessionIdForThisStream) === -1) {
        this.sessionIdsWithRedDot.push(sessionIdForThisStream)
      }
      this.loading = this.streamingSessionIds.length > 0
      const ctrl = new AbortController()
      this.$set(this.streamingControllers, sessionIdForThisStream, ctrl)
      this.currentStreamController = ctrl

      const sentAttachments = snapshotSentAttachments(this.attachments)
      const attachmentIds = sentAttachments.map(a => a.attachmentId || a.id)

      // 添加用户消息到列表
      const userMsg = {
        id: 'temp-user-' + Date.now(),
        role: 'user',
        content: content,
        isNewTopic: newTopic && this.messages.length > 0,
        attachments: sentAttachments.length ? sentAttachments : undefined
      }
      this.messages.push(userMsg)
      this._touchSessionLastActivity(sessionIdForThisStream, this.messages)
      // 新建会话：以第一次提问作为会话名称
      if (this.messages.length === 1) {
        const title = content.length > 50 ? content.slice(0, 50) + '...' : content
        this.currentChatApi.updateSession(sessionIdForThisStream, title).then(res => {
          if (res && res.code === 200) {
            const idx = this.sessions.findIndex(s => s.id === sessionIdForThisStream)
            if (idx !== -1) this.$set(this.sessions[idx], 'title', title)
          }
        }).catch(() => {})
      }
      this.inputMessage = ''
      this._removeSentAttachmentsFromComposer(sentAttachments)
      if (newTopic) {
        this.newTopicPending = false
      }

      // 创建空的 AI 消息，用于流式更新
      const aiMsg = {
        id: 'temp-ai-' + Date.now(),
        role: 'assistant',
        content: '',
        references: [],
        taskSteps: [],
        attachmentSummary: null,
        contextUsage: null,
        versions: [],
        currentVersionIndex: 0,
        streamStartTime: Date.now(),
      }
      this.messages.push(aiMsg)
      this.currentAiMessageIndex = this.messages.length - 1
      this.$nextTick(this.scrollToBottom)

      // 仅清空本会话的缓冲与定时器，不中断其他会话的流
      this._clearStreamChunkBuffers()

      const aiMsgIndexForThisRequest = this.currentAiMessageIndex
      const controller = this.streamingControllers[sessionIdForThisStream]
      const signal = controller ? controller.signal : undefined
      // 让出主线程，确保 loading/typing 在 fetch 前完成渲染（后续提问响应快时易跳过）
      await this.$nextTick()
      await new Promise(resolve => requestAnimationFrame(resolve))
      await new Promise(resolve => requestAnimationFrame(resolve))
      try {
        // 使用 fetch 接收 SSE 流（公开页用 /public/chat/stream，否则 /know/chat/stream）
        const url = this.streamUrl
        const token = getToken()
        const headers = {
          'Content-Type': 'application/json'
        }
        if (token) {
          headers['Authorization'] = 'Bearer ' + token
        }

        // 联网检索由输入区旁开关控制（试运营与正式一致）；sendMessage / regenerate 均传 effectiveWebSearch
        const effectiveWebSearch = (this.enableWebSearch || false) && !this.webSearchDisabled
        this._streamJustUsedWebSearch = effectiveWebSearch
        if (this.enableKnowledge) {
          if (!this.knowledgeBases || this.knowledgeBases.length === 0) {
            await this.fetchKnowledgeBases()
          }
          this._applyKnowledgeToggleState()
        }
        this._persistKnowledgeSelection()

        // 对话模式统一走任务管线：知识库检索、联网检索、附件解析均由后端按请求字段处理
        let requestBody = {
          uniqueKey: this.agentInfo.uniqueKey,
          sessionId: sessionIdForThisStream,
          message: content,
          selectedKnowledgeIds: this._kbIdsForRequest(),
          enableKnowledge: !!this.enableKnowledge,
          attachmentIds: attachmentIds || [],
          enableWebSearch: effectiveWebSearch
        }
        if (newTopic) {
          requestBody.conversationMode = 'new_topic'
        }
        const response = await fetch(url, {
          method: 'POST',
          headers: headers,
          body: JSON.stringify(requestBody),
          signal: signal
        })

        if (!response.ok) {
          throw new Error(`HTTP error! status: ${response.status}`)
        }

        const reader = response.body.getReader()
        const decoder = new TextDecoder()
        let buffer = ''
        let currentEventType = 'chunk' // 默认事件类型
        let hasYieldedForLoading = false

        while (true) {
          const { done, value } = await reader.read()
          if (done) break

          buffer += decoder.decode(value, { stream: true })
          // 首次收到数据时先让出主线程，确保 loading/typing 完成渲染（缓存命中时数据会一次性到达）
          if (buffer.trim() && !hasYieldedForLoading) {
            hasYieldedForLoading = true
            await this.$nextTick()
            await new Promise(r => requestAnimationFrame(r))
            await new Promise(r => requestAnimationFrame(r))
          }
          const lines = buffer.split('\n')
          buffer = lines.pop() || '' // 保留最后一个不完整的行

          let pendingData = null

          for (const line of lines) {
            if (line.trim() === '') {
              if (pendingData !== null) {
                await this.handleSSEEvent(currentEventType, pendingData, ourRequestId, sessionIdForThisStream)
                pendingData = null
              }
              currentEventType = 'chunk'
              continue
            }

            // 解析 SSE 格式：event: xxx\ndata: xxx\n\n
            if (line.startsWith('event:')) {
              currentEventType = line.substring(6).trim()
            } else if (line.startsWith('data:')) {
              const dataStr = line.substring(5).trim()
              if (dataStr) {
                try {
                  pendingData = JSON.parse(dataStr)
                } catch (e) {
                  console.error('解析 SSE 数据失败:', e, dataStr)
                }
              }
            }
          }

          // 如果 buffer 中还有未处理的数据，且最后一行是 data，等待下一个 chunk
          if (buffer.trim() && !buffer.includes('\n')) {
            // 继续等待更多数据
                    continue
                  }
        }

        // 处理最后的数据
        if (buffer.trim()) {
          const lines = buffer.split('\n')
          let pendingData = null
          let currentEventType = 'chunk'

          for (const line of lines) {
            if (line.trim() === '') {
              if (pendingData !== null) {
                await this.handleSSEEvent(currentEventType, pendingData, ourRequestId, sessionIdForThisStream)
                pendingData = null
              }
              currentEventType = 'chunk'
              continue
            }

            if (line.startsWith('event:')) {
              currentEventType = line.substring(6).trim()
            } else if (line.startsWith('data:')) {
              const dataStr = line.substring(5).trim()
              if (dataStr) {
                try {
                  pendingData = JSON.parse(dataStr)
                } catch (e) {
                  console.error('解析 SSE 数据失败:', e)
                }
              }
            }
          }

          if (pendingData !== null) {
            await this.handleSSEEvent(currentEventType, pendingData, ourRequestId, sessionIdForThisStream)
          }
        }

        // 兜底：流结束但未收到 complete/references 时，按正常结束处理（清理 loading、加载消息）
        const terminal = this._isStreamNaturallyEnded(sessionIdForThisStream, ourRequestId)
        await this.finishStreamForRequest(ourRequestId, sessionIdForThisStream)
        // 没有终态事件即视为连接中断，给最后一条 assistant 标记断连状态
        if (!terminal) {
          this._markStreamDisconnected(sessionIdForThisStream, -1)
        }
      } catch (e) {
        if (e.name === 'AbortError') {
          console.log('SSE 请求已中断')
        } else {
          console.error('SSE 流式接收失败:', e)
          this.$message.error('发送消息失败: ' + (e.message || '未知错误'))
          this._markStreamDisconnected(sessionIdForThisStream, aiMsgIndexForThisRequest)
        }
        if (sessionIdForThisStream === this.currentSessionId
            && aiMsgIndexForThisRequest >= 0 && this.messages[aiMsgIndexForThisRequest]) {
          const msg = this.messages[aiMsgIndexForThisRequest]
          if (!this._keepInterruptedMessage(msg)) {
            this.messages.splice(aiMsgIndexForThisRequest, 1)
          }
        }
        this._endStreamForSession(sessionIdForThisStream)
      } finally {
        // 多实例 + 无粘性路由下，后端 STREAM_CACHE 跨副本不共享；前端必须严格保证「同会话同时只一次在途请求」，
        // 否则重复请求落不同副本会产生两条 AI 回复。finally 兜底清理 in-flight 标记，防止 finishStreamForRequest
        // 抛异常导致会话卡在 streaming 状态、后续发送被永久拦截。
        this._endStreamForSession(sessionIdForThisStream)
      }
    },
    /** 后台会话流事件：只更新该会话的内存缓存，不污染当前会话 */
    _handleBackgroundStreamEvent (eventType, data, requestId, sessionIdForStream) {
      const sid = this._normalizeSessionId(sessionIdForStream)
      if (eventType === 'ping') return
      const cache = this._sessionViewCache && this._sessionViewCache[String(sid)]
      const aiMsg = this._findCachedAssistantMessage(cache)

      if (eventType === 'start') {
        if (data && data.runId) {
          this.$set(this.workRunIds, String(sid), data.runId)
          this._setRunState(sid, { runId: data.runId, status: 'RUNNING', disconnected: false })
        }
        if (aiMsg) {
          this.$set(aiMsg, 'streamDisconnected', false)
          this.$set(aiMsg, 'streamDisconnectedAt', null)
          if (data && data.runId) this.$set(aiMsg, '_runId', data.runId)
        }
        if (aiMsg && data) {
          const rawId = data.messageId != null ? data.messageId : data.assistantMessageId
          if (rawId != null) {
            const messageId = typeof rawId === 'number' ? rawId : Number(rawId)
            if (!Number.isNaN(messageId)) {
              this.$set(aiMsg, 'id', messageId)
              this._setRunState(sid, { messageId })
            }
          }
        }
        return
      }

      if (eventType === 'complete' || eventType === 'cancelled' || eventType === 'error') {
        const status = eventType === 'complete' ? 'DONE' : (eventType === 'cancelled' ? 'CANCELLED' : 'FAILED')
        const elapsed = data && Number(data.elapsedMs)
        this._finishRunState(sid, status, elapsed)
        if (aiMsg && Number.isFinite(elapsed) && elapsed >= 0) {
          this.$set(aiMsg, 'workElapsedMs', elapsed)
          this.$set(aiMsg, 'streamDuration', elapsed / 1000)
        }
        if (aiMsg && data) {
          const rawId = data.messageId != null ? data.messageId : data.assistantMessageId
          if (rawId != null) {
            const messageId = typeof rawId === 'number' ? rawId : Number(rawId)
            if (!Number.isNaN(messageId)) {
              this.$set(aiMsg, 'id', messageId)
              this._setRunState(sid, { messageId })
            }
          }
        }
        if (eventType === 'cancelled') {
          this.$delete(this.workRunIds, String(sid))
        }
        this.finishStreamForRequest(requestId, sid).catch(() => {})
        return
      }

      if (!aiMsg) return

      if (eventType === 'schedule_proposal') {
        const proposal = this._parseScheduleProposalPayload(data)
        if (proposal) this._appendScheduleProposal(sid, proposal)
        return
      }

      if (eventType === 'chunk') {
        const content = extractSseChunkContent(data)
        if (content) {
          this.$set(aiMsg, 'content', (aiMsg.content || '') + content)
        }
        return
      }
      if (eventType === 'references') {
        let refList = data && data.references
        if (!refList && data && typeof data.data === 'string') {
          try { refList = JSON.parse(data.data).references } catch (e) {}
        }
        if (Array.isArray(refList)) {
          this.$set(aiMsg, 'references', refList.map(r => this._normalizeReference(r)).filter(Boolean))
        }
        return
      }
      if (eventType === 'tool_step') {
        let step = data
        if (typeof data === 'string') {
          try { step = JSON.parse(data) } catch (e) { step = null }
        }
        this._applyToolStep(aiMsg, step)
        return
      }
      if (eventType === 'artifact') {
        if (!Array.isArray(aiMsg.workArtifacts)) {
          this.$set(aiMsg, 'workArtifacts', [])
        }
        aiMsg.workArtifacts.push(data)
        this.loadWorkInlineImages(aiMsg)
        return
      }
      if (eventType === 'context_usage') {
        let usage = data
        if (!usage && typeof data === 'string') {
          try { usage = JSON.parse(data) } catch (e) {}
        }
        if (usage && typeof usage === 'object') {
          this.$set(aiMsg, 'contextUsage', usage)
        }
      }
    },
    _findCachedAssistantMessage (cache) {
      const list = (cache && cache.messages) || []
      for (let i = list.length - 1; i >= 0; i--) {
        if (list[i] && list[i].role === 'assistant') return list[i]
      }
      return null
    },
    _applyToolStep (aiMsg, step) {
      if (!aiMsg || !step || !step.toolName) return
      if (!Array.isArray(aiMsg.workSteps)) {
        this.$set(aiMsg, 'workSteps', [])
      }
      const key = step.stepId || step.toolName
      const index = aiMsg.workSteps.findIndex(item => (item.stepId || item.toolName) === key)
      const next = {
        stepId: step.stepId || null,
        toolName: step.toolName,
        status: step.status || 'RUNNING',
        input: step.input || '',
        output: step.output || '',
        elapsedMs: Number(step.elapsedMs) || 0
      }
      if (index >= 0) {
        aiMsg.workSteps.splice(index, 1, { ...aiMsg.workSteps[index], ...next })
      } else {
        aiMsg.workSteps.push(next)
      }
    },
    _streamRequestKey (sessionId, requestId) {
      return String(this._normalizeSessionId(sessionId)) + ':' + String(requestId)
    },
    _markStreamTerminal (sessionId, requestId) {
      if (!this._streamTerminalRequests) this._streamTerminalRequests = {}
      this._streamTerminalRequests[this._streamRequestKey(sessionId, requestId)] = true
    },
    _isStreamTerminal (sessionId, requestId) {
      return !!(this._streamTerminalRequests
        && this._streamTerminalRequests[this._streamRequestKey(sessionId, requestId)])
    },
    _markStreamLastEvent (sessionId, requestId, eventType) {
      if (!this._streamLastEvents) this._streamLastEvents = {}
      this._streamLastEvents[this._streamRequestKey(sessionId, requestId)] = eventType
    },
    _isStreamNaturallyEnded (sessionId, requestId) {
      if (this._isStreamTerminal(sessionId, requestId)) return true
      // 普通对话部分链路以 references 作为最后一个事件，没有 complete
      return !!(this._streamLastEvents
        && this._streamLastEvents[this._streamRequestKey(sessionId, requestId)] === 'references')
    },
    /** 标记某会话的流式连接已断开：当前会话取 messages，后台会话取视图缓存 */
    _markStreamDisconnected (sessionId, aiMsgIndex) {
      const sid = this._normalizeSessionId(sessionId)
      let msg = null
      if (sid === this._normalizeSessionId(this.currentSessionId)) {
        msg = (aiMsgIndex >= 0 && this.messages[aiMsgIndex])
          ? this.messages[aiMsgIndex]
          : [...this.messages].reverse().find(item => item && item.role === 'assistant')
      } else {
        const cache = this._sessionViewCache && this._sessionViewCache[String(sid)]
        msg = this._findCachedAssistantMessage(cache)
      }
      if (msg && msg.role === 'assistant') {
        this.$set(msg, 'streamDisconnected', true)
        this.$set(msg, 'streamDisconnectedAt', Date.now())
      }
      this._finishRunState(sid, 'DISCONNECTED')
      return msg
    },
    /** 断连后是否保留这条 assistant 占位：已有正文或已有执行步骤时保留，便于展示断开状态 */
    _keepInterruptedMessage (msg) {
      if (!msg) return false
      if (msg.content && String(msg.content).trim()) return true
      return Array.isArray(msg.workSteps) && msg.workSteps.length > 0
    },
    /** 结束某会话的流状态；红点仅当用户正在看该会话（currentSessionId === sessionId）且流结束时才消失 */
    _endStreamForSession (sessionId) {
      const runState = this._getRunState(sessionId)
      if (runState && (runState.status === 'RUNNING' || runState.status === 'CANCELLING')) {
        this._finishRunState(sessionId, 'DISCONNECTED')
      }
      if (sessionId === this.currentSessionId) {
        this.currentStreamStage = null
        this.currentStreamStageLabel = null
      }
      // 清空 stage 队列与节流标记，避免上一轮残留节点污染下一轮
      this.stageQueue = []
      this.stageFlushing = false
      this.currentStageExtra = null
      this.currentTemplateFields = []
      this.currentTaskPlan = null
      const idx = this.streamingSessionIds.indexOf(sessionId)
      if (idx !== -1) this.streamingSessionIds.splice(idx, 1)
      const ctrl = this.streamingControllers[sessionId]
      if (ctrl) {
        try { ctrl.abort() } catch (e) {}
        this.$delete(this.streamingControllers, sessionId)
      }
      if (sessionId === this.currentSessionId) this.currentStreamController = null
      this.loading = this.streamingSessionIds.length > 0
      if (this.currentSessionId === sessionId) {
        this.recordStreamDuration()
        this.currentAiMessageIndex = -1
        const dotIdx = this.sessionIdsWithRedDot.indexOf(sessionId)
        if (dotIdx !== -1) this.sessionIdsWithRedDot.splice(dotIdx, 1)
        this.focusMainChatInput()
      }
      try {
        window.dispatchEvent(new CustomEvent('agent-chat-run-finished'))
      } catch (e) {}
    },
    _notifyBackgroundComplete (requestId) {
      const sid = this.currentSessionId
      const key = String(sid == null ? '' : sid) + ':' + String(requestId == null ? '' : requestId)
      if (!this._backgroundNotifyKeys) this._backgroundNotifyKeys = new Set()
      if (key && this._backgroundNotifyKeys.has(key)) return
      if (key) this._backgroundNotifyKeys.add(key)
      const session = (this.sessions || []).find(s => String(s.id) === String(sid))
      try {
        window.dispatchEvent(new CustomEvent('agent-chat-background-complete', {
          detail: {
            agentId: this.agentInfo.id,
            uniqueKey: this.agentInfo.uniqueKey,
            agentName: this.agentInfo.name || '智能体',
            sessionTitle: (session && session.title) || '会话'
          }
        }))
      } catch (e) {}
    },
    recordStreamDuration () {
      const idx = this.currentAiMessageIndex
      if (idx < 0 || !this.messages[idx]) return
      const msg = this.messages[idx]
      const now = Date.now()
      if (msg.thinkStartTime != null && msg.thinkDuration == null && THINK_CLOSE_RE.test(msg.content || '')) {
        this.$set(msg, 'thinkDuration', Math.round((now - msg.thinkStartTime) / 1000))
      }
      if (msg.answerStartTime != null) {
        this.$set(msg, 'answerDuration', Math.round((now - msg.answerStartTime) / 1000))
      }
      if (msg.streamStartTime) {
        this.$set(msg, 'streamDuration', Math.round((now - msg.streamStartTime) / 1000))
      }
    },
    /** 结束某会话的流式状态（complete/references 时调用）；不删红点，红点等用户点击该会话后再消失
     * @param {{ fastUi?: boolean }} options — references 事件优先：缩短等待，参考来源卡片与正文尽快稳定
     */
    async finishStreamForRequest (requestId, sessionId, options = {}) {
      const fastUi = options.fastUi === true
      const dedupeKey = `${sessionId}:${requestId}`
      if (this._streamFinishedKeys[dedupeKey]) {
        return
      }
      this._streamFinishedKeys[dedupeKey] = true
      if (!fastUi) {
        const minLoadingMs = 350
        const elapsed = Date.now() - (this.loadingStartTime || 0)
        if (elapsed < minLoadingMs) {
          await new Promise(resolve => setTimeout(resolve, minLoadingMs - elapsed))
        }
      }
      if (this.currentSessionId === sessionId) {
        this.recordStreamDuration()
        this.currentAiMessageIndex = -1
        this.currentStreamStage = null
        this.currentStreamStageLabel = null
        this.currentStageExtra = null
        this.currentTemplateFields = []
        this.stageQueue = []
        this.stageFlushing = false
        const dotIdx = this.sessionIdsWithRedDot.indexOf(sessionId)
        if (dotIdx !== -1) this.sessionIdsWithRedDot.splice(dotIdx, 1)
      }
      const idx = this.streamingSessionIds.indexOf(sessionId)
      if (idx !== -1) this.streamingSessionIds.splice(idx, 1)
      const ctrl = this.streamingControllers[sessionId]
      if (ctrl) {
        try { ctrl.abort() } catch (e) {}
        this.$delete(this.streamingControllers, sessionId)
      }
      if (sessionId === this.currentSessionId) this.currentStreamController = null
      this.loading = this.streamingSessionIds.length > 0
      const postEndDelayMs = fastUi ? 32 : 400
      await new Promise(resolve => setTimeout(resolve, postEndDelayMs))
      // 本会话流已结束即刷新列表，勿依赖全局 loading（否则其他会话仍流式时会挡当前会话刷新）
      if (this.currentSessionId === sessionId && this.streamingSessionIds.indexOf(sessionId) === -1) {
        // 保存流式回答的参考来源，loadMessages 后恢复，确保卡片与流式一致且可跳转
        const lastAi = [...this.messages].reverse().find(m => m.role === 'assistant')
        const streamingRefs = lastAi && lastAi.references && lastAi.references.length ? lastAi.references : null
        // 附件处理摘要同样在 loadMessages 后恢复（不落库，仅当轮流式期间持有）
        const streamingAttSummary = lastAi && lastAi.attachmentSummary ? lastAi.attachmentSummary : null
        // 上下文用量同样在 loadMessages 后恢复（持久化但 loadMessages 已映射，此处兜底防止刷新丢值）
        const streamingCtxUsage = lastAi && lastAi.contextUsage ? lastAi.contextUsage : null
        // 任务步骤计划回显：仅流式期间持有（服务端消息未带 plan），loadMessages 后恢复，确保「步骤」折叠块不消失
        const streamingTaskSteps = lastAi && Array.isArray(lastAi.taskSteps) && lastAi.taskSteps.length ? lastAi.taskSteps : null
        // 保存流式期间 user 消息的附件（含已注入的 processStat），loadMessages 后若新 user 消息附件未就位则兜底
        const lastUser = [...this.messages].reverse().find(m => m.role === 'user')
        const streamingUserAttachments = lastUser && Array.isArray(lastUser.attachments) && lastUser.attachments.length
          ? lastUser.attachments.map(a => ({ ...a })) : null
        if (this.isTrialAgent) {
          this._suppressFinishScrollForTrialFeedback = true
        }
        await this.loadMessages(this.currentSessionId)
        if (streamingRefs && this.messages.length > 0) {
          const lastAiIdx = this.messages.map((m, i) => ({ m, i })).filter(x => x.m.role === 'assistant').pop()
          if (lastAiIdx) this.$set(this.messages[lastAiIdx.i], 'references', streamingRefs)
        }
        if (streamingAttSummary && this.messages.length > 0) {
          const lastAiIdx = this.messages.map((m, i) => ({ m, i })).filter(x => x.m.role === 'assistant').pop()
          if (lastAiIdx) {
            this.$set(this.messages[lastAiIdx.i], 'attachmentSummary', streamingAttSummary)
            // 若新 user 消息附件尚未就位（boundSessionAttachments 异步未到），用流式快照兜底，
            // 确保 processStat 立即注入、附件字数即时回显，不必等 loadAttachments 完成
            const lastUserIdx = this.messages.map((m, i) => ({ m, i })).filter(x => x.m.role === 'user').pop()
            if (lastUserIdx) {
              const um = this.messages[lastUserIdx.i]
              if ((!Array.isArray(um.attachments) || !um.attachments.length) && streamingUserAttachments) {
                this.$set(um, 'attachments', streamingUserAttachments.map(a => ({ ...a })))
              }
            }
            this.applyAttachmentSummaryToUserMsg(this.messages[lastAiIdx.i], streamingAttSummary)
          }
        }
        if (streamingCtxUsage && this.messages.length > 0) {
          const lastAiIdx = this.messages.map((m, i) => ({ m, i })).filter(x => x.m.role === 'assistant').pop()
          if (lastAiIdx) this.$set(this.messages[lastAiIdx.i], 'contextUsage', streamingCtxUsage)
        }
        if (streamingTaskSteps && this.messages.length > 0) {
          const lastAiIdx = this.messages.map((m, i) => ({ m, i })).filter(x => x.m.role === 'assistant').pop()
          if (lastAiIdx) this.$set(this.messages[lastAiIdx.i], 'taskSteps', streamingTaskSteps)
        }
        if (this.isTrialAgent && !this.isWorkMode && this.currentSessionId === sessionId) {
          await this.$nextTick()
          this._scrollMessagesContainerToBottomStable()
        }
        // 本次流式请求若启用了联网检索，刷新额度显示（管理端与公开页均刷新）
        if (this._streamJustUsedWebSearch) {
          getWebSearchQuota().then(r => {
            if (r && r.code === 200 && r.data) {
              const d = r.data
              this.webSearchQuota = { ...d, canUse: d.canUse ?? d.enabled, reason: d.reason ?? d.message }
            }
          }).catch(() => {})
          this._streamJustUsedWebSearch = false
        }
        this.maybeAutoOpenTrialFeedbackAfterStream(sessionId)
        this._touchSessionActive(sessionId)
        this.focusMainChatInput()
      }
    },
    /** 试运营：流式结束并刷新消息后，在参考来源下自动展开 1-10 分内联反馈（提交时按分映射赞/踩） */
    maybeAutoOpenTrialFeedbackAfterStream (sessionId) {
      if (this.isWorkMode || !this.isTrialAgent || this.currentSessionId !== sessionId) return
      const last = this.lastAssistantMessageNeedsFeedback
      if (!last || !last.id) {
        this._fallbackScrollMessagesToBottomAfterStream()
        return
      }
      if (this._trialAutoFeedbackOpenedForId != null && String(this._trialAutoFeedbackOpenedForId) === String(last.id)) {
        this._fallbackScrollMessagesToBottomAfterStream()
        return
      }
      this._trialAutoFeedbackOpenedForId = last.id
      this.showTrialAutoFeedbackForm(last)
    },
    /** 试运营下跳过 _finishSessionSwitch 滚底时，仅在仍需列表回到底部时补一次（无自动反馈或去重命中） */
    _fallbackScrollMessagesToBottomAfterStream () {
      this.$nextTick(() => {
        requestAnimationFrame(() => {
          this._scrollMessagesContainerToBottomStable()
        })
      })
    },
    async handleSSEEvent (eventType, data, requestId, sessionIdForStream) {
      // 兼容后端将事件类型放在 data.eventType 中的格式（而非 SSE event: 行）
      if (data && typeof data === 'object' && data.eventType) {
        const innerType = String(data.eventType).toLowerCase()
        if (['complete', 'references', 'error', 'start', 'stage', 'think'].includes(innerType)) {
          eventType = innerType
        }
      }
      this._markStreamLastEvent(sessionIdForStream, requestId, eventType)
      if (eventType === 'complete' || eventType === 'cancelled' || eventType === 'error') {
        this._markStreamTerminal(sessionIdForStream, requestId)
      }
      // 后台会话：只更新该会话的缓存，不触碰当前会话的渲染状态
      if (this.currentSessionId !== sessionIdForStream) {
        this._handleBackgroundStreamEvent(eventType, data, requestId, sessionIdForStream)
        return
      }
      // stage 事件：仅当前会话时入队流程节点（回复框内轮播展示）
      if (eventType === 'stage' && this.currentSessionId === sessionIdForStream) {
        const step = data?.step || data?.stage
        let label = data?.label
        if (step === 'kb_retrieved' && data?.esHits != null && !label) {
          label = `已检索到 ${data.esHits} 条候选`
        }
        if (step === 'kb_filtered' && data?.kept != null && !label) {
          const total = data.total != null ? data.total : data.kept
          label = total !== data.kept
            ? `已筛出 ${data.kept} 条（候选 ${total}）`
            : `已筛出 ${data.kept} 条相关资源`
        }
        if (step === 'doc_summary_expand') {
          const docs = Number(data?.docs) || 0
          if (!label && docs > 0) label = `已扩展 ${docs} 篇文档上下文`
        }
        if (step === 'web_retrieved' && data?.webCount != null && !label) {
          label = `已检索网络资源 ${data.webCount} 条`
        }
        if (step === 'attachment_loaded' && data?.count != null && !label) {
          label = `已加载附件 ${data.count} 个`
        }
        if (step === 'retrieval_done') {
          const kb = Number(data.kbCount) || 0
          const web = Number(data.webCount) || 0
          // 消费后端 esHits/rerankKept，展示「候选 M → 筛出 K」；短路则标明未检索
          if (data.shortCircuited) {
            label = '未检索（闲聊）'
          } else if (data.rerankKept != null && data.esHits != null) {
            const base = this.enableWebSearch
              ? `已检索 知识库 ${kb} 条文档、网络 ${web} 条资源`
              : `已检索 知识库 ${kb} 条文档`
            label = `${base}（候选 ${data.esHits} → 筛出 ${data.rerankKept}）`
          } else if (!label && (data.kbCount != null || data.webCount != null)) {
            label = this.enableWebSearch
              ? `已检索 知识库 ${kb} 条文档、网络 ${web} 条资源`
              : `已检索 知识库 ${kb} 条文档`
          }
        }
        if (step) {
          // 模板填充场景：retrieval_done 附带字段命中清单，存供 stage 区渲染
          if (step === 'retrieval_done' && data && Array.isArray(data.templateFields)) {
            this.currentTemplateFields = data.templateFields
          }
          // 任务模式：task_plan 附带完整计划，回显到当前 AI 消息（供消息区内折叠块持久展示）
          if (step === 'task_plan' && data && data.steps) {
            try { this.currentTaskPlan = JSON.parse(data.steps) } catch (e) { this.currentTaskPlan = null }
            const planTarget = this.currentAiMessageIndex >= 0 ? this.messages[this.currentAiMessageIndex] : null
            if (planTarget && Array.isArray(this.currentTaskPlan) && this.currentTaskPlan.length) {
              this.$set(planTarget, 'taskSteps', this.currentTaskPlan)
            }
          }
          // template_field / task_step 携带进度参数，存供进度条渲染
          let extra = null
          if (step === 'template_field' && data) {
            extra = { index: data.index, total: data.total, field: data.field, hit: data.hit }
          } else if (step === 'task_step' && data) {
            extra = { index: Number(data.stepIndex) || 0, total: Number(data.total) || 1, stepType: data.stepType || '' }
          }
          this.stageQueue.push({ step, label: label || null, extra })
          this._flushStageQueue()
        }
        return
      }
      let aiMsg = this.currentAiMessageIndex >= 0 && this.messages[this.currentAiMessageIndex]
        ? this.messages[this.currentAiMessageIndex]
        : null
      if (!aiMsg && (eventType === 'chunk' || eventType === 'think' || eventType === 'complete' || eventType === 'references' || eventType === 'attachment_summary' || eventType === 'context_usage' || eventType === 'tool_step') && this.messages.length > 0) {
        for (let i = this.messages.length - 1; i >= 0; i--) {
          if (this.messages[i].role === 'assistant') {
            this.currentAiMessageIndex = i
            aiMsg = this.messages[i]
            break
          }
        }
      }
      if (eventType === 'ping') {
        // SSE 心跳，仅用于保持连接/探测断开
        return
      }
      if (eventType === 'artifact') {
        const target = aiMsg || [...this.messages].reverse().find(m => m.role === 'assistant')
        if (target) {
          if (!Array.isArray(target.workArtifacts)) {
            this.$set(target, 'workArtifacts', [])
          }
          target.workArtifacts.push(data)
          this.loadWorkInlineImages(target)
        }
        return
      }
      if (eventType === 'schedule_proposal') {
        const proposal = this._parseScheduleProposalPayload(data)
        if (proposal) this._appendScheduleProposal(sessionIdForStream, proposal)
        return
      }
      if (eventType === 'cancelled') {
        const cancelledElapsed = data && Number(data.elapsedMs)
        this._finishRunState(sessionIdForStream, 'CANCELLED', cancelledElapsed)
        if (aiMsg && Number.isFinite(cancelledElapsed) && cancelledElapsed >= 0) {
          this.$set(aiMsg, 'workElapsedMs', cancelledElapsed)
          this.$set(aiMsg, 'streamDuration', cancelledElapsed / 1000)
        }
        if (aiMsg && data && data.messageId) {
          this.$set(aiMsg, 'id', data.messageId)
          this._setRunState(sessionIdForStream, { messageId: data.messageId })
        }
        this.$delete(this.workRunIds, String(sessionIdForStream))
        await this.finishStreamForRequest(requestId, sessionIdForStream)
        if (this.currentSessionId === sessionIdForStream) {
          this.$message.info('任务已取消')
        }
        return
      }
      if (!aiMsg) return

      if (eventType === 'tool_step') {
        let step = data
        if (typeof data === 'string') {
          try { step = JSON.parse(data) } catch (e) { step = null }
        }
        this._applyToolStep(aiMsg, step)
        // 执行中让步骤列表始终停在最新一行，避免长时间任务只看到最早的几步
        this.$nextTick(() => this._scrollWorkStepsToEnd(this.currentAiMessageIndex))
        return
      }

      if (eventType === 'start') {
        this.streamStageStartTime = Date.now()
        if (aiMsg) {
          this.$set(aiMsg, 'streamDisconnected', false)
          this.$set(aiMsg, 'streamDisconnectedAt', null)
        }
        if (data && data.runId) {
          this.$set(this.workRunIds, String(sessionIdForStream), data.runId)
          this._setRunState(sessionIdForStream, {
            runId: data.runId,
            status: 'RUNNING',
            disconnected: false
          })
          if (aiMsg) this.$set(aiMsg, '_runId', data.runId)
        }
        // 收到 start 事件，更新消息 ID（后端现在会带 assistantMessageId）
        const startMessageId = data && (data.messageId != null ? data.messageId : data.assistantMessageId)
        if (startMessageId != null) {
          const msgId = typeof startMessageId === 'number' ? startMessageId : Number(startMessageId)
          if (!isNaN(msgId)) {
            this.$set(aiMsg, 'id', msgId)
            this._setRunState(sessionIdForStream, { messageId: msgId })
          }
        }
      } else if (eventType === 'think') {
        const piece = extractSseChunkContent(data)
        if (piece) {
          this.applyThinkStreamDelta(aiMsg, piece)
        }
      } else if (eventType === 'chunk') {
        this.flushPendingThinkStream(aiMsg)
        // 必须先于 references：chunk 的 data 若含 references 数组，不能误判为流结束，否则 abort+重复 loadMessages 会导致移动端状态错乱
        const content = extractSseChunkContent(data)
        if (content) {
          this.streamChunkBuffer += content
          const hadText = !!(aiMsg.content && String(aiMsg.content).trim())
          if (!hadText) {
            this.flushStreamChunk(aiMsg)
          } else {
            this.scheduleStreamFlush(aiMsg, requestId)
          }
        }
      } else if (eventType === 'references' || (data && Array.isArray(data.references))) {
        this.flushPendingThinkStream(aiMsg)
        // 兼容：event 行可能为 message 等，只要 data 含 references 即处理
        if (this.streamFlushTimer != null) {
          clearTimeout(this.streamFlushTimer)
          this.streamFlushTimer = null
        }
        this.flushStreamChunk(aiMsg)
        let refList = data.references
        if (!refList && typeof data.data === 'string') {
          try {
            const inner = JSON.parse(data.data)
            refList = inner?.references
          } catch (e) {}
        }
        if (refList && Array.isArray(refList)) {
          const mapRef = (refs) => (refs && refs.length) ? refs.map(r => this._normalizeReference(r)).filter(Boolean) : []
          this.$set(aiMsg, 'references', mapRef(refList))
        }
        // 句级溯源：与 references 同事件下发，解析后供正文按偏移切段内联展示
        let sentenceRefData = data.sentenceRefs || data.sentence_refs
        if (!sentenceRefData && typeof data.data === 'string') {
          try {
            const inner = JSON.parse(data.data)
            sentenceRefData = inner?.sentenceRefs || inner?.sentence_refs
          } catch (e) {}
        }
        if (sentenceRefData && Array.isArray(sentenceRefData)) {
          this.$set(aiMsg, 'sentenceRefs', this._normalizeSentenceRefs(sentenceRefData))
        }
        this.$nextTick(() => this.scrollToBottomIfNearBottom(160))
        // 不在此 finish：避免 abort SSE、避免过早 loadMessages 替换列表导致「先渲染再清空」；等 complete 或读流结束再统一收尾
      } else if (eventType === 'attachment_summary') {
        // 附件处理摘要：原始/送入字数、是否切片截断、每文件明细，持久回显（不走 stage 轮播）
        let summary = data
        if (!summary && typeof data === 'string') {
          try { summary = JSON.parse(data) } catch (e) {}
        }
        if (summary && typeof summary === 'object') {
          const files = Array.isArray(summary.files) ? summary.files.map(f => ({
            name: f.name || '未知文件',
            originalChars: Number(f.originalChars) || 0,
            effectiveChars: Number(f.effectiveChars) || 0,
            snipped: !!f.snipped
          })) : []
          this.$set(aiMsg, 'attachmentSummary', {
            count: Number(summary.count) || 0,
            originalTotalChars: Number(summary.originalTotalChars) || 0,
            effectiveTotalChars: Number(summary.effectiveTotalChars) || 0,
            promptChars: Number(summary.promptChars) || 0,
            snipped: !!summary.snipped,
            truncated: !!summary.truncated,
            files
          })
          this.applyAttachmentSummaryToUserMsg(aiMsg, { files })
        }
      } else if (eventType === 'context_usage') {
        // 上下文用量进度：本轮 prompt 占模型上下文预算百分比，存到当前 assistant 消息
        let usage = data
        if (!usage && typeof data === 'string') {
          try { usage = JSON.parse(data) } catch (e) {}
        }
        if (usage && typeof usage === 'object') {
          // 新一轮真实上下文用量到达。若此前是手动压缩态，用这轮真实值平滑覆盖
          // （压缩后这轮送模型的 context 已用摘要替换历史，percent 应为低值），
          // 保持绿色已压缩标记；而非清空后回退到压缩前那条 assistant 的旧高百分比。
          const newUsage = {
            usedChars: Number(usage.usedChars) || 0,
            maxChars: Number(usage.maxChars) || 0,
            usedTokens: Number(usage.usedTokens) || 0,
            percent: Number(usage.percent) || 0
          }
          this.$set(aiMsg, 'contextUsage', newUsage)
          this.hasFreshUsageThisLoad = true // 本轮真实用量到达，圆环可显示新值（覆盖刷新加载态的"已压缩"占位）
          if (this.compactedUsage) {
            this.compactedUsage = { ...newUsage }
          }
        }
      } else if (eventType === 'complete') {
        this.flushPendingThinkStream(aiMsg)
        this.$delete(this.workRunIds, String(sessionIdForStream))
        const completedElapsed = data && Number(data.elapsedMs)
        this._finishRunState(sessionIdForStream, 'DONE', completedElapsed)
        if (aiMsg && Number.isFinite(completedElapsed) && completedElapsed >= 0) {
          this.$set(aiMsg, 'workElapsedMs', completedElapsed)
          this.$set(aiMsg, 'streamDuration', completedElapsed / 1000)
        }
        if (data && data.messageId != null && aiMsg) {
          this._setRunState(sessionIdForStream, { messageId: data.messageId })
        }
        if (this.streamFlushTimer != null) {
          clearTimeout(this.streamFlushTimer)
          this.streamFlushTimer = null
        }
        this.flushStreamChunk(aiMsg)
        if (data && data.content && typeof data.content === 'string') {
          this.$set(aiMsg, 'content', data.content)
          if (THINK_CLOSE_RE.test(data.content)) {
            const key = aiMsg.id || aiMsg.msgId || 'msg-' + this.currentAiMessageIndex
            this.$set(this.expandedThink, key, false)
          }
        }
        if (!this._isActivated) {
          this._notifyBackgroundComplete(requestId)
        }
        await this.finishStreamForRequest(requestId, sessionIdForStream)
      } else if (eventType === 'error') {
        this.flushPendingThinkStream(aiMsg)
        this.$delete(this.workRunIds, String(sessionIdForStream))
        const failedElapsed = data && Number(data.elapsedMs)
        this._finishRunState(sessionIdForStream, 'FAILED', failedElapsed)
        if (aiMsg && Number.isFinite(failedElapsed) && failedElapsed >= 0) {
          this.$set(aiMsg, 'workElapsedMs', failedElapsed)
          this.$set(aiMsg, 'streamDuration', failedElapsed / 1000)
        }
        if (this.streamFlushTimer != null) {
          clearTimeout(this.streamFlushTimer)
          this.streamFlushTimer = null
        }
        this.flushStreamChunk(aiMsg)
        this._endStreamForSession(sessionIdForStream)
        const errorMsg = typeof data === 'string' ? data : (data?.message || data?.code || '未知错误')
        this.$message.error('AI回复出错: ' + errorMsg)
        if (aiMsg && (!aiMsg.content || !aiMsg.content.trim())) {
          const index = this.messages.findIndex(m => m.id === aiMsg.id)
          if (index >= 0) {
            this.messages.splice(index, 1)
          }
        }
      }
    },
    /** 依次消费 stage 队列：每个中间节点至少展示 STAGE_MIN_INTERVAL ms 再切下一个，
     *  避免极短间隔内多节点连跳导致用户看不清；后端边跑边推时事件本身已有时序间隔。
     *  终态节点（generating，紧接 start/chunk，正文出现即隐藏 stage）不等待。 */
    _flushStageQueue () {
      if (this.stageFlushing) return
      if (!this.stageQueue.length) return
      const next = this.stageQueue.shift()
      // 终态节点：立即展示，不节流（马上进入正文流，stage 块会被隐藏）
      const isTerminal = next.step === 'generating' || next.step === 'retrieval_done'
      this.currentStreamStage = next.step
      this.currentStreamStageLabel = next.label || STAGE_LABELS[next.step] || null
      this.currentStageExtra = next.extra || null
      if (isTerminal || !this.stageQueue.length) {
        // 仍可能在 flush 期间又入队，递归一次保证不丢
        if (this.stageQueue.length) {
          this.stageFlushing = true
          setTimeout(() => {
            this.stageFlushing = false
            this._flushStageQueue()
          }, isTerminal ? 0 : this.STAGE_MIN_INTERVAL)
        }
        return
      }
      // 中间节点：展示满间隔后再消费下一个
      this.stageFlushing = true
      setTimeout(() => {
        this.stageFlushing = false
        this._flushStageQueue()
      }, this.STAGE_MIN_INTERVAL)
    },
    /** 思考链 SSE：合并节流后写入，仍走 MarkdownPreview（表格/图保留） */
    applyThinkStreamDelta (aiMsg, piece) {
      if (!aiMsg || !piece) return
      this.thinkChunkBuffer += piece
      this._thinkFlushAiMsg = aiMsg
      this.scheduleThinkFlush()
    },
    scheduleThinkFlush () {
      if (this.thinkFlushTimer != null) return
      this.thinkFlushTimer = setTimeout(() => {
        this.thinkFlushTimer = null
        this.flushThinkStreamDelta(this._thinkFlushAiMsg)
      }, this.THINK_FLUSH_MS)
    },
    flushPendingThinkStream (aiMsg) {
      if (this.thinkFlushTimer != null) {
        clearTimeout(this.thinkFlushTimer)
        this.thinkFlushTimer = null
      }
      if (this.thinkChunkBuffer) {
        this.flushThinkStreamDelta(aiMsg || this._thinkFlushAiMsg)
      }
    },
    flushThinkStreamDelta (aiMsg) {
      if (!aiMsg || !this.thinkChunkBuffer) return
      const piece = this.thinkChunkBuffer
      this.thinkChunkBuffer = ''
      const prevContent = aiMsg.content || ''
      const newContent = THINK_OPEN_RE.test(piece) && !prevContent
        ? piece
        : appendThinkDeltaToContent(prevContent, piece)
      const prevHadThinkClose = THINK_CLOSE_RE.test(prevContent)
      const newHadThinkClose = THINK_CLOSE_RE.test(newContent)
      this.$set(aiMsg, 'content', newContent)
      const now = Date.now()
      if (THINK_OPEN_RE.test(newContent) && aiMsg.thinkStartTime == null) {
        this.$set(aiMsg, 'thinkStartTime', now)
      }
      if (THINK_CLOSE_RE.test(newContent) && aiMsg.answerStartTime == null) {
        if (aiMsg.thinkStartTime != null) {
          this.$set(aiMsg, 'thinkDuration', Math.round((now - aiMsg.thinkStartTime) / 1000))
        }
        this.$set(aiMsg, 'answerStartTime', now)
      }
      if (!prevHadThinkClose && newHadThinkClose) {
        const key = aiMsg.id || aiMsg.msgId || 'msg-' + this.currentAiMessageIndex
        this.$set(this.expandedThink, key, false)
      }
      this.scheduleStickScrollToBottom()
      if (!newHadThinkClose && parseThinkBlocksUtil(newContent).thinkParts.length) {
        this.scheduleThinkContentScroll()
      }
    },
    scheduleThinkContentScroll () {
      if (this._thinkScrollRaf) return
      this._thinkScrollRaf = requestAnimationFrame(() => {
        this._thinkScrollRaf = null
        if (!this.chatStickToBottom) return
        const container = this.$refs.messagesContainer
        if (!container) return
        const items = container.querySelectorAll('.message-item')
        const idx = this.currentAiMessageIndex
        if (idx < 0 || !items[idx]) return
        const thinkContent = items[idx].querySelector('.think-content')
        if (thinkContent) thinkContent.scrollTop = thinkContent.scrollHeight
      })
    },
    _clearThinkStreamBuffers () {
      if (this.thinkFlushTimer != null) {
        clearTimeout(this.thinkFlushTimer)
        this.thinkFlushTimer = null
      }
      this.thinkChunkBuffer = ''
      this._thinkFlushAiMsg = null
    },
    _clearStreamChunkBuffers () {
      this.streamChunkBuffer = ''
      if (this.streamFlushTimer != null) {
        clearTimeout(this.streamFlushTimer)
        this.streamFlushTimer = null
      }
      this._clearThinkStreamBuffers()
    },
    /** 流式 50ms 节流：将缓冲内容写入消息并更新计时 */
    flushStreamChunk (aiMsg) {
      if (!this.streamChunkBuffer || !aiMsg) return
      const prevContent = aiMsg.content || ''
      const newContent = prevContent + this.streamChunkBuffer
      const prevHadThinkClose = THINK_CLOSE_RE.test(prevContent)
      const newHadThinkClose = THINK_CLOSE_RE.test(newContent)
      this.$set(aiMsg, 'content', newContent)
      this.streamChunkBuffer = ''
      const now = Date.now()
      if (THINK_OPEN_RE.test(newContent) && aiMsg.thinkStartTime == null) {
        this.$set(aiMsg, 'thinkStartTime', now)
      }
      if (THINK_CLOSE_RE.test(newContent) && aiMsg.answerStartTime == null) {
        if (aiMsg.thinkStartTime != null) {
          this.$set(aiMsg, 'thinkDuration', Math.round((now - aiMsg.thinkStartTime) / 1000))
        }
        this.$set(aiMsg, 'answerStartTime', now)
      }
      if (!THINK_OPEN_RE.test(newContent) && aiMsg.answerStartTime == null && newContent.trim().length > 0) {
        this.$set(aiMsg, 'answerStartTime', now)
      }
      if (!prevHadThinkClose && newHadThinkClose) {
        const key = aiMsg.id || aiMsg.msgId || 'msg-' + this.currentAiMessageIndex
        this.$set(this.expandedThink, key, false)
      }
      // 贴底跟滚：rAF 合批，且仅在仍 stick 时跟上（上滑后不抢滚）
      this.scheduleStickScrollToBottom()
      if (!newHadThinkClose && this.getParsedThinkBlocksByContent(newContent).thinkParts.length) {
        this.scheduleThinkContentScroll()
      }
    },
    scheduleStreamFlush (aiMsg, requestId) {
      if (this.streamFlushTimer != null) return
      this.streamFlushTimer = setTimeout(() => {
        this.streamFlushTimer = null
        if (requestId != null && this.streamingRequestId !== requestId) return
        this.flushStreamChunk(aiMsg)
      }, 50)
    },
    /**
     * 流式贴底：每帧最多写一次 scrollTop；用户上滑（chatStickToBottom=false）时不跟。
     */
    scheduleStickScrollToBottom () {
      if (!this.chatStickToBottom) return
      if (this._stickScrollRaf != null) return
      this._stickScrollRaf = requestAnimationFrame(() => {
        this._stickScrollRaf = null
        if (!this.chatStickToBottom) return
        const el = this.$refs.messagesContainer
        if (!el) return
        this._programmaticScrollLock = true
        el.scrollTop = el.scrollHeight
        requestAnimationFrame(() => {
          this._programmaticScrollLock = false
          if (el) this._messagesScrollPrevTop = el.scrollTop
        })
      })
    },
    /**
     * 圆环点击：按状态分流
     * - 压缩中 → 中断，恢复压缩前（忽略迟到的成功响应）
     * - 未压缩 ≥50% → 开始压缩
     * - 已压缩且占用再次涨到 ≥50% → 再次压缩（合并当前对话与已有摘要重新压）
     *  撤销压缩入口已移除（防误触 + 满足「压缩后继续问可再压」）。
     */
    onToggleCompact () {
      const sid = this.currentSessionId
      if (sid == null) return
      // 压缩中：中断当前会话的压缩（per-session，不影响其他会话）
      if (this.compactingContext) {
        this._compactEpochOf(sid) // 推进 epoch，使迟到响应被忽略
        this._setCompacting(sid, false)
        this.$message.info('已中断压缩，恢复压缩前')
        return
      }
      if (!this.canToggleCompact) return
      // 未压缩 / 已压缩再次涨到≥50% → 压缩（后端 compactSession 对已压缩会话跳过50%校验直接重压）
      this._doCompact(sid)
    },
    async _doCompact (sid) {
      const myEpoch = this._compactEpochOf(sid)
      this._setCompacting(sid, true)
      if (!this._compactInFlight) this._compactInFlight = new Set()
      this._compactInFlight.add(String(this._normalizeSessionId(sid)))
      try {
        const res = await request({
          url: '/know/chat/session/' + sid + '/compact',
          method: 'post',
          skipErrorHandler: true // 压缩失败/并发拒绝由 _doCompact 统一提示，避免全局 Message 双重弹窗
        })
        // 被中断/被新一轮压缩覆盖则忽略迟到响应
        if (!this._compactEpochEq(sid, myEpoch)) return
        // 同步会话列表 + 视图缓存（无论当前是否还看这个会话都要落）
        const idx = sid != null ? this.sessions.findIndex(s => String(s.id) === String(sid)) : -1
        if (res.code === 200 && res.data) {
          if (idx !== -1) this.$set(this.sessions[idx], 'historySummary', 'compacted')
          this._syncCompactStateToViewCache(sid, true, res.data)
          // 仅当用户仍停留在该会话时才写当前视图态，否则只更新缓存，避免把 A 的用量写到 B
          if (this._normalizeSessionId(this.currentSessionId) === this._normalizeSessionId(sid)) {
            this.compactedUsage = res.data
            this.historySummaryLoaded = true // 已落库 history_summary，刷新后仍可感知压缩态
          }
          if (this._normalizeSessionId(this.currentSessionId) === this._normalizeSessionId(sid)) {
            this.$message.success('上下文已压缩至 ' + (res.data.percent || 0) + '%')
          }
        } else {
          if (idx !== -1) this.$set(this.sessions[idx], 'historySummary', null)
          this._syncCompactStateToViewCache(sid, false, null)
          if (this._normalizeSessionId(this.currentSessionId) === this._normalizeSessionId(sid)) {
            this.$message.error(res.msg || '压缩失败')
          }
        }
      } catch (e) {
        if (!this._compactEpochEq(sid, myEpoch)) return
        this._syncCompactStateToViewCache(sid, false, null)
        const idx = sid != null ? this.sessions.findIndex(s => String(s.id) === String(sid)) : -1
        if (idx !== -1) this.$set(this.sessions[idx], 'historySummary', null)
        if (this._normalizeSessionId(this.currentSessionId) === this._normalizeSessionId(sid)) {
          this.$message.error('压缩失败：' + (e && e.message ? e.message : e))
        }
      } finally {
        this._compactInFlight && this._compactInFlight.delete(String(this._normalizeSessionId(sid)))
        if (this._compactEpochEq(sid, myEpoch)) this._setCompacting(sid, false)
      }
    },
    async _doUndoCompact (sid) {
      const myEpoch = this._compactEpochOf(sid)
      this._setCompacting(sid, true)
      try {
        const res = await request({
          url: '/know/chat/session/' + sid + '/compact',
          method: 'delete'
        })
        if (!this._compactEpochEq(sid, myEpoch)) return
        const idx = sid != null ? this.sessions.findIndex(s => String(s.id) === String(sid)) : -1
        if (res.code === 200) {
          if (idx !== -1) this.$set(this.sessions[idx], 'historySummary', null)
          this._syncCompactStateToViewCache(sid, false, res.data || null)
          if (this._normalizeSessionId(this.currentSessionId) === this._normalizeSessionId(sid)) {
            this.compactedUsage = res.data || null
            this.historySummaryLoaded = false // 撤销已清空 history_summary，恢复未压缩态
            this.hasFreshUsageThisLoad = false
            this.$message.success('已撤销压缩')
          }
        } else {
          if (this._normalizeSessionId(this.currentSessionId) === this._normalizeSessionId(sid)) {
            this.$message.error(res.msg || '撤销失败')
          }
        }
      } catch (e) {
        if (!this._compactEpochEq(sid, myEpoch)) return
        if (this._normalizeSessionId(this.currentSessionId) === this._normalizeSessionId(sid)) {
          this.$message.error('撤销失败：' + (e && e.message ? e.message : e))
        }
      } finally {
        if (this._compactEpochEq(sid, myEpoch)) this._setCompacting(sid, false)
      }
    },
    async abortGeneration () {
      if (this.streamFlushTimer != null) {
        clearTimeout(this.streamFlushTimer)
        this.streamFlushTimer = null
      }
      const aiMsg = this.currentAiMessageIndex >= 0 && this.messages[this.currentAiMessageIndex] ? this.messages[this.currentAiMessageIndex] : null
      this.flushStreamChunk(aiMsg)
      if (this.isWorkMode) {
        const runSid = this.currentSessionId
        const runId = runSid != null ? this.workRunIds[String(runSid)] : null
        if (runId) {
          cancelWorkbenchRun(runId).catch(() => {})
          this.$delete(this.workRunIds, String(runSid))
        }
      }
      // 保存中断前的局部内容，loadMessages 若返回较少内容则恢复（后端可能尚未落盘）
      const partialContent = aiMsg ? (aiMsg.content || '') : ''
      const partialRefs = aiMsg && aiMsg.references ? [...(aiMsg.references || [])] : []
      const sid = this.currentSessionId
      const isStreaming = sid != null && this.streamingSessionIds.indexOf(sid) !== -1
      const sessionCtrl = sid != null ? this.streamingControllers[sid] : null
      if (isStreaming || sessionCtrl) {
        // 立即中止 fetch；以当前会话在 map 中的 controller 为准，避免切会话后 currentStreamController 错位
        if (sessionCtrl) {
          try { sessionCtrl.abort() } catch (e) {}
          this.$delete(this.streamingControllers, sid)
        } else if (this.currentStreamController) {
          try { this.currentStreamController.abort() } catch (e) {}
        }
        this.currentStreamController = null
        // 仅断开 fetch/SSE，由持有该连接的 Pod 检测断开并 cancel 流、入库；不再调 /abort，避免 K8s 轮询打到其他 Pod
        this._endStreamForSession(sid)
        if (sid != null) {
          const dotIdx = this.sessionIdsWithRedDot.indexOf(sid)
          if (dotIdx !== -1) this.sessionIdsWithRedDot.splice(dotIdx, 1)
        }
        // 从服务端同步消息，将中断时的临时 id（temp-ai-xxx）替换为真实 id，以便「重新生成」可用
        try {
          await this.loadMessages(sid)
          // 若接口返回的最后一条 AI 消息内容少于本地已展示的局部内容，则保留本地的
          if (partialContent && partialContent.trim() && this.messages.length > 0) {
            let lastAiIdx = -1
            for (let i = this.messages.length - 1; i >= 0; i--) {
              if (this.messages[i].role === 'assistant') {
                lastAiIdx = i
                break
              }
            }
            if (lastAiIdx >= 0) {
              const apiMsg = this.messages[lastAiIdx]
              const apiContent = (apiMsg.versions && apiMsg.versions.length > 0)
                ? (apiMsg.versions[apiMsg.versions.length - 1]?.content || apiMsg.content || '')
                : (apiMsg.content || '')
              if ((!apiContent || apiContent.trim().length < partialContent.trim().length)) {
                this.$set(apiMsg, 'content', partialContent)
                if (apiMsg.versions && apiMsg.versions.length > 0) {
                  this.$set(apiMsg.versions[apiMsg.versions.length - 1], 'content', partialContent)
                }
                if (partialRefs.length > 0) {
                  this.$set(apiMsg, 'references', partialRefs)
                }
              }
            }
          }
        } catch (e) {
          console.error('中断后同步消息失败', e)
        }
      }
    },
    handleKeyDown (event) {
      if (event.key === 'Escape') {
        if (this.showSlashMenu) {
          event.preventDefault()
          this.inputMessage = ''
          return
        }
        if (this.newTopicPending && !this.inputMessage.trim()) {
          event.preventDefault()
          this.cancelNewTopicPending()
          return
        }
      }
      if (event.key === 'Backspace' && !this.inputMessage.trim() && this.newTopicPending) {
        this.cancelNewTopicPending()
        return
      }
      if (this.showSlashMenu && event.key === 'Enter' && !event.shiftKey) {
        if (event.isComposing || event.keyCode === 229) return
        event.preventDefault()
        this.applySlashNewTopic()
        return
      }
      if (event.key !== 'Enter') {
        return
      }
      // 中文等 IME 组合输入未结束时回车用于上屏，勿当发送
      if (event.isComposing || event.keyCode === 229) {
        return
      }
      // 长按 Enter 会重复 keydown，避免连发多条
      if (event.repeat) {
        return
      }
      if (this.isAttachmentBlockingSend) {
        event.preventDefault()
        const hint = this.attachmentSendBlockHint
        if (hint) this.$message.warning(hint)
        return
      }
      // 上下文压缩中禁止发送（与发送按钮禁用同源），避免压缩未落库时提问读到全文
      if (this.compactingContext) {
        event.preventDefault()
        this.$message.info('上下文压缩中，请稍候')
        return
      }
      if (event.ctrlKey || event.metaKey) {
        event.preventDefault()
        this.sendMessage()
      } else if (!event.shiftKey) {
        event.preventDefault()
        this.sendMessage()
      }
    },
    scrollToBottom () {
      this.chatStickToBottom = true
      const el = this.$refs.messagesContainer
      if (!el) return
      this._programmaticScrollLock = true
      el.scrollTop = el.scrollHeight
      requestAnimationFrame(() => {
        this._programmaticScrollLock = false
        if (el) this._messagesScrollPrevTop = el.scrollTop
      })
    },
    /** 上滑暂停后回底补渲、或流式排版完成导致高度变化时，贴底则跟上 */
    onStreamingMarkdownRendered (msgIndex) {
      if (msgIndex !== this.currentAiMessageIndex || !this.isCurrentSessionStreaming) return
      this.scheduleStickScrollToBottom()
    },
    /** 仅当用户仍在跟随底部时，因图表/Mermaid 增高而滚到底（避免 800px 阈值把略上方用户拉回） */
    onDiagramRendered (msgIndex) {
      if (msgIndex !== this.currentAiMessageIndex || !this.isCurrentSessionStreaming) return
      this.$nextTick(() => {
        this.scheduleStickScrollToBottom()
      })
    },
    /** 思考区内 Mermaid/图表渲染增高后，同步滚动 .think-content，并与正文共用 onDiagramRendered 的会话滚底逻辑 */
    onThinkMarkdownDiagramRendered (msgIndex) {
      this.$nextTick(() => {
        requestAnimationFrame(() => {
          const container = this.$refs.messagesContainer
          if (!container) return
          const items = container.querySelectorAll('.message-item')
          if (msgIndex < 0 || !items[msgIndex]) return
          const thinkContent = items[msgIndex].querySelector('.think-content')
          if (thinkContent) thinkContent.scrollTop = thinkContent.scrollHeight
        })
      })
      this.onDiagramRendered(msgIndex)
    },
    /** 后台刷新等：仅接近底部时跟上（与流式跟底 chatStickToBottom 无关的兜底场景可继续用） */
    scrollToBottomIfNearBottom (threshold = 120) {
      const el = this.$refs.messagesContainer
      if (!el) return
      const nearBottom = el.scrollTop + el.clientHeight >= el.scrollHeight - threshold
      if (nearBottom) {
        el.scrollTop = el.scrollHeight
      }
    },
    /**
     * 仅用消息区 scrollTop 滚到底，避免 scrollIntoView 连带滚动外层祖先导致「先被顶上去再回到底」的来回跳。
     * 试运营流结束自动反馈、选分后跟条等与滚底一致的场景使用。
     */
    _scrollMessagesContainerToBottomStable () {
      const el = this.$refs.messagesContainer
      if (!el) return
      this._programmaticScrollLock = true
      this.chatStickToBottom = true
      const apply = () => {
        el.scrollTop = el.scrollHeight
      }
      apply()
      requestAnimationFrame(() => {
        apply()
        requestAnimationFrame(() => {
          apply()
          setTimeout(() => {
            this._programmaticScrollLock = false
            this._messagesScrollPrevTop = el.scrollTop
          }, 100)
        })
      })
    },
    /** 滚动到最后一条消息的尾端：scrollTop 确保到底 */
    _scrollLastMessageToEnd () {
      const el = this.$refs.messagesContainer
      if (!el) return
      el.scrollTop = el.scrollHeight
    },
    /** 仅后台刷新等场景用：滚动到底 + 一次延迟兜底（Mermaid 渲染），避免多次跳动 */
    scrollToLastMessage () {
      this.scrollToBottom()
      setTimeout(() => this.scrollToBottom(), 350)
    },
    parseThinkBlocks (content) {
      return parseThinkBlocksUtil(content)
    },
    getParsedThinkBlocksByContent (content) {
      return parseThinkBlocksUtil(content || '')
    },
    getParsedThinkBlocks (msg, index) {
      if (!msg) return { thinkParts: [], mainContent: '' }
      const content = this.getDisplayContent(msg) || ''
      const key = String(msg.id || msg.msgId || 'idx-' + index) + '-' + (msg.currentVersionIndex != null ? msg.currentVersionIndex : 0)
      const cached = this._thinkParseCache[key]
      if (cached && cached.content === content) return cached.parsed
      const parsed = parseThinkBlocksUtil(content)
      // 渲染路径内勿 $set，避免触发多余重绘甚至更新循环
      this._thinkParseCache[key] = { content, parsed }
      return parsed
    },
    getThinkCharCount (msg, index) {
      const parts = this.getParsedThinkBlocks(msg, index).thinkParts
      if (!parts.length) return 0
      return parts.join('').length
    },
    hasThinkCloseInContent (msg) {
      return THINK_CLOSE_RE.test(this.getDisplayContent(msg) || '')
    },
    /** 主回答区展示用正文：优先 mainContent；若模型把回复全放在思考块内则回退到 thinkParts */
    getAssistantAnswerContent (msg, index) {
      const parsed = this.getParsedThinkBlocks(msg, index)
      const main = (parsed.mainContent || '').trim()
      if (main) return main
      if (this.isSkillSourceMessage(msg)) return ''
      const thinkOnly = (parsed.thinkParts || []).join('\n\n').trim()
      return thinkOnly
    },
    /** 展示思考折叠块：有独立思考段，或流式阶段思考尚未结束（避免思考内容进正文区） */
    shouldShowThinkBlock (msg, index) {
      const parsed = this.getParsedThinkBlocks(msg, index)
      if (!(parsed.thinkParts || []).length) return false
      if ((parsed.mainContent || '').trim()) return true
      return this.isAssistantThinkingStream(msg, index)
    },
    /** @deprecated 保留别名，供少量逻辑引用 */
    hasSeparateThinkSection (msg, index) {
      return this.shouldShowThinkBlock(msg, index) && !!(this.getParsedThinkBlocks(msg, index).mainContent || '').trim()
    },
    toggleThinkExpand (msg, index) {
      const key = msg.id || msg.msgId || 'msg-' + (typeof index === 'number' ? index : this.messages.indexOf(msg))
      const content = this.getDisplayContent(msg) || ''
      const isStreamingHere = this.isCurrentSessionStreaming && index === this.currentAiMessageIndex
      const hasThinkClose = THINK_CLOSE_RE.test(content)
      const inThinkingStream =
        isStreamingHere &&
        !hasThinkClose &&
        this.getParsedThinkBlocks(msg, index).thinkParts.length > 0
      if (inThinkingStream) {
        const curExpanded = !!this.expandedThink[key]
        this.$set(this.expandedThink, key, !curExpanded)
        return
      }
      this.$set(this.expandedThink, key, !this.expandedThink[key])
    },
    isThinkExpanded (msg, index) {
      const key = msg.id || msg.msgId || 'msg-' + (typeof index === 'number' ? index : this.messages.indexOf(msg))
      if (!this.getParsedThinkBlocks(msg, index).thinkParts.length) return false
      // 默认折叠（含流式思考中），点击标题再展开
      return !!this.expandedThink[key]
    },
    /** 任务步骤回显：取当前 AI 消息已回显的步骤数组（task_plan 事件写入） */
    getTaskSteps (msg) {
      return (msg && Array.isArray(msg.taskSteps)) ? msg.taskSteps : []
    },
    _taskStepsKey (msg, index) {
      return msg.id || msg.msgId || 'msg-' + (typeof index === 'number' ? index : this.messages.indexOf(msg))
    },
    toggleTaskStepsExpand (msg, index) {
      if (!this.getTaskSteps(msg, index).length) return
      const key = this._taskStepsKey(msg, index)
      this.$set(this.expandedTaskSteps, key, !this.isTaskStepsExpanded(msg, index))
    },
    isTaskStepsExpanded (msg, index) {
      const steps = this.getTaskSteps(msg, index)
      if (!steps.length) return false
      const key = this._taskStepsKey(msg, index)
      const override = this.expandedTaskSteps[key]
      if (typeof override === 'boolean') return override
      // 默认：当前会话流式执行中展开（看每步实时进度），结束后恢复为收起的摘要行
      const isCur = this.isCurrentSessionStreaming && index === this.currentAiMessageIndex
      return isCur
    },
    taskStepsSummaryText (msg, index) {
      const isCur = this.isCurrentSessionStreaming && index === this.currentAiMessageIndex
      const disconnected = !!(msg && msg.streamDisconnected)
      const elapsed = this.workStepsElapsedMs(msg, index)
      const time = elapsed > 0 ? ' · ' + this.formatWorkDuration(elapsed) : ''
      if (disconnected) {
        return '执行步骤 · 连接已断开' + time
      }
      if (isCur && this.currentStreamStage === 'task_plan') {
        return '任务计划 · 规划中' + time
      }
      if (isCur) {
        return '执行步骤 · 执行中' + time
      }
      return '执行步骤' + time
    },
    isTaskStepRunning (msg, index, si) {
      const isCur = this.isCurrentSessionStreaming && index === this.currentAiMessageIndex
      if (!isCur || (msg && msg.streamDisconnected)) return false
      if (this.currentStreamStage === 'task_step' && this.currentStageExtra) {
        return si === (this.currentStageExtra.index || 0)
      }
      return false
    },
    isTaskStepDone (msg, index, si) {
      const isCur = this.isCurrentSessionStreaming && index === this.currentAiMessageIndex
      if (isCur) {
        // 流式中：处于执行阶段时，早于当前步的都算已完成
        if (this.currentStreamStage === 'task_step' && this.currentStageExtra) {
          return si < (this.currentStageExtra.index || 0)
        }
        return false
      }
      // 非流式（已结束 / 历史加载）：视为全部完成
      return true
    },
    /** 当前助手消息处于「思考标签未闭合」的流式阶段：用于隐藏底部无主回答占位等 */
    isAssistantThinkingStream (msg, index) {
      if (!msg || msg.role !== 'assistant') return false
      if (!this.isCurrentSessionStreaming || index !== this.currentAiMessageIndex) return false
      const content = this.getDisplayContent(msg) || ''
      if (THINK_CLOSE_RE.test(content)) return false
      return this.getParsedThinkBlocks(msg, index).thinkParts.length > 0
    },
    toggleRefExpand (msg, index) {
      const key = msg.id || msg.msgId || 'msg-' + (typeof index === 'number' ? index : this.messages.indexOf(msg))
      this.$set(this.expandedRefs, key, !this.expandedRefs[key])
    },
    isRefExpanded (msg, index) {
      const key = msg.id || msg.msgId || 'msg-' + (typeof index === 'number' ? index : this.messages.indexOf(msg))
      return !!this.expandedRefs[key]
    },
    /** 参考来源折叠摘要文案：统计知识库文档 / 网络资源数量 */
    refSummaryText (msg, index) {
      const refs = this.getDisplayReferences(msg, index) || []
      let kb = 0
      let web = 0
      for (const r of refs) {
        if (this.isWebRef(r)) web++
        else kb++
      }
      const parts = []
      if (kb) parts.push(`${kb} 篇知识库文档`)
      if (web) parts.push(`${web} 个网络资源`)
      return parts.length ? `参考 ${parts.join(' · ')}` : '参考来源'
    },
    getReferenceFileMeta (ref) {
      const name = (ref.documentName || '').trim()
      const extMatch = name.match(/\.([a-zA-Z0-9]+)$/i)
      const ext = extMatch ? extMatch[1].toLowerCase() : 'docx'
      const docId = (ref.documentId || ref.document_id || '').toString()
      const baseId = docId ? (docId.length > 16 ? docId.slice(-16) : docId) : '—'
      return `${baseId}.${ext}`
    },
    isWebRef (ref) {
      if (!ref) return false
      const st = (ref.sourceType || ref.source_type || '').toString().toLowerCase()
      if (st === 'web') return true
      const url = ref.url || ref.link
      const docId = ref.documentId || ref.document_id
      return !!(url && !docId)
    },
    /** 字符数友好格式：<1万显示原值，否则保留一位小数用「万」 */
    formatChars (n) {
      n = Number(n) || 0
      if (n < 10000) return n + ' 字'
      return (n / 10000).toFixed(1) + ' 万字'
    },
    // 把附件处理摘要的每文件明细，按文件名注入到该 AI 回复对应的上一条 user 消息的附件 chip 上，
    // 供 ChatAttachmentPreview 的 chipStatusText 显示「原始X → 送入Y」。
    applyAttachmentSummaryToUserMsg (aiMsg, summary) {
      if (!aiMsg || !summary || !Array.isArray(summary.files) || !summary.files.length) return
      const aiIdx = this.messages.indexOf(aiMsg)
      if (aiIdx <= 0) return
      // 找最近的一条 user 消息（通常就是紧邻的上一条）
      let userMsg = null
      for (let i = aiIdx - 1; i >= 0; i--) {
        if (this.messages[i].role === 'user') { userMsg = this.messages[i]; break }
      }
      if (!userMsg || !Array.isArray(userMsg.attachments) || !userMsg.attachments.length) return
      // 按文件名建索引（同名取第一条，与后端去重后一致）
      const byName = {}
      for (const f of summary.files) {
        const nm = f.name || ''
        if (nm && !byName[nm]) byName[nm] = f
      }
      userMsg.attachments.forEach(att => {
        const nm = att.fileName || att.name || ''
        const f = byName[nm]
        if (f) {
          this.$set(att, 'processStat', {
            originalChars: Number(f.originalChars) || 0,
            effectiveChars: Number(f.effectiveChars) || 0,
            snipped: !!f.snipped
          })
        }
      })
    },
    async handleReferenceItemClick (ref) {
      // 联网检索来源：有 url 则打开原网页
      const url = ref.url || ref.link
      if (url && (ref.sourceType === 'web' || ref.source_type === 'web' || !(ref.documentId || ref.document_id))) {
        window.open(url, '_blank')
        return
      }
      // 附件类型：预览文件
      const attId = ref.attachmentId
      if (attId) {
        let att = this.attachments.find(a => (a.id || a.attachmentId) === attId)
        if (!att) {
          try {
            const res = await this.currentChatApi.getAttachment(attId)
            if (res.code === 200 && res.data) att = res.data
          } catch (e) {
            console.error(e)
          }
        }
        if (att) this.previewFile(att)
        else this.$message.warning('附件不存在或已删除')
        return
      }
      const docId = ref.documentId || ref.document_id
      if (!docId) {
        this.$message.warning('文档ID不存在，无法跳转')
        return
      }
      this._openReference(docId, {
        pageNumber: ref.pageNumber,
        quote: ref.quote
      }, ref.documentName || ref.document_name)
    },
    renderMarkdown (content) {
      if (!content) return ''
      try {
        return marked(content)
      } catch (e) {
        console.error('Markdown 渲染错误', e)
        return content
      }
    },
    renderMarkdownWithClickableReferences (content, references, documentIds) {
      if (!content) return ''
      
      // 构建文档标题到documentId的映射
      const titleToDocIdMap = {}
      
      // 方式1：如果有references数据，直接使用
      if (references && Array.isArray(references) && references.length > 0) {
        references.forEach(ref => {
          if (ref.documentName && ref.documentId) {
            const title = ref.documentName.trim()
            titleToDocIdMap[title] = ref.documentId
            // 也支持去掉特殊字符的匹配
            const normalizedTitle = title.replace(/[^\w\u4e00-\u9fa5]/g, '')
            if (normalizedTitle !== title && normalizedTitle.length > 0) {
              titleToDocIdMap[normalizedTitle] = ref.documentId
            }
          }
        })
        console.log('renderMarkdownWithClickableReferences - references映射', titleToDocIdMap)
      } else {
        console.log('renderMarkdownWithClickableReferences - 没有references数据', { references, documentIds })
      }
      
      // 先处理原始文本（在markdown渲染前），将参考来源转换为可点击的span
      let processedContent = content
      if (Object.keys(titleToDocIdMap).length > 0) {
        // 匹配参考来源部分（原始文本格式）
        const textPattern = /(?:---\s*)?(?:参考来源|引用来源)[：:]\s*\n((?:\s*\d+\.\s*[^\n]+\n?)+)/g
        processedContent = processedContent.replace(textPattern, (match, refList) => {
          const refItemPattern = /(\d+)\.\s*([^\n]+)/g
          const processedRefList = refList.replace(refItemPattern, (itemMatch, num, title) => {
            const trimmedTitle = title.trim()
            const docId = this.findDocumentId(trimmedTitle, titleToDocIdMap)
            
            if (docId) {
              // 使用span而不是a标签，避免markdown渲染问题
              return `${num}. <span class="reference-link" data-doc-id="${docId}" data-doc-title="${this.escapeHtml(trimmedTitle)}" title="点击查看文档详情">${this.escapeHtml(trimmedTitle)}</span>`
            }
            return itemMatch
          })
          
          const prefix = match.includes('---') ? '---\n' : ''
          return `${prefix}参考来源：\n${processedRefList}`
        })
      }
      
      // 渲染markdown
      let html = this.renderMarkdown(processedContent)
      
      // 再处理HTML格式（markdown渲染后），处理可能被markdown转换的格式
      if (Object.keys(titleToDocIdMap).length > 0) {
        // 匹配HTML格式的参考来源
        const htmlPatterns = [
          /(<p[^>]*>)?(?:参考来源|引用来源)[：:]\s*(?:<br\s*\/?>|\n)\s*((?:\s*\d+\.\s*[^<\n]+(?:<br\s*\/?>|\n)?\s*)+)(<\/p>)?/gi,
          /(?:参考来源|引用来源)[：:]\s*((?:\s*\d+\.\s*[^<\n]+(?:\s*<br\s*\/?>)?\s*)+)/gi
        ]
        
        htmlPatterns.forEach(pattern => {
          html = html.replace(pattern, (match, refList, p1, p2) => {
            const refItemPattern = /(\d+)\.\s*([^<\n]+)/g
            const processedRefList = refList.replace(refItemPattern, (itemMatch, num, title) => {
              const trimmedTitle = title.trim().replace(/<[^>]+>/g, '') // 移除HTML标签
              
              // 如果已经是reference-link，跳过
              if (itemMatch.includes('reference-link')) {
                return itemMatch
              }
              
              const docId = this.findDocumentId(trimmedTitle, titleToDocIdMap)
              
              if (docId) {
                return `${num}. <a href="javascript:void(0)" class="reference-link" data-doc-id="${docId}" data-doc-title="${this.escapeHtml(trimmedTitle)}" title="点击查看文档详情">${this.escapeHtml(trimmedTitle)}</a>`
              }
              return `${num}. ${this.escapeHtml(trimmedTitle)}`
            })
            
            return `<p><strong>参考来源：</strong><br>${processedRefList}</p>`
          })
        })
      }
      
      return html
    },
    findDocumentId (title, titleToDocIdMap) {
      if (!title || !titleToDocIdMap) return null
      
      const trimmedTitle = title.trim()
      
      // 精确匹配
      if (titleToDocIdMap[trimmedTitle]) {
        return titleToDocIdMap[trimmedTitle]
      }
      
      // 规范化匹配（去掉特殊字符）
      const normalizedTitle = trimmedTitle.replace(/[^\w\u4e00-\u9fa5]/g, '')
      if (normalizedTitle && titleToDocIdMap[normalizedTitle]) {
        return titleToDocIdMap[normalizedTitle]
      }
      
      // 部分匹配
      for (const [refTitle, refDocId] of Object.entries(titleToDocIdMap)) {
        if (trimmedTitle.includes(refTitle) || refTitle.includes(trimmedTitle)) {
          return refDocId
        }
      }
      
      return null
    },
    escapeHtml (text) {
      if (!text) return ''
      const div = document.createElement('div')
      div.textContent = text
      return div.innerHTML
    },
    openReferenceDoc (payload, msg, index) {
      const docId = payload && payload.docId
      if (!docId) {
        this.$message.warning('文档ID不存在，无法跳转')
        return
      }
      // 内联引用只带 docId，这里按当前消息的 references 补回 quote/pageNumber 供预览定位/高亮
      const ref = this._findRefByDoc(msg, index, String(docId), payload.docTitle)
      this._openReference(docId, {
        pageNumber: (ref && ref.pageNumber) || payload.pageNumber,
        quote: (ref && ref.quote) || payload.quote
      }, payload.docTitle || payload.documentName)
    },
    /** 打开或复用右侧预览面板标签；key 相同视为同一内容并更新地址 */
    _openPanelTab (key, href, title) {
      if (!key || !href) return
      let tab = this.refTabs.find(t => t.docId === key)
      if (tab) {
        tab.url = href
        tab.title = title || tab.title
      } else {
        tab = { id: 'ref-' + (++this._refTabSeq), url: href, title: title || '预览', docId: key }
        this.refTabs.push(tab)
      }
      this.activateRefTab(tab.id)
      // 只在面板“刚打开”时按屏幕算一次默认宽；若面板已开着，保持当前宽度不变
      if (!this.refPanelOpen) {
        this.refPanelWidthPx = this._defaultRefPanelWidth()
        this.$el.style.setProperty('--ref-panel-w', this.refPanelWidthPx + 'px')
      }
      this.refPanelOpen = true
    },
    /** 打开参考文献（主播/面板内）：按 docId 去重——已开同一文档则切到其标签并跳到新位置，否则新增一个标签 */
    _openReference (docId, opts = {}, title = '') {
      if (!docId) {
        this.$message.warning('文档ID不存在，无法跳转')
        return
      }
      if (!this.isNarrowViewport) {
        const href = buildEditorUrl(this.$router, docId, opts)
        if (!href) {
          this.$message.warning('文档地址解析失败')
          return
        }
        this._openPanelTab('doc-' + docId, href, title || '文档预览')
        return
      }
      openEditorInNewTab(this.$router, docId, opts)
    },
    /** 切换面板内标签；若标签栏溢出，把激活标签滚动到可见处 */
    activateRefTab (tabId) {
      if (!this.refTabs.some(t => t.id === tabId)) return
      this.activeRefTabId = tabId
      this.$nextTick(() => {
        const tabsEl = this.$refs.refPanelTabs
        if (!tabsEl) return
        const el = tabsEl.querySelector('.ref-panel-tab.active')
        if (el && typeof el.scrollIntoView === 'function') el.scrollIntoView({ block: 'nearest', inline: 'nearest' })
      })
    },
    /** 关闭面板内单个标签；关掉激活中的标签时切到相邻标签，标签全关则关闭面板 */
    closeRefTab (tabId) {
      const idx = this.refTabs.findIndex(t => t.id === tabId)
      if (idx < 0) return
      this.refTabs.splice(idx, 1)
      if (this.activeRefTabId === tabId) {
        const next = this.refTabs[Math.min(idx, this.refTabs.length - 1)]
        if (next) this.activateRefTab(next.id)
        else this.closeReferencePanel()
      }
    },
    /** 面板内的「在新标签打开」：打开当前激活标签的 URL（保留定位/引用） */
    openCurrentRefInNewTab () {
      const tab = this.refTabs.find(t => t.id === this.activeRefTabId)
      if (tab && tab.url) window.open(tab.url, '_blank')
    },
    closeReferencePanel () {
      if (!this.refPanelOpen) return
      this.refPanelClosing = !this.isNarrowViewport
      this.refPanelOpen = false
      this.refTabs = []
      this.activeRefTabId = null
    },
    /** 面板滑出动画结束后，撤掉「行布局」，聊天区回到单列 */
    onRefPanelLeft () {
      this.refPanelClosing = false
    },
    /** 参考面板打开的默认宽度：默认取聊天区一半（聊天/面板各占半），但保证聊天列仍有约 420px 可读空间 */
    _defaultRefPanelWidth () {
      const area = this._chatAreaWidth()
      // 面板是聊天区(右侧)的兄弟：面板占多少宽，聊天列就等量缩多少。上限 = 聊天区当前宽度 - 聊天列最小宽 - 分隔条
      const maxW = area ? Math.max(320, area - 420 - 8) : 860 // 420 聊天列下限 + 8 分隔条
      let w = Math.round(area * 0.5)
      w = Math.min(w, maxW)
      return Math.max(320, Math.min(w, 860))
    },
    _chatAreaWidth () {
      const el = this.$refs.chatArea
      if (!el || typeof el.getBoundingClientRect !== 'function') return 0
      return el.getBoundingClientRect().width
    },
    startSidebarResize (e) {
      const el = this.$refs.sidebar
      this._startDrag(e, 'sidebar', el ? el.offsetWidth : this.sidebarWidthPx)
    },
    startRefPanelResize (e) {
      const el = this.$refs.refPanel
      this._startDrag(e, 'refPanel', el ? el.offsetWidth : this.refPanelWidthPx)
    },
    _startDrag (e, mode, startWidth) {
      if (!e) return
      e.preventDefault()
      this.dragMode = mode
      this.dragStartX = e.clientX
      this.dragStartWidth = startWidth
      this.dragAreaWidth = this._chatAreaWidth()
      // 拖拽只移动引导线、不实时改宽度（见 _onDragMove），避免每像素触发面板/聊天区回流——这是卡顿主因。
      // 记录根节点几何用于换算；面板内部 iframe 在拖拽期间禁掉指针事件，保证 mouseup 即便落在 iframe 上也回到外层结束拖拽。
      const rr = this.$el.getBoundingClientRect()
      this._rootRect = rr
      if (mode === 'refPanel' && this.$refs.refPanel) {
        // 多标签下每文档一个 iframe，只冻结当前可见（激活激活中）的那个指针事件，
        // 否则拖拽中 mouseup 落进 iframe 会结束不了拖拽
        const panels = this.$refs.refPanel.querySelectorAll('.ref-panel-iframe')
        let iframe = null
        for (let i = 0; i < panels.length; i++) {
          if (panels[i].style.display !== 'none') { iframe = panels[i]; break }
        }
        if (iframe) {
          this._dragIframe = iframe
          iframe.style.pointerEvents = 'none'
        }
      }
      window.addEventListener('mousemove', this._onDragMove)
      window.addEventListener('mouseup', this._onDragEnd)
      document.body.style.userSelect = 'none'
      document.body.style.cursor = 'col-resize'
    },
    /** 拖拽中：只让引导线跟随光标（仅 transform，不触发布局/回流），不改任何宽度 */
    _onDragMove (e) {
      if (!this.dragMode) return
      const guide = this.$refs.resizeGuide
      if (guide) {
        guide.style.transform = 'translateX(' + Math.round(e.clientX - this._rootRect.left) + 'px)'
      }
    },
    /** 松开鼠标：一次性把最终宽度写入 CSS 变量与响应式数据，并移除引导线 */
    _onDragEnd (e) {
      if (!this.dragMode) return
      if (this.dragMode === 'sidebar') {
        let w = this.dragStartWidth + (e.clientX - this.dragStartX)
        w = Math.max(200, Math.min(w, 480))
        this.sidebarWidthPx = Math.round(w)
        this.$el.style.setProperty('--sidebar-w', Math.round(w) + 'px')
      } else if (this.dragMode === 'refPanel') {
        let w = this.dragStartWidth + (this.dragStartX - e.clientX)
        // 面板是聊天区的右侧兄弟：加宽面板会等量挤窄聊天列。
        // dragAreaWidth(已含右侧分隔条) + dragStartWidth ≈ 聊天列+面板占位，减去聊天列下限 420 即为面板可放宽上限
        const maxW = this.dragAreaWidth
          ? Math.max(320, this.dragAreaWidth + this.dragStartWidth - 420)
          : 860
        w = Math.max(320, Math.min(w, 860, maxW))
        this.refPanelWidthPx = Math.round(w)
        this.$el.style.setProperty('--ref-panel-w', Math.round(w) + 'px')
      }
      if (this._dragIframe) {
        this._dragIframe.style.pointerEvents = ''
        this._dragIframe = null
      }
      this.dragMode = ''
      window.removeEventListener('mousemove', this._onDragMove)
      window.removeEventListener('mouseup', this._onDragEnd)
      document.body.style.userSelect = ''
      document.body.style.cursor = ''
      this._rootRect = null
    },
    /** 在当前消息的引用列表中定位与内联引用匹配的那条（按 documentId，优先再按 documentName 吻合），回传其 quote/pageNumber */
    _findRefByDoc (msg, index, docId, docTitle) {
      let references = (msg && (msg.references || [])) || []
      // 引用可能存于历史版本（msg.references 为空）时，退回到展示列表兜底
      if (!references.length && typeof index === 'number') {
        references = this.getDisplayReferences(msg, index) || []
      }
      const norm = (t) => String(t || '').trim()
      if (docTitle) {
        const byTitle = references.find(r => norm(r.documentId) === docId && norm(r.documentName || r.document_name) === norm(docTitle))
        if (byTitle) return byTitle
      }
      return references.find(r => norm(r.documentId || r.document_id) === docId) || null
    },
    handleReferenceClick (event, msg, index) {
      // 事件委托兜底：处理参考文献链接点击
      let target = event.target
      while (target && target !== event.currentTarget) {
        if (target.classList && target.classList.contains('reference-link')) break
        target = target.parentElement
        if (!target) break
      }
      if (target && target.classList && target.classList.contains('reference-link')) {
        event.preventDefault()
        event.stopPropagation()
        const docId = target.getAttribute('data-doc-id')
        const docTitle = target.getAttribute('data-doc-title')
        if (docId) this.openReferenceDoc({ docId, docTitle }, msg, index)
      }
    },
    async fetchKnowledgeBases (fromAutoRefresh = false) {
      if (this.publicAccessDenied || (this.agentInfo.uniqueKey === 'general_kb' && !this.isGeneralAgent)) return
      if (!this.agentInfo.uniqueKey) return
      const requestAgentId = this.agentInfo.id
      const requestUniqueKey = this.agentInfo.uniqueKey
      const sameAgent = () => String(requestAgentId == null ? '' : requestAgentId) === String(this.agentInfo.id == null ? '' : this.agentInfo.id)
        && String(requestUniqueKey || '') === String(this.agentInfo.uniqueKey || '')
      const prevIds = new Set((this.knowledgeBases || []).map(k => k.id))
      try {
        const res = await this.currentChatApi.getKnowledgeBases(this.agentInfo.uniqueKey)
        if (!sameAgent()) return
        if (res.code === 200) {
          const next = res.data || []
          const hasNew = next.some(k => k.id != null && !prevIds.has(k.id))
          this.knowledgeBases = next
          // 若有当前会话，从 Redis 恢复知识库选择
          if (this.currentSessionId) {
            await this._restoreKnowledgeSelectionForSession(this.currentSessionId)
          } else if (next.length > 0) {
            this.enableKnowledge = this.kbDefaultEnabled
            this._applyKnowledgeToggleState()
          }
          this._applyKbVisibilityPolicy()
          this._warnPublicKbCapIfNeeded()
          // 智能体新绑定库后：同步选中并写回 Redis，避免仍用空的 selectedKnowledgeIds 提问
          if (fromAutoRefresh && hasNew && this.currentSessionId != null && next.length > 0) {
            this._applyKnowledgeToggleState()
            this._persistKnowledgeSelection()
          }
        }
      } catch (e) {
        console.error(e)
      }
      // 拉取智能体是否支持联网（按所属部门配置，所有用户可见）
      if (this.agentInfo.id) {
        getWebSearchAgentFlags([this.agentInfo.id]).then(r => {
          if (!sameAgent()) return
          if (r && r.code === 200 && r.data) {
            // 通用智能体联网能力以管理端配置为准，不按部门智能体开关
            if (this.isGeneralAgent) {
              this.agentWebSearchEnabled = !!this.agentInfo.webSearchVisible
              if (!this.agentWebSearchEnabled) this.enableWebSearch = false
              return
            }
            const v = r.data[this.agentInfo.id] ?? r.data[String(this.agentInfo.id)]
            this.agentWebSearchEnabled = !!v
            if (!this.agentWebSearchEnabled && this.enableWebSearch) this.enableWebSearch = false
          }
        }).catch(() => {
          if (this.isGeneralAgent) {
            this.agentWebSearchEnabled = !!this.agentInfo.webSearchVisible
            return
          }
          if (sameAgent()) this.agentWebSearchEnabled = false
        })
      } else {
        this.agentWebSearchEnabled = null
      }
      // 拉取联网检索额度（管理端与公开页均需，用于置灰/提示及显示剩余额度）
      getWebSearchQuota().then(r => {
        if (!sameAgent()) return
        if (r && r.code === 200 && r.data) {
          const d = r.data
          this.webSearchQuota = { ...d, canUse: d.canUse ?? d.enabled, reason: d.reason ?? d.message }
          if (!this.isPublicPage && !this.webSearchQuota.canUse && this.enableWebSearch) this.enableWebSearch = false // 管理端：部门未启用或超限时关闭联网
        }
      }).catch(() => {})
      this.refreshKbSupplementStats()
    },
    kbSupplementMapKeyForState (messageId, versionOrder) {
      const sid = isManualKbSupplementMessageId(messageId) ? this.currentSessionId : undefined
      return kbSupplementMapKey(messageId, versionOrder, sid)
    },
    applyKbSupplementQuestion (opt) {
      if (!opt) return
      if (isManualKbSupplementNewOption(opt)) {
        const vo = nextManualKbSupplementVersionOrder(this.kbSupplementMap, this.currentSessionId)
        this.kbSupplementMessageId = 0
        this.kbSupplementVersionOrder = vo
        this.kbSupplementUserQuestion = ''
        this.kbSupplementSelectedKey = KB_SUPPLEMENT_MANUAL_VALUE
        this.kbSupplementInitialRecord = null
        return
      }
      if (isManualKbSupplementOption(opt)) {
        const vo = opt.versionOrder != null ? opt.versionOrder : 0
        const key = opt.value || this.kbSupplementMapKeyForState(0, vo)
        this.kbSupplementMessageId = 0
        this.kbSupplementVersionOrder = vo
        this.kbSupplementUserQuestion = ''
        this.kbSupplementSelectedKey = key
        const rec = (opt.record && opt.record.submitted ? opt.record : null) || this.kbSupplementMap[key]
        this.kbSupplementInitialRecord = rec && rec.submitted ? rec : null
        return
      }
      this.kbSupplementMessageId = opt.messageId
      this.kbSupplementVersionOrder = opt.versionOrder != null ? opt.versionOrder : 0
      this.kbSupplementUserQuestion = opt.question || ''
      this.kbSupplementSelectedKey = opt.value
      this.kbSupplementInitialRecord = opt.record && opt.record.submitted ? opt.record : null
    },
    openKbSupplementFromToolbar () {
      if (this.isPublicPage && !getToken()) {
        const returnPath = this.$route.fullPath || '/public/chat'
        enterPublicChatFlow(returnPath)
        window.location.href = `/login?redirect=${encodeURIComponent(returnPath)}`
        return
      }
      if (!this.knowledgeBases || !this.knowledgeBases.length) {
        this.$message.warning('当前智能体未绑定知识库')
        return
      }
      if (!this.currentSessionId) {
        this.$message.warning('请先选择或创建会话')
        return
      }
      this.applyKbSupplementQuestion(buildManualKbSupplementOption())
      this.kbSupplementVisible = true
    },
    onKbSupplementQuestionChange (opt) {
      this.applyKbSupplementQuestion(opt)
    },
    /** 点击反馈表单外关闭表单 */
    handleClickOutsideFeedback (e) {
      if (this.feedbackFormMsg) {
        const ref = this.$refs.feedbackFormRef
        const panel = Array.isArray(ref) ? ref[0] : ref
        if (panel && panel.contains(e.target)) return
        if (e.target.closest && e.target.closest('[data-feedback-btn]')) return
        this.closeFeedbackForm()
      }
    },
    // 拖拽上传
    handleDragOver (e) {
      if (!this.currentSessionId) return
      e.preventDefault()
      this.isDragOver = true
    },
    handleDragLeave (e) {
      if (!e.currentTarget.contains(e.relatedTarget)) {
        this.isDragOver = false
      }
    },
    handleDrop (e) {
      this.isDragOver = false
      if (!this.currentSessionId) {
        this.$message.warning('请先创建或选择一个会话')
        return
      }
      const files = Array.from(e.dataTransfer?.files || [])
      if (!files.length) return
      for (const file of files) {
        if (this.beforeUpload(file)) {
          this.handleHttpRequest({ file })
        }
      }
    },
    /** 粘贴上传：支持 Ctrl+V 粘贴剪贴板中的图片或文件 */
    handlePaste (e) {
      if (!this.currentSessionId) return
      const items = e.clipboardData?.items
      if (!items || !items.length) return
      const toUpload = []
      for (const item of items) {
        if (item.kind !== 'file') continue
        let file = item.getAsFile()
        if (!file) continue
        // 粘贴的图片可能无文件名，补全
        if (!file.name || !file.name.trim()) {
          const ext = file.type === 'image/png' ? 'png' : (file.type === 'image/jpeg' ? 'jpg' : 'png')
          file = new File([file], `image.${ext}`, { type: file.type })
        }
        if (this.beforeUpload(file)) toUpload.push(file)
      }
      if (toUpload.length > 0) {
        e.preventDefault()
        toUpload.forEach(file => this.handleHttpRequest({ file }))
      }
    },
    // 附件上传相关方法
    beforeUpload (file) {
      const allowTypes = ['pdf', 'doc', 'docx', 'ppt', 'pptx', 'xls', 'xlsx', 'jpg', 'jpeg', 'png', 'bmp', 'gif']
      const fileType = file.name.split('.').pop().toLowerCase()
      const isImage = /^(jpg|jpeg|png|bmp|gif)$/i.test(fileType)
      const maxSize = isImage ? 20 * 1024 * 1024 : 100 * 1024 * 1024

      if (!allowTypes.includes(fileType)) {
        this.$message.error('不支持的文件格式，仅支持：PDF、Word、PPT、Excel、图片')
        return false
      }
      const excelCheck = validateExcelSize(file)
      if (!excelCheck.ok) {
        this.$message.error(excelCheck.msg)
        return false
      }
      if (file.size > maxSize) {
        const sizeUnit = isImage ? '20MB' : '100MB'
        this.$message.error(`文件大小不能超过 ${sizeUnit}`)
        return false
      }
      if (this.attachments.length >= 5) {
        this.$message.error('最多只能上传5个文件')
        return false
      }
      if (isImage) {
        const imageItems = this.attachments.filter(a => /^(jpg|jpeg|png|bmp|gif)$/i.test(String((a && (a.fileType || a.type)) || '')))
        if (imageItems.length >= 4) {
          this.$message.error('每次最多上传4张图片')
          return false
        }
        const totalImageBytes = imageItems.reduce((sum, a) => sum + (Number(a.fileSize) || 0), 0) + file.size
        if (totalImageBytes > 40 * 1024 * 1024) {
          this.$message.error('图片总大小不能超过40MB')
          return false
        }
      }
      return true
    },
    async handleHttpRequest (options) {
      const { file } = options
      const fileType = file.name.split('.').pop().toLowerCase()
      const tempId = 'temp_' + Date.now() + '_' +Math.random().toString(36).slice(2)
      // 1. 立即回显：推入附件列表
      this.attachments.push({
        tempId,
        id: tempId,
        fileName: file.name,
        fileType,
        fileSize: file.size,
        uploadProgress: 0,
        status: 'uploading',
        parseStatus: 'pending',
        rawFile: file
      })
      // 2. 自定义上传（带进度）
      const formData = new FormData()
      formData.append('file', file)
      try {
        const res = await request({
          url: '/common/upload',
          method: 'post',
          data: formData,
          headers: {
            ...this.uploadHeaders
          },
          onUploadProgress: (e) => {
            const pct = e.total ? Math.round((e.loaded / e.total) * 100) : 0
            this.updateAttachmentProgress(tempId, pct)
          }
        })
        if (res.code === 200) {
          await this.createAttachmentFromUpload(res, file, fileType, tempId)
        } else {
          this.markAttachmentFailed(tempId)
        }
      } catch (e) {
        console.error('文件上传失败', e)
        this.markAttachmentFailed(tempId)
      }
    },
    updateAttachmentProgress (tempId, pct) {
      const idx = this.attachments.findIndex(a => a.tempId === tempId)
      if (idx >= 0) {
        const next = Math.min(100, Math.max(0, Math.round(Number(pct) || 0)))
        if (next >= 100) {
          this.$set(this.attachments, idx, applyAttachmentUploadComplete({
            ...this.attachments[idx],
            uploadProgress: 100
          }))
        } else {
          this.$set(this.attachments[idx], 'uploadProgress', next)
        }
      }
    },
    markAttachmentFailed (tempId, message) {
      const idx = this.attachments.findIndex(a => a.tempId === tempId)
      if (idx >= 0) {
        this.$set(this.attachments[idx], 'status', 'failed')
        this.$set(this.attachments[idx], 'parseStatus', 'failed')
        this.$set(this.attachments[idx], 'parseError', message || '')
      }
      this.$message.error(message || '文件上传失败')
    },
    async createAttachmentFromUpload (uploadRes, file, fileType, tempId) {
      const idx = this.attachments.findIndex(a => a.tempId === tempId)
      if (idx < 0) return // 用户已删除
      this.$set(this.attachments, idx, applyAttachmentUploadComplete(this.attachments[idx]))
      try {
        const isImage = /^(jpg|jpeg|png|bmp|gif)$/i.test(fileType)
        const payload = {
          sessionId: this.currentSessionId,
          fileName: uploadRes.fileName,
          originalFileName: uploadRes.originalFilename || file.name,
          fileType,
          fileSize: file.size
        }
        // 对话/工作模式对图片请求服务端按模型能力决定是否跳过 OCR
        if (isImage) {
          payload.skipOcr = true
        }
        if (this.isPublicPage && this.currentUserKey) {
          payload.username = this.currentUserKey
        }
        const createRes = await this.currentChatApi.createAttachment(payload)
        if (createRes.code === 200) {
          const attachment = createRes.data
          const ps = attachment.parseStatus
          this.$set(this.attachments, idx, {
            id: attachment.attachmentId,
            attachmentId: attachment.attachmentId,
            fileName: attachment.fileName,
            fileType: attachment.fileType,
            fileSize: attachment.fileSize,
            parseStatus: ps,
            parseError: attachment.parseError,
            contentText: attachment.contentText,
            parseProgress: attachment.parseProgress,
            status: (ps === 'success' || ps === 'skipped')
              ? 'success'
              : (ps === 'failed' ? 'failed' : 'parsing'),
            uploadProgress: 100
          })
          if (ps === 'pending' || ps === 'processing') {
            this.pollAttachmentStatus(attachment.attachmentId)
          }
        } else {
          this.markAttachmentFailed(tempId, createRes.msg)
        }
      } catch (e) {
        console.error('创建附件记录失败', e)
        this.markAttachmentFailed(tempId, (e && (e.message || e.msg)) || '创建附件记录失败')
      }
    },
    pollAttachmentStatus (attachmentId) {
      if (!this._attachmentPollStops) this._attachmentPollStops = {}
      if (this._attachmentPollStops[attachmentId]) {
        this._attachmentPollStops[attachmentId]()
      }
      this._attachmentPollStops[attachmentId] = startAttachmentParsePoll({
        attachmentId,
        getAttachment: (id) => this.currentChatApi.getAttachment(id),
        onUpdate: (mapped) => {
          const index = this.attachments.findIndex(a => (a.id === attachmentId || a.attachmentId === attachmentId))
          if (index >= 0) this.$set(this.attachments, index, mapped)
        },
        onFailed: (mapped) => {
          this.$message.error((mapped && mapped.parseError) || '附件解析失败')
        },
        onTimeout: () => {
          this.$message.warning('附件解析超时，请稍后重试')
        }
      })
    },
    async removeAttachment (attachmentId) {
      const att = this.attachments.find(a => (a.id === attachmentId || a.attachmentId === attachmentId || a.tempId === attachmentId))
      if (!att) return
      const pollKey = att.attachmentId || att.id
      if (pollKey && this._attachmentPollStops && this._attachmentPollStops[pollKey]) {
        this._attachmentPollStops[pollKey]()
        delete this._attachmentPollStops[pollKey]
      }
      // 临时项（未上传完成）仅从列表移除，不调用后端
      if (att.tempId && !att.attachmentId) {
        this.attachments = this.attachments.filter(a => a.tempId !== attachmentId)
        return
      }
      try {
        await this.currentChatApi.deleteAttachment(attachmentId)
        this.attachments = this.attachments.filter(a => (a.id !== attachmentId && a.attachmentId !== attachmentId))
      } catch (e) {
        console.error('删除附件失败', e)
        this.$message.error('删除附件失败')
      }
    },
    previewFile (attachment) {
      const filePath = attachment.filePath
      if (!filePath) {
        this.$message.warning('文件路径不存在')
        return
      }
      
      const fileType = attachment.fileType || ''
      if (fileType === 'pdf' || fileType.match(/jpg|jpeg|png|bmp|gif/i)) {
        let url = ''
        if (filePath.startsWith('/')) {
          url = process.env.VUE_APP_BASE_API + filePath
        } else if (!filePath.startsWith('http')) {
          url = process.env.VUE_APP_BASE_API + '/' + filePath
        } else {
          url = filePath
        }
        window.open(url, '_blank')
      }
    },
    getFileIcon (fileType) {
      const iconMap = {
        pdf: 'el-icon-document',
        doc: 'el-icon-document',
        docx: 'el-icon-document',
        ppt: 'el-icon-picture',
        pptx: 'el-icon-picture',
        xls: 'el-icon-document',
        xlsx: 'el-icon-document',
        jpg: 'el-icon-picture',
        jpeg: 'el-icon-picture',
        png: 'el-icon-picture',
        bmp: 'el-icon-picture',
        gif: 'el-icon-picture'
      }
      return iconMap[fileType] || 'el-icon-document'
    },
    getFileTypeLabel (fileType) {
      const labelMap = {
        pdf: 'PDF',
        doc: 'Word',
        docx: 'Word',
        ppt: 'PPT',
        pptx: 'PPT',
        xls: 'Excel',
        xlsx: 'Excel',
        jpg: '图片',
        jpeg: '图片',
        png: '图片',
        bmp: '图片',
        gif: '图片'
      }
      return labelMap[fileType] || (fileType ? fileType.toUpperCase() : '文件')
    },
    formatFileSize (bytes) {
      if (!bytes) return '0 B'
      if (bytes < 1024) return bytes + ' B'
      if (bytes < 1024 * 1024) return (bytes / 1024).toFixed(1) + ' KB'
      return (bytes / (1024 * 1024)).toFixed(1) + ' MB'
    },
    getParseStatusText (status) {
      const statusMap = {
        pending: '等待解析',
        processing: '识别中',
        success: '解析完成',
        failed: '上传失败'
      }
      return statusMap[status] || status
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
      const content = this.parseThinkBlocks(this.getDisplayContent(msg)).mainContent || this.getDisplayContent(msg)
      if (!content || !content.trim()) {
        this.$message.warning('无内容可导出')
        return
      }
      const loading = this.$loading({ text: '正在导出 Word...', background: 'rgba(0,0,0,0.6)' })
      try {
        let diagramImages = []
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
        const references = this.getDisplayReferences(msg, index)
        const blob = await markdownToDocxBlob(content, diagramImages, references)
        const ts = new Date().toISOString().replace(/[:.]/g, '-').slice(0, 19)
        const filename = `AI回复-${ts}.docx`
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
    },
    async deleteMessage (msg) {
      if (!msg || !msg.id || typeof msg.id !== 'number') return
      try {
        await this.currentChatApi.deleteMessage(msg.id)
        await this.loadMessages(this.currentSessionId)
      } catch (e) {
        console.error(e)
      }
    },
    async regenerateMessage (msg, options) {
      if (!msg || !msg.id || this.isCurrentSessionStreaming) return
      if (msg.regenerating) return // 防止重复点击导致多次请求
      const useWebSearchThisTime = options && options.enableWebSearchOverride === true
      const effectiveWebSearch = (useWebSearchThisTime || this.enableWebSearch) && !this.webSearchDisabled
      const messageId = typeof msg.id === 'number' ? msg.id : Number(msg.id)
      if (isNaN(messageId) || !this.currentSessionId) {
        this.$message.error('无法重新生成')
        return
      }
      // 试运营：上条 AI 回复无反馈时，先弹框打分（多版本时仍对最新版本 versionOrder 0 反馈）
      if (this.requiresFeedbackBeforeSend && this.lastAssistantMessageNeedsFeedback) {
        const last = this.lastAssistantMessageNeedsFeedback
        this.scoreDialogTargetMsg = last
        this.scoreDialogVersionOrderOverride = 0
        this.scoreDialogFromRegenerateIntent = true
        this.scoreDialogRegenerateTargetMsg = msg // 记住用户点击重新生成的目标，提交后执行
        this.scoreDialogVisible = true
        this.$message.warning('请先对以上回复进行评分后再继续')
        return
      }

      this.$set(msg, 'regenerating', true)

      try {
        const displayContent = this.getDisplayContent(msg)
        const displayRefs = this.getDisplayReferences(msg, this.messages.indexOf(msg))
        const versions = msg.versions || []
        // 将当前回答存入历史版本，新建空版本用于接收流式内容；每个版本保留是否联网
        if (displayContent) {
          const currentUsedWebSearch = !!(msg.usedWebSearch || msg.used_web_search)
          const newVersions = [...versions, { content: displayContent, references: [...(displayRefs || [])], liked: false, disliked: false, usedWebSearch: currentUsedWebSearch }]
          this.$set(msg, 'versions', newVersions)
          this.$set(msg, 'currentVersionIndex', newVersions.length)
        }
        this.$set(msg, 'content', '')
        this.$set(msg, 'references', [])
        // 新一轮思考/回答计时，避免沿用上一版导致思考区默认折叠或耗时错乱
        this.$set(msg, 'thinkStartTime', null)
        this.$set(msg, 'thinkDuration', null)
        this.$set(msg, 'answerStartTime', null)
        this.$set(msg, 'answerDuration', null)
        this.$set(msg, 'streamStartTime', Date.now())
        this.$set(msg, 'streamDisconnected', false)
        this.$set(msg, 'streamDisconnectedAt', null)
        const thinkKey = msg.id || msg.msgId || 'msg-' + this.messages.indexOf(msg)
        this.$set(this.expandedThink, thinkKey, false)
        this.streamStageStartTime = Date.now()
        this.streamingSessionIds.push(this.currentSessionId)
        this.currentAiMessageIndex = this.messages.indexOf(msg)

        const sid = this.currentSessionId
        const regenCtrl = new AbortController()
        this.$set(this.streamingControllers, sid, regenCtrl)
        this.currentStreamController = regenCtrl
        const signal = regenCtrl.signal

        const base = this.regenerateStreamUrl
        const url = `${base}/message/${messageId}/regenerate`
        const token = getToken()
        const headers = { 'Content-Type': 'application/json' }
        if (token) headers['Authorization'] = 'Bearer ' + token

        const reqBody = {
          sessionId: this.currentSessionId,
          enableWebSearch: effectiveWebSearch,
          enableKnowledge: !!this.enableKnowledge,
          selectedKnowledgeIds: this._kbIdsForRequest()
        }

        const res = await fetch(url, {
          method: 'POST',
          headers,
          body: JSON.stringify(reqBody),
          signal
        })
        if (!res.ok) throw new Error('请求失败')
        const reader = res.body.getReader()
        const decoder = new TextDecoder()
        let buffer = ''
        let currentEvent = 'chunk'
        let streamComplete = false
        // 与首次回答一致：使用缓冲 + 50ms 节流，避免每字更新导致掉帧卡顿
        this._clearStreamChunkBuffers()
        while (true) {
          const { done, value } = await reader.read()
          if (done) break
          buffer += decoder.decode(value, { stream: true })
          const parts = buffer.split('\n\n')
          buffer = parts.pop() || ''
          for (const blk of parts) {
            const lines = blk.split('\n')
            for (const line of lines) {
              if (line.startsWith('event:')) currentEvent = line.substring(6).trim().toLowerCase()
              else if (line.startsWith('data:')) {
                const dataStr = line.substring(5).trim()
                if (currentEvent === 'stage') {
                  try {
                    const data = dataStr ? JSON.parse(dataStr) : {}
                    await this.handleSSEEvent('stage', data, null, this.currentSessionId)
                  } catch (e) {}
                  continue
                }
                if (currentEvent === 'think') {
                  try {
                    const data = dataStr ? JSON.parse(dataStr) : {}
                    const piece = extractSseChunkContent(data)
                    if (piece) this.applyThinkStreamDelta(msg, piece)
                  } catch (e) {}
                  continue
                }
                if (currentEvent === 'references') {
                  if (this.streamFlushTimer != null) {
                    clearTimeout(this.streamFlushTimer)
                    this.streamFlushTimer = null
                  }
                  this.flushPendingThinkStream(msg)
                  this.flushStreamChunk(msg)
                  try {
                    const data = JSON.parse(dataStr)
                    if (data && data.references && Array.isArray(data.references)) {
                      const mapRef = (refs) => (refs && refs.length) ? refs.map(r => this._normalizeReference(r)).filter(Boolean) : []
                      this.$set(msg, 'references', mapRef(data.references))
                    }
                    if (data && (data.sentenceRefs || data.sentence_refs) && Array.isArray(data.sentenceRefs || data.sentence_refs)) {
                      this.$set(msg, 'sentenceRefs', this._normalizeSentenceRefs(data.sentenceRefs || data.sentence_refs))
                    }
                  } catch (e) {}
                  streamComplete = true
                  break
                }
                if (currentEvent === 'attachment_summary') {
                  try {
                    const data = JSON.parse(dataStr)
                    if (data && typeof data === 'object') {
                      const files = Array.isArray(data.files) ? data.files.map(f => ({
                        name: f.name || '未知文件',
                        originalChars: Number(f.originalChars) || 0,
                        effectiveChars: Number(f.effectiveChars) || 0,
                        snipped: !!f.snipped
                      })) : []
                      this.$set(msg, 'attachmentSummary', {
                        count: Number(data.count) || 0,
                        originalTotalChars: Number(data.originalTotalChars) || 0,
                        effectiveTotalChars: Number(data.effectiveTotalChars) || 0,
                        promptChars: Number(data.promptChars) || 0,
                        snipped: !!data.snipped,
                        truncated: !!data.truncated,
                        files
                      })
                      this.applyAttachmentSummaryToUserMsg(msg, { files })
                    }
                  } catch (e) {}
                }
                if (currentEvent === 'context_usage') {
                  try {
                    const data = JSON.parse(dataStr)
                    if (data && typeof data === 'object') {
                      this.$set(msg, 'contextUsage', {
                        usedChars: Number(data.usedChars) || 0,
                        maxChars: Number(data.maxChars) || 0,
                        usedTokens: Number(data.usedTokens) || 0,
                        percent: Number(data.percent) || 0
                      })
                      this.hasFreshUsageThisLoad = true
                    }
                  } catch (e) {}
                }
                if (currentEvent === 'complete') {
                  if (this.streamFlushTimer != null) {
                    clearTimeout(this.streamFlushTimer)
                    this.streamFlushTimer = null
                  }
                  this.flushPendingThinkStream(msg)
                  this.flushStreamChunk(msg)
                  try {
                    const data = JSON.parse(dataStr)
                    if (data && data.references && Array.isArray(data.references)) {
                      const mapRef = (refs) => (refs && refs.length) ? refs.map(r => this._normalizeReference(r)).filter(Boolean) : []
                      this.$set(msg, 'references', mapRef(data.references))
                    }
                    if (data && (data.sentenceRefs || data.sentence_refs) && Array.isArray(data.sentenceRefs || data.sentence_refs)) {
                      this.$set(msg, 'sentenceRefs', this._normalizeSentenceRefs(data.sentenceRefs || data.sentence_refs))
                    }
                  } catch (e) {}
                  streamComplete = true
                  break
                }
                if (currentEvent === 'chunk') {
                  try {
                    const data = JSON.parse(dataStr)
                    const innerType = data && data.eventType ? String(data.eventType).toLowerCase() : ''
                    if (innerType === 'think') {
                      const piece = extractSseChunkContent(data)
                      if (piece) this.applyThinkStreamDelta(msg, piece)
                      continue
                    }
                    if (innerType === 'stage') {
                      await this.handleSSEEvent('stage', data, null, this.currentSessionId)
                      continue
                    }
                    if (innerType === 'references' && data.references && Array.isArray(data.references)) {
                      if (this.streamFlushTimer != null) {
                        clearTimeout(this.streamFlushTimer)
                        this.streamFlushTimer = null
                      }
                      this.flushPendingThinkStream(msg)
                      this.flushStreamChunk(msg)
                      const mapRef = (refs) => (refs && refs.length) ? refs.map(r => this._normalizeReference(r)).filter(Boolean) : []
                      this.$set(msg, 'references', mapRef(data.references))
                      if (data.sentenceRefs || data.sentence_refs) {
                        this.$set(msg, 'sentenceRefs', this._normalizeSentenceRefs(data.sentenceRefs || data.sentence_refs))
                      }
                      streamComplete = true
                      break
                    }
                    if (innerType === 'complete') {
                      if (this.streamFlushTimer != null) {
                        clearTimeout(this.streamFlushTimer)
                        this.streamFlushTimer = null
                      }
                      this.flushPendingThinkStream(msg)
                      this.flushStreamChunk(msg)
                      streamComplete = true
                      break
                    }
                    const content = extractSseChunkContent(data)
                    if (content) {
                      this.flushPendingThinkStream(msg)
                      this.streamChunkBuffer += content
                      this.scheduleStreamFlush(msg, null)
                    }
                  } catch (e) {}
                }
              }
            }
            currentEvent = 'chunk'
            if (streamComplete) break
          }
          if (streamComplete) break
        }
        await this.loadMessages(this.currentSessionId)
        if (effectiveWebSearch && !this.isPublicPage) {
          getWebSearchQuota().then(r => {
            if (r && r.code === 200 && r.data) {
              const d = r.data
              this.webSearchQuota = { ...d, canUse: d.canUse ?? d.enabled, reason: d.reason ?? d.message }
            }
          }).catch(() => {})
        }
      } catch (e) {
        if (e.name !== 'AbortError') {
          console.error(e)
          this.$message.error('重新生成失败')
        }
        await this.loadMessages(this.currentSessionId)
        if (effectiveWebSearch && !this.isPublicPage) {
          getWebSearchQuota().then(r => {
            if (r && r.code === 200 && r.data) {
              const d = r.data
              this.webSearchQuota = { ...d, canUse: d.canUse ?? d.enabled, reason: d.reason ?? d.message }
            }
          }).catch(() => {})
        }
      } finally {
        this.flushPendingThinkStream(msg)
        this.flushStreamChunk(msg)
        this._clearStreamChunkBuffers()
        this.$set(msg, 'regenerating', false)
        this._endStreamForSession(this.currentSessionId)
        this.streamingSessionIds = this.streamingSessionIds.filter(id => id !== this.currentSessionId)
        this.currentAiMessageIndex = -1
      }
    },
    isLastAssistantMessage (index) {
      for (let i = index + 1; i < this.messages.length; i++) {
        if (this.messages[i].role === 'assistant') return false
      }
      return true
    },
    getDisplayContent (msg) {
      if (!msg) return ''
      const versions = msg.versions || []
      const idx = msg.currentVersionIndex ?? (versions.length > 0 ? versions.length : 0)
      if (versions.length > 0 && idx < versions.length) {
        const vc = versions[idx].content
        if (vc != null && String(vc).trim() !== '') return vc
        // 历史版本槽位为空时回退主内容，避免试运营赞/踩与自动反馈面板因 v-if 依赖而整段不渲染
        return msg.content || ''
      }
      return msg.content || ''
    },
    /** 是否走技能模型渲染链：技能分支回复（sourceChannel==='skill'）或正文含 artifacts marker。
     *  仅此类消息需 stripSkillAssistantLeakMarkup + finalizeGfmMarkdown 清洗并提取文件产物；
     *  普通 RAG / flow 分支不受影响（flow 上游是标准 OpenAI，不带 SimpleClaw 泄漏标记也不带 artifacts）。 */
    isSkillSourceMessage (msg) {
      if (!msg || msg.role !== 'assistant') return false
      if (msg.sourceChannel === 'skill') return true
      const c = msg.content || ''
      return typeof c === 'string' && c.indexOf('<<<skill-chat-artifacts>>>') !== -1
    },
    /** 技能分支：返回清洗后的正文（剥离泄漏标记 + GFM 定稿），供 MarkdownPreview 渲染。
     *  流式期间 marker 可能未完整，parseSkillChatAssistantMessageContent 会把未闭合的 marker 段保留在 content 里——
     *  技能模型为整体一次性回放（非逐字），流式期极短，可接受。 */
    getSkillDisplayContent (msg) {
      const raw = this.getDisplayContent(msg) || ''
      if (!raw) return ''
      const parsed = parseSkillChatAssistantMessageContent(raw)
      return finalizeGfmMarkdown(stripSkillAssistantLeakMarkup(parsed.content), { llmLayoutFix: true })
    },
    /** 技能分支：返回文件产物（artifacts）数组，供 ChatAttachmentPreview 展示。
     *  缓存到 msg._skillArtifactsCache（按 content 引用），避免模板每次重渲染都 parse。 */
    getSkillArtifacts (msg) {
      if (!this.isSkillSourceMessage(msg)) return []
      const raw = msg.content || ''
      const cacheKey = raw
      if (msg._skillArtifactsCacheKey === cacheKey && Array.isArray(msg._skillArtifactsCache)) {
        return msg._skillArtifactsCache
      }
      const parsed = parseSkillChatAssistantMessageContent(raw)
      const list = (parsed.attachments && parsed.attachments.length) ? parsed.attachments : []
      this.$set(msg, '_skillArtifactsCacheKey', cacheKey)
      this.$set(msg, '_skillArtifactsCache', list)
      return list
    },
    /** 技能文件产物 href 解析（/profile/... → 完整 URL），传给 ChatAttachmentPreview 的 link-resolver */
    resolveSkillFileHref (pathOrUrl) {
      return resolveSkillWorkspaceFileHref(pathOrUrl)
    },
    /** 流式条是否已有可展示文本（用于隐藏 typing，避免与正文区域叠在观感上「一直 loading」） */
    hasAssistantStreamText (msg) {
      const s = (msg && (this.getDisplayContent(msg) || '')) + ''
      return s.trim().length > 0
    },
    /** 去掉正文末尾「参考来源」Markdown 块，避免与下方参考来源卡片重复，并减少流式结束瞬间高度跳动 */
    stripReferencesMarkdownSection (md) {
      if (!md || typeof md !== 'string') return md
      let out = removeRefListFromMarkdown(md)
      out = stripBrokenReference(out)
      const lines = out.split(/\r?\n/)
      for (let i = 0; i < lines.length; i++) {
        const t = lines[i].trim()
        if (/^#{1,6}\s*参考文献\s*$/.test(t) || /^#{1,6}\s*参考来源\s*$/.test(t) || /^#{1,6}\s*References\s*$/i.test(t)) {
          return lines.slice(0, i).join('\n').trimEnd()
        }
      }
      const boldIdx = out.search(/\n\*\*参考文献\*\*\s*\n/)
      if (boldIdx >= 0) return out.slice(0, boldIdx).trimEnd()
      return out.replace(/\n{3,}/g, '\n\n').trimEnd()
    },
    /** 流式时历史消息用缓存，避免父组件重渲染导致 MarkdownPreview 闪烁 */
    getStableContent (msg, index) {
      const isStreaming = this.isCurrentSessionStreaming && index === this.currentAiMessageIndex
      // 技能分支：复刻伙伴页渲染链（stripSkillAssistantLeakMarkup + finalizeGfmMarkdown），
      // 不走 think 块拆分 / 参考列表剥离（技能模型回复无参考来源卡片，think 标签由技能模型侧自管）。
      if (this.isSkillSourceMessage(msg)) {
        const skillContent = this.getSkillDisplayContent(msg)
        if (isStreaming) return skillContent
        const key = `${this.currentSessionId}-${msg.id || index}-${msg.currentVersionIndex ?? 0}-skill`
        if (this._stableContentCache[key] === skillContent) return this._stableContentCache[key]
        this._stableContentCache[key] = skillContent
        return skillContent
      }
      let content = this.getAssistantAnswerContent(msg, index)
      // 正文始终剥离文末参考列表（由下方 ref-cards 展示）；在 Markdown 源文本阶段剥离，避免 HTML 阶段误匹配标题内嵌序号
      if (msg && msg.role === 'assistant') {
        content = this.stripReferencesMarkdownSection(content || '')
      }
      if (isStreaming) return content
      const key = `${this.currentSessionId}-${msg.id || index}-${msg.currentVersionIndex ?? 0}`
      if (this._stableContentCache[key] === content) return this._stableContentCache[key]
      this._stableContentCache[key] = content
      return content
    },
    /** 同上，references 稳定引用，返回同一数组引用避免子组件 watch 触发 */
    getStableReferences (msg, index) {
      const isStreaming = this.isCurrentSessionStreaming && index === this.currentAiMessageIndex
      // 流式整段不向 MarkdownPreview 传 refs：下方 ref-cards 已展示来源；内联 replaceReferencesInHtml 会触发 Vditor 全量重绘，与尾段剥离叠加易「先渲染再没」
      if (isStreaming) return MARKDOWN_PREVIEW_EMPTY_REFS
      const refs = this.getDisplayReferences(msg, index)
      const key = `${this.currentSessionId}-${msg.id || index}-${msg.currentVersionIndex ?? 0}`
      const refStr = JSON.stringify(refs)
      const cached = this._stableRefsCache[key]
      if (cached && cached.str === refStr) return cached.arr
      this._stableRefsCache[key] = { str: refStr, arr: refs }
      return refs
    },
    /** 获取当前展示版本的句级溯源（优先版本，其次主消息，历史版本不兜底） */
    getSentenceRefs (msg, index) {
      if (!msg) return []
      const versions = msg.versions || []
      const idx = msg.currentVersionIndex ?? (versions.length > 0 ? versions.length : 0)
      let refs = (versions.length > 0 && idx < versions.length) ? (versions[idx].sentenceRefs || []) : (msg.sentenceRefs || [])
      // 仅当查看最新版本且主消息无 sentenceRefs 时，用最后历史版本兜底
      if (refs.length === 0 && idx >= versions.length && versions.length > 0) {
        const lastVer = versions[versions.length - 1]
        if (lastVer && lastVer.sentenceRefs && lastVer.sentenceRefs.length) {
          refs = [...lastVer.sentenceRefs]
        }
      }
      return refs
    },
    /**
     * 按句级溯源把正文切段，返回 [{ text, citations }]。
     *
     * 关键约束：只在「块边界」切分（无序列表项行末 / 空行处），绝不按字符偏移直接切。
     * 原因是每个片段会被独立的 MarkdownPreview 渲染，一旦切在词或段落中间就会强制换行、
     * 丢掉列表符号，表现为截图里的「单字一行 + 大空白」。
     *
     * 定位顺序：sentenceText 精确匹配 → 去空白归一化匹配 → 后端 offset（需通过校验）。
     * 都对不上的引用直接丢弃：少一张卡片好过把卡片钉在词中间。
     * 无句级溯源 / 流式中 / 无有效引用时返回 null（回退整段渲染）。
     */
    getSentenceCiteSegments (msg, index) {
      if (!msg) return null
      const isStreaming = this.isCurrentSessionStreaming && index === this.currentAiMessageIndex
      if (isStreaming) return null
      const refs = this.getSentenceRefs(msg, index)
      const content = this.getStableContent(msg, index)
      if (!refs || !refs.length || !content) return null

      const ver = msg.currentVersionIndex != null ? msg.currentVersionIndex : 0
      const cacheKey = `${this.currentSessionId}-${msg.id || index}-${ver}-${content.length}-${refs.length}`
      if (!this._sentenceSegCache) this._sentenceSegCache = {}
      if (this._sentenceSegCache[cacheKey] !== undefined) return this._sentenceSegCache[cacheKey]

      // 若为流式刚结束、尚未重载的临时正文，可能残留原始 [N]/【N】 标注；先剔除再切段，避免原文残留
      const segContent = content.replace(/\[\d+\]|【\d+】/g, '')
      if (!segContent) return null

      // 1) 先把每条引用在正文中定位到「句末字符」位置
      const resolved = []
      let searchFrom = 0
      for (const r of refs) {
        const citations = (r.citations || []).filter(Boolean)
        if (!citations.length) continue
        let end = -1
        if (r.sentenceText) {
          end = this._findSentenceEnd(segContent, r.sentenceText, searchFrom)
        }
        // 正文里找不到同一句时才用后端 offset 兜底，且必须通过可信度校验：
        // 后端目前按「含 thinking 的完整 content」计算偏移，直接使用会把卡片钉到词中间
        if (end < 0 && Number.isFinite(r.startOffset) && Number.isFinite(r.endOffset)) {
          const s = Math.max(0, Number(r.startOffset))
          const e = Math.min(Number(r.endOffset), segContent.length - 1)
          if (e >= s && e - s <= 500) {
            const slice = segContent.slice(s, e + 1)
            if (/[。！？；.!?;）)\]】”’\n]$/.test(slice) &&
              (!r.sentenceText || this._similarSentence(slice, r.sentenceText))) {
              end = e
            }
          }
        }
        if (end < 0) {
          if (process.env.NODE_ENV !== 'production') {
            console.warn('[sentenceCite] 正文中找不到溯源句子，已跳过该卡片：', r.sentenceText)
          }
          continue
        }
        // 代码块内不插卡片，避免切坏围栏
        if (this._isInsideFence(segContent, end)) continue
        resolved.push({ end, citations })
        if (end + 1 > searchFrom) searchFrom = end + 1
      }
      if (!resolved.length) {
        this._cacheSentenceSeg(cacheKey, null)
        return null
      }

      // 2) 把每条引用吸附到其后第一个安全切分点，同一块的引用合并
      resolved.sort((a, b) => a.end - b.end)
      const groups = []
      for (const r of resolved) {
        const split = this._findSafeSentenceSplit(segContent, r.end)
        const last = groups[groups.length - 1]
        if (last && split <= last.split) {
          this._pushSentenceCitations(last.citations, r.citations)
        } else {
          const list = []
          this._pushSentenceCitations(list, r.citations)
          groups.push({ split, citations: list })
        }
      }

      // 3) 按安全切分点切片
      const segments = []
      let cursor = 0
      for (const g of groups) {
        if (g.split <= cursor) {
          if (segments.length) this._pushSentenceCitations(segments[segments.length - 1].citations, g.citations)
          continue
        }
        segments.push({ text: segContent.slice(cursor, g.split), citations: g.citations })
        cursor = g.split
      }
      if (cursor < segContent.length) {
        segments.push({ text: segContent.slice(cursor), citations: [] })
      }
      // 纯空白片段会让 Vditor 渲染出空段落（视觉上的大空隙），直接去掉
      const cleaned = segments.filter(s => s.text.trim() || s.citations.length)
      const result = cleaned.length ? cleaned : null
      this._cacheSentenceSeg(cacheKey, result)
      return result
    },
    /** 句级切段结果缓存：模板里 v-if / v-for 会各取一次，避免重复定位 */
    _cacheSentenceSeg (key, value) {
      if (Object.keys(this._sentenceSegCache).length > 100) this._sentenceSegCache = {}
      this._sentenceSegCache[key] = value
    },
    /**
     * 在正文中定位句子结尾字符位置：
     * 先精确匹配；失败再做「去空白」归一化匹配（兼容换行/缩进/空格差异）。
     * 返回 sentenceText 最后一个字符在正文中的下标，找不到返回 -1。
     */
    _findSentenceEnd (content, sentence, from) {
      const exact = content.indexOf(sentence, from)
      if (exact >= 0) return exact + sentence.length - 1

      const normSentence = String(sentence || '').replace(/\s+/g, '')
      if (!normSentence) return -1
      if (!this._sentenceNormIndex || this._sentenceNormIndex.content !== content) {
        const chars = []
        const map = []
        for (let i = 0; i < content.length; i++) {
          if (/\s/.test(content[i])) continue
          chars.push(content[i])
          map.push(i)
        }
        this._sentenceNormIndex = { content, norm: chars.join(''), map }
      }
      const idx = this._sentenceNormIndex
      // map 单调递增：二分找到 from 对应的归一化起点
      let lo = 0
      let hi = idx.map.length - 1
      let start = idx.map.length
      while (lo <= hi) {
        const mid = (lo + hi) >> 1
        if (idx.map[mid] >= from) {
          start = mid
          hi = mid - 1
        } else {
          lo = mid + 1
        }
      }
      const found = idx.norm.indexOf(normSentence, start)
      if (found < 0) return -1
      return idx.map[found + normSentence.length - 1]
    },
    /** 两段文本去空白后是否高度相似（用于校验 offset 兜底切出来的内容） */
    _similarSentence (a, b) {
      const na = String(a || '').replace(/\s+/g, '')
      const nb = String(b || '').replace(/\s+/g, '')
      if (!na || !nb) return false
      if (na === nb || na.indexOf(nb) >= 0 || nb.indexOf(na) >= 0) return true
      const n = Math.min(na.length, nb.length)
      if (n < 6) return false
      let pre = 0
      while (pre < n && na[pre] === nb[pre]) pre++
      if (pre >= 6) return true
      let suf = 0
      while (suf < n && na[na.length - 1 - suf] === nb[nb.length - 1 - suf]) suf++
      return suf >= 6
    },
    /** 句末位置是否落在围栏代码块内 */
    _isInsideFence (text, pos) {
      const fences = text.slice(0, pos).match(/^[ \t]*```/gm)
      return !!(fences && fences.length % 2 === 1)
    },
    /**
     * 找到句末之后最近的安全切分点（返回切片终点，不含该下标）。
     * 依次考虑：无序列表项行末 → 空行块边界。保证切片落在完整块边界上。
     */
    _findSafeSentenceSplit (content, pos) {
      const len = content.length
      if (pos >= len - 1) return len
      const lineEnd = content.indexOf('\n', pos)
      if (lineEnd < 0) return len
      const lineStart = content.lastIndexOf('\n', pos) + 1
      const line = content.slice(lineStart, lineEnd)
      const nextStart = lineEnd + 1
      const nextEnd = content.indexOf('\n', nextStart)
      const nextLine = content.slice(nextStart, nextEnd < 0 ? len : nextEnd)
      // 顶层无序列表项且下一行仍是列表项：行末切开后 Vditor 会渲染成两段 ul，
      // 项目符号与缩进保持一致；有序列表拆开会重新编号，故不在此切
      const isTopItem = /^[-*+](\s+|$)/.test(line)
      const nextIsItem = /^[-*+](\s+|$)/.test(nextLine) || /^\d+[.)]\s+/.test(nextLine)
      if (isTopItem && nextIsItem) return lineEnd + 1
      // 其余情况切到下一个空行之后；若空行后的非空行是缩进行（嵌套列表/续行），
      // 单独成段会丢失父级上下文，跳过该位置继续找
      const blankRe = /\n[ \t]*\r?\n/g
      blankRe.lastIndex = pos
      let m
      while ((m = blankRe.exec(content))) {
        const split = m.index + m[0].length
        if (!this._nextNonEmptyLineIndented(content, split)) return split
      }
      return len
    },
    /** 从 index 起第一个非空行是否以缩进开头 */
    _nextNonEmptyLineIndented (content, index) {
      const re = /[^\s]/g
      re.lastIndex = index
      const m = re.exec(content)
      if (!m) return false
      const lineStart = content.lastIndexOf('\n', m.index) + 1
      return /^[ \t]/.test(content.slice(lineStart, lineStart + 1))
    },
    /** 合并同一块上的引用，按文档 + 页码 + 原文前缀去重 */
    _pushSentenceCitations (target, cites) {
      const keyOf = (c) => `${c.documentId || ''}|${c.pageNumber || 0}|${String(c.quote || '').slice(0, 40)}`
      for (const c of cites || []) {
        if (!c) continue
        const key = keyOf(c)
        if (!target.some(x => keyOf(x) === key)) target.push(c)
      }
    },
    /** 点击句内溯源的「原文」块：跳转到源文档（复用 openReferenceDoc 的文档定位逻辑） */
    openSentenceCiteDoc (cite, msg, index) {
      if (!cite) return
      this.openReferenceDoc({
        docId: cite.documentId,
        docTitle: cite.documentName,
        pageNumber: cite.pageNumber,
        quote: cite.quote
      }, msg, index)
    },
    /**
     * 清洗原文里的文档解析残留标记，再交给 marked 排版。
     * 解析器常把标题输出成 `### [5.1]() 系统性能指标() [](6())` 这种带空链接的格式，
     * 直接展示可读性差：空锚点删除、空链接退化为纯文本、标题里的空括号去掉。
     */
    _cleanSentenceQuoteMarkdown (raw, docName) {
      let text = String(raw || '').replace(/\r\n?/g, '\n')
      // 空锚点（如 [](6())）：没有可见内容，直接删除
      text = text.replace(/\[\s*\]\((?:[^()]|\([^()]*\))*\)/g, '')
      // 空链接（如 [5.1]()）：保留文字，去掉链接语法
      text = text.replace(/\[([^\]]+)\]\(\s*\)/g, '$1')
      // 标题行里解析器插入在中文后的空括号，如「系统性能指标()」
      text = text.replace(/^[ \t]{0,3}#{1,6}[ \t].*$/gm, (line) => line
        .replace(/([一-龥])\(\s*\)/g, '$1')
        .replace(/[ \t]+$/, ''))
      // 解析器附带的「标题：文档名」与卡片头部展示的文档名重复，移除
      const title = String(docName || '').trim()
      if (title) {
        const escaped = title.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
        text = text.replace(new RegExp('^[ \\t]*标题[:：][ \\t]*' + escaped + '[ \\t]*$', 'gim'), '')
      }
      return text.replace(/\n{3,}/g, '\n\n').trim()
    },
    /** 原文来自知识库文档，渲染前去掉可执行 HTML，避免文档里的脚本进入对话页 */
    _sanitizeQuoteHtml (html) {
      return String(html || '')
        // 危险标签连同内容一起删除
        .replace(/<(script|style|iframe|object|embed|form)\b[\s\S]*?<\/\1\s*>/gi, '')
        // 残留的危险标签（自闭合或未闭合）
        .replace(/<\/?(script|style|iframe|object|embed|form|link|meta)\b[^>]*>/gi, '')
        // 内联事件处理器
        .replace(/\son[a-z]+\s*=\s*("[^"]*"|'[^']*'|[^\s>]+)/gi, '')
        // javascript:/data:text/html 协议
        .replace(/(href|src)\s*=\s*("[^"]*"|'[^']*')/gi, (m, attr, val) => {
          return /^\s*["']\s*(javascript|data:text\/html)/i.test(val) ? `${attr}="#"` : m
        })
    },
    /** 句内溯源原文的 Markdown HTML（按原文内容缓存，避免重渲染时反复解析） */
    renderSentenceQuoteHtml (cite) {
      if (!cite || !cite.quote) return ''
      const raw = String(cite.quote)
      if (!this._sentenceQuoteHtmlCache) this._sentenceQuoteHtmlCache = new Map()
      const key = (cite.documentName || '') + '\u0001' + raw
      const cached = this._sentenceQuoteHtmlCache.get(key)
      if (cached != null) return cached
      let html = ''
      try {
        html = this._sanitizeQuoteHtml(marked(this._cleanSentenceQuoteMarkdown(raw, cite.documentName)))
      } catch (e) {
        console.error('原文 Markdown 渲染失败', e)
        html = '<p>' + this.escapeHtml(raw) + '</p>'
      }
      // 简单上限，避免会话内引用过多时缓存无限增长
      if (this._sentenceQuoteHtmlCache.size > 200) this._sentenceQuoteHtmlCache.clear()
      this._sentenceQuoteHtmlCache.set(key, html)
      return html
    },
    /** 句内溯源「原文」块的展开态 key */
    _sentenceCiteKey (msg, index, si, ci) {
      return `${msg.id || index}-${(msg.currentVersionIndex != null ? msg.currentVersionIndex : 0)}-${si}-${ci}`
    },
    /** 是否展开句内溯源的原文内容 */
    isSentenceCiteOpen (msg, index, si, ci) {
      return !!this.expandedSentenceCite[this._sentenceCiteKey(msg, index, si, ci)]
    },
    /** 切换句内溯源原文块的展开/收起 */
    toggleSentenceCite (msg, index, si, ci) {
      const key = this._sentenceCiteKey(msg, index, si, ci)
      this.$set(this.expandedSentenceCite, key, !this.expandedSentenceCite[key])
    },
    /** 复制用内容：助手消息排除思考块，仅复制主回答 */
    getCopyContent (msg) {
      if (!msg) return ''
      const content = this.getDisplayContent(msg)
      if (!content) return ''
      if (msg.role === 'assistant') {
        const parsed = this.parseThinkBlocks(content)
        return (parsed.mainContent && parsed.mainContent.trim()) ? parsed.mainContent : content
      }
      return content
    },
    /** 判断参考是否在回答中被引用（文档名或核心片段出现在正文中） */
    isRefCitedInContent (ref, content) {
      if (!content || !ref) return false
      const name = (ref.documentName || ref.document_name || '').trim()
      if (!name) return false
      const nameNoExt = name.replace(/\.[a-zA-Z0-9]+$/, '') // 去掉扩展名
      if (content.includes(name) || content.includes(nameNoExt)) return true
      // 长文档名取核心片段（至少6字）检查，避免误杀
      if (nameNoExt.length >= 6) {
        const core = nameNoExt.slice(0, Math.min(20, nameNoExt.length))
        if (content.includes(core)) return true
      }
      return false
    },
    /** 归一化一条引用：兼容后端不同字段命名，并透传 pageNumber/quote 供预览定位/高亮 */
    _normalizeReference (r) {
      if (!r) return null
      return {
        documentId: String(r.documentId || r.document_id || ''),
        documentName: r.documentName || r.document_name || r.title || '未知文档',
        snippet: r.snippet || '',
        quote: r.quote || r.content || r.snippet || '',
        pageNumber: r.pageNumber != null ? Number(r.pageNumber) : (r.page_number != null ? Number(r.page_number) : 0),
        sourceType: r.sourceType || r.source_type || (r.url ? 'web' : undefined),
        url: r.url || r.link || '',
        attachmentId: r.attachmentId || r.attachment_id
      }
    },
    /** 归一化一条句级溯源引用（SentenceRef）：兼容后端不同字段命名 */
    _normalizeSentenceRef (sr) {
      if (!sr) return null
      const normCite = (c) => {
        if (!c) return null
        return {
          docIndex: c.docIndex != null ? Number(c.docIndex) : undefined,
          documentId: c.documentId != null ? String(c.documentId) : '',
          documentName: c.documentName || c.document_name || '未知文档',
          quote: c.quote || '',
          pageNumber: c.pageNumber != null ? Number(c.pageNumber) : 0
        }
      }
      return {
        sentenceText: sr.sentenceText || sr.sentence_text || '',
        startOffset: sr.startOffset != null ? Number(sr.startOffset) : null,
        endOffset: sr.endOffset != null ? Number(sr.endOffset) : null,
        citations: Array.isArray(sr.citations) ? sr.citations.map(normCite).filter(Boolean) : []
      }
    },
    /** 归一化句级溯源数组 */
    _normalizeSentenceRefs (refs) {
      if (!refs || !refs.length) return []
      return refs.map(r => this._normalizeSentenceRef(r)).filter(Boolean)
    },
    getDisplayReferences (msg, index) {
      if (!msg) return []
      const versions = msg.versions || []
      const idx = msg.currentVersionIndex ?? (versions.length > 0 ? versions.length : 0)
      let baseRefs = (versions.length > 0 && idx < versions.length) ? (versions[idx].references || []) : (msg.references || [])
      // 仅当查看最新版本且主消息无 references 时，用最后历史版本的 refs 兜底；历史版本不兜底，避免参考文献与版本不一致
      const isStreamingThis = this.isCurrentSessionStreaming && (typeof index === 'number' ? index : this.messages.indexOf(msg)) === this.currentAiMessageIndex
      if (baseRefs.length === 0 && idx >= versions.length && versions.length > 0 && !isStreamingThis) {
        const lastVer = versions[versions.length - 1]
        baseRefs = (lastVer && lastVer.references) ? [...lastVer.references] : []
      }
      const content = this.getDisplayContent(msg)
      const mainContent = content ? this.parseThinkBlocks(content).mainContent : ''
      const beforeCitationFilter = baseRefs.slice()
      // 仅保留回答中实际引用的参考来源；附件与联网来源始终展示
      baseRefs = baseRefs.filter(ref => {
        if (ref.type === 'attachment' || ref.attachmentId) return true
        if (this.isWebRef(ref)) return true // 联网检索来源始终展示，不依赖正文匹配
        return this.isRefCitedInContent(ref, mainContent)
      })
      // 流式或正文尚未出现文档名时，按引用匹配会滤成空列表，参考卡片迟迟不出现；后端已下发则仍展示
      if (beforeCitationFilter.length > 0 && baseRefs.length === 0) {
        baseRefs = beforeCitationFilter
      }
      // 当该条为最后一条 assistant 且会话有附件时，将附件作为参考来源前置（仅当回答中提及附件时）
      if (msg.role === 'assistant' && this.isLastAssistantMessage(typeof index === 'number' ? index : this.messages.indexOf(msg)) && this.attachments.length > 0) {
        const hasAttachmentMention = mainContent && this.attachments.some(a => {
          const fn = a.fileName || ''
          return fn && (mainContent.includes(fn) || mainContent.includes('[附件]'))
        })
        if (hasAttachmentMention) {
          const attachmentRefs = this.attachments.map(a => ({
            type: 'attachment',
            attachmentId: a.id || a.attachmentId,
            documentName: '[附件] ' + (a.fileName || '未知文件')
          }))
          baseRefs = [...attachmentRefs, ...baseRefs]
        }
      }
      // 后端可能返回重复引用（RAG 同文档多片段），按 documentId/attachmentId/url 去重，保留首次出现顺序
      const seen = new Set()
      return baseRefs.filter(ref => {
        const key = ref.attachmentId
          ? `att:${ref.attachmentId}`
          : this.isWebRef(ref) && (ref.url || ref.link)
            ? `web:${String(ref.url || ref.link)}`
          : (ref.documentId || ref.document_id ? `doc:${String(ref.documentId || ref.document_id)}` : `name:${(ref.documentName || ref.document_name || '').trim()}`)
        if (seen.has(key)) return false
        seen.add(key)
        return true
      })
    },
    getFeedbackStateKey (msg) {
      if (!msg || !msg.id) return null
      const messageId = typeof msg.id === 'number' ? msg.id : Number(msg.id)
      if (isNaN(messageId)) return null
      const versionOrder = this.getVersionOrderForFeedback(msg)
      return `${messageId}_${versionOrder}`
    },
    /** 是否已有落库的赞/踩（不含「表单打开未提交」的预览高亮） */
    _hasPersistedFeedback (msg) {
      if (!msg || msg.id == null) return false
      const key = this.getFeedbackStateKey(msg)
      if (key && (this.feedbackStateMap[key] === 'like' || this.feedbackStateMap[key] === 'dislike')) return true
      const last = this._lastSubmittedFeedback
      if (last && (last.type === 'like' || last.type === 'dislike')
        && String(msg.id) === String(last.messageId)
        && this.getVersionOrderForFeedback(msg) === last.versionOrder) {
        return true
      }
      const versions = msg.versions || []
      const idx = msg.currentVersionIndex ?? (versions.length > 0 ? versions.length : 0)
      if (versions.length > 0 && idx < versions.length) {
        return !!(versions[idx].liked || versions[idx].disliked)
      }
      return !!(msg.liked || msg.disliked)
    },
    /** 最新版本是否已有反馈（强反馈弹框始终针对最新版本 versionOrder 0，多版本时亦然） */
    _latestVersionHasFeedback (msg) {
      if (!msg || !msg.id) return false
      const messageId = typeof msg.id === 'number' ? msg.id : Number(msg.id)
      if (isNaN(messageId)) return false
      const versionOrder = 0
      const key = `${messageId}_${versionOrder}`
      if (this.feedbackStateMap[key] === 'like' || this.feedbackStateMap[key] === 'dislike') return true
      const last = this._lastSubmittedFeedback
      if (last && (last.type === 'like' || last.type === 'dislike') && String(msg.id) === String(last.messageId) && last.versionOrder === versionOrder) return true
      const versions = msg.versions || []
      if (versions.length > 0) return false
      return !!(msg.liked || msg.disliked)
    },
    getDisplayLiked (msg) {
      if (!msg) return false
      // 内联反馈已打开：用当前表单类型显示赞/踩选中态（提交前即高亮）
      if (this.isFeedbackFormForMessage(msg)) {
        // 流结束自动展开：未选分前不高亮；选分后 ≥6 视为赞
        if (this.isTrialAgent && this.feedbackFormTrialEntry === 'auto') {
          if (this.feedbackFormScore === null) return false
          return this.feedbackFormScore >= 6
        }
        return this.feedbackFormType === 'like'
      }
      const key = this.getFeedbackStateKey(msg)
      if (key && this.feedbackStateMap[key] === 'like') return true
      const last = this._lastSubmittedFeedback
      if (last && last.type === 'like' && msg.id != null && String(msg.id) === String(last.messageId) && this.getVersionOrderForFeedback(msg) === last.versionOrder) return true
      if (key && this.feedbackStateMap[key] === null) return false
      const versions = msg.versions || []
      const idx = msg.currentVersionIndex ?? (versions.length > 0 ? versions.length : 0)
      if (versions.length > 0 && idx < versions.length) return versions[idx].liked || false
      return msg.liked || false
    },
    getDisplayDisliked (msg) {
      if (!msg) return false
      if (this.isFeedbackFormForMessage(msg)) {
        if (this.isTrialAgent && this.feedbackFormTrialEntry === 'auto') {
          if (this.feedbackFormScore === null) return false
          return this.feedbackFormScore < 6
        }
        return this.feedbackFormType === 'dislike'
      }
      const key = this.getFeedbackStateKey(msg)
      if (key && this.feedbackStateMap[key] === 'dislike') return true
      const last = this._lastSubmittedFeedback
      if (last && last.type === 'dislike' && msg.id != null && String(msg.id) === String(last.messageId) && this.getVersionOrderForFeedback(msg) === last.versionOrder) return true
      if (key && this.feedbackStateMap[key] === null) return false
      const versions = msg.versions || []
      const idx = msg.currentVersionIndex ?? (versions.length > 0 ? versions.length : 0)
      if (versions.length > 0 && idx < versions.length) return versions[idx].disliked || false
      return msg.disliked || false
    },
    /** 当前展示版本的联网状态；versionOrderOverride 用于打分弹框指定版本 */
    getDisplayUsedWebSearch (msg, versionOrderOverride = null) {
      if (!msg) return false
      const versions = msg.versions || []
      const idx = versionOrderOverride != null ? versionOrderOverride - 1 : (msg.currentVersionIndex ?? (versions.length > 0 ? versions.length : 0))
      if (versions.length > 0 && idx >= 0 && idx < versions.length && versions[idx].usedWebSearch != null) {
        return !!versions[idx].usedWebSearch
      }
      return !!(msg.usedWebSearch || msg.used_web_search)
    },
    getAnswerTotalPages (msg) {
      if (!msg || msg.role !== 'assistant') return 1
      // 第 1 页=最旧(versions[0])，最后一页=最新(content)；重新回答的最新回答页码最大
      return 1 + (msg.versions || []).length
    },
    getAnswerCurrentPage (msg) {
      const versions = msg.versions || []
      const idx = msg.currentVersionIndex ?? (versions.length > 0 ? versions.length : 0)
      // idx < versions.length：第 idx+1 页；idx >= versions.length：最后一页(最新)
      if (idx >= versions.length) return versions.length + 1
      return idx + 1
    },
    /** 直接定位到指定页码，1-based；切换后保持该消息在视窗内，防止视角乱跳 */
    goToAnswerPage (msg, pageNum) {
      if (!msg || pageNum == null) return
      const versions = msg.versions || []
      const total = 1 + versions.length
      if (pageNum < 1 || pageNum > total) return
      const targetIdx = pageNum === total ? versions.length : pageNum - 1
      const curIdx = msg.currentVersionIndex ?? versions.length
      if (targetIdx === curIdx) return
      this.$set(msg, 'currentVersionIndex', targetIdx)
      this._collapseRefsForMessage(msg)
      this.$nextTick(() => this._scrollMessageIntoView(msg))
    },
    prevAnswerPage (msg) {
      const page = this.getAnswerCurrentPage(msg)
      if (page <= 1) return
      this.goToAnswerPage(msg, page - 1)
    },
    nextAnswerPage (msg) {
      const page = this.getAnswerCurrentPage(msg)
      if (page >= this.getAnswerTotalPages(msg)) return
      this.goToAnswerPage(msg, page + 1)
    },
    /** 切换版本后视角跟踪在页码按钮处，将页码区域滚入视窗 */
    _scrollMessageIntoView (msg) {
      const idx = this.messages.indexOf(msg)
      if (idx < 0) return
      const container = this.$refs.messagesContainer
      if (!container) return
      const items = container.querySelectorAll('.message-item')
      const msgItem = items[idx]
      if (!msgItem) return
      const pagination = msgItem.querySelector('.version-pagination')
      ;(pagination || msgItem).scrollIntoView({ behavior: 'auto', block: 'center', inline: 'nearest' })
    },
    /** 切换版本时将参考来源恢复默认收起 */
    _collapseRefsForMessage (msg) {
      const key = msg.id || msg.msgId || 'msg-' + this.messages.indexOf(msg)
      if (key && this.expandedRefs[key]) {
        this.$set(this.expandedRefs, key, false)
      }
    },
    /** 当前展示版本对应的 versionOrder，用于提交 feedback；优先使用后端返回的 versionOrder */
    getVersionOrderForFeedback (msg) {
      const versions = msg.versions || []
      const idx = msg.currentVersionIndex ?? (versions.length > 0 ? versions.length : 0)
      if (versions.length > 0 && idx < versions.length) {
        const v = versions[idx]
        if (v && v.versionOrder != null) return v.versionOrder
        return idx + 1
      }
      return 0
    },
    /** 将本条问答补充录入智能体绑定的知识库（TEXT，走审核/免审流程） */
    kbSupplementKey (msg) {
      if (!msg || msg.id == null) return ''
      return kbSupplementMapKey(msg.id, this.getVersionOrderForFeedback(msg))
    },
    getKbSupplementRecord (msg) {
      const key = this.kbSupplementKey(msg)
      return key && this.kbSupplementMap ? this.kbSupplementMap[key] : null
    },
    getKbSupplementBtnUi (msg) {
      return getKbSupplementStatusUi(this.getKbSupplementRecord(msg))
    },
    async refreshKbSupplementStats () {
      if (!this.showKbSupplementStatsBar) {
        this.kbSupplementStatsGrouped = emptyKbSupplementStatsGrouped()
        return
      }
      this.kbSupplementStatsLoading = true
      try {
        const res = await this.currentChatApi.kbSupplementStatsGrouped(Number(this.agentInfo.id))
        if (res && res.code === 200 && res.data) {
          this.kbSupplementStatsGrouped = normalizeKbSupplementStatsGrouped(res.data)
        }
      } catch (e) {
        console.warn('refreshKbSupplementStats', e)
      } finally {
        this.kbSupplementStatsLoading = false
      }
    },
    async refreshKbSupplementMap () {
      if (!getToken()) {
        this.kbSupplementMap = {}
        return
      }
      const ids = (this.messages || [])
        .filter(m => m.role === 'assistant' && m.id != null)
        .map(m => m.id)
      if (this.currentSessionId && !ids.includes(0)) {
        ids.push(0)
      }
      if (!ids.length) {
        this.kbSupplementMap = {}
        return
      }
      try {
        const res = await this.currentChatApi.kbSupplementBatch(ids)
        if (res && res.code === 200 && res.data) {
          this.kbSupplementMap = res.data
        }
      } catch (e) {
        console.warn('refreshKbSupplementMap', e)
      } finally {
        this.syncKbSupplementStatusPoll()
      }
    },
    stopKbSupplementStatusPoll () {
      if (this._kbSupplementPollTimer) {
        clearInterval(this._kbSupplementPollTimer)
        this._kbSupplementPollTimer = null
      }
    },
    syncKbSupplementStatusPoll () {
      if (!this.hasKbSupplementProcessing) {
        this.stopKbSupplementStatusPoll()
        return
      }
      if (this._kbSupplementPollTimer) return
      this._kbSupplementPollTimer = setInterval(async () => {
        await this.refreshKbSupplementMap()
        if (!this.hasKbSupplementProcessing) {
          this.stopKbSupplementStatusPoll()
          this.refreshKbSupplementStats()
        }
      }, 3000)
    },
    openKbSupplementDialog (msg) {
      if (!msg || msg.role !== 'assistant') return
      if (this.isPublicPage && !getToken()) {
        const returnPath = this.$route.fullPath || '/public/chat'
        enterPublicChatFlow(returnPath)
        window.location.href = `/login?redirect=${encodeURIComponent(returnPath)}`
        return
      }
      if (!this.knowledgeBases || !this.knowledgeBases.length) {
        this.$message.warning('当前智能体未绑定知识库')
        return
      }
      const q = findUserQuestionBeforeAssistant(this.messages, msg)
      if (!q) {
        this.$message.warning('未找到对应的用户问题，无法录入')
        return
      }
      const key = this.kbSupplementKey(msg)
      const vo = this.getVersionOrderForFeedback(msg)
      this.applyKbSupplementQuestion({
        value: key || kbSupplementMapKey(msg.id, vo),
        messageId: msg.id,
        versionOrder: vo,
        question: q,
        record: key && this.kbSupplementMap[key] ? this.kbSupplementMap[key] : null
      })
      this.kbSupplementVisible = true
    },
    onKbSupplementSuccess (data) {
      this.onKbSupplementRefreshed(data)
    },
    onKbSupplementRefreshed (data) {
      if (this.kbSupplementMessageId != null && data) {
        const key = this.kbSupplementMapKeyForState(this.kbSupplementMessageId, this.kbSupplementVersionOrder)
        this.$set(this.kbSupplementMap, key, { ...data, submitted: true, sessionId: data.sessionId || this.currentSessionId })
        if (this.kbSupplementInitialRecord && key === this.kbSupplementSelectedKey) {
          this.kbSupplementInitialRecord = { ...data, submitted: true }
        }
      } else {
        this.refreshKbSupplementMap()
      }
      this.refreshKbSupplementStats()
      this.$nextTick(() => this.syncKbSupplementStatusPoll())
    },
    onKbSupplementWithdrawn (data) {
      if (this.kbSupplementMessageId != null) {
        const key = this.kbSupplementMapKeyForState(this.kbSupplementMessageId, this.kbSupplementVersionOrder)
        if (data && data.submitted) {
          this.$set(this.kbSupplementMap, key, data)
        } else {
          this.$delete(this.kbSupplementMap, key)
        }
      }
      this.refreshKbSupplementMap()
      this.refreshKbSupplementStats()
    },
    async handleFeedbackClick (msg, type) {
      if (!msg || !msg.id) return
      const messageId = typeof msg.id === 'number' ? msg.id : Number(msg.id)
      if (isNaN(messageId)) return
      const versionOrder = this.getVersionOrderForFeedback(msg)
      const key = `${messageId}_${versionOrder}`

      const isLiked = this.feedbackStateMap[key] === 'like' ||
        (this._lastSubmittedFeedback && this._lastSubmittedFeedback.type === 'like' && String(this._lastSubmittedFeedback.messageId) === String(messageId) && this._lastSubmittedFeedback.versionOrder === versionOrder) ||
        this.getDisplayLiked(msg)
      const isDisliked = this.feedbackStateMap[key] === 'dislike' ||
        (this._lastSubmittedFeedback && this._lastSubmittedFeedback.type === 'dislike' && String(this._lastSubmittedFeedback.messageId) === String(messageId) && this._lastSubmittedFeedback.versionOrder === versionOrder) ||
        this.getDisplayDisliked(msg)

      // 再次点击同一按钮：取消反馈（表单已打开未提交时不视为已赞/已踩）
      if (type === 'like' && isLiked) {
        if (this.isFeedbackFormForMessage(msg) && this.feedbackFormType === 'like') return
        await this.cancelFeedback(msg)
        return
      }
      if (type === 'dislike' && isDisliked) {
        if (this.isFeedbackFormForMessage(msg) && this.feedbackFormType === 'dislike') return
        await this.cancelFeedback(msg)
        return
      }
      // 切换类型：先取消，再展开新类型表单
      if ((type === 'dislike' && isLiked) || (type === 'like' && isDisliked)) {
        await this.cancelFeedback(msg)
        this.showFeedbackForm(msg, type)
        return
      }
      // 首次点赞/拉踩：展开内联表单，用户填写后提交
      this.showFeedbackForm(msg, type)
    },
    showFeedbackForm (msg, type) {
      if (!msg) return
      if (msg.id == null || msg.id === '') return
      this.feedbackFormMsg = msg
      this.feedbackFormOpenMessageId = String(msg.id)
      this.feedbackFormType = type
      this.feedbackFormTrialEntry = this.isTrialAgent ? (type === 'like' ? 'like' : 'dislike') : null
      this.feedbackFormExtraContent = ''
      this.feedbackFormDislikeTags = []
      this.feedbackFormScore = null
      this.$nextTick(() => this._scrollAssistantActionsRowIntoView(msg, false))
    },
    /**
     * 打开内联反馈后把操作栏/反馈面板滚入视口，避免表单变高后赞/踩落在可视区外被误以为消失。
     * @param {boolean} instant 流结束自动展开时用 true，避免与 loadMessages 后延迟滚底叠加 smooth 造成上下跳。
     */
    _scrollAssistantActionsRowIntoView (msg, instant = false) {
      if (!msg || msg.id == null) return
      // 试运营「流结束自动划出」：不要用 scrollIntoView（会滚动窗口/多祖先），与滚底争抢 → 视角上下跳；统一用消息区滚到底
      if (this.isTrialAgent && this.feedbackFormTrialEntry === 'auto') {
        this._scrollMessagesContainerToBottomStable()
        return
      }
      const fid = String(msg.id)
      const idx = this.messages.findIndex(m => m.role === 'assistant' && m.id != null && String(m.id) === fid)
      if (idx < 0) return
      const container = this.$refs.messagesContainer
      if (!container) return
      const items = container.querySelectorAll('.message-item')
      const msgItem = items[idx]
      if (!msgItem) return
      const panel = msgItem.querySelector('.feedback-form-panel--below-actions')
      const row = msgItem.querySelector('.message-actions-row')
      const target = panel || row
      if (target && typeof target.scrollIntoView === 'function') {
        target.scrollIntoView({ block: 'nearest', behavior: instant ? 'auto' : 'smooth' })
      }
    },
    /** 内联反馈是否针对该条消息（与 feedbackFormOpenMessageId 对齐） */
    isFeedbackFormForMessage (msg) {
      if (!msg || this.feedbackFormOpenMessageId == null) return false
      return msg.id != null && String(msg.id) === String(this.feedbackFormOpenMessageId)
    },
    showTrialAutoFeedbackForm (msg) {
      if (!msg || msg.id == null || msg.id === '') return
      this.feedbackFormMsg = msg
      this.feedbackFormOpenMessageId = String(msg.id)
      this.feedbackFormType = 'like'
      this.feedbackFormTrialEntry = 'auto'
      this.feedbackFormExtraContent = ''
      this.feedbackFormDislikeTags = []
      this.feedbackFormScore = null
      // 反馈面板挂载 + 无进入动画（feedback-instant）后统一滚底，避免 opacity 过渡与滚底分帧争抢
      this.$nextTick(() => {
        this.$nextTick(() => {
          this._scrollAssistantActionsRowIntoView(msg, true)
        })
      })
    },
    async cancelFeedback (msg) {
      if (!msg || !msg.id) return
      const messageId = typeof msg.id === 'number' ? msg.id : Number(msg.id)
      if (isNaN(messageId)) return
      const versionOrder = this.getVersionOrderForFeedback(msg)
      const versions = msg.versions || []
      const idx = msg.currentVersionIndex ?? (versions.length > 0 ? versions.length : 0)
      try {
        await this.currentChatApi.cancelFeedback(messageId, versionOrder)
        const key = this.getFeedbackStateKey(msg)
        if (key) this.$delete(this.feedbackStateMap, key)
        this._lastSubmittedFeedback = null
        const targetVersion = versions.length > 0 && idx < versions.length ? versions[idx] : (versions.length > 0 ? versions[versions.length - 1] : null)
        if (targetVersion) {
          this.$set(targetVersion, 'liked', false)
          this.$set(targetVersion, 'disliked', false)
        }
        this.$set(msg, 'liked', false)
        this.$set(msg, 'disliked', false)
      } catch (e) {
        console.error(e)
        this.$message.error('取消反馈失败')
      }
    },
    closeFeedbackForm () {
      this.feedbackFormMsg = null
      this.feedbackFormOpenMessageId = null
      this.feedbackFormTrialEntry = null
      this.feedbackFormExtraContent = ''
      this.feedbackFormDislikeTags = []
      this.feedbackFormScore = null
    },
    /** 试运营内联：选择分数（≥6 时清理由见 watch feedbackFormScore） */
    onTrialInlineScoreSelect (n) {
      this.feedbackFormScore = n
      // 自动展开：选分后再高亮对应赞/踩，并把操作栏滚入视口
      if (this.isTrialAgent && this.feedbackFormTrialEntry === 'auto' && this.feedbackFormMsg) {
        this.$nextTick(() => this._scrollAssistantActionsRowIntoView(this.feedbackFormMsg, true))
      }
    },
    toggleDislikeFeedbackTag (tag) {
      const arr = this.feedbackFormDislikeTags
      const i = arr.indexOf(tag)
      if (i >= 0) {
        this.feedbackFormDislikeTags = arr.filter(t => t !== tag)
        if (tag === '其他') this.feedbackFormExtraContent = ''
      } else {
        this.feedbackFormDislikeTags = [...arr, tag]
      }
    },
    async submitFeedbackForm () {
      const msg = this.feedbackFormMsg
      if (!msg || !msg.id) return
      let type = this.feedbackFormType
      const content = (this.feedbackFormExtraContent || '').trim()
      const isSupplement = this._hasPersistedFeedback(msg)

      const disTags = this.feedbackFormDislikeTags
      if (this.isTrialAgent && this.feedbackFormScore !== null) {
        const ent = this.feedbackFormTrialEntry
        if (ent === 'auto') {
          type = this.feedbackFormScore >= 6 ? 'like' : 'dislike'
        } else if (ent === 'like') {
          type = 'like'
        } else if (ent === 'dislike') {
          type = 'dislike'
        }
      }
      const hasDislikeTags = type === 'dislike' && disTags.length > 0
      const hasTrialScore = this.isTrialAgent && this.feedbackFormScore !== null
      // 补充提交：无新增文案、无拉踩标签、无试运营分时，视为关闭
      if (isSupplement && !content && !hasDislikeTags && !hasTrialScore) {
        this.closeFeedbackForm()
        return
      }

      const validateDislikeTags = () => {
        if (type !== 'dislike') return true
        if (disTags.length === 0) {
          this.$message.warning('请至少选择一项内置原因')
          return false
        }
        if (disTags.includes('其他') && !content) {
          this.$message.warning('选择「其他」时请填写具体说明')
          return false
        }
        return true
      }

      let scorePayload = undefined
      if (this.isTrialAgent) {
        if (this.feedbackFormScore === null) {
          this.$message.warning('请先选择分数')
          return
        }
        const s = this.feedbackFormScore
        const ent = this.feedbackFormTrialEntry
        if (ent === 'auto') {
          if (s < 1 || s > 10) {
            this.$message.warning('请选择 1-10 分')
            return
          }
          type = s >= 6 ? 'like' : 'dislike'
          scorePayload = s
          if (type === 'dislike' && !validateDislikeTags()) return
        } else if (ent === 'like') {
          if (s < 6 || s > 10) {
            this.$message.warning('请选择 6-10 分')
            return
          }
          type = 'like'
          scorePayload = s
        } else if (ent === 'dislike') {
          if (s < 1 || s > 5) {
            this.$message.warning('请选择 1-5 分')
            return
          }
          type = 'dislike'
          scorePayload = s
          if (!validateDislikeTags()) return
        } else {
          this.$message.warning('请先选择分数')
          return
        }
      } else {
        if (type === 'dislike' && !validateDislikeTags()) return
      }

      let reasonTags = null
      if (type === 'dislike' && disTags.length > 0) {
        reasonTags = [...disTags]
      }

      const messageId = typeof msg.id === 'number' ? msg.id : Number(msg.id)
      if (isNaN(messageId)) return
      if (this.feedbackFormSubmitting) return
      this.feedbackFormSubmitting = true
      const versionOrder = this.getVersionOrderForFeedback(msg)
      const versions = msg.versions || []
      const idx = msg.currentVersionIndex ?? (versions.length > 0 ? versions.length : 0)
      try {
        await this.currentChatApi.submitFeedback(messageId, type, content, versionOrder, reasonTags, scorePayload)
        const key = this.getFeedbackStateKey(msg)
        if (key) this.$set(this.feedbackStateMap, key, type)
        this._lastSubmittedFeedback = { messageId, versionOrder, type }
        this.$nextTick(() => { setTimeout(() => { this._lastSubmittedFeedback = null }, 5000) })
        const targetVersion = versions.length > 0 && idx < versions.length ? versions[idx] : null
        if (type === 'like') {
          if (targetVersion) {
            this.$set(targetVersion, 'liked', true)
            this.$set(targetVersion, 'disliked', false)
          }
          if (!targetVersion) { this.$set(msg, 'liked', true); this.$set(msg, 'disliked', false) }
        } else {
          if (targetVersion) {
            this.$set(targetVersion, 'disliked', true)
            this.$set(targetVersion, 'liked', false)
          }
          if (!targetVersion) { this.$set(msg, 'disliked', true); this.$set(msg, 'liked', false) }
        }
        this.closeFeedbackForm()
      } catch (e) {
        console.error(e)
        this.$message.error('提交反馈失败')
      } finally {
        this.feedbackFormSubmitting = false
      }
    },
    closeScoreDialog () {
      this.scoreDialogVisible = false
      this.scoreDialogTargetMsg = null
      this.scoreDialogVersionOrderOverride = null
      this.scoreDialogFromRegenerateIntent = false
      this.scoreDialogRegenerateTargetMsg = null
      this.scoreDialogScore = null
      this.scoreDialogDislikeTags = []
      this.scoreDialogExtraContent = ''
    },
    toggleScoreDialogDislikeTag (tag) {
      const arr = this.scoreDialogDislikeTags
      const i = arr.indexOf(tag)
      if (i >= 0) {
        this.scoreDialogDislikeTags = arr.filter(t => t !== tag)
        if (tag === '其他') this.scoreDialogExtraContent = ''
      } else {
        this.scoreDialogDislikeTags = [...arr, tag]
      }
    },
    async submitScoreFeedback () {
      const msg = this.scoreDialogTargetMsg
      if (!msg || !msg.id || this.scoreDialogScore === null) return
      const type = this.scoreDialogScore >= 6 ? 'like' : 'dislike'
      const content = (this.scoreDialogExtraContent || '').trim()
      if (type === 'dislike') {
        if (this.scoreDialogDislikeTags.length === 0) {
          this.$message.warning('请至少选择一项内置原因')
          return
        }
        if (this.scoreDialogDislikeTags.includes('其他') && !content) {
          this.$message.warning('选择「其他」时请填写具体说明')
          return
        }
      }
      let reasonTags = null
      if (type === 'dislike' && this.scoreDialogDislikeTags.length > 0) {
        reasonTags = [...this.scoreDialogDislikeTags]
      }
      const messageId = typeof msg.id === 'number' ? msg.id : Number(msg.id)
      if (isNaN(messageId)) return
      if (this.scoreDialogSubmitting) return
      this.scoreDialogSubmitting = true
      const versionOrder = this.scoreDialogVersionOrderOverride != null ? this.scoreDialogVersionOrderOverride : this.getVersionOrderForFeedback(msg)
      const versions = msg.versions || []
      const targetVersionIdx = this.scoreDialogVersionOrderOverride != null ? this.scoreDialogVersionOrderOverride - 1 : (msg.currentVersionIndex ?? (versions.length > 0 ? versions.length : 0))
      try {
        await this.currentChatApi.submitFeedback(messageId, type, content, versionOrder, reasonTags, this.scoreDialogScore)
        const key = this.scoreDialogVersionOrderOverride != null ? `${messageId}_${this.scoreDialogVersionOrderOverride}` : this.getFeedbackStateKey(msg)
        if (key) this.$set(this.feedbackStateMap, key, type)
        this._lastSubmittedFeedback = { messageId, versionOrder, type }
        this.$nextTick(() => { setTimeout(() => { this._lastSubmittedFeedback = null }, 5000) })
        // versionOrder 0 = 最新版(content)；versionOrder>=1 对应 versions[versionOrder-1]；仅对被评分版本写 liked/disliked
        const targetVersion = versions.length > 0 && targetVersionIdx >= 0 && targetVersionIdx < versions.length ? versions[targetVersionIdx] : null
        if (type === 'like') {
          if (targetVersion) {
            this.$set(targetVersion, 'liked', true)
            this.$set(targetVersion, 'disliked', false)
          }
          if (!targetVersion) { this.$set(msg, 'liked', true); this.$set(msg, 'disliked', false) }
        } else {
          if (targetVersion) {
            this.$set(targetVersion, 'disliked', true)
            this.$set(targetVersion, 'liked', false)
          }
          if (!targetVersion) { this.$set(msg, 'disliked', true); this.$set(msg, 'liked', false) }
        }
        this.scoreDialogVisible = false
        this.scoreDialogTargetMsg = null
        const wasFromRegenerateIntent = this.scoreDialogFromRegenerateIntent
        const regenerateTargetMsg = this.scoreDialogRegenerateTargetMsg || msg
        /** 是否使用联网：仅看输入区旁「联网检索」开关，与强反馈弹框无关 */
        const useWebFromToolbar = this.enableWebSearch && !this.webSearchDisabled
        this.scoreDialogVersionOrderOverride = null
        this.scoreDialogFromRegenerateIntent = false
        this.scoreDialogRegenerateTargetMsg = null
        this.scoreDialogScore = null
        this.scoreDialogDislikeTags = []
        this.scoreDialogExtraContent = ''
        const regenHint = wasFromRegenerateIntent
          ? (useWebFromToolbar ? '正在开启智能检索重新生成...' : '正在重新生成...')
          : (type === 'dislike' && useWebFromToolbar ? '正在开启智能检索重新生成...' : null)
        this.$message.success(regenHint || '评分提交成功')
        // 满意且待发新消息时，sendMessage 内会保存知识库选择，此处跳过避免 1s 内重复 PUT 触发防重复提交
        if (type === 'like') {
          const willSendPendingMessage =
            !wasFromRegenerateIntent && !!(this.inputMessage || '').trim()
          if (!willSendPendingMessage) {
            this._persistKnowledgeSelection()
          }
        }
        // 打分后：重新生成/发下一条是否联网由输入区「联网检索」开关决定（effectiveWebSearch 在 send/regenerate 内计算）
        const doAfterFeedback = () => {
          if (wasFromRegenerateIntent && regenerateTargetMsg && regenerateTargetMsg.id) {
            this.regenerateMessage(regenerateTargetMsg)
          } else if (type === 'dislike' && !wasFromRegenerateIntent) {
            if (useWebFromToolbar && regenerateTargetMsg && regenerateTargetMsg.id) {
              this.regenerateMessage(regenerateTargetMsg)
            } else if ((this.inputMessage || '').trim()) {
              this.sendMessage({ force: true })
            }
          } else if (type === 'like' && !wasFromRegenerateIntent && (this.inputMessage || '').trim()) {
            this.sendMessage({ force: true })
          }
        }
        // 发布页存在竞态：弹框关闭后需延迟再调用，否则流不触发；管理页保持原有 $nextTick
        if (this.isPublicPage) {
          this.$nextTick(() => setTimeout(doAfterFeedback, 80))
        } else {
          this.$nextTick(doAfterFeedback)
        }
      } catch (e) {
        console.error(e)
        this.$message.error('评分提交失败')
      } finally {
        this.scoreDialogSubmitting = false
      }
    },
    resolveAgentAttachmentHref (pathOrUrl) {
      return resolveChatAttachmentHref(pathOrUrl)
    },
    _removeSentAttachmentsFromComposer (sentAttachments) {
      const idSet = new Set((sentAttachments || []).map(a => String(a.attachmentId || a.id)))
      if (!idSet.size) return
      this.attachments = (this.attachments || []).filter(a => !idSet.has(String(a.id || a.attachmentId || '')))
    },
    // 遍历 assistant 消息，把其 attachmentSummary（附件处理摘要）注入到对应 user 消息的附件 chip 上，
    // 驱动 ChatAttachmentPreview 显示「原始X → 送入Y」字数。mergeMessageAttachments 整块替换 user 附件后须重调。
    _reinjectAttachmentSummaryToUserMsgs () {
      this.messages.forEach(m => {
        if (m.role === 'assistant' && m.attachmentSummary) {
          this.applyAttachmentSummaryToUserMsg(m, m.attachmentSummary)
        }
      })
    },
    _applyBoundAttachmentsToMessages () {
      this.messages = mergeMessageAttachments(this.messages, this.boundSessionAttachments)
      // 附件合并进消息后，把 assistant 消息上的附件处理摘要（持久化或流式持有）注入到对应 user 消息的附件 chip
      this._reinjectAttachmentSummaryToUserMsgs()
    },
    async loadAttachments (sessionId, loadSeq) {
      try {
        const res = await this.currentChatApi.getAttachmentsBySession(sessionId)
        if (loadSeq != null && this._isSessionLoadStale(loadSeq, sessionId)) return
        if (res.code === 200) {
          const { pending, bound } = splitSessionAttachments(res.data || [])
          this.attachments = pending.map(att => ({
            ...att,
            attachmentId: att.attachmentId ?? att.id
          }))
          this.boundSessionAttachments = bound.map(att => ({
            ...att,
            attachmentId: att.attachmentId ?? att.id
          }))
          this._applyBoundAttachmentsToMessages()
          if (this.currentSessionId === sessionId) {
            this._saveSessionViewCache(sessionId)
          }
          // 检查是否有正在解析的附件，如果有则开始轮询
          this.attachments.forEach(att => {
            if (att.parseStatus === 'pending' || att.parseStatus === 'processing') {
              this.pollAttachmentStatus(att.id)
            }
          })
        }
      } catch (e) {
        console.error('加载附件列表失败', e)
      }
    }
  }
}
</script>

<style lang="scss" scoped>
.agent-chat-page {
  display: flex;
  position: relative;
  height: calc(100vh - 84px);
  background: #f7f8fa;
  padding: 16px 24px 20px;
  box-sizing: border-box;
  min-width: 0;

  /* 发布页无顶栏，占满视口，避免底部大片空白 */
  &.is-public-page {
    height: 100vh;
    padding: 12px 16px 12px;
    min-height: 0;

    .chat-area,
    .chat-content-width {
      min-height: 0;
    }
    .chat-input-container {
      flex-shrink: 0;
    }

    /* 发布页桌面端：隐藏手机端开关 */
    .mobile-sidebar-toggle {
      display: none;
    }

    /* 发布页手机端自适应：减少边距，最大化内容显示 */
    @media (max-width: 768px) {
      .mobile-sidebar-toggle {
        display: flex;
      }
      padding: 6px 6px 6px;
      padding-left: max(6px, env(safe-area-inset-left));
      padding-right: max(6px, env(safe-area-inset-right));
      height: 100vh;
      height: 100dvh; /* 动态视口高度，适配移动端地址栏 */
      overflow: hidden;
      justify-content: center;

      .sidebar {
        position: fixed;
        top: 0;
        left: 0;
        bottom: 0;
        z-index: 1000;
        width: 85%;
        max-width: 300px;
        margin: 0;
        border-radius: 0 12px 12px 0;
        box-shadow: 4px 0 20px rgba(0, 0, 0, 0.15);
        transform: translateX(-100%);
        transition: transform 0.3s ease;

        &.mobile-visible {
          transform: translateX(0);
        }
      }

      .mobile-sidebar-overlay {
        position: fixed;
        top: 0;
        left: 0;
        right: 0;
        bottom: 0;
        background: rgba(0, 0, 0, 0.3);
        z-index: 999;
      }

      .chat-area {
        flex: 1 1 100%;
        min-width: 0;
        width: 100%;
        max-width: 100%;
        margin: 0;
        position: relative;
        padding: 8px 6px 12px;
      }

      .mobile-sidebar-toggle {
        position: fixed;
        top: 12px;
        left: max(8px, env(safe-area-inset-left));
        z-index: 1001;
        width: 36px;
        height: 36px;
        box-sizing: border-box;
        display: flex;
        align-items: center;
        justify-content: center;
        background: #fff;
        border: 1px solid #e5e7eb;
        border-radius: 10px;
        box-shadow: 0 2px 8px rgba(0, 0, 0, 0.08);
        cursor: pointer;
        color: #6366f1;
        -webkit-tap-highlight-color: transparent;
        transition: left 0.3s ease;

        .mobile-sidebar-toggle-icon {
          width: 18px;
          height: 18px;
        }

        /* 会话栏展开时：跟 PC 端一样，贴到会话栏右侧（抽屉右缘），并与 agent 图标同高同行 */
        &.is-open {
          top: 16px;
          left: calc(min(78vw, 280px) - 44px);
        }
      }

      .mobile-new-chat {
        position: fixed;
        top: 12px;
        right: max(8px, env(safe-area-inset-right));
        z-index: 1001;
        width: 36px;
        height: 36px;
        box-sizing: border-box;
        display: flex;
        align-items: center;
        justify-content: center;
        background: #fff;
        border: 1px solid #e5e7eb;
        border-radius: 10px;
        box-shadow: 0 2px 8px rgba(0, 0, 0, 0.08);
        cursor: pointer;
        color: #6366f1;
        -webkit-tap-highlight-color: transparent;
        transition: opacity 0.15s ease, transform 0.15s ease, background 0.15s ease;

        svg {
          width: 18px;
          height: 18px;
        }

        &:active {
          transform: scale(0.94);
        }

        &:disabled {
          opacity: 0.6;
          cursor: not-allowed;
        }
      }

      .chat-content-width {
        width: 100%;
        max-width: none;
        padding: 0 6px;
        margin: 0 auto;
        box-sizing: border-box;
      }

      .chat-messages {
        padding: 56px 0 12px 0; /* 顶部留空避开菜单按钮，左右无额外边距 */
        font-size: 14px;
      }

      .message-item {
        font-size: 14px;

        .message-wrapper {
          max-width: 100%;
        }
      }

      .chat-input-container {
        padding: 4px 0 8px;
      }

      .chat-input-wrapper {
        padding: 4px 6px;
      }

      .input-action-bar {
        flex-wrap: nowrap;
        gap: 6px;
        margin-top: 4px;
        padding-top: 4px;
      }

      .btn-abort-wrap,
      .send-btn-redesign {
        padding: 8px 12px;
        font-size: 13px;
      }

      .knowledge-expanded-area {
        max-height: 50vh;
      }

      /* 回到底部：贴右侧，贴近消息区底边（与输入框之间仅小缝，避免原 52px 悬空） */
      .scroll-to-bottom-btn {
        left: auto;
        right: max(12px, env(safe-area-inset-right, 0px));
        transform: none;
        bottom: 10px;
        &:hover {
          transform: scale(1.05);
        }
        &:active {
          transform: scale(0.98);
        }
      }

      /* 输入框字号 ≥16px，减轻 iOS 聚焦时整页缩放；行高收紧使约两行占位更矮 */
      .chat-input-textarea ::v-deep .el-textarea__inner {
        font-size: 16px;
        line-height: 1.3;
        padding: 1px 0;
      }

      /* 侧栏智能体描述过长时滚动，避免占满抽屉 */
      .sidebar .agent-desc {
        max-height: 96px;
        overflow-y: auto;
        -webkit-overflow-scrolling: touch;
        text-align: left;
        font-size: 0.95em;
        line-height: 1.45;
      }

      /* 助手气泡内边距略减，底边略收，操作条更贴回复框 */
      .message-item.assistant .message-content .message-text.markdown-body {
        padding: 4px 14px 8px;
        overflow-x: auto;
        -webkit-overflow-scrolling: touch;
      }

      .message-item.assistant .think-block {
        .think-header {
          padding: 8px 12px 6px;
        }
        .think-content {
          padding: 8px 12px 2px;
          max-height: min(360px, 45vh);
        }
      }

      .message-item.assistant .task-steps-block {
        padding: 0 12px 2px;
      }

      .message-item.assistant .ref-cards-block {
        margin-top: 0;
      }
    }

    @media (max-width: 480px) {
      padding: 4px 4px 4px;
      padding-left: max(4px, env(safe-area-inset-left));
      padding-right: max(4px, env(safe-area-inset-right));
      padding-bottom: max(4px, env(safe-area-inset-bottom));

      .mobile-sidebar-toggle {
        top: max(8px, env(safe-area-inset-top));
        left: max(8px, env(safe-area-inset-left));
        width: 36px;
        height: 36px;

        i {
          font-size: 18px;
        }
      }

      .mobile-new-chat {
        top: max(8px, env(safe-area-inset-top));
        right: max(8px, env(safe-area-inset-right));
      }

      .chat-area {
        padding: 6px 4px 12px;
      }

      .chat-content-width {
        padding: 0 4px;
      }

      .chat-messages {
        padding-top: 50px; /* 小屏菜单 36px，略小留空 */
      }

      .chat-input-container {
        padding-bottom: max(12px, env(safe-area-inset-bottom));
      }

      .scroll-to-bottom-btn {
        left: auto;
        right: max(10px, env(safe-area-inset-right, 0px));
        transform: none;
        bottom: 8px;
        &:hover {
          transform: scale(1.05);
        }
        &:active {
          transform: scale(0.98);
        }
      }
    }
  }
}

.sidebar {
  flex: 0 0 var(--sidebar-w, 260px);
  width: var(--sidebar-w, 260px);
  min-width: 0;
  background: #f8fafc;
  position: relative;
  border-radius: 12px;
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.08);
  display: flex;
  flex-direction: column;
  padding: 16px;
  margin-right: 0; /* 右间隔改由 .sidebar-resizer 提供，便于拖拽 */
  overflow: hidden;
  transition:
    flex-basis 0.22s ease,
    width 0.22s ease,
    margin 0.22s ease,
    padding 0.18s ease,
    opacity 0.18s ease;
}

.agent-chat-page.session-sidebar-collapsed:not(.is-compact-layout) .sidebar {
  width: 68px;
  flex-basis: 68px;
  padding: 12px 10px;
  margin-right: 0;
  border-radius: 0;
  box-shadow: none;

  .sidebar-header {
    flex-direction: column;
    align-items: center;
    gap: 0;
    margin-bottom: 12px;
    padding-bottom: 0;
    padding-right: 0;
    border-bottom: none;

    .sidebar-agent {
      flex-direction: column;
      align-items: center;
      gap: 0;

      .agent-name {
        display: none;
      }
    }
  }

  .btn-new-chat {
    order: 2;
    align-self: center;
    width: 40px;
    height: 40px;
    padding: 0;
    justify-content: center;
    margin-bottom: 10px;

    .btn-new-chat-label {
      display: none;
    }
  }

  .sidebar-toggle-btn {
    position: static;
    order: 3;
    align-self: center;
    width: 40px;
    height: 40px;
  }

  .agent-desc {
    display: none;
  }

  .session-list-wrap {
    display: none;
  }

  .sidebar-footer-logout {
    display: none;
  }
}

.public-access-denied {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  min-height: 100%;
  min-height: 100dvh;
  box-sizing: border-box;
  padding: 24px;
  padding-top: max(24px, env(safe-area-inset-top));
  padding-bottom: max(24px, env(safe-area-inset-bottom));
  padding-left: max(24px, env(safe-area-inset-left));
  padding-right: max(24px, env(safe-area-inset-right));
  background: #f7f8fa;
  -webkit-overflow-scrolling: touch;
}

.public-access-denied-card {
  width: 100%;
  max-width: 420px;
  text-align: center;
  padding: 40px 32px;
  background: #fff;
  border-radius: 12px;
  box-shadow: 0 4px 24px rgba(15, 23, 42, 0.06);
  box-sizing: border-box;
}

.public-access-denied-icon {
  font-size: 48px;
  color: #e6a23c;
  margin-bottom: 12px;
  line-height: 1;
}

.public-access-denied-title {
  margin: 0 0 8px;
  font-size: 20px;
  font-weight: 600;
  color: #303133;
}

.public-access-denied-msg {
  margin: 0 0 24px;
  font-size: 14px;
  line-height: 1.6;
  color: #606266;
  word-break: break-word;
  overflow-wrap: anywhere;
}

.public-access-denied-actions {
  display: flex;
  justify-content: center;

  .el-button {
    min-height: 40px;
    min-width: 140px;
  }
}

@media (max-width: 768px) {
  .agent-chat-page.is-public-page.is-access-denied {
    padding: 0;
  }

  .public-access-denied {
    padding: 16px;
    padding-top: max(16px, env(safe-area-inset-top));
    padding-bottom: max(16px, env(safe-area-inset-bottom));
    padding-left: max(16px, env(safe-area-inset-left));
    padding-right: max(16px, env(safe-area-inset-right));
  }

  .public-access-denied-card {
    padding: 32px 20px;
    border-radius: 10px;
    box-shadow: none;
    border: 1px solid #ebeef5;
  }

  .public-access-denied-icon {
    font-size: 40px;
  }

  .public-access-denied-title {
    font-size: 18px;
  }

  .public-access-denied-msg {
    font-size: 13px;
    margin-bottom: 20px;
  }

  .public-access-denied-actions {
    width: 100%;

    .el-button {
      width: 100%;
      min-width: 0;
    }
  }
}

/* 管理端窄屏（≤992px）：会话侧栏改抽屉，避免与平台导航叠加挤压聊天区 */
.agent-chat-page.is-compact-layout:not(.is-public-page) {
  padding: 12px 16px;

  .mobile-sidebar-toggle {
    display: flex;
    position: fixed;
    top: 12px;
    left: 12px;
    z-index: 1001;
    width: 36px;
    height: 36px;
    box-sizing: border-box;
    align-items: center;
    justify-content: center;
    background: #fff;
    border: 1px solid #e5e7eb;
    border-radius: 10px;
    box-shadow: 0 2px 8px rgba(0, 0, 0, 0.08);
    cursor: pointer;
    color: #6366f1;
    -webkit-tap-highlight-color: transparent;
    transition: left 0.3s ease;

    .mobile-sidebar-toggle-icon {
      width: 18px;
      height: 18px;
    }

    /* 会话栏展开时：跟 PC 端一样，贴到会话栏右侧（抽屉右缘），并与 agent 图标同高同行 */
    &.is-open {
      top: 16px;
      left: calc(min(78vw, 280px) - 44px);
    }
  }

  .mobile-new-chat {
    display: flex;
    position: fixed;
    top: 12px;
    right: 12px;
    z-index: 1001;
    width: 36px;
    height: 36px;
    box-sizing: border-box;
    align-items: center;
    justify-content: center;
    background: #fff;
    border: 1px solid #e5e7eb;
    border-radius: 10px;
    box-shadow: 0 2px 8px rgba(0, 0, 0, 0.08);
    cursor: pointer;
    color: #6366f1;
    -webkit-tap-highlight-color: transparent;
    transition: opacity 0.15s ease, transform 0.15s ease, background 0.15s ease;

    svg {
      width: 18px;
      height: 18px;
    }

    &:active {
      transform: scale(0.94);
    }

    &:disabled {
      opacity: 0.6;
      cursor: not-allowed;
    }
  }

  .mobile-sidebar-overlay {
    position: fixed;
    top: 0;
    left: 0;
    right: 0;
    bottom: 0;
    background: rgba(0, 0, 0, 0.3);
    z-index: 999;
  }

  .sidebar {
    position: fixed;
    top: 0;
    left: 0;
    bottom: 0;
    z-index: 1000;
    width: 78%;
    max-width: 280px;
    margin: 0;
    border-radius: 0 12px 12px 0;
    box-shadow: 4px 0 20px rgba(0, 0, 0, 0.15);
    transform: translateX(-100%);
    transition: transform 0.3s ease;

    &.mobile-visible {
      transform: translateX(0);
    }

    .sidebar-header {
      /* 与 PC 端一致：右侧开关贴会话栏右缘，保留右内边距让位 */
      padding-right: 42px;
      padding-left: 0;
    }
  }

  .chat-area {
    flex: 1 1 100%;
    min-width: 0;
    width: 100%;
    max-width: 100%;
    position: relative;
  }

  .chat-content-width {
    width: 100%;
    max-width: none;
  }

  .chat-messages {
    padding-top: 56px;
  }
}

.agent-chat-page:not(.is-compact-layout):not(.is-public-page) {
  .mobile-sidebar-toggle {
    display: none;
  }
}

/* 电脑端铺满：去掉页面外留白与卡片圆角/阴影，会话栏与问答区顶到屏幕边缘（≤992px 管理端抽屉、移动端不受影响） */
@media (min-width: 993px) {
  .agent-chat-page,
  .agent-chat-page.is-public-page {
    padding: 0;
  }

  .agent-chat-page .sidebar {
    border-radius: 0;
    margin-right: 0;
    box-shadow: none;
    border-right: 1px solid rgba(15, 23, 42, 0.06);
  }

  .agent-chat-page .chat-area {
    border-radius: 0;
    box-shadow: none;
  }
}

.sidebar-header {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
  padding-bottom: 12px;
  padding-right: 42px;

  .sidebar-agent {
    display: flex;
    align-items: center;
    gap: 10px;
    min-width: 0;
    flex: 1;

    .agent-icon {
      width: 36px;
      height: 36px;
      flex-shrink: 0;
      border-radius: 10px;
      background: linear-gradient(135deg, #a78bfa 0%, #6d28d9 100%);
      display: flex;
      align-items: center;
      justify-content: center;
      box-shadow: 0 2px 8px rgba(109, 40, 217, 0.3);

      svg {
        width: 22px;
        height: 22px;
      }

      .agent-icon-img {
        width: 100%;
        height: 100%;
        object-fit: contain;
        border-radius: 10px;
        background: rgba(255, 255, 255, 0.92);
        padding: 2px;
        box-sizing: border-box;
        display: block;
      }
    }

    .agent-name {
      min-width: 0;
      font-size: 15px;
      font-weight: 700;
      color: #111827;
      line-height: 1.4;
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
    }
  }
}

.btn-new-chat {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  width: 100%;
  height: 40px;
  padding: 0 12px;
  margin-bottom: 12px;
  border: 1px solid #e5e7eb;
  border-radius: 12px;
  background: #ffffff;
  color: #374151;
  font-size: 14px;
  font-weight: 500;
  cursor: pointer;
  box-shadow: 0 3px 10px rgba(15, 23, 42, 0.06);
  transition: background 0.15s ease, border-color 0.15s ease, box-shadow 0.15s ease, transform 0.15s ease;
  -webkit-tap-highlight-color: transparent;
  box-sizing: border-box;

  .btn-new-chat-icon {
    width: 18px;
    height: 18px;
    flex-shrink: 0;
    border-radius: 50%;
    background: linear-gradient(135deg, #6366f1 0%, #8b5cf6 100%);
    color: #fff;
    box-shadow: inset 0 0 0 1px rgba(255, 255, 255, 0.18);
  }

  .btn-new-chat-label {
    line-height: 1;
  }

  &:hover {
    background: rgba(15, 23, 42, 0.04);
    border-color: #d1d5db;
    box-shadow: 0 6px 16px rgba(15, 23, 42, 0.08);
    transform: translateY(-1px);
  }

  &:disabled {
    opacity: 0.6;
    cursor: not-allowed;
  }
}

.sidebar-toggle-btn {
  position: absolute;
  top: 17px;
  right: 12px;
  width: 32px;
  height: 32px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 8px;
  border: none;
  background: rgba(15, 23, 42, 0.06);
  color: #334155;
  cursor: pointer;
  transition: background 0.15s ease, color 0.15s ease;
  -webkit-tap-highlight-color: transparent;

  .sidebar-toggle-icon {
    width: 18px;
    height: 18px;
  }

  &:hover {
    background: rgba(15, 23, 42, 0.1);
  }
}

/* 智能体描述：头部一行放不下，挪到头下、左对齐、最多两行 */
.agent-desc {
  font-size: 12px;
  color: #6b7280;
  line-height: 1.5;
  margin-bottom: 12px;
  word-break: break-word;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.session-list-wrap {
  flex: 1;
  display: flex;
  flex-direction: column;
  min-height: 0;
}

.sidebar-footer-logout {
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  justify-content: center;
  align-items: center;
  gap: 10px;
  padding: 12px 8px 6px;
  margin-top: auto;
  border-top: 1px solid #f1f5f9;
}

.sidebar-footer-user {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  width: 100%;
  min-width: 0;
  font-size: 13px;
  font-weight: 500;
  color: #475569;
  line-height: 1.3;

  .el-icon-user {
    flex-shrink: 0;
    font-size: 14px;
    color: #94a3b8;
  }
}

.sidebar-publish-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  width: 100%;
  height: 38px;
  padding: 0 12px;
  border: 1px solid #c7d2fe;
  border-radius: 10px;
  background: linear-gradient(145deg, #eef2ff 0%, #f5f3ff 100%);
  color: #4f46e5;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  transition: background 0.2s ease, border-color 0.2s ease, color 0.2s ease;
  -webkit-tap-highlight-color: transparent;

  &:hover {
    background: linear-gradient(145deg, #e0e7ff 0%, #ede9fe 100%);
    border-color: #a5b4fc;
  }
}

.sidebar-publish-btn__icon {
  flex-shrink: 0;
}

.sidebar-publish-btn__text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sidebar-footer-user-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  text-align: center;
  max-width: 100%;
}

.sidebar-logout-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  padding: 0;
  border: 1px solid #c7d2fe;
  border-radius: 12px;
  background: linear-gradient(145deg, #eef2ff 0%, #f5f3ff 100%);
  color: #6366f1;
  cursor: pointer;
  transition: background 0.2s ease, border-color 0.2s ease, color 0.2s ease;
  -webkit-tap-highlight-color: transparent;

  i {
    font-size: 20px;
  }

  &:hover {
    background: linear-gradient(145deg, #e0e7ff 0%, #ede9fe 100%);
    border-color: #a5b4fc;
    color: #4f46e5;
  }

  &:active {
    transform: scale(0.98);
  }
}

.session-list {
  flex: 1;
  overflow-y: auto;
  padding-right: 4px;
  margin-top: 4px;

  &::-webkit-scrollbar {
    width: 6px;
  }
  &::-webkit-scrollbar-track {
    background: transparent;
  }
  &::-webkit-scrollbar-thumb {
    background: transparent;
    border-radius: 3px;
    transition: background 0.35s ease;
  }
  // macOS 风格：滚动时显示滚动条，停止后淡出
  &.is-scrolling::-webkit-scrollbar-thumb {
    background: #d1d5db;
    &:hover {
      background: #9ca3af;
    }
  }
}

.session-group {
  margin-bottom: 14px;

  &:last-child {
    margin-bottom: 2px;
  }

  .session-group-label {
    display: flex;
    align-items: center;
    gap: 4px;
    padding: 8px 6px 4px;
    font-size: 12px;
    font-weight: 600;
    color: #9ca3af;
    letter-spacing: 0.02em;

    &::before {
      content: '';
      width: 3px;
      height: 10px;
      border-radius: 2px;
      background: #e5e7eb;
    }
  }
}

.session-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 5px 8px;
  border-radius: 8px;
  cursor: pointer;
  font-size: 14px;
  color: #374151;
  margin-bottom: 2px;
  transition: background 0.2s ease, box-shadow 0.2s ease;
  position: relative;
  box-sizing: border-box;

  &:hover {
    background: #f1f5f9;
  }

  &.active {
    color: #312e81;
    background: #eef2ff;
    box-shadow: inset 0 0 0 1px #c7d2fe, 0 1px 3px rgba(99, 102, 241, 0.12);

    .session-title {
      font-weight: 600;
      color: #312e81;
    }
  }

  .session-item-body {
    flex: 1;
    min-width: 0;
    display: flex;
    flex-direction: column;
    justify-content: center;
    gap: 4px;
  }

  .session-item-row {
    display: flex;
    align-items: center;
    min-width: 0;
  }

  .session-item-row--head {
    gap: 4px;
  }

  .session-title-wrap {
    flex: 1;
    min-width: 0;
    display: flex;
    align-items: center;
    gap: 5px;
  }

  .session-title {
    flex: 1;
    min-width: 0;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
    line-height: 1.35;
    font-size: 13px;
    font-weight: 500;
  }

  .session-item-actions {
    flex-shrink: 0;
    display: flex;
    align-items: center;
    gap: 0;
    margin: -2px -2px -2px 0;

    .session-action-btn {
      width: 26px;
      height: 26px;
      display: inline-flex;
      align-items: center;
      justify-content: center;
      border-radius: 6px;
      color: #64748b;
      cursor: pointer;
      transition: background 0.15s ease, color 0.15s ease;
      -webkit-tap-highlight-color: transparent;

      i { font-size: 13px; }
      &:hover {
        background: rgba(226, 232, 240, 0.9);
        color: #475569;
      }
      &.session-action-delete:hover {
        background: #fee2e2;
        color: #dc2626;
      }

      &.session-action-more {
        .session-action-more__icon {
          width: 14px;
          height: 14px;
          display: block;
          flex-shrink: 0;
        }
      }
    }
  }

  .session-streaming-dot {
    flex-shrink: 0;
    width: 6px;
    height: 6px;
    border-radius: 50%;
    background: #ef4444;
    animation: session-dot-pulse 1.2s ease-in-out infinite;
  }

  @media (min-width: 769px) {
    .session-item-actions {
      opacity: 0;
      transition: opacity 0.2s ease;
    }

    &:hover .session-item-actions {
      opacity: 1;
    }
  }

  @media (max-width: 768px) {
    padding: 4px 8px;
    gap: 6px;
    margin-bottom: 2px;
    border-radius: 8px;

    .session-item-body {
      gap: 2px;
    }

    .session-title {
      font-size: 13px;
      line-height: 1.25;
    }

    .session-item-actions {
      opacity: 1;
      margin: 0;
    }

    .session-action-btn {
      width: 26px;
      height: 26px;
      min-width: 26px;
      min-height: 26px;

      i {
        font-size: 13px;
      }
    }
  }
}

@keyframes session-dot-pulse {
  0%, 100% { opacity: 1; transform: scale(1); }
  50% { opacity: 0.7; transform: scale(1.1); }
}

.session-empty {
  text-align: center;
  padding: 28px 16px;
  margin-top: 12px;

  .session-empty-icon {
    font-size: 36px;
    margin-bottom: 12px;
    opacity: 0.6;
  }

  .session-empty-text {
    font-size: 14px;
    color: #64748b;
    font-weight: 500;
    margin-bottom: 6px;
  }

  .session-empty-hint {
    font-size: 12px;
    color: #94a3b8;
    line-height: 1.5;
  }
}

.chat-area {
  flex: 1;
  /* 必须 min-width:0：行内 flex 子项默认 min-width:auto，会被消息里最宽的图片/代码块/长词撑住，
     无法让位给参考面板 → 面板被挤出视口右侧，内容与「关闭/新标签」按钮被裁。设 0 才能随面板开合伸缩 */
  min-width: 0;
  display: flex;
  flex-direction: column;
  position: relative;
  background: #ffffff;
  border-radius: 12px;
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.08);
  padding: 10px 20px 12px;
  box-sizing: border-box;
  min-height: 0;
}

/* 三栏之间的垂直拖拽分隔条：桌面端显示，仅一条普通细线（无悬停/拖拽变色，保持干净） */
.pane-resizer {
  flex: 0 0 8px;
  align-self: stretch;
  position: relative;
  cursor: col-resize;
  z-index: 6;
  user-select: none;
  -webkit-user-select: none;
  touch-action: none;

  /* 细线：绝对居中 1px，普通浅灰，无任何样式变化 */
  &::before {
    content: '';
    position: absolute;
    top: 0;
    bottom: 0;
    left: 50%;
    transform: translateX(-50%);
    width: 1px;
    background: #e5e7eb;
    pointer-events: none;
  }
}

/* 拖拽过程中关闭被拖元素的宽度过渡，避免「追光标」造成的来回跳动 */
.agent-chat-page.is-resizing {
  .sidebar,
  .chat-main,
  .ref-panel {
    transition: none !important;
  }
  /* 面板提升为独立合成层，降低拖拽时重绘开销 */
  .ref-panel {
    will-change: width;
  }
}

/* 拖拽引导线：仅一条跟随光标的竖线（dragMode 非空时显示）；只改 transform，不触发布局回流，故拖拽顺滑 */
.resize-guide {
  position: absolute;
  top: 0;
  bottom: 0;
  left: 0;
  width: 1px;
  background: #6d28d9;
  box-shadow: 0 0 6px rgba(109, 40, 217, 0.4);
  z-index: 60;
  pointer-events: none;
  will-change: transform;
}

/* 聊天内容列：默认单列铺满；参考面板是其右侧“兄弟”（见 .ref-panel），由面板宽度/分隔条占位 */
.chat-main {
  flex: 1 1 0;
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  position: relative;
}

/* 参考文献右侧内联面板（豆包式）：行布局下作为聊天列的右侧兄弟，宽度由 --ref-panel-w 控制（可拖拽） */
.ref-panel {
  flex: 0 0 auto;
  width: var(--ref-panel-w, 440px);
  min-width: 0;
  display: flex;
  flex-direction: column;
  background: #ffffff;
  border-left: 1px solid #edf1f6;
  border-radius: 0 12px 12px 0;
  box-shadow: -6px 0 20px rgba(15, 23, 42, 0.06);
  overflow: hidden;
  z-index: 12;

  .ref-panel-header {
    flex-shrink: 0;
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
    /* 顶部内边距比底部多 10px：把标签行整体下压，使其下边框与左侧
       「智能体名称的下划线」对齐；底色 #fafbff 从顶部一直铺到下边框，不出现白条 */
    padding: 14px 12px 10px;
    border-bottom: 1px solid #eef2f6;
    background: #fafbff;

    /* 标签栏：横向可滚动，默认隐藏滚动条 */
    .ref-panel-tabs {
      flex: 1;
      min-width: 0;
      display: flex;
      align-items: center;
      gap: 4px;
      overflow-x: auto;
      scrollbar-width: none;
      &::-webkit-scrollbar {
        display: none;
      }
    }

    .ref-panel-tab {
      flex-shrink: 0;
      max-width: 160px;
      display: inline-flex;
      align-items: center;
      gap: 6px;
      padding: 4px 6px 4px 10px;
      border-radius: 6px;
      background: transparent;
      border: none;
      color: #6b7280;
      cursor: pointer;
      font-size: 12px;
      line-height: 1;
      transition: background 0.15s, color 0.15s;

      .ref-panel-tab-title {
        max-width: 108px;
        white-space: nowrap;
        overflow: hidden;
        text-overflow: ellipsis;
      }

      .ref-panel-tab-close {
        width: 16px;
        height: 16px;
        flex-shrink: 0;
        display: inline-flex;
        align-items: center;
        justify-content: center;
        border-radius: 4px;
        color: #9ca3af;
        svg {
          width: 9px;
          height: 9px;
        }
        &:hover {
          background: #e5e7eb;
          color: #4b5563;
        }
      }

      &:hover {
        background: #f3f4f6;
      }
      &.active {
        background: #eef2ff;
        color: #4f46e5;
        .ref-panel-tab-close {
          color: #818cf8;
        }
      }
    }

    .ref-panel-header-actions {
      flex-shrink: 0;
      display: flex;
      align-items: center;
      gap: 4px;
    }

    .ref-panel-action {
      width: 26px;
      height: 26px;
      padding: 0;
      display: inline-flex;
      align-items: center;
      justify-content: center;
      background: transparent;
      border: none;
      border-radius: 6px;
      color: #6b7280;
      cursor: pointer;
      transition: background 0.15s, color 0.15s;

      svg {
        width: 15px;
        height: 15px;
      }
      &:hover {
        background: #eef2f7;
        color: #374151;
      }
      &--close:hover {
        background: #fee2e2;
        color: #dc2626;
      }
    }
  }

  .ref-panel-body {
    flex: 1;
    min-height: 0;
    overflow: hidden;

    .ref-panel-iframe {
      width: 100%;
      height: 100%;
      border: none;
      display: block;
      background: #ffffff;
    }
  }
}

/* 面板淡入/淡出：仅透明度过渡，不做水平位移。
   位移(translateX)会在进场瞬间把面板推到右侧内边距之外，造成视觉错位与裁切（按钮/内容“未显示”）——去掉。 */
.ref-panel-slide-enter-active,
.ref-panel-slide-leave-active {
  transition: opacity 0.24s ease;
}
.ref-panel-slide-enter,
.ref-panel-slide-leave-to {
  opacity: 0;
}


.chat-area--skill-panel {
  padding: 0;
  overflow: hidden;

  .ps-main-body {
    flex: 1 1 0%;
    min-height: 0;
    height: 100%;
    overflow: auto;
    padding: 8px 20px 20px;
    box-sizing: border-box;
  }

  .ps-main-body--fill {
    overflow: hidden;
    display: flex;
    flex-direction: column;
    padding: 8px 20px 20px;
    box-sizing: border-box;
  }
}

/* 统一宽度包裹层：聊天记录与输入框同宽、居中展示 */
.chat-content-width {
  position: relative;
  width: 100%;
  max-width: 960px;
  margin: 0 auto;
  padding: 0 16px;
  flex: 1;
  display: flex;
  flex-direction: column;
  min-height: 0;
  min-width: 0; /* 随 .chat-area 一起可收缩；内部 .chat-messages-wrap 已 overflow:hidden，超宽内容被裁而不会把面板挤出视口 */
  box-sizing: border-box;

}

/* 聊天区正文行：左侧对话目录 + 居中消息列（桌面端）；目录让位后消息列仍由 .chat-content-width 的 max-width/margin 居中 */
/* 对话目录：最左侧居中悬浮层，纯覆盖不占布局。默认不可见；鼠标移到最左侧竖直热区才浮现。
   每组问答一条小横线（最多同时可见约 10 条），悬停某条显示「问题 + 三行答案」预览 */
.chat-toc {
  position: absolute;
  /* .chat-toc 是 .chat-main 的子元素，其 left:0 是「聊天内容区」左缘（=卡片左缘 + 20px 内边距）。
     这里左移 20px，让线条贴到聊天卡片的最左缘 / 左侧分割线。 */
  left: -15px;
  top: 50%;
  transform: translateY(-50%);
  z-index: 13;
  /* 常驻细黑线：无边框、无阴影、无底板背景，仅一排短横线 */
  user-select: none;

  .chat-toc-list {
    display: flex;
    flex-direction: column;
    gap: 3px;
    max-height: 107px; /* 每条 2px + 上下 3px 点击区 ≈ 8px，间距 3px → 10 条 */
    overflow-y: auto;
    scrollbar-width: none;
    -ms-overflow-style: none;
    &::-webkit-scrollbar { display: none; }
  }

  .chat-toc-item {
    display: flex;
    align-items: center;
    cursor: pointer;
    background: transparent;
    border: none;
    padding: 3px 0; /* 加宽点击区域，便于命中 */
    height: 2px;

    .chat-toc-line {
      width: 8px;
      height: 2px;
      border-radius: 1px;
      background: #d1d5db; /* 未选中：浅灰 */
      transition: width .15s ease, background .15s ease;
    }

    &:hover .chat-toc-line { width: 11px; background: #9ca3af; }

    &.is-active .chat-toc-line {
      width: 11px;
      background: #6b7280; /* 选中：灰色 */
    }
  }

  .chat-toc-tip {
    position: absolute;
    left: 100%;
    top: 0;
    margin-left: 10px;
    width: min(300px, 70vw);
    max-height: 220px;
    overflow: hidden;
    background: #ffffff;
    border: 1px solid #eef2f6;
    border-radius: 10px;
    box-shadow: 0 8px 30px rgba(15, 23, 42, .16);
    padding: 10px 12px;
    box-sizing: border-box;
    text-align: left;
    user-select: none;

    .chat-toc-tip-q {
      font-size: 13px;
      font-weight: 600;
      color: #111827;
      line-height: 1.4;
      margin-bottom: 6px;
      word-break: break-word;
      display: -webkit-box;
      -webkit-line-clamp: 2;
      -webkit-box-orient: vertical;
      overflow: hidden;
    }
    .chat-toc-tip-a {
      font-size: 12px;
      color: #4b5563;
      line-height: 1.5;
      word-break: break-word;
      display: -webkit-box;
      -webkit-line-clamp: 3;
      -webkit-box-orient: vertical;
      overflow: hidden;
    }
  }
}

/* 目录预览浮层过渡 */
.toc-tip-fade-enter-active,
.toc-tip-fade-leave-active { transition: opacity .15s ease, transform .15s ease; }
.toc-tip-fade-enter,
.toc-tip-fade-leave-to {
  opacity: 0;
  transform: translateX(-4px);
}

.chat-session-header {
  flex-shrink: 0;
  text-align: center;
  margin: 0 -20px 2px;
  padding: 3px 20px 6px;
  border-bottom: 1px solid #eef2f6;

  .chat-session-title {
    font-size: 13px;
    font-weight: 600;
    color: #111827;
    line-height: 1.2;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }

  .chat-session-hint {
    margin-top: 1px;
    font-size: 11px;
    color: #9ca3af;
    line-height: 1.3;
  }

  .chat-session-mode {
    display: inline-flex;
    align-items: center;
    margin-top: 4px;
    padding: 0 8px;
    height: 18px;
    border-radius: 9px;
    background: #f3f4f6;
    color: #6b7280;
    font-size: 11px;
    line-height: 18px;

    &.is-work {
      background: #ecfdf5;
      color: #059669;
    }

    &.is-schedule {
      background: #f0edff;
      color: #5146d4;
    }

    &.is-schedule-work {
      background: #eef2ff;
      color: #3730a3;
    }
  }
}

@media (max-width: 768px) {
  .is-public-page .chat-session-header {
    margin: 0 -6px 2px;
    padding: 3px 6px 6px;
  }
}

.chat-messages {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 4px 0 12px;
  width: 100%;
  box-sizing: border-box;

  // 隐藏滚动条但保持滚动功能
  scrollbar-width: none; // Firefox
  -ms-overflow-style: none; // IE 10+

  &::-webkit-scrollbar {
    display: none; // Chrome, Safari, Opera
  }

  /* 会话切换 loading 已由绝对定位遮罩覆盖，勿再 opacity:0，否则一旦 sessionSwitchLoading 未复位整条消息区会「全空」 */
  &.is-loading {
    pointer-events: none;
  }
}

.load-more-trigger {
  padding: 12px 16px;
  text-align: center;
  color: #909399;
  font-size: 13px;
  .load-more-text { display: inline-flex; align-items: center; gap: 6px; }
}

.chat-messages-wrap {
  flex: 1;
  min-width: 0;
  /* 列 flex 子项默认 min-height:auto，移动端视口矮时中间区无法收缩，内部 .chat-messages 得不到有限高度 → 滚动/内容异常；桌面往往不明显 */
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  position: relative;
}

.scroll-to-bottom-btn {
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
  box-shadow: 0 2px 12px rgba(0, 0, 0, 0.12), 0 0 0 1px rgba(99, 102, 241, 0.18);
  color: #6366f1;
  cursor: pointer;
  transition: box-shadow 0.2s, transform 0.2s, color 0.2s;
  outline: none;
  .scroll-to-bottom-icon {
    width: 18px;
    height: 18px;
  }
  &:hover {
    box-shadow: 0 4px 16px rgba(99, 102, 241, 0.28), 0 0 0 1px rgba(99, 102, 241, 0.32);
    color: #4f46e5;
    transform: translateX(-50%) scale(1.05);
  }
  &:active { transform: translateX(-50%) scale(0.98); }
}

.scroll-btn-fade-enter-active,
.scroll-btn-fade-leave-active {
  transition: opacity 0.2s;
}
.scroll-btn-fade-enter,
.scroll-btn-fade-leave-to {
  opacity: 0;
}

.session-switch-loading {
  position: absolute;
  inset: 0;
  z-index: 10;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 14px;
  background: rgba(255, 255, 255, 0.96);
  backdrop-filter: blur(8px);
}

.session-switch-spinner {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  .spinner-dot {
    width: 8px;
    height: 8px;
    border-radius: 50%;
    background: linear-gradient(135deg, #3b82f6, #8b5cf6);
    animation: session-switch-bounce 0.6s ease-in-out infinite;
    &:nth-child(1) { animation-delay: 0s; }
    &:nth-child(2) { animation-delay: 0.15s; }
    &:nth-child(3) { animation-delay: 0.3s; }
  }
}

.session-switch-text {
  font-size: 13px;
  color: #6b7280;
  letter-spacing: 0.5px;
}

@keyframes session-switch-bounce {
  0%, 80%, 100% { transform: scale(0.6); opacity: 0.5; }
  40% { transform: scale(1); opacity: 1; }
}

.session-switch-fade-enter-active,
.session-switch-fade-leave-active {
  transition: opacity 0.2s ease;
}
.session-switch-fade-enter,
.session-switch-fade-leave-to {
  opacity: 0;
}

.message-item {
  display: flex;
  align-items: flex-start;
  margin-bottom: 20px;
  transition: background 0.15s;
  position: relative;

  /* 仅用户消息操作栏随 hover 显示；助手操作栏单独常驻可见，避免与 assistant-actions 规则冲突 */
  &:hover {
    .message-actions.user-actions {
      opacity: 1;
    }
  }

  &.user {
    flex-direction: row-reverse;
    justify-content: flex-end;

    .message-wrapper {
      align-items: flex-end;
    }

    .message-content {
      margin-left: auto;
      margin-right: 0;
    }
  }

  &.assistant {
    .message-wrapper {
      align-items: flex-start;
    }

    .message-content {
      margin-left: 0;
      margin-right: auto;
    }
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

  // 参考文献链接样式
  .reference-link {
    color: #3b82f6;
    text-decoration: none;
    cursor: pointer;
    border-bottom: 1px solid transparent;
    transition: all 0.2s ease;
    
    &:hover {
      color: #2563eb;
      border-bottom-color: #2563eb;
      text-decoration: none;
    }
    
    &:active {
      color: #1d4ed8;
    }
  }

  .message-text {
    font-size: 14px;
    line-height: 1.5;
  }
}

.user-msg-att-preview {
  margin-top: 6px;
  width: 100%;
}

.message-item.user .message-content {
  background: #f3f4f6;
  border: 1px solid #e5e7eb;
  border-radius: 16px 16px 4px 16px;
  margin-left: auto;
  margin-right: 0;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.04);

  // 参考文献链接样式
  .reference-link {
    color: #3b82f6;
    text-decoration: none;
    cursor: pointer;
    border-bottom: 1px solid transparent;
    transition: all 0.2s ease;

    &:hover {
      color: #2563eb;
      border-bottom-color: #2563eb;
      text-decoration: none;
    }

    &:active {
      color: #1d4ed8;
    }
  }

  .message-text {
    color: #111827;
  }
}

.message-item.assistant .message-content {
  background: transparent;
  border-radius: 0;
  padding: 0;
  width: 100%;
  max-width: 100%;
  min-width: 0;

  // AI 回复内容区：无边框、无背景，仅保留排版（横向滚动条仅加在图表/表格/图片容器上）
  .message-text.markdown-body {
    width: 100%;
    padding: 4px 18px 10px;
    font-size: 16px;
    line-height: 1.7;
    color: #334155;
    // 正文段落节奏：比全局 12px 收紧一点，避免与思考区/参考区之间显得过空
    & >>> p {
      margin: 0 0 10px 0;
      &:first-child { margin-top: 0; }
      &:last-child { margin-bottom: 0; }
    }
    & >>> ul, & >>> ol {
      margin: 10px 0 12px 0;
    }
  }

  .reference-link {
    color: #6366f1;
    text-decoration: none;
    cursor: pointer;
    border-bottom: 1px solid transparent;
    transition: all 0.2s ease;
    
    &:hover {
      color: #4f46e5;
      border-bottom-color: #4f46e5;
      text-decoration: none;
    }
    
    &:active {
      color: #4338ca;
    }
  }

  .message-text {
    width: 100%;
  }
}

.thinking .message-content {
  background: transparent;
  padding: 0;
}

// 思考区块：与正文一致，无边框、无背景
.think-block {
  margin-bottom: 2px;
  overflow: hidden;
  .think-header {
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 8px 16px 6px;
    cursor: pointer;
    font-size: 13px;
    color: #475569;
    user-select: none;
    transition: background 0.18s ease, box-shadow 0.18s ease;
    &:hover {
      background: transparent;
    }
    .think-header-main {
      display: inline-flex;
      align-items: center;
      gap: 8px;
      min-width: 0;
    }
    .think-header-icon {
      flex-shrink: 0;
      font-size: 15px;
      color: #6366f1;
      opacity: 0.92;
    }
    .think-header-text {
      font-weight: 600;
      letter-spacing: 0.02em;
      color: #64748b;
    }
    /* 思考中：文字轻微闪动，替代原来的展开/折叠箭头作为「正在思考」的动态提示 */
    &.think-header--thinking .think-header-text {
      animation: think-text-flicker 1.2s ease-in-out infinite;
    }
  }
  .think-content {
    padding: 8px 18px 2px;
    font-size: 15px;
    color: #64748b;
    line-height: 1.65;
    max-height: 360px;
    overflow-y: auto;
    -webkit-overflow-scrolling: touch;
    scrollbar-width: thin;
    scrollbar-color: #cbd5e1 transparent;
    &::-webkit-scrollbar {
      width: 6px;
    }
    &::-webkit-scrollbar-track {
      background: transparent;
    }
    &::-webkit-scrollbar-thumb {
      background: #cbd5e1;
      border-radius: 3px;
    }
    & >>> p { margin: 0 0 8px 0; }
    & >>> p:last-child { margin-bottom: 0; }
    /* 思考内容整体用次级浅灰，与正文深灰区分；标题同步成同一浅灰，避免被全局 .markdown-body 染成近黑 */
    &.markdown-body >>> h1,
    &.markdown-body >>> h2,
    &.markdown-body >>> h3,
    &.markdown-body >>> h4,
    &.markdown-body >>> h5,
    &.markdown-body >>> h6 {
      color: #64748b;
    }
    & >>> code {
      background: #e2e8f0;
      color: #4338ca;
      padding: 2px 6px;
      border-radius: 4px;
      font-size: 12px;
    }
    & >>> pre {
      background: #f1f5f9;
      border: 1px solid #e2e8f0;
      border-radius: 8px;
      padding: 10px 12px;
      overflow-x: auto;
    }
    & >>> pre code {
      background: transparent;
      color: #334155;
      padding: 0;
    }
  }
  /* 思考内容展开/折叠动画：max-height + 淡入 + 轻微上移 */
  .think-expand-enter-active,
  .think-expand-leave-active {
    overflow: hidden;
    transition: max-height 0.28s ease, opacity 0.22s ease, transform 0.22s ease;
  }
  .think-expand-enter,
  .think-expand-leave-to {
    max-height: 0;
    opacity: 0;
    transform: translateY(-4px);
  }
}

/* 思考中文字闪动：轻微 「呼吸」式明暗，视觉上像持续在思考 */
@keyframes think-text-flicker {
  0%, 100% { opacity: 1; }
  50% { opacity: 0.35; }
}

.think-only-hint {
  font-size: 12px;
  color: #9ca3af;
  font-style: italic;
}

// 任务步骤回显：折叠摘要块（规划→执行→完成），置于思考区之前，无边框无背景
.task-steps-block {
  padding: 0 18px 2px;
  .task-steps-toggle-row {
    display: flex;
    align-items: center;
    gap: 6px;
    cursor: pointer;
    user-select: none;
    font-size: 13px;
    transition: color 0.15s ease;
    &:hover .task-steps-summary {
      color: #4f46e5;
    }
    .task-steps-summary {
      display: inline-flex;
      align-items: center;
      gap: 6px;
      color: #4b5563;
      font-weight: 500;
    }
    .task-steps-icon {
      color: #6366f1;
      font-size: 15px;

      &.is-disconnected {
        color: #d97706;
      }
    }
    .task-steps-arrow {
      margin-left: 2px;
      font-size: 13px;
      color: #94a3b8;
      transition: transform 0.2s ease;
    }
    &:hover .task-steps-arrow {
      color: #64748b;
    }
  }
  .task-steps-list {
    display: flex;
    flex-direction: column;
    gap: 4px;
    margin-top: 8px;
    padding-left: 2px;
  }
  .task-step-item {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 5px 10px;
    border-radius: 8px;
    background: rgba(99, 102, 241, 0.04);
    color: #475569;
    font-size: 13px;
    line-height: 1.5;
    transition: background 0.18s ease, color 0.18s ease;
    .task-step-num {
      flex-shrink: 0;
      width: 20px;
      height: 20px;
      border-radius: 50%;
      display: inline-flex;
      align-items: center;
      justify-content: center;
      background: #eef2ff;
      color: #6366f1;
      font-size: 12px;
      font-weight: 600;
    }
    .task-step-label {
      flex: 1;
      min-width: 0;
    }
    .task-step-status {
      flex-shrink: 0;
      font-size: 12px;
      font-weight: 500;
      &.running { color: #4f46e5; }
      &.done { color: #10b981; }
    }
    &.running {
      background: rgba(99, 102, 241, 0.1);
      color: #4f46e5;
      .task-step-num { background: #4f46e5; color: #fff; }
    }
    &.done {
      .task-step-num { background: #ecfdf5; color: #10b981; }
    }
  }
}
/* 任务步骤展开/折叠动画：与思考区同款 max-height + 淡入 + 轻微上移 */
.task-steps-expand-enter-active,
.task-steps-expand-leave-active {
  overflow: hidden;
  transition: max-height 0.28s ease, opacity 0.22s ease, transform 0.22s ease;
}
.task-steps-expand-enter,
.task-steps-expand-leave-to {
  max-height: 0;
  opacity: 0;
  transform: translateY(-4px);
}

// 参考来源：独立卡片区块，一行平铺，超出一行可折叠
.ref-cards-block {
  margin-top: 0;
  padding: 0 18px 12px;
}
/* 折叠摘要行：默认收起，点击展开（无边框、无背景） */
.ref-cards-toggle-row {
  display: flex;
  align-items: center;
  gap: 6px;
  cursor: pointer;
  user-select: none;
  font-size: 13px;
  transition: color 0.15s ease;
  &:hover .ref-cards-summary {
    color: #4f46e5;
  }
  .ref-cards-summary {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    color: #4b5563;
    font-weight: 500;
  }
  .ref-cards-icon {
    color: #6366f1;
    font-size: 15px;
  }
  .ref-cards-arrow {
    margin-left: 2px;
    font-size: 13px;
    color: #94a3b8;
    transition: transform 0.2s ease;
  }
  &:hover .ref-cards-arrow {
    color: #64748b;
  }
}
/* 展开的参考列表：竖向一行一条，可跳转 */
.ref-cards-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
  margin-top: 8px;
}
/* 附件处理摘要卡片：复用 ref-cards 风格 */
.att-summary-block {
  margin-top: 12px;
  padding: 10px 16px;
  background: linear-gradient(135deg, #fffaf0 0%, #fff7ed 100%);
  border-radius: 12px;
  border: 1px solid #fed7aa;
  font-size: 13px;
  color: #57534e;
}
.att-summary-title {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 8px;
  padding-bottom: 6px;
  border-bottom: 1px solid #fed7aa;
  font-size: 14px;
  font-weight: 600;
  color: #9a3412;
  .att-summary-icon { color: #ea580c; font-size: 16px; }
}
.att-summary-overview {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 6px;
  line-height: 1.8;
  .att-sep { color: #d6d3d1; }
  .att-tag {
    display: inline-block;
    margin-left: 4px;
    padding: 1px 8px;
    border-radius: 10px;
    font-size: 12px;
    line-height: 1.6;
  }
  .att-tag-warn {
    background: #fef3c7;
    color: #b45309;
    border: 1px solid #fcd34d;
  }
}
.att-summary-files {
  margin-top: 8px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.att-file-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 4px 8px;
  border-radius: 6px;
  background: rgba(255, 255, 255, 0.5);
  .att-file-name {
    flex: 1;
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
    color: #44403c;
  }
  .att-file-nums {
    flex-shrink: 0;
    font-variant-numeric: tabular-nums;
    color: #78716c;
    .att-arrow { margin: 0 4px; color: #d6d3d1; }
    .att-tag { margin-left: 4px; }
  }
  &.att-file-snipped {
    background: #fef3c7;
    .att-file-name { color: #b45309; }
  }
}
/* 句内溯源：切分只落在块边界，卡片挂在句末所在块之后 */
.sentence-cite-segment {
  margin: 0;
}
.sentence-cite-segment + .sentence-cite-segment {
  margin-top: 10px;
}
/* 片段是完整 Markdown 块：抹平首尾自带外边距，避免相邻片段/卡片之间出现双重间距 */
.sentence-cite-segment >>> .markdown-preview > :first-child { margin-top: 0; }
.sentence-cite-segment >>> .markdown-preview > :last-child { margin-bottom: 0; }
.sentence-cite-inline {
  display: block;
  margin: 2px 0 6px;
  max-width: 100%;
  border: 1px solid #e0e7ff;
  border-radius: 8px;
  background: linear-gradient(135deg, #eef2ff 0%, #f5f7ff 100%);
  font-size: 12px;
  color: #4f46e5;
  transition: border-color 0.15s ease, background 0.15s ease;
}
.sentence-cite-inline:hover {
  border-color: #6366f1;
  background: #e0e7ff;
}
.sentence-cite-inline--open {
  background: #fdfdff;
}
.sentence-cite-header {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 4px 10px;
  cursor: pointer;
  user-select: none;
}
.sentence-cite-doc {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.sentence-cite-icon {
  flex-shrink: 0;
  width: 14px;
  height: 14px;
  color: #6366f1;
}
.sentence-cite-toggle {
  margin-left: auto;
  flex-shrink: 0;
  font-size: 11px;
  color: #818cf8;
}
.sentence-cite-quote {
  margin: 0;
  padding: 0 10px 8px;
  border-top: 1px dashed #e0e7ff;
}
/* 原文正文：Markdown 排版（标题/段落/列表/表格），限高内滚，避免长文档撑开对话 */
.sentence-cite-quote-body {
  margin: 8px 0 0;
  padding: 8px 12px;
  max-height: 260px;
  overflow-y: auto;
  overscroll-behavior: contain;
  border: 1px solid #eef1fb;
  border-radius: 6px;
  background: #fff;
  color: #374151;
  font-size: 13px;
  line-height: 1.75;
  word-break: break-word;
}
.sentence-cite-quote-body::-webkit-scrollbar { width: 6px; }
.sentence-cite-quote-body::-webkit-scrollbar-thumb { background: #d5dbea; border-radius: 3px; }
.sentence-cite-quote-body::-webkit-scrollbar-thumb:hover { background: #bfc8dd; }
.sentence-cite-quote-body::-webkit-scrollbar-track { background: transparent; }
/* v-html 插入的节点不带 scoped 属性，需 ::v-deep 才能命中；
   选择器带上 .sentence-cite-quote 提高优先级，压过文末全局 .markdown-body 的正文排版 */
.sentence-cite-quote .sentence-cite-quote-body::v-deep > :first-child { margin-top: 0; }
.sentence-cite-quote .sentence-cite-quote-body::v-deep > :last-child { margin-bottom: 0; }
.sentence-cite-quote .sentence-cite-quote-body::v-deep p { margin: 0 0 8px; }
.sentence-cite-quote .sentence-cite-quote-body::v-deep h1,
.sentence-cite-quote .sentence-cite-quote-body::v-deep h2,
.sentence-cite-quote .sentence-cite-quote-body::v-deep h3,
.sentence-cite-quote .sentence-cite-quote-body::v-deep h4,
.sentence-cite-quote .sentence-cite-quote-body::v-deep h5,
.sentence-cite-quote .sentence-cite-quote-body::v-deep h6 {
  margin: 12px 0 6px;
  padding-bottom: 0;
  border-bottom: none;
  color: #1f2937;
  font-weight: 600;
  line-height: 1.5;
}
.sentence-cite-quote .sentence-cite-quote-body::v-deep h1 { font-size: 16px; }
.sentence-cite-quote .sentence-cite-quote-body::v-deep h2 { font-size: 15px; }
.sentence-cite-quote .sentence-cite-quote-body::v-deep h3 { font-size: 14px; }
.sentence-cite-quote .sentence-cite-quote-body::v-deep h4,
.sentence-cite-quote .sentence-cite-quote-body::v-deep h5,
.sentence-cite-quote .sentence-cite-quote-body::v-deep h6 { font-size: 13px; }
.sentence-cite-quote .sentence-cite-quote-body::v-deep strong { color: #1f2937; font-weight: 600; }
.sentence-cite-quote .sentence-cite-quote-body::v-deep a { color: #4f46e5; text-decoration: underline; }
.sentence-cite-quote .sentence-cite-quote-body::v-deep ul,
.sentence-cite-quote .sentence-cite-quote-body::v-deep ol { margin: 4px 0 8px; padding-left: 20px; }
.sentence-cite-quote .sentence-cite-quote-body::v-deep li { margin: 2px 0; }
.sentence-cite-quote .sentence-cite-quote-body::v-deep li > p { margin: 0; }
.sentence-cite-quote .sentence-cite-quote-body::v-deep blockquote {
  margin: 8px 0;
  padding: 4px 10px;
  border-left: 3px solid #c7d2fe;
  border-radius: 0 4px 4px 0;
  background: #f8faff;
  color: #4b5563;
  font-style: normal;
}
.sentence-cite-quote .sentence-cite-quote-body::v-deep code {
  padding: 1px 5px;
  border: none;
  border-radius: 4px;
  background: #f1f5f9;
  color: #0f172a;
  font-size: 12px;
}
.sentence-cite-quote .sentence-cite-quote-body::v-deep pre {
  margin: 8px 0;
  padding: 8px 10px;
  border: 1px solid #eef2f7;
  border-radius: 6px;
  background: #f8fafc;
  overflow-x: auto;
}
.sentence-cite-quote .sentence-cite-quote-body::v-deep pre code { padding: 0; background: none; }
.sentence-cite-quote .sentence-cite-quote-body::v-deep table {
  width: 100%;
  margin: 8px 0;
  border-collapse: collapse;
  font-size: 12px;
}
.sentence-cite-quote .sentence-cite-quote-body::v-deep th,
.sentence-cite-quote .sentence-cite-quote-body::v-deep td {
  padding: 4px 8px;
  border: 1px solid #e5e7eb;
  text-align: left;
}
.sentence-cite-quote .sentence-cite-quote-body::v-deep th { background: #f8fafc; font-weight: 600; }
.sentence-cite-quote .sentence-cite-quote-body::v-deep hr { margin: 10px 0; border: none; border-top: 1px dashed #e5e7eb; }
.sentence-cite-quote .sentence-cite-quote-body::v-deep img { max-width: 100%; border-radius: 4px; }
.sentence-cite-quote-empty {
  margin: 8px 0 0;
  color: #9aa3b5;
  font-size: 12px;
}
.sentence-cite-quote-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 6px;
}
.sentence-cite-page {
  color: #9aa3b5;
  font-size: 12px;
}
.sentence-cite-open {
  display: inline-block;
  color: #4f46e5;
  font-size: 12px;
  cursor: pointer;
  text-decoration: underline;
}
@media (max-width: 768px) {
  .ref-cards-block {
    padding: 0 18px 12px;
    margin-top: 0;
  }
  .ref-cards-toggle-row {
    font-size: 12px;
  }
  .ref-card-item {
    padding: 6px 10px;
    height: 32px;
    font-size: 12px;
  }
  .ref-card-badge .ref-card-type-label,
  .ref-card-badge .ref-card-num-text {
    font-size: 11px;
  }
}
.ref-card-item {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 4px 0;
  min-width: 0;
  max-width: 100%;
  height: 28px;
  line-height: 1;
  cursor: pointer;
  transition: color 0.2s ease;
  &:hover {
    color: #2563eb;
  }
  &.ref-card-web:hover {
    color: #2563eb;
  }
}
.ref-card-badge {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 8px;
  height: 22px;
  color: #64748b;
  font-size: 11px;
  font-weight: 600;
  &.ref-card-badge-web {
    color: #647870;
  }
  .ref-card-icon {
    width: 12px;
    height: 12px;
    flex-shrink: 0;
  }
  .ref-card-type-label {
    font-size: 11px;
    font-weight: 500;
    opacity: 0.95;
  }
  .ref-card-num-text {
    line-height: 1;
    opacity: 0.95;
  }
}
.ref-card-title {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  color: #1e293b;
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

@media (max-width: 480px) {
  .ref-card-item {
    /* 单行不换行：保持居中、固定高度，文件名超长用 ... 截断 */
    height: 32px;
    min-height: 32px;
    padding: 6px 10px;
    align-items: center;
  }
  .ref-card-title {
    white-space: nowrap;
    -webkit-line-clamp: unset;
    -webkit-box-orient: unset;
    overflow: hidden;
    text-overflow: ellipsis;
    line-height: 1;
    font-size: 12px;
  }
}

.message-actions-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 4px;
  width: 100%;
  min-height: 24px;
  position: relative;

  .version-pagination {
    position: absolute;
    left: 50%;
    transform: translateX(-50%);
    display: flex;
    align-items: center;
    gap: 8px;
    font-size: 12px;
    color: #6b7280;
    .version-page-info {
      min-width: 48px;
      text-align: center;
    }
    .version-page-clickable {
      cursor: pointer;
      padding: 2px 6px;
      border-radius: 4px;
      &:hover {
        background: rgba(0, 0, 0, 0.05);
      }
    }
  }

  @media (max-width: 768px) {
    .version-pagination {
      position: static;
      transform: none;
      margin-left: auto;
      flex-shrink: 0;
    }
  }
}

.message-actions {
  display: flex;
  align-items: center;
  gap: 2px;
  opacity: 0;
  transition: opacity 0.15s ease;
  margin-top: 4px;
  justify-content: flex-start;

  .el-button {
    padding: 0;
    width: 20px;
    height: 20px;
    min-height: 20px;
    border-radius: 5px;
    color: #6b7280;
    background: transparent;
    transition: all 0.2s ease;

    &:hover {
      background: #f3f4f6;
      color: #374151;
    }

    &.action-icon-btn {
      width: 20px;
      height: 20px;
      min-width: 20px;
      padding: 0;
      .action-icon {
        width: 12px;
        height: 12px;
        vertical-align: middle;
        display: inline-block;
      }
    }
    &.kb-supplement-btn .action-icon-el {
      font-size: 13px;
      vertical-align: middle;
    }
    &.kb-supplement-btn.kb-supplement--pending {
      color: #d97706;
      background: #fffbeb;
    }
    &.kb-supplement-btn.kb-supplement--processing {
      color: #d97706;
      background: #fffbeb;
    }
    &.kb-supplement-btn.kb-supplement--enabled {
      color: #059669;
      background: #ecfdf5;
    }
    &.kb-supplement-btn.kb-supplement--rejected {
      color: #dc2626;
      background: #fef2f2;
    }
    &.kb-supplement-btn.kb-supplement--withdrawn {
      color: #64748b;
      background: #f1f5f9;
    }
    &.kb-supplement-btn.kb-supplement--failed {
      color: #dc2626;
      background: #fef2f2;
    }
    &.kb-supplement-btn.kb-supplement--default {
      color: #3b82f6;
      background: #eff6ff;
    }
    &.feedback-icon-btn {
      width: 20px;
      height: 20px;
      min-width: 20px;
      .action-icon.icon-thumb {
        width: 12px;
        height: 12px;
        vertical-align: middle;
        display: inline-block;
        fill: none;
        stroke: currentColor;
        stroke-width: 1.5;
        stroke-linejoin: round;
        stroke-linecap: round;
      }
      &.action-active .action-icon.icon-thumb {
        fill: currentColor;
        stroke: none;
      }
    }

    &.action-active {
      color: #3b82f6;
      background: #eff6ff;
      &:hover {
        background: #dbeafe;
        color: #2563eb;
      }
    }
  }
}

.dialog-footer {
  text-align: right;
}

/* 内联反馈表单（点赞/拉踩） */
.feedback-fade-enter-active,
.feedback-fade-leave-active {
  transition: opacity 0.2s ease;
}
.feedback-fade-enter,
.feedback-fade-leave-to {
  opacity: 0;
}
/* 试运营流结束自动划出：无进入过渡，避免与滚底分帧导致视角上下跳 */
.feedback-instant-enter-active,
.feedback-instant-leave-active {
  transition: none;
}
.feedback-instant-enter,
.feedback-instant-leave-to {
  opacity: 1;
}
/* 内联反馈：卡片式，桌面宽度随回复区；移动端见下方 media */
.feedback-form-panel {
  align-self: flex-start;
  margin-top: 8px;
  padding: 16px 20px;
  background: #ffffff;
  border: 1px solid #e5e7eb;
  border-radius: 10px;
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.06);
  position: relative;
  width: 50%;
  max-width: 415px;
  min-width: 0;
  box-sizing: border-box;
}
/* 紧挨「参考来源」卡片下方：略增间距，宽度与正文区对齐 */
.feedback-form-panel--under-refs {
  margin-top: 12px;
  width: 100%;
  max-width: min(415px, 100%);
}
/* 内联反馈在操作栏下方（与 under-refs 二选一布局） */
.feedback-form-panel--below-actions {
  align-self: flex-start;
  margin-top: 10px;
  width: 100%;
  max-width: min(415px, 100%);
  box-sizing: border-box;
}
/* 试运营：流式结束自动展开（1-10），与操作栏点赞/拉踩入口区分 */
.feedback-form-panel--trial-auto {
  border-left: 3px solid #6366f1;
  background: linear-gradient(90deg, rgba(99, 102, 241, 0.04) 0%, #ffffff 48px);
}
.feedback-form-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 12px;
}
.feedback-form-title {
  font-size: 14px;
  font-weight: 600;
  color: #1f2937;
  line-height: 1.45;
  flex: 1;
  min-width: 0;
}
.feedback-form-close {
  cursor: pointer;
  color: #9ca3af;
  font-size: 18px;
  flex-shrink: 0;
  padding: 4px;
  margin: -4px -4px -4px 0;
  line-height: 1;
  border-radius: 8px;
  transition: color 0.15s ease, background 0.15s ease;
}
.feedback-form-close:hover {
  color: #4b5563;
  background: rgba(0, 0, 0, 0.04);
}
.feedback-form-score-block {
  margin-bottom: 12px;
}
.feedback-form-score-hint {
  font-size: 12px;
  color: #606266;
  margin: 0 0 8px 0;
  line-height: 1.4;
}
.feedback-form-score-select {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.feedback-form-score-num {
  width: 32px;
  height: 32px;
  line-height: 32px;
  text-align: center;
  border: 1px solid #dcdfe6;
  border-radius: 6px;
  cursor: pointer;
  font-size: 13px;
  font-weight: 500;
  color: #606266;
  background: #fff;
  transition: all 0.2s;
  box-sizing: border-box;
}
.feedback-form-score-num:hover {
  border-color: #6366f1;
  color: #6366f1;
}
.feedback-form-score-num.active {
  border-color: #6366f1;
  background: rgba(99, 102, 241, 0.1);
  color: #6366f1;
}
.feedback-form-row {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  margin-top: 12px;
}
.feedback-form-dislike-block {
  margin-bottom: 4px;
}
.feedback-form-dislike-hint {
  font-size: 12px;
  color: #606266;
  margin: 0 0 8px 0;
  line-height: 1.4;
}
.feedback-form-extra-label {
  font-size: 13px;
  color: #303133;
  margin: 4px 0 6px 0;
  font-weight: 500;
}
.feedback-form-panel .feedback-form-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 8px;
}
.feedback-tag {
  display: inline-flex;
  align-items: center;
  min-height: 28px;
  padding: 0 12px;
  border-radius: 16px;
  font-size: 13px;
  color: #606266;
  background: #fff;
  border: 1px solid #dcdfe6;
  cursor: pointer;
  transition: all 0.2s;
  box-sizing: border-box;
}
.feedback-tag:hover {
  border-color: #c0c4cc;
  background: #f5f7fa;
}
.feedback-tag.selected {
  background: #fef0f0;
  border-color: #f56c6c;
  color: #c45656;
  font-weight: 500;
}
.feedback-supplement-link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: #909399;
  cursor: pointer;
  margin-left: 4px;
  padding: 0 6px;
  .icon-supplement { width: 14px; height: 14px; flex-shrink: 0; }
  &:hover { color: #409EFF; }
}
.feedback-submit-btn {
  flex-shrink: 0;
  height: 28px !important;
  line-height: 28px !important;
  padding: 0 16px !important;
}
.feedback-form-input {
  margin-top: 12px;
}
.feedback-form-input ::v-deep .el-textarea__inner {
  border-radius: 8px;
  border-color: #e5e7eb;
  transition: border-color 0.15s ease, box-shadow 0.15s ease;
}
.feedback-form-input ::v-deep .el-textarea__inner:focus {
  border-color: #6366f1;
  box-shadow: 0 0 0 2px rgba(99, 102, 241, 0.12);
}

/* 移动端无 hover：操作条常驻可见；按钮略大于桌面即可，避免 36–40px 显得笨重 */
@media (max-width: 768px) {
  .message-item .message-actions-row .message-actions {
    opacity: 1;
  }
  .message-actions-row {
    margin-top: 2px;
    min-height: 22px;
    gap: 4px;
  }
  .message-actions {
    margin-top: 0;
  }
  .message-actions .el-button.action-icon-btn,
  .message-actions .el-button.feedback-icon-btn,
  .message-actions .el-button.kb-supplement-btn {
    width: 28px;
    height: 28px;
    min-width: 28px;
    min-height: 28px;
    border-radius: 5px;
  }
  .message-actions .el-button.action-icon-btn .action-icon {
    width: 14px;
    height: 14px;
  }
  .message-actions .el-button.feedback-icon-btn .action-icon.icon-thumb {
    width: 14px;
    height: 14px;
  }
  .message-item.assistant .message-content .message-text.markdown-body {
    padding: 4px 14px 8px;
  }
  .message-item.assistant .ref-cards-block {
    margin-top: 0;
  }
}
@media (max-width: 480px) {
  .message-actions .el-button.action-icon-btn,
  .message-actions .el-button.feedback-icon-btn,
  .message-actions .el-button.kb-supplement-btn {
    width: 28px;
    height: 28px;
    min-width: 28px;
    min-height: 28px;
  }
  .message-actions .el-button.kb-supplement-btn .action-icon-el {
    font-size: 15px;
  }
}

/* 内联反馈：移动端全宽、触控与排版（≤768px） */
@media (max-width: 768px) {
  .feedback-form-panel {
    width: 100%;
    max-width: 100%;
    padding: 14px 16px;
    margin-top: 12px;
    margin-left: 0;
    margin-right: 0;
    border-radius: 12px;
    box-shadow: 0 4px 20px rgba(15, 23, 42, 0.08);
    border-color: #e5e7eb;
    padding-bottom: calc(14px + env(safe-area-inset-bottom, 0px));
    box-sizing: border-box;
  }
  .feedback-form-panel--below-actions {
    max-width: 100%;
  }
  .feedback-form-panel--trial-auto {
    background: linear-gradient(90deg, rgba(99, 102, 241, 0.06) 0%, #ffffff 52px);
    border-left-width: 4px;
  }
  .feedback-form-header {
    margin-bottom: 14px;
    align-items: flex-start;
  }
  .feedback-form-title {
    font-size: 15px;
    font-weight: 600;
    letter-spacing: -0.01em;
  }
  .feedback-form-close {
    min-width: 44px;
    min-height: 44px;
    display: inline-flex;
    align-items: center;
    justify-content: center;
    margin: -10px -8px -10px 0;
    padding: 10px;
    font-size: 20px;
    color: #6b7280;
  }
  .feedback-form-score-block {
    margin-bottom: 14px;
  }
  .feedback-form-score-hint,
  .feedback-form-dislike-hint {
    font-size: 13px;
    color: #6b7280;
  }
  /* 1–10 / 6–10 / 1–5：固定 5 列，易点不易误触 */
  .feedback-form-score-select {
    display: grid;
    grid-template-columns: repeat(5, minmax(0, 1fr));
    gap: 8px;
    width: 100%;
  }
  .feedback-form-score-num {
    width: 100%;
    min-width: 0;
    min-height: 44px;
    height: auto;
    line-height: 1.2;
    padding: 8px 4px;
    display: flex;
    align-items: center;
    justify-content: center;
    font-size: 15px;
    font-weight: 600;
    border-radius: 10px;
    border-color: #e5e7eb;
    -webkit-tap-highlight-color: transparent;
  }
  .feedback-form-dislike-block {
    margin-bottom: 8px;
  }
  .feedback-form-panel .feedback-form-tags {
    gap: 10px;
    margin-bottom: 10px;
  }
  .feedback-tag {
    min-height: 44px;
    padding: 0 16px;
    border-radius: 22px;
    font-size: 14px;
    -webkit-tap-highlight-color: transparent;
  }
  .feedback-form-row {
    justify-content: stretch;
    margin-top: 16px;
  }
  .feedback-submit-btn {
    width: 100%;
    min-height: 48px !important;
    height: auto !important;
    line-height: 1.35 !important;
    padding: 12px 18px !important;
    border-radius: 10px !important;
    font-size: 15px !important;
    font-weight: 600;
  }
  .feedback-form-input {
    margin-top: 14px;
  }
  .feedback-form-input ::v-deep .el-textarea__inner {
    font-size: 16px; /* 避免 iOS 聚焦缩放整页 */
    min-height: 88px;
    padding: 12px 14px;
    line-height: 1.45;
    border-radius: 10px;
  }
}
@media (max-width: 480px) {
  .feedback-form-panel {
    padding: 12px 14px;
    padding-bottom: calc(12px + env(safe-area-inset-bottom, 0px));
    border-radius: 10px;
  }
  .feedback-form-title {
    font-size: 14px;
  }
  .feedback-form-score-select {
    gap: 6px;
  }
  .feedback-form-score-num {
    min-height: 42px;
    font-size: 14px;
    border-radius: 8px;
  }
}

.message-item:hover .message-actions-row .message-actions,
.message-item.feedback-form-open .message-actions-row .message-actions,
.message-actions-row.feedback-actions-visible .message-actions {
  opacity: 1;
  pointer-events: auto; // hover 或内联反馈打开时保持可见（含按 id 匹配）
}

/* 内联反馈打开时强制显示操作栏（避免 scoped/优先级导致父级选择器不生效，赞/踩被 opacity:0 隐藏） */
.message-actions.is-feedback-open {
  opacity: 1 !important;
  pointer-events: auto !important;
}

.message-actions .el-button {
  pointer-events: auto; // 按钮本身始终可点击
  cursor: pointer;
}

.message-actions.user-actions {
  margin-left: auto; // 问题框（复制、删除）整体右置
  justify-content: flex-end;
}

.message-actions.assistant-actions {
  justify-content: flex-start; // 回复框（复制、重新生成等）居左
  /* 与 .message-actions 一致默认隐藏，由 .message-item:hover / .feedback-form-open 显示，避免内联反馈打开后仍被强制常驻 */
}

.typing .dots,
.typing-inline .dots {
  display: inline-flex;
  gap: 4px;
  align-items: center;

  span {
    width: 6px;
    height: 6px;
    border-radius: 50%;
    background: #9ca3af;
    animation: bounce 1.4s infinite ease-in-out both;

    &:nth-child(2) {
      animation-delay: 0.2s;
    }
    &:nth-child(3) {
      animation-delay: 0.4s;
    }
  }
}

.template-field-progress {
  margin-left: 6px;
  color: #409eff;
  font-size: 12px;
}

/* 模板填充一次性提示条：输入框上方横条，注入或关闭后退场 */
.template-fill-hint {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  margin-bottom: 4px;
  padding: 5px 10px;
  border-radius: 8px;
  background: #f5f3ff;
  border: 1px solid #e9e5ff;
  color: #6d28d9;
  font-size: 12px;
  line-height: 1.4;
  box-sizing: border-box;
  .template-fill-hint-icon { font-size: 14px; flex-shrink: 0; }
  .template-fill-hint-text {
    flex: 1;
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .template-fill-hint-btn {
    flex-shrink: 0;
    padding: 2px 8px;
    border-radius: 5px;
    background: #7c3aed;
    color: #fff;
    font-weight: 500;
    cursor: pointer;
    user-select: none;
    -webkit-tap-highlight-color: transparent;
    &:hover { background: #6d28d9; }
  }
  .template-fill-hint-close {
    flex-shrink: 0;
    font-size: 13px;
    color: #a78bfa;
    cursor: pointer;
    -webkit-tap-highlight-color: transparent;
    &:hover { color: #6d28d9; }
  }
  @media (max-width: 768px) {
    padding: 4px 8px;
    gap: 4px;
  }
  /* 极窄屏：按钮缩字号，避免与文案/×在 320px 级屏挤出行 */
  @media (max-width: 375px) {
    .template-fill-hint-btn { padding: 2px 6px; font-size: 11px; }
    .template-fill-hint-text { font-size: 11px; }
  }
}

.template-fields-list {
  margin-top: 6px;
  display: flex;
  flex-direction: column;
  gap: 3px;
  max-width: 100%;

  .template-field-item {
    display: flex;
    align-items: center;
    gap: 6px;
    font-size: 12px;
    line-height: 18px;

    &.hit .tf-icon { color: #67c23a; }
    &.miss .tf-icon { color: #c0c4cc; }
    &.miss .tf-label { color: #909399; }
    .tf-label { color: #303133; }
    .tf-src { color: #909399; font-size: 11px; }
  }
}

.typing-inline {
  margin-top: 4px;
  min-height: 20px;
  display: flex;  align-items: center;
  gap: 6px;
  .typing-stage-text {
    color: #6b7280;
    font-size: 13px;
  }
}

// 输入框与消息行同宽（含左右头像列，不再内缩）
.chat-input-container {
  width: 100%;
  padding: 12px 0 4px;
  background: #ffffff;
  box-sizing: border-box;
}

// 上下文高占用提示条（移动端）
.ctx-high-tip {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 0 auto 8px;
  padding: 6px 12px;
  max-width: 720px;
  width: fit-content;
  background: #f5f3ff;
  border: 1px solid #c4b5fd;
  border-radius: 8px;
  color: #6d28d9;
  font-size: 12px;
  line-height: 1.4;
  .ctx-high-tip-icon {
    font-size: 14px;
    flex-shrink: 0;
  }
  .ctx-high-tip-text {
    flex: 1;
  }
  .ctx-high-tip-action {
    font-style: normal;
    font-weight: 600;
    color: #7c3aed;
    cursor: pointer;
    &:hover {
      text-decoration: underline;
    }
    &:active {
      opacity: 0.7;
    }
  }
}

.chat-input-wrapper {
  position: relative;
  overflow: visible;
  background: #ffffff;
  border: 1px solid #e5e7eb;
  border-radius: 12px;
  padding: 12px 12px 6px;
  transition: all 0.2s ease;

  @media (max-width: 768px) {
    padding: 4px 6px;
  }

  &.is-drag-over {
    border-color: #3b82f6;
    background: #eff6ff;
    box-shadow: 0 0 0 3px rgba(59, 130, 246, 0.15);
  }

  &:focus-within {
    border-color: #3b82f6;
    box-shadow: 0 0 0 3px rgba(59, 130, 246, 0.1);
  }
}

.slash-command-menu {
  position: absolute;
  left: 8px;
  right: 8px;
  bottom: calc(100% + 6px);
  z-index: 20;
  padding: 4px;
  background: #fff;
  border: 1px solid #e5e7eb;
  border-radius: 10px;
  box-shadow: 0 8px 24px rgba(15, 23, 42, 0.12);
}

.slash-command-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 10px;
  border-radius: 8px;
  cursor: pointer;
  transition: background 0.15s ease;

  &:hover {
    background: #f3f4f6;
  }
}

.slash-command-key {
  flex-shrink: 0;
  padding: 2px 8px;
  border-radius: 6px;
  background: #f3f4f6;
  color: #374151;
  font-size: 12px;
  font-weight: 500;
}

.slash-command-desc {
  font-size: 12px;
  color: #6b7280;
}

.slash-command-desc--short {
  display: none;
}

.chat-input-compose {
  position: relative;
  display: flex;
  align-items: flex-start;
  flex-wrap: wrap;
  gap: 6px;
  --compose-line-height: calc(14px * 1.6);

  .chat-input-textarea {
    flex: 1;
    min-width: 0;
  }

  &.has-compose-tag .chat-input-textarea {
    min-width: 120px;
  }

  /* 有选中回显标签时：所有回显标签排上方一行，输入框（含「发消息…」占位）占满下一整行 */
  &.has-compose-tag {
    align-items: flex-start;
    .compose-mode-tag {
      flex-shrink: 0;
    }
    .chat-input-textarea {
      flex: 0 0 100%;
      width: 100%;
      margin-top: 2px;
    }
  }
}

.compose-mode-tag {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  box-sizing: border-box;
  height: var(--compose-line-height);
  margin-top: 0;
  padding: 0 8px;
  border-radius: 4px;
  background: #f5f3ff;
  border: 1px solid #e9e5ff;
  color: #7c6fad;
  font-size: 12px;
  font-weight: 500;
  line-height: 1;
}

.compose-mode-tag-close {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 14px;
  height: 14px;
  font-size: 12px;
  color: #a78bfa;
  cursor: pointer;
  -webkit-tap-highlight-color: transparent;
  touch-action: manipulation;

  &:hover {
    color: #8b5cf6;
  }
}

@media (max-width: 768px) {
  .slash-command-menu {
    left: 4px;
    right: 4px;
    bottom: calc(100% + 4px);
    max-height: min(40vh, 200px);
    overflow-y: auto;
    -webkit-overflow-scrolling: touch;
  }

  .slash-command-item {
    padding: 10px 12px;
    min-height: 44px;
    gap: 8px;
  }

  .slash-command-desc--full {
    display: none;
  }

  .slash-command-desc--short {
    display: inline;
    flex: 1;
    min-width: 0;
  }

  .chat-input-compose {
    --compose-line-height: calc(16px * 1.3);
  }

  .compose-mode-tag-close {
    width: 18px;
    height: 18px;
    margin-right: -4px;
    font-size: 13px;
  }

  .chat-topic-divider {
    gap: 8px;
    margin: 2px 0 8px;
  }

  .chat-topic-divider-label {
    font-size: 10px;
  }
}

.chat-topic-divider {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 4px 0 12px;
  padding: 0;

  @media (max-width: 768px) {
    padding: 0 12px;
  }
}

.chat-topic-divider-line {
  flex: 1;
  height: 1px;
  background: linear-gradient(to right, transparent, #e5e7eb 20%, #e5e7eb 80%, transparent);
}

.chat-topic-divider-label {
  font-size: 11px;
  color: #9ca3af;
  letter-spacing: 0.06em;
  white-space: nowrap;
}

.message-entry {
  width: 100%;
}

.chat-input-textarea {
  ::v-deep .el-textarea__inner {
    border: none;
    padding: 0;
    font-size: 14px;
    line-height: 1.6;
    resize: none;
    min-height: 0;

    @media (max-width: 768px) {
      line-height: 1.3;
      min-height: 0;
      padding: 1px 0;
    }

    &:focus {
      border: none;
      box-shadow: none;
    }

    /* placeholder 支持 \n 换行（mainChatPlaceholder 第二行「输入 / 可切换新话题」） */
    &::placeholder {
      white-space: pre-wrap;
    }
  }
}

.input-action-bar {
  position: relative;
  display: flex;
  align-items: center;
  flex-wrap: nowrap;
  gap: 8px;
  margin-top: 4px;
  padding-top: 4px;
  overflow: visible;

  @media (max-width: 768px) {
    gap: 6px;
    margin-top: 4px;
    padding-top: 4px;
  }
}

.input-action-bar-tools {
  display: flex;
  align-items: center;
  flex: 1 1 auto;
  min-width: 0;
  flex-wrap: nowrap;
  gap: 8px;
  overflow: hidden;

  @media (max-width: 768px) {
    gap: 4px;
  }
}

/* 上下文用量进度指示：圆环图标（尺寸同语音输入按钮 36px），中间百分比，低占用灰、>=80% 橙色提醒 */
.ctx-usage-ring {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  flex: 0 0 auto;
  cursor: help;
  user-select: none;

  &-svg {
    position: absolute;
    inset: 0;
    width: 100%;
    height: 100%;
    transform: rotate(-90deg);
  }
  &-track {
    fill: none;
    stroke: #eceef2;
    stroke-width: 3;
  }
  &-fill {
    fill: none;
    stroke: #c5c8d0;
    stroke-width: 3;
    stroke-linecap: round;
    transition: stroke-dasharray 0.3s ease, stroke 0.3s ease;
  }
  &-text {
    position: relative;
    font-size: 11px;
    font-weight: 600;
    line-height: 1;
    color: #9ca3af;
  }
  &.is-high {
    .ctx-usage-ring-track { stroke: #fef3c7; }
    .ctx-usage-ring-fill { stroke: #f59e0b; }
    .ctx-usage-ring-text { color: #f59e0b; }
  }
  &.clickable {
    cursor: pointer;
    &:hover {
      .ctx-usage-ring-fill { stroke: #2563eb; }
      .ctx-usage-ring-text { color: #2563eb; }
    }
  }
  &.is-compacting {
    cursor: pointer;
    .ctx-usage-ring-fill { stroke: #2563eb; }
    .ctx-usage-ring-text { color: #2563eb; }
  }
  &.is-compacted {
    .ctx-usage-ring-track { stroke: #dcfce7; }
    .ctx-usage-ring-fill { stroke: #16a34a; }
    .ctx-usage-ring-text { color: #16a34a; }
    cursor: pointer;
  }
  @media (max-width: 768px) {
    width: 32px;
    height: 32px;
    .ctx-usage-ring-text { font-size: 10px; }
  }
}

/* F3 豆包式工具栏：弹层需 overflow visible；chip 区单独裁剪防盖住发送按钮 */
.input-action-bar-tools.compose-toolbar {
  overflow: visible;
  flex-wrap: nowrap;
  position: relative;
}

.compose-toolbar-chips {
  display: flex;
  align-items: center;
  flex: 1 1 auto;
  min-width: 0;
  flex-wrap: nowrap;
  gap: 8px;
  overflow: hidden;

  @media (max-width: 768px) {
    gap: 4px;
  }
}

.input-action-bar-send {
  display: flex;
  align-items: center;
  flex-shrink: 0;
  gap: 8px;
  margin-left: auto;
  position: relative;
  z-index: 2;

  // 语音/发送/中断三按钮同一位置互斥显示：去掉语音组件自带右边距，保证与发送/中断同基准
  ::v-deep .feishu-voice-input {
    margin-right: 0;
  }
}

@media (max-width: 768px) {
  // 移动端语音按钮与发送/中断同为 32px
  .input-action-bar-send ::v-deep .feishu-voice-btn {
    width: 32px;
    height: 32px;
    font-size: 16px;
  }

  .input-action-bar-tools {
    .attachment-icon-upload {
      flex-shrink: 0;
    }

    ::v-deep .kb-supplement-trigger {
      flex-shrink: 0;
    }
  }
}

.attachment-icon-upload {
  display: inline-block;
}

.attachment-icon-btn {
  width: 32px;
  height: 32px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #f9fafb;
  border: 1px solid #e5e7eb;
  border-radius: 8px;
  cursor: pointer;
  transition: all 0.2s ease;
  
  i {
    font-size: 18px;
    color: #6b7280;
  }
  
  &:hover {
    background: #f3f4f6;
    border-color: #d1d5db;
    
    i {
      color: #374151;
    }
  }

  @media (max-width: 768px) {
    width: 28px;
    height: 28px;
    border-radius: 6px;
    i {
      font-size: 16px;
    }
  }
}

.knowledge-base-tag {
  display: inline-flex;
  align-items: center;
  flex-shrink: 0;
  padding: 3px 8px;
  background: #fff;
  border: none;
  border-radius: 8px;
  cursor: pointer;
  transition: background 0.15s, border-color 0.15s, color 0.15s;
  user-select: none;

  .kb-tag-text {
    font-size: 12px;
    color: #4b5563;
    font-weight: 600;
    display: flex;
    align-items: center;
    gap: 5px;
    white-space: nowrap;
    min-width: 0;
  }

  &:hover {
    background: #f3f4f6;
    .kb-tag-text { color: #374151; }
  }

  &.active {
    background: #f5f3ff;
    box-shadow: inset 0 0 0 1px #ddd6fe;
    .kb-tag-text, .knowledge-icon-inline { color: #4b5563; }
  }

  @media (max-width: 768px) {
    flex-shrink: 1;
    min-width: 0;
    max-width: none;
    padding: 3px 6px;
    border-radius: 6px;
    .kb-tag-text {
      font-size: 11px;
      gap: 3px;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
  }
}

/* 发布页通用智能体：知识库超过上限时的截断提示 */
.kb-cap-tip {
  display: inline-flex;
  align-items: center;
  flex-shrink: 0;
  margin-left: 4px;
  padding: 3px 8px;
  border-radius: 8px;
  background: #fffbeb;
  color: #b45309;
  font-size: 12px;
  line-height: 1.4;
  white-space: nowrap;
  cursor: default;

  @media (max-width: 768px) {
    font-size: 11px;
    padding: 3px 6px;
    max-width: 180px;
    overflow: hidden;
    text-overflow: ellipsis;
  }
}

/* ===== F3 豆包式输入区 ===== */
/* 隐藏的 el-upload：只由「＋」菜单触发，本身不占位 */
.compose-hidden-upload {
  position: absolute;
  width: 0;
  height: 0;
  overflow: hidden;
  opacity: 0;
  pointer-events: none;
}

/* 「＋」号触发按钮 */
.compose-plus-wrap {
  position: relative;
  flex-shrink: 0;
}
.compose-plus-trigger {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  border-radius: 8px;
  border: none;
  background: #fff;
  color: #6b7280;
  cursor: pointer;
  transition: all 0.15s;
  font-size: 16px;
  &:hover {
    background: #f9fafb;
    color: #374151;
  }
  &.is-open {
    background: #f3f4f6;
    color: #111827;
  }
  @media (max-width: 768px) {
    width: 24px;
    height: 24px;
    font-size: 15px;
  }
}

/* 「＋」下拉菜单 */
.compose-menu-popover {
  position: absolute;
  bottom: calc(100% + 6px);
  left: 0;
  z-index: 20;
  min-width: 180px;
  background: #fff;
  border: 1px solid #e5e7eb;
  border-radius: 10px;
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.12);
  padding: 6px;
  .compose-menu-item {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 9px 10px;
    border-radius: 8px;
    font-size: 13px;
    color: #374151;
    cursor: pointer;
    transition: background 0.15s;
    &:hover { background: #f3f4f6; }
    &.is-active { color: #7c3aed; background: #f5f3ff; }
    &.is-disabled { color: #9ca3af; cursor: not-allowed; }
    .compose-menu-lock { margin-left: auto; font-size: 12px; }
    /* 联网检索剩余次数回显：推到行右，弱化灰字；选中态跟随紫色 */
    .compose-menu-item-quota {
      margin-left: auto;
      font-size: 11px;
      color: #9ca3af;
      font-weight: 500;
    }
    &.is-active .compose-menu-item-quota { color: #7c3aed; }
    /* 次数与锁同时存在时，锁紧跟次数（不再单独 auto 推右） */
    .compose-menu-item-quota + .compose-menu-lock { margin-left: 0; }
    /* 补充录入驳回数角标：与对话记录 session-list-kb-badge 同款红底白字 */
    .compose-menu-item-badge {
      margin-left: auto;
      min-width: 16px;
      height: 16px;
      padding: 0 4px;
      border-radius: 8px;
      background: #dc2626;
      color: #fff;
      font-size: 10px;
      font-weight: 700;
      line-height: 16px;
      text-align: center;
      box-sizing: border-box;
      box-shadow: 0 1px 3px rgba(220, 38, 38, 0.35);
    }
    i { font-size: 15px; }
    @media (max-width: 768px) { padding: 12px 10px; }
  }
}






/* 过渡动画 */
.compose-menu-fade-enter-active, .compose-menu-fade-leave-active {
  transition: opacity 0.15s, transform 0.15s;
}
.compose-menu-fade-enter, .compose-menu-fade-leave-to {
  opacity: 0;
  transform: translateY(4px);
}

/* 移动端：工具栏 chip 收紧、触控热区达标 */
@media (max-width: 768px) {
  .input-action-bar-tools.compose-toolbar {
    gap: 4px;
    .web-search-tag {
      padding: 3px 6px;
      .kb-tag-text { font-size: 11px; }
    }
  }
}

/* 智能检索胶囊按钮：未选中白底，选中浅蓝底+蓝字 */
.web-search-tag {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 3px 8px;
  background: #fff;
  border: none;
  border-radius: 8px;
  cursor: pointer;
  transition: all 0.2s ease;
  user-select: none;
  .web-search-icon {
    width: 16px;
    height: 16px;
    color: #64748b;
  }
  .knowledge-icon-inline {
    font-size: 14px;
    color: #64748b;
  }
  .web-search-text, .web-search-quota-text {
    font-size: 12px;
    color: #64748b;
    font-weight: 500;
  }
  &.active {
    background: #f5f3ff;
    box-shadow: inset 0 0 0 1px #ddd6fe;
    // 选中态改为浅紫底，文字颜色保持各 chip 默认（不再统一反白）
    .web-search-icon, .web-search-text, .web-search-quota-text, .knowledge-icon-inline { color: #64748b; }
    .kb-tag-text { color: #4b5563; }
  }
  &.disabled {
    cursor: not-allowed;
    opacity: 0.6;
    background: #f1f5f9;
    .web-search-icon, .web-search-text { color: #94a3b8; }
  }

  @media (max-width: 768px) {
    flex-shrink: 0;
    padding: 3px 6px;
    gap: 0;
    border-radius: 6px;
    .web-search-icon {
      width: 14px;
      height: 14px;
    }
    .web-search-quota-text {
      display: none;
    }
    .web-search-text {
      font-size: 11px;
    }
  }
}

/* 中断回答按钮 - 悬浮胶囊样式 */
.abort-fade-enter-active, .abort-fade-leave-active {
  transition: opacity 0.2s ease, transform 0.2s ease;
}
.abort-fade-enter, .abort-fade-leave-to {
  opacity: 0;
  transform: scale(0.95);
}

.btn-abort-wrap {
  margin-left: auto;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 14px;
  font-size: 13px;
  font-weight: 500;
  color: #dc2626;
  background: linear-gradient(135deg, #fef2f2 0%, #fee2e2 100%);
  border: 1px solid #fecaca;
  border-radius: 20px;
  cursor: pointer;
  transition: all 0.2s ease;
  user-select: none;

  &:hover {
    background: linear-gradient(135deg, #fee2e2 0%, #fecaca 100%);
    border-color: #f87171;
    color: #b91c1c;
    box-shadow: 0 2px 8px rgba(220, 38, 38, 0.2);
  }

  &:active {
    transform: scale(0.98);
  }

  .btn-abort-icon {
    display: inline-flex;
    width: 14px;
    height: 14px;

    svg {
      width: 100%;
      height: 100%;
    }
  }
}

/* 发送按钮（默认）与中断按钮（流式回答中）- 纸飞机图标 */
.btn-send-wrap {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: 50%;
  background: linear-gradient(145deg, #c4b5fd 0%, #8b5cf6 50%, #6d28d9 100%);
  border: none;
  cursor: pointer;
  transition: all 0.2s ease;
  box-shadow: 0 2px 10px rgba(109, 40, 217, 0.4);
  &:hover {
    background: linear-gradient(145deg, #ddd6fe 0%, #a78bfa 50%, #7c3aed 100%);
    box-shadow: 0 4px 16px rgba(109, 40, 217, 0.5);
    transform: scale(1.05);
  }
  &:active {
    transform: scale(0.98);
  }
  &.is-send-disabled {
    pointer-events: none;
    opacity: 0.55;
    cursor: not-allowed;
    transform: none;
    box-shadow: none;
  }

  @media (max-width: 768px) {
    width: 32px;
    height: 32px;
  }
}
.btn-send-icon {
  display: inline-flex;
  width: 24px;
  height: 24px;
  svg { width: 100%; height: 100%; }
}

@media (max-width: 768px) {
  .btn-send-icon {
    width: 20px;
    height: 20px;
  }
}
.btn-interrupt-wrap {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: 50%;
  cursor: pointer;
  transition: all 0.2s ease;
  &.is-loading {
    box-shadow: 0 2px 10px rgba(109, 40, 217, 0.4);
    &:hover {
      box-shadow: 0 4px 16px rgba(109, 40, 217, 0.5);
      transform: scale(1.05);
    }
    &:active {
      transform: scale(0.98);
    }
  }

  @media (max-width: 768px) {
    width: 32px;
    height: 32px;
  }
}
.btn-interrupt-icon {
  display: inline-flex;
  width: 24px;
  height: 24px;
  svg { width: 100%; height: 100%; }
}

@media (max-width: 768px) {
  .btn-interrupt-icon {
    width: 20px;
    height: 20px;
  }
}

// 知识库展开区域动画
.knowledge-slide-enter-active,
.knowledge-slide-leave-active {
  transition: all 0.3s cubic-bezier(0.4, 0, 0.2, 1);
  overflow: hidden;
}

.knowledge-slide-enter,
.knowledge-slide-leave-to {
  opacity: 0;
  transform: translateY(-10px);
  max-height: 0;
  margin-top: 0;
  padding-top: 0;
  padding-bottom: 0;
}

.knowledge-slide-enter-to,
.knowledge-slide-leave {
  opacity: 1;
  transform: translateY(0);
}

.knowledge-expanded-area {
  margin-top: 12px;
  padding: 0;
  background: #ffffff;
  border-radius: 12px;
  border: 1px solid #e2e8f0;
  box-shadow: 0 4px 16px rgba(0, 0, 0, 0.06), 0 2px 8px rgba(0, 0, 0, 0.04);
  position: relative;
  overflow: hidden;
  max-height: 50vh;
  @media (max-width: 768px) {
    max-height: min(300px, 50vh);
    margin-top: 10px;
    border-radius: 10px;
  }
  
  // 顶部装饰线
  &::before {
    content: '';
    position: absolute;
    top: 0;
    left: 0;
    right: 0;
    height: 2px;
    background: linear-gradient(90deg, #3b82f6, #8b5cf6, #3b82f6);
    background-size: 200% 100%;
    animation: shimmer 3s ease-in-out infinite;
  }
  
  // 顶部标题栏
  .knowledge-header {
    display: flex;
    align-items: center;
    justify-content: space-between;
    padding: 14px 16px;
    border-bottom: 1px solid #f1f5f9;
    background: linear-gradient(135deg, #fafbfc 0%, #ffffff 100%);
    
    .knowledge-header-left {
      display: flex;
      align-items: center;
      gap: 8px;
      
      .knowledge-icon {
        font-size: 16px;
        color: #3b82f6;
      }
      
      .knowledge-title {
        font-size: 14px;
        font-weight: 600;
        color: #1e293b;
        letter-spacing: 0.01em;
      }
      
      .knowledge-count {
        font-size: 12px;
        color: #64748b;
        background: #f1f5f9;
        padding: 2px 8px;
        border-radius: 10px;
        font-weight: 500;
      }
    }
    
    .knowledge-header-right {
      .collapse-btn {
        width: 28px;
        height: 28px;
        display: flex;
        align-items: center;
        justify-content: center;
        border-radius: 6px;
        cursor: pointer;
        transition: all 0.2s ease;
        color: #64748b;
        
        i {
          font-size: 14px;
          transition: transform 0.2s ease;
        }
        
        &:hover {
          background: #f1f5f9;
          color: #3b82f6;
          
          i {
            transform: translateY(-2px);
          }
        }
        
        &:active {
          transform: scale(0.95);
        }
      }
    }
  }
  
  .knowledge-search-wrap {
    padding: 0 16px 12px;
    border-bottom: 1px solid #f1f5f9;
  }
  
  .knowledge-search-input {
    width: 100%;
    
    ::v-deep .el-input__inner {
      border-radius: 8px;
      background: #f8fafc;
      border-color: #e2e8f0;
      font-size: 13px;
      
      &:focus {
        background: #ffffff;
        border-color: #3b82f6;
      }
    }
  }
  
  .knowledge-tree-wrap {
    ::v-deep .el-tree {
      background: transparent;
    }
    ::v-deep .el-tree-node__content {
      height: 36px;
      @media (max-width: 768px) {
        height: 42px;
        min-height: 44px;
      }
    }
    ::v-deep .el-checkbox {
      margin-right: 8px;
    }
  }
  
  .knowledge-tree-node {
    display: flex;
    align-items: center;
    gap: 8px;
    flex: 1;
    min-width: 0;
    .tree-node-icon {
      font-size: 14px;
      color: #64748b;
      flex-shrink: 0;
    }
    .tree-node-label {
      flex: 1;
      min-width: 0;
      white-space: normal;
      word-break: break-word;
    }
  }
  
  .knowledge-list-scroll {
    max-height: 320px;
    overflow-y: auto;
    overflow-x: hidden;
    padding: 12px 16px;
    
    &::-webkit-scrollbar {
      width: 6px;
    }
    &::-webkit-scrollbar-track {
      background: #f1f5f9;
      border-radius: 3px;
    }
    &::-webkit-scrollbar-thumb {
      background: #cbd5e1;
      border-radius: 3px;
    }
    &::-webkit-scrollbar-thumb:hover {
      background: #94a3b8;
    }
  }
  
  .knowledge-tags {
    display: grid;
    grid-template-columns: repeat(2, 1fr);
    gap: 8px;
    min-height: 40px;
    
    @media (min-width: 960px) {
      grid-template-columns: repeat(3, 1fr);
    }
  }
  
  .knowledge-empty-tip {
    grid-column: 1 / -1;
    text-align: center;
    color: #94a3b8;
    font-size: 13px;
    padding: 24px 0;
  }
  
  .knowledge-item {
    display: flex;
    align-items: center;
    justify-content: space-between;
    padding: 8px 10px;
    background: #ffffff;
    border: 1px solid #e2e8f0;
    border-radius: 8px;
    cursor: pointer;
    transition: all 0.2s ease;
    position: relative;
    overflow: hidden;
    min-height: 44px;
    
    &::before {
      content: '';
      position: absolute;
      left: 0;
      top: 0;
      bottom: 0;
      width: 3px;
      background: linear-gradient(180deg, #3b82f6, #6366f1);
      border-radius: 8px 0 0 8px;
      opacity: 0;
      transition: opacity 0.2s ease;
    }
    
    .knowledge-item-left {
      display: flex;
      align-items: center;
      gap: 8px;
      flex: 1;
      min-width: 0;
    }
    
    .knowledge-item-icon {
      width: 28px;
      height: 28px;
      display: flex;
      align-items: center;
      justify-content: center;
      background: #f1f5f9;
      border-radius: 6px;
      flex-shrink: 0;
      transition: all 0.2s ease;
      
      i {
        font-size: 14px;
        color: #64748b;
        transition: color 0.2s ease;
      }
    }
    
    .knowledge-item-content {
      display: flex;
      flex-direction: column;
      gap: 1px;
      min-width: 0;
    }
    
    .knowledge-item-name {
      font-size: 12px;
      font-weight: 600;
      color: #334155;
      line-height: 1.35;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    
    .knowledge-item-desc {
      font-size: 11px;
      color: #94a3b8;
      line-height: 1.25;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    
    .knowledge-item-check {
      flex-shrink: 0;
      margin-left: 6px;
    }
    
    .tag-checkbox {
      width: 16px;
      height: 16px;
      display: flex;
      align-items: center;
      justify-content: center;
      border-radius: 4px;
      border: 2px solid #cbd5e1;
      background: #ffffff;
      transition: all 0.2s ease;
      
      i {
        font-size: 9px;
        color: #ffffff;
        opacity: 0;
        transform: scale(0.5);
        transition: all 0.2s ease;
      }
    }

    &:hover {
      border-color: #cbd5e1;
      background: #f8fafc;
      
      .knowledge-item-icon {
        background: #e0e7ff;
        i { color: #4f46e5; }
      }
      .tag-checkbox {
        border-color: #a5b4fc;
        background: #eef2ff;
      }
    }

    &.active {
      border-color: #a5b4fc;
      background: #eef2ff;
      
      &::before { opacity: 1; }
      
      .knowledge-item-icon {
        background: linear-gradient(135deg, #4f46e5 0%, #6366f1 100%);
        i { color: #ffffff; }
      }
      .knowledge-item-name { color: #3730a3; }
      .knowledge-item-desc { color: #6366f1; }
      
      .tag-checkbox {
        background: linear-gradient(135deg, #4f46e5 0%, #6366f1 100%);
        border-color: #4f46e5;
        i {
          opacity: 1;
          transform: scale(1);
        }
      }
      &:hover {
        background: #e0e7ff;
      }
    }
    
    &:active {
      transform: scale(0.99);
    }
  }
  
  .knowledge-actions {
    display: flex;
    justify-content: flex-end;
    padding: 12px 16px;
    border-top: 1px solid #f1f5f9;
    background: #fafbfc;
    
    .select-all-btn {
      display: flex;
      align-items: center;
      gap: 6px;
      color: #64748b;
      font-weight: 500;
      padding: 6px 12px;
      border-radius: 6px;
      transition: all 0.2s ease;
      font-size: 13px;
      
      i {
        font-size: 14px;
        transition: transform 0.2s ease;
      }
      
      &:hover {
        color: #3b82f6;
        background: #f1f5f9;
        
        i {
          transform: scale(1.1);
        }
      }
    }
  }
}

@keyframes shimmer {
  0%, 100% {
    background-position: 0% 50%;
  }
  50% {
    background-position: 100% 50%;
  }
}

/* 上传文件回显见 ChatAttachmentPreview（与技能聊天 su-att-preview 一致） */

.knowledge-selector {
  padding: 8px 12px;
  background: #f9fafb;
  border-radius: 8px;
  border: 1px solid #e5e7eb;
  margin: 0 auto 12px;
  width: 100%;
  max-width: 960px;
  box-sizing: border-box;
  transition: all 0.2s ease;

  .selector-compact {
    display: flex;
    align-items: center;
    justify-content: space-between;
    cursor: pointer;
    user-select: none;

    .selector-label {
      font-size: 12px;
      color: #6b7280;
      display: flex;
      align-items: center;
      gap: 6px;

      i {
        font-size: 14px;
        color: #9ca3af;
      }

      .selected-count {
        color: #3b82f6;
        font-weight: 500;
      }
    }

    .selector-actions {
      display: flex;
      align-items: center;
      gap: 8px;

      .select-all-btn {
        padding: 0;
        font-size: 12px;
        color: #3b82f6;
        min-height: auto;
        height: auto;
        line-height: 1.5;

        &:hover {
          color: #2563eb;
        }
      }

      .expand-icon {
        font-size: 12px;
        color: #9ca3af;
        transition: transform 0.2s ease;
      }
    }

    &:hover {
      .selector-label {
        color: #374151;
      }
    }
  }

  .knowledge-tags {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
    margin-top: 8px;
    padding-top: 8px;
    border-top: 1px solid #e5e7eb;
  }

  .knowledge-item {
    display: flex;
    align-items: center;
    justify-content: space-between;
    padding: 10px 12px;
    background: #ffffff;
    border: 1px solid #e2e8f0;
    border-radius: 8px;
    cursor: pointer;
    transition: all 0.2s ease;
    position: relative;
    overflow: hidden;
    min-height: 48px;
    
    &::before {
      content: '';
      position: absolute;
      left: 0;
      top: 0;
      bottom: 0;
      width: 3px;
      background: linear-gradient(180deg, #3b82f6, #6366f1);
      border-radius: 8px 0 0 8px;
      opacity: 0;
      transition: opacity 0.2s ease;
    }
    
    .knowledge-item-left {
      display: flex;
      align-items: center;
      gap: 10px;
      flex: 1;
      min-width: 0;
    }
    
    .knowledge-item-icon {
      width: 34px;
      height: 34px;
      display: flex;
      align-items: center;
      justify-content: center;
      background: #f1f5f9;
      border-radius: 8px;
      flex-shrink: 0;
      transition: all 0.2s ease;
      
      i {
        font-size: 16px;
        color: #64748b;
        transition: color 0.2s ease;
      }
    }
    
    .knowledge-item-content {
      display: flex;
      flex-direction: column;
      gap: 2px;
      min-width: 0;
    }
    
    .knowledge-item-name {
      font-size: 13px;
      font-weight: 600;
      color: #334155;
      line-height: 1.35;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    
    .knowledge-item-desc {
      font-size: 11px;
      color: #94a3b8;
      line-height: 1.3;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    
    .knowledge-item-check {
      flex-shrink: 0;
      margin-left: 10px;
    }
    
    .tag-checkbox {
      width: 18px;
      height: 18px;
      display: flex;
      align-items: center;
      justify-content: center;
      border-radius: 4px;
      border: 2px solid #cbd5e1;
      background: #ffffff;
      transition: all 0.2s ease;
      
      i {
        font-size: 10px;
        color: #ffffff;
        opacity: 0;
        transform: scale(0.5);
        transition: all 0.2s ease;
      }
    }

    &:hover {
      border-color: #cbd5e1;
      background: #f8fafc;
      
      .knowledge-item-icon {
        background: #e0e7ff;
        i { color: #4f46e5; }
      }
      .tag-checkbox {
        border-color: #a5b4fc;
        background: #eef2ff;
      }
    }

    &.active {
      border-color: #a5b4fc;
      background: #eef2ff;
      
      &::before { opacity: 1; }
      
      .knowledge-item-icon {
        background: linear-gradient(135deg, #4f46e5 0%, #6366f1 100%);
        i { color: #ffffff; }
      }
      .knowledge-item-name { color: #3730a3; }
      .knowledge-item-desc { color: #6366f1; }
      
      .tag-checkbox {
        background: linear-gradient(135deg, #4f46e5 0%, #6366f1 100%);
        border-color: #4f46e5;
        i {
          opacity: 1;
          transform: scale(1);
        }
      }
      &:hover {
        background: #e0e7ff;
      }
    }
    
    &:active {
      transform: scale(0.99);
    }
  }
}

@keyframes bounce {
  0%, 80%, 100% {
    transform: scale(0);
  }
  40% {
    transform: scale(1);
  }
}

// 参考文献链接样式
.reference-link {
  color: #6366f1 !important;
  text-decoration: none !important;
  cursor: pointer !important;
  border-bottom: 1px solid transparent;
  transition: all 0.2s ease;
  font-weight: 500;
  display: inline-block;
  padding: 2px 4px;
  margin: 0 2px;
  border-radius: 4px;
  pointer-events: auto !important;
  
  &:hover {
    color: #4f46e5 !important;
    border-bottom-color: #4f46e5;
    text-decoration: none !important;
    background-color: rgba(99, 102, 241, 0.12) !important;
  }
  
  &:active {
    color: #4338ca !important;
    background-color: rgba(99, 102, 241, 0.2) !important;
  }
}

// Markdown 正文样式（AI 回复内容）
.markdown-body {
  & >>> p {
    margin: 0 0 12px 0;
    &:last-child { margin-bottom: 0; }
  }
  & >>> p:first-child { margin-top: 0; }
  & >>> h1, & >>> h2, & >>> h3, & >>> h4, & >>> h5, & >>> h6 {
    margin: 18px 0 10px 0;
    font-weight: 600;
    line-height: 1.4;
    color: #1e293b;
  }
  & >>> h1 { font-size: 1.35em; border-bottom: 1px solid #e2e8f0; padding-bottom: 8px; }
  & >>> h2 { font-size: 1.2em; border-bottom: 1px solid #e2e8f0; padding-bottom: 6px; }
  & >>> h3 { font-size: 1.1em; }
  & >>> h4, & >>> h5, & >>> h6 { font-size: 1em; }
  & >>> ul, & >>> ol {
    margin: 10px 0 14px 0;
    padding-left: 24px;
  }
  & >>> li {
    margin: 4px 0;
  }
  & >>> blockquote {
    margin: 12px 0;
    padding: 10px 16px;
    border-left: 4px solid #6366f1;
    background: rgba(99, 102, 241, 0.06);
    border-radius: 0 8px 8px 0;
    color: #475569;
    font-style: normal;
  }
  /* 有工具栏的代码块（MarkdownPreview 包装）：不覆盖，由组件内部样式控制 */
  & >>> .code-block-wrap pre {
    margin: 0 !important;
    padding: 36px 80px 14px 16px !important;
    background: transparent !important;
    border: none !important;
  }
  /* 无包装的 fallback pre：浅色默认（更具体的选择器 .code-block-wrap pre 优先生效） */
  & >>> pre {
    margin: 14px 0;
    padding: 14px 16px;
    background: #ffffff;
    border-radius: 10px;
    overflow-x: auto;
    border: 1px solid #e2e8f0;
  }
  & >>> code {
    font-family: 'SF Mono', 'Monaco', 'Consolas', monospace;
    font-size: 13px;
    border-radius: 4px;
  }
  & >>> pre code {
    padding: 0;
    background: transparent !important;
    color: #334155;
    font-size: 13px;
    line-height: 1.55;
  }
  & >>> .code-block-wrap:not(.code-block-wrap--light) pre code {
    color: #abb2bf !important;
  }
  & >>> pre .hljs {
    background: transparent !important;
    padding: 0;
  }
  & >>> :not(pre) > code {
    padding: 2px 6px;
    background: #f1f5f9;
    color: #6366f1;
    border: 1px solid #e2e8f0;
  }
  & >>> .markdown-table-wrap {
    width: 100%;
    margin: 14px 0;
    overflow-x: auto;
    -webkit-overflow-scrolling: touch;
    border-radius: 10px;
    border: 1px solid #e8eaef;
    background: #ffffff;
    box-shadow: 0 1px 2px rgba(0, 0, 0, 0.04);
  }
  & >>> table {
    width: 100%;
    min-width: 100%;
    margin: 0;
    border-collapse: collapse;
    font-size: 13px;
    border-radius: 10px;
    overflow: hidden;
    border: none;
    background: #ffffff;
  }
  & >>> th, & >>> td {
    padding: 12px 16px;
    border: 1px solid #e8eaef;
    text-align: left;
    color: #111827;
  }
  & >>> th {
    background: #f4f5f7;
    font-weight: 600;
    color: #374151;
  }
  & >>> tbody tr:nth-child(odd) {
    background: #ffffff;
  }
  & >>> tbody tr:nth-child(even) {
    background: #fafbfc;
  }
  & >>> .mermaid {
    display: block;
    margin: 14px 0;
    overflow-x: auto;
    -webkit-overflow-scrolling: touch;
  }
  & >>> .mermaid svg {
    display: block;
    height: auto;
  }
  /* 图片画廊与散落图片 */
  & >>> .markdown-image-gallery {
    gap: 8px;
  }
  & >>> .markdown-image-gallery--single {
    max-width: min(100%, 420px);
  }
  & >>> p:has(> img) {
    overflow-x: auto;
    -webkit-overflow-scrolling: touch;
  }
  & >>> p:has(> img) img {
    max-width: min(100%, 320px);
    max-height: 220px;
    object-fit: contain;
  }
  & >>> .markdown-image-gallery img {
    max-width: 100%;
    max-height: none;
    height: 100%;
  }
  & >>> td img,
  & >>> th img {
    max-width: min(100%, 240px);
    max-height: 160px;
  }
  /* 图表容器超出时横向滚动 */
  & >>> :has(> .diagram-wrap) {
    overflow-x: auto;
    -webkit-overflow-scrolling: touch;
  }
  & >>> a {
    color: #6366f1;
    text-decoration: none;
    &:hover { text-decoration: underline; }
  }
  & >>> hr {
    margin: 16px 0;
    border: none;
    border-top: 1px solid #e2e8f0;
  }
  & >>> strong { font-weight: 600; color: #1e293b; }
  & >>> em { font-style: italic; }
}

// 附件上传区域样式
.attachment-upload-area {
  padding: 12px 16px;
  background: #ffffff;
  border-top: 1px solid #e5e7eb;
  border-bottom: 1px solid #e5e7eb;
  
  .attachment-list {
    margin-bottom: 12px;
    
    .attachment-item {
      display: flex;
      align-items: center;
      padding: 8px 12px;
      margin-bottom: 8px;
      background: #f9fafb;
      border-radius: 8px;
      font-size: 13px;
      gap: 8px;
      
      i {
        font-size: 16px;
        color: #6b7280;
      }
      
      .file-name {
        flex: 1;
        color: #374151;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
        max-width: 200px;
      }
      
      .file-size {
        color: #9ca3af;
        font-size: 12px;
      }
      
      .parse-status {
        padding: 2px 8px;
        border-radius: 4px;
        font-size: 12px;
        
        &.pending {
          color: #f59e0b;
          background: #fef3c7;
        }
        
        &.processing {
          color: #3b82f6;
          background: #dbeafe;
        }
        
        &.success {
          color: #10b981;
          background: #d1fae5;
        }
        
        &.failed {
          color: #ef4444;
          background: #fee2e2;
        }
      }
      
      .el-button {
        padding: 4px 8px;
      }
    }
  }
  
  .attachment-uploader {
    display: inline-block;
    
    .el-button {
      font-size: 13px;
    }
  }
}

/* 试运营打分弹框 */
.score-feedback-dialog .score-feedback-body {
  padding: 8px 0;
  .score-hint {
    font-size: 14px;
    color: #606266;
    margin: 0 0 16px 0;
  }
  .score-select {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    margin-bottom: 20px;
    .score-num {
      width: 36px;
      height: 36px;
      line-height: 36px;
      text-align: center;
      border: 1px solid #dcdfe6;
      border-radius: 8px;
      cursor: pointer;
      font-size: 15px;
      font-weight: 500;
      color: #606266;
      transition: all 0.2s;
      &:hover {
        border-color: #6366f1;
        color: #6366f1;
      }
      &.active {
        border-color: #6366f1;
        background: rgba(99, 102, 241, 0.1);
        color: #6366f1;
      }
    }
  }
  .score-dialog-dislike-block {
    margin-bottom: 14px;
  }
  .score-dialog-dislike-hint {
    font-size: 12px;
    color: #606266;
    margin: 0 0 8px 0;
    line-height: 1.4;
  }
  .score-dialog-feedback-tags {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
  }
  .score-dialog-feedback-tag {
    display: inline-flex;
    align-items: center;
    min-height: 28px;
    padding: 0 12px;
    border-radius: 16px;
    font-size: 13px;
    color: #606266;
    background: #fff;
    border: 1px solid #dcdfe6;
    cursor: pointer;
    transition: all 0.2s;
    box-sizing: border-box;
    &:hover {
      border-color: #c0c4cc;
      background: #f5f7fa;
    }
    &.selected {
      background: #fef0f0;
      border-color: #f56c6c;
      color: #c45656;
      font-weight: 500;
    }
  }
  .reason-title {
    font-size: 14px;
    color: #303133;
    margin: 0 0 12px 0;
  }
  .score-extra-input {
    margin-top: 8px;
  }
}

</style>

<style lang="scss">
/* 强反馈 / 编辑会话：wrapper 内居中 + 圆角（全视口宽度） */
.el-dialog__wrapper:has(.score-feedback-dialog-mobile),
.el-dialog__wrapper:has(.suggestion-feedback-dialog-mobile),
.el-dialog__wrapper:has(.edit-session-dialog-mobile),
.el-dialog__wrapper:has(.kb-supplement-dialog-mobile),
.el-dialog__wrapper:has(.kb-supplement-withdraw-confirm) {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: max(16px, env(safe-area-inset-top)) max(16px, env(safe-area-inset-right)) max(16px, env(safe-area-inset-bottom)) max(16px, env(safe-area-inset-left));
  box-sizing: border-box;
}
.el-dialog.score-feedback-dialog-mobile,
.el-dialog.suggestion-feedback-dialog-mobile,
.el-dialog.edit-session-dialog-mobile,
.el-dialog.kb-supplement-withdraw-confirm {
  margin-top: 0 !important;
  margin-bottom: 0 !important;
  border-radius: 14px;
  overflow: hidden;
  box-shadow: 0 8px 32px rgba(15, 23, 42, 0.12);
}

/* 桌面端（≥769px）：发布页与平台直连统一宽度、头身尾内边距；移动端仍走下方 max-width:768px 规则 */
@media (min-width: 769px) {
  .el-dialog.score-feedback-dialog-mobile.agent-chat-dialog--admin-desktop,
  .el-dialog.edit-session-dialog-mobile.agent-chat-dialog--admin-desktop {
    width: 450px !important;
    max-height: 90vh;
    display: flex;
    flex-direction: column;
  }
  .el-dialog.suggestion-feedback-dialog-mobile.agent-chat-dialog--admin-desktop {
    width: 480px !important;
    max-height: 90vh;
    display: flex;
    flex-direction: column;
  }
  .el-dialog.score-feedback-dialog-mobile.agent-chat-dialog--admin-desktop .el-dialog__header,
  .el-dialog.suggestion-feedback-dialog-mobile.agent-chat-dialog--admin-desktop .el-dialog__header,
  .el-dialog.edit-session-dialog-mobile.agent-chat-dialog--admin-desktop .el-dialog__header {
    padding: 18px 20px 12px;
    flex-shrink: 0;
  }
  .el-dialog.score-feedback-dialog-mobile.agent-chat-dialog--admin-desktop .el-dialog__title,
  .el-dialog.suggestion-feedback-dialog-mobile.agent-chat-dialog--admin-desktop .el-dialog__title,
  .el-dialog.edit-session-dialog-mobile.agent-chat-dialog--admin-desktop .el-dialog__title {
    font-size: 16px;
    line-height: 1.4;
  }
  .el-dialog.score-feedback-dialog-mobile.agent-chat-dialog--admin-desktop .el-dialog__body,
  .el-dialog.suggestion-feedback-dialog-mobile.agent-chat-dialog--admin-desktop .el-dialog__body,
  .el-dialog.edit-session-dialog-mobile.agent-chat-dialog--admin-desktop .el-dialog__body {
    padding: 16px 20px;
    max-height: calc(90vh - 130px);
    overflow-y: auto;
    -webkit-overflow-scrolling: touch;
    box-sizing: border-box;
  }
  .el-dialog.score-feedback-dialog-mobile.agent-chat-dialog--admin-desktop .el-dialog__body,
  .el-dialog.suggestion-feedback-dialog-mobile.agent-chat-dialog--admin-desktop .el-dialog__body {
    flex: 1 1 auto;
    min-height: 0;
  }
  .el-dialog.edit-session-dialog-mobile.agent-chat-dialog--admin-desktop .el-dialog__body {
    flex: 0 0 auto;
  }
  .el-dialog.score-feedback-dialog-mobile.agent-chat-dialog--admin-desktop .el-dialog__footer,
  .el-dialog.suggestion-feedback-dialog-mobile.agent-chat-dialog--admin-desktop .el-dialog__footer,
  .el-dialog.edit-session-dialog-mobile.agent-chat-dialog--admin-desktop .el-dialog__footer {
    padding: 12px 20px 16px;
    flex-shrink: 0;
    box-sizing: border-box;
  }
  .el-dialog.suggestion-feedback-dialog-mobile.agent-chat-dialog--admin-desktop .suggestion-feedback-body {
    height: min(420px, calc(90vh - 160px));
  }
}

/* 删除/注销确认：append-to-body，非 scoped */
.delete-confirm-msg {
  margin: 0;
  font-size: 14px;
  color: #606266;
  line-height: 1.6;
}

/* $confirm（customClass agent-chat-msgbox）：本页删除/注销已改为 el-dialog；保留供其它入口复用 */
.el-message-box__wrapper:has(.agent-chat-msgbox) {
  display: flex !important;
  align-items: center !important;
  justify-content: center !important;
  padding: max(16px, env(safe-area-inset-top)) max(16px, env(safe-area-inset-right)) max(16px, env(safe-area-inset-bottom)) max(16px, env(safe-area-inset-left)) !important;
  box-sizing: border-box;
}
.el-message-box__wrapper:has(.agent-chat-msgbox)::after {
  display: none !important;
  content: none !important;
  height: 0 !important;
  width: 0 !important;
}
.el-message-box.agent-chat-msgbox {
  margin: 0 !important;
  vertical-align: top;
  border-radius: 14px !important;
  overflow: hidden;
  max-width: 300px !important;
  width: min(300px, calc(100vw - 40px)) !important;
  box-shadow: 0 8px 28px rgba(15, 23, 42, 0.1) !important;
}
.el-message-box.agent-chat-msgbox .el-message-box__header {
  padding: 14px 16px 8px !important;
}
.el-message-box.agent-chat-msgbox .el-message-box__title {
  font-size: 15px !important;
}
.el-message-box.agent-chat-msgbox .el-message-box__content {
  padding: 8px 16px 12px !important;
  font-size: 14px !important;
}
.el-message-box.agent-chat-msgbox .el-message-box__btns {
  padding: 8px 16px 14px !important;
}
.el-message-box.agent-chat-msgbox .el-message-box__btns .el-button {
  border-radius: 8px;
  padding: 8px 14px;
}

@media (max-width: 768px) {
  .el-message-box.agent-chat-msgbox {
    max-width: 280px !important;
    width: min(280px, calc(100vw - 32px)) !important;
  }
}

/* 试运营打分弹框 - 移动端适配（dialog 挂载到 body，需非 scoped） */
@media (max-width: 768px) {
  .score-feedback-dialog-mobile {
    width: calc(100vw - 24px) !important;
    max-width: 100% !important;
    margin-left: auto !important;
    margin-right: auto !important;
  }
  .score-feedback-dialog-mobile .el-dialog__body {
    padding: 16px 16px;
    max-height: min(60vh, 520px);
    overflow-y: auto;
    -webkit-overflow-scrolling: touch;
  }
  .score-feedback-dialog-mobile .score-feedback-body {
    padding: 0;
  }
  .score-feedback-dialog-mobile .score-feedback-body .score-hint {
    font-size: 15px;
    margin-bottom: 20px;
  }
  .score-feedback-dialog-mobile .score-feedback-body .score-select {
    gap: 10px;
    margin-bottom: 24px;
  }
  .score-feedback-dialog-mobile .score-feedback-body .score-num {
    width: 44px;
    height: 44px;
    line-height: 44px;
    font-size: 16px;
  }
  .score-feedback-dialog-mobile .score-feedback-body .reason-title {
    font-size: 15px;
    margin-bottom: 14px;
  }
  /* 覆盖 Element 默认 footer 与按钮间距，保证移动端可点满宽 */
  .score-feedback-dialog-mobile .el-dialog__footer {
    padding: 12px 16px max(16px, env(safe-area-inset-bottom, 0px));
    text-align: center;
    box-sizing: border-box;
    display: block;
    width: 100%;
  }
  .score-feedback-dialog-mobile .el-dialog__footer .score-dialog-footer,
  .score-feedback-dialog-mobile .el-dialog__footer .dialog-footer {
    display: flex !important;
    flex-direction: row !important;
    flex-wrap: nowrap;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    width: 100%;
    max-width: 100%;
    box-sizing: border-box;
  }
  .score-feedback-dialog-mobile .el-dialog__footer .score-dialog-footer .el-button,
  .score-feedback-dialog-mobile .el-dialog__footer .dialog-footer .el-button {
    flex: 1 1 0;
    min-width: 0;
    width: auto !important;
    margin: 0 !important;
    padding: 10px 12px !important;
    font-size: 15px;
    line-height: 1.3;
    min-height: 42px;
  }
  .score-feedback-dialog-mobile .el-dialog__footer .score-dialog-footer .el-button + .el-button,
  .score-feedback-dialog-mobile .el-dialog__footer .dialog-footer .el-button + .el-button {
    margin-left: 0 !important;
  }
}
@media (max-width: 480px) {
  .score-feedback-dialog-mobile {
    width: calc(100vw - 16px) !important;
  }
  .score-feedback-dialog-mobile .el-dialog__header {
    padding: 14px 16px;
  }
  .score-feedback-dialog-mobile .el-dialog__title {
    font-size: 15px;
    line-height: 1.5;
  }
  .score-feedback-dialog-mobile .score-feedback-body .score-num {
    width: 42px;
    height: 42px;
    line-height: 42px;
  }
  /* 窄屏：保持取消/提交并排，紧凑高度 */
  .score-feedback-dialog-mobile .el-dialog__footer .score-dialog-footer .el-button,
  .score-feedback-dialog-mobile .el-dialog__footer .dialog-footer .el-button {
    padding: 9px 10px !important;
    font-size: 14px;
    min-height: 40px;
  }
}

/* 编辑会话标题 - 移动端（dialog append-to-body，需非 scoped） */
@media (max-width: 768px) {
  .edit-session-dialog-mobile {
    width: calc(100vw - 24px) !important;
    max-width: 100% !important;
    margin-left: auto !important;
    margin-right: auto !important;
  }
  .edit-session-dialog-mobile .el-dialog__header {
    padding: 14px 16px;
  }
  .edit-session-dialog-mobile .el-dialog__title {
    font-size: 16px;
    line-height: 1.4;
  }
  .edit-session-dialog-mobile .el-dialog__body {
    padding: 16px 16px 8px;
  }
  .edit-session-dialog-mobile .edit-session-title-input .el-input__inner {
    font-size: 16px; /* 避免 iOS 聚焦时整页缩放 */
  }
  .edit-session-dialog-mobile .el-dialog__footer {
    padding: 12px 16px max(16px, env(safe-area-inset-bottom, 0px));
    box-sizing: border-box;
  }
  .edit-session-dialog-mobile .el-dialog__footer .edit-session-dialog-footer {
    display: flex !important;
    flex-direction: row;
    align-items: stretch;
    justify-content: stretch;
    gap: 12px;
    width: 100%;
    box-sizing: border-box;
  }
  .edit-session-dialog-mobile .el-dialog__footer .edit-session-dialog-footer .el-button {
    flex: 1 1 0;
    min-width: 0;
    margin: 0 !important;
    min-height: 44px;
    font-size: 16px;
  }
  .edit-session-dialog-mobile .el-dialog__footer .edit-session-dialog-footer .el-button + .el-button {
    margin-left: 0 !important;
  }
}
@media (max-width: 480px) {
  .edit-session-dialog-mobile {
    width: calc(100vw - 16px) !important;
  }
  .edit-session-dialog-mobile .el-dialog__footer .edit-session-dialog-footer {
    flex-direction: column-reverse;
    gap: 10px;
  }
  .edit-session-dialog-mobile .el-dialog__footer .edit-session-dialog-footer .el-button {
    width: 100% !important;
    flex: none !important;
  }
}

/* 补充录入 - 撤回确认（叠在补充弹窗之上，移动端居中） */
@media (max-width: 768px) {
  .kb-supplement-withdraw-confirm {
    width: calc(100vw - 24px) !important;
    max-width: 100% !important;
    margin-left: auto !important;
    margin-right: auto !important;
  }
  .kb-supplement-withdraw-confirm .el-dialog__header {
    padding: 14px 16px;
  }
  .kb-supplement-withdraw-confirm .el-dialog__body {
    padding: 12px 16px 4px;
  }
  .kb-supplement-withdraw-confirm .el-dialog__footer {
    padding: 12px 16px max(16px, env(safe-area-inset-bottom, 0px));
    box-sizing: border-box;
  }
  .kb-supplement-withdraw-confirm .el-dialog__footer .dialog-footer {
    display: flex !important;
    flex-direction: row;
    align-items: stretch;
    justify-content: stretch;
    gap: 12px;
    width: 100%;
    box-sizing: border-box;
  }
  .kb-supplement-withdraw-confirm .el-dialog__footer .dialog-footer .el-button {
    flex: 1 1 0;
    min-width: 0;
    margin: 0 !important;
    min-height: 44px;
    font-size: 16px;
  }
  .kb-supplement-withdraw-confirm .el-dialog__footer .dialog-footer .el-button + .el-button {
    margin-left: 0 !important;
  }
}
@media (max-width: 480px) {
  .kb-supplement-withdraw-confirm {
    width: calc(100vw - 16px) !important;
  }
  .kb-supplement-withdraw-confirm .el-dialog__footer .dialog-footer {
    flex-direction: column-reverse;
    gap: 10px;
  }
  .kb-supplement-withdraw-confirm .el-dialog__footer .dialog-footer .el-button {
    width: 100% !important;
    flex: none !important;
  }
}
.suggestion-feedback-body {
  display: flex;
  flex-direction: column;
  height: 420px;
}
.suggestion-feedback-form {
  flex-shrink: 0;
  padding-bottom: 12px;
  border-bottom: 1px solid #e5e7eb;
}
.suggestion-feedback-label {
  font-size: 13px;
  color: #374151;
  margin: 8px 0 6px;
  font-weight: 500;
}
.suggestion-feedback-radios {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 16px;
}
.suggestion-feedback-history {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding-top: 8px;
}
.suggestion-feedback-history-scroll {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  -webkit-overflow-scrolling: touch;
  padding-right: 4px;
}
.suggestion-feedback-empty {
  color: #9ca3af;
  font-size: 13px;
  text-align: center;
  padding: 24px 0;
}
.suggestion-feedback-history-item {
  padding: 8px 0;
  border-bottom: 1px solid #f3f4f6;
}
.suggestion-feedback-history-time {
  font-size: 12px;
  color: #9ca3af;
  margin-bottom: 2px;
}
.suggestion-feedback-history-text {
  font-size: 13px;
  color: #111827;
  line-height: 1.45;
  word-break: break-word;
}

/* 建议反馈弹框 - 移动端适配（dialog append-to-body，需非 scoped） */
@media (max-width: 768px) {
  .suggestion-feedback-dialog-mobile {
    width: calc(100vw - 24px) !important;
    max-width: 100% !important;
    margin-left: auto !important;
    margin-right: auto !important;
  }
  .suggestion-feedback-dialog-mobile .el-dialog__header {
    padding: 14px 16px;
  }
  .suggestion-feedback-dialog-mobile .el-dialog__title {
    font-size: 16px;
    line-height: 1.4;
  }
  .suggestion-feedback-dialog-mobile .el-dialog__body {
    padding: 12px 16px;
    max-height: calc(100vh - 160px);
    overflow: hidden;
    box-sizing: border-box;
  }
  .suggestion-feedback-dialog-mobile .suggestion-feedback-body {
    height: min(420px, calc(100vh - 200px));
  }
  .suggestion-feedback-dialog-mobile .suggestion-feedback-radios .el-radio {
    margin-right: 0;
  }
  .suggestion-feedback-dialog-mobile .el-textarea__inner {
    font-size: 16px; /* 避免 iOS 聚焦时整页缩放 */
  }
  .suggestion-feedback-dialog-mobile .el-dialog__footer {
    padding: 12px 16px max(16px, env(safe-area-inset-bottom, 0px));
    text-align: center;
    box-sizing: border-box;
    display: block;
    width: 100%;
  }
  .suggestion-feedback-dialog-mobile .el-dialog__footer .dialog-footer {
    display: flex !important;
    flex-direction: row !important;
    flex-wrap: nowrap;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    width: 100%;
    max-width: 100%;
    box-sizing: border-box;
  }
  .suggestion-feedback-dialog-mobile .el-dialog__footer .dialog-footer .el-button {
    flex: 1 1 0;
    min-width: 0;
    width: auto !important;
    margin: 0 !important;
    padding: 10px 12px !important;
    font-size: 15px;
    line-height: 1.3;
    min-height: 42px;
  }
  .suggestion-feedback-dialog-mobile .el-dialog__footer .dialog-footer .el-button + .el-button {
    margin-left: 0 !important;
  }
}
@media (max-width: 480px) {
  .suggestion-feedback-dialog-mobile {
    width: calc(100vw - 16px) !important;
  }
  .suggestion-feedback-dialog-mobile .el-dialog__header {
    padding: 14px 16px;
  }
  .suggestion-feedback-dialog-mobile .el-dialog__title {
    font-size: 15px;
    line-height: 1.5;
  }
  .suggestion-feedback-dialog-mobile .suggestion-feedback-body {
    height: min(380px, calc(100vh - 180px));
  }
  .suggestion-feedback-dialog-mobile .el-dialog__footer .dialog-footer .el-button {
    padding: 9px 10px !important;
    font-size: 14px;
    min-height: 40px;
  }
}

/* 会话列表「…」操作菜单（popper 挂载在 body，需全局样式） */
.session-item-dropdown.el-dropdown__popper {
  min-width: 128px;
  padding: 4px;
  border-radius: 8px;
  box-shadow: 0 8px 24px rgba(15, 23, 42, 0.12);
  border: 1px solid #eef2f7;

  .el-dropdown-menu {
    background: #ffffff;
  }

  .el-dropdown-menu__item {
    font-size: 13px;
    line-height: 1.5;
    padding: 7px 12px;
    border-radius: 6px;
    color: #4b5563;
    display: flex;
    align-items: center;

    i {
      margin-right: 6px;
      font-size: 13px;
      color: #64748b;
    }

    &:hover {
      background: #f1f5f9;
      color: #1f2937;

      i { color: #374151; }
    }

    &.session-action-delete-item {
      color: #dc2626;

      i { color: #dc2626; }

      &:hover {
        background: #fee2e2;
        color: #b91c1c;

        i { color: #b91c1c; }
      }
    }
  }
}

/* 会话模式徽标 */
.session-mode-badge {
  flex-shrink: 0;
  margin-left: 4px;
  padding: 0 5px;
  border-radius: 4px;
  font-size: 10px;
  line-height: 16px;
  font-weight: 500;

  &.is-chat {
    background: #eef2ff;
    color: #4f46e5;
  }

  &.is-work {
    background: #ecfdf5;
    color: #059669;
  }
}

/* 工作模式内联产物 */
.work-skill-manage {
  padding: 0 6px;
  border: none;
  background: transparent;
  color: #6366f1;
  font-size: 12px;
  cursor: pointer;

  &:hover {
    text-decoration: underline;
  }
}

/* 执行过程：正文前的折叠摘要，交互与思考过程一致 */
.work-steps-block {
  margin: 2px 0 4px;

  .work-steps-toggle-row {
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 8px 16px 6px;
    cursor: pointer;
    font-size: 13px;
    color: #475569;
    user-select: none;
  }

  .work-steps-summary {
    display: inline-flex;
    align-items: center;
    gap: 8px;
    min-width: 0;
  }

  .work-steps-icon {
    flex-shrink: 0;
    font-size: 15px;
    color: #6366f1;
    opacity: 0.92;

    &.is-running {
      animation: think-text-flicker 1.2s ease-in-out infinite;
    }

    &.is-disconnected {
      color: #d97706;
      opacity: 1;
      animation: none;
    }
  }

  .work-steps-arrow {
    margin-left: 6px;
    font-size: 12px;
    color: #94a3b8;
  }

  &.work-steps-block--archived {
    .work-steps-toggle-row {
      cursor: default;
    }

    .work-steps-summary {
      color: #94a3b8;
    }

    .work-steps-icon {
      color: #cbd5e1;
      opacity: 1;
    }
  }
}

.work-steps-archived-tag {
  margin-left: 2px;
  padding: 0 6px;
  border-radius: 8px;
  background: #f1f5f9;
  color: #94a3b8;
  font-size: 11px;
  line-height: 18px;
}

.work-step-list {
  margin: 0;
  padding: 2px 18px 8px;
  max-height: 260px;
  overflow-y: auto;
  scrollbar-width: thin;
  scrollbar-color: #cbd5e1 transparent;

  &::-webkit-scrollbar {
    width: 6px;
  }

  &::-webkit-scrollbar-thumb {
    background: #cbd5e1;
    border-radius: 3px;
  }

  .work-step-row {
    display: flex;
    align-items: center;
    gap: 8px;
    min-height: 24px;
    color: #6b7280;
    font-size: 12px;
    line-height: 1.5;

    &.is-running {
      color: #4f46e5;
    }

    &.is-failed {
      color: #dc2626;
    }
  }

  .work-step-icon {
    flex-shrink: 0;

    &.is-disconnected {
      color: #d97706;
    }
  }

  .work-step-text {
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .work-step-duration {
    flex-shrink: 0;
    color: #9ca3af;
    font-size: 11px;
  }
}

.work-inline-image-list {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-top: 10px;
}

.work-inline-image-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
  max-width: min(100%, 420px);
}

.work-inline-image {
  display: block;
  width: auto;
  max-width: 100%;
  max-height: 420px;
  border: 1px solid #e5e7eb;
  border-radius: 8px;
  background: #f8fafc;
  cursor: zoom-in;

  ::v-deep img {
    max-height: 420px;
    object-fit: contain;
  }
}

.work-inline-image-placeholder {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
  width: 240px;
  height: 150px;
  border: 1px dashed #cbd5e1;
  border-radius: 8px;
  color: #94a3b8;
  font-size: 12px;
  cursor: pointer;
}

.work-inline-image-caption {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  color: #6b7280;
  font-size: 12px;

  > span:first-child {
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
}

.work-inline-image-download {
  flex-shrink: 0;
  cursor: pointer;
  color: #94a3b8;

  &:hover {
    color: #4f46e5;
  }
}

.work-artifact-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 10px;
}

.work-artifact-card {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  max-width: 100%;
  padding: 6px 10px;
  border: 1px solid #e5e7eb;
  border-radius: 8px;
  background: #f9fafb;
  color: #374151;
  font-size: 12px;
  cursor: pointer;
  transition: all 0.2s;

  &:hover {
    border-color: #a5b4fc;
    background: #eef2ff;
    color: #4f46e5;
  }
}

.work-artifact-icon {
  color: #6366f1;
}

.work-artifact-name {
  max-width: 240px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.work-artifact-action {
  color: #9ca3af;
  font-size: 11px;
}

.work-artifact-download {
  margin-left: 2px;
  padding-left: 8px;
  border-left: 1px solid #e5e7eb;
  color: #9ca3af;
  line-height: 1;

  &:hover {
    color: #4f46e5;
  }
}

/* 开启新会话：模式选择 */
.new-session-mode-options {
  display: flex;
  gap: 12px;
}

.new-session-mode-card {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 6px;
  padding: 16px;
  border: 1px solid #e5e7eb;
  border-radius: 12px;
  background: #fff;
  text-align: left;
  cursor: pointer;
  transition: all 0.2s;

  &:hover {
    border-color: #a5b4fc;
    background: #f5f7ff;
    box-shadow: 0 6px 16px rgba(79, 70, 229, 0.1);
  }

  &.is-work:hover {
    border-color: #6ee7b7;
    background: #f0fdf4;
    box-shadow: 0 6px 16px rgba(5, 150, 105, 0.1);
  }

  &.is-disabled,
  &:disabled {
    cursor: not-allowed;
    opacity: 0.55;
  }

  &.is-disabled:hover,
  &:disabled:hover {
    border-color: #e5e7eb;
    background: #fff;
    box-shadow: none;
  }
}

.new-session-mode-icon {
  font-size: 22px;
  color: #6366f1;
}

.new-session-mode-card.is-work .new-session-mode-icon {
  color: #059669;
}

.new-session-mode-title {
  font-size: 15px;
  font-weight: 600;
  color: #111827;
}

.new-session-mode-desc {
  font-size: 12px;
  line-height: 1.5;
  color: #6b7280;
}
</style>

<style>
/* 通用智能体知识库逐库选择弹层（popover 挂载在 body，使用全局样式） */
.kb-selector-popper .kb-selector {
  padding: 2px 4px;
}
.kb-selector-popper .kb-selector-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-bottom: 6px;
  border-bottom: 1px solid #ebeef5;
}
.kb-selector-popper .kb-selector-count {
  font-size: 12px;
  color: #909399;
}
.kb-selector-popper .kb-selector-groups {
  max-height: 280px;
  overflow-y: auto;
  padding: 4px 0;
}
.kb-selector-popper .kb-selector-group-title {
  margin: 8px 0 4px;
  font-size: 12px;
  color: #909399;
}
.kb-selector-popper .kb-selector .el-checkbox {
  display: block;
  margin-right: 0;
  margin-bottom: 2px;
}
.kb-selector-popper .kb-selector-foot {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  padding-top: 6px;
  border-top: 1px solid #ebeef5;
}
.knowledge-base-tag .kb-caret {
  margin-left: 4px;
  padding: 0 2px;
  cursor: pointer;
}
</style>

<style lang="scss" scoped>
/* 定时任务入口 */
.btn-schedule-entry {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  width: 100%;
  height: 40px;
  padding: 0 12px;
  margin-bottom: 12px;
  border: 1px solid #e5e7eb;
  border-radius: 12px;
  background: #ffffff;
  color: #374151;
  font-size: 14px;
  font-weight: 500;
  cursor: pointer;
  box-shadow: 0 3px 10px rgba(15, 23, 42, 0.04);
  transition: background 0.15s ease, border-color 0.15s ease, box-shadow 0.15s ease;
  box-sizing: border-box;

  i {
    font-size: 16px;
    color: #6d28d9;
  }

  &:hover {
    background: rgba(109, 40, 217, 0.04);
    border-color: #d8d0f5;
  }

  &.active {
    border-color: #c7d2fe;
    background: #eef2ff;
    color: #4f46e5;
  }
}

.schedule-entry-badge {
  min-width: 18px;
  height: 18px;
  padding: 0 5px;
  border-radius: 9px;
  background: #ff4d4f;
  color: #ffffff;
  font-size: 11px;
  line-height: 18px;
  text-align: center;
}

.agent-chat-page.session-sidebar-collapsed:not(.is-compact-layout) .btn-schedule-entry {
  order: 4;
  align-self: center;
  width: 40px;
  height: 40px;
  padding: 0;
  margin-bottom: 10px;

  .btn-schedule-label {
    display: none;
  }

  .schedule-entry-badge {
    position: absolute;
    top: -4px;
    right: -4px;
  }
}

.session-schedule-icon {
  flex: none;
  margin-right: 4px;
  color: #6d28d9;
  font-size: 12px;
}

.session-mode-badge.is-schedule {
  background: #f0edff;
  color: #5146d4;
}

.chat-area--schedule {
  display: flex;
  flex-direction: column;
  padding: 0;
  overflow: hidden;
}

.schedule-progress-block {
  margin: 12px 0 4px;
  padding: 12px 14px;
  border: 1px solid #e5e0ff;
  border-radius: 10px;
  background: #faf9ff;
}

.schedule-progress-head {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 6px;
  color: #5146d4;
  font-size: 12px;
}

.schedule-progress-text {
  margin: 0;
  max-height: 240px;
  overflow-y: auto;
  color: #3f4652;
  font-family: inherit;
  font-size: 13px;
  line-height: 20px;
  white-space: pre-wrap;
  word-break: break-word;
}

@media (max-width: 780px) {
  .schedule-progress-block {
    margin: 10px 0 4px;
    padding: 10px 12px;
  }
}

.schedule-proposal-list {
  margin-top: 4px;
}

.schedule-proposal-sync-error {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 6px 0;
  padding: 6px 10px;
  border-radius: 4px;
  background: #fdf6ec;
  color: #b88230;
  font-size: 12px;
}
</style>

