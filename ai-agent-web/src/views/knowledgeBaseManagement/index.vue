<template>
  <div class="container">
    <!-- Tab + 筛选（同行：左 Tab，右筛选） -->
    <div class="kb-toolbar">
      <div class="kb-toolbar__left">
        <div class="kb-scope-nav__tabs" role="tablist">
          <button
            type="button"
            role="tab"
            class="kb-scope-tab"
            :class="{ 'is-active': activeTab === 'dept' }"
            :aria-selected="activeTab === 'dept'"
            @click="switchTab('dept')"
          >
            <span class="kb-scope-tab__icon">
              <i class="el-icon-folder-opened"></i>
            </span>
            <span class="kb-scope-tab__text">
              <span class="kb-scope-tab__label">本部门知识库</span>
              <span class="kb-scope-tab__desc">管理与维护</span>
            </span>
          </button>
          <button
            type="button"
            role="tab"
            class="kb-scope-tab"
            :class="{ 'is-active': activeTab === 'shared' }"
            :aria-selected="activeTab === 'shared'"
            @click="switchTab('shared')"
          >
            <span class="kb-scope-tab__icon kb-scope-tab__icon--shared">
              <i class="el-icon-share"></i>
            </span>
            <span class="kb-scope-tab__text">
              <span class="kb-scope-tab__label">共享知识库</span>
              <span class="kb-scope-tab__desc">跨部门只读</span>
            </span>
          </button>
        </div>
      </div>
      <div class="kb-toolbar__filter">
        <el-form :model="form" ref="form" :inline="true" class="filter-form" @submit.native.prevent="handleQuery">
          <el-form-item label="所属部门：">
            <treeselect
              v-model="deptFilterValue"
              :options="deptOptions"
              :disabled="deptFilterDisabled"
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
          <el-form-item label="知识库名称：" prop="name">
            <el-input
              v-model="form.name"
              class="kb-name-input"
              placeholder="请输入"
              clearable
              size="small"
              style="width: 280px"
              maxlength="30"
              show-word-limit
              @clear="clearNameQuery"
              @keydown.enter.native.prevent="handleQuery"
            ></el-input>
          </el-form-item>
          <el-form-item>
            <el-button type="primary" size="small" @click="handleQuery">查询</el-button>
          </el-form-item>
          <el-form-item class="sort-item">
            <div class="sort-toggle" role="group" aria-label="按创建时间排序">
              <button
                type="button"
                class="sort-toggle__btn"
                :class="{ 'is-active': form.isAsc === 'ASC' }"
                title="按创建时间升序"
                @click="setTimeOrder('ASC')"
              >
                <i class="el-icon-sort-up"></i>
                <span>升序</span>
              </button>
              <button
                type="button"
                class="sort-toggle__btn"
                :class="{ 'is-active': form.isAsc === 'DESC' }"
                title="按创建时间降序"
                @click="setTimeOrder('DESC')"
              >
                <i class="el-icon-sort-down"></i>
                <span>降序</span>
              </button>
            </div>
          </el-form-item>
        </el-form>
      </div>
      <!-- 文档处理统计：成功/失败数字，失败可点 -->
      <div v-if="activeTab === 'dept'" class="kb-toolbar__summary">
        <div class="doc-summary">
          <span class="doc-metric doc-metric--success" title="处理成功（可用）的文档数">
            <span class="doc-metric__label">成功</span>
            <span class="doc-metric__value">{{ docProcessStats.successCount }}</span>
          </span>
          <button
            type="button"
            class="doc-metric doc-metric--failed"
            :class="{ 'is-clickable': docProcessStats.failedCount > 0 }"
            :title="docProcessStats.failedCount > 0 ? '点击查看失败文档并批量处理' : '处理失败文档数'"
            @click="goFailedDocuments"
          >
            <span class="doc-metric__label">失败</span>
            <span class="doc-metric__value">{{ docProcessStats.failedCount }}</span>
            <i v-if="docProcessStats.failedCount > 0" class="el-icon-arrow-right doc-metric__go"></i>
          </button>
        </div>
      </div>
    </div>

    <!-- 卡片区域 -->
    <div class="card-container">
      <!-- 新增知识库卡片（仅本部门） -->
      <div v-if="activeTab === 'dept'" class="card-item add-card" @click="handleDia('add')">
        <div class="add-content">
          <i class="el-icon-plus"></i>
          <span>新增知识库</span>
        </div>
      </div>

      <!-- 知识库卡片列表 -->
      <div class="card-item" v-for="(item, i) in cardList" :key="i">
        <div class="card-content">
          <span
            class="card-doc-count card-doc-count--corner"
            :title="activeTab === 'shared' ? '共享目录下已审核通过且可用的文档数' : '已审核通过且可用的文档数（不含审核中、已撤回等）'"
          >
            <i class="el-icon-document"></i>
            <span class="doc-num">{{ displayDocCount(item) }}</span>
          </span>
          <div class="card-header">
            <div class="icon-wrapper" @click.stop="handleLook(item.id, item)" title="进入文档列表">
              <svg class="card-icon" viewBox="0 0 48 48" fill="none" xmlns="http://www.w3.org/2000/svg">
                <path d="M8 10h14v26H8V10z" fill="white" fill-opacity="0.95"/>
                <path d="M26 10h14v26H26V10z" fill="white" fill-opacity="0.88"/>
                <path d="M12 16h6M12 22h6M12 28h6" stroke="rgba(25,113,194,0.4)" stroke-width="1" stroke-linecap="round"/>
              </svg>
            </div>
            <div class="card-info">
              <p v-if="activeTab === 'shared' && item.deptName" class="card-dept">{{ item.deptName }}</p>
              <h4 class="card-title">{{ item.name }}</h4>
              <p class="card-desc">{{ item.description }}</p>
              <div class="card-meta-above">
                <span
                  v-if="item.createByName"
                  class="card-creator-badge"
                  :title="'创建人：' + item.createByName"
                >
                  <i class="el-icon-user"></i>
                  <span class="creator-name">{{ item.createByName }}</span>
                </span>
              </div>
            </div>
          </div>
          <div class="card-footer">
            <span
              class="card-time"
              :title="'创建时间：' + (item.createTime || item.updateTime || '')"
            >{{ item.createTime || item.updateTime || '—' }}</span>
            <div class="card-actions">
              <img src="../../assets/images/查看.png" alt="" @click="handleLook(item.id, item)">
              <template v-if="activeTab === 'dept'">
              <img src="../../assets/images/编辑.png" alt="" @click="handleDia('edit', item)">
              <el-popconfirm title="确定删除吗？" @confirm="delList(item.id)">
                <el-button slot="reference" type="text" style="padding: 0;">
                  <img src="../../assets/images/删除.png" alt="" style="vertical-align: middle; cursor: pointer;">
                </el-button>
              </el-popconfirm>
              </template>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- 分页 -->
    <div class="pagination">
      <el-pagination background layout="prev, pager, next, sizes" :total="total" :current-page="form.pageNum" :page-size="form.pageSize" :page-sizes="[11, 20, 50]" @size-change="handleSizes" @current-change="handleCurrent"></el-pagination>
    </div>
    <!--  -->
    <el-dialog :title="'知识库'+title" :visible.sync="dialogVisible" width="30%" :before-close="resetForm">
      <el-form :model="ruleForm" :rules="rules" ref="ruleForm" label-width="100px" class="demo-ruleForm">
        <el-form-item label="知识库名称" prop="name">
          <el-input v-model="ruleForm.name" placeholder="请输入" clearable  maxlength="30" show-word-limit></el-input>
        </el-form-item>
        <el-form-item label="归属部门" prop="deptId">
          <treeselect v-model="ruleForm.deptId" :options="deptOptions" :show-count="true" placeholder="请选择归属部门" no-results-text="未找到匹配的部门" no-options-text="暂无部门选项" />
        </el-form-item>
        <el-form-item label="描述">
          <el-input type="textarea" :rows="5" v-model="ruleForm.description" clearable></el-input>
        </el-form-item>
      </el-form>
      <span slot="footer" class="dialog-footer">
        <el-button @click="resetForm">取 消</el-button>
        <el-button type="primary" @click="submitForm('ruleForm')">提 交</el-button>
      </span>
    </el-dialog>
  </div>
</template>

<script>
import { listIndex, listSharedIndex, add_knowledge, del_knowledge, edit_knowledge, getDocumentProcessStats } from '@/api/knowledgeBaseManagement'
import { getInfo } from '@/api/login'
import { dept } from "@/api/system/user"
import Treeselect from "@riophae/vue-treeselect"
import "@riophae/vue-treeselect/dist/vue-treeselect.css"

export default {
  name: 'knowledgeBaseManagement',
  components: { Treeselect },
  data() {
    return {
      activeTab: 'dept',
      form:{
        name: '',
        deptId: undefined,
        orderByColumn:'createTime',
        isAsc:'ASC',
        pageNum: 1,
        pageSize: 11
      },
      cardList: [],
      total:0,
      // 部门过滤：管理员可选任意部门（含子部门），普通用户固定本部门（仅展示，不并入查询，交由后端 @DataScope）
      isAdmin: false,
      currentUserDeptId: null,
      dialogVisible: false,
      title:'',
      ruleForm: {
        name: '',
        deptId: null,
        description: '',
      },
      rules: {
        name: [
          { required: true, message: '请输入知识库名称', trigger: 'blur' },
          { max: 30, message: '知识库名称不能超过30个字符', trigger: 'blur' }
        ],
        deptId: [
          { required: true, message: '请选择归属部门', trigger: 'change' }
        ],
      },
      deptOptions: [],
      ruleId: null,
      // 文档处理总计
      docProcessStats: { successCount: 0, failedCount: 0 },
    }
  },
  computed: {
    /** 本部门页：非管理员锁定本部门；共享页：可按归属部门筛选（管理员/普通用户均可选） */
    deptFilterDisabled() {
      return this.activeTab === 'dept' && !this.isAdmin
    },
    /** 部门筛选值 */
    deptFilterValue: {
      get() {
        if (this.activeTab === 'shared' || this.isAdmin) {
          return this.form.deptId
        }
        return this.currentUserDeptId
      },
      set(v) {
        if (this.activeTab === 'shared' || this.isAdmin) {
          this.form.deptId = v
        }
      }
    }
  },
  watch: {
    /** 部门筛选值真实变化（含选择/清空）即联动刷新；不监听 @select 事件，
     *  因 treeselect 的 v-model(input) 为异步 watch 触发，会晚于 @select 同步执行，
     *  导致第一次点击查询时 form.deptId 仍是旧值、点击第二次才生效 */
    'form.deptId'(val, oldVal) {
      if (val === oldVal) return
      this.form.pageNum = 1
      this.handleQuery()
      this.fetchDocProcessStats()
    }
  },
  created(){
    this.fetchCurrentUser()
    this.getDeptTree()
    this.handleQuery()
    this.fetchDocProcessStats()
  },
  activated(){
    // keep-alive 二次进入时刷新总计（可能在其他页面批量重新处理后失败数变化）
    this.fetchDocProcessStats()
  },
  methods: {
    /** 拉取当前用户角色与部门，用于控制部门过滤是否可切换 */
    fetchCurrentUser() {
      getInfo().then(res => {
        const roles = (res && res.roles) || []
        this.isAdmin = Array.isArray(roles) && roles.includes('admin')
        const deptId = res && res.user && res.user.deptId
        if (deptId != null && deptId !== '') {
          this.currentUserDeptId = deptId
        }
      }).catch(() => {})
    },
    handleQuery(){
      const api = this.activeTab === 'shared' ? listSharedIndex : listIndex
      api(this.form).then(res => {
        if(res&&res.code==200){
          this.cardList = res.rows
          this.total = Number(res.total)
        }else{
          this.$message.error(res.msg)
        }
      })
    },
    switchTab(name) {
      if (this.activeTab === name) return
      this.activeTab = name
      this.form.pageNum = 1
      // 切换本部门/共享时清空所属部门；若原本有值，由 form.deptId 的 watch 触发查询，避免重复请求
      if (this.form.deptId != null && this.form.deptId !== '') {
        this.form.deptId = undefined
      } else {
        this.handleQuery()
      }
    },
    displayDocCount(item) {
      if (!item) return 0
      if (this.activeTab === 'shared') {
        const n = item.sharedDocCount != null ? item.sharedDocCount : item.docCount
        return n != null ? n : 0
      }
      return item.docCount != null ? item.docCount : 0
    },
    resetQuery(){
      this.form = {
        name:'',
        deptId: this.isAdmin ? this.form.deptId : undefined,
        orderByColumn:'createTime',
        isAsc:'ASC',
        pageNum: 1,
        pageSize: 11
      };
      this.handleQuery()
    },
    /** 输入框右侧 ×：清空名称并重新查询（保留排序） */
    clearNameQuery() {
      this.form.name = ''
      this.form.pageNum = 1
      this.handleQuery()
    },
    handleDia(type, val) {
      type == 'add' ? this.title = '新增' : this.title = '编辑'
      this.dialogVisible = true
      this.getDeptTree()
      if (val) {
        this.ruleForm.name = val.name || ''
        this.ruleForm.deptId = val.deptId || null
        this.ruleForm.description = val.description || ''
        this.ruleId = val.id || null
      } 
    },
    // 获取部门树
    getDeptTree() {
      dept().then(res => {
        this.deptOptions = (res && res.data) || []
      }).catch(() => {
        this.deptOptions = []
      })
    },
    submitForm(formName) {
      this.$refs[formName].validate((valid) => {
        if (valid) {
          if(this.title === '新增'){
            add_knowledge(this.ruleForm).then(res => {
              if (res && res.code === 200) {
                this.$message.success(res.msg)
                this.resetForm()
                this.dialogVisible = false
                this.handleQuery()
              } else {
                this.$message.error(res.msg)
              }
            })
          }else{
            edit_knowledge(this.ruleId,this.ruleForm).then(res => {
              if (res && res.code === 200) {
                this.$message.success(res.msg)
                this.resetForm()
                this.dialogVisible = false
                this.handleQuery()
              } else {
                this.$message.error(res.msg)
              }
            })
          }
        } else {
          return false;
        }
      });
    },
    resetForm() {
      this.ruleForm = {
        name: '',
        deptId: null,
        description: '',
      }
      this.dialogVisible = false
      this.$refs.ruleForm && this.$refs.ruleForm.clearValidate()
    },
    handleCurrent(val) {
      this.form.pageNum = val;
      this.handleQuery()
    },
    handleSizes(val) {
      this.form.pageSize = val;
      this.form.pageNum = 1; // 切换每页条数时重置到第1页
      this.handleQuery()
    },
    delList(id){
      del_knowledge(id).then(res => { 
        if(res&&res.code == 200){
          this.$message.success(res.msg)
          this.handleQuery()
        }else{
          this.$message.error(res.msg)
        }
      })
    },
    handleLook(id, item){
      sessionStorage.setItem('allKnowledgePageResetDocFilters', '1')
      const query = { parentId: id }
      if (this.activeTab === 'shared') {
        query.mode = 'shared'
        if (item && item.deptName) query.deptName = item.deptName
      }
      this.$router.push({
        path:'/knowledgeBaseManagement/allKnowledgePage',
        query
      })
    },
    /** 当前生效的部门过滤值（管理员选择的部门；普通用户不传，交由后端按本部门） */
    activeDeptFilter() {
      return this.isAdmin ? this.form.deptId : undefined
    },
    // 拉取文档处理总计（管理员可按所选部门，普通用户本部门）
    fetchDocProcessStats() {
      getDocumentProcessStats({ deptId: this.activeDeptFilter() }).then(res => {
        if (res && res.code == 200 && res.data) {
          this.docProcessStats = {
            successCount: Number(res.data.successCount) || 0,
            failedCount: Number(res.data.failedCount) || 0
          }
        }
      }).catch(() => {})
    },
    // 失败 > 0 时进入失败文档页面
    goFailedDocuments() {
      if (!this.docProcessStats.failedCount) {
        this.$message.info('暂无可处理的失败文档')
        return
      }
      const query = {}
      const deptId = this.activeDeptFilter()
      if (deptId != null && deptId !== '') {
        query.deptId = deptId
      }
      this.$router.push({ path: '/knowledgeBaseManagement/failedDocuments', query })
    },
    // 切换时间排序状态
    toggleTimeOrder() {
      this.setTimeOrder(this.form.isAsc === 'ASC' ? 'DESC' : 'ASC')
    },
    setTimeOrder(order) {
      if (order !== 'ASC' && order !== 'DESC') return
      if (this.form.isAsc === order) return
      this.form.isAsc = order
      this.handleQuery()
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

.kb-toolbar {
  display: flex;
  align-items: center;
  gap: 16px;
  margin-bottom: 16px;
  padding-bottom: 12px;
  border-bottom: 1px solid #e8ecf1;
  flex-shrink: 0;
  flex-wrap: wrap;

  &__left {
    display: flex;
    align-items: center;
    gap: 12px;
    flex-shrink: 0;
    min-width: 0;
  }

  &__filter {
    flex: 1;
    min-width: 280px;
    display: flex;
    justify-content: flex-end;

    .filter-form {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      justify-content: flex-end;

      .el-form-item {
        margin-bottom: 0;
        margin-right: 12px;

        &:last-child {
          margin-right: 0;
        }
      }
    }
  }

  &__summary {
    flex-shrink: 0;
  }
}

.sort-toggle {
  display: inline-flex;
  align-items: center;
  height: 32px;
  padding: 2px;
  background: #f4f6f8;
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  box-sizing: border-box;

  &__btn {
    display: inline-flex;
    align-items: center;
    justify-content: center;    gap: 4px;
    height: 26px;
    padding: 0 10px;
    border: none;
    border-radius: 6px;
    background: transparent;
    color: #909399;
    font-size: 12px;
    line-height: 1;
    cursor: pointer;
    transition: background 0.15s, color 0.15s, box-shadow 0.15s;

    i {
      font-size: 13px;
    }

    &:hover:not(.is-active) {
      color: #606266;
      background: rgba(255, 255, 255, 0.7);
    }

    &.is-active {
      background: #fff;
      color: #409eff;
      font-weight: 600;
      box-shadow: 0 1px 2px rgba(0, 0, 0, 0.06);
    }
  }
}

/* 部门过滤下拉：宽度 + 高度与 size=small 输入框(32px)对齐 */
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

  /* 下拉面板：固定高度 + 内部滚动；不改 option padding，保留树形缩进 */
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

  ::v-deep .vue-treeselect__option {
    border-radius: 0;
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

.kb-scope-nav__tabs {
  display: flex;
  align-items: stretch;
  gap: 8px;
}

/* 文档处理统计：成功/失败数字 */
.doc-summary {
  display: inline-flex;
  align-items: center;
  gap: 12px;
  height: 32px;
  padding: 0 12px;
  box-sizing: border-box;
  background: #fff;
  border: 1px solid #e4e7ed;
  border-radius: 8px;
}

.doc-metric {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 0;
  border: none;
  background: transparent;
  font: inherit;
  white-space: nowrap;
  cursor: default;

  &__label {
    font-size: 12px;
    font-weight: 400;
    color: #909399;
  }

  &__value {
    font-size: 15px;
    font-weight: 700;
    font-variant-numeric: tabular-nums;
    line-height: 1;
  }

  &__go {
    font-size: 12px;
    font-weight: 400;
  }

  &--success .doc-metric__value {
    color: #389e0d;
  }

  &--failed {
    .doc-metric__value,
    .doc-metric__go {
      color: #e03131;
    }

    &.is-clickable {
      cursor: pointer;

      &:hover {
        opacity: 0.8;
      }
    }
  }
}

.kb-scope-tab {
  position: relative;
  display: inline-flex;
  align-items: center;
  gap: 10px;
  padding: 10px 16px 14px;
  margin-bottom: -1px;
  border: none;
  background: transparent;
  cursor: pointer;
  outline: none;
  transition: background 0.2s ease;

  &::after {
    content: '';
    position: absolute;
    left: 16px;
    right: 16px;
    bottom: 0;
    height: 3px;
    border-radius: 3px 3px 0 0;
    background: linear-gradient(90deg, #1990FF 0%, #1971c2 100%);
    box-shadow: 0 2px 8px rgba(25, 144, 255, 0.3);
    opacity: 0;
    transform: scaleX(0.6);
    transition: opacity 0.22s ease, transform 0.22s ease;
  }

  &:hover:not(.is-active) {
    background: rgba(25, 144, 255, 0.04);

    .kb-scope-tab__icon {
      background: rgba(25, 144, 255, 0.1);
      color: #1990FF;
    }

    .kb-scope-tab__label {
      color: #303133;
    }
  }

  &.is-active {
    &::after {
      opacity: 1;
      transform: scaleX(1);
    }

    .kb-scope-tab__icon {
      background: linear-gradient(145deg, rgba(25, 144, 255, 0.18) 0%, rgba(25, 113, 194, 0.12) 100%);
      color: #1990FF;
      box-shadow: inset 0 0 0 1px rgba(25, 144, 255, 0.15);
    }

    .kb-scope-tab__label {
      color: #1990FF;
      font-weight: 600;
    }

    .kb-scope-tab__desc {
      color: #79b8f5;
    }
  }

  &__icon {
    flex-shrink: 0;
    width: 36px;
    height: 36px;
    display: flex;
    align-items: center;
    justify-content: center;
    border-radius: 10px;
    background: #f1f5f9;
    color: #94a3b8;
    transition: all 0.22s ease;

    i {
      font-size: 18px;
    }

    &--shared i {
      font-size: 16px;
    }
  }

  &__text {
    display: flex;
    flex-direction: column;
    align-items: flex-start;
    gap: 2px;
    min-width: 0;
  }

  &__label {
    font-size: 14px;
    line-height: 1.3;
    color: #606266;
    transition: color 0.2s ease;
    white-space: nowrap;
  }

  &__desc {
    font-size: 11px;
    line-height: 1.2;
    color: #b0b8c4;
    transition: color 0.2s ease;
    white-space: nowrap;
  }
}

@media (max-width: 768px) {
  .kb-toolbar {
    flex-direction: column;
    align-items: stretch;
    gap: 12px;

    &__left {
      flex-wrap: wrap;
    }

    &__filter {
      justify-content: stretch;

      .filter-form {
        justify-content: flex-start;
      }
    }

    &__summary {
      width: 100%;
    }
  }

  .kb-scope-nav__tabs {
    gap: 4px;
    overflow-x: auto;
    -webkit-overflow-scrolling: touch;
    scrollbar-width: none;

    &::-webkit-scrollbar {
      display: none;
    }
  }

  .kb-scope-tab {
    gap: 8px;
    padding: 8px 12px 12px;
    flex-shrink: 0;

    &::after {
      left: 12px;
      right: 12px;
    }

    &__icon {
      width: 32px;
      height: 32px;
      border-radius: 8px;

      i {
        font-size: 16px;
      }
    }

    &__label {
      font-size: 13px;
    }

    &__desc {
      display: none;
    }
  }
}

.card-dept {
  margin: 0 0 4px;
  font-size: 12px;
  color: #909399;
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
  background: #fff;
  border: 1px solid #e8e8e8;
  border-radius: 4px;
  transition: all 0.3s;
  container-type: inline-size;
  container-name: kb-card;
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
  position: relative;
  height: 100%;
  padding: 20px;
  display: flex;
  flex-direction: column;

  .card-doc-count--corner {
    position: absolute;
    top: 12px;
    right: 12px;
    z-index: 2;
    display: inline-flex;
    align-items: center;
    gap: 4px;
    padding: 3px 8px;
    background: linear-gradient(135deg, rgba(25, 144, 255, 0.1) 0%, rgba(115, 180, 255, 0.08) 100%);
    border-radius: 12px;
    font-size: 12px;
    color: #1990ff;

    i {
      font-size: 13px;
    }

    .doc-num {
      font-weight: 600;
      color: #303133;
    }
  }

  .card-header {
    display: flex;
    align-items: flex-start;
    flex: 1;
    min-height: 0;
    padding-bottom: 12px;
    padding-right: 52px;

    .icon-wrapper {
      width: 70px;
      height: 70px;
      background: linear-gradient(145deg, #4dabf7 0%, #1971c2 100%);
      border-radius: 16px;
      display: flex;
      align-items: center;
      justify-content: center;
      flex-shrink: 0;
      align-self: flex-start;
      box-shadow: 0 6px 16px rgba(25, 113, 194, 0.35), inset 0 1px 0 rgba(255,255,255,0.2);
      cursor: pointer;
      transition: all 0.25s ease;

      &:hover {
        transform: translateY(-2px);
        box-shadow: 0 8px 20px rgba(25, 113, 194, 0.4);
      }

      .card-icon {
        width: 36px;
        height: 36px;
      }
    }

    .card-info {
      flex: 1;
      margin-left: 16px;
      overflow: hidden;
      padding-top: 2px;
      min-width: 0;
      display: flex;
      flex-direction: column;
      gap: 6px;

      .card-dept {
        margin: 0;
      }

      .card-title {
        font-size: 16px;
        font-weight: 500;
        color: #303133;
        margin: 0;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
      }

      .card-desc {
        font-size: 14px;
        color: #909399;
        margin: 0;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
      }

      .card-meta-above {
        display: flex;
        align-items: center;
        gap: 8px;
        margin-top: 4px;
        min-width: 0;

        .card-creator-badge {
          display: inline-flex;
          align-items: center;
          gap: 4px;
          max-width: 100%;
          padding: 3px 8px;
          background: linear-gradient(135deg, rgba(132, 146, 166, 0.1) 0%, rgba(192, 196, 204, 0.08) 100%);
          border-radius: 12px;
          font-size: 12px;
          color: #8492a6;
          flex-shrink: 1;
          min-width: 0;

          i {
            font-size: 12px;
            flex-shrink: 0;
          }

          .creator-name {
            font-weight: 500;
            color: #606266;
            overflow: hidden;
            text-overflow: ellipsis;
            white-space: nowrap;
          }
        }
      }
    }
  }

  .card-footer {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
    padding-top: 12px;
    border-top: 1px solid #ebeef5;
    margin-top: auto;
    min-width: 0;

    .card-time {
      flex: 1;
      min-width: 0;
      font-size: 12px;
      line-height: 1.3;
      color: #c0c4cc;
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
      text-align: left;
    }

    .card-actions {
      display: flex;
      align-items: center;
      flex-shrink: 0;
      gap: 10px;

      img {
        width: 18px;
        height: 18px;
        object-fit: contain;
        cursor: pointer;
      }

      .el-button {
        line-height: 1;
      }
    }
  }
}

@container kb-card (max-width: 320px) {
  .card-content {
    padding: 16px;

    .card-header .icon-wrapper {
      width: 56px;
      height: 56px;

      .card-icon {
        width: 28px;
        height: 28px;
      }
    }

    .card-header .card-info {
      margin-left: 12px;

      .card-title {
        font-size: 14px;
      }

      .card-desc {
        font-size: 12px;
      }

      .card-meta-above {
        flex-wrap: wrap;

        .card-creator-badge {
          max-width: 100%;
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

::v-deep .el-pagination {
  .el-pagination__sizes {
    margin-left: 10px;
  }
}
</style>
