<template>
  <aside class="ac-session-sidebar" v-loading="loading">
    <div class="ac-session-sidebar__head">
      <div v-if="agentName" class="ac-session-sidebar__agent">
        <div class="ac-session-sidebar__agent-icon" aria-hidden="true">
          <svg viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
            <path d="M12 2L2 7L12 12L22 7L12 2Z" fill="url(#acGrad1)" />
            <path d="M2 17L12 22L22 17" stroke="url(#acGrad2)" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" />
            <path d="M2 12L12 17L22 12" stroke="url(#acGrad2)" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" />
            <defs>
              <linearGradient id="acGrad1" x1="0%" y1="0%" x2="100%" y2="100%">
                <stop offset="0%" style="stop-color:#3b82f6;stop-opacity:1" />
                <stop offset="100%" style="stop-color:#8b5cf6;stop-opacity:1" />
              </linearGradient>
              <linearGradient id="acGrad2" x1="0%" y1="0%" x2="100%" y2="100%">
                <stop offset="0%" style="stop-color:#3b82f6;stop-opacity:1" />
                <stop offset="100%" style="stop-color:#8b5cf6;stop-opacity:1" />
              </linearGradient>
            </defs>
          </svg>
        </div>
        <div class="ac-session-sidebar__agent-text">
          <div class="ac-session-sidebar__agent-name">{{ agentName }}</div>
        </div>
      </div>
      <el-button
        type="primary"
        size="mini"
        icon="el-icon-plus"
        class="ac-session-sidebar__new-btn"
        :loading="creating"
        :disabled="creating"
        @click="$emit('create-session')"
      >
        开启新对话
      </el-button>
    </div>

    <div class="ac-session-sidebar__label">
      <i class="el-icon-chat-line-round" />
      <span>对话记录</span>
    </div>

    <div class="ac-session-sidebar__list">
      <div v-if="missingAgent" class="ac-session-sidebar__empty">
        <div>暂无智能体上下文</div>
        <div class="ac-session-sidebar__empty-hint">请先从智能体管理进入对话，或点击下方按钮</div>
        <el-button type="text" size="mini" class="ac-session-sidebar__empty-btn" @click="$emit('go-agent-chat')">
          前往智能体
        </el-button>
      </div>
      <template v-else>
      <div
        v-for="item in sessions"
        :key="item.id"
        class="ac-session-sidebar__item"
        :class="{ 'is-active': item.id === activeSessionId }"
        @click="$emit('select-session', item.id)"
      >
        <div class="ac-session-sidebar__item-main">
          <span class="ac-session-sidebar__item-title" :title="item.title">{{ item.title || '未命名会话' }}</span>
          <span v-if="item.createTime" class="ac-session-sidebar__item-meta">{{ formatTime(item.createTime) }}</span>
        </div>
        <button
          type="button"
          class="ac-session-sidebar__item-del"
          title="删除会话"
          @click.stop="$emit('delete-session', item)"
        >
          <i class="el-icon-delete" />
        </button>
      </div>
      <div v-if="!loading && !sessions.length" class="ac-session-sidebar__empty">
        <div>暂无会话</div>
        <div class="ac-session-sidebar__empty-hint">点击「开启新对话」开始交流</div>
      </div>
      </template>
    </div>
  </aside>
</template>

<script>
export default {
  name: 'AgentChatSessionSidebar',
  props: {
    sessions: {
      type: Array,
      default: () => []
    },
    activeSessionId: {
      type: [Number, String],
      default: null
    },
    agentName: {
      type: String,
      default: ''
    },
    loading: {
      type: Boolean,
      default: false
    },
    creating: {
      type: Boolean,
      default: false
    },
    missingAgent: {
      type: Boolean,
      default: false
    }
  },
  methods: {
    formatTime(t) {
      if (!t) return ''
      const d = new Date(t)
      if (Number.isNaN(d.getTime())) return ''
      const now = new Date()
      const sameDay = d.toDateString() === now.toDateString()
      const pad = (n) => (n < 10 ? '0' + n : '' + n)
      if (sameDay) return `${pad(d.getHours())}:${pad(d.getMinutes())}`
      return `${d.getMonth() + 1}/${d.getDate()}`
    }
  }
}
</script>

<style lang="scss" scoped>
.ac-session-sidebar {
  flex: 0 0 260px;
  width: 260px;
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  border-right: 1px solid #e8ecf1;
  background: linear-gradient(180deg, #fafbfc 0%, #f5f7fa 100%);
}

.ac-session-sidebar__head {
  flex-shrink: 0;
  padding: 14px 12px 10px;
  border-bottom: 1px solid #e8ecf1;
}

.ac-session-sidebar__agent {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 10px;
}

.ac-session-sidebar__agent-icon {
  width: 36px;
  height: 36px;
  flex-shrink: 0;

  svg {
    width: 100%;
    height: 100%;
  }
}

.ac-session-sidebar__agent-name {
  font-size: 14px;
  font-weight: 600;
  color: #1e293b;
  line-height: 1.3;
}

.ac-session-sidebar__new-btn {
  width: 100%;
}

.ac-session-sidebar__label {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 10px 14px 6px;
  font-size: 12px;
  font-weight: 600;
  color: #64748b;
  text-transform: none;
}

.ac-session-sidebar__list {
  flex: 1 1 0%;
  min-height: 0;
  overflow-y: auto;
  padding: 4px 8px 12px;
}

.ac-session-sidebar__item {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  padding: 8px 10px;
  border-radius: 8px;
  cursor: pointer;
  transition: background 0.15s;

  &:hover {
    background: rgba(59, 130, 246, 0.06);
  }

  &.is-active {
    background: rgba(59, 130, 246, 0.12);

    .ac-session-sidebar__item-title {
      color: #2563eb;
      font-weight: 600;
    }
  }
}

.ac-session-sidebar__item-main {
  flex: 1 1 0%;
  min-width: 0;
}

.ac-session-sidebar__item-title {
  display: block;
  font-size: 13px;
  color: #334155;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.ac-session-sidebar__item-meta {
  display: block;
  margin-top: 2px;
  font-size: 11px;
  color: #94a3b8;
}

.ac-session-sidebar__item-del {
  flex-shrink: 0;
  border: none;
  background: transparent;
  color: #94a3b8;
  padding: 2px 4px;
  cursor: pointer;
  border-radius: 4px;

  &:hover {
    color: #ef4444;
    background: rgba(239, 68, 68, 0.08);
  }
}

.ac-session-sidebar__empty {
  padding: 24px 12px;
  text-align: center;
  font-size: 13px;
  color: #94a3b8;
}

.ac-session-sidebar__empty-hint {
  margin-top: 6px;
  font-size: 12px;
  color: #cbd5e1;
}

.ac-session-sidebar__empty-btn {
  margin-top: 10px;
}

@media screen and (max-width: 768px) {
  .ac-session-sidebar {
    flex-basis: 220px;
    width: 220px;
  }
}
</style>
