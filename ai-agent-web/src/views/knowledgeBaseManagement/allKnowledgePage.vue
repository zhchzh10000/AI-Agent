<template>
  <div class="container">
    <!-- 左侧知识库树 -->
    <div class="left-panel" :style="{ width: collapsed ? '0' : '300px' }">
      <div class="left-content" v-show="!collapsed">
        <div class="panel-header">
          <span class="title">{{ isSharedView ? '共享知识库' : '全部知识库' }}</span>
        </div>
        <div class="search-box">
          <el-input v-model="treeForm.name" placeholder="请输入搜索关键字" prefix-icon="el-icon-search" clearable size="small" maxlength="30" show-word-limit @input="filterKnowledgeTree" @clear="filterKnowledgeTree" />
        </div>
        <div class="tree-container">
          <el-tree ref="tree" :data="treeData" :props="defaultProps" node-key="id" default-expand-all :expand-on-click-node="false" :filter-node-method="filterNode" highlight-current @node-click="handleNodeClick">
            <span class="custom-tree-node" slot-scope="{ node, data }">
              <span class="node-content">
                <span
                  v-if="isSharedFolder(node, data)"
                  class="node-icon-shared"
                  title="已共享给其他部门"
                >
                  <img src="../../assets/images/文件夹.png" alt="" class="node-icon-shared__folder">
                  <i class="el-icon-share node-icon-shared__mark"></i>
                </span>
                <img v-else src="../../assets/images/文件夹.png" alt="" class="node-icon">
                <span class="node-label">
                  <span class="node-name" :title="node.label">{{ node.label }}</span>
                </span>
              </span>
              <span class="node-actions" @click.stop>
                <!-- 一级节点显示新增按钮（本部门模式） -->
                <i v-if="!isSharedView && node.level === 1" class="el-icon-plus action-btn add-btn" @click.stop="handleAddChild(data)" title="新增子知识库"></i>
                <!-- 二级节点显示更多操作（本部门模式） -->
                <el-dropdown v-if="!isSharedView && node.level === 2" trigger="click" @command="(cmd) => handleTreeCommand(cmd, data)">
                  <span class="el-dropdown-link more-btn"><i class="el-icon-more"></i></span>
                  <el-dropdown-menu slot="dropdown">
                    <el-dropdown-item command="edit"> <i class="el-icon-edit"></i> 编辑</el-dropdown-item>
                    <el-dropdown-item v-if="isDeptLeader" command="share">
                      <i class="el-icon-share"></i>
                      {{ data.shared === 1 ? '共享设置' : '共享' }}
                    </el-dropdown-item>
                    <el-dropdown-item command="delete"> <i class="el-icon-delete"></i> 删除</el-dropdown-item>
                  </el-dropdown-menu>
                </el-dropdown>
              </span>
            </span>
          </el-tree>
        </div>
      </div>
    </div>

    <!-- 右侧文档列表 -->
    <div class="right-panel" v-show="!isPreviewMode">
      <div class="panel-header">
        <div class="header-left">
          <img src="../../assets/images/retract.png" alt="" class="collapse-btn"  @click="toggleCollapse">
          <span class="title">文档列表</span>
        </div>
        <div v-if="!isSharedView" class="doc-queue-status" title="文档处理队列，每 10 秒自动刷新">
          <div class="dqs-chip dqs-chip--processing" title="当前正在处理的文档数">
            <i class="el-icon-loading dqs-chip__icon"></i>
            <span class="dqs-chip__label">处理中</span>
            <span class="dqs-chip__num">{{ processStatus.processing }}</span>
          </div>
          <div class="dqs-chip dqs-chip--queued" title="等待处理的文档数">
            <span class="dqs-chip__label">待处理</span>
            <span class="dqs-chip__num">{{ processStatus.queued }}</span>
          </div>
          <div class="dqs-chip dqs-chip--concurrency" title="全局并发上限">
            <span class="dqs-chip__label">并发</span>
            <span class="dqs-chip__num">{{ processStatus.maxConcurrency }}</span>
          </div>
          <button type="button" class="dqs-refresh-btn" title="刷新" @click="loadProcessStatus">
            <i class="el-icon-refresh"></i>
          </button>
        </div>
      </div>
      <div class="description-bar" v-if="showDescriptionBar">
        <div class="description" :title="descriptionBarText">{{ descriptionBarText }}</div>
      </div>

      <!-- 筛选条件 -->
      <div class="filter-bar">
        <el-form :inline="true" :model="queryForm" class="filter-form" @keyup.enter.native="handleSearch">
          <!-- 知识库列表：默认仅显示可用+自己提交的；可按状态进一步筛选 -->
          <el-form-item label="文件类型：">
            <el-select v-model="queryForm.docType" placeholder="全部" clearable size="small" style="width: 140px">
              <el-option label="PDF" value="pdf"></el-option>
              <el-option label="XLSX" value="xlsx"></el-option>
              <el-option label="DOC" value="doc"></el-option>
              <el-option label="DOCX" value="docx"></el-option>
              <el-option label="PPTX" value="pptx"></el-option>
              <el-option label="IMAGE" value="image"></el-option>
              <el-option label="TEXT" value="text"></el-option>
            </el-select>
          </el-form-item>
          <el-form-item label="文件名称：">
            <el-input
              v-model="queryForm.title"
              placeholder="请输入文件名称"
              clearable
              size="small"
              style="width: 280px"
              maxlength="100"
              show-word-limit
              @keyup.enter.native="handleSearch"
            ></el-input>
          </el-form-item>
          <el-form-item v-if="!isSharedView" label="状态：">
            <el-select v-model="queryForm.status" placeholder="全部" clearable size="small" style="width: 140px">
              <el-option
                v-for="item in documentStatusOptions"
                :key="item.value"
                :label="item.label"
                :value="item.value"
              />
            </el-select>
          </el-form-item>
          <el-form-item>
            <el-button type="primary" size="small" @click="handleSearch">搜索</el-button>
            <el-button size="small" @click="handleReset">重置</el-button>
          </el-form-item>
          <el-form-item class="add-btn-item" v-if="!isSharedView">
            <el-button
              class="btn-batch-rehandle"
              size="small"
              icon="el-icon-refresh"
              :disabled="!selectedRehandleRows.length || batchRehandleLoading"
              :loading="batchRehandleLoading"
              @click="handleBatchRehandle"
            >批量重新处理<span v-if="selectedRehandleRows.length">（{{ selectedRehandleRows.length }}）</span></el-button>
            <el-button
              class="btn-batch-delete"
              size="small"
              icon="el-icon-delete"
              :disabled="!selectedRows.length || batchDeleteLoading"
              :loading="batchDeleteLoading"
              @click="handleBatchDelete"
            >批量删除<span v-if="selectedRows.length">（{{ selectedRows.length }}）</span></el-button>
          </el-form-item>
          <el-form-item class="add-btn-item" v-if="currentNode && currentNode.level === 2 && !isSharedView">
            <el-button type="primary" size="small" @click="handleAdd">添加</el-button>
          </el-form-item>
        </el-form>
      </div>

      <!-- 表格 -->
      <div class="table-container">
        <el-table :data="tableData" style="width: 100%" v-loading="loading" @row-click="handleRowClick" @selection-change="handleSelectionChange" :row-class-name="rowClassName">
          <el-table-column v-if="!isSharedView" type="selection" width="42" align='center' :selectable="canBatchSelect"></el-table-column>
          <el-table-column type="index" label="序号" align='center'></el-table-column>
          <el-table-column prop="title" label="名称" width="300" show-overflow-tooltip header-align="center" align="left">
            <template slot-scope="scope">
              <div class="name-cell" :class="{ 'name-cell--disabled': scope.row.status === 'failed' }">
                <span v-if="!isSharedView" class="name-cell__status-slot">
                  <el-tooltip v-if="scope.row.hasPendingAudit" effect="dark" :content="getAuditTooltip(scope.row)" placement="top">
                    <i class="el-icon-warning audit-indicator-icon"></i>
                  </el-tooltip>
                  <span v-else-if="scope.row.status === 'withdrawn' || scope.row.status === 'rejected'" class="status-indicator" :title="scope.row.status === 'withdrawn' ? '已撤回' : '已驳回'">●</span>
                  <i v-else-if="scope.row.status === 'enabled'" class="el-icon-circle-check available-indicator-icon" title="可用"></i>
                </span>
                <img v-if="scope.row.docType == 'pptx'" src="../../assets/images/pptx.png" alt="">
                <img v-else-if="scope.row.docType == 'pdf'" src="../../assets/images/PDF.png" alt="">
                <img v-else-if="scope.row.docType == 'docx' || scope.row.docType == 'doc'" src="../../assets/images/docx.png" alt="">
                <img v-else-if="scope.row.docType == 'xlsx' || scope.row.docType == 'xls'" src="../../assets/images/xlsx.png" alt="">
                <img v-else-if="isImageDocType(scope.row.docType)" src="../../assets/images/text.png" alt="">
                <img v-else src="../../assets/images/text.png" alt="">
                <span class="title-text">{{ scope.row.title }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column prop="docType" label="类型" align='center'>
            <template slot-scope="scope">
              <el-tag type="info" size="small">
                {{ scope.row.docType }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="fileSize" label="字符数" align='center'></el-table-column>
          <el-table-column prop="createByName" label="创建人" align='center' width="120" show-overflow-tooltip>
            <template slot-scope="scope">
              <span v-if="scope.row.createByName" :title="'创建人：' + scope.row.createByName">{{ scope.row.createByName }}</span>
              <span v-else class="text-muted">-</span>
            </template>
          </el-table-column>
          <el-table-column prop="updateTime" label="上传时间"  align='center'></el-table-column>
          <el-table-column v-if="!isSharedView" prop="status" label="状态"  align='center' width="150">
            <template slot-scope="scope">
              <div class="status-cell-wrap">
                <el-tooltip
                  v-if="scope.row.status === 'failed' && scope.row.processError"  effect="dark"  :content="scope.row.processError"  placement="top">
                  <span :class="getStatusClass(scope.row.status)"> {{ getStatusText(scope.row.status) }}</span>
                </el-tooltip>
                <template v-else>
                  <span :class="getStatusClass(scope.row.status)"> {{ getStatusText(scope.row.status) }}</span>
                </template>
                <div v-if="getRetryHint(scope.row)" class="status-retry-hint">{{ getRetryHint(scope.row) }}</div>
              </div>
            </template>
          </el-table-column>
            <el-table-column v-if="!isSharedView" label="操作" width="340" fixed="right" align='center'>
              <template slot-scope="scope">
                <el-button v-if="scope.row.filePath" type="text" size="small" @click.stop="handleDownload(scope.row)">下载</el-button>
                <template v-if="scope.row.status === 'failed'">
                  <el-button type="text" size="small" @click.stop="handleProcess(scope.row.id)">重新处理</el-button>
                  <el-button type="text" size="small" class="delete-btn" @click.stop="handleDelete(scope.row)">删除</el-button>
                </template>
                <template v-else-if="scope.row.status === 'enabled'">
                  <el-button type="text" size="small" @click.stop="handleProcess(scope.row.id)">重新处理</el-button>
                  <template v-if="scope.row.hasPendingAudit">
                    <el-button v-if="scope.row.myPendingAuditOperation" type="text" size="small" @click.stop="handleWithdraw(scope.row)">撤回</el-button>
                    <span v-else class="operation-disabled">—</span>
                  </template>
                  <template v-else>
                    <el-button type="text" size="small" @click.stop="handleEdit(scope.row)">编辑</el-button>
                    <el-button type="text" size="small" class="delete-btn" @click.stop="handleDelete(scope.row)">删除</el-button>
                  </template>
                </template>
                <template v-else-if="scope.row.status === 'pending'">
                  <template v-if="isCanWithdraw(scope.row)">
                    <el-button type="text" size="small" @click.stop="handleWithdraw(scope.row)">撤回</el-button>
                  </template>
                  <template v-else>
                    <span class="operation-disabled">—</span>
                  </template>
                </template>
                <template v-else-if="scope.row.status === 'processing'">
                  <el-button v-if="!isDeptLeader" type="text" size="small" class="delete-btn" @click.stop="handleDelete(scope.row)">删除</el-button>
                  <span v-else class="operation-disabled">—</span>
                </template>
                <template v-else-if="scope.row.status === 'rejected'">
                  <el-button v-if="isDocumentCreator(scope.row)" type="text" size="small" @click.stop="handleResubmit(scope.row)">重新提交</el-button>
                  <el-button v-if="!isDeptLeader" type="text" size="small" class="delete-btn" @click.stop="handleDelete(scope.row)">删除</el-button>
                </template>
                <template v-else-if="scope.row.status === 'withdrawn'">
                  <el-button v-if="isDocumentCreator(scope.row)" type="text" size="small" @click.stop="handleResubmit(scope.row)">重新提交</el-button>
                  <el-button type="text" size="small" class="delete-btn" @click.stop="handleDelete(scope.row)">删除</el-button>
                </template>
                <template v-else>
                  <el-switch :value="scope.row.status === 'enabled'" :active-value="true" :inactive-value="false" size="mini" :disabled="scope.row.status=='processing'" @change="(val) => handleStatusSwitchChange(scope.row, val)"></el-switch>
                  <el-button type="text" size="small" style="padding-left: 10px;" @click.stop="handleProcess(scope.row.id)">重新处理</el-button>
                  <el-button type="text" size="small" @click.stop="handleRename(scope.row)">重命名</el-button>
                  <template v-if="scope.row.hasPendingAudit">
                    <el-button v-if="scope.row.myPendingAuditOperation" type="text" size="small" @click.stop="handleWithdraw(scope.row)">撤回</el-button>
                    <span v-else class="operation-disabled">—</span>
                  </template>
                  <template v-else>
                    <el-button type="text" size="small" @click.stop="handleEdit(scope.row)">编辑</el-button>
                    <el-button type="text" size="small" class="delete-btn" @click.stop="handleDelete(scope.row)">删除</el-button>
                  </template>
                </template>
              </template>
            </el-table-column>
        </el-table>
      </div>

      <!-- 分页 -->
      <div class="pagination">
        <el-pagination background layout="total, prev, pager, next" :total="total" :current-page="queryForm.pageNum" :page-size="queryForm.pageSize" @current-change="handleCurrentChange"></el-pagination>
      </div>
    </div>

    <!-- 右侧文件预览 -->
    <div class="right-panel preview-panel" v-show="isPreviewMode">
      <div class="preview-header">
      <div class="header-left">
        <span class="back-btn" @click="handleBackToList"> <i class="el-icon-arrow-left"></i> 返回</span>
        <span class="file-name" :title="(currentPreviewFile ? currentPreviewFile.title : '') + '（点击下载）'" @click="handleDownloadFile">
          <img v-if="currentPreviewFile && currentPreviewFile.docType == 'pptx'" src="../../assets/images/pptx.png" alt="" class="file-icon">
          <img v-else-if="currentPreviewFile && currentPreviewFile.docType == 'pdf'" src="../../assets/images/PDF.png" alt="" class="file-icon">
          <img v-else-if="currentPreviewFile && (currentPreviewFile.docType == 'docx' || currentPreviewFile.docType == 'doc')" src="../../assets/images/docx.png" alt="" class="file-icon">
          <img v-else-if="currentPreviewFile && (currentPreviewFile.docType == 'xlsx' || currentPreviewFile.docType == 'xls')" src="../../assets/images/xlsx.png" alt="" class="file-icon">
          <img v-else-if="currentPreviewFile && isImageDocType(currentPreviewFile.docType)" src="../../assets/images/text.png" alt="" class="file-icon">
          <img v-else src="../../assets/images/text.png" alt="" class="file-icon">
          {{ currentPreviewFile ? currentPreviewFile.title : '' }}
        </span>
        <el-button v-if="!currentPreviewFile || currentPreviewFile.status !== 'withdrawn'" type="primary" size="mini" icon="el-icon-download" @click="handleDownloadFile" style="margin-left: 15px;position: absolute; right: 40px"> 下载</el-button>
      </div>
      </div> 
      <div class="preview-content" ref="previewContent">
        <div v-if="showExcelLoading" class="preview-loading">
          <i class="el-icon-loading"></i>
          <p>正在加载表格预览…</p>
        </div>
        <div v-else-if="showExcelTable" class="excel-preview-wrap">
          <p v-if="excelPreview.truncated" class="excel-preview-truncated">仅预览每个工作表前 {{ excelMaxRowsPerSheet }} 行，完整内容请下载文件。</p>
          <el-tabs v-model="excelPreview.activeName" type="border-card" class="excel-preview-tabs">
            <el-tab-pane
              v-for="name in excelPreview.sheetNames"
              :key="name"
              :label="name"
              :name="name"
            >
              <el-table
                :data="excelPreview.rowsBySheet[name] || []"
                border
                stripe
                size="small"
                :height="excelTableHeight"
                class="excel-preview-table"
              >
                <el-table-column
                  v-for="col in (excelPreview.columnsBySheet[name] || [])"
                  :key="name + '-' + col.prop"
                  :prop="col.prop"
                  :label="col.label"
                  :min-width="col.minWidth"
                  show-overflow-tooltip
                />
              </el-table>
            </el-tab-pane>
          </el-tabs>
        </div>
        <div v-else-if="showExcelErrorOnly" class="preview-fallback preview-fallback-simple">
          <p class="preview-fallback-muted">{{ excelPreview.error || 'Excel 预览失败' }}</p>
          <p class="preview-fallback-tip">请点击下载查看原文档。</p>
        </div>
        <div v-else-if="showImagePreview" class="image-preview-wrap">
          <img :src="previewImageUrl" alt="图片预览" class="image-preview-img" />
        </div>
        <div v-else-if="showVueOfficePreview" class="office-preview-wrap">
          <div v-if="officePreviewLoading" class="preview-loading">
            <i class="el-icon-loading"></i>
            <p>正在加载文档预览…</p>
          </div>
          <vue-office-docx v-else-if="currentPreviewDocType === 'docx'" :src="officePreviewSrc" class="office-preview-src" />
          <vue-office-pptx v-else-if="currentPreviewDocType === 'pptx'" :src="officePreviewSrc" class="office-preview-src" />
          <pdf-text-preview v-else-if="currentPreviewDocType === 'pdf'" :src="officePreviewSrc" class="office-preview-src" />
        </div>
        <iframe v-else-if="previewHtmlPath" ref="previewIframe" :src="getHtmlUrl()" class="preview-iframe" frameborder="0"></iframe>
        <div v-else-if="previewStatus === 'pending'" class="preview-loading">
          <i class="el-icon-loading"></i>
          <p>预览生成中，请稍候…</p>
        </div>
        <div v-else class="preview-fallback preview-fallback-simple">
          <p class="preview-fallback-muted">预览不可用</p>
          <p class="preview-fallback-tip">请点击下载查看原文档。</p>
        </div>
      </div>
    </div>

    <!-- 新增/编辑知识库弹框 -->
    <el-dialog :title="dialogTitle" :visible.sync="dialogVisible" width="500px" :before-close="handleDialogClose">
      <el-form :model="knowledgeForm" :rules="knowledgeRules" ref="knowledgeForm" label-width="100px">
        <el-form-item label="知识库名称" prop="name">
          <el-input v-model="knowledgeForm.name" placeholder="请输入知识库名称" clearable maxlength="30" show-word-limit></el-input>
        </el-form-item>
        <el-form-item label="归属部门">
          <treeselect v-model="knowledgeForm.deptId" :options="deptOptions" :show-count="true" placeholder="请选择归属部门" :disabled="true" no-results-text="未找到匹配的部门" no-options-text="暂无部门选项" />
        </el-form-item>
        <el-form-item label="描述">
          <el-input type="textarea" :rows="4" v-model="knowledgeForm.description" placeholder="请输入描述"></el-input>
        </el-form-item>
      </el-form>
      <span slot="footer" class="dialog-footer">
        <el-button @click="handleDialogClose">取 消</el-button>
        <el-button type="primary" @click="submitKnowledgeForm" :loading="submitLoading">确 定</el-button>
      </span>
    </el-dialog>

    <!-- 重新上传文档弹框：阶段式流程 1.上传→2.解析→3.成功/失败 -->
    <el-dialog
      :title="replaceDialogTitle"
      :visible.sync="replaceFileDialogVisible"
      width="480px"
      class="replace-file-dialog"
      :close-on-click-modal="replaceFileStage !== 'parsing'"
      :show-close="replaceFileStage !== 'parsing'"
      @close="handleReplaceFileDialogClose">
      <div class="replace-dialog-body">
        <!-- 阶段步骤条：每个步骤为 图标+文字 垂直排列，保证对齐 -->
        <div class="replace-stage-wrapper">
          <div class="replace-stage-item">
            <div class="stage-dot" :class="{ active: ['upload','parsing','success','failed'].includes(replaceFileStage), done: ['parsing','success','failed'].includes(replaceFileStage) }">1</div>
            <span class="stage-label">上传文档</span>
          </div>
          <div class="stage-line" :class="{ done: ['parsing','success','failed'].includes(replaceFileStage) }"></div>
          <div class="replace-stage-item">
            <div class="stage-dot" :class="{ active: ['parsing','success','failed'].includes(replaceFileStage), done: ['success','failed'].includes(replaceFileStage) }">2</div>
            <span class="stage-label">解析文档</span>
          </div>
          <div class="stage-line" :class="{ done: ['success','failed'].includes(replaceFileStage) }"></div>
          <div class="replace-stage-item">
            <div class="stage-dot" :class="{ active: ['success','failed'].includes(replaceFileStage), done: replaceFileStage === 'success', fail: replaceFileStage === 'failed' }">3</div>
            <span class="stage-label">提交结果</span>
          </div>
        </div>

        <!-- 阶段1：上传文档 -->
        <div v-show="replaceFileStage === 'upload'" class="replace-phase replace-phase-upload">
          <el-upload
            ref="replaceFileUpload"
            :limit="1"
            :file-list="replaceFileList"
            :auto-upload="false"
            :on-change="onReplaceFileChange"
            :on-remove="onReplaceFileRemove"
            :show-file-list="false"
            accept=".pdf,.docx,.xls,.xlsx,.pptx,.jpg,.jpeg,.png,.bmp"
            action="#"
            class="replace-upload-inline">
            <div class="drop-zone">
              <i class="el-icon-upload2 drop-icon"></i>
              <p class="drop-text">点击或拖拽文件到此处</p>
              <p class="drop-hint">支持 PDF、DOCX、XLSX、PPTX、JPG、PNG 等，单个文件</p>
            </div>
          </el-upload>
          <div v-if="replaceFileList.length" class="selected-file-card">
            <i class="el-icon-document file-icon"></i>
            <div class="file-info">
              <span class="file-name" :title="replaceFileList[0].name">{{ replaceFileList[0].name }}</span>
              <span class="file-size">{{ formatFileSize(replaceFileList[0].size) }}</span>
            </div>
            <i class="el-icon-close file-remove" @click.stop="clearReplaceFile" title="移除"></i>
          </div>
        </div>

        <!-- 阶段2：解析文档（自动切换） -->
        <div v-show="replaceFileStage === 'parsing'" class="replace-phase replace-phase-parsing">
          <div class="processing-file">
            <i class="el-icon-document"></i>
            <span>{{ replaceFileList[0] && replaceFileList[0].name }}</span>
          </div>
          <div class="parsing-status">
            <i class="el-icon-loading"></i>
            <span>正在解析文档，请稍候...</span>
          </div>
          <p class="processing-hint">解析通常需要 1～2 分钟，请勿关闭弹框</p>
        </div>

        <!-- 阶段3：成功 -->
        <div v-show="replaceFileStage === 'success'" class="replace-phase replace-phase-success">
          <div class="result-box success">
            <i class="el-icon-success"></i>
            <p class="result-title">{{ replaceFileSuccessTitleText }}</p>
            <p class="result-hint">请点击下方「提交」关闭弹框</p>
          </div>
        </div>

        <!-- 阶段3：失败 -->
        <div v-show="replaceFileStage === 'failed'" class="replace-phase replace-phase-failed">
          <div class="result-box fail">
            <i class="el-icon-error"></i>
            <p class="result-title">解析失败</p>
            <p class="result-msg">{{ replaceFileError }}</p>
          </div>
        </div>
      </div>
      <span slot="footer" class="dialog-footer">
        <!-- 阶段1：选择文件后自动进入阶段2，仅保留取消 -->
        <template v-if="replaceFileStage === 'upload'">
          <el-button @click="handleReplaceFileDialogClose">取 消</el-button>
        </template>
        <!-- 阶段3 成功 -->
        <template v-else-if="replaceFileStage === 'success'">
          <el-button @click="closeReplaceAndRefresh">关 闭</el-button>
          <el-button type="primary" @click="confirmReplaceSuccess">提 交</el-button>
        </template>
        <!-- 阶段3 失败 -->
        <template v-else-if="replaceFileStage === 'failed'">
          <el-button @click="replaceFileDialogVisible = false">关 闭</el-button>
          <el-button @click="goReplaceReupload">重新上传</el-button>
          <el-button type="primary" :loading="replaceFileLoading" @click="goReplaceRetry">重新处理</el-button>
        </template>
        <!-- 阶段2 解析中：无操作按钮 -->
        <template v-else>
          <span class="replace-parsing-tip">解析中，请稍候...</span>
        </template>
      </span>
    </el-dialog>

    <!-- 重命名弹框 -->
    <el-dialog title="重命名" :visible.sync="renameDialogVisible" width="400px">
      <el-form :model="renameForm" ref="renameForm" label-width="50px">
        <el-form-item label="名称" prop="title">
          <el-input type="textarea"  v-model="renameForm.title" placeholder="请输入新名称" clearable maxlength="100" show-word-limit></el-input>
        </el-form-item>
      </el-form>
      <span slot="footer" class="dialog-footer">
        <el-button @click="submitCancle">取 消</el-button>
        <el-button type="primary" :loading="renameLoading" @click="submitRename" >确 定</el-button>
      </span>
    </el-dialog>

    <!-- 审核弹框 -->
    <el-dialog :title="auditForm.result === 'pass' ? '审核通过' : '审核驳回'" :visible.sync="auditDialogVisible" width="450px" @close="auditDialogClose">
      <el-form :model="auditForm" ref="auditFormRef" label-width="100px">
        <el-form-item v-if="auditForm.result === 'pass'" label="知识分数" required>
          <el-radio-group v-model="auditForm.score" class="audit-score-radio-group" size="small">
            <el-radio-button v-for="n in knowledgeScoreOptions" :key="n" :label="n">{{ n }}分</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="反馈原因" :required="auditForm.result === 'reject'">
          <el-input type="textarea" v-model="auditForm.comment" :rows="3" :placeholder="auditForm.result === 'reject' ? '驳回时必填，请说明原因（200字以内）' : '选填（200字以内）'" maxlength="200" show-word-limit></el-input>
        </el-form-item>
      </el-form>
      <span slot="footer" class="dialog-footer">
        <el-button @click="auditDialogVisible = false">取 消</el-button>
        <el-button type="primary" :loading="auditLoading" @click="submitAudit">确 定</el-button>
      </span>
    </el-dialog>

    <!-- 知识库共享范围 -->
    <el-dialog
      :title="shareForm.alreadyShared ? '共享设置' : '设置共享范围'"
      :visible.sync="shareDialogVisible"
      width="520px"
      custom-class="share-scope-dialog"
      @close="shareDialogClose"
    >
      <div class="share-dialog-body">
        <el-form label-width="100px">
          <el-form-item label="共享范围" required>
            <el-radio-group v-model="shareForm.scopeMode">
              <el-radio label="all">全部其他部门</el-radio>
              <el-radio label="selected">指定部门</el-radio>
            </el-radio-group>
          </el-form-item>
          <el-form-item
            label="选择部门"
            required
            :class="{ 'is-invisible': shareForm.scopeMode !== 'selected' }"
          >
            <div
              class="share-dept-tree-wrap"
              :class="{ 'is-disabled': shareForm.scopeMode !== 'selected' }"
            >
              <el-tree
                ref="shareDeptTree"
                :data="shareDeptOptionsMarked"
                show-checkbox
                node-key="id"
                :props="{ label: 'label', children: 'children', disabled: 'disabled' }"
                :check-strictly="false"
                default-expand-all
                :expand-on-click-node="false"
                empty-text="暂无部门选项"
                class="share-dept-tree"
                @check="onShareDeptTreeCheck"
              />
            </div>
            <div class="share-dept-tip">勾选父级会同时勾选其下级部门；灰色项为本部门，不可勾选</div>
          </el-form-item>
        </el-form>
      </div>
      <span slot="footer" class="dialog-footer">
        <el-button
          v-if="shareForm.alreadyShared"
          type="danger"
          plain
          :loading="shareSubmitting"
          @click="submitUnshare"
        >取消共享</el-button>
        <el-button @click="shareDialogVisible = false">取 消</el-button>
        <el-button type="primary" :loading="shareSubmitting" @click="submitShare">确 定</el-button>
      </span>
    </el-dialog>
  </div>
</template>

<script>
import { dept, shareDeptTree } from "@/api/system/user"
import Treeselect from "@riophae/vue-treeselect"
import "@riophae/vue-treeselect/dist/vue-treeselect.css"
import { knowledge_tree, shared_knowledge_tree, toggle_knowledge_share, get_knowledge_share_depts, add_knowledge, del_knowledge, edit_knowledge, docList, edit_data, del_data, doc_status, docDetail, rehandle, documentAudit, documentResubmit, documentWithdraw, documentAuditPermission, replaceFile, getProcessStatus } from '@/api/knowledgeBaseManagement'
import { validateExcelSize } from '@/utils/excelUploadLimit'
import { isOfficeTempFile, isGifFile, validateUploadFile } from '@/utils/fileUploadValidate'
import {
  parseNeedAudit,
  deleteDocConfirmMessage,
  deleteDocSuccessMessage,
  replaceFileSuccessTitle,
  replaceFileSuccessToast
} from '@/utils/documentAuditUi'
import request from '@/utils/request'
import { getToken } from '@/utils/auth'
// 在线文档预览：纯前端渲染 docx/pptx/pdf（Vue2 需 @vue/composition-api），替代后端 LibreOffice + pdf2htmlEX
import VueOfficeDocx from '@vue-office/docx'
import '@vue-office/docx/lib/index.css'
import VueOfficePptx from '@vue-office/pptx'
import PdfTextPreview from './PdfTextPreview.vue'

export default {
  name: 'allKnowledgePage',
  components: { Treeselect, VueOfficeDocx, VueOfficePptx, PdfTextPreview },
  data() {
    return {
      // 左侧面板折叠状态
      collapsed: false,
      /** 用户是否手动切换过树面板（避免窄屏自动折叠覆盖用户选择） */
      treeCollapseManual: false,
      // 树形数据
      treeForm:{
        parentId: '',
        name:'',
      },
      treeData: [],
      defaultProps: {
        children: 'children',
        label: 'name'
      },
      // 当前选中的节点
      currentNode: null,
      // 查询表单
      queryForm: {
        id: '',
        status: '',
        docType: '',
        title: '',
        pageNum: 1,
        pageSize: 10
      },
      // 表格数据
      tableData: [],
      total: 0,
      loading: false,
      // 批量选中与批量重新处理/批量删除
      selectedRows: [],
      batchRehandleLoading: false,
      batchDeleteLoading: false,
      // 新增/编辑知识库弹框
      dialogVisible: false,
      dialogTitle: '新增知识库',
      dialogType: 'add', 
      parentNode: null,
      knowledgeForm: {
        name: '',
        deptId: null,
        description: '',
        parentId: null
      },
      knowledgeRules: {
        name: [
          { required: true, message: '请输入知识库名称', trigger: 'blur' },
          { max: 30, message: '二级知识库名称不能超过30个字符', trigger: 'blur' }
        ]
      },
      submitLoading: false,
      deptOptions: [],
      shareDeptOptions: [],
      // 重命名弹框
      renameDialogVisible: false,
      renameForm: {
        id: '',
        title: ''
      },
      renameLoading: false,
      // 审核弹框
      auditDialogVisible: false,
      knowledgeScoreOptions: [1, 2, 3, 4, 5],
      auditForm: { documentId: null, result: '', comment: '', score: 1 },
      auditLoading: false,
      // ID计数器
      idCounter: 100,
      // 预览模式
      isPreviewMode: false,
      currentPreviewFile: null,
      previewHtmlPath: '', // HTML文件路径
      previewStatus: '',
      previewError: '',
      previewPollTimer: null,
      /** 文档处理队列回显：处理中/待处理/并发上限 */
      processStatus: { processing: 0, queued: 0, maxConcurrency: 0 },
      processPollTimer: null,
      previewFilePath: '',
      /** vue-office（docx/pptx/pdf）预览：文件字节 */
      officePreviewSrc: null,
      officePreviewLoading: false,
      excelMaxRowsPerSheet: 2000,
      excelPreview: {
        attempted: false,
        loading: false,
        error: '',
        sheetNames: [],
        activeName: '',
        columnsBySheet: {},
        rowsBySheet: {},
        truncated: false
      },
      isDeptLeader: false, // 部门经理或管理员（仅可删除可用文档，待审核/已撤回不可删除）
      needAudit: true,
      // 重新上传弹框：阶段 upload|parsing|success|failed
      replaceFileDialogVisible: false,
      replaceFileDocumentId: null,
      replaceFileList: [],
      replaceFileLoading: false,
      replaceFileError: '',
      replaceFileStage: 'upload',
      filterStateStoragePrefix: 'allKnowledgePageFilterState',
      sharedDeptName: '',
      shareDialogVisible: false,
      shareSubmitting: false,
      shareForm: { knowledgeId: null, ownerDeptId: null, alreadyShared: false, scopeMode: 'all', deptIds: [] },
      documentStatusOptions: [
        { value: 'enabled', label: '可用' },
        { value: 'pending', label: '待审核' },
        { value: 'processing', label: '正在处理' },
        { value: 'failed', label: '处理失败' },
        { value: 'rejected', label: '已驳回' },
        { value: 'withdrawn', label: '已撤回' },
        { value: 'disabled', label: '已禁用' }
      ],
      // 与后端 doc.process.retry-max 保持一致
      retryMax: 5,
      // 与后端批量接口上限一致
      batchLimit: 30,
      // 从失败文档弹窗「定位」进入：待定位文档 id 与标题、已定位高亮的文档 id
      pendingLocateDoc: null,
      locateTitleApplied: false,
      locatedDocId: null,
    }
  },
  watch: {
    'treeForm.name'() {
      this.filterKnowledgeTree()
    },
    'queryForm.docType'() {
      this.persistFilterState()
    },
    'queryForm.title'() {
      this.persistFilterState()
    },
    'queryForm.status'() {
      this.persistFilterState()
    },
    'shareForm.deptIds'() {
      this.$nextTick(() => this.syncShareDeptTreeChecked())
    },
    'shareForm.scopeMode'() {
      this.$nextTick(() => this.syncShareDeptTreeChecked())
    },
    shareDeptOptionsMarked() {
      this.$nextTick(() => this.syncShareDeptTreeChecked())
    }
  },
  computed: {
    isSharedView() {
      return this.$route.query.mode === 'shared'
    },
    currentKnowledgeDescription() {
      if (!this.currentNode) return ''
      const selfDesc = (this.currentNode.description || '').trim()
      if (selfDesc) return selfDesc
      const parent = this.findParentNode(this.currentNode)
      return parent ? (parent.description || '').trim() : ''
    },
    currentKnowledgeDeptName() {
      if (!this.currentNode) return ''
      const selfDept = (this.currentNode.deptName || '').trim()
      if (selfDept) return selfDept
      if (this.sharedDeptName) return String(this.sharedDeptName).trim()
      const parent = this.findParentNode(this.currentNode)
      return parent ? (parent.deptName || '').trim() : ''
    },
    descriptionBarText() {
      if (!this.currentNode) return ''
      const desc = this.currentKnowledgeDescription
      let text = ''
      if (this.isSharedView) {
        const dept = this.currentKnowledgeDeptName
        if (dept && desc) text = `${dept} · ${desc}`
        else text = dept || desc
      } else {
        text = desc
      }
      // 二级知识库回显 ID，便于对接录入等场景核对 knowledgeId
      const level = Number(this.currentNode.level)
      const id = this.currentNode.id
      if (level === 2 && id != null && id !== '') {
        const idPart = `ID：${id}`
        text = text ? `${text}（${idPart}）` : idPart
      }
      return text
    },
    showDescriptionBar() {
      return !!this.descriptionBarText
    },
    canDelete() {
      return this.isDeptLeader
    },
    /** 勾选行中可重新处理的行（enabled / disabled / failed） */
    selectedRehandleRows() {
      return (this.selectedRows || []).filter(r => ['enabled', 'disabled', 'failed'].includes(r.status))
    },
    /** 共享部门树：本知识库归属部门标记 disabled，并追加「本部门不可选」标识；空 children 省略以免误判为分支 */
    shareDeptOptionsMarked() {
      const blocked = this.shareForm && this.shareForm.ownerDeptId != null
        ? Number(this.shareForm.ownerDeptId)
        : null
      const mark = (nodes) => {
        if (!Array.isArray(nodes)) return []
        return nodes.map(n => {
          const id = n.id != null ? Number(n.id) : n.id
          const isOwn = blocked != null && id === blocked
          const baseLabel = n.label || ''
          const childList = Array.isArray(n.children) ? mark(n.children) : []
          const item = {
            id: n.id,
            label: isOwn ? `${baseLabel}（本部门，不可选）` : baseLabel,
            disabled: isOwn
          }
          if (childList.length) item.children = childList
          return item
        })
      }
      return mark(this.shareDeptOptions || [])
    },
    replaceDialogTitle() {
      const m = { upload: '重新上传文档', parsing: '正在解析', success: '提交完成', failed: '解析失败' }
      return m[this.replaceFileStage] || '重新上传文档'
    },
    imageDocMode() {
      if (!this.isPreviewMode || !this.currentPreviewFile) return false
      return this.isImageDocType(this.currentPreviewFile.docType)
    },
    showImagePreview() {
      return this.imageDocMode && !!this.previewImageUrl
    },
    previewImageUrl() {
      if (!this.previewFilePath) return ''
      const p = this.previewFilePath.trim()
      if (p.startsWith('http')) return p
      if (p.startsWith('/')) return process.env.VUE_APP_BASE_API + p
      return process.env.VUE_APP_BASE_API + '/' + p
    },
    excelDocMode() {
      if (!this.isPreviewMode || !this.currentPreviewFile) return false
      const t = String(this.currentPreviewFile.docType || '').toLowerCase()
      return t === 'xlsx' || t === 'xls'
    },
    showExcelLoading() {
      return this.excelDocMode && this.excelPreview.attempted && this.excelPreview.loading
    },
    showExcelTable() {
      return (
        this.excelDocMode &&
        this.excelPreview.attempted &&
        !this.excelPreview.loading &&
        !this.excelPreview.error &&
        (this.excelPreview.sheetNames || []).length > 0
      )
    },
    showExcelErrorOnly() {
      const ps = String(this.previewStatus || '').toLowerCase().trim()
      return (
        this.excelDocMode &&
        this.excelPreview.attempted &&
        !this.excelPreview.loading &&
        !!this.excelPreview.error &&
        !this.previewHtmlPath &&
        ps !== 'pending'
      )
    },
    /** 预览区表格可视高度，避免 el-table 不滚动 */
    excelTableHeight() {
      if (typeof window === 'undefined') return 480
      return Math.max(320, window.innerHeight - 240)
    },
    currentPreviewDocType() {
      if (!this.currentPreviewFile) return ''
      return String(this.currentPreviewFile.docType || '').toLowerCase()
    },
    /** docx/pptx/pdf 走 vue-office 前端渲染（无需后端 HTML / LibreOffice / pdf2htmlEX） */
    showVueOfficePreview() {
      return (
        this.isPreviewMode &&
        ['docx', 'pptx', 'pdf'].includes(this.currentPreviewDocType) &&
        // 加载中或字节已就绪即显示该分支，避免异步拉取间隙闪现“预览不可用”
        (this.officePreviewLoading || !!this.officePreviewSrc)
      )
    },
    replaceFileSuccessTitleText() {
      return replaceFileSuccessTitle(this.needAudit)
    }
  },
  beforeDestroy() {
    this.clearPreviewPoll()
    this.clearProcessPoll()
    if (this._narrowPcMql && this._syncNarrowPcLayout) {
      if (this._narrowPcMql.removeEventListener) {
        this._narrowPcMql.removeEventListener('change', this._syncNarrowPcLayout)
      } else if (this._narrowPcMql.removeListener) {
        this._narrowPcMql.removeListener(this._syncNarrowPcLayout)
      }
    }
    this._narrowPcMql = null
    this._syncNarrowPcLayout = null
  },
  mounted() {
    this._setupNarrowPcLayoutMql()
  },
  created() {
    // 优先使用路由参数中的 parentId，如果有则存储
    if(this.$route.query.parentId){
      this.treeForm.parentId = this.$route.query.parentId
      sessionStorage.setItem('knowledgeBaseParentId', this.$route.query.parentId)
    } else {
      // 如果路由参数中没有，则从存储中读取
      const storedParentId = sessionStorage.getItem('knowledgeBaseParentId')
      if(storedParentId){
        this.treeForm.parentId = storedParentId
      }
    }
    if (this.$route.query.deptName) {
      this.sharedDeptName = this.$route.query.deptName
    }
    // 从失败文档弹窗「定位」进入：记录目标文档 id，待列表加载后定位高亮
    if (this.$route.query.locateDoc) {
      this.pendingLocateDoc = {
        id: String(this.$route.query.locateDoc),
        title: this.$route.query.locateTitle || ''
      }
    }
    // 从知识库卡片进入时不再恢复上次筛选
    const entryFromCards = sessionStorage.getItem('allKnowledgePageResetDocFilters') === '1'
    if (entryFromCards) {
      sessionStorage.removeItem('allKnowledgePageResetDocFilters')
      this.clearFilterState()
      this.resetDocumentListFiltersOnly()
    } else {
      this.restoreFilterState()
    }
    if (this.isSharedView) {
      this.queryForm.status = ''
    }
    this.initData()
    this.getDeptTree()
    this.fetchPermission()
    this.startProcessPoll()
  },
  activated() {
    // 从知识库卡片再次进入（keep-alive）时重置筛选并刷新
    if (sessionStorage.getItem('allKnowledgePageResetDocFilters') === '1') {
      sessionStorage.removeItem('allKnowledgePageResetDocFilters')
      this.clearFilterState()
      this.resetDocumentListFiltersOnly()
    }
    // 从编辑页等返回时刷新文档列表，确保显示最新状态（如待审核）
    if (this.queryForm.knowledgeId) {
      this.getTableData()
    }
  },
  beforeRouteUpdate(to, from, next) {
    next()
    if (to.path !== '/knowledgeBaseManagement/allKnowledgePage') return
    const q = to.query || {}
    // 失败文档「定位」：切换到目标二级目录并定位高亮
    if (q.locateDoc) {
      this.pendingLocateDoc = { id: String(q.locateDoc), title: q.locateTitle || '' }
      this.locateTitleApplied = false
      this.locatedDocId = null
      if (q.knowledgeId && String(this.queryForm.knowledgeId || '') !== String(q.knowledgeId)) {
        this.initData()
      } else if (this.queryForm.knowledgeId) {
        this.getTableData()
      }
      return
    }
    if (q.openResubmit !== '1' || !q.documentId) return
    if (q.knowledgeId && String(this.queryForm.knowledgeId || '') !== String(q.knowledgeId)) {
      this.initData()
    } else if (this.queryForm.knowledgeId) {
      this.getTableData()
    }
  },
  methods: {
    isValidKnowledgeScore(score) {
      const n = Number(score)
      return Number.isInteger(n) && n >= 1 && n <= 5
    },
    isSharedFolder(node, data) {
      if (!data || Number(data.level) !== 2) return false
      if (this.isSharedView) return true
      return Number(data.shared) === 1
    },
    getFilterStateStorageKey() {
      const parentId = this.treeForm.parentId || 'global'
      return `${this.filterStateStoragePrefix}:${parentId}`
    },
    persistFilterState() {
      const payload = {
        knowledgeId: this.queryForm.knowledgeId || '',
        docType: this.queryForm.docType || '',
        title: this.queryForm.title || '',
        status: this.isSharedView ? '' : (this.queryForm.status || ''),
        pageNum: this.queryForm.pageNum || 1
      }
      sessionStorage.setItem(this.getFilterStateStorageKey(), JSON.stringify(payload))
    },
    restoreFilterState() {
      const raw = sessionStorage.getItem(this.getFilterStateStorageKey())
      if (!raw) return
      try {
        const state = JSON.parse(raw)
        if (!state || typeof state !== 'object') return
        this.queryForm.docType = state.docType || ''
        this.queryForm.title = state.title || ''
        if (!this.isSharedView) {
          this.queryForm.status = state.status || ''
        }
        this.queryForm.pageNum = Number(state.pageNum) > 0 ? Number(state.pageNum) : 1
        this.queryForm.knowledgeId = state.knowledgeId || ''
      } catch (e) {}
    },
    clearFilterState() {
      sessionStorage.removeItem(this.getFilterStateStorageKey())
    },
    fetchPermission() {
      documentAuditPermission().then(res => {
        if (res && res.code === 200 && res.data) {
          this.isDeptLeader = res.data.isDeptLeader === true
          this.needAudit = parseNeedAudit(res.data)
        }
      }).catch(() => {})
    },
    /** 审核记录「重新提交」进入：带 openResubmit/documentId 时打开对应重新提交流程（列表可能无当前页时走 docDetail） */
    applyRouteOpenResubmit() {
      const q = this.$route.query || {}
      if (q.openResubmit !== '1' || !q.documentId) return
      const docId = q.documentId
      const stripResubmitQuery = () => {
        const next = { ...q }
        delete next.openResubmit
        delete next.documentId
        this.$router.replace({ path: this.$route.path, query: next }).catch(() => {})
      }
      const row = (this.tableData || []).find(r => String(r.id) === String(docId))
      const run = (pseudoRow) => {
        if (!pseudoRow || !pseudoRow.id) {
          this.$message.warning('未找到该文档')
          stripResubmitQuery()
          return
        }
        this.handleResubmit(pseudoRow)
        stripResubmitQuery()
      }
      if (row) {
        run(row)
        return
      }
      docDetail(docId).then(res => {
        if (!res || res.code !== 200 || !res.data) {
          this.$message.warning('未找到该文档或已删除')
          stripResubmitQuery()
          return
        }
        const d = res.data
        run({ id: d.id, docType: d.docType, status: d.status })
      }).catch(() => {
        this.$message.warning('加载文档信息失败')
        stripResubmitQuery()
      })
    },
    // 从失败文档弹窗「定位」进入：在已加载的列表中定位目标文档并高亮；不在当前页时按标题过滤使其出现
    applyRouteLocateDoc() {
      const pending = this.pendingLocateDoc
      if (!pending) return
      const row = (this.tableData || []).find(r => String(r.id) === pending.id)
      if (row) {
        this.locatedDocId = pending.id
        this.pendingLocateDoc = null
        this.stripLocateQuery()
        this.$nextTick(() => {
          const rowEl = document.querySelector('.el-table__body-wrapper tr.row-located')
          if (rowEl && rowEl.scrollIntoView) rowEl.scrollIntoView({ block: 'center', behavior: 'smooth' })
        })
        return
      }
      // 当前页未命中：若尚未按标题过滤，则用标题重查，使目标文档出现在当前页
      if (!this.locateTitleApplied && pending.title) {
        this.locateTitleApplied = true
        this.queryForm.title = pending.title
        this.queryForm.pageNum = 1
        this.getTableData()
        return
      }
      // 找不到（如已删除/无权限），清理定位状态
      this.pendingLocateDoc = null
      this.locateTitleApplied = false
      this.stripLocateQuery()
    },
    // 表格行 class：定位高亮
    rowClassName({ row }) {
      return this.locatedDocId && String(row.id) === String(this.locatedDocId) ? 'row-located' : ''
    },
    stripLocateQuery() {
      const q = { ...this.$route.query }
      delete q.locateDoc
      delete q.locateTitle
      this.$router.replace({ path: this.$route.path, query: q }).catch(() => {})
    },
    // 在树中递归查找指定 id 的节点
    findNodeById(nodes, id) {      if (!nodes || !id) return null
      for (const node of nodes) {
        if (node.id === id || String(node.id) === String(id)) return node
        if (node.children) {
          const found = this.findNodeById(node.children, id)
          if (found) return found
        }
      }
      return null
    },
    findParentNode(node) {
      if (!node || node.parentId == null || node.parentId === '') return null
      return this.findNodeById(this.treeData, node.parentId)
    },
    // 初始化数据
    initData() {
      const params = { parentId: this.treeForm.parentId }
      const api = this.isSharedView ? shared_knowledge_tree : knowledge_tree
      api(params).then(res=>{
        if(res&&res.code == 200){
          this.treeData = res.data
          if (this.isSharedView && this.treeData.length > 0) {
            const root = this.treeData[0]
            this.sharedDeptName = root.deptName || ''
          }
          this.$nextTick(() => {
            this.filterKnowledgeTree()
          })
          const knowledgeId = this.$route.query.knowledgeId || this.queryForm.knowledgeId
          let targetNode = knowledgeId ? this.findNodeById(this.treeData, knowledgeId) : null
          if (targetNode) {
            this.$nextTick(() => {
              this.$refs.tree.setCurrentKey(targetNode.id)
              this.handleNodeClick(targetNode)
            })
          } else if (this.treeData.length > 0) {
            const firstNode = this.treeData[0]
            if (!this.isSharedView) {
              // 默认选中第一个父级目录，右侧展示其下全部文件
              this.$nextTick(() => {
                this.$refs.tree.setCurrentKey(firstNode.id)
                this.handleNodeClick(firstNode)
              })
            }
          }
        }else{
          this.$message.error(res.msg)
        }
      })
    },
    filterKnowledgeTree() {
      this.$nextTick(() => {
        const tree = this.$refs.tree
        if (tree && typeof tree.filter === 'function') {
          tree.filter((this.treeForm.name || '').trim())
        }
      })
    },
    knowledgeTreeNodeMatches(data, keyword) {
      if (!data || !keyword) return false
      const lower = keyword.toLowerCase()
      if (data.name && String(data.name).toLowerCase().includes(lower)) return true
      if (Array.isArray(data.children) && data.children.length) {
        return data.children.some(child => this.knowledgeTreeNodeMatches(child, keyword))
      }
      return false
    },
    // 过滤节点：匹配自身、子节点，或祖先节点名称（搜一级时展示其下目录）
    filterNode(value, data, node) {
      const keyword = (value || '').trim()
      if (!keyword) return true
      if (this.knowledgeTreeNodeMatches(data, keyword)) return true
      let parent = node && node.parent
      while (parent && parent.data) {
        if (parent.data.name && String(parent.data.name).toLowerCase().includes(keyword.toLowerCase())) {
          return true
        }
        parent = parent.parent
      }
      return false
    },
    // 点击节点（父级一级节点不可选中，仅二级节点可选中并加载文档）
    handleNodeClick(data, node) {
      // 共享视图下父级（一级）不参与选中：文档可见性需按子级共享权限逐级判定，暂不支持
      if (this.isSharedView && node && node.level === 1) {
        this.$nextTick(() => {
          if (this.currentNode) {
            this.$refs.tree.setCurrentKey(this.currentNode.id)
          }
        })
        return
      }
      this.currentNode = data
      const previousKnowledgeId = this.queryForm.knowledgeId
      const isSameKnowledge = String(previousKnowledgeId || '') === String(data.id || '')
      this.queryForm.knowledgeId = data.id
      this.$store.commit('knowledgeBaseManagement/SET_TREE',data.id)
      // 仅在切换到不同知识库时重置页码；返回同一知识库时保留上次页码
      if (!isSameKnowledge) {
        this.queryForm.pageNum = 1
      }
      this.persistFilterState()
      this.getTableData()
    },
    // 切换折叠状态
    toggleCollapse() {
      this.collapsed = !this.collapsed
      this.treeCollapseManual = true
    },
    _setupNarrowPcLayoutMql() {
      if (typeof window === 'undefined' || !window.matchMedia) return
      this._narrowPcMql = window.matchMedia('(max-width: 1366px)')
      this._syncNarrowPcLayout = () => {
        if (this.treeCollapseManual) return
        if (this._narrowPcMql.matches) {
          this.collapsed = true
        }
      }
      this._syncNarrowPcLayout()
      if (this._narrowPcMql.addEventListener) {
        this._narrowPcMql.addEventListener('change', this._syncNarrowPcLayout)
      } else {
        this._narrowPcMql.addListener(this._syncNarrowPcLayout)
      }
    },
    // 行点击事件
    handleRowClick(row, column, event) {
      // 如果点击的是操作列，不处理
      if (column && column.label === '操作') return

      if (row.status === 'failed') {
        this.$message.warning('该文档处理失败，无法打开')
        return
      }

      if (row.docType != 'text') {
        // 文件类型，显示预览
        this.currentPreviewFile = row
        docDetail(row.id).then(res=>{
          if(res&&res.code == 200){
            const data = res.data || {}
            this.applyPreviewDetail(data)
            this.isPreviewMode = true
          }else{
            this.$message.error(res.msg)
          }
        }).catch(err => {
          this.$message.error('获取文件详情失败')
          console.error(err)
        })
      }else{
        // 已撤回：任意员工仅查看，无操作权限；驳回：可修改；其他：只读
        const canEdit = !this.isSharedView && row.status === 'rejected'
        const query = { type: 'edit', id: row.id }
        if (!canEdit) {
          query.viewOnly = '1'
        }
        this.$router.push({
          path: '/knowledgeBaseManagement/addEditPage',
          query
        })
      }
    },
    // 返回列表
    handleBackToList() {
      this.clearPreviewPoll()
      this.isPreviewMode = false
      this.currentPreviewFile = null
      this.previewHtmlPath = ''
      this.previewStatus = ''
      this.previewError = ''
      this.previewFilePath = ''
      this.officePreviewSrc = null
      this.officePreviewLoading = false
      this.resetExcelPreview()
    },
    resetExcelPreview() {
      this.excelPreview = {
        attempted: false,
        loading: false,
        error: '',
        sheetNames: [],
        activeName: '',
        columnsBySheet: {},
        rowsBySheet: {},
        truncated: false
      }
    },
    applyPreviewDetail(data) {
      const d = data || {}
      this.previewHtmlPath = d.htmlPath || ''
      this.previewStatus = d.previewStatus != null && d.previewStatus !== '' ? d.previewStatus : ''
      this.previewError = d.previewError || ''

      const storagePath = d.originalFilePath || d.filePath || d.fileName
      this.previewFilePath = storagePath || ''

      const isExcel =
        this.currentPreviewFile &&
        ['xlsx', 'xls'].includes(String(this.currentPreviewFile.docType || '').toLowerCase())

      if (isExcel && storagePath) {
        this.clearPreviewPoll()
        this.excelPreview.attempted = true
        this.excelPreview.error = ''
        this.excelPreview.sheetNames = []
        this.excelPreview.columnsBySheet = {}
        this.excelPreview.rowsBySheet = {}
        this.excelPreview.truncated = false
        this.loadExcelPreview(storagePath)
        return
      }

      this.resetExcelPreview()

      if (this.imageDocMode && storagePath) {
        this.clearPreviewPoll()
        return
      }

      // docx/pptx/pdf：vue-office 前端直渲源文件，无需后端 HTML / LibreOffice / pdf2htmlEX
      const isVueOffice =
        this.currentPreviewFile &&
        ['docx', 'pptx', 'pdf'].includes(
          String(this.currentPreviewFile.docType || '').toLowerCase()
        )
      if (isVueOffice && storagePath) {
        this.clearPreviewPoll()
        this.loadOfficePreview(storagePath)
        return
      }

      if (this.previewHtmlPath || this.previewStatus === 'failed' || this.previewStatus === 'success') {
        this.clearPreviewPoll()
      } else if (this.previewStatus === 'pending' || (this.previewStatus === '' && this.isFileDocType(this.currentPreviewFile))) {
        this.startPreviewPoll()
      } else {
        this.clearPreviewPoll()
      }
    },
    /** 与下载一致：相对路径由 axios baseURL 拼接；不传完整 http（另走 fetch） */
    normalizeStoragePathForRequest(path) {
      if (!path || typeof path !== 'string') return ''
      const p = path.trim()
      if (!p) return ''
      return p.startsWith('/') ? p : '/' + p
    },
    async loadExcelPreview(storagePath) {
      this.excelPreview.loading = true
      this.excelPreview.error = ''
      try {
        const raw = String(storagePath || '').trim()
        if (/^https?:\/\//i.test(raw)) {
          await this.loadExcelFromUrl(raw)
          return
        }
        const reqUrl = this.normalizeStoragePathForRequest(raw)
        const buf = await request({
          url: reqUrl,
          method: 'get',
          responseType: 'arraybuffer',
          timeout: 120000
        })
        await this.applyExcelArrayBuffer(buf)
      } catch (e) {
        const msg =
          (e && e.message) ||
          (typeof e === 'string' ? e : '') ||
          '无法下载或解析该表格'
        this.excelPreview.error = msg
        if (!this.previewHtmlPath && (this.previewStatus === '' || this.previewStatus === 'pending')) {
          this.startPreviewPoll()
        }
      } finally {
        this.excelPreview.loading = false
      }
    },
    async loadExcelFromUrl(fullUrl) {
      const token = getToken()
      const headers = {}
      if (token) headers.Authorization = 'Bearer ' + token
      const res = await fetch(fullUrl, { method: 'GET', headers, credentials: 'include' })
      if (!res.ok) throw new Error(`HTTP ${res.status}`)
      const buf = await res.arrayBuffer()
      await this.applyExcelArrayBuffer(buf)
    },
    /** docx/pptx/pdf：拉取源文件字节作为 vue-office 的 :src（ArrayBuffer），vue-office 内部渲染 */
    async loadOfficePreview(storagePath) {
      this.officePreviewLoading = true
      this.officePreviewSrc = null
      try {
        const raw = String(storagePath || '').trim()
        if (/^https?:\/\//i.test(raw)) {
          await this.loadOfficeFromUrl(raw)
          return
        }
        const reqUrl = this.normalizeStoragePathForRequest(raw)
        const buf = await request({
          url: reqUrl,
          method: 'get',
          responseType: 'arraybuffer',
          timeout: 120000
        })
        await this.applyOfficeArrayBuffer(buf)
      } catch (e) {
        const msg =
          (e && e.message) ||
          (typeof e === 'string' ? e : '') ||
          '无法下载该文档，请点击下载查看'
        this.officePreviewSrc = null
        this.previewError = msg
      } finally {
        this.officePreviewLoading = false
      }
    },
    async loadOfficeFromUrl(fullUrl) {
      const token = getToken()
      const headers = {}
      if (token) headers.Authorization = 'Bearer ' + token
      const res = await fetch(fullUrl, { method: 'GET', headers, credentials: 'include' })
      if (!res.ok) throw new Error(`HTTP ${res.status}`)
      const buf = await res.arrayBuffer()
      await this.applyOfficeArrayBuffer(buf)
    },
    async applyOfficeArrayBuffer(buf) {
      if (!buf || !(buf instanceof ArrayBuffer) || buf.byteLength === 0) {
        throw new Error('文件内容为空')
      }
      this.officePreviewSrc = buf
      this.previewError = ''
    },
    async applyExcelArrayBuffer(buf) {
      if (!buf || !(buf instanceof ArrayBuffer) || buf.byteLength === 0) {
        throw new Error('文件内容为空')
      }
      const { parseExcelWorkbookToTables } = await import('@/utils/excelFrontendPreview')
      const parsed = await parseExcelWorkbookToTables(buf, {
        maxRowsPerSheet: this.excelMaxRowsPerSheet
      })
      this.excelPreview.sheetNames = parsed.sheetNames || []
      this.excelPreview.activeName = this.excelPreview.sheetNames[0] || ''
      this.excelPreview.columnsBySheet = parsed.columnsBySheet || {}
      this.excelPreview.rowsBySheet = parsed.rowsBySheet || {}
      this.excelPreview.truncated = !!parsed.truncated
      if (!this.excelPreview.sheetNames.length) {
        throw new Error('未解析到工作表')
      }
    },
    isImageDocType(docType) {
      if (!docType) return false
      const t = String(docType).toLowerCase()
      return t === 'image' || ['jpg', 'jpeg', 'png', 'bmp'].includes(t)
    },
    isFileDocType(row) {
      if (!row || !row.docType) return false
      const t = String(row.docType).toLowerCase()
      return t !== 'text'
    },
    startPreviewPoll() {
      this.clearPreviewPoll()
      let n = 0
      const max = 36
      this.previewPollTimer = setInterval(() => {
        n++
        if (!this.isPreviewMode || !this.currentPreviewFile) {
          this.clearPreviewPoll()
          return
        }
        docDetail(this.currentPreviewFile.id).then(res => {
          if (!res || res.code !== 200 || !res.data) return
          const d = res.data
          this.previewHtmlPath = d.htmlPath || ''
          this.previewStatus = d.previewStatus != null && d.previewStatus !== '' ? d.previewStatus : this.previewStatus
          this.previewError = d.previewError || ''
          if (this.previewHtmlPath || this.previewStatus === 'failed' || this.previewStatus === 'success' || n >= max) {
            this.clearPreviewPoll()
          }
        }).catch(() => {})
      }, 5000)
    },
    clearPreviewPoll() {
      if (this.previewPollTimer) {
        clearInterval(this.previewPollTimer)
        this.previewPollTimer = null
      }
    },
    /** 文档处理队列回显：拉取处理中/待处理/并发上限 */
    loadProcessStatus() {
      getProcessStatus().then(res => {
        if (res && res.code === 200 && res.data) {
          this.processStatus = res.data
        }
      }).catch(() => {})
    },
    startProcessPoll() {
      this.clearProcessPoll()
      this.loadProcessStatus()
      this.processPollTimer = setInterval(() => {
        this.loadProcessStatus()
      }, 10000)
    },
    clearProcessPoll() {
      if (this.processPollTimer) {
        clearInterval(this.processPollTimer)
        this.processPollTimer = null
      }
    },
    // 获取HTML文件URL
    getHtmlUrl() {
      if (!this.previewHtmlPath) return ''
      // 构建完整的HTML文件URL
      let htmlUrl = ''
      if (this.previewHtmlPath.startsWith('/')) {
        htmlUrl = process.env.VUE_APP_BASE_API + this.previewHtmlPath
      } else if (!this.previewHtmlPath.startsWith('http')) {
        htmlUrl = process.env.VUE_APP_BASE_API + '/' + this.previewHtmlPath
      } else {
        htmlUrl = this.previewHtmlPath
      }
      
      return htmlUrl
    },
    // 获取表格数据
    getTableData() {
      if (!this.queryForm.knowledgeId) return
      this.loading = true
      const params = { ...this.queryForm, listScope: 'knowledgeBase' }
      if (this.isSharedView) {
        params.sharedView = true
        params.status = ''
      }
      docList(params).then(res=>{
        if(res&&res.code == 200){
          this.tableData = res.rows
          this.total = Number(res.total)
          this.loading = false
          this.$nextTick(() => this.applyRouteOpenResubmit())
          this.$nextTick(() => this.applyRouteLocateDoc())
        }else{
          this.$message.error(res.msg)
        }
      })
    },
    // 搜索
    handleSearch() {
      this.queryForm.pageNum = 1
      this.persistFilterState()
      this.getTableData()
    },
    // 重置
    /** 重置文档列表筛选字段（与「重置」按钮一致，但不请求列表） */
    resetDocumentListFiltersOnly() {
      this.queryForm.status = ''
      this.queryForm.docType = ''
      this.queryForm.title = ''
      this.queryForm.pageNum = 1
    },
    handleReset() {
      this.resetDocumentListFiltersOnly()
      this.clearFilterState()
      this.getTableData()
    },
    // 添加
    handleAdd() {
      this.$router.push({
        path:'/knowledgeBaseManagement/addFilePage',
      })
    },
    // 分页变化
    handleCurrentChange(val) {
      this.queryForm.pageNum = val
      this.persistFilterState()
      this.getTableData()
    },
    // 状态开关变更
    handleStatusSwitchChange(row, val) {
      // val是true或false，需要转换为'enabled'或'disabled'
      const newStatus = val ? 'enabled' : 'disabled'
      // 更新row的状态，但不直接修改，而是通过API更新
      doc_status(row.id, {status: newStatus}).then(res=>{
        if(res&&res.code == 200){
          // 更新成功后，更新本地数据
          row.status = newStatus
          this.$message.success(res.msg)
        }else{
          this.$message.error(res.msg)
          // 如果更新失败，刷新表格数据以恢复正确状态
          this.getTableData()
        }
      }).catch(err => {
        this.$message.error('状态更新失败')
        console.error(err)
        // 如果更新失败，刷新表格数据以恢复正确状态
        this.getTableData()
      })
    },
    // 状态变更（保留原方法，以防其他地方调用）
    handleStatusChange(row) {
      doc_status(row.id,{status:row.status}).then(res=>{
        if(res&&res.code == 200){
          this.$message.success(res.msg)
          this.getTableData()
        }else{
          this.$message.error(res.msg)
        }
      })
    },
    handleProcess(id) {
      this.$confirm('确定重新处理吗？', '提示', {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
      }).then(() => {
        rehandle(id).then(res=>{
          if(res&&res.code == 200){
            this.$message.success(res.msg)
            this.getTableData()
          }else{
            this.$message.error(res.msg)
          }
        })
      })
    },
    // 行可选：批量删除/批量重新处理共用选择列，允许勾选任意状态；重新处理在 handler 内再按状态过滤
    canBatchSelect() {
      return true
    },
    handleSelectionChange(rows) {
      this.selectedRows = rows || []
    },
    // 批量重新处理（单次最多 batchLimit 个，超出提示分批；每个仅登记，由调度器异步接管）
    handleBatchRehandle() {
      let rows = (this.selectedRows || []).filter(r => ['enabled', 'disabled', 'failed'].includes(r.status))
      if (!rows.length) {
        this.$message.warning('请先勾选可重新处理的文档')
        return
      }
      if (rows.length > this.batchLimit) {
        this.$message.warning(`单次最多批量处理 ${this.batchLimit} 个文档，请分批执行`)
        return
      }
      this.$confirm(`确定批量重新处理选中的 ${rows.length} 个文档吗？`, '提示', {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
      }).then(() => {
        this.batchRehandleLoading = true
        let ok = 0
        let fail = 0
        const tasks = rows.map(r => rehandle(r.id).then(res => {
          if (res && res.code == 200) { ok++ } else { fail++ }
        }).catch(() => { fail++ }))
        Promise.all(tasks).finally(() => {
          this.batchRehandleLoading = false
          if (fail === 0) {
            this.$message.success(`已提交 ${ok} 个文档重新处理`)
          } else {
            this.$message.warning(`已提交 ${ok} 个，失败 ${fail} 个`)
          }
          this.getTableData()
        })
      }).catch(() => {})
    },
    // 批量删除选中文档：逐个调用单删接口，后台按各文档状态/审核规则处理（需审核的提交删除申请，其余软删除）
    handleBatchDelete() {
      const rows = this.selectedRows || []
      if (!rows.length) {
        this.$message.warning('请先勾选要删除的文档')
        return
      }
      if (rows.length > this.batchLimit) {
        this.$message.warning(`单次最多批量删除 ${this.batchLimit} 个文档，请分批执行`)
        return
      }
      const auditMode = this.needAudit && rows.some(r => r.status === 'enabled' || r.status === 'disabled')
      const confirmMsg = auditMode
        ? `确定对选中的 ${rows.length} 个文档提交删除申请吗？待审核通过后将删除。`
        : `确定删除选中的 ${rows.length} 个文档吗？`
      this.$confirm(confirmMsg, '提示', {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
      }).then(() => {
        this.batchDeleteLoading = true
        let ok = 0
        let fail = 0
        const tasks = rows.map(r => del_data(r.id).then(res => {
          if (res && res.code == 200) { ok++ } else { fail++ }
        }).catch(() => { fail++ }))
        Promise.all(tasks).finally(() => {
          this.batchDeleteLoading = false
          if (fail === 0) {
            this.$message.success(auditMode ? `已提交删除申请 ${ok} 个` : `已删除 ${ok} 个文档`)
          } else {
            this.$message.warning(auditMode ? `已提交删除申请 ${ok} 个，失败 ${fail} 个` : `已删除 ${ok} 个，失败 ${fail} 个`)
          }
          this.getTableData()
        })
      }).catch(() => {})
    },
    handleDownload(row) {
      const filePath = row && row.filePath
      if (!filePath) {
        this.$message.warning('该文档没有可下载的源文件')
        return
      }
      const base = process.env.VUE_APP_BASE_API || ''
      const url = base + (filePath.startsWith('/') ? filePath : '/' + filePath)
      const link = document.createElement('a')
      link.href = url
      link.target = '_blank'
      const ext = row.docType ? String(row.docType).toLowerCase() : ''
      const title = String(row.title || '文档').trim()
      link.download = ext && !title.toLowerCase().endsWith('.' + ext) ? `${title}.${ext}` : title
      document.body.appendChild(link)
      link.click()
      document.body.removeChild(link)
    },
    // 重命名
    handleRename(row) {
      this.renameForm = {
        id: row.id,
        title: row.title
      }
      this.renameDialogVisible = true
    },
    submitCancle(){
      this.renameDialogVisible = false
      this.renameLoading = false
      this.renameForm.title = ''
    },
    // 提交重命名
    submitRename() {
      if (!this.renameForm.title) {
        this.$message.warning('请输入名称')
        return
      }
      this.renameLoading = true
      edit_data(this.renameForm.id,{title:this.renameForm.title}).then(res=>{
        if(res&&res.code == 200){
          this.$message.success('重命名成功')
          this.renameDialogVisible = false
          this.renameLoading = false
          this.getTableData()
        }else{
          this.$message.error(res.msg)
        }
      })
    },
    handleAudit(row, result) {
      this.auditForm = { documentId: row.id, result, comment: '', score: 1 }
      this.auditDialogVisible = true
    },
    auditDialogClose() {
      this.auditForm = { documentId: null, result: '', comment: '', score: 1 }
    },
    submitAudit() {
      if (this.auditForm.result === 'reject' && !this.auditForm.comment.trim()) {
        this.$message.warning('驳回时必须填写反馈原因')
        return
      }
      if (this.auditForm.result === 'pass' && !this.isValidKnowledgeScore(this.auditForm.score)) {
        this.$message.warning('请选择知识分数（1-5分）')
        return
      }
      if (this.auditForm.comment && this.auditForm.comment.length > 200) {
        this.$message.warning('反馈原因不能超过200字')
        return
      }
      this.auditLoading = true
      const payload = {
        result: this.auditForm.result,
        comment: this.auditForm.comment || undefined
      }
      if (this.auditForm.result === 'pass') {
        payload.score = this.auditForm.score
      }
      documentAudit(this.auditForm.documentId, payload).then(res => {
        if (res && res.code === 200) {
          this.$message.success('审核成功')
          this.auditDialogVisible = false
          this.getTableData()
        } else {
          this.$message.error(res.msg || '审核失败')
        }
      }).finally(() => {
        this.auditLoading = false
      })
    },
    handleReplaceFileDialogClose() {
      this.replaceFileList = []
      this.replaceFileDocumentId = null
      this.replaceFileError = ''
      this.replaceFileStage = 'upload'
      this.$refs.replaceFileUpload && this.$refs.replaceFileUpload.clearFiles()
    },
    async onReplaceFileChange(file, fileList) {
      const allowExt = /\.(pdf|docx|xlsx|xls|pptx|jpg|jpeg|png|bmp)$/i
      if (file.raw && isOfficeTempFile(file.name)) {
        this.$message.error('检测到 Office 临时文件（~$ 开头），请勿上传')
        this.replaceFileList = []
        this.$refs.replaceFileUpload && this.$refs.replaceFileUpload.clearFiles()
        return
      }
      if (file.raw && isGifFile(file.name)) {
        this.$message.error('不支持 GIF 格式，请上传文档或可识别文字的静态图片')
        this.replaceFileList = []
        this.$refs.replaceFileUpload && this.$refs.replaceFileUpload.clearFiles()
        return
      }
      if (file.raw && !allowExt.test(file.name)) {
        this.$message.error('仅支持 pdf、docx、xls、xlsx、pptx、jpg、png 等格式')
        this.replaceFileList = []
        this.$refs.replaceFileUpload && this.$refs.replaceFileUpload.clearFiles()
        return
      }
      if (file.raw) {
        const excelCheck = validateExcelSize(file.raw)
        if (!excelCheck.ok) {
          this.$message.error(excelCheck.msg)
          this.replaceFileList = []
          this.$refs.replaceFileUpload && this.$refs.replaceFileUpload.clearFiles()
          return
        }
        // 内容级魔数校验：文件头与声明的扩展名须匹配（防改扩展名的假文件）
        const contentCheck = await validateUploadFile(file.raw)
        if (!contentCheck.ok) {
          this.$message.error(contentCheck.msg)
          this.replaceFileList = []
          this.$refs.replaceFileUpload && this.$refs.replaceFileUpload.clearFiles()
          return
        }
      }
      this.replaceFileList = fileList.slice(-1)
      // 上传完文档自动进入阶段2（解析）
      if (this.replaceFileList.length && this.replaceFileDocumentId) {
        this.$nextTick(() => this.startReplaceUpload())
      }
    },
    onReplaceFileRemove() {
      this.replaceFileList = []
    },
    clearReplaceFile() {
      this.replaceFileList = []
      this.replaceFileError = ''
      this.$refs.replaceFileUpload && this.$refs.replaceFileUpload.clearFiles()
    },
    formatFileSize(bytes) {
      if (!bytes) return ''
      if (bytes < 1024) return bytes + ' B'
      if (bytes < 1024 * 1024) return (bytes / 1024).toFixed(1) + ' KB'
      return (bytes / 1024 / 1024).toFixed(1) + ' MB'
    },
    startReplaceUpload() {
      if (!this.replaceFileDocumentId || !this.replaceFileList.length || !this.replaceFileList[0].raw) {
        this.$message.warning('请先选择文件')
        return
      }
      this.replaceFileError = ''
      this.replaceFileStage = 'parsing'
      this.doReplaceFile()
    },
    doReplaceFile() {
      if (!this.replaceFileDocumentId || !this.replaceFileList.length || !this.replaceFileList[0].raw) return
      const formData = new FormData()
      formData.append('file', this.replaceFileList[0].raw)
      this.replaceFileLoading = true
      replaceFile(this.replaceFileDocumentId, formData).then(res => {
        if (res && res.code === 200) {
          this.replaceFileStage = 'success'
        } else {
          this.replaceFileError = res.msg || '上传失败'
          this.replaceFileStage = 'failed'
        }
      }).catch((err) => {
        this.replaceFileError = err?.response?.data?.msg || err?.message || '上传失败，请重试'
        this.replaceFileStage = 'failed'
      }).finally(() => {
        this.replaceFileLoading = false
      })
    },
    confirmReplaceSuccess() {
      this.$message.success(replaceFileSuccessToast(this.needAudit))
      this.closeReplaceAndRefresh()
    },
    closeReplaceAndRefresh() {
      this.replaceFileDialogVisible = false
      this.handleReplaceFileDialogClose()
      this.getTableData()
    },
    goReplaceReupload() {
      this.replaceFileStage = 'upload'
      this.replaceFileError = ''
      this.replaceFileList = []
      this.$refs.replaceFileUpload && this.$refs.replaceFileUpload.clearFiles()
    },
    goReplaceRetry() {
      this.replaceFileStage = 'parsing'
      this.replaceFileError = ''
      this.doReplaceFile()
    },
    handleResubmit(row) {
      // TEXT 类型：进入编辑页，修改后可提交审核；非 TEXT：打开重新上传弹框
      if (row.docType === 'text') {
        this.$router.push({
          path: '/knowledgeBaseManagement/addEditPage',
          query: { type: 'edit', id: row.id, resubmit: '1' }
        })
      } else {
        this.replaceFileDocumentId = row.id
        this.replaceFileStage = 'upload'
        this.replaceFileDialogVisible = true
      }
    },
    // 编辑 / 重新提交（非 TEXT 时打开重新上传弹框）
    handleEdit(row) {
      if (row.docType === 'text') {
        this.$router.push({
          path: '/knowledgeBaseManagement/addEditPage',
          query: { type: 'edit', id: row.id }
        })
      } else {
        this.replaceFileDocumentId = row.id
        this.replaceFileStage = 'upload'
        this.replaceFileDialogVisible = true
      }
    },
    // 是否为文档创建人
    isDocumentCreator(row) {
      const currentUser = this.$store.state.user?.name || ''
      return currentUser && row.createBy && row.createBy === currentUser
    },
    // 是否有撤回权限：最后一次提交/重新提交的人（updateBy）或创建人（createBy）
    isCanWithdraw(row) {
      const currentUser = this.$store.state.user?.name || ''
      if (!currentUser) return false
      const withdrawer = row.updateBy || row.createBy
      return withdrawer === currentUser
    },
    // 撤回待审核文档（仅最后一次提交该文档的人可操作）
    handleWithdraw(row) {
      this.$confirm('确定撤回该文档吗？撤回后会记录审核流程，文档状态将变为「已撤回」，可重新提交。', '提示', {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
      }).then(() => {
        documentWithdraw(row.id).then(res => {
          if (res && res.code == 200) {
            this.$message.success('撤回成功')
            this.getTableData()
          } else {
            this.$message.error(res.msg || '撤回失败')
          }
        })
      })
    },
    // 删除文档
    handleDelete(row) {
      const isEnabledOrDisabled = row.status === 'enabled' || row.status === 'disabled'
      const msg = deleteDocConfirmMessage(isEnabledOrDisabled, this.needAudit)
      this.$confirm(msg, '提示', {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
      }).then(() => {
        del_data(row.id).then(res => {
          if (res && res.code == 200) {
            this.$message.success(deleteDocSuccessMessage(isEnabledOrDisabled, this.needAudit))
            this.getTableData()
          } else {
            this.$message.error(res.msg)
          }
        })
      })
    },
    // 获取部门树
    getDeptTree() {
      dept().then(res => {
        this.deptOptions = (res && res.data) || []
      }).catch(() => {
        this.deptOptions = []
      })
    },
    getShareDeptTree() {
      return shareDeptTree().then(res => {
        this.shareDeptOptions = (res && res.data) || []
        this.$nextTick(() => this.syncShareDeptTreeChecked())
        return this.shareDeptOptions
      }).catch(() => {
        this.shareDeptOptions = []
        return []
      })
    },
    /** 父子勾选互不联动：仅同步当前已选 id 到树 */
    syncShareDeptTreeChecked() {
      const tree = this.$refs.shareDeptTree
      if (!tree || typeof tree.setCheckedKeys !== 'function') return
      if (!this.shareDialogVisible || this.shareForm.scopeMode !== 'selected') {
        tree.setCheckedKeys([])
        return
      }
      const keys = (this.shareForm.deptIds || []).map(id => {
        // el-tree node-key 与数据 id 类型保持一致（后端多为数字）
        const n = Number(id)
        return Number.isNaN(n) ? id : n
      })
      tree.setCheckedKeys(keys)
    },
    onShareDeptTreeCheck() {
      const tree = this.$refs.shareDeptTree
      if (!tree || typeof tree.getCheckedKeys !== 'function') return
      const blocked = this.shareForm.ownerDeptId != null ? Number(this.shareForm.ownerDeptId) : null
      // 联动模式下 getCheckedKeys 含父级及其已勾选的全部下级，需全部入库（权限按部门 ID 精确匹配）
      const checkedKeys = tree.getCheckedKeys() || []
      this.shareForm.deptIds = checkedKeys
        .map(id => Number(id))
        .filter(id => !Number.isNaN(id) && (blocked == null || id !== blocked))
    },
    // 一级节点新增子知识库
    handleAddChild(data) {
      this.dialogType = 'add'
      this.dialogTitle = '新增知识库'
      this.parentNode = data
      
      this.knowledgeForm = {
        name: '',
        deptId: data.deptId || null,
        description: '',
        parentId: data.id
      }
      this.dialogVisible = true
    },
    // 树形操作命令
    handleTreeCommand(command, data) {
      if (command === 'share') {
        this.openShareDialog(data)
        return
      }
      if (command === 'edit') {
        this.dialogType = 'edit'
        this.dialogTitle = '编辑知识库'
        // 获取父节点的部门ID
        let deptId = null
        this.treeData.forEach(parent => {
          if (parent.children && parent.children.find(c => c.id === data.id)) {
            deptId = parent.deptId || null
          }
        })
        this.knowledgeForm = {
          id: data.id,
          name: data.name,
          deptId: deptId,
          description: data.description,
          parentId: data.parentId
        }
        this.dialogVisible = true
      } else if (command === 'delete') {
        this.$confirm('确定删除吗？', '提示', {
          confirmButtonText: '确定',
          cancelButtonText: '取消',
          type: 'warning'
        }).then(() => {
          del_knowledge(data.id).then(res => { 
            if(res&&res.code == 200){
              this.$message.success(res.msg)
              // 若删除的是当前选中的节点，清空选中状态（添加按钮等会随之更新，无需手动刷新）
              if (this.currentNode && this.currentNode.id === data.id) {
                this.currentNode = null
                this.queryForm.knowledgeId = ''
                this.tableData = []
                this.total = 0
                this.$refs.tree && this.$refs.tree.setCurrentKey(null)
              }
              this.initData()
            }else{
              this.$message.error(res.msg)
            }
          })
        })
      }
    },
    openShareDialog(data) {
      const ownerDeptId = this.resolveKnowledgeOwnerDeptId(data)
      this.shareForm = {
        knowledgeId: data.id,
        ownerDeptId,
        alreadyShared: data.shared === 1,
        scopeMode: 'all',
        deptIds: []
      }
      this.shareDialogVisible = true
      // 每次打开都拉全量部门树，避免沿用「本部门及下级」旧缓存
      this.getShareDeptTree()
      get_knowledge_share_depts(data.id).then(res => {
        if (res && res.code === 200) {
          const payload = res.data || {}
          const rawIds = Array.isArray(payload) ? payload : (payload.deptIds || [])
          const ids = rawIds
            .map(id => Number(id))
            .filter(id => !Number.isNaN(id) && (ownerDeptId == null || id !== Number(ownerDeptId)))
          if (ids.length > 0) {
            this.shareForm.scopeMode = 'selected'
            this.shareForm.deptIds = ids
          } else {
            this.shareForm.scopeMode = 'all'
            this.shareForm.deptIds = []
          }
        }
      }).catch(() => {})
    },
    /** 二级目录归属部门：节点自身或父级（与编辑逻辑一致） */
    resolveKnowledgeOwnerDeptId(data) {
      if (!data) return null
      if (data.deptId != null && data.deptId !== '') {
        return Number(data.deptId)
      }
      let deptId = null
      if (Array.isArray(this.treeData)) {
        this.treeData.forEach(parent => {
          if (parent && parent.children && parent.children.find(c => c.id === data.id)) {
            deptId = parent.deptId != null ? Number(parent.deptId) : null
          }
        })
      }
      return deptId
    },
    shareDialogClose() {
      this.shareForm = { knowledgeId: null, ownerDeptId: null, alreadyShared: false, scopeMode: 'all', deptIds: [] }
      this.shareSubmitting = false
      this.$nextTick(() => {
        const tree = this.$refs.shareDeptTree
        if (tree && typeof tree.setCheckedKeys === 'function') tree.setCheckedKeys([])
      })
    },
    submitUnshare() {
      const knowledgeId = this.shareForm.knowledgeId
      if (!knowledgeId) {
        this.$message.warning('知识库无效')
        return
      }
      this.$confirm('确定取消该知识库的共享吗？', '取消共享', {
        type: 'warning'
      }).then(() => {
        this.shareSubmitting = true
        toggle_knowledge_share(knowledgeId, false, []).then(res => {
          if (res && res.code === 200) {
            this.$message.success('已取消共享')
            this.shareDialogVisible = false
            this.initData()
          } else {
            this.$message.error((res && res.msg) || '操作失败')
          }
        }).catch(() => {
          this.$message.error('操作失败')
        }).finally(() => {
          this.shareSubmitting = false
        })
      }).catch(() => {})
    },
    submitShare() {
      const knowledgeId = this.shareForm.knowledgeId
      if (!knowledgeId) {
        this.$message.warning('知识库无效')
        return
      }
      let deptIds = []
      if (this.shareForm.scopeMode === 'selected') {
        const ownId = this.shareForm.ownerDeptId != null ? Number(this.shareForm.ownerDeptId) : null
        deptIds = (this.shareForm.deptIds || [])
          .map(id => Number(id))
          .filter(id => !Number.isNaN(id) && (ownId == null || id !== ownId))
        if (!deptIds.length) {
          this.$message.warning('请选择本部门以外的共享部门')
          return
        }
      }
      this.shareSubmitting = true
      toggle_knowledge_share(knowledgeId, true, deptIds).then(res => {
        if (res && res.code === 200) {
          this.$message.success(this.shareForm.scopeMode === 'all' ? '已共享给全部其他部门' : '已按指定部门共享')
          this.shareDialogVisible = false
          this.initData()
        } else {
          this.$message.error((res && res.msg) || '共享失败')
        }
      }).catch(err => {
        const msg = (err && (err.msg || err.message)) || '共享失败'
        this.$message.error(msg)
      }).finally(() => {
        this.shareSubmitting = false
      })
    },
    // 关闭弹框
    handleDialogClose() {
      this.dialogVisible = false
      this.$refs.knowledgeForm && this.$refs.knowledgeForm.clearValidate()
      this.knowledgeForm = {
        name: '',
        deptId: null,
        description: '',
        parentId: null
      }
    },
    // 提交知识库表单
    submitKnowledgeForm() {
      this.$refs.knowledgeForm.validate(valid => {
        if (valid) {
          this.submitLoading = true
          if(this.dialogType == 'add'){
            add_knowledge(this.knowledgeForm).then(res => {
              if (res && res.code === 200) {
                this.$message.success(res.msg)
                this.handleDialogClose()
                this.dialogVisible = false
                this.submitLoading = false
                this.initData()
              } else {
                this.$message.error(res.msg)
                this.submitLoading = false
              }
            }).catch(() => {
              this.submitLoading = false
            })
          }else{
            edit_knowledge(this.knowledgeForm.id,this.knowledgeForm).then(res => {
              if (res && res.code === 200) {
                this.$message.success(res.msg)
                this.handleDialogClose()
                this.dialogVisible = false
                this.submitLoading = false
                this.initData()
              } else {
                this.$message.error(res.msg)
                this.submitLoading = false
              }
            }).catch(() => {
              this.submitLoading = false
            })
          }
        }
      })
    },
    getStatusText(status) {
      switch (status) {
        case 'enabled':
          return '可用'
        case 'disabled':
          return '已禁用'
        case 'pending':
          return '待审核'
        case 'rejected':
          return '已驳回'
        case 'processing':
          return '正在处理'
        case 'failed':
          return '处理失败'
        case 'withdrawn':
          return '已撤回'
        default:
          return status
      }
    },
    getStatusClass(status) {
      switch (status) {
        case 'enabled':
          return 'status-enabled'
        case 'disabled':
          return 'status-disabled'
        case 'pending':
          return 'status-pending'
        case 'rejected':
          return 'status-rejected'
        case 'processing':
          return 'status-processing'
        case 'failed':
          return 'status-failed'
        case 'withdrawn':
          return 'status-withdrawn'
        default:
          return 'status-default'
      }
    },
    // 失败文档的自动重试状态提示：自动重试中 / 重试超限 / 不可自动重试
    getRetryHint(row) {
      if (!row || row.status !== 'failed') return ''
      const count = row.processRetryCount || 0
      const retryable = row.retryable
      // 瞬时类失败退避中：将自动重试
      if (retryable && count > 0 && count < this.retryMax) {
        const hhmm = this.formatHHmm(row.nextRetryAt)
        return `自动重试中（第 ${count}/${this.retryMax}，下次 ${hhmm}）`
      }
      // 重试超限 / 确定类失败：终态，仅可手动重新处理
      if (count >= this.retryMax || retryable === 0) {
        return count >= this.retryMax ? '重试超限，请手动重试' : '不可自动重试，请手动处理'
      }
      return ''
    },
    formatHHmm(t) {
      if (!t) return '--'
      const d = new Date(t)
      const p = n => String(n).padStart(2, '0')
      return `${p(d.getHours())}:${p(d.getMinutes())}`
    },
    getAuditTooltip(row) {
      if (row.myPendingAuditOperation === 'edit') return '有审核记录(编辑)'
      if (row.myPendingAuditOperation === 'delete') return '有审核记录(删除)'
      if (row.hasPendingAudit) return '待审核'
      return ''
    },
    handleDownloadFile() {
      if (!this.currentPreviewFile) {
        this.$message.warning('当前没有可下载的文件')
        return
      }
      
      // 从 docDetail 接口返回的数据中获取原始文件路径
      docDetail(this.currentPreviewFile.id).then(res => {
        if(res && res.code == 200){
          const data = res.data || {}
          const originalFilePath = data.originalFilePath || data.filePath || data.fileName
          
          if (!originalFilePath) {
            this.$message.error('文件路径不存在')
            return
          }
          
          // 构建完整的下载 URL
          let downloadUrl = ''
          if (originalFilePath.startsWith('/')) {
            downloadUrl = process.env.VUE_APP_BASE_API + originalFilePath
          } else if (!originalFilePath.startsWith('http')) {
            downloadUrl = process.env.VUE_APP_BASE_API + '/' + originalFilePath
          } else {
            downloadUrl = originalFilePath
          }
          
          // 创建临时链接并触发下载
          const link = document.createElement('a')
          link.href = downloadUrl
          link.download = this.currentPreviewFile.title // 设置下载文件名
          link.style.display = 'none'
          document.body.appendChild(link)
          link.click()
          document.body.removeChild(link)
        } else {
          this.$message.error(res.msg)
        }
      }).catch(err => {
        this.$message.error('获取文件信息失败')
        console.error(err)
      })
    }
  }
}
</script>

<style lang="scss" scoped>
.container {
  height: calc(100vh - 90px);
  margin: 20px;
  display: flex;
  background: #f5f7fa;
  overflow: hidden;
}

.left-panel {
  width: 300px;
  background: #fff;
  border-radius: 4px;
  transition: width 0.3s ease;
  overflow: hidden;
  flex-shrink: 0;

  .left-content {
    width: 300px;
    height: 100%;
    display: flex;
    flex-direction: column;
  }

  .panel-header {
    padding: 20px 20px 0 20px;
    .title {
      font-size: 16px;
      font-weight: 600;
      color: #303133;
    }
  }

  .search-box {
    padding: 12px 16px;
  }

  .tree-container {
    flex: 1;
    overflow-x: hidden;
    overflow-y: auto;
    padding: 0 8px;

    ::v-deep .el-tree {
      width: 100%;
    }

    ::v-deep .el-tree-node {
      width: 100%;
    }

    ::v-deep .el-tree-node__content {
      min-width: 0;
      width: 100%;
    }

    ::v-deep .el-tree-node__content > .el-tree-node__expand-icon {
      flex-shrink: 0;
    }

    .custom-tree-node {
      flex: 1;
      min-width: 0;
      display: flex;
      align-items: center;
      justify-content: space-between;
      font-size: 14px;
      padding-right: 8px;
      overflow: hidden;

      .node-content {
        flex: 1;
        min-width: 0;
        width: 0;
        display: flex;
        align-items: center;
        overflow: hidden;

        .node-icon {
          margin-right: 6px;
          flex-shrink: 0;
          width: 16px;
          height: 16px;
        }

        .node-icon-shared {
          position: relative;
          flex-shrink: 0;
          width: 16px;
          height: 16px;
          margin-right: 6px;

          &__folder {
            display: block;
            width: 16px;
            height: 16px;
            filter: invert(46%) sepia(78%) saturate(1406%) hue-rotate(186deg) brightness(96%) contrast(98%);
          }

          &__mark {
            position: absolute;
            right: -3px;
            bottom: -2px;
            width: 10px;
            height: 10px;
            border-radius: 50%;
            background: linear-gradient(145deg, #4dabf7 0%, #1971c2 100%);
            color: #fff;
            font-size: 7px;
            line-height: 10px;
            text-align: center;
            border: 1px solid #fff;
            box-shadow: 0 1px 3px rgba(25, 113, 194, 0.4);
            pointer-events: none;
          }
        }

        .node-label {
          flex: 1;
          min-width: 0;
          display: flex;
          align-items: center;
          overflow: hidden;
          color: #606266;

          .node-name {
            flex: 1;
            min-width: 0;
            overflow: hidden;
            text-overflow: ellipsis;
            white-space: nowrap;
          }
        }
      }

      .node-actions {
        display: flex;
        align-items: center;
        flex-shrink: 0;
        margin-left: 8px;

        .add-btn {
          color: #909399;
          cursor: pointer;
          font-size: 16px;
          padding: 4px;

          &:hover {
            color: #409eff;
          }
        }

        .more-btn {
          display: flex;
          align-items: center;
          justify-content: center;
          color: #909399;
          cursor: pointer;
          font-size: 14px;
          padding: 4px;
          outline: none;

          &:hover {
            color: #409eff;
          }
        }
      }
    }
  }
}

.right-panel {
  flex: 1;
  background: #fff;
  border-radius: 4px;
  margin-left: 3px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  padding: 0 20px 20px;

  .panel-header {
    padding: 16px 0;
    border-bottom: 1px solid #ebeef5;
    display: flex;
    justify-content: space-between;
    align-items: center;

    .header-left {
      display: flex;
      align-items: center;
      flex: 1;
      min-width: 0;
      .collapse-btn {
        font-size: 20px;
        color: #909399;
        cursor: pointer;
        margin-right: 12px;
        transition: color 0.3s;

        &:hover {
          color: #409eff;
        }
      }

      .title {
        font-size: 16px;
        font-weight: 600;
        color: #303133;
      }
    }
  }

  .doc-queue-status {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    flex-shrink: 0;
    margin-left: 12px;
  }

  .dqs-chip {
    display: inline-flex;
    align-items: center;
    gap: 4px;
    height: 26px;
    padding: 0 8px;
    border-radius: 6px;
    font-size: 12px;
    line-height: 1;
    border: 1px solid transparent;
    white-space: nowrap;

    &__icon {
      font-size: 12px;
    }

    &__label {
      color: #909399;
    }

    &__num {
      font-weight: 600;
      font-variant-numeric: tabular-nums;
    }

    &--processing {
      background: #fff8eb;
      border-color: #faecd8;
      .dqs-chip__icon,
      .dqs-chip__num {
        color: #d48806;
      }
    }

    &--queued {
      background: #f4f6f8;
      border-color: #e4e7ed;
      .dqs-chip__num {
        color: #606266;
      }
    }

    &--concurrency {
      background: #fff;
      border-color: #ebeef5;
      .dqs-chip__num {
        color: #909399;
      }
    }
  }

  .dqs-refresh-btn {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    width: 26px;
    height: 26px;
    padding: 0;
    border: 1px solid #e4e7ed;
    border-radius: 6px;
    background: #fff;
    color: #909399;
    cursor: pointer;
    transition: color 0.2s, border-color 0.2s, background 0.2s;

    i {
      font-size: 13px;
      transition: transform 0.2s;
    }

    &:hover {
      color: #409eff;
      border-color: #c6e2ff;
      background: #ecf5ff;

      i {
        transform: rotate(90deg);
      }
    }
  }

  .description-bar {
    display: flex;
    align-items: center;
    gap: 12px;
    padding: 6px 0 0 0;
    min-width: 0;
  }

  .description {
    flex: 1 1 auto;
    max-width: 100%;
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
    color: #909399;
    font-size: 14px;
    line-height: 1.6;
  }

  .filter-bar {
    padding: 12px 0;

    .filter-form {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 0;

      .el-form-item {
        margin-bottom: 0;
        margin-right: 16px;
        flex-shrink: 0;
      }

      .add-btn-item {
        margin-left: auto;
        margin-right: 0;
      }

      .btn-batch-rehandle {
        color: #b86e00;
        background: #fff8eb;
        border-color: #f0c78a;
        font-weight: 500;
        padding: 9px 14px;
        border-radius: 4px;
        transition: color 0.2s, background 0.2s, border-color 0.2s;

        &:hover,
        &:focus {
          color: #fff;
          background: #e89a1c;
          border-color: #e89a1c;
        }

        &:active {
          color: #fff;
          background: #d48806;
          border-color: #d48806;
        }

        &.is-disabled,
        &.is-disabled:hover,
        &.is-disabled:focus {
          color: #a8abb2;
          background: #f4f5f7;
          border-color: #e4e7ed;
        }
      }

      .btn-batch-delete {
        color: #d4380d;
        background: #fff2e8;
        border-color: #ffbb96;
        font-weight: 500;
        padding: 9px 14px;
        border-radius: 4px;
        transition: color 0.2s, background 0.2s, border-color 0.2s;

        &:hover,
        &:focus {
          color: #fff;
          background: #e84a1c;
          border-color: #e84a1c;
        }

        &:active {
          color: #fff;
          background: #d4380d;
          border-color: #d4380d;
        }

        &.is-disabled,
        &.is-disabled:hover,
        &.is-disabled:focus {
          color: #a8abb2;
          background: #f4f5f7;
          border-color: #e4e7ed;
        }
      }
    }
  }

  @media (max-width: 1366px) {
    .filter-bar .filter-form {
      .el-form-item {
        margin-right: 12px;
      }

      .add-btn-item {
        margin-left: 0;
        width: 100%;
        text-align: right;
      }
    }

    .panel-header .header-left .title {
      font-size: 15px;
    }
  }

  @media (max-width: 992px) {
    .container {
      margin: 12px;
    }

    .right-panel .panel-header {
      flex-wrap: wrap;
      gap: 8px;
    }

    .doc-queue-status {
      margin-left: 0;
      flex-wrap: wrap;
    }
  }

  .table-container {
    flex: 1;
    overflow: auto;
    scrollbar-width: none;
    -ms-overflow-style: none;

    // 失败文档「定位」高亮行
    ::v-deep .el-table__body tr.row-located > td.el-table__cell {
      background: #fff7e6 !important;
    }

    &::-webkit-scrollbar {
      display: none;
      width: 0;
      height: 0;
    }

    .name-cell {
      display: flex;
      align-items: center;

      .name-cell__status-slot {
        flex-shrink: 0;
        width: 20px;
        margin-right: 6px;
        display: inline-flex;
        align-items: center;
        justify-content: center;
      }

      .audit-indicator-icon {
        color: #e6a23c;
        font-size: 14px;
        cursor: default;
      }

      .available-indicator-icon {
        color: #67c23a;
        font-size: 14px;
        cursor: default;
      }

      .status-indicator {
        font-size: 12px;
        cursor: default;
        color: #909399;
      }

      img {
        margin-right: 8px;
        width: 20px;
        height: 20px;
      }
    }

.status-enabled {
  color: #67c23a;
  
  &::before {
    content: '●';
    margin-right: 4px;
    color: #67c23a;
  }
}

.status-disabled {
  color: #909399;
  
  &::before {
    content: '●';
    margin-right: 4px;
    color: #909399;
  }
}

.status-processing {
  color: #e6a23c;
  
  &::before {
    content: '●';
    margin-right: 4px;
    color: #e6a23c;
  }
}

.status-pending {
  color: #e6a23c;
  
  &::before {
    content: '●';
    margin-right: 4px;
    color: #e6a23c;
  }
}

.status-withdrawn {
  color: #909399;
  
  &::before {
    content: '●';
    margin-right: 4px;
    color: #909399;
  }
}

.status-rejected {
  color: #f56c6c;
  
  &::before {
    content: '●';
    margin-right: 4px;
    color: #f56c6c;
  }
}

.status-failed {
  color: #f56c6c;
  
  &::before {
    content: '●';
    margin-right: 4px;
    color: #f56c6c;
  }
}

    .operation-disabled {
      color: #c0c4cc;
      font-size: 14px;
    }

    .delete-btn {
      color: #f56c6c;

      &:hover {
        color: #f78989;
      }
    }
  }

  .pagination {
    padding-top: 16px;
    text-align: right;
  }
}

// 预览面板样式
.preview-panel {
  .preview-header {
    padding: 16px 0;
    display: flex;
    align-items: center;

    .header-left {
      display: flex;
      align-items: center;
    }

    .back-btn {
      color: #606266;
      cursor: pointer;
      font-size: 14px;
      display: flex;
      align-items: center;
      margin-right: 20px;

      i {
        margin-right: 4px;
      }

      &:hover {
        color: #409eff;
      }
    }

    .file-name {
      display: flex;
      align-items: center;
      font-size: 14px;
      color: #303133;
      cursor: pointer;
      max-width: 55%;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;

      .file-icon {
        width: 20px;
        height: 20px;
        margin-right: 8px;
        flex-shrink: 0;
      }

      &:hover {
        color: #409eff;
      }
    }
  }

  .preview-content {
    flex: 1;
    min-height: 0;
    overflow: hidden;
    display: flex;
    flex-direction: column;
    align-items: stretch;
    justify-content: flex-start;
    background: #fff;
    position: relative;

    .excel-preview-wrap {
      flex: 1 1 0%;
      min-height: 0;
      display: flex;
      flex-direction: column;
      padding: 12px;
      box-sizing: border-box;
      width: 100%;
    }

    .excel-preview-truncated {
      margin: 0 0 8px;
      font-size: 12px;
      color: #64748b;
      flex-shrink: 0;
    }

    .excel-preview-tabs {
      flex: 1 1 0%;
      min-height: 0;
      display: flex;
      flex-direction: column;
      width: 100%;

      ::v-deep .el-tabs__header {
        flex-shrink: 0;
      }

      ::v-deep .el-tabs__content {
        flex: 1 1 0%;
        min-height: 0;
        padding: 8px 0 0;
        overflow: hidden;
      }

      ::v-deep .el-tab-pane {
        height: 100%;
      }
    }

    .excel-preview-table {
      width: 100%;
    }

    .preview-iframe {
      width: 100%;
      flex: 1 1 auto;
      min-height: 600px;
      background: #fff;
      border: 1px solid #e4e7ed;
      border-radius: 4px;
    }

    .office-preview-wrap {
      flex: 1 1 0%;
      min-height: 0;
      width: 100%;
      padding: 12px;
      box-sizing: border-box;
      overflow: auto;
      background: #f5f7fa;
      display: flex;
      justify-content: center;

      .office-preview-src {
        width: 100%;
        min-width: 0; // 允许 flex 项收缩到容器宽度，配合下方图片自适应
      }
      // vue-office 内嵌图片结构为 span>div(inline-block)>img，div 宽度随图片本身（shrink-to-fit），
      // 仅给 img 设 max-width:100% 无效（max-width 解析到图片自身宽度），需把包图 span 改为可收缩的 inline-block，
      // 并对 span 及其所有后代逐层收紧 max-width:100%，图片才会等比缩到容器宽，避免窄屏被裁一部分。
      ::v-deep span:has(img) {
        display: inline-block !important;
      }
      ::v-deep span:has(img),
      ::v-deep span:has(img) * {
        max-width: 100% !important;
      }
      ::v-deep img {
        max-width: 100% !important;
        height: auto !important;
      }
      // 兜底：vue-office 给 section.docx 设了 overflow:hidden，个别图片结构若仍无法收缩会被裁掉且不能滚动；
      // 放开横向滚动，保证至少能左右滑动看全图。
      ::v-deep section.docx {
        overflow-x: auto !important;
      }
    }

    .image-preview-wrap {
      flex: 1;
      display: flex;
      align-items: flex-start;
      justify-content: center;
      overflow: auto;
      scrollbar-width: none;
      -ms-overflow-style: none;

      &::-webkit-scrollbar {
        display: none;
        width: 0;
        height: 0;
      }
      padding: 16px;
      background: #f5f7fa;
      border: 1px solid #e4e7ed;
      border-radius: 4px;
      min-height: 600px;
    }

    .image-preview-img {
      max-width: 100%;
      height: auto;
      box-shadow: 0 2px 12px rgba(0, 0, 0, 0.08);
      background: #fff;
    }
    
    .html-preview {
      width: 100%;
      height: 100%;
      background: #fff;
      border: 1px solid #e4e7ed;
      border-radius: 4px;
      padding: 40px 60px;
      overflow-y: auto;
      
      .html-page {
        line-height: 1.8;
        color: #303133;
        font-size: 14px;
        min-height: 100%;
        
        ::v-deep p {
          margin: 12px 0;
          text-align: justify;
          text-indent: 2em;
        }
        
        ::v-deep h1, ::v-deep h2, ::v-deep h3, ::v-deep h4, ::v-deep h5, ::v-deep h6 {
          margin: 20px 0 12px;
          font-weight: 600;
        }
        
        ::v-deep img {
          max-width: 100%;
          height: auto;
        }
        
        ::v-deep table {
          width: 100%;
          border-collapse: collapse;
          margin: 16px 0;
        }
        
        ::v-deep table td, ::v-deep table th {
          border: 1px solid #e4e7ed;
          padding: 8px;
        }
      }
    }
    
    .preview-loading {
      width: 100%;
      height: 100%;
      display: flex;
      flex-direction: column;
      justify-content: center;
      align-items: center;
      color: #909399;
      
      i {
        font-size: 32px;
        margin-bottom: 16px;
      }
    }

    .preview-fallback {
      padding: 24px;
      max-width: 560px;
      margin: 40px auto;
    }
    .preview-fallback-tip {
      margin: 16px 0;
      color: #606266;
      font-size: 14px;
      line-height: 1.6;
    }
    .preview-fallback-muted {
      color: #909399;
      font-size: 15px;
      margin: 0 0 8px 0;
    }
  }

}

.status-cell-wrap {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
}

.status-retry-hint {
  font-size: 11px;
  line-height: 1.2;
  color: #e6a23c; /* 橙色：提示自动重试/手动处理 */
  white-space: nowrap;
}

.name-cell--disabled {
  opacity: 0.55;
  cursor: not-allowed;
}
.name-cell--disabled .title-text {
  color: #909399;
}

// 左侧知识库树样式（勿作用于共享部门树，否则会压平多级缩进）
.tree-container ::v-deep .el-tree {
  .el-tree-node {
    position: relative;
  }

  .el-tree-node__content {
    height: 40px;
    border-radius: 4px;
    position: relative;

    &:hover {
      background-color: #f5f7fa;
    }
  }

  // 二级节点样式（知识库仅两级）
  .el-tree-node__children {
    .el-tree-node__content {
      padding-left: 18px !important;
    }
  }
}
.el-tag{
  border: none;
}
// 表格样式
::v-deep .el-table {
  th {
    background-color: #fafafa;
    color: #606266;
    font-weight: 600;
  }
}
.name-cell {
  display: flex;
  align-items: center;
  width: 100%;

  .name-cell__status-slot {
    flex-shrink: 0;
    width: 20px;
    margin-right: 6px;
    display: inline-flex;
    align-items: center;
    justify-content: center;
  }

  .available-indicator-icon {
    color: #67c23a;
    font-size: 14px;
    cursor: default;
  }
  
  img {
    margin-right: 8px;
    width: 20px;
    height: 20px;
    flex-shrink: 0;
  }

  .title-text {
    flex: 1;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
    cursor: pointer;
    transition: color 0.15s;

    &:hover {
      color: #409eff;
    }
  }
}

// 重新上传弹框 - 阶段式
.replace-file-dialog ::v-deep .el-dialog__body {
  padding: 20px 24px;
  min-height: 160px;
}
.replace-dialog-body { min-height: 140px; }

.replace-stage-wrapper {
  display: flex;
  align-items: flex-start;
  justify-content: center;
  margin-bottom: 20px;
}
.replace-stage-item {
  display: flex;
  flex-direction: column;
  align-items: center;
  flex-shrink: 0;
}
.stage-dot {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  background: #e4e7ed;
  color: #909399;
  font-size: 13px;
  font-weight: 600;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: all 0.2s;
  &.active { background: #409eff; color: #fff; }
  &.done { background: #67c23a; color: #fff; }
  &.fail { background: #f56c6c; color: #fff; }
}
.stage-label {
  font-size: 12px;
  color: #909399;
  margin-top: 8px;
}
.stage-line {
  width: 48px;
  height: 3px;
  margin: 13px 4px 0;
  flex-shrink: 0;
  background: #e4e7ed;
  transition: background 0.2s;
  &.done { background: #67c23a; }
}

.replace-phase-upload {
  .replace-upload-inline ::v-deep .el-upload {
    width: 100%;
    display: block;
  }
  .drop-zone {
    border: 2px dashed #dcdfe6;
    border-radius: 8px;
    padding: 28px 24px;
    background: #fafafa;
    transition: all 0.2s;
  }
  .replace-upload-inline:hover .drop-zone {
    border-color: #409eff;
    background: #ecf5ff;
  }
  .drop-zone {
    cursor: pointer;
    text-align: center;
    .drop-icon {
      font-size: 40px;
      color: #c0c4cc;
      display: block;
      margin-bottom: 12px;
    }
    .drop-text {
      font-size: 14px;
      color: #606266;
      margin: 0 0 4px;
    }
    .drop-hint {
      font-size: 12px;
      color: #909399;
      margin: 0;
    }
  }
  .selected-file-card {
    display: flex;
    align-items: center;
    margin-top: 16px;
    padding: 12px 16px;
    background: #f5f7fa;
    border-radius: 8px;
    border: 1px solid #e4e7ed;
    .file-icon {
      font-size: 28px;
      color: #409eff;
      margin-right: 12px;
    }
    .file-info {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
      gap: 2px;
    }
    .file-name {
      font-size: 14px;
      color: #303133;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    .file-size {
      font-size: 12px;
      color: #909399;
    }
    .file-remove {
      font-size: 18px;
      color: #909399;
      cursor: pointer;
      padding: 4px;
      &:hover { color: #f56c6c; }
    }
  }
}
.replace-phase-parsing {
  padding: 8px 0;
  .processing-file {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 12px 16px;
    background: #ecf5ff;
    border-radius: 8px;
    margin-bottom: 20px;
    font-size: 14px;
    color: #409eff;
    i { font-size: 20px; }
  }
  .parsing-status {
    display: flex;
    align-items: center;
    gap: 10px;
    margin: 16px 0 8px;
    font-size: 14px;
    color: #409eff;
    i { font-size: 20px; }
  }
  .processing-hint {
    font-size: 12px;
    color: #909399;
    margin: 0;
  }
}
.replace-parsing-tip {
  font-size: 13px;
  color: #909399;
}
.replace-phase-success,
.replace-phase-failed {
  padding: 20px 0;
  .result-box {
    text-align: center;
    padding: 24px;
    border-radius: 8px;
    i {
      font-size: 48px;
      display: block;
      margin-bottom: 12px;
    }
    .result-title { font-size: 16px; margin: 0 0 8px; }
    .result-hint, .result-msg { font-size: 13px; margin: 0; }
    &.success {
      background: #f0f9eb;
      i { color: #67c23a; }
      .result-title { color: #303133; }
      .result-hint { color: #909399; }
    }
    &.fail {
      background: #fef0f0;
      i { color: #f56c6c; }
      .result-title { color: #303133; }
      .result-msg { color: #f56c6c; }
    }
  }
}

::v-deep .share-scope-dialog .el-dialog__body {
  height: 62vh;
  min-height: 520px;
  max-height: 760px;
  padding: 16px 20px;
  box-sizing: border-box;
  overflow-y: auto;
  scrollbar-width: none;
  -ms-overflow-style: none;
  &::-webkit-scrollbar {
    display: none;
    width: 0;
    height: 0;
  }
}
.share-dialog-body {
  height: 100%;
}
::v-deep .share-dialog-body .el-form-item.is-invisible {
  visibility: hidden;
  pointer-events: none;
}
.share-dept-tree-wrap {
  width: 100%;
  height: 420px;
  max-height: 420px;
  overflow: auto;
  border: 1px solid #dcdfe6;
  border-radius: 4px;
  padding: 8px 10px;
  box-sizing: border-box;
  background: #fff;
  &.is-disabled {
    opacity: 0.55;
    pointer-events: none;
    background: #f5f7fa;
  }
}
::v-deep .share-dept-tree {
  background: transparent;
  .el-tree-node__content {
    height: 30px;
  }
  .el-tree-node.is-disabled > .el-tree-node__content {
    color: #c0c4cc;
    cursor: not-allowed;
  }
}
.share-dept-tip {
  margin-top: 6px;
  font-size: 12px;
  line-height: 1.4;
  color: #909399;
}

.audit-score-radio-group {
  display: flex !important;
  width: 100%;
  flex-wrap: nowrap;
  vertical-align: top;

  ::v-deep .el-radio-button {
    flex: 1 1 0;
    min-width: 0;
    display: block;
    float: none;
  }
  ::v-deep .el-radio-button__inner {
    display: block;
    width: 100%;
    padding: 8px 0;
    text-align: center;
    white-space: nowrap;
    box-sizing: border-box;
  }
}
</style>
