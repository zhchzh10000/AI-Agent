<template>
  <div class="ps-skills skill-center" :class="{ 'ps-skills--standalone': standalonePublic }">
    <div
      v-if="showSkillPanelBack"
      class="skill-panel-back-row"
      :class="{ 'skill-panel-back-row--standalone': standalonePublic }"
    >
      <button type="button" class="skill-panel-back-btn" @click="backToChat">
        <i class="el-icon-arrow-left" />
        <span>{{ standalonePublic ? '返回对话' : '返回聊天' }}</span>
      </button>
    </div>
    <div class="ps-skills-toolbar" :class="{ 'ps-skills-toolbar--standalone': standalonePublic }">
      <div class="ps-tab-pills" :class="{ 'ps-tab-pills--segmented': standalonePublic }">
        <button
          type="button"
          class="ps-tab-pill"
          :class="{ 'is-active': tab === 'mine' }"
          @click="switchTab('mine')"
        >我的技能</button>
        <button
          type="button"
          class="ps-tab-pill"
          :class="{ 'is-active': tab === 'public' }"
          @click="switchTab('public')"
        >公开技能</button>
      </div>
      <div class="ps-skills-actions">
        <el-select v-model="typeFilter" size="small" class="ps-type-filter" @change="listQuery.pageNum = 1">
          <el-option label="全部类型" value="all" />
          <el-option label="技能" value="skill" />
          <el-option label="工具（已下线）" value="tool" />
        </el-select>
        <el-input
          v-model="keyword"
          class="ps-skills-search"
          placeholder="搜索技能..."
          clearable
          prefix-icon="el-icon-search"
          size="small"
          @keyup.enter.native="searchImmediate"
        />
        <el-button
          v-if="!(standalonePublic && isMobile)"
          v-hasPermi="['know:skill:add']"
          class="ps-create-btn"
          type="primary"
          size="small"
          icon="el-icon-plus"
          @click="goCreate"
        >新建技能</el-button>
      </div>
    </div>

    <div v-loading="loading" class="skill-card-grid">
      <template v-if="tab === 'mine'">
        <div v-for="row in filteredMineList" :key="row.id" class="skill-card-grid__item">
          <div
            :class="['sk-card', row.isPublic === 1 ? 'sk-card--public' : 'sk-card--private']"
            @click="onMineCardClick(row)"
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
                  <i v-else class="el-icon-document sk-card-icon-ph" />
                </div>
                <h3 class="sk-card-title">{{ row.displayName || '未命名技能' }}</h3>
                <span class="sk-type-badge" :class="skillTypeOf(row) === 'tool' ? 'sk-type-badge--tool' : 'sk-type-badge--skill'">{{ skillTypeOf(row) === 'tool' ? '工具·已下线' : '技能' }}</span>
              </div>
              <div class="sk-card-meta-badges">
                <span class="sk-owner">@{{ row.createBy || '—' }}</span>
                <span v-if="row.isPublic === 1" class="sk-pill sk-pill--public">公开</span>
                <span v-else class="sk-pill sk-pill--private">私有</span>
              </div>
            </div>
            <div class="sk-card-md">
              <div class="sk-card-md__tag-row">
                <div class="sk-tags">
                  <span
                    v-for="(t, i) in tagArr(row)"
                    :key="i"
                    class="sk-tag"
                  >{{ t }}</span>
                </div>
                <span
                  v-if="cardBoundModelLabel(row)"
                  class="sk-card-model"
                  :title="cardBoundModelLabel(row)"
                >模型：{{ cardBoundModelLabel(row) }}</span>
              </div>
              <div class="sk-card-md__body" :title="previewPlain(row)">{{ previewPlain(row) }}</div>
            </div>
            <div class="sk-card-actions ps-card-foot" @click.stop>
              <el-button
                size="small"
                plain
                class="ps-vis-btn"
                @click="toggleVisibility(row)"
              >
                <i :class="row.isPublic === 1 ? 'el-icon-lock' : 'el-icon-share'" />
                {{ row.isPublic === 1 ? '设为私有' : '设为公开' }}
              </el-button>
              <el-button
                v-hasPermi="['know:skill:remove']"
                size="small"
                plain
                class="ps-del-btn"
                icon="el-icon-delete"
                @click="removeSkill(row)"
              />
            </div>
          </div>
        </div>
        <el-empty v-if="!loading && mineList.length === 0" description="暂无我的技能" />
      </template>

      <template v-else>
        <div v-for="item in filteredPublicList" :key="item.catalogSkillId" class="skill-card-grid__item">
          <div class="sk-card sk-card--public" @click="onPublicCardClick(item)">
            <div class="sk-card-top">
              <div class="sk-card-title-row">
                <div class="sk-card-icon-box">
                  <img
                    v-if="cardIconUrl(item)"
                    :key="cardIconUrl(item) + item.catalogSkillId"
                    :src="cardIconUrl(item)"
                    alt=""
                    class="sk-card-icon-img"
                    @error="onCardIconError(item)"
                  >
                  <i v-else class="el-icon-document sk-card-icon-ph" />
                </div>
                <h3 class="sk-card-title">{{ item.displayName || item.name }}</h3>
                <span class="sk-type-badge" :class="skillTypeOf(item) === 'tool' ? 'sk-type-badge--tool' : 'sk-type-badge--skill'">{{ skillTypeOf(item) === 'tool' ? '工具·已下线' : '技能' }}</span>
              </div>
              <div class="sk-card-meta-badges">
                <span class="sk-owner">@{{ item.createBy || '—' }}</span>
                <span class="sk-pill sk-pill--public">公开</span>
              </div>
            </div>
            <div class="sk-card-md">
              <div class="sk-card-md__tag-row">
                <div class="sk-tags">
                  <span
                    v-for="(t, i) in tagArr(item)"
                    :key="i"
                    class="sk-tag"
                  >{{ t }}</span>
                </div>
                <span
                  v-if="cardBoundModelLabel(item)"
                  class="sk-card-model"
                  :title="cardBoundModelLabel(item)"
                >模型：{{ cardBoundModelLabel(item) }}</span>
              </div>
              <div class="sk-card-md__body" :title="previewPlain(item)">{{ previewPlain(item) }}</div>
            </div>
            <div class="sk-card-actions ps-card-foot" @click.stop>
              <el-button
                v-if="item.installed && skillTypeOf(item) !== 'tool'"
                type="primary"
                size="small"
                class="sk-btn-use"
                @click="useNow(item)"
              >立即使用</el-button>
              <el-button
                v-else-if="skillTypeOf(item) !== 'tool'"
                type="primary"
                size="small"
                class="sk-btn-use"
                :loading="installingId === item.catalogSkillId"
                @click="useNow(item)"
              >安装并使用</el-button>
            </div>
          </div>
        </div>
        <el-empty v-if="!loading && publicList.length === 0" description="暂无公开技能" />
      </template>
    </div>

    <pagination
      v-show="listTotal > 0"
      class="ps-skills-pagination"
      :total="listTotal"
      :page.sync="listQuery.pageNum"
      :limit.sync="listQuery.pageSize"
      @pagination="loadTab"
    />
  </div>
</template>

<script>
import { listSkill, setSkillVisibility, delSkill } from '@/api/skill'
import { listPublicCatalog, installCatalogSkill, listMyInstances, listPartnerSkillModels } from '@/api/partner'
import { resolveSkillIconUrl } from '@/utils/skillIcon'
import {
  skillsPanelBasePath,
  skillsPanelNavQuery,
  backToAgentChatFromSkills,
  backToPublicChatFromSkills
} from '@/utils/skillsPanelRoute'
import Pagination from '@/components/Pagination'

export default {
  name: 'PartnerSkillsSection',
  components: { Pagination },
  inject: {
    agentChatSkillPanelApi: { default: null }
  },
  props: {
    standalonePublic: {
      type: Boolean,
      default: false
    }
  },
  data() {
    return {
      tab: 'mine',
      typeFilter: 'all',
      keyword: '',
      loading: false,
      mineList: [],
      publicList: [],
      mineTotal: 0,
      publicTotal: 0,
      listQuery: {
        pageNum: 1,
        pageSize: 12
      },
      installingId: null,
      isMobile: false,
      /** modelId → display label（技能模型 + 流模型合并缓存） */
      modelNameById: {},
      _modelMapLoaded: false,
      _searchTimer: null,
      _mobileMql: null,
      _mobileListener: null
    }
  },
  computed: {
    listTotal() {
      return this.tab === 'mine' ? this.mineTotal : this.publicTotal
    },
    /** 按类型筛选后的列表（前端过滤，all=全部 skill=技能 tool=工具） */
    filteredMineList() {
      return this.filterByType(this.mineList)
    },
    filteredPublicList() {
      return this.filterByType(this.publicList)
    },
    isAgentChatSkillPanel() {
      return !!(this.agentChatSkillPanelApi && this.agentChatSkillPanelApi.isEmbedded)
    },
    showSkillPanelBack() {
      return this.isAgentChatSkillPanel || this.standalonePublic
    }
  },
  watch: {
    '$route.query.tab'(val) {
      const next = val === 'public' ? 'public' : 'mine'
      if (this.tab === next) return
      this.tab = next
      this.listQuery.pageNum = 1
      this.loadTab()
    },
    keyword() {
      if (this._searchTimer) clearTimeout(this._searchTimer)
      this._searchTimer = setTimeout(() => {
        this.listQuery.pageNum = 1
        this.loadTab()
      }, 400)
    }
  },
  created() {
    if (this.$route.query.tab === 'public') {
      this.tab = 'public'
    } else {
      this.tab = 'mine'
    }
    this.initMobileMatch()
    this.loadTab()
  },
  activated() {
    if (this.$route.query.tab === 'public') {
      this.tab = 'public'
    } else if (this.$route.query.tab === 'mine' || !this.$route.query.tab) {
      this.tab = 'mine'
    }
    this.loadTab()
  },
  beforeDestroy() {
    if (this._searchTimer) clearTimeout(this._searchTimer)
    this.destroyMobileMatch()
  },
  methods: {
    switchTab(name) {
      if (this.tab === name) return
      this.tab = name
      this.listQuery.pageNum = 1
      const query = { ...this.$route.query, section: 'skills', tab: name }
      if (!this.isAgentChatSkillPanel) {
        this.$router.replace({ path: skillsPanelBasePath(this.$route), query }).catch(() => {})
      }
      this.loadTab()
    },
    searchImmediate() {
      if (this._searchTimer) clearTimeout(this._searchTimer)
      this.listQuery.pageNum = 1
      this.loadTab()
    },
    tagArr(row) {
      if (!row || !row.tags) return []
      return row.tags.split(',').map((s) => s.trim()).filter(Boolean)
    },
    /** 技能类型归一化：缺省/未知按 skill */
    skillTypeOf(row) {
      const t = row && row.skillType
      return t === 'tool' ? 'tool' : 'skill'
    },
    filterByType(list) {
      if (this.typeFilter === 'all') return list || []
      return (list || []).filter(r => this.skillTypeOf(r) === this.typeFilter)
    },
    previewPlain(row) {
      const desc = (row.description || '').trim()
      if (desc) return desc.replace(/\s+/g, ' ').trim()
      const preview = row.skillMdPreview
      if (preview) return String(preview).replace(/\s+/g, ' ').trim()
      return '暂无描述'
    },
    /** 卡片绑定模型展示名：优先 API 自带 modelName，否则查 modelNameById；无 modelId 则不展示 */
    cardBoundModelLabel(row) {
      if (!row) return ''
      const id = row.modelId
      if (id == null || id === '') return ''
      if (row.modelName) return String(row.modelName).trim()
      return this.modelNameById[String(id)] || ''
    },
    modelOptionLabel(m) {
      if (!m) return ''
      const name = m.modelName || ''
      const prov = m.providerName ? `（${m.providerName}）` : ''
      return name + prov
    },
    async ensureModelNameMap() {
      if (this._modelMapLoaded) return
      try {
        const [skillRes, toolRes] = await Promise.all([
          listPartnerSkillModels({ skillType: 'skill' }),
          listPartnerSkillModels({ skillType: 'tool' })
        ])
        const map = {}
        ;[...(skillRes && skillRes.data) || [], ...(toolRes && toolRes.data) || []].forEach((m) => {
          if (m && m.id != null) {
            map[String(m.id)] = this.modelOptionLabel(m)
          }
        })
        this.modelNameById = map
        this._modelMapLoaded = true
      } catch (e) {
        // 模型名解析失败时仍展示列表，仅隐藏绑定模型行
      }
    },
    cardIconUrl(row) {
      if (!row || row._iconBroken) return ''
      return resolveSkillIconUrl(row.iconUrl)
    },
    onCardIconError(row) {
      this.$set(row, '_iconBroken', true)
    },
    async loadTab() {
      this.loading = true
      const searchKeyword = (this.keyword || '').trim()
      const params = {
        pageNum: this.listQuery.pageNum,
        pageSize: this.listQuery.pageSize,
        searchKeyword: searchKeyword || undefined
      }
      try {
        await this.ensureModelNameMap()
        if (this.tab === 'mine') {
          const res = await listSkill({ ...params, onlyMine: true })
          if (res && res.code === 200) {
            this.mineList = res.rows || []
            this.mineTotal = Number(res.total || 0)
            const instRes = await listMyInstances()
            const instList = (instRes && instRes.data) || []
            const instMap = new Map(instList.map(i => [String(i.catalogSkillId), i]))
            this.mineList.forEach(row => {
              const inst = instMap.get(String(row.id))
              if (inst) {
                this.$set(row, 'instanceId', inst.instanceId)
                if (!row.skillType && inst.skillType) {
                  this.$set(row, 'skillType', inst.skillType)
                }
                if (inst.modelId != null && row.modelId == null) {
                  this.$set(row, 'modelId', inst.modelId)
                }
              }
            })
          } else {
            this.mineList = []
            this.mineTotal = 0
          }
        } else {
          const res = await listPublicCatalog(params)
          if (res && res.code === 200) {
            this.publicList = res.rows || []
            this.publicTotal = Number(res.total || 0)
          } else {
            this.publicList = []
            this.publicTotal = 0
          }
        }
      } finally {
        this.loading = false
      }
    },
    backToChat() {
      if (this.agentChatSkillPanelApi) {
        this.agentChatSkillPanelApi.close()
        return
      }
      if (this.standalonePublic) {
        this.$router.replace(backToPublicChatFromSkills(this.$route))
        return
      }
      this.$router.replace(backToAgentChatFromSkills(this.$route))
    },
    goCreate() {
      if (this.standalonePublic && this.isMobile) return
      if (this.agentChatSkillPanelApi) {
        this.agentChatSkillPanelApi.openCreate()
        return
      }
      this.$router.push({
        path: skillsPanelBasePath(this.$route) + '/create',
        query: skillsPanelNavQuery(this.$route)
      })
    },
    goDetail(row) {
      const id = row && (row.id || row.catalogSkillId)
      if (!id) return
      if (this.agentChatSkillPanelApi) {
        this.agentChatSkillPanelApi.openDetail(String(id))
        return
      }
      this.$router.push({
        path: skillsPanelBasePath(this.$route) + '/detail/' + id,
        query: skillsPanelNavQuery(this.$route)
      })
    },
    onMineCardClick(row) {
      if (this.standalonePublic && this.isMobile) {
        this.useNow(row)
      } else {
        this.goDetail(row)
      }
    },
    onPublicCardClick(item) {
      if (this.standalonePublic && this.isMobile) {
        this.useNow(item)
      } else {
        this.goDetail(item)
      }
    },
    initMobileMatch() {
      if (typeof window === 'undefined') return
      const mql = window.matchMedia('(max-width: 768px)')
      this.isMobile = mql.matches
      const listener = (e) => { this.isMobile = e.matches }
      this._mobileMql = mql
      this._mobileListener = listener
      if (mql.addEventListener) {
        mql.addEventListener('change', listener)
      } else if (mql.addListener) {
        mql.addListener(listener)
      }
    },
    destroyMobileMatch() {
      if (!this._mobileMql || !this._mobileListener) return
      if (this._mobileMql.removeEventListener) {
        this._mobileMql.removeEventListener('change', this._mobileListener)
      } else if (this._mobileMql.removeListener) {
        this._mobileMql.removeListener(this._mobileListener)
      }
      this._mobileMql = null
      this._mobileListener = null
    },
    toggleVisibility(row) {
      const next = row.isPublic === 1 ? 0 : 1
      setSkillVisibility(row.id, next).then((res) => {
        if (res && res.code === 200) {
          row.isPublic = next
          this.$message.success('已更新可见性')
        }
      })
    },
    removeSkill(row) {
      const name = row.displayName || row.name || '该技能'
      this.$confirm(`确定删除技能「${name}」？`, '提示', { type: 'warning' })
        .then(() => delSkill(row.id))
        .then((res) => {
          if (res && res.code === 200) {
            this.$message.success('已删除')
            this.loadTab()
          }
        })
        .catch(() => {})
    },
    async handleInstall(item) {
      this.installingId = item.catalogSkillId
      try {
        const res = await installCatalogSkill(item.catalogSkillId)
        if (res && res.code === 200) {
          this.$message.success('已安装到个人工作空间')
          this.tab = 'mine'
          this.listQuery.pageNum = 1
          await this.loadTab()
        }
      } finally {
        this.installingId = null
      }
    },
    openInstalled(item) {
      this.$router.push({
        path: `/partner/use/${item.catalogSkillId}`,
        query: { instanceId: item.instanceId }
      })
    },
    /** 进入技能使用页：对话页技能 chip 已下线，不再回传 selectSkill */
    goSkillUsePage(catalogId, instanceId) {
      if (!catalogId) return
      if (this.agentChatSkillPanelApi) this.agentChatSkillPanelApi.close()
      this.$router.push({
        path: '/skillCenter/use/' + catalogId,
        query: instanceId ? { instanceId: String(instanceId) } : {}
      })
    },
    /** 立即使用：工具型已下线；技能型进入技能使用页，未安装先确保实例 */
    async useNow(item) {
      if (!item) return
      if (this.skillTypeOf(item) === 'tool') {
        this.$message.warning('工具型技能已下线，无法使用')
        return
      }
      const catalogId = item.catalogSkillId || item.id
      let instanceId = item.instanceId
      if (!instanceId && catalogId) {
        try {
          const instRes = await listMyInstances()
          const inst = ((instRes && instRes.data) || []).find(i => String(i.catalogSkillId) === String(catalogId))
          if (inst) instanceId = inst.instanceId
        } catch (e) {
          // ignore
        }
      }
      if (instanceId) {
        this.goSkillUsePage(catalogId, instanceId)
        return
      }
      if (catalogId) {
        this.installingId = catalogId
        try {
          const res = await installCatalogSkill(catalogId)
          if (res && res.code === 200) {
            const newId = res.data && res.data.instanceId
            if (newId) {
              this.$message.success('已安装到个人工作空间')
              this.goSkillUsePage(catalogId, newId)
              return
            }
          }
        } finally {
          this.installingId = null
        }
      }
      this.$message.warning('暂无可用的技能实例')
    }
  }
}
</script>

<style lang="scss" scoped>
@import '@/assets/styles/skill-panel-back.scss';

.ps-skills-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 20px;
}

.ps-tab-pills {
  display: flex;
  gap: 8px;
}

.ps-tab-pill {
  padding: 8px 16px;
  border: 1px solid #e2e8f0;
  border-radius: 20px;
  background: #f8fafc;
  color: #64748b;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  transition: background 0.2s, border-color 0.2s, color 0.2s, box-shadow 0.2s;

  &.is-active {
    background: #0f172a;
    border-color: #0f172a;
    color: #fff;
  }
}

/* 发布页 /skill-market：分段式 Tab（紫色强调） */
.ps-tab-pills--segmented {
  display: inline-flex;
  gap: 0;
  padding: 4px;
  background: #f1f5f9;
  border: 1px solid #e2e8f0;
  border-radius: 12px;

  .ps-tab-pill {
    border: none;
    background: transparent;
    border-radius: 8px;
    padding: 8px 22px;
    color: #64748b;

    &.is-active {
      background: #fff;
      color: #7c3aed;
      box-shadow:
        0 1px 3px rgba(124, 58, 237, 0.14),
        0 1px 2px rgba(15, 23, 42, 0.06);
    }

    &:not(.is-active):hover {
      color: #7c3aed;
    }
  }
}

.ps-skills-toolbar--standalone {
  margin-bottom: 16px;
}

.skill-panel-back-row--standalone {
  padding: 0 0 12px;
  margin-bottom: 0;
  border-bottom: 1px solid #f1f5f9;

  .skill-panel-back-btn {
    font-weight: 500;
    color: #7c3aed;

    &:hover {
      color: #6d28d9;
    }
  }
}

.ps-skills-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  flex: 1 1 280px;
  justify-content: flex-end;
}

.ps-skills-search {
  max-width: 280px;
}

.ps-skills-pagination {
  margin-top: 16px;
}

.ps-skills-pagination ::v-deep .pagination-container {
  margin-top: 0;
  padding: 0;
}

.ps-card-foot {
  border-top: 1px solid #e2e8f0;
  padding-top: 12px;
  margin-top: 4px;
}

.ps-vis-btn {
  flex: 1;
}

.ps-del-btn {
  flex-shrink: 0;
  color: #ef4444 !important;
  border-color: #fecaca !important;
}

@media screen and (max-width: 768px) {
  .ps-skills-toolbar {
    flex-direction: column;
    align-items: stretch;
  }
  .ps-skills-actions {
    flex: 1 1 auto;
    justify-content: flex-start;
    width: 100%;
  }
  .ps-skills-search {
    max-width: none;
    width: 100%;
  }
  .ps-create-btn {
    display: none;
  }

  .ps-tab-pills--segmented {
    width: 100%;

    .ps-tab-pill {
      flex: 1;
      text-align: center;
      padding: 10px 12px;
    }
  }

  .skill-panel-back-row--standalone {
    padding-bottom: 10px;
  }
}
</style>

<style lang="scss">
@import '@/assets/styles/skill-tokens.scss';

.ps-skills .skill-card-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 16px;
}

@media screen and (max-width: 1200px) {
  .ps-skills .skill-card-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}

@media screen and (max-width: 768px) {
  .ps-skills .skill-card-grid {
    grid-template-columns: 1fr;
  }

  .ps-skills .sk-card {
    padding: 16px;
  }

  .ps-skills .sk-card-md__body {
    display: none;
  }

  .ps-skills .sk-card-md__tag-row {
    margin-bottom: 0;
  }
}

.ps-skills .sk-card {
  cursor: pointer;
  padding: 20px;
  border-radius: var(--skill-radius-md);
  border: 1px solid var(--skill-border);
  background: var(--skill-bg-surface);
  box-shadow: var(--skill-shadow-card);
  transition: border-color 0.2s, box-shadow 0.2s, transform 0.2s;
}

.ps-skills .sk-card:hover {
  border-color: var(--skill-primary-border);
  box-shadow: var(--skill-shadow-card-hover);
  transform: translateY(-2px);
}

.ps-skills .sk-card-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.ps-skills .sk-card-title-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex: 1;
  min-width: 0;
}

.ps-skills .sk-card-icon-box {
  width: 40px;
  height: 40px;
  border-radius: var(--skill-radius-sm);
  flex-shrink: 0;
  background: var(--skill-bg-subtle);
  display: flex;
  align-items: center;
  justify-content: center;
}

.ps-skills .sk-card-icon-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  border-radius: 8px;
}

.ps-skills .sk-card-icon-ph {
  font-size: 20px;
  color: #9ca3af;
}

.ps-skills .sk-card-title {
  margin: 0;
  font-size: 16px;
  font-weight: 700;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ps-skills .sk-type-badge {
  flex-shrink: 0;
  padding: 1px 8px;
  border-radius: 10px;
  font-size: 12px;
  line-height: 18px;
  font-weight: 500;
}
.ps-skills .sk-type-badge--skill {
  background: #eef2ff;
  color: #4f46e5;
}
.ps-skills .sk-type-badge--tool {
  background: #fff7ed;
  color: #c2410c;
}
.ps-skills .ps-type-filter {
  width: 110px;
  flex-shrink: 0;
}

.ps-skills .sk-card-meta-badges {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}

.ps-skills .sk-owner {
  font-size: 12px;
  color: var(--skill-text-secondary);
}

.ps-skills .sk-pill {
  font-size: 12px;
  line-height: 20px;
  height: 20px;
  padding: 0 8px;
  border-radius: 4px;
}

.ps-skills .sk-pill--public {
  background: var(--skill-public-bg);
  color: var(--skill-public);
}

.ps-skills .sk-pill--private {
  background: var(--skill-private-bg);
  color: var(--skill-private);
}

.ps-skills .sk-card-md {
  margin-bottom: 8px;
}

.ps-skills .sk-card-md__tag-row {
  /* 固定单行高度：标签 + 绑定模型同排展示，不改变卡片高度 */
  display: flex;
  align-items: center;
  gap: 8px;
  height: 22px;
  margin-bottom: 6px;
  overflow: hidden;
  box-sizing: border-box;
}

.ps-skills .sk-tags {
  display: flex;
  flex: 1 1 auto;
  min-width: 0;
  flex-wrap: nowrap;
  gap: 6px;
  align-items: center;
  /* 卡片内标签强制单行，数量过多时右侧截断而非换行撑高 */
  white-space: nowrap;
  overflow: hidden;
}

.ps-skills .sk-card-model {
  flex: 0 1 auto;
  max-width: 46%;
  margin-left: auto;
  font-size: 12px;
  line-height: 18px;
  color: var(--skill-text-secondary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.ps-skills .sk-tag {
  font-size: 11px;
  color: #4b5563;
  padding: 2px 8px;
  border-radius: 4px;
  border: 1px solid var(--skill-border);
  background: rgba(255, 255, 255, 0.8);
}

.ps-skills .sk-card-md__body {
  font-size: 13px;
  line-height: 1.45;
  color: var(--skill-text-secondary);
  background: var(--skill-bg-muted);
  border: 1px solid var(--skill-border-light);
  border-radius: var(--skill-radius-sm);
  padding: 6px 10px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.ps-skills .sk-card-actions {
  display: flex;
  gap: 8px;
  align-items: center;
}

.ps-skills .sk-btn-use {
  flex: 1;
  background: var(--skill-primary) !important;
  border-color: var(--skill-primary) !important;
}
</style>
