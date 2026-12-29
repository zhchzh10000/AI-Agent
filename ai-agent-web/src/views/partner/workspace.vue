<template>
  <div class="app-container">
    <div class="page-header">
      <h2>个人空间</h2>
      <el-button size="small" @click="$router.push('/partner')">返回智能伙伴</el-button>
    </div>
    <el-table v-table-fit v-loading="loading" :data="instances" border>
      <el-table-column label="展示名" prop="displayName" min-width="140" />
      <el-table-column label="英文名" prop="name" min-width="120" />
      <el-table-column label="来源" width="100">
        <template slot-scope="{ row }">
          {{ row.instanceType === 'installed' ? '已安装' : '我创建' }}
        </template>
      </el-table-column>
      <el-table-column label="实例 ID" prop="instanceId" width="100" />
      <el-table-column label="操作" width="220">
        <template slot-scope="{ row }">
          <el-button type="text" @click="openChat(row)">在聊天中使用</el-button>
          <el-button
            v-if="row.instanceType === 'installed'"
            type="text"
            @click="handleUninstall(row)"
          >卸载</el-button>
        </template>
      </el-table-column>
    </el-table>
  </div>
</template>

<script>
import { listMyInstances, uninstallInstance } from '@/api/partner'

export default {
  name: 'PartnerWorkspace',
  data() {
    return {
      loading: false,
      instances: []
    }
  },
  created() {
    this.load()
  },
  methods: {
    async load() {
      this.loading = true
      try {
        const res = await listMyInstances()
        if (res && res.code === 200) {
          this.instances = res.data || []
        }
      } finally {
        this.loading = false
      }
    },
    openChat(row) {
      this.$router.push({
        path: `/partner/use/${row.catalogSkillId}`,
        query: { instanceId: row.instanceId }
      })
    },
    async handleUninstall(row) {
      try {
        await this.$confirm('卸载后将删除个人工作区副本，确认继续？', '提示', { type: 'warning' })
        const res = await uninstallInstance(row.instanceId)
        if (res && res.code === 200) {
          this.$message.success('已卸载')
          this.load()
        }
      } catch (e) {
        if (e !== 'cancel') {
          this.$message.error((e && e.message) || '卸载失败')
        }
      }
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
</style>
