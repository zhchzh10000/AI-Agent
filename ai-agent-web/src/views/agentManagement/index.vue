<template>
  <div class="container">
    <!-- 顶部筛选区 -->
    <div class="filter-bar">
      <el-form :model="form" ref="form" :inline="true" class="filter-form">
        <el-form-item label="所属部门：">
          <treeselect
            v-model="deptFilterValue"
            :options="deptOptions"
            :disabled="!isAdmin"
            :default-expand-level="2"
            :max-height="320"
            :searchable="true"
            :disable-fuzzy-matching="false"
            :disable-branch-nodes="true"
            search-nested
            placeholder="全部部门"
            no-results-text="未找到匹配的部门"
            no-options-text="暂无部门选项"
            :clear-value-text="null"
            class="dept-filter-select"
          />
        </el-form-item>
        <el-form-item label="智能体名称：" prop="name">
          <el-input v-model="form.name" placeholder="请输入" clearable size="small" style="width: 280px" maxlength="30" show-word-limit></el-input>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" size="small" @click="handleQuery">查询</el-button>
          <el-button size="small" @click="resetQuery">重置</el-button>
        </el-form-item>
        <el-form-item v-hasRole="['admin']" style="margin-left: auto;">
          <el-button size="small" icon="el-icon-document" @click="goWorkbenchAudit">运行审计</el-button>
          <el-tooltip content="联网检索配置" placement="bottom">
            <span class="web-search-config-btn" @click="openWebSearchConfig">
              <i class="el-icon-setting"></i>
            </span>
          </el-tooltip>
        </el-form-item>
      </el-form>
    </div>

    <!-- 卡片区域 -->
    <div class="card-container">
      <!-- 新增智能体卡片 -->
      <div class="card-item add-card" @click="handleDia('add')">
        <div class="add-content">
          <i class="el-icon-plus"></i>
          <span>新增智能体</span>
        </div>
      </div>

      <!-- 智能体卡片列表 -->
      <div class="card-item" v-for="(item, i) in cardList" :key="i">
        <div class="card-content" @click="handleLook(item)">
          <div class="card-header">
            <div class="icon-wrapper" title="进入对话">
              <img v-if="item.logo" :src="resolveAgentLogo(item.logo)" alt="" class="card-icon card-icon--custom">
              <img v-else src="../../assets/images/icon.png" alt="" class="card-icon">
            </div>
            <div class="card-info">
              <div class="card-title-row">
                <h4 class="card-title">{{ item.name }}</h4>
              </div>
              <div class="card-meta">
                <el-tooltip v-if="item.stage === 'trial'" content="试运营：对话与打分规则与正式智能体不同" placement="top">
                  <span class="meta-pill meta-trial">
                    <svg class="meta-pill-icon" viewBox="0 0 24 24" fill="none" aria-hidden="true">
                      <path d="M9 3h6v2.2l3.8 10.8A2.5 2.5 0 0 1 16.5 19h-9a2.5 2.5 0 0 1-2.3-3L9 5.2V3z" stroke="currentColor" stroke-width="1.4" stroke-linejoin="round"/>
                      <path d="M8 3h8" stroke="currentColor" stroke-width="1.4" stroke-linecap="round"/>
                      <path d="M9.5 14h5" stroke="currentColor" stroke-width="1.15" stroke-linecap="round" opacity="0.75"/>
                      <circle cx="10.5" cy="11" r="1.35" fill="currentColor" opacity="0.88"/>
                      <circle cx="13" cy="12.5" r="1.2" fill="currentColor" opacity="0.82"/>
                      <circle cx="11.8" cy="9.8" r="1.05" fill="currentColor" opacity="0.78"/>
                    </svg>
                    <span class="meta-pill-text">试运营</span>
                  </span>
                </el-tooltip>
                <el-tooltip v-if="item.knowList && item.knowList.length" :content="formatKnowList(item.knowList)" placement="top">
                  <span class="meta-pill meta-knowledge meta-clickable" @click.stop="goToKnowledgeFileList(item)">
                    <svg class="meta-pill-icon" viewBox="0 0 24 24" fill="none"><path d="M4 4h8v16H4V4z" fill="currentColor" opacity="0.9"/><path d="M12 4h8v12h-8V4z" fill="currentColor" opacity="0.75"/><path d="M6 8h4M6 11h4" stroke="currentColor" stroke-width="0.8" stroke-linecap="round" opacity="0.5"/></svg>
                    <span class="meta-pill-text">{{ item.knowList.length }}</span>
                  </span>
                </el-tooltip>
                <span v-else class="meta-pill meta-knowledge">
                  <svg class="meta-pill-icon" viewBox="0 0 24 24" fill="none"><path d="M4 4h8v16H4V4z" fill="currentColor" opacity="0.9"/><path d="M12 4h8v12h-8V4z" fill="currentColor" opacity="0.75"/></svg>
                  <span class="meta-pill-text">0</span>
                </span>
                <el-tooltip placement="top" popper-class="agent-card-models-tooltip-popper">
                  <div slot="content" class="agent-card-models-tooltip">
                    <template v-if="enabledChatModels.length">
                      <div class="agent-card-models-tooltip-title">当前可用对话模型</div>
                      <div
                        v-for="(m, midx) in enabledChatModels"
                        :key="'em-'+ (m.id || midx)"
                        class="agent-card-models-tooltip-line"
                      >
                        <span class="agent-card-models-tooltip-idx">{{ midx + 1 }}.</span>
                        <span>{{ formatChatModelLine(m) }}</span>
                        <span v-if="midx === 0" class="agent-card-models-tooltip-def">（默认）</span>
                      </div>
                    </template>
                    <span v-else>暂无已启用的对话模型，对话可能不可用</span>
                  </div>
                  <span :class="['meta-pill', 'meta-models', { 'meta-models--warn': !enabledChatModels.length }]">
                    <svg class="meta-pill-icon" viewBox="0 0 24 24" fill="none" aria-hidden="true">
                      <rect x="5" y="5" width="14" height="14" rx="2.5" stroke="currentColor" stroke-width="1.4"/>
                      <path d="M9 9h6M9 12h4M9 15h5" stroke="currentColor" stroke-width="1.2" stroke-linecap="round"/>
                    </svg>
                    <span class="meta-pill-text">{{ enabledChatModels.length }}</span>
                  </span>
                </el-tooltip>
                <el-tooltip v-if="webSearchEnabledMap[item.id]" content="支持联网检索" placement="top">
                  <span class="meta-pill meta-websearch">
                    <svg class="meta-pill-icon" viewBox="0 0 24 24" fill="none"><circle cx="12" cy="12" r="9" stroke="currentColor" stroke-width="1.5"/><path d="M2 12h20M12 3a9 4 0 0 1 0 18 9 4 0 0 1 0-18z" stroke="currentColor" stroke-width="1.2"/></svg>
                    <span class="meta-pill-text">联网</span>
                  </span>
                </el-tooltip>
                <el-tooltip v-if="item.status === 'open' && item.uniqueKey" content="查看发布详情（页面+API 说明）" placement="top">
                  <span class="meta-pill meta-detail meta-clickable" @click.stop="openPublishDetail(item)">
                    <span class="meta-pill-text">发布详情</span>
                  </span>
                </el-tooltip>
              </div>
            </div>
          </div>
          <div class="card-footer" @click.stop="cardFooterClickStop">
            <div class="status-btn" :class="{ 'is-published': item.status === 'open' }" @click="handleSwitch(item)">
              <svg class="status-btn-icon" viewBox="0 0 24 24" fill="none">
                <template v-if="item.status === 'close'">
                  <path d="M18 10v-2a4 4 0 0 0-4-4h-4a4 4 0 0 0-4 4v2" stroke="currentColor" stroke-width="1.5" stroke-linecap="round"/>
                  <path d="M12 22v-8M9 14l3 3 3-3" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"/>
                  <path d="M4 10v8a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-8" stroke="currentColor" stroke-width="1.5"/>
                </template>
                <template v-else>
                  <circle cx="12" cy="12" r="10" stroke="currentColor" stroke-width="1.5"/>
                  <path d="M8 8l8 8M16 8l-8 8" stroke="currentColor" stroke-width="1.5" stroke-linecap="round"/>
                </template>
              </svg>
              <span>{{ item.status === 'close' ? '点击发布' : '取消发布' }}</span>
            </div>
            <div class="card-actions">
              <span class="card-action-icon card-action-chat" title="去对话" @click="handleLook(item)">
                <i class="el-icon-chat-dot-round" aria-hidden="true"></i>
              </span>
              <span v-hasRole="['admin', 'leader']" class="score-entry" @click.stop="openAgentStats(item)" title="数据统计">
                <i class="el-icon-data-analysis"></i>
              </span>
              <el-dropdown trigger="click" @command="cmd => handleAgentCardMenu(cmd, item)">
                <span class="card-action-icon card-action-more" title="更多">
                  <svg class="card-action-svg" viewBox="0 0 24 24" fill="none" aria-hidden="true">
                    <circle cx="12" cy="5" r="2" fill="currentColor"/>
                    <circle cx="12" cy="12" r="2" fill="currentColor"/>
                    <circle cx="12" cy="19" r="2" fill="currentColor"/>
                  </svg>
                </span>
                <el-dropdown-menu slot="dropdown">
                  <el-dropdown-item v-if="item.status === 'open' && item.uniqueKey" command="publishDetail">
                    <i class="el-icon-document"></i> 详情
                  </el-dropdown-item>
                  <el-dropdown-item command="edit">
                    <i class="el-icon-edit"></i> 编辑
                  </el-dropdown-item>
                  <el-dropdown-item command="delete" divided>
                    <span style="color: #f56c6c;"><i class="el-icon-delete"></i> 删除</span>
                  </el-dropdown-item>
                </el-dropdown-menu>
              </el-dropdown>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- 分页 -->
    <div class="pagination">
      <el-pagination background layout="prev, pager, next, sizes" :total="total" :current-page="form.pageNum" :page-size="form.pageSize" :page-sizes="[11, 20, 50]" @size-change="handleSizes" @current-change="handleCurrent"></el-pagination>
    </div>

    <!-- 新增/编辑弹框 -->
    <el-dialog
      :title="'智能体' + title"
      :visible.sync="dialogVisible"
      :width="agentDialogWidth"
      append-to-body
      custom-class="agent-form-dialog"
      :before-close="resetForm"
    >
      <el-form :model="ruleForm" :rules="rules" ref="ruleForm" label-position="top" class="agent-form">
        <div class="agent-form-grid">
          <el-form-item label="智能体名称" prop="name">
            <el-input v-model="ruleForm.name" placeholder="请输入" clearable maxlength="50" show-word-limit></el-input>
          </el-form-item>
          <el-form-item label="唯一标识" prop="uniqueKey">
            <el-input v-model="ruleForm.uniqueKey" disabled></el-input>
          </el-form-item>
        </div>
        <el-form-item label="智能体Logo">
          <image-upload
            v-model="ruleForm.logo"
            :limit="1"
            :file-size="2"
            :file-type="['png', 'jpg', 'jpeg']"
          />
          <div class="agent-logo-tip">
            展示在智能体卡片与对话页左上角，建议正方形 PNG/JPG，不超过 2MB；不上传则使用默认图标。
            <el-button v-if="ruleForm.logo" type="text" size="mini" class="agent-logo-reset" @click="ruleForm.logo = ''">恢复默认</el-button>
          </div>
        </el-form-item>
        <el-form-item label="归属部门" prop="deptId">
          <treeselect
            ref="deptTreeselect"
            instance-id="agent-dept-select"
            v-model="ruleForm.deptId"
            :options="enabledDeptOptions || []"
            :show-count="true"
            :append-to-body="true"
            :z-index="agentTreeselectZIndex"
            :default-expand-level="99"
            placeholder="请选择归属部门"
            no-results-text="未找到匹配的部门"
            no-options-text="暂无部门选项"
            @open="handleDeptSelectOpen"
          />
        </el-form-item>
        <el-form-item label="绑定知识库" prop="knowIds" class="agent-knowledge-form-item">
          <div class="agent-knowledge-picker">
            <treeselect
              ref="knowledgeTreeselect"
              instance-id="agent-knowledge-kb-select"
              v-model="ruleForm.knowIds"
              :options="list"
              :show-count="true"
              :placeholder="selectedKnowledgeCount ? '点击继续选择知识库目录' : '请选择知识库目录'"
              :normalizer="normalizer"
              :multiple="true"
              :searchable="true"
              no-results-text="未找到匹配的知识库"
              :value-consists-of="'ALL'"
              :append-to-body="true"
              :z-index="agentTreeselectZIndex"
              :open-on-click="true"
              :default-expand-level="1"
              class="agent-knowledge-treeselect"
              @open="handleKnowledgeOpen"
              @select="handleSelectNode"
              @input="handleKnowIdsChange"
            >
              <label slot="option-label" slot-scope="{ node }" class="kb-tree-option">
                <span class="kb-tree-option__name">{{ node.label }}</span>
                <span
                  v-if="isCrossDeptSharedNode(node)"
                  class="kb-tree-option__shared-tag"
                  :title="node.raw.deptName ? `来自 ${node.raw.deptName}` : '共享目录'"
                >
                  <i class="el-icon-share"></i>
                  <span class="kb-tree-option__shared-text">{{ node.raw.deptName || '共享' }}</span>
                </span>
              </label>
            </treeselect>
            <div v-if="selectedKnowledgeCount > 0" class="agent-knowledge-summary">
              <span class="agent-knowledge-summary__text">已绑定 <strong>{{ selectedKnowledgeCount }}</strong> 个目录</span>
              <el-button type="text" size="mini" class="agent-knowledge-summary__clear" @click="clearKnowIds">清空</el-button>
            </div>
          </div>
        </el-form-item>
        <div class="agent-form-group">
          <label class="agent-form-group__title el-form-item__label">运行状态</label>
          <div class="agent-settings">
            <div class="agent-settings-row">
              <span class="agent-settings-row__label">运营阶段</span>
              <el-radio-group v-model="ruleForm.stage">
                <el-radio label="official">正式</el-radio>
                <el-radio label="trial">试运营</el-radio>
              </el-radio-group>
            </div>
            <div class="agent-settings-row">
              <span class="agent-settings-row__label">知识库开关</span>
              <el-radio-group v-model="ruleForm.kbVisible">
                <el-radio :label="true">显示</el-radio>
                <el-radio :label="false">隐藏</el-radio>
              </el-radio-group>
            </div>
            <div class="agent-settings-row">
              <span class="agent-settings-row__label">默认状态</span>
              <el-radio-group v-model="ruleForm.kbDefaultEnabled">
                <el-radio :label="true">开启</el-radio>
                <el-radio :label="false">关闭</el-radio>
              </el-radio-group>
            </div>
            <!-- 句子溯源：仅创建时可选，编辑不可改（创建时绑定的回答模板属性） -->
            <div class="agent-settings-row" v-if="title === '新增'">
              <span class="agent-settings-row__label">句子溯源</span>
              <el-radio-group v-model="ruleForm.sentenceCiteEnabled">
                <el-radio :label="true">开启</el-radio>
                <el-radio :label="false">关闭</el-radio>
              </el-radio-group>
            </div>
          </div>
        </div>
        <div class="agent-form-group">
          <label class="agent-form-group__title el-form-item__label">发布页按钮</label>
          <div class="agent-settings">
            <div class="agent-settings-row">
              <span class="agent-settings-row__label">显示状态</span>
              <el-radio-group v-model="ruleForm.publishButtonVisible">
                <el-radio :label="true">显示</el-radio>
                <el-radio :label="false">隐藏</el-radio>
              </el-radio-group>
            </div>
            <div class="agent-settings-row">
              <span class="agent-settings-row__label">按钮名称</span>
              <el-input
                v-model="ruleForm.publishButtonText"
                class="agent-settings-row__control"
                maxlength="32"
                show-word-limit
                placeholder="例如：业务后台"
              />
            </div>
            <div class="agent-settings-row">
              <span class="agent-settings-row__label">跳转地址</span>
              <el-input
                v-model="ruleForm.publishButtonUrl"
                class="agent-settings-row__control"
                maxlength="500"
                placeholder="https://example.com/business"
              />
            </div>
            <div class="agent-settings-row__hint">
              按钮显示在发布页左侧栏底部，点击在新标签页打开；仅支持完整的 http:// 或 https:// 链接。
            </div>
          </div>
        </div>
        <el-form-item label="描述" prop="description">
          <el-input type="textarea" :rows="5" v-model="ruleForm.description" clearable maxlength="100" show-word-limit></el-input>
        </el-form-item>
      </el-form>
      <span slot="footer" class="dialog-footer">
        <el-button @click="resetForm">取 消</el-button>
        <el-button type="primary" @click="submitForm('ruleForm')">提 交</el-button>
      </span>
    </el-dialog>

    <!-- 联网检索配置弹窗 -->
    <el-dialog title="联网检索配置" :visible.sync="webSearchConfigVisible" width="680px" append-to-body custom-class="web-search-config-dialog" :close-on-click-modal="false">
      <p class="web-search-config-hint">按部门树配置，仅子节点（末端部门）可配置是否启用及每人每月额度（0 表示不限制）</p>
      <div class="web-search-config-search">
        <el-input
          v-model="webSearchConfigKeyword"
          size="small"
          clearable
          placeholder="搜索部门名称"
          prefix-icon="el-icon-search"
        />
      </div>
      <div class="web-search-config-table">
        <div class="web-search-config-header">
          <span class="col-dept">部门</span>
          <span class="col-enabled">启用</span>
          <span class="col-quota">每人每月额度</span>
        </div>
        <el-tree
          ref="webSearchConfigTreeRef"
          :data="webSearchConfigTree"
          :props="{ label: 'label', children: 'children' }"
          node-key="deptId"
          :filter-node-method="filterWebSearchConfigNode"
          default-expand-all
          class="web-search-config-tree"
        >
          <span slot-scope="{ node, data }" class="web-search-config-tree-node">
            <span class="col-dept tree-node-label">{{ node.label }}</span>
            <span v-if="isLeafNode(data)" class="col-controls">
              <span class="col-enabled">
                <el-switch
                  v-model="data.enabled"
                  :active-value="1"
                  :inactive-value="0"
                  size="small"
                  @change="val => onWebSearchEnabledChange(val, data)"
                />
              </span>
              <span class="col-quota">
                <el-input-number v-model="data.monthlyQuotaPerUser" :min="0" :max="9999" size="small" placeholder="0=不限" controls-position="right" />
                <span class="quota-unit">次/月</span>
              </span>
            </span>
          </span>
        </el-tree>
      </div>
      <span slot="footer">
        <el-button @click="webSearchConfigVisible = false">取 消</el-button>
        <el-button type="primary" :loading="webSearchConfigSaving" @click="saveWebSearchConfig">保 存</el-button>
      </span>
    </el-dialog>

    <!-- 发布弹框 -->
    <el-dialog title="发布智能体" :visible.sync="diaSwitch" width="520px" :before-close="resetFaBu">
      <el-form :model="faBu" :rules="rules1" ref="faBu" label-width="100px" class="demo-ruleForm">
        <div class="publish-mode-hint">
          <p class="publish-mode-title">接入方式：页面 + API</p>
          <p class="publish-mode-desc">确认发布后将同时开通公开页面访问与 API 接入，接入说明见「发布详情」。</p>
        </div>
        <el-form-item label="页面链接" prop="url">
          <el-input v-model="faBu.url" placeholder="发布链接将自动生成" readonly>
            <el-button slot="append" @click="copyUrl(faBu.url)" :disabled="!faBu.url">复制</el-button>
          </el-input>
        </el-form-item>
        <el-form-item label="API 接入">
          <div class="publish-api-hint">
            <p>发布后可在「发布详情」查看完整接口说明（非流式问答、反馈、CRM 工单接入等）。</p>
            <el-button type="text" :disabled="!faBu.uniqueKey" @click="previewPublishDetail">预览发布详情</el-button>
          </div>
        </el-form-item>
      </el-form>
      <span slot="footer" class="dialog-footer">
        <el-button @click="resetFaBu">取 消</el-button>
        <el-button type="primary" @click="submitFaBu('faBu')">确认发布</el-button>
      </span>
    </el-dialog>
  </div>
</template>

<script>
import { list_agent, add_agent, del_agent, edit_agent, useTree, getWebSearchDeptConfig, putWebSearchDeptConfig, getWebSearchAgentFlags, getAgentEnabledChatModels } from '@/api/knowledgeBaseManagement'
import { dept } from "@/api/system/user"
import { getInfo } from '@/api/login'
import Treeselect from "@riophae/vue-treeselect"
import "@riophae/vue-treeselect/dist/vue-treeselect.css"
import { resolveResourceUrl } from '@/utils/resourceUrl'

function validatePublishButtonUrl(rule, value, callback) {
  const url = String(value || '').trim()
  if (!url) return callback()
  if (!/^https?:\/\/\S+$/i.test(url)) {
    return callback(new Error('跳转地址必须是完整的 http:// 或 https:// 链接'))
  }
  callback()
}

export default {
  name: 'agentManagement',
  components: { Treeselect },
  data() {
    return {
      form: {
        name: '',
        deptId: undefined,
        pageNum: 1,
        pageSize: 11
      },
      cardList: [],
      list: [],
      rawList: [], // 保存原始数据，用于判断节点层级
      total: 0,
      dialogVisible: false,
      title: '',
      ruleForm: {
        name: '',
        knowIds: [],
        uniqueKey: '',
        description: '',
        logo: '',
        deptId: null,
        stage: 'official',
        kbVisible: true,
        kbDefaultEnabled: true,
        sentenceCiteEnabled: false,
        publishButtonText: '',
        publishButtonUrl: '',
        publishButtonVisible: false
      },
      rules: {
        name: [
          { required: true, message: '请输入', trigger: 'blur' },
          { max: 50, message: '智能体名称不能超过50个字符', trigger: 'blur' }
        ],
        knowIds: [
          { required: true, message: '请选择', trigger: 'change' }
        ],
        uniqueKey: [
          { required: true, message: '请输入', trigger: 'blur' }
        ],
        deptId: [
          { required: true, message: '请选择归属部门', trigger: 'change' }
        ],
        description: [
          { max: 100, message: '描述不能超过100个字符', trigger: 'blur' }
        ],
        publishButtonText: [
          { max: 32, message: '发布页按钮名称不能超过32个字符', trigger: 'blur' }
        ],
        publishButtonUrl: [
          { max: 500, message: '发布页按钮跳转地址不能超过500个字符', trigger: 'blur' },
          { validator: validatePublishButtonUrl, trigger: 'blur' }
        ]
      },
      diaSwitch: false,
      faBu: {
        url: '',
        id: '',
        status: '',
        uniqueKey: ''
      },
      rules1: {
        url: [
          { required: true, message: '发布链接不能为空', trigger: 'blur' }
        ],
      },
      enabledDeptOptions: [],
      deptOptions: [],
      // 部门过滤：管理员可选任意部门，普通用户固定本部门（仅展示，不并入查询，交由后端 @DataScope）
      isAdmin: false,
      previousKnowIds: [], // 保存上一次的选中值，用于检测因点击一级节点而自动添加的子节点
      // 联网检索配置（树形，仅子节点可配置）
      webSearchConfigVisible: false,
      webSearchConfigTree: [],
      webSearchConfigSaving: false,
      webSearchConfigKeyword: '',
      // 智能体是否支持联网检索（agentId -> true/false），所有用户可见
      webSearchEnabledMap: {},
      /** 当前已启用的对话模型（全平台共用，卡片上回显） */
      enabledChatModels: [],
      /** treeselect append-to-body 时须高于 el-dialog（默认 2000+），否则下拉被遮罩盖住 */
      agentTreeselectZIndex: 10001,
      currentUserDeptId: null
    }
  },
  computed: {
    /** 部门筛选值：管理员取 form.deptId，普通用户固定显示本部门（不参与查询，由后端作用域限定） */
    deptFilterValue: {
      get() {
        return this.isAdmin ? this.form.deptId : this.currentUserDeptId
      },
      set(v) {
        if (this.isAdmin) this.form.deptId = v
      }
    },
    /** 移动端弹窗过窄会导致 treeselect 控件被压成竖条，标签无法正常回显 */
    agentDialogWidth() {
      if (typeof window !== 'undefined' && window.innerWidth < 768) {
        return '92%'
      }
      return '560px'
    },
    selectedKnowledgeCount() {
      return Array.isArray(this.ruleForm.knowIds) ? this.ruleForm.knowIds.length : 0
    },
    effectiveAgentDeptId() {
      const agentDept = this.ruleForm.deptId
      if (agentDept != null && agentDept !== '') return agentDept
      return this.currentUserDeptId
    }
  },
  watch: {
    webSearchConfigKeyword(val) {
      this.$nextTick(() => {
        const tree = this.$refs.webSearchConfigTreeRef
        if (tree && typeof tree.filter === 'function') {
          tree.filter((val || '').trim())
        }
      })
    },
    // 监听 ruleForm.knowIds，确保它始终是数组
    'ruleForm.knowIds': {
      handler(newVal) {
        if (!Array.isArray(newVal)) {
          this.$nextTick(() => {
            this.ruleForm.knowIds = []
          })
        }
      },
      immediate: true,
      deep: true
    },
    // 部门筛选值真实变化（含选择/清空）即刷新智能体列表；不监听 @select 事件，
    // 因 treeselect 的 v-model(input) 为异步 watch 触发，会晚于 @select 同步执行，
    // 导致第一次点击查询时 form.deptId 仍是旧值、点击第二次才生效
    'form.deptId'(val, oldVal) {
      if (val === oldVal) return
      this.form.pageNum = 1
      this.handleQuery()
    },
  },
  created() {
    this.fetchCurrentUserDept()
    this.getDeptTree()
    this.handleQuery()
  },
  methods: {
    /** 统一知识库 ID 为字符串，避免雪花 ID 在 number/string 间不一致导致回显与勾选失效 */
    knowIdKey(id) {
      return id == null || id === '' ? '' : String(id)
    },
    formatKnowledgeNodeLabel(item) {
      return item.name || item.label || ''
    },
    isCrossDeptKnowledgeRoot(item, agentDeptId) {
      if (!item) return false
      const kbDeptId = item.deptId
      if (kbDeptId == null || agentDeptId == null) return false
      return String(kbDeptId) !== String(agentDeptId)
    },
    isCrossDeptSharedNode(node) {
      if (!node || !node.isRootNode) return false
      return this.isCrossDeptKnowledgeRoot(node.raw, this.effectiveAgentDeptId)
    },
    /** 展开选中节点祖先，并把菜单滚动定位到它（归属部门 / 绑定知识库共用） */
    scrollTreeselectToValue(refName, instanceId, val) {
      if (val == null || val === '') return
      const sel = this.$refs[refName]
      // 若用户此前手动折叠过祖先，这里兜底展开，确保选中项在菜单里
      try {
        if (sel && typeof sel.getNode === 'function') {
          const node = sel.getNode(val)
          if (node) {
            let p = node.parentNode
            while (p && !p.isRootNode) {
              if (!p.isExpanded && typeof sel.toggleExpanded === 'function') sel.toggleExpanded(p)
              p = p.parentNode
            }
          }
        }
      } catch (e) {
        /* 忽略内部 API 不可用的情况 */
      }
      // 等 DOM 重建后再查找选中项并滚动到它
      this.$nextTick(() => {
        this.$nextTick(() => {
          let menu = null
          if (sel && typeof sel.getMenu === 'function') {
            try { menu = sel.getMenu() } catch (e) { menu = null }
          }
          if (!menu) {
            menu = document.querySelector('.vue-treeselect__portal-target[data-instance-id="' + instanceId + '"] .vue-treeselect__menu')
          }
          if (!menu) return
          const opt = menu.querySelector('.vue-treeselect__option[data-id="' + val + '"]')
          if (opt && typeof opt.scrollIntoView === 'function') opt.scrollIntoView({ block: 'center' })
        })
      })
    },
    /** 打开归属部门下拉后，定位/滚动到已选中部门 */
    handleDeptSelectOpen() {
      this.scrollTreeselectToValue('deptTreeselect', 'agent-dept-select', this.ruleForm.deptId)
    },
    /** 打开绑定知识库下拉后，定位/滚动到第一个已选知识库目录 */
    handleKnowledgeOpen() {
      const ids = Array.isArray(this.ruleForm.knowIds) ? this.ruleForm.knowIds : []
      if (!ids.length) return
      this.scrollTreeselectToValue('knowledgeTreeselect', 'agent-knowledge-kb-select', ids[0])
    },
    clearKnowIds() {
      this.ruleForm.knowIds = []
      this.previousKnowIds = []
    },
    /** 打开联网检索配置弹窗 */
    goWorkbenchAudit() {
      this.$router.push('/workbenchAudit')
    },
    async openWebSearchConfig() {
      this.webSearchConfigVisible = true
      this.webSearchConfigKeyword = ''
      if (!this.deptOptions || !this.deptOptions.length) {
        await this.getDeptTree()
      }
      const leafDeptIds = this.getLeafDeptIds(this.deptOptions || []).filter(id => id != null && id !== '')
      const configMap = {}
      try {
        const promises = leafDeptIds.map(deptId =>
          getWebSearchDeptConfig(deptId).then(res => {
            if (res && res.code === 200 && res.data) {
              const c = res.data
              configMap[deptId] = {
                enabled: c.enabled === 1 || c.enabled === true,
                monthlyQuotaPerUser: c.monthlyQuotaPerUser ?? 0
              }
            }
          }).catch(() => {})
        )
        await Promise.all(promises)
      } catch (e) {
        console.error(e)
      }
      this.webSearchConfigTree = this.buildDeptTreeWithConfig(
        JSON.parse(JSON.stringify(this.deptOptions || [])),
        configMap
      )
      this.$nextTick(() => {
        const tree = this.$refs.webSearchConfigTreeRef
        if (tree && typeof tree.filter === 'function') {
          tree.filter('')
        }
      })
    },
    filterWebSearchConfigNode(value, data) {
      const keyword = (value || '').trim().toLowerCase()
      if (!keyword) return true
      const label = String((data && data.label) || '').toLowerCase()
      return label.includes(keyword)
    },
    /** 获取所有叶子部门 ID（仅子节点/末端节点），兼容 id/deptId/value 字段 */
    getLeafDeptIds(nodes) {
      const ids = []
      const walk = (arr) => {
        (arr || []).forEach(n => {
          const deptId = n.id ?? n.deptId ?? n.value
          if (!n.children || !n.children.length) {
            if (deptId != null && deptId !== '') ids.push(deptId)
          } else {
            walk(n.children)
          }
        })
      }
      walk(nodes)
      return ids
    },
    /** 构建带配置的部门树，仅叶子节点有 enabled、monthlyQuotaPerUser */
    buildDeptTreeWithConfig(nodes, configMap) {
      return (nodes || []).map(n => {
        const deptId = n.id ?? n.deptId ?? n.value
        const label = n.label || n.name || n.deptName || ''
        const children = this.buildDeptTreeWithConfig(n.children || [], configMap)
        const isLeaf = !children || children.length === 0
        const cfg = configMap[deptId]
        return {
          deptId,
          label,
          children: children.length ? children : undefined,
          ...(isLeaf ? {
            enabled: cfg && cfg.enabled ? 1 : 0,
            monthlyQuotaPerUser: (() => {
              const enabled = cfg && cfg.enabled
              const quota = (cfg && cfg.monthlyQuotaPerUser != null) ? cfg.monthlyQuotaPerUser : 0
              return enabled && quota === 0 ? 100 : quota
            })()
          } : {})
        }
      })
    },
    /** 联网检索启用开关变化：开启时若额度为 0 则默认为 100，关闭则不能访问（后端控制） */
    onWebSearchEnabledChange(val, data) {
      if (val === 1 && (data.monthlyQuotaPerUser == null || data.monthlyQuotaPerUser === 0)) {
        this.$set(data, 'monthlyQuotaPerUser', 100)
      }
    },
    /** 判断是否为叶子节点（仅叶子可配置） */
    isLeafNode(data) {
      return data && (!data.children || !data.children.length)
    },
    collectLeafConfigs(nodes) {
      const list = []
      const walk = (arr) => {
        (arr || []).forEach(n => {
          const deptId = n.deptId ?? n.id ?? n.value
          if (this.isLeafNode(n) && deptId != null && deptId !== '') {
            list.push({
              deptId,
              enabled: n.enabled ?? 0,
              monthlyQuotaPerUser: n.monthlyQuotaPerUser ?? 0
            })
          } else if (n.children && n.children.length) {
            walk(n.children)
          }
        })
      }
      walk(nodes)
      return list
    },
    async saveWebSearchConfig() {
      this.webSearchConfigSaving = true
      try {
        const list = this.collectLeafConfigs(this.webSearchConfigTree)
        const res = await putWebSearchDeptConfig(list)
        if (res && res.code === 200) {
          this.$message.success('保存成功')
          this.webSearchConfigVisible = false
          this.fetchWebSearchAgentFlags()
        } else {
          this.$message.error(res?.msg || '保存失败')
        }
      } catch (e) {
        console.error(e)
        this.$message.error('保存失败')
      } finally {
        this.webSearchConfigSaving = false
      }
    },
    /** 查询部门下拉树结构 */
    fetchCurrentUserDept() {
      if (this.currentUserDeptId != null && this.currentUserDeptId !== '') {
        return Promise.resolve(this.currentUserDeptId)
      }
      return getInfo().then(res => {
        const roles = (res && res.roles) || []
        if (Array.isArray(roles)) {
          this.isAdmin = roles.includes('admin')
        }
        const deptId = res && res.user && res.user.deptId
        if (deptId != null && deptId !== '') {
          this.currentUserDeptId = deptId
        }
        return this.currentUserDeptId
      }).catch(() => null)
    },
    /** 加载部门树（部门筛选下拉用） */
    getDeptTree() {
      dept().then(response => {
        const data = (response && response.data) || []
        this.deptOptions = data
        this.enabledDeptOptions = this.filterDisabledDept(JSON.parse(JSON.stringify(data)))
      }).catch(() => {
        this.deptOptions = []
        this.enabledDeptOptions = []
      })
    },
    // 过滤禁用的部门
    filterDisabledDept(deptList) {
      return deptList.filter(dept => {
        if (dept.disabled) {
          return false
        }
        if (dept.children && dept.children.length) {
          dept.children = this.filterDisabledDept(dept.children)
        }
        return true
      })
    },
    handleQuery() {
      list_agent(this.form).then(res => {
        if (res && res.code == 200) {
          this.cardList = res.rows
          this.total = Number(res.total)
          this.fetchWebSearchAgentFlags()
          this.fetchEnabledChatModels()
        } else {
          this.$message.error(res.msg)
        }
      })
    },
    /** 拉取已启用对话模型列表（与智能体列表同权限，供卡片展示） */
    fetchEnabledChatModels() {
      getAgentEnabledChatModels().then(r => {
        if (r && r.code === 200 && Array.isArray(r.data)) {
          this.enabledChatModels = r.data
        } else {
          this.enabledChatModels = []
        }
      }).catch(() => {
        this.enabledChatModels = []
      })
    },
    formatChatModelLine(m) {
      if (!m) return ''
      const prov = m.providerName || m.provider_name || ''
      const name = m.modelName || m.model_name || ''
      const label = [prov, name].filter(Boolean).join(' / ')
      const sid = m.id != null ? String(m.id) : ''
      return sid ? (`#${sid} ${label || '未命名'}`) : (label || '未命名')
    },
    /** 拉取智能体联网检索标识（所有用户可见） */
    fetchWebSearchAgentFlags() {
      const ids = (this.cardList || []).map(a => a.id).filter(Boolean)
      if (!ids.length) return
      getWebSearchAgentFlags(ids).then(r => {
        if (r && r.code === 200 && r.data) this.webSearchEnabledMap = r.data
      }).catch(() => {})
    },
    resetQuery() {
      this.form = {
        name: '',
        deptId: this.isAdmin ? this.form.deptId : undefined,
        pageNum: 1,
        pageSize: 11
      };
      this.handleQuery()
    },
    getseleList(){
      return useTree().then(res => {
        if (res && res.code == 200) {
          // 保存原始数据，并在原始数据上标记一级节点
          const data = res.data || []
          this.markRootLevelNodes(data)
          this.rawList = data
          // 格式化数据为treeselect需要的格式
          this.list = this.formatTreeSelectData(data)
          return data
        } else {
          this.$message.error(res.msg)
          return []
        }
      })
    },
    // 在原始数据上标记一级节点并设置disabled
    markRootLevelNodes(data, level = 0) {
      if (!Array.isArray(data)) return
      data.forEach(item => {
        item._isRootLevel = level === 0
        item.disabled = level === 0 // 一级节点禁用
        if (item.children && Array.isArray(item.children) && item.children.length > 0) {
          this.markRootLevelNodes(item.children, level + 1)
        }
      })
    },
    // 格式化数据为treeselect需要的格式，确保一级节点有 disabled 属性
    formatTreeSelectData(data, level = 0) {
      if (!Array.isArray(data)) return []
      
      return data.map(item => {
        // 一级节点禁用，二级及以下节点不禁用
        // level 0: 一级节点，disabled = true
        // level 1: 二级节点，disabled = false
        // level >= 2: 三级及以下节点，disabled = false
        const isDisabled = level === 0
        
        const node = {
          id: this.knowIdKey(item.id),
          label: item.name || '',
          disabled: isDisabled,
          shared: Number(item.shared) === 1,
          deptId: item.deptId,
          deptName: item.deptName || '',
          level: item.level
        }
        // 如果有children，递归处理
        if (item.children && Array.isArray(item.children) && item.children.length > 0) {
          node.children = this.formatTreeSelectData(item.children, level + 1)
        }
        return node
      })
    },
    // 规范化knowIds，确保ID类型与数据中的ID类型匹配
    normalizeKnowIds(knowIds) {
      if (!Array.isArray(knowIds) || knowIds.length === 0) {
        return []
      }
      
      if (!this.rawList || !Array.isArray(this.rawList)) {
        return knowIds
      }
      
      // 递归查找所有节点（包括子节点）的ID
      const getAllNodeIds = (nodes) => {
        const ids = []
        nodes.forEach(node => {
          ids.push(node.id)
          if (node.children && Array.isArray(node.children) && node.children.length > 0) {
            ids.push(...getAllNodeIds(node.children))
          }
        })
        return ids
      }
      
      const allNodeIds = getAllNodeIds(this.rawList)
      
      // 匹配knowIds中的ID，使用数据中实际的ID类型
      return knowIds.map(id => {
        const key = this.knowIdKey(id)
        // 尝试找到匹配的节点ID（支持字符串和数字类型匹配）
        const matchedId = allNodeIds.find(nodeId => {
          return this.knowIdKey(nodeId) === key
        })
        // 统一为字符串，与 options 树节点 id 一致
        return matchedId !== undefined ? this.knowIdKey(matchedId) : key
      }).filter(id => id !== '')
    },
    // treeselect数据规范化函数
    normalizer(node) {
      // 直接使用节点已有的 disabled 属性（formatTreeSelectData 已经设置好了）
      // formatTreeSelectData 中：一级节点 disabled=true，二级节点 disabled=false
      const result = {
        id: this.knowIdKey(node.id),
        label: node.label || node.name || '',
        children: node.children,
        disabled: node.disabled === true,
        shared: node.shared === true,
        deptId: node.deptId,
        deptName: node.deptName || '',
        level: node.level
      }
      
      return result
    },
    // 获取节点下所有子节点的ID（递归）
    getAllChildIds(node) {
      const ids = []
      if (node && node.children && Array.isArray(node.children)) {
        node.children.forEach(child => {
          ids.push(child.id)
          // 递归获取子节点的子节点
          if (child.children && Array.isArray(child.children)) {
            ids.push(...this.getAllChildIds(child))
          }
        })
      }
      return ids
    },
    // 拦截节点选择，点击一级节点时自动选中所有二级节点
    handleSelectNode(selectedNode, instanceId) {
      if (!selectedNode || !this.rawList) {
        return
      }
      
      // 检查选中的节点是否是一级节点，使用更宽松的ID比较
      let rootNode = null
      const isRootLevel = this.rawList.some(item => {
        const isMatch = String(item.id) === String(selectedNode.id) || item.id == selectedNode.id
        if (isMatch) {
          rootNode = item
        }
        return isMatch
      })
      
      if (isRootLevel && rootNode) {
        // 如果是一级节点，自动选中该一级节点下的所有二级节点
        this.$nextTick(() => {
          const currentValue = Array.isArray(this.ruleForm.knowIds) ? this.ruleForm.knowIds : []
          
          // 获取该一级节点下的所有二级节点ID（只获取直接子节点，不递归）
          const secondLevelIds = []
          if (rootNode.children && Array.isArray(rootNode.children)) {
            rootNode.children.forEach(child => {
              secondLevelIds.push(child.id)
            })
          }
          
          // 合并当前选中值和二级节点ID，移除一级节点本身
          const newValue = [...currentValue]
          
          // 移除一级节点本身（如果存在）
          const filteredValue = newValue.filter(id => {
            return String(id) !== String(selectedNode.id) && id != selectedNode.id
          })
          
          // 添加所有二级节点ID（如果还没有选中的话）
          secondLevelIds.forEach(childId => {
            const alreadySelected = filteredValue.some(id => {
              return String(id) === String(childId) || id == childId
            })
            if (!alreadySelected) {
              filteredValue.push(childId)
            }
          })
          
          // 确保 filteredValue 是数组
          const safeValue = Array.isArray(filteredValue) ? filteredValue : []
          this.ruleForm.knowIds = safeValue
          // 更新 previousKnowIds
          this.previousKnowIds = [...safeValue]
        })
      } else {
        // 如果不是一级节点，更新 previousKnowIds 为当前值
        this.$nextTick(() => {
          this.previousKnowIds = Array.isArray(this.ruleForm.knowIds) ? [...this.ruleForm.knowIds] : []
        })
      }
    },
    // 处理知识库选择变化，静默过滤掉一级节点（不提示）
    handleKnowIdsChange(value) {
      // 确保 value 是数组
      if (!Array.isArray(value)) {
        this.ruleForm.knowIds = []
        this.previousKnowIds = []
        return
      }
      
      if (!this.rawList) {
        return
      }
      
      // 获取所有一级节点的ID
      const rootLevelIds = this.rawList.map(item => item.id)
      
      // 过滤掉一级节点，只保留二级节点，使用更宽松的ID比较
      const filteredValue = value.filter(id => {
        return !rootLevelIds.some(rootId => {
          return String(rootId) === String(id) || rootId == id
        })
      })
      
      // 如果过滤后的值与原值不同，静默更新值（不提示）
      if (filteredValue.length !== value.length) {
        this.$nextTick(() => {
          this.ruleForm.knowIds = Array.isArray(filteredValue) ? filteredValue : []
          this.previousKnowIds = Array.isArray(filteredValue) ? [...filteredValue] : []
        })
      } else {
        // 更新 previousKnowIds
        this.previousKnowIds = Array.isArray(filteredValue) ? [...filteredValue] : []
      }
    },
    /** 智能体 Logo 地址：相对路径拼 API 基础路径 */
    resolveAgentLogo(logo) {
      return resolveResourceUrl(logo)
    },
    handleDia(type, val) {
      type == 'add' ? this.title = '新增' : this.title = '编辑'
      this.dialogVisible = true
      this.ruleForm.uniqueKey = type === 'add' ? this.generateUUID() : (val && (val.uniqueKey || val.unique_key)) || ''
      
      // 先加载知识库列表与用户部门，然后再设置回显数据
      Promise.all([this.getseleList(), this.fetchCurrentUserDept()]).then(() => {
        if (val) {
          this.ruleForm.name = val.name
          // 确保 ID 类型匹配（可能是字符串或数字），并确保是数组
          let knowIds = []
          if (val.knowIds) {
            if (Array.isArray(val.knowIds)) {
              knowIds = val.knowIds
            } else if (typeof val.knowIds === 'string') {
              knowIds = val.knowIds.split(",").map(id => id.trim()).filter(id => id !== '')
            }
          } else if (val.knowList && Array.isArray(val.knowList) && val.knowList.length) {
            knowIds = val.knowList.map(k => k.id).filter(id => id != null && id !== '')
          }
          
          // 将回显的ID转换为与数据中ID类型匹配的格式
          knowIds = this.normalizeKnowIds(knowIds)
          
          // 确保 knowIds 是数组
          const safeKnowIds = Array.isArray(knowIds) ? knowIds : []
          this.ruleForm.knowIds = safeKnowIds
          // 初始化 previousKnowIds 为当前值
          this.previousKnowIds = [...safeKnowIds]
          this.ruleForm.uniqueKey = val.uniqueKey || val.unique_key || ''
          this.ruleForm.description = val.description
          this.ruleForm.logo = val.logo || ''
          this.ruleForm.id = val.id
          this.ruleForm.deptId = val.deptId
          this.ruleForm.stage = val.stage || 'official'
          this.ruleForm.kbVisible = val.kbVisible != null ? !!val.kbVisible : true
          this.ruleForm.kbDefaultEnabled = val.kbDefaultEnabled != null ? !!val.kbDefaultEnabled : true
          this.ruleForm.publishButtonText = val.publishButtonText || ''
          this.ruleForm.publishButtonUrl = val.publishButtonUrl || ''
          this.ruleForm.publishButtonVisible = val.publishButtonVisible != null ? !!val.publishButtonVisible : false
        } else {
          // 新增时默认归属当前用户部门，便于共享标识正确展示
          // 清空上一次编辑残留，避免新增时带入旧智能体的名称/描述/Logo
          this.ruleForm.name = ''
          this.ruleForm.description = ''
          this.ruleForm.logo = ''
          this.ruleForm.id = null
          this.ruleForm.deptId = null
          this.ruleForm.knowIds = []
          this.previousKnowIds = []
          this.ruleForm.stage = 'official'
          this.ruleForm.sentenceCiteEnabled = false
          this.ruleForm.publishButtonText = ''
          this.ruleForm.publishButtonUrl = ''
          this.ruleForm.publishButtonVisible = false
          if (this.currentUserDeptId != null && this.currentUserDeptId !== '') {
            this.ruleForm.deptId = this.currentUserDeptId
          }
        }
      })
    },
    submitForm(formName) {
      this.$refs[formName].validate((valid) => {
        if (valid) {
          const publishButtonText = String(this.ruleForm.publishButtonText || '').trim()
          const publishButtonUrl = String(this.ruleForm.publishButtonUrl || '').trim()
          if (this.ruleForm.publishButtonVisible) {
            if (!publishButtonText) {
              this.$message.warning('显示发布页按钮时请填写按钮名称')
              return
            }
            if (!publishButtonUrl) {
              this.$message.warning('显示发布页按钮时请填写跳转地址')
              return
            }
          }
          const apiCall = this.title === '新增' ? add_agent : edit_agent
          // 确保 knowIds 是数组，然后转换为字符串（创建副本用于提交，不修改原始值）
          const knowIdsArray = Array.isArray(this.ruleForm.knowIds) ? this.ruleForm.knowIds : []
          const submitData = {
            ...this.ruleForm,
            publishButtonText,
            publishButtonUrl,
            knowIds: knowIdsArray.toString() // 提交时转换为字符串
          }
          // 句子溯源为创建时绑定属性：编辑时剔除该字段，与后端 update 不写该列双保险
          if (this.title !== '新增') {
            delete submitData.sentenceCiteEnabled
          }
          apiCall(submitData).then(res => {
            if (res && res.code === 200) {
              this.$message.success(res.msg)
              this.handleQuery()
              this.dialogVisible = false
            } else {
              this.$message.error(res.msg)
            }
          })
        } else {
          return false;
        }
      });
    },
    resetForm() {
      this.ruleForm = {
        name: '',
        knowIds: [],
        uniqueKey: '',
        description: '',
        logo: '',
        deptId: null,
        stage: 'official',
        kbVisible: true,
        kbDefaultEnabled: true,
        sentenceCiteEnabled: false,
        publishButtonText: '',
        publishButtonUrl: '',
        publishButtonVisible: false
      };
      this.previousKnowIds = [];
      this.dialogVisible = false;
    },
    openAgentStats(item) {
      const stage = String(item.stage || '').toLowerCase() === 'trial' ? 'trial' : 'official'
      this.$router.push({
        name: 'agentScoreStats',
        params: { agentId: String(item.id) },
        query: {
          ...(item.name ? { name: item.name } : {}),
          stage
        }
      })
    },
    handleCurrent(val) {
      this.form.pageNum = val;
      this.handleQuery()
    },
    handleSizes(val) {
      this.form.pageSize = val;
      this.handleQuery()
    },
    /** 底部操作区不冒泡到卡片，避免点发布/更多时误跳进对话 */
    cardFooterClickStop() {},
    handleAgentCardMenu(command, item) {
      if (command === 'publishDetail') {
        this.openPublishDetail(item)
        return
      }
      if (command === 'edit') {
        this.handleDia('edit', item)
        return
      }
      if (command === 'delete') {
        this.$confirm('确定删除该智能体吗？', '提示', {
          confirmButtonText: '确定',
          cancelButtonText: '取消',
          type: 'warning'
        }).then(() => {
          this.delList(item.id)
        }).catch(() => {})
      }
    },
    delList(id) {
      del_agent(id).then(res => {
        if (res && res.code == 200) {
          this.$message.success(res.msg)
          this.handleQuery()
        } else {
          this.$message.error(res.msg)
        }
      })
    },
    handleLook(item) {
      // 访问按钮：随时可以访问，直接跳转到聊天页面
      this.$router.push({
        name: 'agentChat',
        query: {
          id: item.id,
          uniqueKey: item.uniqueKey,
          name: item.name,
          description: item.description,
          stage: item.stage || 'official',
          kbVisible: item.kbVisible ? 1 : 0,
          kbDefaultEnabled: item.kbDefaultEnabled ? 1 : 0,
          sentenceCiteEnabled: item.sentenceCiteEnabled ? 1 : 0
        }
      }).catch(err => {
        // 如果路由名称失败，尝试使用路径
        if (err.name !== 'NavigationDuplicated') {
          console.error('路由跳转失败:', err);
          this.$router.push({
            path: '/agentChat',
            query: {
              id: item.id,
              uniqueKey: item.uniqueKey,
              name: item.name,
              description: item.description,
              stage: item.stage || 'official',
              kbVisible: item.kbVisible ? 1 : 0,
              kbDefaultEnabled: item.kbDefaultEnabled ? 1 : 0,
              sentenceCiteEnabled: item.sentenceCiteEnabled ? 1 : 0
            }
          });
        }
      });
    },
    formatKnowList(knowList) {
      if (!knowList || !Array.isArray(knowList) || knowList.length === 0) {
        return '无'
      }
      return knowList.map(item => this.formatKnowledgeNodeLabel(item)).join('、')
    },
    /** 在知识库树中解析叶子节点的一级父节点 id（与知识库首页「进入文档列表」的 parentId 一致） */
    findKnowledgeTreeParentId(nodes, leafId, parentNode = null) {
      if (!nodes || leafId == null) return null
      for (const n of nodes) {
        if (n.id === leafId || String(n.id) === String(leafId)) {
          return parentNode != null ? parentNode.id : null
        }
        if (n.children && n.children.length) {
          const r = this.findKnowledgeTreeParentId(n.children, leafId, n)
          if (r != null) return r
        }
      }
      return null
    },
    /** 点击知识库图标进入文件列表（选中第一个绑定知识库，并带 parentId 以限定左侧树范围） */
    async goToKnowledgeFileList(item) {
      if (!item.knowList || !item.knowList.length) return
      const kb = item.knowList[0]
      const knowledgeId = kb.id
      let parentId = kb.parentId != null ? kb.parentId : null
      if (parentId == null) {
        try {
          const res = await useTree()
          if (res && res.code === 200 && res.data) {
            parentId = this.findKnowledgeTreeParentId(res.data, knowledgeId)
          }
        } catch (e) {
          console.warn(e)
        }
      }
      const query = { knowledgeId }
      if (parentId != null && parentId !== '') {
        query.parentId = parentId
      }
      this.$router.push({
        path: '/knowledgeBaseManagement/allKnowledgePage',
        query
      })
    },
    handleSwitch(item) {
      if (item.status !== 'close') {
        // 当前状态不是'close'（即为'open'），需要二次确认取消发布
        this.$confirm('确定要取消发布此智能体吗？', '取消发布', {
          confirmButtonText: '确定',
          cancelButtonText: '取消',
          type: 'warning'
        }).then(() => {
          // 用户确认取消发布，直接提交，不需要表单验证
          const cancelData = {
            id: item.id,
            status: 'close',
            url: ''  // 取消发布时清空链接
          }
          edit_agent(cancelData).then(res => {
            if (res && res.code == 200) {
              this.$message.success(res.msg)
              this.handleQuery()
            } else {
              this.$message.error(res.msg || '取消发布失败')
            }
          }).catch(err => {
            this.$message.error('取消发布失败')
            console.error(err)
          })
        }).catch(() => {
          // 用户取消操作
          this.$message.info('已取消操作')
        })
      } else {
        // 发布：生成公有链接，进入仅含聊天功能的公开页，不受权限控制（/public/chat 在白名单）
        this.diaSwitch = true
        this.faBu.id = item.id
        this.faBu.status = 'open'
        this.faBu.uniqueKey = item.uniqueKey || item.unique_key || ''
        const origin = window.location.origin
        const basePath = (process.env.BASE_URL || '/').replace(/\/+$/, '') || ''
        const pathPrefix = basePath ? basePath + '/' : '/'
        this.faBu.url = `${origin}${pathPrefix}public/chat?uniqueKey=${encodeURIComponent(item.uniqueKey)}&id=${item.id}`
      }
    },
    resetFaBu() {
      this.faBu = {
        url: '',
        id: '',
        status: '',
        uniqueKey: ''
      }
      this.diaSwitch = false
    },
    openPublishDetail(item) {
      const uk = item && (item.uniqueKey || item.unique_key)
      if (!uk) return
      const basePath = (process.env.BASE_URL || '/').replace(/\/+$/, '') || ''
      const prefix = basePath ? basePath + '/' : '/'
      window.open(`${prefix}publish/agent/${encodeURIComponent(uk)}/detail`, '_blank')
    },
    previewPublishDetail() {
      if (!this.faBu.uniqueKey) return
      this.openPublishDetail({ uniqueKey: this.faBu.uniqueKey })
    },
    submitFaBu(formName) {
      this.$refs[formName].validate((valid) => {
        if (valid) {
          const uniqueKey = this.faBu.uniqueKey
          edit_agent(this.faBu).then(res => {
            if (res && res.code == 200) {
              this.$message.success(res.msg)
              this.resetFaBu()
              this.handleQuery()
              if (uniqueKey) {
                this.$confirm('发布成功，是否打开发布详情页？', '发布成功', {
                  confirmButtonText: '打开',
                  cancelButtonText: '稍后',
                  type: 'success'
                }).then(() => {
                  this.openPublishDetail({ uniqueKey })
                }).catch(() => {})
              }
            }
          })
        } else {
          return false;
        }
      });
      
    },
    generateUUID() {
      if (crypto && crypto.randomUUID) {
        return crypto.randomUUID()
      }
      return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, function(c) {
        const r = Math.random() * 16 | 0
        const v = c == 'x' ? r : (r & 0x3 | 0x8)
        return v.toString(16)
      })
    },
    copyUrl(url) {
      if (!url) {
        this.$message.warning('链接为空')
        return
      }
      // 复制到剪贴板
      const input = document.createElement('input')
      input.value = url
      document.body.appendChild(input)
      input.select()
      try {
        document.execCommand('copy')
        this.$message.success('链接已复制到剪贴板')
      } catch (err) {
        this.$message.error('复制失败，请手动复制')
      }
      document.body.removeChild(input)
    },
  }
}
</script>

<style lang="scss" scoped>
.container {
  height: calc(100vh - 90px);
  padding: 15px;
  background: #fff;
  margin: 20px;
  border-radius: 4px;
  display: flex;
  flex-direction: column;
}

.filter-bar {
  padding-bottom: 16px;

  .filter-form {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 8px 0;

    .el-form-item {
      margin-bottom: 0;
      margin-right: 20px;
    }
  }

  /* 部门过滤下拉：与知识库管理页一致（高度对齐 small 输入框，保留树形缩进） */
  .dept-filter-select {
    width: 200px;
    font-size: 13px;

    ::v-deep .vue-treeselect__control {
      height: 32px !important;
      min-height: 32px !important;
      line-height: 30px;
      padding-top: 0;
      padding-bottom: 0;
      box-sizing: border-box;
    }

    ::v-deep .vue-treeselect__value-container {
      height: 30px;
      line-height: 30px;
    }

    ::v-deep .vue-treeselect__placeholder,
    ::v-deep .vue-treeselect__single-value {
      line-height: 30px;
    }

    ::v-deep .vue-treeselect__input-container,
    ::v-deep .vue-treeselect__input {
      height: 30px;
      line-height: 30px;
      padding-top: 0;
      padding-bottom: 0;
      margin: 0;
    }

    ::v-deep .vue-treeselect__x-container,
    ::v-deep .vue-treeselect__control-arrow-container {
      width: 24px;
      line-height: 30px;
    }

    ::v-deep .vue-treeselect__menu {
      height: 320px !important;
      max-height: 320px !important;
      margin-top: 4px;
      padding: 4px 0;
      border: 1px solid #e4e7ed;
      border-radius: 8px;
      box-shadow: 0 6px 16px rgba(15, 23, 42, 0.08);
      background: #fff;
      overflow-x: hidden;
      overflow-y: auto;
      overscroll-behavior: contain;
      scrollbar-width: thin;
      scrollbar-color: #c0c4cc transparent;

      &::-webkit-scrollbar {
        width: 6px;
      }
      &::-webkit-scrollbar-thumb {
        background: #c0c4cc;
        border-radius: 3px;
      }
      &::-webkit-scrollbar-track {
        background: transparent;
      }
    }

    ::v-deep .vue-treeselect__option .vue-treeselect__label {
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }

    ::v-deep .vue-treeselect__option--highlight {
      background: #f5f7fa;
    }

    ::v-deep .vue-treeselect__option--selected {
      background: #ecf5ff;
    }

    ::v-deep .vue-treeselect__option--selected.vue-treeselect__option--highlight {
      background: #e8f3ff;
    }

    ::v-deep .vue-treeselect__label {
      font-size: 13px;
      color: #606266;
    }

    ::v-deep .vue-treeselect__option--selected .vue-treeselect__label {
      color: #409eff;
      font-weight: 600;
    }

    ::v-deep .vue-treeselect__tip {
      padding: 10px 12px;
      color: #909399;
      font-size: 12px;
    }
  }
}

@media (max-width: 1366px) {
  .filter-bar .filter-form .el-form-item {
    margin-right: 12px;
  }
}

.card-container {
  flex: 1;
  display: grid;
  /* 固定列数分档，避免 auto-fill 随容器宽度（侧边栏折叠/路由过渡瞬态）在列数间抖动；最多 4 列 */
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 20px;
  overflow-y: auto;
  padding-bottom: 20px;
  align-content: flex-start;
  /* 隐藏滚动条但保留滚动 */
  scrollbar-width: none; /* Firefox */
  -ms-overflow-style: none; /* IE/Edge */
}
.card-container::-webkit-scrollbar {
  display: none; /* Chrome/Safari */
}
@media (min-width: 900px) {
  .card-container { grid-template-columns: repeat(3, minmax(0, 1fr)); }
}
@media (min-width: 1200px) {
  .card-container { grid-template-columns: repeat(4, minmax(0, 1fr)); }
}

.card-item {
  width: auto;
  min-width: 0;
  height: 200px;
  background: #f7fbff;
  border: 1px solid rgba(84, 151, 255, 0.24);
  border-radius: 4px;
  position: relative;
  overflow: hidden;
  transition: transform 0.24s ease, box-shadow 0.24s ease, border-color 0.24s ease;

  &::before {
    content: '';
    position: absolute;
    inset: 0;
    border-radius: 4px;
    pointer-events: none;
    background: linear-gradient(135deg, rgba(88, 161, 255, 0.34), rgba(62, 210, 255, 0.16), rgba(88, 161, 255, 0.34));
    opacity: 1;
    z-index: 0;
    -webkit-mask: linear-gradient(#000 0 0) content-box, linear-gradient(#000 0 0);
    -webkit-mask-composite: xor;
    mask-composite: exclude;
    padding: 1px;
  }

  &:not(.add-card) {
    cursor: pointer;
    &:hover {
      transform: translateY(-2px);
      border-color: rgba(67, 145, 255, 0.42);
      box-shadow:
        0 10px 24px rgba(20, 90, 210, 0.16),
        0 0 0 1px rgba(98, 176, 255, 0.2) inset;
    }
  }
}

.add-card {
  background: rgba(25, 144, 255, 0.08);
  border: none;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;

  .add-content {
    text-align: center;
    color: #1990FF;

    i {
      font-size: 36px;
      display: block;
      margin-bottom: 12px;
    }

    span {
      font-size: 16px;
    }
  }
}

.card-content {
  height: 100%;
  padding: 20px;
  display: flex;
  flex-direction: column;
  position: relative;
  border-radius: 4px;
  overflow: hidden;
  z-index: 1;
  background:
    radial-gradient(circle at 12% 8%, rgba(86, 164, 255, 0.1), transparent 38%),
    linear-gradient(150deg, #ffffff 0%, #f5f9ff 100%);
  border: 1px solid rgba(120, 180, 255, 0.34);
  box-shadow:
    inset 0 0 0 1px rgba(255, 255, 255, 0.72),
    0 0 18px rgba(62, 128, 255, 0.08);

  &::before {
    content: '';
    position: absolute;
    inset: 1px;
    border-radius: 4px;
    pointer-events: none;
    background: linear-gradient(180deg, rgba(255, 255, 255, 0.62), rgba(255, 255, 255, 0));
    opacity: 0.55;
    z-index: 0;
  }

  &::after {
    content: '';
    position: absolute;
    top: 0;
    left: -40%;
    width: 30%;
    height: 100%;
    pointer-events: none;
    background: linear-gradient(110deg, rgba(255, 255, 255, 0) 0%, rgba(158, 226, 255, 0.5) 50%, rgba(255, 255, 255, 0) 100%);
    transform: skewX(-16deg);
    transition: left 0.42s ease;
    opacity: 0.45;
    z-index: 0;
  }

  &:hover::after {
    left: 110%;
  }

  .card-header,
  .card-footer {
    position: relative;
    z-index: 1;
  }

  .card-header {
    display: flex;
    align-items: flex-start;
    flex: 1;

    .icon-wrapper {
      width: 70px;
      height: 70px;
      background: linear-gradient(180deg, #73b4ff 0%, #1990ff 100%);
      border-radius: 50%;
      display: flex;
      align-items: center;
      justify-content: center;
      flex-shrink: 0;
      box-shadow: 0 4px 12px rgba(25, 144, 255, 0.3);
      cursor: pointer;
      transition: transform 0.2s ease, box-shadow 0.2s ease;
      &:hover {
        transform: scale(1.05);
        box-shadow: 0 6px 16px rgba(25, 144, 255, 0.4);
      }

      .card-icon {
        width: 40px;
        height: 40px;
      }

      .card-icon--custom {
        width: 46px;
        height: 46px;
        object-fit: contain;
        border-radius: 10px;
        background: rgba(255, 255, 255, 0.92);
        padding: 3px;
        box-sizing: border-box;
      }
    }

    .card-info {
      flex: 1;
      margin-left: 16px;
      overflow: hidden;

      .card-title-row {
        display: flex;
        align-items: center;
        gap: 8px;
        margin-bottom: 8px;
        min-width: 0;
      }
      .card-title {
        font-size: 16px;
        font-weight: 500;
        color: #303133;
        margin: 0;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
        flex: 1;
        min-width: 0;
      }

      .card-meta {
        display: flex;
        align-items: center;
        flex-wrap: wrap;
        gap: 8px 12px;
        font-size: 12px;
        color: #909399;
        margin-top: 20px;

        .meta-pill {
          display: inline-flex;
          align-items: center;
          gap: 6px;
          padding: 4px 10px;
          border-radius: 10px;
          font-size: 12px;
          font-weight: 500;
          transition: all 0.2s ease;
          .meta-pill-icon { width: 14px; height: 14px; }
          .meta-pill-text { line-height: 1; }
        }
        .meta-knowledge {
          background: linear-gradient(135deg, rgba(25, 144, 255, 0.12) 0%, rgba(77, 171, 247, 0.08) 100%);
          color: #1971c2;
        }
        .meta-knowledge.meta-clickable:hover {
          background: linear-gradient(135deg, rgba(25, 144, 255, 0.18) 0%, rgba(77, 171, 247, 0.12) 100%);
          color: #1890ff;
        }
        .meta-websearch {
          background: linear-gradient(135deg, rgba(25, 144, 255, 0.12) 0%, rgba(77, 171, 247, 0.08) 100%);
          color: #1971c2;
        }
        .meta-trial {
          background: linear-gradient(135deg, rgba(245, 158, 11, 0.18) 0%, rgba(251, 191, 36, 0.1) 100%);
          color: #b45309;
          border: 1px solid rgba(245, 158, 11, 0.45);
          box-shadow: 0 0 0 1px rgba(255, 255, 255, 0.6) inset;
        }
        .meta-detail {
          background: linear-gradient(135deg, rgba(99, 102, 241, 0.12) 0%, rgba(129, 140, 248, 0.08) 100%);
          color: #4338ca;
        }
        .meta-detail.meta-clickable:hover {
          background: linear-gradient(135deg, rgba(99, 102, 241, 0.2) 0%, rgba(129, 140, 248, 0.14) 100%);
        }
        .meta-models {
          background: linear-gradient(135deg, rgba(99, 102, 241, 0.14) 0%, rgba(129, 140, 248, 0.08) 100%);
          color: #4338ca;
        }
        .meta-models--warn {
          background: linear-gradient(135deg, rgba(239, 68, 68, 0.12) 0%, rgba(252, 165, 165, 0.08) 100%);
          color: #b91c1c;
        }
        .meta-clickable { cursor: pointer; }
      }
    }
  }

  .card-footer {
    display: flex;
    justify-content: space-between;
    align-items: center;
    padding-top: 12px;
    border-top: 1px solid #ebeef5;
    margin-top: auto;

    .status-btn {
      display: inline-flex;
      align-items: center;
      justify-content: center;
      gap: 6px;
      min-width: 88px;
      height: 28px;
      padding: 0 12px;
      background: linear-gradient(135deg, rgba(25, 144, 255, 0.12) 0%, rgba(77, 171, 247, 0.08) 100%);
      border-radius: 14px;
      font-size: 12px;
      font-weight: 500;
      color: #1971c2;
      cursor: pointer;
      transition: all 0.25s ease;
      white-space: nowrap;
      .status-btn-icon { width: 14px; height: 14px; }
      &:hover {
        background: linear-gradient(135deg, rgba(25, 144, 255, 0.18) 0%, rgba(77, 171, 247, 0.12) 100%);
        color: #1890ff;
      }
      &.is-published {
        background: linear-gradient(135deg, rgba(25, 144, 255, 0.12) 0%, rgba(77, 171, 247, 0.08) 100%);
        color: #1971c2;
        &:hover {
          background: linear-gradient(135deg, rgba(25, 144, 255, 0.18) 0%, rgba(77, 171, 247, 0.12) 100%);
          color: #1890ff;
        }
      }
    }

    .card-actions {
      display: flex;
      gap: 10px;
      align-items: center;

      .card-action-icon {
        display: inline-flex;
        align-items: center;
        justify-content: center;
        width: 24px;
        height: 24px;
        cursor: pointer;
        color: #606266;
        opacity: 0.65;
        transition: all 0.3s;
        flex-shrink: 0;
        &:hover {
          opacity: 1;
          transform: scale(1.08);
          color: #1890ff;
        }
      }
      .card-action-chat:hover {
        color: #1971c2;
      }
      .card-action-chat .el-icon-chat-dot-round {
        font-size: 20px;
        line-height: 1;
      }
      .card-action-svg {
        width: 22px;
        height: 22px;
        display: block;
      }

      .score-entry {
        display: inline-flex;
        align-items: center;
        justify-content: center;
        width: 24px;
        height: 24px;
        cursor: pointer;
        color: #e65100;
        font-size: 18px;
        opacity: 0.7;
        transition: all 0.3s;
        &:hover {
          opacity: 1;
          transform: scale(1.1);
        }
      }
    }
  }
}

.pagination {
  padding: 16px 0;
  display: flex;
  justify-content: flex-end;
}

.el-select {
  width: 100%;
}

::v-deep .el-pagination {
  .el-pagination__sizes {
    margin-left: 10px;
  }
}

.web-search-config-btn {
  cursor: pointer;
  font-size: 20px;
  color: #606266;
  padding: 4px 8px;
  &:hover { color: #1990ff; }
}
.web-search-config-hint {
  margin: 0 0 12px 0;
  font-size: 13px;
  color: #909399;
}
.web-search-config-search {
  margin-bottom: 10px;
}
.web-search-config-table {
  border: 1px solid #ebeef5;
  border-radius: 4px;
  overflow: hidden;
}
.web-search-config-header {
  display: grid;
  grid-template-columns: 1fr 80px minmax(200px, 1fr);
  gap: 24px 28px;
  align-items: center;
  padding: 14px 24px 14px 18px;
  background: #f5f7fa;
  font-size: 13px;
  font-weight: 500;
  color: #606266;
}
.web-search-config-header .col-dept { padding-left: 18px; }
.web-search-config-header .col-enabled { text-align: center; }
.web-search-config-tree {
  max-height: 360px;
  overflow-y: auto;
  padding: 14px 24px 14px 18px;
}
.web-search-config-tree-node {
  display: grid;
  grid-template-columns: 1fr 80px minmax(200px, 1fr);
  gap: 24px 28px;
  align-items: center;
  width: 100%;
  min-height: 40px;
}
.web-search-config-tree-node .tree-node-label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.web-search-config-tree-node .col-controls {
  display: contents;
}
.web-search-config-tree-node .col-enabled {
  display: flex;
  justify-content: center;
}
.web-search-config-tree-node .col-quota {
  display: flex;
  align-items: center;
  gap: 10px;
  min-height: 32px;
}
.web-search-config-tree-node .col-quota :deep(.el-input-number) {
  flex: 1;
  min-width: 120px;
}
.web-search-config-tree-node .col-quota :deep(.el-input-number--small) {
  height: 32px;
  line-height: 32px;
}
.web-search-config-tree-node .col-quota :deep(.el-input-number--small .el-input__inner) {
  height: 32px;
  line-height: 32px;
}
.web-search-config-tree-node .col-quota .quota-unit {
  flex-shrink: 0;
  font-size: 12px;
  color: #909399;
}
.web-search-config-tree :deep(.el-tree-node__content) {
  height: auto !important;
  padding: 4px 0 !important;
  min-height: 40px !important;
  align-items: center !important;
  box-sizing: border-box !important;
  margin-bottom: 0;
  border-bottom: 1px solid #eef3fa;
}
.web-search-config-tree :deep(.el-tree-node) {
  margin-bottom: 0;
}
.web-search-config-tree :deep(.el-tree-node:last-child) {
  margin-bottom: 0;
}
.web-search-config-tree :deep(.el-tree-node:last-child > .el-tree-node__content) {
  margin-bottom: 0;
  border-bottom: none;
}
.web-search-config-tree :deep(.el-tree-node__content > .el-tree-node__expand-icon) {
  flex-shrink: 0;
}
</style>

<style lang="scss">
/* 智能体卡片：模型列表 tooltip 挂在 body，需全局样式 */
.agent-card-models-tooltip-popper {
  max-width: 340px !important;
  line-height: 1.55;
  font-size: 12px;
}
.agent-card-models-tooltip-popper .agent-card-models-tooltip-title {
  font-weight: 600;
  margin-bottom: 6px;
}
.agent-card-models-tooltip-popper .agent-card-models-tooltip-line {
  margin: 3px 0;
  word-break: break-all;
}
.agent-card-models-tooltip-popper .agent-card-models-tooltip-idx {
  margin-right: 4px;
  opacity: 0.9;
}
.agent-card-models-tooltip-popper .agent-card-models-tooltip-def {
  margin-left: 4px;
  opacity: 0.9;
  font-size: 11px;
}

/* 联网检索配置弹窗：append-to-body，需全局样式才能稳定生效 */
.web-search-config-dialog {
  height: 620px;
  max-height: 620px;
  display: flex;
  flex-direction: column;
}
.web-search-config-dialog .el-dialog__header {
  flex-shrink: 0;
}
.web-search-config-dialog .el-dialog__footer {
  flex-shrink: 0;
}
.web-search-config-dialog .el-dialog__body {
  flex: 1;
  min-height: 0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
}
.web-search-config-dialog .web-search-config-table {
  flex: 1;
  min-height: 0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
}
.web-search-config-dialog .web-search-config-header {
  flex-shrink: 0;
}
.web-search-config-dialog .web-search-config-tree {
  flex: 1;
  min-height: 0;
  max-height: none;
  overflow-y: auto;
  padding: 14px 24px 14px 18px;
}
.web-search-config-dialog .web-search-config-search {
  margin-bottom: 10px;
}
.web-search-config-dialog .web-search-config-tree-node {
  display: grid;
  grid-template-columns: 1fr 80px minmax(200px, 1fr);
  gap: 24px 28px;
  align-items: center;
  width: 100%;
  min-height: 40px;
}
.web-search-config-dialog .web-search-config-tree-node .col-quota {
  display: flex;
  align-items: center;
  gap: 10px;
  min-height: 32px;
}
.web-search-config-dialog .web-search-config-tree-node .col-quota .el-input-number {
  flex: 1;
  min-width: 120px;
}
.web-search-config-dialog .web-search-config-tree-node .col-quota .el-input-number--small {
  height: 32px;
  line-height: 32px;
}
.web-search-config-dialog .web-search-config-tree-node .col-quota .el-input-number--small .el-input__inner {
  height: 32px;
  line-height: 32px;
}
.web-search-config-dialog .web-search-config-tree .el-tree-node__content {
  height: auto !important;
  padding: 4px 0 !important;
  min-height: 40px !important;
  box-sizing: border-box !important;
  align-items: center !important;
  margin-bottom: 0;
  border-bottom: 1px solid #eef3fa;
}
.web-search-config-dialog .web-search-config-tree .el-tree-node:last-child > .el-tree-node__content {
  margin-bottom: 0;
  border-bottom: none;
}
</style>

<style lang="scss">
/* append-to-body 弹窗需全局样式；修复移动端 treeselect 控件被压窄导致标签竖排、下拉勾选不同步 */
.agent-form-dialog {
  width: 560px;
  max-width: calc(100vw - 32px);

  /* 编辑弹窗固定高度：内容超高时表单区内部滚动，避免撑爆视口 */
  .el-dialog__body {
    max-height: calc(100vh - 210px);
    overflow-y: auto;
    overscroll-behavior: contain;
  }

  .agent-knowledge-picker {
    width: 100%;
  }

  .agent-knowledge-summary {
    display: flex;
    align-items: center;
    justify-content: space-between;
    margin-top: 8px;
    padding: 6px 10px;
    background: #f5f7fa;
    border-radius: 4px;

    &__text {
      font-size: 13px;
      color: #606266;

      strong {
        color: #1990FF;
        font-weight: 600;
      }
    }

    &__clear {
      padding: 0;
      font-size: 12px;
    }
  }

  .el-form-item__content {
    line-height: normal;
  }

  /* 标签置顶：所有控件统一 36px 高度，视觉节奏一致 */
  .el-form-item__label {
    display: block;
    float: none;
    height: auto;
    padding: 0 0 7px;
    line-height: 20px;
    font-size: 13px;
    color: #606266;
  }

  .agent-form-grid {
    display: grid;
    grid-template-columns: 1fr 1fr;
    column-gap: 16px;
  }

  .agent-logo-tip {
    margin-top: 6px;
    font-size: 12px;
    line-height: 1.5;
    color: #909399;
  }

  .agent-logo-reset {
    padding: 0 0 0 6px;
    font-size: 12px;
  }

  .agent-form-group {
    margin-bottom: 18px;

    &__title {
      padding: 0 0 7px;
      line-height: 20px;
      font-size: 13px;
      color: #606266;
    }
  }

  /* 运行状态：标题沿用其它标签样式；三项用带边框的盒子框起来，行内标签保持左侧样式 */
  .agent-settings {
    width: 100%;
    border: 1px solid #ebeef5;
    border-radius: 6px;
    background: #fafbfc;
    padding: 4px 12px;
  }

  .agent-settings-row {
    display: flex;
    align-items: center;
    min-height: 36px;

    & + & {
      margin-top: 2px;
    }

    &__label {
      flex: none;
      width: 72px;
      margin-right: 8px;
      font-size: 13px;
      line-height: 20px;
      color: #606266;
    }

    &__control {
      flex: 1;
      min-width: 0;
    }

    &__hint {
      margin-top: 4px;
      font-size: 12px;
      line-height: 1.5;
      color: #909399;
    }
  }

  .vue-treeselect {
    width: 100%;
    max-width: 100%;
  }

  .vue-treeselect__control {
    min-height: 36px;
    height: auto !important;
  }

  .agent-knowledge-treeselect.vue-treeselect {
    width: 100%;
  }

  .agent-knowledge-treeselect .vue-treeselect__control {
    position: relative;
    display: flex !important;
    align-items: stretch;
    width: 100%;
    height: 36px !important;
    min-height: 36px;
    table-layout: auto;
    cursor: pointer;
  }

  .agent-knowledge-treeselect .vue-treeselect__value-container {
    position: relative;
    display: flex !important;
    align-items: center;
    flex: 1;
    min-width: 0;
    min-height: 34px;
    align-self: stretch;
    cursor: text;
  }

  .agent-knowledge-treeselect .vue-treeselect__multi-value {
    display: flex !important;
    align-items: center;
    flex: 1;
    width: 100%;
    min-height: 34px;
    margin-bottom: 0 !important;
  }

  /* 选中项不展示为标签，由下方“已绑定 N 个目录”摘要统一展示数量 */
  .agent-knowledge-treeselect .vue-treeselect__multi-value-item-container,
  .agent-knowledge-treeselect .vue-treeselect__limit-tip {
    display: none !important;
  }

  /* 占位文字叠在输入框上层，聚焦开始检索后由组件自身隐藏，避免与检索文本重叠 */
  .agent-knowledge-treeselect .vue-treeselect__placeholder {
    position: absolute !important;
    top: 0;
    right: 0;
    bottom: 0;
    left: 0;
    line-height: 34px;
    pointer-events: none;
    padding-left: 8px;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  /* 有值时也展示“点击继续选择知识库目录”；聚焦（开始输入）后不再强制显示 */
  .agent-knowledge-treeselect.vue-treeselect--has-value:not(.vue-treeselect--focused) .vue-treeselect__placeholder {
    display: block !important;
    color: #c0c4cc;
  }

  /* 恢复原生检索输入框：占满控件剩余宽度，可点击聚焦并在框内输入 */
  .agent-knowledge-treeselect .vue-treeselect__input-container {
    display: flex !important;
    align-items: center;
    flex: 1;
    min-width: 0;
    padding-left: 8px;
    padding-right: 5px;
    outline: none;
    cursor: text;
  }

  .agent-knowledge-treeselect .vue-treeselect__input {
    width: 100% !important;
    height: 34px;
    line-height: 34px;
    padding: 0 !important;
    border: none !important;
    box-shadow: none !important;
    background: transparent !important;
  }

  .agent-knowledge-treeselect .vue-treeselect__control-arrow-container,
  .agent-knowledge-treeselect .vue-treeselect__x-container {
    display: flex !important;
    align-items: center;
    justify-content: center;
    align-self: center;
    width: 20px;
    height: 36px;
    line-height: 1;
    flex-shrink: 0;
    position: relative;
    z-index: 2;
  }

  .agent-knowledge-treeselect .vue-treeselect__x,
  .agent-knowledge-treeselect .vue-treeselect__control-arrow {
    display: block;
  }

  .vue-treeselect__multi-value {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    width: 100%;
  }

  .vue-treeselect__multi-value-item-container {
    max-width: 100%;
  }

  .vue-treeselect__multi-value-label {
    white-space: nowrap;
    max-width: 100%;
    overflow: hidden;
    text-overflow: ellipsis;
  }
}

@media (max-width: 767px) {
  .agent-form-dialog {
    width: calc(100vw - 32px) !important;
    margin-top: 4vh !important;

    .agent-form.el-form--label-left .el-form-item__label {
      float: none;
      display: block;
      width: 100% !important;
      text-align: left;
      padding: 0 0 6px;
      line-height: 1.4;
    }

    .agent-form.el-form--label-left .el-form-item__content {
      margin-left: 0 !important;
      width: 100%;
    }

    .agent-form-grid {
      grid-template-columns: 1fr !important;
    }
  }
}

/* 知识库下拉 portal 挂在 body，必须在 .agent-form-dialog 外写；用 instance-id 精确命中 */
.vue-treeselect__portal-target[data-instance-id="agent-knowledge-kb-select"] {
  .vue-treeselect__menu {
    margin-top: 4px;
    padding: 4px 0;
    border: 1px solid #e4e7ed;
    border-radius: 8px;
    box-shadow: 0 6px 16px rgba(15, 23, 42, 0.08);
    background: #fff;
    overflow-x: hidden;
    overscroll-behavior: contain;
    scrollbar-width: thin;
    scrollbar-color: #c0c4cc transparent;

    &::-webkit-scrollbar {
      width: 6px;
    }
    &::-webkit-scrollbar-thumb {
      background: #c0c4cc;
      border-radius: 3px;
    }
    &::-webkit-scrollbar-track {
      background: transparent;
    }
  }

  .vue-treeselect__option {
    font-size: 13px;
  }

  .vue-treeselect__option--highlight {
    background: #f5f7fa;
  }

  .vue-treeselect__option--selected {
    background: #ecf5ff;
  }

  .vue-treeselect__option--selected.vue-treeselect__option--highlight {
    background: #e8f3ff;
  }

  .vue-treeselect__label-container,
  .vue-treeselect__label {
    font-size: 13px !important;
    line-height: 1.4 !important;
    color: #606266 !important;
    font-weight: 400 !important;
  }

  .vue-treeselect__count {
    color: #b1b3b8 !important;
  }

  .vue-treeselect__option--disabled .vue-treeselect__label-container {
    color: #c0c4cc !important;
  }

  .vue-treeselect__option--selected .vue-treeselect__label-container,
  .vue-treeselect__option--selected .vue-treeselect__label {
    color: #409eff !important;
    font-weight: 600 !important;
  }

  .kb-tree-option {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
    width: 100%;
    min-width: 0;

    &__name {
      flex: 1;
      min-width: 0;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }

    &__shared-tag {
      flex-shrink: 0;
      display: inline-flex;
      align-items: center;
      gap: 3px;
      max-width: 42%;
      padding: 0 6px;
      height: 18px;
      border-radius: 9px;
      background: linear-gradient(135deg, rgba(77, 171, 247, 0.14) 0%, rgba(25, 113, 194, 0.08) 100%);
      border: 1px solid rgba(77, 171, 247, 0.28);
      color: #1971c2;
      font-size: 11px;
      line-height: 1;

      i {
        font-size: 10px;
        flex-shrink: 0;
      }
    }

    &__shared-text {
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
  }
}

/* 归属部门下拉：与卡片页「部门过滤」下拉的菜单样式保持一致 */
.vue-treeselect__portal-target[data-instance-id="agent-dept-select"] {
  .vue-treeselect__menu {
    margin-top: 4px;
    padding: 4px 0;
    border: 1px solid #e4e7ed;
    border-radius: 8px;
    box-shadow: 0 6px 16px rgba(15, 23, 42, 0.08);
    background: #fff;
    overflow-x: hidden;
    overscroll-behavior: contain;
    scrollbar-width: thin;
    scrollbar-color: #c0c4cc transparent;

    &::-webkit-scrollbar {
      width: 6px;
    }
    &::-webkit-scrollbar-thumb {
      background: #c0c4cc;
      border-radius: 3px;
    }
    &::-webkit-scrollbar-track {
      background: transparent;
    }
  }

  .vue-treeselect__option .vue-treeselect__label {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .vue-treeselect__option--highlight {
    background: #f5f7fa;
  }

  .vue-treeselect__option--selected {
    background: #ecf5ff;
  }

  .vue-treeselect__option--selected.vue-treeselect__option--highlight {
    background: #e8f3ff;
  }

  .vue-treeselect__label {
    font-size: 13px;
    color: #606266;
  }

  .vue-treeselect__option--selected .vue-treeselect__label {
    color: #409eff;
    font-weight: 600;
  }

  .vue-treeselect__tip {
    padding: 10px 12px;
    color: #909399;
    font-size: 12px;
  }
}

.publish-mode-hint {
  margin-bottom: 16px;
  padding: 12px 14px;
  background: #f0f9ff;
  border-radius: 8px;
  border: 1px solid #bae6fd;
}
.publish-mode-title {
  margin: 0 0 4px;
  font-weight: 600;
  color: #0369a1;
}
.publish-mode-desc {
  margin: 0;
  font-size: 13px;
  color: #64748b;
}
.publish-api-hint p {
  margin: 0 0 4px;
  font-size: 13px;
  color: #64748b;
  line-height: 1.5;
}
</style>
