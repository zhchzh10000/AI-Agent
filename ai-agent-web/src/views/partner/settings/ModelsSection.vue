<template>
  <div class="ps-models" v-loading="loading">
    <p class="ps-models-hint">选择智能伙伴对话时使用的技能模型（类型为 skill 且已启用的模型）。</p>
    <div class="ps-models-grid">
      <button
        v-for="m in models"
        :key="m.id"
        type="button"
        class="ps-model-card"
        :class="{ 'is-selected': selectedId === m.id }"
        @click="selectModel(m)"
      >
        <div class="ps-model-card-head">
          <span class="ps-model-name">{{ m.modelName }}</span>
          <i v-if="selectedId === m.id" class="el-icon-success ps-model-check" />
        </div>
        <p v-if="m.modelDesc" class="ps-model-desc">{{ m.modelDesc }}</p>
        <span v-if="m.providerName" class="ps-model-provider">{{ m.providerName }}</span>
      </button>
    </div>
    <el-empty v-if="!loading && !models.length" description="暂无已启用的技能模型" />
  </div>
</template>

<script>
import { listPartnerSkillModels, getPartnerPreferences, savePartnerPreferences } from '@/api/partner'

export default {
  name: 'PartnerModelsSection',
  data() {
    return {
      loading: false,
      models: [],
      selectedId: null,
      saving: false
    }
  },
  created() {
    this.load()
  },
  methods: {
    async load() {
      this.loading = true
      try {
        const [modelsRes, prefRes] = await Promise.all([
          listPartnerSkillModels(),
          getPartnerPreferences()
        ])
        if (modelsRes && modelsRes.code === 200) {
          this.models = modelsRes.data || []
        }
        if (prefRes && prefRes.code === 200 && prefRes.data) {
          this.selectedId = prefRes.data.skillModelId || null
        }
        if (!this.selectedId && this.models.length) {
          this.selectedId = this.models[0].id
        }
      } finally {
        this.loading = false
      }
    },
    async selectModel(m) {
      if (this.saving || this.selectedId === m.id) return
      this.saving = true
      try {
        const res = await savePartnerPreferences({ skillModelId: m.id })
        if (res && res.code === 200) {
          this.selectedId = m.id
          this.$message.success('已保存模型选择')
        }
      } finally {
        this.saving = false
      }
    }
  }
}
</script>

<style lang="scss" scoped>
.ps-models-hint {
  margin: 0 0 16px;
  font-size: 13px;
  color: #64748b;
}

.ps-models-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
  gap: 12px;
}

.ps-model-card {
  text-align: left;
  padding: 16px;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  background: #fff;
  cursor: pointer;
  transition: border-color 0.15s, box-shadow 0.15s;

  &:hover {
    border-color: #c7d2fe;
  }

  &.is-selected {
    border-color: #4f46e5;
    background: #eef2ff;
    box-shadow: 0 0 0 1px rgba(79, 70, 229, 0.2);
  }
}

.ps-model-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.ps-model-name {
  font-size: 15px;
  font-weight: 600;
  color: #0f172a;
}

.ps-model-check {
  color: #4f46e5;
  font-size: 18px;
}

.ps-model-desc {
  margin: 8px 0 0;
  font-size: 13px;
  line-height: 1.5;
  color: #64748b;
}

.ps-model-provider {
  display: inline-block;
  margin-top: 10px;
  font-size: 11px;
  color: #94a3b8;
  padding: 2px 8px;
  border-radius: 4px;
  background: #f1f5f9;
}
</style>
