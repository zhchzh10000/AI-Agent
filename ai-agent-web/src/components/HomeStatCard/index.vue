<template>
  <div class="dist-panel" v-loading="loading">
    <div class="panel-header">
      <div class="panel-title-wrap">
        <h3 class="panel-title">文档分布</h3>
        <span class="panel-subtitle">存量排行与所选区间每日新增</span>
      </div>
      <div class="panel-header-extra">
        <span class="queue-status-pill" title="文档处理队列（处理中/待处理），可点刷新">
          <span class="qs-item qs-processing"><i class="el-icon-loading"></i>处理中 <b>{{ queueStatus.processing }}</b></span>
          <span class="qs-sep">/</span>
          <span class="qs-item qs-queued">待处理 <b>{{ queueStatus.queued }}</b></span>
          <i class="el-icon-refresh qs-refresh" title="刷新" @click="$emit('refresh-queue')"></i>
        </span>
        <span class="panel-extra" v-if="rangeText">{{ rangeText }}</span>
      </div>
    </div>

    <div class="dist-body" :class="{ 'has-dept': isAdmin }">
      <!-- 部门统计（最左，点击联动筛选下方知识库 & 联动首页可用文档数 KPI） -->
      <div v-if="isAdmin" class="rank-block">
        <div class="rank-head">
          <span class="rank-head-title">各部门可用文档数</span>
          <span class="rank-head-count">{{ deptBars.length }} 个部门</span>
        </div>
        <div class="rank-list" v-if="deptBars.length">
          <div
            class="rank-item dept-item"
            :class="{ 'is-active': activeDeptId === null }"
            @click="selectDept(null)"
          >
            <div class="rank-index rank-index-all"><i class="el-icon-document"></i></div>
            <div class="rank-main">
              <div class="rank-meta">
                <span class="rank-name">全部部门</span>
                <span class="rank-value">{{ totalDeptDocCount }}</span>
              </div>
              <div class="rank-track">
                <div class="rank-fill rank-fill-dept" :style="{ width: deptTotalPercent + '%' }" />
              </div>
            </div>
          </div>
          <div
            class="rank-item dept-item"
            v-for="(item, idx) in deptBars"
            :key="'dept' + idx"
            :class="{ 'is-top': idx < 3, 'is-active': activeDeptId === item.deptId }"
            @click="selectDept(item)"
          >
            <div class="rank-index">{{ idx + 1 }}</div>
            <div class="rank-main">
              <div class="rank-meta">
                <span class="rank-name" :title="item.name">{{ item.name }}</span>
                <span class="rank-value">{{ item.value }}</span>
              </div>
              <div class="rank-track">
                <div
                  class="rank-fill rank-fill-dept"
                  :class="{ 'is-empty': item.value === 0 }"
                  :style="{ width: item.percent + '%' }"
                />
              </div>
            </div>
          </div>
        </div>
        <el-empty v-else :image-size="60" description="暂无数据" />
      </div>

      <!-- 各知识库可用文档数（按选中部门过滤，一级/二级目录回显） -->
      <div class="rank-block">
        <div class="rank-head">
          <span class="rank-head-title">各知识库可用文档数</span>
          <span class="rank-head-count">{{ activeDeptLabel }} · {{ visibleKbTotalDocCount }}</span>
        </div>
        <div class="rank-list" v-if="visibleKbBars.length">
          <div
            class="rank-item"
            v-for="(item, idx) in visibleKbBars"
            :key="'kb' + idx"
            :class="{ 'is-top': idx < 3 }"
          >
            <div class="rank-index">{{ idx + 1 }}</div>
            <div class="rank-main">
              <div class="rank-meta">
                <span class="rank-name" :title="item.name">{{ item.name }}</span>
                <span class="rank-value">{{ item.value }}</span>
              </div>
              <div class="rank-track">
                <div
                  class="rank-fill rank-fill-kb"
                  :class="{ 'is-empty': item.value === 0 }"
                  :style="{ width: item.percent + '%' }"
                />
              </div>
            </div>
          </div>
        </div>
        <el-empty v-else :image-size="60" description="该部门暂无知识库" />
      </div>

      <div class="trend-block">
        <div class="rank-head">
          <span class="rank-head-title">每日新增文档</span>
          <span class="rank-head-count">区间趋势</span>
        </div>
        <div class="trend-chart" ref="dailyChartRef"></div>
      </div>
    </div>
  </div>
</template>

<script>
import * as echarts from 'echarts'
import 'echarts/theme/macarons'

export default {
  name: 'HomeStatCard',
  props: {
    knowledgeStats: {
      type: Object,
      default: () => ({})
    },
    deptDocList: {
      type: Array,
      default: () => []
    },
    loading: {
      type: Boolean,
      default: false
    },
    dateRange: {
      type: Array,
      default: () => []
    },
    queueStatus: {
      type: Object,
      default: () => ({ processing: 0, queued: 0 })
    }
  },
  data() {
    return {
      dailyChart: null,
      _chartResizeObserver: null,
      /** 当前选中的部门（null=全部）；用于过滤下方知识库列并联动父级可用文档数 KPI */
      activeDeptId: null,
      activeDeptName: ''
    }
  },
  computed: {
    roles() {
      return this.$store.getters && this.$store.getters.roles ? this.$store.getters.roles : []
    },
    isAdmin() {
      return Array.isArray(this.roles) && this.roles.some(r => r === 'admin')
    },
    kbBars() {
      const list = (this.knowledgeStats.list || []).slice().sort((a, b) => (b.docCount || 0) - (a.docCount || 0))
      const max = list.length ? Math.max(...list.map(k => k.docCount || 0), 1) : 1
      return list.map(k => {
        const value = k.docCount || 0
        return {
          name: this.formatKbName(k),
          value,
          percent: this.toBarPercent(value, max),
          deptId: k.deptId
        }
      })
    },
    /** 按当前选中部门过滤后的知识库列表（null=全部） */
    visibleKbBars() {
      if (this.activeDeptId === null) return this.kbBars
      return this.kbBars.filter(k => k.deptId === this.activeDeptId)
    },
    /** 「各知识库可用文档数」右上角的文档总数（当前部门下各知识库 docCount 之和） */
    visibleKbTotalDocCount() {
      return this.visibleKbBars.reduce((s, k) => s + (k.value || 0), 0)
    },
    totalDeptDocCount() {
      return (this.deptDocList || []).reduce((s, d) => s + (d.docCount || 0), 0)
    },
    deptTotalPercent() {
      const max = this.deptBars.length ? Math.max(...this.deptBars.map(d => d.value), 1) : 1
      return this.toBarPercent(this.totalDeptDocCount, max)
    },
    activeDeptLabel() {
      return this.activeDeptId === null ? '全部' : this.activeDeptName
    },
    deptBars() {
      const list = (this.deptDocList || []).slice().sort((a, b) => (b.docCount || 0) - (a.docCount || 0))
      const max = list.length ? Math.max(...list.map(d => d.docCount || 0), 1) : 1
      return list.map(d => {
        const value = d.docCount || 0
        return {
          deptId: d.deptId,
          name: String(d.deptName || '未知部门').trim(),
          value,
          percent: this.toBarPercent(value, max)
        }
      })
    },
    rangeText() {
      const [start, end] = this.dateRange || []
      if (!start || !end) return ''
      return `${start} 至 ${end}`
    },
    dailySeries() {
      return (this.knowledgeStats.dailyDocCount || []).map(d => ({
        date: d.date,
        count: d.count || 0
      }))
    }
  },
  watch: {
    dailySeries: {
      deep: true,
      handler() {
        this.$nextTick(() => this.updateDailyChart())
      }
    },
    loading(val) {
      if (!val) this.$nextTick(() => this.updateDailyChart())
    }
  },
  mounted() {
    this.$nextTick(() => {
      this.updateDailyChart()
      this.bindChartResize()
    })
    window.addEventListener('resize', this.handleResize)
  },
  beforeDestroy() {
    window.removeEventListener('resize', this.handleResize)
    if (this._chartResizeObserver) {
      this._chartResizeObserver.disconnect()
      this._chartResizeObserver = null
    }
    if (this.dailyChart) {
      this.dailyChart.dispose()
      this.dailyChart = null
    }
  },
  methods: {
    formatKbName(k) {
      const name = String(k.kbName || k.name || k.kb_name || '').trim() || '未命名'
      const parent = String(
        k.parentName ||
        k.parent_name ||
        k.kbParentName ||
        k.kb_parent_name ||
        ''
      ).trim()
      if (!parent || parent === name) return name
      return `${parent}/${name}`
    },
    toBarPercent(value, max) {
      if (!value) return 0
      const pct = (value / max) * 100
      return Math.max(pct, 6)
    },
    /**
     * 部门点击联动：主视图（首页可用文档数 KPI）与下方知识库列按所选部门过滤。
     * item 为 null 表示「全部部门」（复位）；再次点击同一部门也复位。
     */
    selectDept(item) {
      if (item && item.deptId === this.activeDeptId) {
        // 再次点击同一部门 = 复位到「全部」
        item = null
      }
      if (item === null) {
        this.activeDeptId = null
        this.activeDeptName = ''
      } else {
        this.activeDeptId = item.deptId
        this.activeDeptName = item.name
      }
      this.$emit('select-dept', item === null ? null : { deptId: item.deptId, deptName: item.name, docCount: item.value })
    },
    handleResize() {
      this.dailyChart && this.dailyChart.resize()
    },
    bindChartResize() {
      const wrap = this.$refs.dailyChartRef
      if (!wrap || typeof ResizeObserver === 'undefined') return
      if (this._chartResizeObserver) this._chartResizeObserver.disconnect()
      this._chartResizeObserver = new ResizeObserver(() => {
        this.dailyChart && this.dailyChart.resize()
      })
      this._chartResizeObserver.observe(wrap)
    },
    updateDailyChart() {
      const wrap = this.$refs.dailyChartRef
      if (!wrap || this.loading) return
      const daily = this.dailySeries
      if (!this.dailyChart) {
        this.dailyChart = echarts.init(wrap, 'macarons')
      }
      this.dailyChart.setOption({
        backgroundColor: 'transparent',
        tooltip: { trigger: 'axis' },
        grid: { left: 8, right: 12, top: 20, bottom: 4, containLabel: true },
        xAxis: {
          type: 'category',
          data: daily.map(d => d.date),
          boundaryGap: false,
          axisTick: { show: false },
          axisLine: { lineStyle: { color: '#d9e4f0' } },
          axisLabel: {
            color: '#7a8ba0',
            fontSize: 11,
            hideOverlap: true
          }
        },
        yAxis: {
          type: 'value',
          minInterval: 1,
          axisTick: { show: false },
          axisLine: { show: false },
          axisLabel: { color: '#7a8ba0', fontSize: 11 },
          splitLine: { lineStyle: { color: 'rgba(106, 153, 201, 0.18)', type: 'dashed' } }
        },
        series: [{
          name: '新增文档',
          type: 'line',
          smooth: true,
          showSymbol: false,
          data: daily.map(d => d.count),
          lineStyle: { width: 2.2, color: '#2F88FF' },
          itemStyle: { color: '#2F88FF' },
          areaStyle: {
            color: {
              type: 'linear',
              x: 0, y: 0, x2: 0, y2: 1,
              colorStops: [
                { offset: 0, color: 'rgba(47,136,255,0.28)' },
                { offset: 1, color: 'rgba(47,136,255,0.02)' }
              ]
            }
          }
        }]
      })
      this.$nextTick(() => this.dailyChart && this.dailyChart.resize())
    }
  }
}
</script>

<style scoped lang="scss">
.dist-panel {
  background: #fff;
  border-radius: 12px;
  padding: 12px 16px 10px;
  border: 1px solid #e8eef6;
  box-shadow: 0 1px 2px rgba(16, 38, 73, 0.04);
  height: 100%;
  min-height: 0;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.panel-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
  flex-shrink: 0;
}
.panel-header-extra {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}
.queue-status-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: #606266;
  background: #f5f7fa;
  border: 1px solid #e4e7ed;
  border-radius: 16px;
  padding: 4px 10px;
  white-space: nowrap;
  .qs-processing { color: #e6a23c; }
  .qs-processing b { color: #d48806; }
  .qs-queued b { color: #606266; }
  .qs-sep { color: #c0c4cc; }
  .qs-refresh {
    cursor: pointer;
    color: #909399;
    margin-left: 2px;
    transition: color 0.2s, transform 0.2s;
    &:hover {
      color: #409eff;
      transform: rotate(90deg);
    }
  }
}
.panel-title-wrap {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.panel-title {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
  color: #1f2a37;
}
.panel-subtitle {
  font-size: 12px;
  color: #8a97a8;
}
.panel-extra {
  font-size: 12px;
  color: #8a97a8;
  white-space: nowrap;
  padding: 4px 10px;
  background: #f4f7fb;
  border-radius: 999px;
}

/* 知识库 | 部门 | 每日新增：一行三栏；无部门时知识库+趋势两栏 */
.dist-body {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1.15fr);
  gap: 12px;
  align-items: stretch;
  &.has-dept {
    grid-template-columns: minmax(0, 1fr) minmax(0, 1fr) minmax(0, 1.2fr);
  }
}
@media (max-width: 1100px) {
  .dist-body,
  .dist-body.has-dept {
    grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
    min-height: 280px;
  }
  .trend-block {
    grid-column: 1 / -1;
  }
}
@media (max-width: 640px) {
  .dist-body,
  .dist-body.has-dept {
    grid-template-columns: 1fr;
  }
  .trend-block {
    grid-column: auto;
  }
}

.rank-block,
.trend-block {
  background: #f7f9fc;
  border: 1px solid #eef2f7;
  border-radius: 10px;
  padding: 10px 12px 8px;
  min-width: 0;
  min-height: 0;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.rank-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
  flex-shrink: 0;
}
.rank-head-title {
  font-size: 13px;
  font-weight: 600;
  color: #303133;
}
.rank-head-count {
  font-size: 12px;
  color: #909399;
}
.rank-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding-right: 4px;
  /* 隐藏滚动条，仍可滚动 */
  scrollbar-width: none; /* Firefox */
  -ms-overflow-style: none; /* IE/Edge */
  &::-webkit-scrollbar { display: none; } /* Chrome/Safari */
}
.rank-item {
  display: flex;
  align-items: flex-start;
  gap: 8px;
}
/* 部门统计列：整行可点击 + 选中高亮 */
.dept-item {
  cursor: pointer;
  padding: 5px 6px;
  margin: 0 -6px;
  border-radius: 8px;
  border: 1px solid transparent;
  transition: all 0.18s ease;
  &:hover {
    background: #f0f5fc;
  }
  &.is-active {
    background: #eaf3ff;
    border-color: #bcd8ff;
    .rank-index { background: #2f88ff; color: #fff; }
    .rank-name { color: #165d9c; font-weight: 600; }
  }
}
.rank-index-all {
  background: #e8eef6;
  color: #5d6b7c;
}
.rank-index .el-icon-document { font-size: 11px; }
.rank-index {
  width: 20px;
  height: 20px;
  flex-shrink: 0;
  margin-top: 1px;
  border-radius: 5px;
  background: #e8eef6;
  color: #5d6b7c;
  font-size: 11px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
}
.rank-item.is-top:nth-child(1) .rank-index {
  background: #fff4d6;
  color: #c08408;
}
.rank-item.is-top:nth-child(2) .rank-index {
  background: #eef2f6;
  color: #64748b;
}
.rank-item.is-top:nth-child(3) .rank-index {
  background: #f8e8dc;
  color: #b45309;
}
.rank-main {
  flex: 1;
  min-width: 0;
}
.rank-meta {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 3px;
}
.rank-name {
  min-width: 0;
  color: #3d4a5c;
  font-size: 12px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.rank-value {
  flex-shrink: 0;
  font-size: 12px;
  font-weight: 700;
  color: #1f2a37;
  font-variant-numeric: tabular-nums;
}
.rank-track {
  height: 6px;
  background: #e8edf3;
  border-radius: 999px;
  overflow: hidden;
}
.rank-fill {
  height: 100%;
  border-radius: 999px;
  transition: width 0.45s ease;
  min-width: 6px;
}
.rank-fill.is-empty {
  min-width: 0;
  width: 0 !important;
}
.rank-fill-kb {
  background: linear-gradient(90deg, #2f88ff, #5aa7ff);
}
.rank-fill-dept {
  background: linear-gradient(90deg, #ff9f43, #ffc078);
}
.trend-chart {
  flex: 1;
  min-height: 0;
  width: 100%;
  height: auto;
}
</style>
