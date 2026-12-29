<template>
  <div class="ps-workspace" v-loading="loading">
    <h2 class="ps-ws-title">工作空间</h2>

    <el-input
      v-model="fileKeyword"
      size="small"
      clearable
      prefix-icon="el-icon-search"
      placeholder="搜索文件"
      class="ps-ws-search"
    />

    <div class="ps-ws-explorer">
      <div class="ps-ws-tree-col">
        <el-tree
          v-if="treeData.length && hasTreeChildren"
          ref="fileTree"
          :data="treeData"
          node-key="id"
          :props="{ label: 'label', children: 'children' }"
          :default-expanded-keys="treeExpandedKeys"
          highlight-current
          @node-click="onNodeClick"
        >
          <span slot-scope="{ node, data }" class="ps-tree-node">
            <i :class="treeNodeIcon(node, data)" />
            <span class="ps-tree-label">{{ data.label }}</span>
          </span>
        </el-tree>
        <el-empty
          v-else-if="!loading"
          :description="emptyTreeText"
          :image-size="72"
        >
          <el-button v-if="!instances.length" type="primary" size="small" @click="goInstallSkills">
            去安装公开技能
          </el-button>
        </el-empty>
      </div>

      <div class="ps-ws-preview-col">
        <template v-if="previewContent">
          <div class="ps-ws-preview-head">{{ previewTitle }}</div>
          <pre class="ps-ws-preview">{{ previewContent }}</pre>
        </template>
        <div v-else class="ps-ws-preview-empty">
          <i class="el-icon-folder" />
          <p>选择文件查看内容</p>
        </div>
      </div>
    </div>
  </div>
</template>

<script>
import { mapGetters } from 'vuex'
import { listMyInstances, getPartnerWorkspace } from '@/api/partner'
import {
  buildUserRootWorkspaceTree,
  collectUserWorkspaceExpandedKeys,
  filterUserWorkspaceState
} from '@/utils/skillWorkspaceTree'

export default {
  name: 'PartnerWorkspaceSection',
  data() {
    return {
      loading: false,
      instances: [],
      workspaceState: null,
      fileKeyword: '',
      previewTitle: '',
      previewContent: '',
      activeNodeId: null
    }
  },
  computed: {
    ...mapGetters(['name', 'nickName']),
    rootLabel() {
      return this.nickName || this.name || '我的工作区'
    },
    instanceMap() {
      const map = {}
      this.instances.forEach((inst) => {
        if (inst.instanceId != null) {
          map[String(inst.instanceId)] = inst
        }
      })
      return map
    },
    filteredWorkspaceState() {
      return filterUserWorkspaceState(this.workspaceState, this.fileKeyword)
    },
    treeData() {
      return buildUserRootWorkspaceTree(this.filteredWorkspaceState, this.rootLabel, this.instanceMap)
    },
    treeExpandedKeys() {
      return collectUserWorkspaceExpandedKeys(this.treeData)
    },
    hasTreeChildren() {
      const root = this.treeData[0]
      return root && root.children && root.children.length > 0
    },
    emptyTreeText() {
      if ((this.fileKeyword || '').trim()) return '没有匹配的文件'
      return '工作区暂无文件'
    }
  },
  created() {
    this.loadWorkspace()
  },
  methods: {
    goInstallSkills() {
      this.$router.replace({ path: '/partner/settings', query: { section: 'skills', tab: 'mine' } })
    },
    async loadWorkspace() {
      this.loading = true
      this.previewContent = ''
      this.previewTitle = ''
      this.activeNodeId = null
      try {
        const [instRes, wsRes] = await Promise.all([listMyInstances(), getPartnerWorkspace()])
        if (instRes && instRes.code === 200) {
          this.instances = instRes.data || []
        }
        if (wsRes && wsRes.code === 200) {
          this.workspaceState = wsRes.data || null
        } else if (wsRes && wsRes.msg) {
          this.$message.warning(wsRes.msg)
        }
      } finally {
        this.loading = false
      }
    },
    treeNodeIcon(node, data) {
      if (data.folder) {
        return node.expanded ? 'el-icon-folder-opened' : 'el-icon-folder'
      }
      const name = (data.label || '').toLowerCase()
      if (name.endsWith('.xlsx') || name.endsWith('.xls')) return 'el-icon-document ps-tree-icon--excel'
      if (name.endsWith('.md')) return 'el-icon-document ps-tree-icon--md'
      return 'el-icon-document'
    },
    onNodeClick(data) {
      if (data.folder) return
      this.activeNodeId = data.id
      this.previewTitle = data.path || data.label
      const text = data.content != null ? String(data.content) : ''
      if (!text.trim()) {
        this.previewContent = '（该文件无文本预览，可能为二进制或未加载内容）'
        return
      }
      this.previewContent = text
    }
  }
}
</script>

<style lang="scss" scoped>
.ps-workspace {
  flex: 1 1 0%;
  min-height: 0;
  display: flex;
  flex-direction: column;
  box-sizing: border-box;
}

.ps-ws-title {
  margin: 0 0 16px;
  font-size: 16px;
  font-weight: 600;
  color: #0f172a;
  flex-shrink: 0;
}

.ps-ws-search {
  margin-bottom: 16px;
  max-width: 100%;
  flex-shrink: 0;
}

.ps-ws-explorer {
  flex: 1 1 0;
  min-height: 0;
  display: flex;
  align-items: stretch;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  background: #fff;
  overflow: hidden;
}

.ps-ws-tree-col {
  flex: 0 0 30%;
  width: 30%;
  max-width: 30%;
  min-width: 0;
  min-height: 0;
  height: 100%;
  border-right: 1px solid #e2e8f0;
  padding: 12px 8px;
  overflow: auto;
  box-sizing: border-box;
}

.ps-ws-preview-col {
  flex: 1 1 0;
  min-width: 0;
  min-height: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.ps-ws-preview-head {
  flex-shrink: 0;
  padding: 12px 16px;
  font-size: 13px;
  font-weight: 600;
  color: #475569;
  border-bottom: 1px solid #f1f5f9;
}

.ps-ws-preview {
  flex: 1 1 0;
  margin: 0;
  padding: 16px;
  background: #fff;
  font-size: 13px;
  line-height: 1.65;
  white-space: pre-wrap;
  word-break: break-word;
  color: #334155;
  overflow: auto;
  box-sizing: border-box;
}

.ps-ws-preview-empty {
  flex: 1 1 0;
  min-height: 0;
  width: 100%;
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  color: #94a3b8;
  padding: 24px;
  box-sizing: border-box;

  i {
    font-size: 48px;
    color: #cbd5e1;
  }

  p {
    margin: 0;
    font-size: 14px;
  }
}

.ps-tree-node {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  min-width: 0;
  padding-right: 8px;
}

.ps-tree-label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ps-tree-icon--excel {
  color: #16a34a;
}

.ps-tree-icon--md {
  color: #6366f1;
}

::v-deep .el-tree {
  background: transparent;
}

::v-deep .el-tree-node__content {
  height: 32px;
  border-radius: 6px;
}

::v-deep .el-tree-node__content:hover {
  background: #f8fafc;
}

::v-deep .el-tree--highlight-current .el-tree-node.is-current > .el-tree-node__content {
  background: #eef2ff;
  color: #4f46e5;
}

@media screen and (max-width: 900px) {
  .ps-ws-explorer {
    flex-direction: column;
    min-height: 0;
  }

  .ps-ws-tree-col {
    flex: 0 0 auto;
    width: 100%;
    max-width: 100%;
    height: auto;
    min-height: 180px;
    max-height: 36%;
    border-right: none;
    border-bottom: 1px solid #e2e8f0;
  }

  .ps-ws-preview-col {
    flex: 1 1 0;
    min-height: 0;
    width: 100%;
    height: auto;
  }
}
</style>
