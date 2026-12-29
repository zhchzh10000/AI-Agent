<template>
  <el-drawer
    :visible.sync="drawerVisible"
    :size="drawerSize"
    direction="rtl"
    append-to-body
    :with-header="false"
    :wrapper-closable="true"
    custom-class="work-skill-drawer"
    @open="loadSkills"
    @closed="$emit('closed')"
  >
    <div class="wsd">
      <div class="wsd-header">
        <div class="wsd-header-copy">
          <h3 class="wsd-title">技能管理</h3>
          <p class="wsd-subtitle">开启后，工作模式会在每轮对话中自动携带该技能，由模型判断是否使用。</p>
        </div>
        <button type="button" class="wsd-close" aria-label="关闭" @click="drawerVisible = false">
          <i class="el-icon-close"></i>
        </button>
      </div>

      <div class="wsd-summary">
        <span>已开启 <strong>{{ enabledCount }}</strong> / {{ maxEnabledSkills }} 个技能</span>
        <span v-if="!canEnableMore" class="wsd-limit">已达上限，请先关闭其他技能</span>
      </div>

      <div v-loading="loading" class="wsd-list">
        <div v-for="group in skillGroups" :key="group.key" class="wsd-group">
          <div class="wsd-group-title">{{ group.label }}</div>
          <div
            v-for="skill in group.items"
            :key="skill.instanceId"
            class="wsd-item"
            :class="{ 'is-switching': skill._switching }"
          >
            <div class="wsd-item-main">
              <div class="wsd-item-title">
                <span class="wsd-name" :title="skill.name">{{ skill.displayName || skill.name }}</span>
                <el-tag size="mini" :type="sourceTagType(skill.source)">{{ sourceLabel(skill.source) }}</el-tag>
                <el-tag v-if="skill.visibility === 'PRIVATE'" size="mini" type="info">私有</el-tag>
                <el-tag v-if="skill.publishStatus === 'PENDING'" size="mini" type="warning">审核中</el-tag>
                <el-tag v-if="skill.publishStatus === 'REJECTED'" size="mini" type="danger">已驳回</el-tag>
                <el-tag v-if="skill.nameConflict" size="mini" type="danger">同名冲突</el-tag>
                <span v-if="skill.producesFiles" class="wsd-artifact">产物</span>
              </div>
              <div class="wsd-desc" :title="skill.description">{{ skill.description || '暂无说明' }}</div>
            </div>
            <el-switch
              :value="skill.enabled"
              :disabled="skill._switching || (!skill.enabled && !canEnableMore) || skill.nameConflict"
              @change="value => toggleSkill(skill, value)"
            />
          </div>
          <div v-if="!loading && group.items.length === 0" class="wsd-empty">{{ group.emptyText }}</div>
        </div>

        <div v-if="!loading && skills.length === 0" class="wsd-empty">
          暂无可用技能
        </div>
      </div>

      <div class="wsd-footer">
        <el-button size="small" @click="drawerVisible = false">完成</el-button>
      </div>
    </div>
  </el-drawer>
</template>

<script>
import {
  listSkills as listWorkbenchSkills,
  setSkillEnabled,
  getSkillMaxEnabled
} from '@/api/agentWorkbench'

export default {
  name: 'WorkbenchSkillDrawer',
  props: {
    visible: {
      type: Boolean,
      default: false
    },
    mobile: {
      type: Boolean,
      default: false
    }
  },
  data () {
    return {
      loading: false,
      skills: [],
      maxEnabledSkills: 50
    }
  },
  computed: {
    drawerVisible: {
      get () {
        return this.visible
      },
      set (value) {
        this.$emit('update:visible', value)
      }
    },
    drawerSize () {
      return this.mobile ? '100%' : '480px'
    },
    enabledCount () {
      return this.skills.filter(skill => skill.enabled).length
    },
    publicSkills () {
      return this.skills.filter(skill => skill.visibility !== 'PRIVATE')
    },
    privateSkills () {
      return this.skills.filter(skill => skill.visibility === 'PRIVATE')
    },
    skillGroups () {
      return [
        { key: 'public', label: '公开技能', items: this.publicSkills, emptyText: '暂无公开技能' },
        { key: 'private', label: '我的私有技能', items: this.privateSkills, emptyText: '暂无私有技能' }
      ]
    },
    canEnableMore () {
      return this.enabledCount < this.maxEnabledSkills
    }
  },
  methods: {
    async loadSkills () {
      this.loading = true
      try {
        const [listRes, limitRes] = await Promise.all([
          listWorkbenchSkills(),
          getSkillMaxEnabled().catch(() => null)
        ])
        this.skills = ((listRes && listRes.data) || []).map(skill => ({
          ...skill,
          _switching: false
        }))
        const limit = limitRes && limitRes.data && limitRes.data.maxEnabledSkills
        if (limit) {
          this.maxEnabledSkills = Number(limit)
        }
      } catch (e) {
        this.$message.error('加载技能列表失败')
      } finally {
        this.loading = false
      }
    },
    async toggleSkill (skill, enabled) {
      if (enabled && !this.canEnableMore) {
        this.$message.warning('已达技能开启上限，请先关闭其他技能')
        return
      }
      const previous = skill.enabled
      this.$set(skill, '_switching', true)
      try {
        await setSkillEnabled(skill.instanceId, enabled)
        skill.enabled = enabled
        this.$message.success(enabled ? '技能已开启' : '技能已关闭')
        this.$emit('changed')
      } catch (e) {
        skill.enabled = previous
        this.$message.error('更新技能状态失败')
      } finally {
        this.$set(skill, '_switching', false)
      }
    },
    sourceLabel (source) {
      if (source === 'BUILTIN') return '内置'
      if (source === 'EXTERNAL') return '外部'
      if (source === 'GENERATED') return '生成'
      if (source === 'IMPORTED') return '导入'
      return source || '未知'
    },
    sourceTagType (source) {
      if (source === 'BUILTIN') return ''
      if (source === 'EXTERNAL') return 'warning'
      if (source === 'GENERATED') return 'warning'
      return 'success'
    }
  }
}
</script>

<style lang="scss">
/* el-drawer 使用 append-to-body，custom-class 的样式需要放在非 scoped 块中 */
.work-skill-drawer {
  .el-drawer__body {
    padding: 0;
  }
}

.wsd {
  display: flex;
  flex-direction: column;
  height: 100%;
  background: #fff;
}

.wsd-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding: 20px 20px 14px;
  border-bottom: 1px solid #eef0f4;
}

.wsd-header-copy {
  min-width: 0;
}

.wsd-title {
  margin: 0;
  color: #111827;
  font-size: 18px;
  font-weight: 600;
}

.wsd-subtitle {
  margin: 6px 0 0;
  color: #6b7280;
  font-size: 12px;
  line-height: 1.5;
}

.wsd-close {
  flex: 0 0 auto;
  width: 28px;
  height: 28px;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: #9ca3af;
  cursor: pointer;

  &:hover {
    background: #f3f4f6;
    color: #4b5563;
  }
}

.wsd-summary {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 12px 20px;
  color: #6b7280;
  font-size: 12px;

  strong {
    color: #4f46e5;
    font-weight: 600;
  }
}

.wsd-limit {
  color: #d97706;
}

.wsd-list {
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
  padding: 0 12px 12px;
}

.wsd-group-title {
  margin: 12px 0 8px;
  font-size: 12px;
  font-weight: 600;
  color: #6b7280;
}

.wsd-group:first-child .wsd-group-title {
  margin-top: 4px;
}

.wsd-item {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 12px;
  border: 1px solid #eef0f4;
  border-radius: 10px;
  transition: all 0.2s;

  & + & {
    margin-top: 8px;
  }

  &:hover {
    border-color: #c7d2fe;
    background: #fafbff;
  }

  &.is-switching {
    opacity: 0.7;
  }
}

.wsd-item-main {
  flex: 1 1 auto;
  min-width: 0;
}

.wsd-item-title {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  min-width: 0;
}

.wsd-name {
  max-width: 100%;
  overflow: hidden;
  color: #111827;
  font-size: 14px;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.wsd-artifact {
  padding: 0 5px;
  border: 1px solid #e5e7eb;
  border-radius: 4px;
  color: #9ca3af;
  font-size: 11px;
  line-height: 18px;
}

.wsd-desc {
  display: -webkit-box;
  margin-top: 6px;
  overflow: hidden;
  color: #6b7280;
  font-size: 12px;
  line-height: 1.5;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

.wsd-empty {
  padding: 40px 20px;
  color: #9ca3af;
  font-size: 13px;
  text-align: center;
}

.wsd-footer {
  flex: 0 0 auto;
  padding: 12px 20px;
  border-top: 1px solid #eef0f4;
  text-align: right;
}

@media screen and (max-width: 768px) {
  .wsd-header {
    padding: 16px 16px 12px;
  }

  .wsd-summary {
    padding: 10px 16px;
  }

  .wsd-list {
    padding: 0 8px 10px;
  }

  .wsd-footer {
    padding: 10px 16px;
  }
}
</style>
