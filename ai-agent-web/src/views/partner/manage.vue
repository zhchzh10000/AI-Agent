<template>
  <div class="app-container">
    <div class="page-header">
      <h2>技能管理</h2>
      <el-button size="small" @click="$router.push('/partner')">返回智能伙伴</el-button>
    </div>
    <el-tabs v-model="activeTab">
      <el-tab-pane label="我创建的" name="mine">
        <el-button type="primary" size="small" style="margin-bottom: 12px" @click="$router.push('/partner/settings/create')">
          新建技能
        </el-button>
        <el-button size="small" style="margin-bottom: 12px" @click="$router.push('/skillCenter')">
          打开技能中心列表
        </el-button>
      </el-tab-pane>
      <el-tab-pane label="公开技能" name="public">
        <el-row v-loading="loadingPublic" :gutter="16">
          <el-col v-for="item in publicList" :key="item.catalogSkillId" :xs="24" :sm="12" :md="8">
            <el-card class="catalog-card" shadow="hover">
              <div class="catalog-card__title">{{ item.displayName || item.name }}</div>
              <div class="catalog-card__desc">{{ item.description || item.skillMdPreview || '暂无描述' }}</div>
              <div class="catalog-card__actions">
                <el-button
                  v-if="item.installed"
                  type="primary"
                  size="small"
                  @click="openInstalled(item)"
                >去使用</el-button>
                <el-button
                  v-else
                  type="primary"
                  size="small"
                  :loading="installingId === item.catalogSkillId"
                  @click="handleInstall(item)"
                >安装到我的工作空间</el-button>
              </div>
            </el-card>
          </el-col>
        </el-row>
        <el-empty v-if="!loadingPublic && publicList.length === 0" description="暂无公开技能" />
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script>
import { listPublicCatalog, installCatalogSkill } from '@/api/partner'

export default {
  name: 'PartnerManage',
  data() {
    return {
      activeTab: 'public',
      loadingPublic: false,
      publicList: [],
      installingId: null
    }
  },
  created() {
    this.loadPublic()
  },
  methods: {
    async loadPublic() {
      this.loadingPublic = true
      try {
        const res = await listPublicCatalog()
        if (res && res.code === 200) {
          this.publicList = res.rows || res.data || []
        }
      } finally {
        this.loadingPublic = false
      }
    },
    async handleInstall(item) {
      this.installingId = item.catalogSkillId
      try {
        const res = await installCatalogSkill(item.catalogSkillId)
        if (res && res.code === 200) {
          this.$message.success('已安装到个人工作空间')
          await this.loadPublic()
        } else {
          this.$message.error((res && res.msg) || '安装失败')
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
    }
  }
}
</script>

<style scoped>
.page-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 16px;
}
.page-header h2 {
  margin: 0;
}
.catalog-card {
  margin-bottom: 16px;
}
.catalog-card__title {
  font-weight: 600;
  margin-bottom: 8px;
}
.catalog-card__desc {
  font-size: 13px;
  color: #606266;
  margin-bottom: 12px;
  min-height: 40px;
}
</style>
