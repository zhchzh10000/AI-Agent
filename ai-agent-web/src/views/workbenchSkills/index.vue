<template>
  <div class="workbench-skills-page">
    <div class="ws-header">
      <div class="ws-header-left">
        <el-button icon="el-icon-arrow-left" size="small" @click="goBack">返回对话</el-button>
        <div>
          <h2 class="ws-title">技能管理</h2>
          <p class="ws-subtitle">「我的技能」控制当前账号是否启用；私有技能由本人管理，公开技能需下架后才能卸载。</p>
        </div>
      </div>
      <div v-if="!generalWorkOnly && capabilities.canExemptPublish && capabilities.canImport && activeTab === 'packages'" class="ws-header-actions">
        <el-checkbox v-model="importScopePublic">直接公开（免审）</el-checkbox>
        <el-upload
          action="#"
          accept=".zip"
          :show-file-list="false"
          :http-request="handleImport"
          :disabled="uploading"
        >
          <el-button type="primary" icon="el-icon-upload2" :loading="uploading">导入技能包</el-button>
        </el-upload>
      </div>
    </div>

    <el-tabs v-model="activeTab" class="ws-tabs">
      <el-tab-pane label="公开技能" name="public">
        <p class="ws-tip">
          公开技能对所有工作台用户可见。开启后，工作模式会在每轮对话中自动携带该技能；
          关闭后不会再自动提供给模型。已开启 <strong>{{ enabledCount }}</strong> / {{ maxEnabledSkills }} 个技能。
          <span v-if="!canEnableMore" class="ws-limit">已达上限，请先关闭其他技能。</span>
        </p>
        <el-table v-loading="mineLoading" :data="publicSkills" border stripe class="ws-table">
          <el-table-column prop="name" label="技能名" min-width="140" />
          <el-table-column prop="displayName" label="展示名" min-width="140" />
          <el-table-column label="功能说明" min-width="320">
            <template slot-scope="{ row }">
              <el-tooltip
                v-if="row.description"
                :content="row.description"
                placement="top-start"
                popper-class="ws-skill-desc-popper"
              >
                <span class="ws-skill-desc-text">{{ row.description }}</span>
              </el-tooltip>
              <span v-else class="ws-muted">暂无说明</span>
            </template>
          </el-table-column>
          <el-table-column label="来源" width="130">
            <template slot-scope="{ row }">
              <el-tag size="mini" :type="sourceTagType(row.source)">{{ row.source }}</el-tag>
              <el-tag v-if="row.isOwner" size="mini" type="success" style="margin-left: 4px">我公开的</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="产物" width="80" align="center">
            <template slot-scope="{ row }">{{ row.producesFiles ? '是' : '否' }}</template>
          </el-table-column>
          <el-table-column label="是否开启" width="110" align="center">
            <template slot-scope="{ row }">
              <el-switch
                :value="row.enabled"
                :disabled="row._switching || (!row.enabled && !canEnableMore)"
                @change="value => toggleSkill(row, value)"
              />
            </template>
          </el-table-column>
          <el-table-column label="操作" width="140" align="center">
            <template slot-scope="{ row }">
              <el-button type="text" size="small" @click="openDetail(row)">详情</el-button>
              <el-button v-if="row.canOffline" type="text" size="small" class="ws-danger" @click="offlineSkill(row)">下架</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="我的技能" name="mine">
        <p class="ws-tip">
          私有技能仅本人可见、可用。可申请公开，审核通过后转为公开技能。
          已开启 <strong>{{ enabledCount }}</strong> / {{ maxEnabledSkills }} 个技能。
        </p>
        <div v-if="!generalWorkOnly && capabilities.canImport" class="ws-toolbar">
          <el-upload
            action="#"
            accept=".zip"
            :show-file-list="false"
            :http-request="handleImportPrivate"
            :disabled="uploading"
          >
            <el-button type="primary" size="small" icon="el-icon-upload2" :loading="uploading">导入私有技能</el-button>
          </el-upload>
          <el-checkbox v-if="capabilities.canExemptPublish" v-model="importScopePublic">导入后直接公开（免审）</el-checkbox>
        </div>
        <el-table v-loading="mineLoading" :data="privateSkills" border stripe class="ws-table">
          <el-table-column prop="name" label="技能名" min-width="140" />
          <el-table-column prop="displayName" label="展示名" min-width="140" />
          <el-table-column label="功能说明" min-width="280">
            <template slot-scope="{ row }">
              <el-tooltip
                v-if="row.description"
                :content="row.description"
                placement="top-start"
                popper-class="ws-skill-desc-popper"
              >
                <span class="ws-skill-desc-text">{{ row.description }}</span>
              </el-tooltip>
              <span v-else class="ws-muted">暂无说明</span>
            </template>
          </el-table-column>
          <el-table-column label="来源" width="110">
            <template slot-scope="{ row }">
              <el-tag size="mini" :type="sourceTagType(row.source)">{{ row.source }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="110" align="center">
            <template slot-scope="{ row }">
              <el-tag size="mini" :type="publishTagType(row)">{{ publishLabel(row) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="是否开启" width="110" align="center">
            <template slot-scope="{ row }">
              <el-switch
                :value="row.enabled"
                :disabled="row._switching || (!row.enabled && !canEnableMore)"
                @change="value => toggleSkill(row, value)"
              />
            </template>
          </el-table-column>
          <el-table-column label="操作" width="280" align="center">
            <template slot-scope="{ row }">
              <el-button type="text" size="small" @click="openDetail(row)">详情</el-button>
              <el-button v-if="row.canApplyPublish" type="text" size="small" @click="openApply(row)">申请公开</el-button>
              <el-button v-if="row.publishStatus === 'PENDING'" type="text" size="small" @click="cancelApply(row)">撤回</el-button>
              <el-button v-if="row.nameConflict" type="text" size="small" @click="renamePrivateSkill(row)">重命名</el-button>
              <el-button v-if="!generalWorkOnly && row.canDelete" type="text" size="small" class="ws-danger" @click="deletePrivateSkill(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane v-if="!generalWorkOnly && capabilities.canReview" label="公开申请" name="review">
        <p class="ws-tip">审核公开申请。仅指定审核人、超级管理员或同部门审核管理员可操作。</p>
        <div class="ws-review-toolbar">
          <el-select v-model="reviewFilterStatus" size="small" @change="handleReviewSearch">
            <el-option label="待审核" value="PENDING" />
            <el-option label="已通过" value="APPROVED" />
            <el-option label="已驳回" value="REJECTED" />
            <el-option label="已撤回" value="CANCELLED" />
            <el-option label="已下架" value="OFFLINE" />
            <el-option label="全部" value="" />
          </el-select>
          <el-checkbox v-model="reviewReviewerMe" @change="handleReviewSearch">只看待我审核</el-checkbox>
          <el-input
            v-model="reviewKeyword"
            size="small"
            class="ws-review-keyword"
            placeholder="技能名关键词"
            clearable
            @keyup.enter.native="handleReviewSearch"
          />
          <el-button size="small" type="primary" @click="handleReviewSearch">查询</el-button>
        </div>
        <el-table v-loading="reviewLoading" :data="reviewRequests" border stripe class="ws-table">
          <el-table-column prop="skillName" label="技能" min-width="140" />
          <el-table-column prop="applicantUserKey" label="申请人" width="130" />
          <el-table-column prop="assignedReviewerUserKey" label="指定审核人" width="140" />
          <el-table-column prop="createTime" label="申请时间" width="180" />
          <el-table-column label="状态" width="100" align="center">
            <template slot-scope="{ row }">
              <el-tag size="mini" type="warning">{{ row.status }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="110" align="center">
            <template slot-scope="{ row }">
              <el-button type="text" size="small" @click="openReview(row)">{{ row.canReview ? '审核' : '查看' }}</el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-pagination
          class="ws-pagination"
          background
          layout="total, prev, pager, next"
          :current-page="reviewPageNum"
          :page-size="reviewPageSize"
          :total="reviewTotal"
          @current-change="handleReviewPageChange"
        />
      </el-tab-pane>

      <el-tab-pane v-if="!generalWorkOnly && capabilities.canExemptPublish" label="技能包管理" name="packages">
        <el-table
          v-loading="packageLoading"
          :data="packages"
          border
          stripe
          class="ws-table"
        >
          <el-table-column prop="name" label="技能名" min-width="140" />
          <el-table-column prop="displayName" label="展示名" min-width="140" />
          <el-table-column label="功能说明" min-width="320">
            <template slot-scope="{ row }">
              <el-tooltip
                v-if="row.description"
                :content="row.description"
                placement="top-start"
                popper-class="ws-skill-desc-popper"
              >
                <span class="ws-skill-desc-text">{{ row.description }}</span>
              </el-tooltip>
              <span v-else class="ws-muted">暂无说明</span>
            </template>
          </el-table-column>
          <el-table-column prop="source" label="来源" width="110">
            <template slot-scope="{ row }">
              <el-tag size="mini" :type="sourceTagType(row.source)">{{ row.source }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="产物" width="80" align="center">
            <template slot-scope="{ row }">{{ row.producesFiles ? '是' : '否' }}</template>
          </el-table-column>
          <el-table-column prop="instanceCount" label="实例数" width="90" align="center" />
          <el-table-column prop="status" label="状态" width="90" align="center">
            <template slot-scope="{ row }">
              <el-tag size="mini" :type="row.status === 'active' ? 'success' : 'info'">{{ row.status }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="updateTime" label="更新时间" min-width="160" />
          <el-table-column label="操作" width="260" align="center">
            <template slot-scope="{ row }">
              <el-button type="text" size="small" @click="openDetail(row)">详情</el-button>
              <el-button
                v-if="row.visibility === 'PRIVATE' && row.ownerUserKey === currentUserName"
                type="text"
                size="small"
                @click="handleExemptPublish(row)"
              >直接公开</el-button>
              <el-button
                v-if="row.visibility === 'PUBLIC' && row.status === 'active'"
                type="text"
                size="small"
                class="ws-danger"
                @click="handleAdminOffline(row)"
              >下架</el-button>
              <el-button
                type="text"
                size="small"
                class="ws-danger"
                :disabled="row.source === 'BUILTIN' || row.source === 'EXTERNAL' || (row.visibility === 'PUBLIC' && row.status === 'active')"
                @click="handleDelete(row)"
              >卸载</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane v-if="!generalWorkOnly" label="MCP 服务" name="mcp">
        <p class="ws-tip">
          MCP 服务为外部工具接入。普通用户只控制是否启用；仅管理员可新增、修改、测试和删除服务。
        </p>
        <div v-if="isAdmin" class="ws-mcp-toolbar">
          <el-button type="primary" size="small" icon="el-icon-plus" @click="openMcpForm()">新增 MCP 服务</el-button>
        </div>
        <el-table v-loading="mcpLoading" :data="mcpServers" border stripe class="ws-table">
          <el-table-column type="expand">
            <template slot-scope="{ row }">
              <div class="ws-mcp-tools">
                <div v-if="!(row.tools || []).length" class="ws-mcp-tools-empty">
                  暂无工具，点击「刷新」连接服务后重试。
                </div>
                <div
                  v-for="tool in row.tools || []"
                  :key="tool.name"
                  class="ws-mcp-tool-row"
                >
                  <div class="ws-mcp-tool-info">
                    <span class="ws-mcp-tool-name">{{ tool.name }}</span>
                    <span class="ws-mcp-tool-desc">{{ tool.description }}</span>
                  </div>
                  <el-switch
                    :value="tool.enabled"
                    @change="value => toggleMcpTool(row, tool, value)"
                  />
                </div>
              </div>
            </template>
          </el-table-column>
          <el-table-column prop="displayName" label="名称" min-width="140" />
          <el-table-column prop="name" label="标识" min-width="100" />
          <el-table-column v-if="isAdmin" prop="transport" label="传输" width="130" />
          <el-table-column label="状态" width="110" align="center">
            <template slot-scope="{ row }">
              <el-tag size="mini" :type="mcpStatusType(row.status)">{{ row.status || 'IDLE' }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="工具数" width="80" align="center">
            <template slot-scope="{ row }">{{ (row.tools || []).length }}</template>
          </el-table-column>
          <el-table-column label="是否开启" width="110" align="center">
            <template slot-scope="{ row }">
              <el-switch
                :value="row.enabled"
                :disabled="row._switching"
                @change="value => toggleMcpServer(row, value)"
              />
            </template>
          </el-table-column>
          <el-table-column label="操作" :width="isAdmin ? 230 : 100" align="center">
            <template slot-scope="{ row }">
              <el-button type="text" size="small" @click="refreshMcp(row)">刷新</el-button>
              <template v-if="isAdmin">
                <el-button type="text" size="small" @click="testMcp(row)">测试</el-button>
                <el-button type="text" size="small" @click="openMcpForm(row)">编辑</el-button>
                <el-button type="text" size="small" class="ws-danger" @click="deleteMcp(row)">删除</el-button>
              </template>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>
    </el-tabs>

    <el-dialog
      :title="detail && detail.skill ? detail.skill.displayName : '技能详情'"
      :visible.sync="detailVisible"
      width="760px"
      append-to-body
      custom-class="ws-detail-dialog"
    >
      <div v-if="detail && detail.skill" class="ws-detail">
        <div class="ws-meta">
          <span>名称：{{ detail.skill.name }}</span>
          <span>来源：{{ detail.skill.source }}</span>
          <span>状态：{{ detail.skill.status }}</span>
          <span>实例数：{{ detail.skill.instanceCount }}</span>
          <span>产物：{{ detail.skill.producesFiles ? '是' : '否' }}</span>
        </div>
        <p class="ws-desc">{{ detail.skill.description }}</p>
        <SkillFileBrowser
          :files="detailBrowserFiles"
          :load-content="loadDetailFileContent"
          :load-download="loadDetailFileDownload"
        />
      </div>
      <span slot="footer">
        <el-button @click="detailVisible = false">关 闭</el-button>
      </span>
    </el-dialog>

    <el-dialog
      title="申请公开"
      :visible.sync="applyVisible"
      width="540px"
      append-to-body
      :close-on-click-modal="false"
    >
      <el-form :model="applyForm" label-width="90px" size="small">
        <el-form-item label="技能">
          <span>{{ applySkill && applySkill.name }}</span>
        </el-form-item>
        <el-form-item label="申请说明">
          <el-input
            v-model="applyForm.reason"
            type="textarea"
            :rows="3"
            maxlength="1024"
            show-word-limit
            placeholder="说明技能用途、适用场景"
          />
        </el-form-item>
        <el-form-item label="审核人">
          <el-select v-model="applyForm.reviewerUserKey" style="width: 100%" placeholder="请选择审核人" filterable>
            <el-option
              v-for="item in reviewers"
              :key="item.userKey"
              :label="reviewerLabel(item)"
              :value="item.userKey"
            />
          </el-select>
          <div v-if="!reviewers.length" class="ws-muted">
            没有可指定的非本人审核管理员，请联系超级管理员。
          </div>
        </el-form-item>
      </el-form>
      <span slot="footer">
        <el-button @click="applyVisible = false">取 消</el-button>
        <el-button
          type="primary"
          :loading="applySubmitting"
          :disabled="!applyForm.reviewerUserKey"
          @click="submitApply"
        >提交申请</el-button>
      </span>
    </el-dialog>

    <SkillPublishReviewDrawer
      :visible.sync="reviewVisible"
      :request="reviewDetail"
      :logs="reviewLogs"
      :submitting="reviewSubmitting"
      @review="handleReview"
    />

    <el-dialog
      :title="mcpEditingId ? '编辑 MCP 服务' : '新增 MCP 服务'"
      :visible.sync="mcpFormVisible"
      width="620px"
      append-to-body
      :close-on-click-modal="false"
    >
      <el-form :model="mcpForm" label-width="110px" size="small">
        <el-form-item label="标识" required>
          <el-input v-model="mcpForm.name" maxlength="32" placeholder="小写字母/数字/连字符，如 kb" />
        </el-form-item>
        <el-form-item label="展示名" required>
          <el-input v-model="mcpForm.displayName" maxlength="128" placeholder="如 企业知识库" />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="mcpForm.description" type="textarea" :rows="2" maxlength="512" />
        </el-form-item>
        <el-form-item label="传输">
          <el-select v-model="mcpForm.transport" style="width: 100%">
            <el-option label="streamable-http" value="streamable-http" />
            <el-option label="sse" value="sse" />
          </el-select>
        </el-form-item>
        <el-form-item label="服务地址" required>
          <el-input v-model="mcpForm.url" placeholder="http(s)://host:port/mcp" />
        </el-form-item>
        <el-form-item label="认证头">
          <div class="ws-mcp-auth-row">
            <el-input v-model="mcpForm.authHeaderName" placeholder="Authorization" style="width: 150px" />
            <el-input
              v-model="mcpForm.authHeaderValue"
              placeholder="留空表示不修改"
              show-password
              style="flex: 1"
            />
          </div>
        </el-form-item>
        <el-form-item label="工具白名单">
          <el-input
            v-model="mcpForm.toolsIncludeText"
            placeholder="逗号分隔；留空表示全部工具"
          />
        </el-form-item>
        <el-form-item label="全局启用">
          <el-switch v-model="mcpForm.enabled" />
        </el-form-item>
      </el-form>
      <span slot="footer">
        <el-button @click="mcpFormVisible = false">取 消</el-button>
        <el-button type="primary" :loading="mcpFormSubmitting" @click="saveMcp">保 存</el-button>
      </span>
    </el-dialog>
  </div>
</template>

<script>
import {
  listSkills,
  setSkillEnabled,
  getSkillMaxEnabled,
  getSkillCapabilities,
  getSkillDetail,
  importPrivateSkill,
  deletePrivateSkill,
  applySkillPublish,
  getPublishReviewers,
  cancelSkillPublish,
  offlineOwnSkill,
  renameSkill,
  adminListSkills,
  adminSkillDetail,
  adminImportSkill,
  adminDeleteSkill,
  adminOfflineSkill,
  adminExemptPublishSkill,
  getSkillFileContent,
  downloadSkillFile,
  getAdminSkillFileContent,
  downloadAdminSkillFile,
  adminListPublishRequests,
  getPublishRequestDetail,
  getPublishRequestLogs,
  adminReviewPublishRequest,
  listMcpServers,
  setMcpServerEnabled,
  setMcpToolEnabled,
  refreshMcpServer,
  adminListMcpServers,
  adminCreateMcpServer,
  adminUpdateMcpServer,
  adminDeleteMcpServer,
  adminTestMcpServer
} from '@/api/agentWorkbench'
import SkillFileBrowser from './components/SkillFileBrowser.vue'
import SkillPublishReviewDrawer from './components/SkillPublishReviewDrawer.vue'

export default {
  name: 'WorkbenchSkills',
  components: { SkillFileBrowser, SkillPublishReviewDrawer },
  data () {
    return {
      activeTab: 'public',
      capabilities: {
        canImport: false,
        canGenerate: false,
        canReview: false,
        canExemptPublish: false,
        maxEnabledSkills: 50
      },
      importScopePublic: false,
      mineLoading: false,
      packageLoading: false,
      uploading: false,
      mySkills: [],
      maxEnabledSkills: 50,
      packages: [],
      applyVisible: false,
      applySkill: null,
      applySubmitting: false,
      reviewers: [],
      applyForm: {
        reason: '',
        reviewerUserKey: ''
      },
      reviewLoading: false,
      reviewRequests: [],
      reviewVisible: false,
      reviewDetail: null,
      reviewLogs: [],
      reviewComment: '',
      reviewChecklist: [],
      reviewSubmitting: false,
      reviewFilterStatus: 'PENDING',
      reviewReviewerMe: false,
      reviewKeyword: '',
      reviewPageNum: 1,
      reviewPageSize: 10,
      reviewTotal: 0,
      mcpLoading: false,
      mcpServers: [],
      mcpFormVisible: false,
      mcpEditingId: null,
      mcpFormSubmitting: false,
      mcpForm: {
        name: '',
        displayName: '',
        description: '',
        transport: 'streamable-http',
        url: '',
        authHeaderName: 'Authorization',
        authHeaderValue: '',
        toolsIncludeText: '',
        enabled: true
      },
      detailVisible: false,
      detail: null,
      detailContext: { type: 'user', id: null },
      detailLegacyContent: {}
    }
  },
  computed: {
    isAdmin () {
      const roles = (this.$store && this.$store.getters && this.$store.getters.roles) || []
      return Array.isArray(roles) && roles.includes('admin')
    },
    currentUserName () {
      return (this.$store && this.$store.getters && this.$store.getters.name) || ''
    },
    publicSkills () {
      return this.mySkills.filter(item => item.visibility !== 'PRIVATE')
    },
    privateSkills () {
      return this.mySkills.filter(item => item.visibility === 'PRIVATE')
    },
    detailBrowserFiles () {
      if (!this.detail) {
        return []
      }
      const list = this.detail.fileList || []
      if (list.length) {
        return list
      }
      return (this.detail.files || []).map(file => ({
        path: file.path,
        size: (file.content || '').length,
        sha256: '',
        binary: false,
        mime: 'text/plain'
      }))
    },
    generalWorkOnly () {
      return this.$route && this.$route.query && this.$route.query.generalWork === '1'
    },
    enabledCount () {
      return this.mySkills.filter(item => item.enabled).length
    },
    canEnableMore () {
      return this.enabledCount < this.maxEnabledSkills
    }
  },
  created () {
    this.init()
  },
  methods: {
    goBack () {
      const returnTo = this.$route.query.returnTo
      if (typeof returnTo === 'string'
        && (returnTo.startsWith('/agentChat') || returnTo.startsWith('/public/chat'))) {
        this.$router.push(returnTo)
      } else {
        this.$router.push('/agentChat')
      }
    },
    async init () {
      await this.loadCapabilities()
      this.loadLimit()
      this.loadMine()
      this.loadMcp()
      if (this.capabilities.canExemptPublish) {
        this.loadPackages()
      }
      if (this.capabilities.canReview) {
        this.loadReviews()
      }
    },
    async loadCapabilities () {
      try {
        const res = await getSkillCapabilities()
        const data = (res && res.data) || {}
        this.capabilities = { ...this.capabilities, ...data }
        if (data.maxEnabledSkills) {
          this.maxEnabledSkills = Number(data.maxEnabledSkills)
        }
      } catch (e) {
        console.error('加载技能能力失败', e)
      }
    },
    openApply (row) {
      this.applySkill = row
      this.applyForm = { reason: '', reviewerUserKey: '' }
      this.reviewers = []
      this.applyVisible = true
      getPublishReviewers().then(res => {
        this.reviewers = (res && res.data) || []
        const first = this.reviewers.find(item => item.defaultReviewer) || this.reviewers[0]
        if (first) {
          this.applyForm.reviewerUserKey = first.userKey
        }
      }).catch(() => {
        this.$message.error('加载审核人候选失败')
      })
    },
    async submitApply () {
      if (!this.applyForm.reviewerUserKey) {
        this.$message.warning('请选择审核人')
        return
      }
      this.applySubmitting = true
      try {
        await applySkillPublish(this.applySkill.instanceId, this.applyForm)
        this.$message.success('公开申请已提交')
        this.applyVisible = false
        await this.loadMine()
      } catch (e) {
        this.$message.error('提交公开申请失败')
      } finally {
        this.applySubmitting = false
      }
    },
    cancelApply (row) {
      this.$confirm('确定撤回该公开申请吗？', '撤回申请', { type: 'warning' }).then(async () => {
        await cancelSkillPublish(row.instanceId)
        this.$message.success('已撤回')
        await this.loadMine()
      }).catch(() => {})
    },
    offlineSkill (row) {
      this.$prompt('请输入下架原因', '下架公开技能', {
        inputValidator: value => (value && value.trim()) ? true : '请填写下架原因'
      }).then(async ({ value }) => {
        await offlineOwnSkill(row.instanceId, value.trim())
        this.$message.success('技能已下架')
        await this.loadMine()
      }).catch(() => {})
    },
    deletePrivateSkill (row) {
      this.$confirm(`确定删除私有技能「${row.displayName || row.name}」吗？`, '删除技能', {
        type: 'warning'
      }).then(async () => {
        await deletePrivateSkill(row.instanceId)
        this.$message.success('技能已删除')
        await this.loadMine()
      }).catch(() => {})
    },
    renamePrivateSkill (row) {
      this.$prompt('请输入新的技能名（小写字母/数字/连字符）', '重命名私有技能', {
        inputValue: row.name,
        inputValidator: value => /^[a-z0-9][a-z0-9-]{0,63}$/.test((value || '').trim())
          ? true
          : '名称不合规'
      }).then(async ({ value }) => {
        await renameSkill(row.instanceId, value.trim())
        this.$message.success('技能已重命名')
        await this.loadMine()
      }).catch(() => {})
    },
    async loadReviews () {
      this.reviewLoading = true
      try {
        const params = {
          pageNum: this.reviewPageNum,
          pageSize: this.reviewPageSize
        }
        if (this.reviewFilterStatus) {
          params.status = this.reviewFilterStatus
        }
        if (this.reviewReviewerMe) {
          params.reviewer = 'me'
        }
        if (this.reviewKeyword.trim()) {
          params.keyword = this.reviewKeyword.trim()
        }
        const res = await adminListPublishRequests(params)
        const data = (res && res.data) || {}
        this.reviewRequests = data.records || data.rows || (Array.isArray(data) ? data : [])
        this.reviewTotal = Number(data.total || this.reviewRequests.length)
      } catch (e) {
        console.error('加载公开申请失败', e)
      } finally {
        this.reviewLoading = false
      }
    },
    handleReviewSearch () {
      this.reviewPageNum = 1
      this.loadReviews()
    },
    handleReviewPageChange (page) {
      this.reviewPageNum = page
      this.loadReviews()
    },
    async openReview (row) {
      try {
        const [detailRes, logsRes] = await Promise.all([
          getPublishRequestDetail(row.id),
          getPublishRequestLogs(row.id)
        ])
        this.reviewDetail = (detailRes && detailRes.data) || null
        this.reviewLogs = (logsRes && logsRes.data) || []
        this.reviewVisible = true
      } catch (e) {
        this.$message.error('加载申请详情失败')
      }
    },
    async handleReview ({ action, comment, checklist }) {
      if (!this.reviewDetail) {
        return
      }
      this.reviewSubmitting = true
      try {
        await adminReviewPublishRequest(this.reviewDetail.id, { action, comment, checklist })
        this.$message.success(action === 'APPROVE' ? '已通过' : '已驳回')
        this.reviewVisible = false
        await Promise.all([this.loadReviews(), this.loadMine()])
      } catch (e) {
        this.$message.error(action === 'APPROVE' ? '审核通过失败' : '驳回失败')
      } finally {
        this.reviewSubmitting = false
      }
    },
    reviewerLabel (item) {
      const dept = item.deptName || '无部门'
      return `${item.nickName || item.userKey}（${dept}${item.sameDept ? '，同部门' : ''}）`
    },
    publishLabel (row) {
      if (row.nameConflict) return '同名冲突'
      if (row.publishStatus === 'PENDING') return '审核中'
      if (row.publishStatus === 'REJECTED') return '已驳回'
      if (row.publishStatus === 'OFFLINE') return '已下架'
      if (row.publishStatus === 'APPROVED') return '已公开'
      return '私有'
    },
    publishTagType (row) {
      if (row.nameConflict) return 'danger'
      if (row.publishStatus === 'PENDING') return 'warning'
      if (row.publishStatus === 'REJECTED') return 'danger'
      if (row.publishStatus === 'OFFLINE') return 'info'
      if (row.publishStatus === 'APPROVED') return 'success'
      return ''
    },
    async handleImportPrivate (options) {
      const file = options.file
      if (!file || !/\.zip$/i.test(file.name)) {
        this.$message.warning('请选择 zip 技能包')
        return
      }
      this.uploading = true
      try {
        await importPrivateSkill(file, this.importScopePublic ? 'PUBLIC' : null)
        this.$message.success('技能已导入')
        if (options.onSuccess) options.onSuccess()
        await Promise.all([this.loadMine(), this.loadCapabilities()])
      } catch (e) {
        if (options.onError) options.onError(e)
      } finally {
        this.uploading = false
      }
    },
    async loadMine () {
      this.mineLoading = true
      try {
        const res = await listSkills()
        this.mySkills = ((res && res.data) || []).map(item => ({ ...item, _switching: false }))
      } catch (e) {
        console.error('加载我的技能失败', e)
      } finally {
        this.mineLoading = false
      }
    },
    async loadLimit () {
      try {
        const res = await getSkillMaxEnabled()
        const limit = res && res.data && res.data.maxEnabledSkills
        if (limit) {
          this.maxEnabledSkills = Number(limit)
        }
      } catch (e) {
        console.error('加载技能上限失败', e)
      }
    },
    async loadMcp () {
      this.mcpLoading = true
      try {
        const res = this.isAdmin ? await adminListMcpServers() : await listMcpServers()
        this.mcpServers = ((res && res.data) || []).map(item => ({
          ...item,
          globalEnabled: item.enabled,
          enabled: item.userEnabled != null ? item.userEnabled : item.enabled,
          _switching: false
        }))
      } catch (e) {
        console.error('加载 MCP 服务失败', e)
      } finally {
        this.mcpLoading = false
      }
    },
    async toggleMcpServer (row, enabled) {
      this.$set(row, '_switching', true)
      try {
        await setMcpServerEnabled(row.id, enabled)
        row.enabled = enabled
        if (row.userEnabled != null) row.userEnabled = enabled
        this.$message.success(enabled ? 'MCP 服务已开启' : 'MCP 服务已关闭')
      } catch (e) {
        this.$message.error('更新 MCP 服务状态失败')
      } finally {
        this.$set(row, '_switching', false)
      }
    },
    async toggleMcpTool (row, tool, enabled) {
      try {
        const res = await setMcpToolEnabled(row.id, tool.name, enabled)
        if (res && res.data && res.data.tools) {
          row.tools = res.data.tools
        } else {
          tool.enabled = enabled
        }
        this.$message.success(enabled ? '工具已开启' : '工具已关闭')
      } catch (e) {
        this.$message.error('更新工具状态失败')
      }
    },
    async refreshMcp (row) {
      try {
        const res = await refreshMcpServer(row.id)
        if (res && res.data) {
          Object.assign(row, {
            status: res.data.status,
            lastError: res.data.lastError,
            tools: res.data.tools || []
          })
        }
        this.$message.success('MCP 服务已刷新')
      } catch (e) {
        this.$message.error('刷新 MCP 服务失败')
      }
    },
    async testMcp (row) {
      try {
        const res = await adminTestMcpServer(row.id)
        const data = (res && res.data) || {}
        if (data.status === 'CONNECTED') {
          this.$message.success('连接成功，工具数：' + ((data.tools || []).length))
        } else {
          this.$message.error('连接失败：' + (data.lastError || data.status || '未知错误'))
        }
        await this.loadMcp()
      } catch (e) {
        this.$message.error('测试 MCP 服务失败')
      }
    },
    openMcpForm (row) {
      if (!this.isAdmin) return
      this.mcpEditingId = row ? row.id : null
      this.mcpForm = row
        ? {
            name: row.name || '',
            displayName: row.displayName || '',
            description: row.description || '',
            transport: row.transport || 'streamable-http',
            url: row.url || '',
            authHeaderName: row.authHeaderName || 'Authorization',
            authHeaderValue: '',
            toolsIncludeText: (row.toolsInclude || []).join(','),
            enabled: row.globalEnabled != null ? !!row.globalEnabled : !!row.enabled
          }
        : {
            name: '',
            displayName: '',
            description: '',
            transport: 'streamable-http',
            url: '',
            authHeaderName: 'Authorization',
            authHeaderValue: '',
            toolsIncludeText: '',
            enabled: true
          }
      this.mcpFormVisible = true
    },
    async saveMcp () {
      if (!this.mcpForm.name || !this.mcpForm.displayName || !this.mcpForm.url) {
        this.$message.warning('标识、展示名和服务地址不能为空')
        return
      }
      this.mcpFormSubmitting = true
      try {
        const payload = {
          ...this.mcpForm,
          toolsInclude: (this.mcpForm.toolsIncludeText || '')
            .split(',')
            .map(item => item.trim())
            .filter(Boolean)
        }
        delete payload.toolsIncludeText
        if (this.mcpEditingId) {
          await adminUpdateMcpServer(this.mcpEditingId, payload)
        } else {
          await adminCreateMcpServer(payload)
        }
        this.$message.success('MCP 服务已保存')
        this.mcpFormVisible = false
        await this.loadMcp()
      } catch (e) {
        this.$message.error('保存 MCP 服务失败')
      } finally {
        this.mcpFormSubmitting = false
      }
    },
    deleteMcp (row) {
      this.$confirm(`确定删除 MCP 服务「${row.displayName || row.name}」吗？`, '删除 MCP 服务', {
        type: 'warning'
      }).then(async () => {
        await adminDeleteMcpServer(row.id)
        this.$message.success('已删除')
        await this.loadMcp()
      }).catch(() => {})
    },
    mcpStatusType (status) {
      if (status === 'CONNECTED') return 'success'
      if (status === 'ERROR') return 'danger'
      return 'info'
    },
    async loadPackages () {
      this.packageLoading = true
      try {
        const res = await adminListSkills()
        this.packages = (res && res.data) || []
      } catch (e) {
        console.error('加载技能包失败', e)
      } finally {
        this.packageLoading = false
      }
    },
    async toggleSkill (row, enabled) {
      const previous = row.enabled
      this.$set(row, '_switching', true)
      try {
        await setSkillEnabled(row.instanceId, enabled)
        row.enabled = enabled
        this.$message.success(enabled ? '技能已开启' : '技能已关闭')
      } catch (e) {
        row.enabled = previous
        this.$message.error('更新技能状态失败')
      } finally {
        this.$set(row, '_switching', false)
      }
    },
    async handleImport (options) {
      const file = options.file
      if (!file || !/\.zip$/i.test(file.name)) {
        this.$message.warning('请选择 zip 技能包')
        return
      }
      this.uploading = true
      try {
        await adminImportSkill(file, this.importScopePublic ? 'PUBLIC' : null)
        this.$message.success('技能导入成功')
        if (options.onSuccess) options.onSuccess()
        await Promise.all([this.loadPackages(), this.loadMine()])
      } catch (e) {
        if (options.onError) options.onError(e)
      } finally {
        this.uploading = false
      }
    },
    async openDetail (row) {
      try {
        this.detailContext = row.instanceId
          ? { type: 'user', id: row.instanceId }
          : { type: 'admin', id: row.id }
        const res = row.instanceId ? await getSkillDetail(row.instanceId) : await adminSkillDetail(row.id)
        this.detail = res.data
        this.detailLegacyContent = {}
        const legacyFiles = (this.detail && this.detail.files) || []
        legacyFiles.forEach(file => {
          this.detailLegacyContent[file.path] = file.content
        })
        this.detailVisible = true
      } catch (e) {
        console.error('加载技能详情失败', e)
      }
    },
    async loadDetailFileContent (path) {
      if (!this.detail) {
        return { content: '' }
      }
      const hasManifest = this.detail.fileList && this.detail.fileList.length
      if (!hasManifest && this.detailLegacyContent[path] !== undefined) {
        return { content: this.detailLegacyContent[path], truncated: false }
      }
      const target = this.detailContext
      const res = target.type === 'admin'
        ? await getAdminSkillFileContent(target.id, path)
        : await getSkillFileContent(target.id, path)
      // 拦截器已返回 AjaxResult，取 data 即 WorkbenchFileContent（不要再解一层）
      return res && res.data ? res.data : null
    },
    async loadDetailFileDownload (file) {
      const target = this.detailContext
      const res = target.type === 'admin'
        ? await downloadAdminSkillFile(target.id, file.path)
        : await downloadSkillFile(target.id, file.path)
      // 响应类型为 blob 时拦截器直接返回 Blob
      const blob = res instanceof Blob ? res : new Blob([res])
      const url = URL.createObjectURL(blob)
      const link = document.createElement('a')
      link.href = url
      link.download = file.path.substring(file.path.lastIndexOf('/') + 1)
      document.body.appendChild(link)
      link.click()
      document.body.removeChild(link)
      URL.revokeObjectURL(url)
    },
    handleDelete (row) {
      this.$confirm(`确定卸载技能「${row.displayName || row.name}」吗？所有用户实例都会被移除。`, '卸载技能', {
        type: 'warning'
      }).then(async () => {
        await adminDeleteSkill(row.id)
        this.$message.success('已卸载')
        await Promise.all([this.loadPackages(), this.loadMine()])
      }).catch(() => {})
    },
    handleAdminOffline (row) {
      this.$prompt('请输入下架原因', '下架公开技能', {
        inputValidator: value => (value && value.trim()) ? true : '请填写下架原因'
      }).then(async ({ value }) => {
        await adminOfflineSkill(row.id, value.trim())
        this.$message.success('技能已下架')
        await Promise.all([this.loadPackages(), this.loadMine()])
      }).catch(() => {})
    },
    handleExemptPublish (row) {
      this.$prompt('请输入公开原因（免审公开）', '直接公开', {
        inputValidator: value => (value && value.trim()) ? true : '请填写公开原因'
      }).then(async ({ value }) => {
        await adminExemptPublishSkill(row.id, value.trim())
        this.$message.success('技能已公开')
        await Promise.all([this.loadPackages(), this.loadMine()])
      }).catch(() => {})
    },
    sourceTagType (source) {
      if (source === 'BUILTIN') return ''
      if (source === 'GENERATED') return 'warning'
      return 'success'
    }
  }
}
</script>

<style lang="scss" scoped>
.workbench-skills-page {
  padding: 20px;
}

.ws-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 12px;
}

.ws-header-left {
  display: flex;
  align-items: flex-start;
  gap: 14px;
}

.ws-header-actions {
  display: flex;
  align-items: center;
  gap: 12px;
}

.ws-title {
  margin: 0;
  font-size: 20px;
  color: #111827;
}

.ws-subtitle {
  margin: 6px 0 0;
  font-size: 12px;
  color: #6b7280;
}

.ws-tip {
  margin: 0 0 12px;
  font-size: 12px;
  color: #6b7280;
}

.ws-muted {
  color: #9ca3af;
  font-size: 12px;
}

.ws-skill-desc-text {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ws-mcp-toolbar {
  margin-bottom: 12px;
}

.ws-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
}

.ws-review-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
}

.ws-review-keyword {
  width: 220px;
}

.ws-pagination {
  margin-top: 12px;
  text-align: right;
}

.ws-review {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.ws-review-logs {
  margin-top: 8px;
  padding-top: 8px;
  border-top: 1px solid #f3f4f6;
}

.ws-review-files {
  margin: 8px 0;
}

.ws-review-file-list {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 8px;
}

.ws-review-file {
  display: flex;
  flex-direction: column;
  gap: 2px;
  max-width: 260px;
  padding: 6px 8px;
  border: 1px solid #e5e7eb;
  border-radius: 6px;
  cursor: pointer;
  font-size: 12px;
}

.ws-review-file.active {
  border-color: #409eff;
  background: #ecf5ff;
}

.ws-review-file-path {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ws-review-log {
  display: flex;
  gap: 12px;
  padding: 4px 0;
  font-size: 12px;
  color: #4b5563;
}

.ws-review-action {
  font-weight: 600;
  color: #111827;
}

.ws-mcp-auth-row {
  display: flex;
  gap: 8px;
  width: 100%;
}

.ws-mcp-tools {
  padding: 8px 16px;
}

.ws-mcp-tools-empty {
  color: #9ca3af;
  font-size: 12px;
}

.ws-mcp-tool-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 8px 0;
  border-bottom: 1px solid #f3f4f6;
}

.ws-mcp-tool-info {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.ws-mcp-tool-name {
  font-size: 13px;
  color: #111827;
}

.ws-mcp-tool-desc {
  font-size: 12px;
  color: #6b7280;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ws-limit {
  color: #ef4444;
}

.ws-tabs {
  margin-top: 4px;
}

.ws-table {
  width: 100%;
}

.ws-danger {
  color: #ef4444;
}

.ws-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
  font-size: 12px;
  color: #4b5563;
}

.ws-desc {
  margin: 12px 0;
  font-size: 13px;
  color: #374151;
  white-space: pre-wrap;
}

.ws-file-tabs {
  margin-top: 8px;
}

.ws-file-content {
  max-height: 420px;
  margin: 0;
  padding: 12px;
  overflow: auto;
  border: 1px solid #e5e7eb;
  border-radius: 6px;
  background: #f9fafb;
  font-size: 12px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-word;
}
</style>

<style lang="scss">
/* 技能说明 tooltip 挂在 body 上，需要非 scoped 样式限制宽度并自动换行 */
.ws-skill-desc-popper.el-tooltip__popper {
  max-width: min(520px, 90vw);
  line-height: 1.6;
  white-space: normal;
  word-break: break-word;
}
</style>
