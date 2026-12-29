<template>
  <div v-if="visibleChips.length" class="session-kb-supplement-stats" :title="statsTitle">
    <span
      v-for="item in visibleChips"
      :key="item.key"
      class="session-kb-stat"
      :class="item.toneClass"
    >
      <i :class="[item.icon, 'session-kb-stat-icon']" aria-hidden="true" />
      <span class="session-kb-stat-num">{{ item.value }}</span>
    </span>
  </div>
</template>

<script>
import { buildKbSupplementStatChips } from '@/utils/chatKbSupplement'

/** 侧栏会话条目内：仅展示有数量的状态（图标+数字） */
export default {
  name: 'ChatKbSupplementSidebarStats',
  props: {
    stats: {
      type: Object,
      default: () => ({})
    },
    /** 侧栏紧凑：不展示「已提交」总数，仅展示各状态 */
    compact: {
      type: Boolean,
      default: false
    }
  },
  computed: {
    statChips() {
      return buildKbSupplementStatChips(this.stats)
    },
    visibleChips() {
      let chips = this.statChips.filter(c => c.value > 0)
      if (this.compact) {
        chips = chips.filter(c => c.key !== 'total')
      }
      return chips
    },
    statsTitle() {
      return this.visibleChips.map(c => `${c.label} ${c.value}`).join('，')
    }
  }
}
</script>

<style lang="scss" scoped>
.session-kb-supplement-stats {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-wrap: nowrap;
  align-items: center;
  justify-content: flex-end;
  gap: 3px;
  overflow-x: auto;
  overflow-y: hidden;
  -webkit-overflow-scrolling: touch;
  scrollbar-width: none;

  &::-webkit-scrollbar {
    display: none;
  }
}

.session-kb-stat {
  display: inline-flex;
  align-items: center;
  flex-shrink: 0;
  gap: 1px;
  padding: 0 4px;
  height: 16px;
  border-radius: 4px;
  font-size: 10px;
  font-weight: 600;
  line-height: 1;
  box-sizing: border-box;
}

.session-kb-stat-icon {
  font-size: 10px;
}

.session-kb-stat-num {
  font-size: 10px;
  min-width: 0.4em;
}

.kb-supplement-stat--total {
  color: #1d4ed8;
  background: #eff6ff;
}

.kb-supplement-stat--pending {
  color: #d97706;
  background: #fffbeb;
}

.kb-supplement-stat--enabled {
  color: #059669;
  background: #ecfdf5;
}

.kb-supplement-stat--rejected {
  color: #dc2626;
  background: #fef2f2;
}

.kb-supplement-stat--withdrawn {
  color: #64748b;
  background: #f1f5f9;
}

.kb-supplement-stat--failed {
  color: #dc2626;
  background: #fef2f2;
}

@media (max-width: 768px) {
  .session-kb-stat {
    height: 15px;
    padding: 0 3px;
  }

  .session-kb-stat-icon,
  .session-kb-stat-num {
    font-size: 9px;
  }
}
</style>
