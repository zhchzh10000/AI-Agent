<template>
  <button
    type="button"
    class="kb-supplement-trigger"
    :title="triggerTitle"
    :aria-label="triggerTitle"
    @click.stop="$emit('open')"
  >
    <span class="kb-supplement-trigger-icon-wrap">
      <i class="el-icon-folder-add trigger-icon" aria-hidden="true" />
      <span
        v-if="badgeCount > 0"
        class="kb-supplement-trigger-badge"
        :title="badgeTitle"
      >{{ badgeCount > 99 ? '99+' : badgeCount }}</span>
    </span>
    <span class="trigger-text">补充录入</span>
  </button>
</template>

<script>
export default {
  name: 'ChatKbSupplementStatsBar',
  props: {
    /** 已驳回条数 */
    rejectedCount: { type: Number, default: 0 },
    /** session=当前会话；agent=本智能体合计（侧栏对话记录） */
    badgeScope: { type: String, default: 'session' }
  },
  computed: {
    badgeCount() {
      return Number(this.rejectedCount) || 0
    },
    badgeScopeLabel() {
      return this.badgeScope === 'agent' ? '本智能体' : '当前会话'
    },
    badgeTitle() {
      return `${this.badgeScopeLabel}已驳回 ${this.badgeCount} 条`
    },
    triggerTitle() {
      const base = '补充录入知识库，可手动录入且不关联会话问答'
      if (this.badgeCount > 0) {
        return `${base}（${this.badgeTitle}）`
      }
      return base
    }
  }
}
</script>

<style lang="scss" scoped>
.kb-supplement-trigger {
  position: relative;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 6px 12px;
  border: 1px solid #e2e8f0;
  border-radius: 20px;
  background: linear-gradient(135deg, #ffffff 0%, #f8fafc 100%);
  color: #475569;
  cursor: pointer;
  box-sizing: border-box;
  box-shadow: 0 1px 2px rgba(0, 0, 0, 0.03);
  -webkit-tap-highlight-color: transparent;
  transition: background 0.2s ease, border-color 0.2s ease, box-shadow 0.2s ease, transform 0.2s ease, color 0.2s ease;
  user-select: none;
  flex-shrink: 0;

  &:hover {
    background: linear-gradient(135deg, #f5f3ff 0%, #eef2ff 100%);
    border-color: #c7d2fe;
    color: #4338ca;
    box-shadow: 0 2px 8px rgba(99, 102, 241, 0.12);
    transform: translateY(-1px);
  }

  &:active {
    transform: translateY(0);
  }
}

.kb-supplement-trigger-icon-wrap {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.trigger-icon {
  font-size: 14px;
  color: #6366f1;
  line-height: 1;
}

.kb-supplement-trigger-badge {
  position: absolute;
  top: -6px;
  right: -8px;
  min-width: 14px;
  height: 14px;
  padding: 0 3px;
  border-radius: 7px;
  background: #dc2626;
  color: #fff;
  font-size: 9px;
  font-weight: 700;
  line-height: 14px;
  text-align: center;
  box-sizing: border-box;
  border: 1.5px solid #fff;
  box-shadow: 0 1px 3px rgba(220, 38, 38, 0.35);
  pointer-events: none;
}

.trigger-text {
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.01em;
  line-height: 1.2;
}

@media (max-width: 768px) {
  .kb-supplement-trigger {
    flex-shrink: 0;
    padding: 4px 6px;
    border-radius: 16px;
    gap: 0;
  }

  .trigger-text {
    display: none;
  }

  .trigger-icon {
    font-size: 15px;
  }
}
</style>
