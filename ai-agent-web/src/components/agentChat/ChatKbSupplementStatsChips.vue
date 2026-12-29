<template>
  <div class="kb-supplement-stats-chips" :class="['layout-' + layout, { compact: compact }]">
    <span
      v-for="item in statChips"
      :key="item.key"
      class="stats-chip"
      :class="item.toneClass"
      :title="item.label + ' ' + item.value"
    >
      <i :class="[item.icon, 'stats-chip-icon']" aria-hidden="true" />
      <span class="stats-chip-label">{{ item.label }}</span>
      <span class="stats-chip-value">{{ item.value }}</span>
    </span>
  </div>
</template>

<script>
import { buildKbSupplementStatChips } from '@/utils/chatKbSupplement'

export default {
  name: 'ChatKbSupplementStatsChips',
  props: {
    stats: {
      type: Object,
      default: () => ({})
    },
    /** row：单行横向滚动；wrap：侧栏等多行换行 */
    layout: {
      type: String,
      default: 'row',
      validator: v => ['row', 'wrap'].includes(v)
    },
    /** 仅显示图标与数字（侧栏等窄区域） */
    compact: {
      type: Boolean,
      default: false
    }
  },
  computed: {
    statChips() {
      return buildKbSupplementStatChips(this.stats)
    }
  }
}
</script>

<style lang="scss" scoped>
.kb-supplement-stats-chips {
  display: flex;
  align-items: center;
  gap: 6px;
  box-sizing: border-box;

  &.layout-row {
    flex-wrap: nowrap;
    overflow-x: auto;
    overflow-y: hidden;
    -webkit-overflow-scrolling: touch;
    scrollbar-width: none;

    &::-webkit-scrollbar {
      display: none;
    }
  }

  &.layout-wrap {
    flex-wrap: wrap;
  }
}

.stats-chip {
  display: inline-flex;
  align-items: center;
  flex-shrink: 0;
  gap: 3px;
  padding: 3px 8px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 600;
  line-height: 1.3;
  white-space: nowrap;
}

.stats-chip-icon {
  font-size: 13px;
  line-height: 1;
}

.stats-chip-label {
  font-weight: 500;
}

.stats-chip-value {
  font-weight: 700;
  min-width: 0.6em;
  text-align: center;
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

.compact .stats-chip-label {
  display: none;
}

@media (max-width: 768px) {
  .layout-row:not(.compact) .stats-chip-label {
    display: none;
  }

  .stats-chip {
    padding: 2px 6px;
    font-size: 10px;
  }

  .stats-chip-icon {
    font-size: 12px;
  }
}
</style>
