<template>
  <div class="app-container skill-center" v-loading="loading">
    <div class="skill-center-inner skill-main">
      <div class="skill-main-grow">
        <header class="skill-page-header">
          <div class="skill-page-header__intro">
            <h1 class="skill-page-title">技能中心</h1>
            <p class="skill-page-subtitle">创建、发布与使用可复用技能</p>
          </div>
          <div class="skill-toolbar-row">
        <el-input
          v-model="query.searchKeyword"
          class="skill-search"
          placeholder="搜索技能..."
          clearable
          prefix-icon="el-icon-search"
          size="small"
          @keyup.enter.native="searchImmediate"
        />
        <el-button
          v-hasPermi="['know:skill:add']"
          type="primary"
          size="small"
          icon="el-icon-plus"
          class="skill-btn-create"
          @click="goCreate"
        >
          新建技能
        </el-button>
          </div>
        </header>

      <div class="skill-card-grid">
        <div
          v-for="row in list"
          :key="row.id"
          class="skill-card-grid__item"
        >
          <div
            :class="['sk-card', row.isPublic === 1 ? 'sk-card--public' : 'sk-card--private']"
            @click="goDetail(row)"
          >
            <div class="sk-card-top">
              <div class="sk-card-title-row">
                <div class="sk-card-icon-box">
                  <img
                    v-if="cardIconUrl(row)"
                    :key="cardIconUrl(row) + row.id"
                    :src="cardIconUrl(row)"
                    alt=""
                    class="sk-card-icon-img"
                    @error="onCardIconError(row)"
                  >
                  <i v-else class="el-icon-document sk-card-icon-ph" aria-hidden="true" />
                </div>
                <h3 class="sk-card-title">{{ row.displayName || '未命名技能' }}</h3>
              </div>
              <div class="sk-card-meta-badges">
                <span class="sk-owner">@{{ row.createBy || '—' }}</span>
                <span
                  v-if="row.isPublic === 1"
                  class="sk-pill sk-pill--public"
                >公开</span>
                <span
                  v-else
                  class="sk-pill sk-pill--private"
                >私有</span>
                <span
                  v-if="row.publishStatus === 'open'"
                  class="sk-pill sk-pill--published"
                >已发布</span>
              </div>
            </div>

            <div class="sk-card-md">
              <div class="sk-card-md__tag-row">
                <div class="sk-tags">
                  <span class="sk-tags__name" :title="row.name || '—'">{{ row.name || '—' }}</span>
                  <span
                    v-for="(t, i) in tagArr(row)"
                    :key="i"
                    class="sk-tag"
                  >{{ t }}</span>
                </div>
              </div>
              <div
                class="sk-card-md__body"
                :title="skillMdPreviewPlain(row)"
              >{{ skillMdPreviewPlain(row) }}</div>
            </div>

            <div class="sk-card-actions" @click.stop>
              <el-button
                v-if="row.status === 'active'"
                type="primary"
                size="small"
                class="sk-btn-use"
                :disabled="useDisabled(row)"
                :title="row.skillType === 'tool' ? '工具型技能已下线' : ''"
                @click="goUse(row)"
              >
                立即使用
              </el-button>
              <el-dropdown
                v-if="isOwner(row)"
                trigger="click"
                class="sk-more-dropdown"
                placement="bottom-end"
                @command="cmd => handleSkillMore(cmd, row)"
              >
                <el-button
                  size="small"
                  plain
                  class="sk-btn-more"
                  title="更多"
                >
                  <i class="el-icon-more" />
                </el-button>
                <el-dropdown-menu slot="dropdown" class="sk-more-menu">
                  <el-dropdown-item command="visibility">
                    <i
                      :class="row.isPublic === 1 ? 'el-icon-lock' : 'el-icon-share'"
                      class="sk-more-item-ico"
                    />
                    {{ row.isPublic === 1 ? '私有' : '公开' }}
                  </el-dropdown-item>
                  <el-dropdown-item
                    v-if="row.publishStatus === 'open' && row.publishKey"
                    command="publishDetail"
                  >
                    <i class="el-icon-link sk-more-item-ico" />
                    发布详情
                  </el-dropdown-item>
                  <el-dropdown-item
                    v-hasPermi="['know:skill:remove']"
                    command="delete"
                    divided
                  >
                    <i class="el-icon-delete sk-more-item-ico sk-more-item-ico--danger" />
                    <span class="sk-more-item--danger">删除</span>
                  </el-dropdown-item>
                </el-dropdown-menu>
              </el-dropdown>
            </div>
          </div>
        </div>
      </div>

      <div v-if="!loading && list.length === 0" class="skill-empty">
        <i class="el-icon-document skill-empty-icon" aria-hidden="true" />
        <p class="skill-empty-text">{{ emptyText }}</p>
        <el-button
          v-hasPermi="['know:skill:add']"
          type="primary"
          size="small"
          icon="el-icon-plus"
          class="skill-empty-cta"
          @click="goCreate"
        >创建技能</el-button>
      </div>
      </div>

      <pagination
        v-show="total > 0"
        class="skill-pagination"
        :total="total"
        :page.sync="query.pageNum"
        :limit.sync="query.pageSize"
        @pagination="getList"
      />
    </div>
  </div>
</template>

<script>
import { listSkill, setSkillVisibility, delSkill } from '@/api/skill'
import { resolveSkillIconUrl } from '@/utils/skillIcon'
import { mapGetters } from 'vuex'
import Pagination from '@/components/Pagination'

export default {
  name: 'SkillCenter',
  components: { Pagination },
  data() {
    return {
      loading: false,
      list: [],
      total: 0,
      query: { pageNum: 1, pageSize: 12, searchKeyword: '' },
      _searchTimer: null
    }
  },
  computed: {
    ...mapGetters(['name']),
    emptyText() {
      return this.query.searchKeyword && this.query.searchKeyword.trim()
        ? '未找到匹配的技能'
        : '暂无技能'
    }
  },
  watch: {
    'query.searchKeyword'() {
      if (this._searchTimer) clearTimeout(this._searchTimer)
      this._searchTimer = setTimeout(() => {
        this.query.pageNum = 1
        this.getList()
      }, 400)
    }
  },
  created() {
    this.getList()
  },
  activated() {
    this.getList()
  },
  beforeDestroy() {
    if (this._searchTimer) clearTimeout(this._searchTimer)
  },
  methods: {
    searchImmediate() {
      if (this._searchTimer) clearTimeout(this._searchTimer)
      this.query.pageNum = 1
      this.getList()
    },
    isOwner(row) {
      return this.name && row.createBy === this.name
    },
    /** Figma：disabled={!isEditable && !skill.isPublic}，isEditable = owner && private */
    useDisabled(row) {
      // 工具型技能已下线：不再提供使用入口
      if (row && row.skillType === 'tool') return true
      if (row.isPublic === 1) return false
      return !this.isOwner(row)
    },
    tagArr(row) {
      if (!row.tags) return []
      return row.tags.split(',').map(s => s.trim()).filter(Boolean)
    },
    /** 卡片预览文案源：优先技能描述整段；无描述时再回退 SKILL.md 摘要 */
    skillMdPreviewText(row) {
      if (!row) return '暂无描述'
      const desc = (row.description || '').trim()
      if (desc) {
        return desc
      }
      const serverPreview = row.skillMdPreview != null ? row.skillMdPreview : row.skill_md_preview
      if (serverPreview != null && String(serverPreview).trim()) {
        return String(serverPreview).replace(/\r\n/g, '\n').replace(/\r/g, '\n').trimEnd()
      }
      const fullKeys = ['skillMd', 'skill_md', 'skillMarkdown', 'skill_markdown']
      for (let i = 0; i < fullKeys.length; i++) {
        const k = fullKeys[i]
        if (row[k] != null && String(row[k]).trim()) {
          return String(row[k]).trim()
        }
      }
      return '暂无描述'
    },
    /** 预览区：合并空白后的连续正文，卡片内默认单行省略，完整内容见 title */
    skillMdPreviewPlain(row) {
      const raw = this.skillMdPreviewText(row)
      return String(raw || '')
        .replace(/\r\n/g, '\n')
        .replace(/\r/g, '\n')
        .replace(/\n+/g, ' ')
        .replace(/\s+/g, ' ')
        .trim()
    },
    cardIconUrl(row) {
      if (!row || row._iconBroken) return ''
      return resolveSkillIconUrl(row.iconUrl)
    },
    onCardIconError(row) {
      this.$set(row, '_iconBroken', true)
    },
    getList() {
      this.loading = true
      listSkill(this.query)
        .then(res => {
          if (res && res.code === 200) {
            this.list = res.rows || []
            this.total = Number(res.total || 0)
          } else {
            this.list = []
            this.total = 0
          }
        })
        .finally(() => {
          this.loading = false
        })
    },
    goCreate() {
      this.$router.push('/skillCenter/create')
    },
    goDetail(row) {
      this.$router.push('/skillCenter/detail/' + row.id)
    },
    goUse(row) {
      this.$router.push('/skillCenter/use/' + row.id)
    },
    handleSkillMore(cmd, row) {
      if (cmd === 'visibility') {
        this.toggle(row)
      } else if (cmd === 'publishDetail') {
        this.openPublishDetail(row)
      } else if (cmd === 'delete') {
        this.removeSkill(row)
      }
    },
    openPublishDetail(row) {
      if (!row || !row.publishKey) return
      const basePath = (process.env.BASE_URL || '/').replace(/\/+$/, '') || ''
      const prefix = basePath ? basePath + '/' : '/'
      window.open(`${prefix}publish/skill/${row.publishKey}/detail`, '_blank')
    },
    removeSkill(row) {
      const name = (row && (row.displayName || row.name)) || '该技能'
      this.$confirm(`确定删除技能「${name}」？删除后不可恢复。`, '提示', {
        confirmButtonText: '删除',
        cancelButtonText: '取消',
        type: 'warning'
      })
        .then(() => delSkill(row.id))
        .then(res => {
          if (res && res.code === 200) {
            this.$message.success('已删除')
            this.getList()
          }
        })
        .catch(() => {})
    },
    toggle(row) {
      setSkillVisibility(row.id, row.isPublic !== 1)
        .then(res => {
          if (res && res.code === 200) {
            this.$message.success('已更新')
            this.getList()
          }
        })
    }
  }
}
</script>

<style scoped>
.skill-center {
  /* 勿用 height:100% 覆盖全局 .app-container 的 calc(100vh - 90px)，否则 flex 失效、分页会被顶出视口 */
  display: flex;
  flex-direction: column;
  padding-bottom: var(--skill-space-page);
  box-sizing: border-box;
  background: var(--skill-bg-surface);
}

.skill-center-inner {
  width: 100%;
  box-sizing: border-box;
  margin: 0;
}

.skill-center-inner.skill-main {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: 16px 0 0;
}

.skill-main-grow {
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
}

.skill-page-header {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: var(--skill-space-section);
}

.skill-page-header__intro {
  flex: 1 1 200px;
  min-width: 0;
}

.skill-page-title {
  margin: 0 0 4px;
  font-size: 22px;
  font-weight: 700;
  color: var(--skill-text);
  line-height: 1.3;
}

.skill-page-subtitle {
  margin: 0;
  font-size: 13px;
  color: var(--skill-text-muted);
  line-height: 1.5;
}

.skill-toolbar-row {
  display: flex;
  align-items: center;
  gap: 12px;
  flex: 1 1 320px;
  flex-wrap: wrap;
  justify-content: flex-end;
}

.skill-search {
  flex: 1 1 200px;
  max-width: 448px;
  min-width: 200px;
}

.skill-search ::v-deep .el-input__inner {
  height: 36px;
  line-height: 36px;
  border-radius: var(--skill-radius-sm);
  border-color: var(--skill-border);
  background: var(--skill-bg-muted);
}

.skill-search ::v-deep .el-input__inner:focus {
  background: var(--skill-bg-surface);
  border-color: var(--skill-primary-border);
}

.skill-btn-create {
  height: 36px !important;
  padding: 0 16px !important;
  border-radius: var(--skill-radius-sm) !important;
  background: var(--skill-primary) !important;
  border-color: var(--skill-primary) !important;
}

.skill-btn-create:hover,
.skill-btn-create:focus {
  background: var(--skill-primary-hover) !important;
  border-color: var(--skill-primary-hover) !important;
}

/* 一行三列；窄屏递减，避免挤压 */
.skill-card-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 16px;
  width: 100%;
}

@media screen and (max-width: 992px) {
  .skill-card-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}

@media screen and (max-width: 576px) {
  .skill-card-grid {
    grid-template-columns: 1fr;
  }
}

.skill-card-grid__item {
  min-width: 0;
}

/* Skill 卡片：统一白底，公开/私有仅通过徽章区分 */
.sk-card {
  cursor: pointer;
  padding: 20px;
  border-radius: var(--skill-radius-md);
  border: 1px solid var(--skill-border);
  background: var(--skill-bg-surface);
  box-sizing: border-box;
  box-shadow: var(--skill-shadow-card);
  transition:
    border-color 0.22s ease,
    box-shadow 0.22s ease,
    transform 0.22s ease;
}

.sk-card--private:hover,
.sk-card--public:hover {
  border-color: var(--skill-primary-border);
  box-shadow: var(--skill-shadow-card-hover);
  transform: translateY(-2px);
}

.sk-card-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.sk-card-title-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex: 1;
  min-width: 0;
}

.sk-card-icon-box {
  width: 40px;
  height: 40px;
  border-radius: var(--skill-radius-sm);
  flex-shrink: 0;
  overflow: visible;
  background: var(--skill-bg-subtle);
  display: flex;
  align-items: center;
  justify-content: center;
}

.sk-card-icon-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
  border-radius: 8px;
  border: 1px solid var(--skill-border);
  box-sizing: border-box;
  box-shadow:
    0 1px 2px rgba(15, 23, 42, 0.06),
    0 4px 12px rgba(15, 23, 42, 0.09);
}

.sk-card-icon-ph {
  font-size: 20px;
  color: #9ca3af;
}

.sk-card-title {
  margin: 0;
  font-size: 16px;
  font-weight: 700;
  color: var(--skill-text);
  line-height: 1.35;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sk-card-meta-badges {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}

.sk-owner {
  font-size: 12px;
  color: var(--skill-text-secondary);
}

.sk-pill {
  font-size: 12px;
  line-height: 20px;
  height: 20px;
  padding: 0 8px;
  border-radius: 4px;
  white-space: nowrap;
}

.sk-pill--public {
  background: var(--skill-public-bg);
  color: var(--skill-public);
}

.sk-pill--private {
  background: var(--skill-private-bg);
  color: var(--skill-private);
}

.sk-pill--published {
  background: var(--skill-published-bg);
  color: var(--skill-published);
}

/* 卡片：标签行 + 正文预览 */
.sk-card-md {
  margin: 0 0 16px;
}

.sk-card-md__tag-row {
  /* 与下方预览区紧贴，仅留细微呼吸 */
  margin-bottom: 2px;
  /* 固定单行高度：有无标签、标签多少都不改变卡片高度 */
  height: 26px;
  box-sizing: border-box;
  overflow: hidden;
}

.sk-card-md__tag-row .sk-tags {
  width: 100%;
  justify-content: flex-start;
  /* 卡片内标签强制单行，数量过多时右侧截断而非换行撑高 */
  flex-wrap: nowrap;
  overflow: hidden;
  white-space: nowrap;
}

.sk-card-md__body {
  margin: 0;
  width: 100%;
  font-size: 13px;
  line-height: 1.45;
  color: var(--skill-text-secondary);
  background: var(--skill-bg-muted);
  border: 1px solid var(--skill-border-light);
  border-radius: var(--skill-radius-sm);
  padding: 6px 10px;
  box-sizing: border-box;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.sk-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  align-items: center;
}

/* 标签区最前：展示名称（与标题一致，过长省略） */
.sk-tags__name {
  flex: 0 1 auto;
  max-width: 42%;
  font-size: 11px;
  font-weight: 600;
  color: #374151;
  line-height: 1.4;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  margin-right: 2px;
}

.sk-tag {
  font-size: 11px;
  color: #4b5563;
  padding: 2px 8px;
  border-radius: 4px;
  border: 1px solid var(--skill-border);
  background: rgba(255, 255, 255, 0.8);
  line-height: 1.4;
}

.sk-card-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}

.sk-btn-use {
  flex: 1;
  min-width: 0;
  height: 32px !important;
  padding: 0 12px !important;
  font-size: 12px !important;
  border-radius: var(--skill-radius-sm) !important;
  background: var(--skill-primary) !important;
  border-color: var(--skill-primary) !important;
  transition:
    background 0.2s ease,
    border-color 0.2s ease,
    box-shadow 0.2s ease,
    transform 0.2s ease !important;
}

.sk-card--private .sk-btn-use:hover,
.sk-card--private .sk-btn-use:focus,
.sk-card--public .sk-btn-use:hover,
.sk-card--public .sk-btn-use:focus {
  background: var(--skill-primary-hover) !important;
  border-color: var(--skill-primary-hover) !important;
  box-shadow: 0 4px 14px rgba(79, 70, 229, 0.32) !important;
  transform: translateY(-1px);
}

.sk-btn-use.is-disabled {
  background: #c7d2fe !important;
  border-color: #c7d2fe !important;
}

.sk-more-dropdown {
  flex-shrink: 0;
}

.sk-btn-more {
  height: 32px !important;
  min-width: 32px !important;
  padding: 0 10px !important;
  font-size: 12px !important;
  border-radius: 6px !important;
  border-color: #d1d5db !important;
  color: #374151 !important;
}

.skill-empty {
  text-align: center;
  padding: 80px 16px;
}

.skill-empty-icon {
  font-size: 64px;
  color: #d1d5db;
  margin-bottom: 16px;
}

.skill-empty-text {
  margin: 0 0 16px;
  font-size: 14px;
  color: var(--skill-text-muted);
}

.skill-empty-cta {
  border-radius: var(--skill-radius-sm) !important;
  background: var(--skill-primary) !important;
  border-color: var(--skill-primary) !important;
}

.skill-pagination {
  flex-shrink: 0;
  margin-top: auto;
  padding-top: 16px;
}

.skill-pagination ::v-deep .pagination-container {
  margin-top: 0;
}
</style>

<style>
/* 技能卡片「更多」菜单挂在 body，需非 scoped */
.sk-more-menu .sk-more-item-ico {
  margin-right: 6px;
  font-size: 13px;
}

.sk-more-menu .sk-more-item--danger {
  color: #f56c6c;
}

.sk-more-menu .sk-more-item-ico--danger {
  color: #f56c6c;
}
</style>
