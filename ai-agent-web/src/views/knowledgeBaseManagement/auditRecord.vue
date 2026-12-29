<template>
  <div class="app-container audit-record-page">
    <el-form :model="queryParams" ref="queryForm" size="small" :inline="true" v-show="showSearch" label-width="68px">
      <el-form-item label="文档名称" prop="documentTitle">
        <el-input
          v-model="queryParams.documentTitle"
          placeholder="请输入"
          clearable
          style="width: 240px"
          @keyup.enter.native="handleQuery"
        />
      </el-form-item>
      <el-form-item label="申请人" prop="applicant">
        <el-input v-model="queryParams.applicant" placeholder="请输入申请人" clearable style="width: 240px" />
      </el-form-item>
      <el-form-item label="审核人" prop="auditor">
        <el-input v-model="queryParams.auditor" placeholder="请输入审核人" clearable style="width: 240px" />
      </el-form-item>
      <el-form-item label="时间范围">
        <el-date-picker
          v-model="dateRange"
          type="daterange"
          range-separator="-"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          value-format="yyyy-MM-dd"
          style="width: 240px"
        />
      </el-form-item>
      <el-form-item class="search-actions">
        <span>
          <el-button type="primary" icon="el-icon-search" size="mini" @click="handleQuery">搜索</el-button>
          <el-button icon="el-icon-refresh" size="mini" @click="resetQuery">重置</el-button>
        </span>
        <right-toolbar :showSearch.sync="showSearch" @queryTable="getList"></right-toolbar>
      </el-form-item>
    </el-form>

    <div class="tabs-wrapper">
      <div class="audit-result-tabs" role="tablist">
        <button
          v-for="tab in resultTabs"
          :key="tab.name"
          type="button"
          role="tab"
          class="audit-result-tab"
          :class="[
            'audit-result-tab--' + tab.name,
            { 'is-active': activeResultTab === tab.name }
          ]"
          :aria-selected="activeResultTab === tab.name"
          @click="selectResultTab(tab.name)"
        >
          <i :class="tab.icon" class="audit-result-tab__icon"></i>
          <span class="audit-result-tab__label">{{ tab.label }}</span>
        </button>
      </div>
    </div>

    <div v-if="activeResultTab === 'pending' && isDeptLeader" class="batch-audit-bar">
      <el-button type="success" size="small" :loading="batchAuditLoading" :disabled="!multipleSelection.length || batchAuditLoading" @click="handleBatchPass">批量通过</el-button>
      <el-button type="danger" size="small" plain :loading="batchAuditLoading" :disabled="!multipleSelection.length || batchAuditLoading" @click="handleBatchRejectOpen">批量驳回</el-button>
      <span v-if="multipleSelection.length" class="batch-audit-hint">已选 {{ multipleSelection.length }} 条</span>
    </div>

    <div class="table-wrapper">
    <el-table
      ref="auditTable"
      :key="'audit-table-' + activeResultTab + '-' + (isDeptLeader ? '1' : '0')"
      v-loading="loading || batchAuditLoading"
      :element-loading-text="batchAuditLoading ? '批量审核处理中…' : '加载中...'"
      :data="auditList"
      :height="auditTableHeight"
      :row-key="auditRowKey"
      @selection-change="handleAuditSelectionChange"
      @select-all="handleAuditSelectAll"
    >
      <!-- 仅「待审核」且具备审核权限时显示多选；切换 Tab 用 table :key 强制重建，避免 Element-UI 在非待审核页仍残留勾选列 -->
      <el-table-column v-if="activeResultTab === 'pending' && isDeptLeader" type="selection" width="48" align="center" :reserve-selection="false" />
      <el-table-column type="index" label="序号" width="60" align="center" />
      <el-table-column label="文档名称" prop="documentTitle" min-width="200" header-align="center" align="left" :show-overflow-tooltip="true">
        <template slot-scope="scope">
          <div class="name-cell link" @click="handleView(scope.row)">
            <span v-if="scope.row.result === 'pending'" class="op-tag" :class="'op-tag-' + (scope.row.operation || '')">{{ getShortOperationText(scope.row.operation) }}</span>
            <img v-if="(scope.row.docType || '').toLowerCase() === 'pptx'" src="../../assets/images/pptx.png" alt="" class="doc-icon">
            <img v-else-if="(scope.row.docType || '').toLowerCase() === 'pdf'" src="../../assets/images/PDF.png" alt="" class="doc-icon">
            <img v-else-if="['docx','doc'].includes((scope.row.docType || '').toLowerCase())" src="../../assets/images/docx.png" alt="" class="doc-icon">
            <img v-else-if="(scope.row.docType || '').toLowerCase() === 'xlsx'" src="../../assets/images/xlsx.png" alt="" class="doc-icon">
            <img v-else src="../../assets/images/text.png" alt="" class="doc-icon">
            <span class="title-text">{{ scope.row.documentTitle || '—' }}</span>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="所属知识库" prop="knowledgeName" min-width="160" align="center" :show-overflow-tooltip="true" />
      <el-table-column label="审核流程" width="80" align="center">
        <template slot-scope="scope">
          <el-button v-if="scope.row.documentId" type="text" size="mini" @click="handleFlow(scope.row)">查看</el-button>
          <span v-else class="text-muted">—</span>
        </template>
      </el-table-column>
      <el-table-column label="申请人" prop="applicantName" width="100" align="center" :show-overflow-tooltip="true" />
      <el-table-column :label="activeResultTab === 'pending' ? '提交时间' : '审核时间'" width="180" align="center">
        <template slot-scope="scope">
          <span>{{ parseTime(activeResultTab === 'pending' ? scope.row.createTime : scope.row.auditTime) }}</span>
        </template>
      </el-table-column>
      <el-table-column
        v-if="activeResultTab !== 'pending' && activeResultTab !== 'withdrawn'"
        label="审核人"
        prop="auditorName"
        width="100"
        align="center"
        :show-overflow-tooltip="true"
      />
      <el-table-column label="当前状态" prop="result" width="90" align="center">
        <template slot-scope="scope">
          <el-tag :type="getResultTagType(scope.row.result)" size="mini">
            {{ getResultText(scope.row.result) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="反馈原因" min-width="100" align="center">
        <template slot-scope="scope">
          <el-button v-if="getRowComment(scope.row)" type="text" size="mini" @click="handleShowComment(getRowComment(scope.row))">查看</el-button>
          <span v-else class="text-muted">—</span>
        </template>
      </el-table-column>
      <el-table-column v-if="activeResultTab === 'pass' || activeResultTab === 'reject'" label="知识分数" width="90" align="center">
        <template slot-scope="scope">
          <span v-if="scope.row.score != null">{{ scope.row.score }}</span>
          <span v-else class="text-muted">—</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" min-width="150" align="center" class-name="small-padding fixed-width" fixed="right">
        <template slot-scope="scope">
          <span v-if="scope.row.result === 'pending'">
            <el-button v-if="isDeptLeader" type="text" size="mini" @click="handleAudit(scope.row, 'pass')">通过</el-button>
            <el-button v-if="isDeptLeader" type="text" size="mini" class="reject-btn" @click="handleAudit(scope.row, 'reject')">驳回</el-button>
            <el-button v-if="isApplicant(scope.row)" type="text" size="mini" @click="handleWithdraw(scope.row)">撤回</el-button>
            <span v-if="!isDeptLeader && !isApplicant(scope.row)" class="text-muted">—</span>
          </span>
          <span v-else-if="(scope.row.result === 'reject' || scope.row.result === 'withdrawn') && isApplicant(scope.row)">
            <el-button type="text" size="mini" @click="handleResubmit(scope.row)">重新提交</el-button>
          </span>
          <span v-else class="text-muted">—</span>
        </template>
      </el-table-column>
    </el-table>

    <div class="pagination-wrap">
      <pagination
        v-show="total > 0"
        :total="total"
        :page.sync="queryParams.pageNum"
        :limit.sync="queryParams.pageSize"
        @pagination="getList"
      />
    </div>
    </div>

    <!-- 批量驳回：反馈原因必填 -->
    <el-dialog title="批量驳回" :visible.sync="batchRejectDialogVisible" width="450px" append-to-body @close="batchRejectDialogClose">
      <el-form label-width="100px">
        <el-form-item label="反馈原因" required>
          <el-input v-model="batchRejectComment" type="textarea" :rows="4" placeholder="必填，请说明原因（200字以内）" maxlength="200" show-word-limit />
        </el-form-item>
      </el-form>
      <span slot="footer" class="dialog-footer">
        <el-button @click="batchRejectDialogVisible = false">取 消</el-button>
        <el-button type="primary" :loading="batchAuditLoading" @click="submitBatchReject">确 定</el-button>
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

    <!-- 批量通过：须统一选择知识分数 -->
    <el-dialog title="批量通过" :visible.sync="batchPassDialogVisible" width="450px" @close="batchPassScore = 1">
      <el-form label-width="100px">
        <el-form-item label="知识分数" required>
          <el-radio-group v-model="batchPassScore" class="audit-score-radio-group" size="small">
            <el-radio-button v-for="n in knowledgeScoreOptions" :key="n" :label="n">{{ n }}分</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <p class="batch-pass-tip">将为选中的全部文档统一记入所选分数（驳回不计分）。</p>
      </el-form>
      <span slot="footer" class="dialog-footer">
        <el-button @click="batchPassDialogVisible = false">取 消</el-button>
        <el-button type="primary" :loading="batchAuditLoading" @click="confirmBatchPass">确 定</el-button>
      </span>
    </el-dialog>

    <!-- 反馈原因弹框 -->
    <el-dialog title="反馈原因" :visible.sync="commentDialogVisible" width="480px">
      <div class="comment-content">{{ commentDialogText }}</div>
      <span slot="footer" class="dialog-footer">
        <el-button type="primary" @click="commentDialogVisible = false">关 闭</el-button>
      </span>
    </el-dialog>

    <!-- 双栏：上一流程内容快照 vs 最新内容快照 -->
    <el-dialog
      :visible.sync="compareVisible"
      :width="compareDialogWidth"
      top="8vh"
      append-to-body
      :class="['compare-dialog', 'text-preview-dialog', { 'compare-dialog--file-mode': compareVisible && !compareIsText }]"
      @close="compareDialogClose"
    >
      <div v-if="compareLoading" class="text-preview-loading compare-dialog-loading">
        <i class="el-icon-loading"></i>
        <span>加载中...</span>
      </div>
      <div v-else class="compare-body">
        <div class="compare-pane">
          <div v-if="compareLeft.empty" class="compare-pane-title">{{ compareLeft.label }}</div>
          <div v-if="compareLeft.empty" class="compare-pane-empty">{{ compareLeft.emptyHint }}</div>
          <template v-else>
            <div class="compare-pane-head">
              <div class="compare-pane-title">{{ compareLeft.label }}</div>
              <div class="preview-card title-card compare-title-card">
                <div class="title-keyword-row">
                  <h2 class="article-title">{{ compareLeft.title || '—' }}</h2>
                  <div v-if="compareLeft.tags && compareLeft.tags.length" class="keyword-row">
                    <span v-for="(tag, i) in compareLeft.tags" :key="'lt'+i" class="keyword-pill">{{ tag }}</span>
                  </div>
                </div>
              </div>
            </div>
            <div v-if="!compareIsText && panelShowsHtmlIframe(compareLeft)" class="preview-card compare-iframe-card">
              <div class="content-label compare-body-label-row">
                <span>文档预览</span>
                <el-button type="text" size="mini" class="compare-open-full-btn" @click="openComparePreviewInNewTab(compareLeft.htmlPath)">新窗口全屏</el-button>
                <el-button-group v-if="compareCanHtmlPreviewDiff" class="compare-preview-view-toggle">
                  <el-button
                    size="small"
                    :type="!compareFileDiffShow ? 'primary' : 'default'"
                    @click="compareFileDiffShow = false"
                  >原预览</el-button>
                  <el-button
                    size="small"
                    :type="compareFileDiffShow ? 'primary' : 'default'"
                    @click="compareFileDiffShow = true"
                  >文本对比</el-button>
                </el-button-group>
                <el-radio-group
                  v-if="compareCanHtmlPreviewDiff"
                  v-model="compareDiffVisualMode"
                  size="mini"
                  class="compare-diff-mode-group"
                  :style="compareDiffModeGroupVisibilityStyle('file')"
                >
                  <el-radio-button label="ribbon">色条</el-radio-button>
                  <el-radio-button label="fill">色块</el-radio-button>
                </el-radio-group>
              </div>
              <div class="compare-preview-swap" :style="compareFilePreviewBoxStyle">
                <div v-show="compareFileDiffShow" class="compare-preview-swap-layer">
                  <div v-if="compareFileDiffLoading" class="compare-file-diff-status compare-file-diff-status--in-swap">
                    <i class="el-icon-loading" /> 正在拉取预览页文本…
                  </div>
                  <div v-else-if="compareFileDiffError" class="compare-file-diff-error compare-file-diff-error--in-swap">
                    {{ compareFileDiffError }}
                  </div>
                  <div
                    v-else-if="compareFileDiffResult"
                    class="editor-wrapper compare-diff-plain compare-file-diff-pane compare-file-diff-pane--in-swap"
                    :style="compareTextDiffFillStyle"
                    :data-diff-mode="compareDiffVisualMode"
                    v-html="compareFileDiffResult.leftHtml"
                  />
                </div>
                <div v-show="!compareFileDiffShow" class="compare-preview-swap-layer">
                  <iframe
                    ref="compareIframeLeft"
                    :src="compareIframeSrc(compareLeft.htmlPath)"
                    class="compare-pane-iframe compare-pane-iframe--fill"
                    frameborder="0"
                    @load="onComparePreviewIframeLoad"
                  />
                </div>
              </div>
            </div>
            <div v-else-if="!compareIsText && panelPreviewIsPending(compareLeft)" class="preview-card compare-no-html-card compare-preview-state-card">
              <div class="content-label">文档预览</div>
              <div class="compare-no-html-body">
                <p class="text-muted"><i class="el-icon-loading" /> 预览生成中，请稍候再试或下载源文件查看。</p>
                <div v-if="compareLeft.fileList && compareLeft.fileList.length" class="flow-snapshot-download-row">
                  <el-button
                    v-for="(file, i) in compareLeft.fileList"
                    :key="'cldl' + i"
                    type="primary"
                    size="small"
                    icon="el-icon-download"
                    @click="handleDownloadAttachment(file)"
                  >下载源文件 · {{ file.name }}</el-button>
                </div>
                <p v-else class="text-muted">暂无源文件下载地址</p>
              </div>
            </div>
            <div v-else-if="!compareIsText && panelPreviewIsFailed(compareLeft)" class="preview-card compare-no-html-card compare-preview-state-card">
              <div class="content-label">文档预览</div>
              <div class="compare-no-html-body">
                <p class="text-muted">预览生成失败。</p>
                <p v-if="compareLeft.previewError" class="compare-preview-error-text">{{ compareLeft.previewError }}</p>
                <div v-if="compareLeft.fileList && compareLeft.fileList.length" class="flow-snapshot-download-row">
                  <el-button
                    v-for="(file, i) in compareLeft.fileList"
                    :key="'clfe' + i"
                    type="primary"
                    size="small"
                    icon="el-icon-download"
                    @click="handleDownloadAttachment(file)"
                  >下载源文件 · {{ file.name }}</el-button>
                </div>
                <p v-else class="text-muted">暂无源文件下载地址</p>
              </div>
            </div>
            <div v-else-if="compareIsText" class="preview-card content-card compare-editor-card">
              <div class="content-label compare-body-label-row">
                <span>正文</span>
                <el-button-group v-if="compareCanTextDiff" class="compare-preview-view-toggle">
                  <el-button
                    size="small"
                    :type="!compareShowTextDiff ? 'primary' : 'default'"
                    @click="compareShowTextDiff = false"
                  >原预览</el-button>
                  <el-button
                    size="small"
                    :type="compareShowTextDiff ? 'primary' : 'default'"
                    @click="compareShowTextDiff = true"
                  >文本对比</el-button>
                </el-button-group>
                <el-radio-group
                  v-if="compareCanTextDiff"
                  v-model="compareDiffVisualMode"
                  size="mini"
                  class="compare-diff-mode-group"
                  :style="compareDiffModeGroupVisibilityStyle('text')"
                >
                  <el-radio-button label="ribbon">色条</el-radio-button>
                  <el-radio-button label="fill">色块</el-radio-button>
                </el-radio-group>
              </div>
              <div
                v-show="compareShowTextDiff && compareDiffSides"
                class="editor-wrapper compare-diff-plain"
                :style="compareTextDiffBoxStyle"
                :data-diff-mode="compareDiffVisualMode"
                v-html="compareDiffLeftHtml"
              />
              <div
                v-show="!compareShowTextDiff || !compareDiffSides"
                class="editor-wrapper"
                :style="compareTextBodyBoxStyle"
              >
                <editor :value="compareLeft.contentFormatted" :readOnly="true" :height="compareEditorHeight" :key="'cl'+compareEditorKeyLeft" />
              </div>
            </div>
            <div v-else class="preview-card compare-no-html-card">
              <div class="content-label">文档预览</div>
              <div class="compare-no-html-body">
                <p class="text-muted">HTML 预览未生成或暂不可用，可下载原始上传文件查看内容。</p>
                <div v-if="compareLeft.fileList && compareLeft.fileList.length" class="flow-snapshot-download-row">
                  <el-button
                    v-for="(file, i) in compareLeft.fileList"
                    :key="'cldl' + i"
                    type="primary"
                    size="small"
                    icon="el-icon-download"
                    @click="handleDownloadAttachment(file)"
                  >下载源文件 · {{ file.name }}</el-button>
                </div>
                <p v-else class="text-muted">暂无源文件下载地址</p>
              </div>
            </div>
            <!-- TEXT 对比含附件；非 TEXT 仅文档预览、不占用附件区 -->
            <div v-if="compareIsText" class="preview-card attachment-card">
              <div class="content-label">附件</div>
              <div v-if="compareLeft.fileList && compareLeft.fileList.length" class="file-list">
                <div v-for="(file, i) in compareLeft.fileList" :key="'lf'+i" class="file-item" @click="handleDownloadAttachment(file)">
                  <i class="el-icon-document"></i>
                  <span class="file-name">{{ file.name }}</span>
                  <i class="el-icon-download download-icon"></i>
                </div>
              </div>
              <div v-else class="attachment-empty">暂无附件</div>
            </div>
          </template>
        </div>
        <div class="compare-pane">
          <div v-if="compareRight.empty" class="compare-pane-title">{{ compareRight.label }}</div>
          <div v-if="compareRight.empty" class="compare-pane-empty">{{ compareRight.emptyHint }}</div>
          <template v-else>
            <div class="compare-pane-head">
              <div class="compare-pane-title">{{ compareRight.label }}</div>
              <div class="preview-card title-card compare-title-card">
                <div class="title-keyword-row">
                  <h2 class="article-title">{{ compareRight.title || '—' }}</h2>
                  <div v-if="compareRight.tags && compareRight.tags.length" class="keyword-row">
                    <span v-for="(tag, i) in compareRight.tags" :key="'rt'+i" class="keyword-pill">{{ tag }}</span>
                  </div>
                </div>
              </div>
            </div>
            <div v-if="!compareIsText && panelShowsHtmlIframe(compareRight)" class="preview-card compare-iframe-card">
              <div class="content-label compare-body-label-row">
                <span>文档预览</span>
                <el-button type="text" size="mini" class="compare-open-full-btn" @click="openComparePreviewInNewTab(compareRight.htmlPath)">新窗口全屏</el-button>
                <span v-if="compareCanHtmlPreviewDiff" class="compare-diff-hint text-muted">显示模式与左侧「原预览 / 文本对比」同步</span>
              </div>
              <div class="compare-preview-swap" :style="compareFilePreviewBoxStyle">
                <div v-show="compareFileDiffShow" class="compare-preview-swap-layer">
                  <div v-if="compareFileDiffLoading" class="compare-file-diff-status compare-file-diff-status--in-swap">
                    <i class="el-icon-loading" /> 正在拉取预览页文本…
                  </div>
                  <div v-else-if="compareFileDiffError" class="compare-file-diff-error compare-file-diff-error--in-swap">
                    {{ compareFileDiffError }}
                  </div>
                  <div
                    v-else-if="compareFileDiffResult"
                    class="editor-wrapper compare-diff-plain compare-file-diff-pane compare-file-diff-pane--in-swap"
                    :style="compareTextDiffFillStyle"
                    :data-diff-mode="compareDiffVisualMode"
                    v-html="compareFileDiffResult.rightHtml"
                  />
                </div>
                <div v-show="!compareFileDiffShow" class="compare-preview-swap-layer">
                  <iframe
                    ref="compareIframeRight"
                    :src="compareIframeSrc(compareRight.htmlPath)"
                    class="compare-pane-iframe compare-pane-iframe--fill"
                    frameborder="0"
                    @load="onComparePreviewIframeLoad"
                  />
                </div>
              </div>
            </div>
            <div v-else-if="!compareIsText && panelPreviewIsPending(compareRight)" class="preview-card compare-no-html-card compare-preview-state-card">
              <div class="content-label">文档预览</div>
              <div class="compare-no-html-body">
                <p class="text-muted"><i class="el-icon-loading" /> 预览生成中，请稍候再试或下载源文件查看。</p>
                <div v-if="compareRight.fileList && compareRight.fileList.length" class="flow-snapshot-download-row">
                  <el-button
                    v-for="(file, i) in compareRight.fileList"
                    :key="'crdlp' + i"
                    type="primary"
                    size="small"
                    icon="el-icon-download"
                    @click="handleDownloadAttachment(file)"
                  >下载源文件 · {{ file.name }}</el-button>
                </div>
                <p v-else class="text-muted">暂无源文件下载地址</p>
              </div>
            </div>
            <div v-else-if="!compareIsText && panelPreviewIsFailed(compareRight)" class="preview-card compare-no-html-card compare-preview-state-card">
              <div class="content-label">文档预览</div>
              <div class="compare-no-html-body">
                <p class="text-muted">预览生成失败。</p>
                <p v-if="compareRight.previewError" class="compare-preview-error-text">{{ compareRight.previewError }}</p>
                <div v-if="compareRight.fileList && compareRight.fileList.length" class="flow-snapshot-download-row">
                  <el-button
                    v-for="(file, i) in compareRight.fileList"
                    :key="'crfe' + i"
                    type="primary"
                    size="small"
                    icon="el-icon-download"
                    @click="handleDownloadAttachment(file)"
                  >下载源文件 · {{ file.name }}</el-button>
                </div>
                <p v-else class="text-muted">暂无源文件下载地址</p>
              </div>
            </div>
            <div v-else-if="compareIsText" class="preview-card content-card compare-editor-card">
              <div class="content-label compare-body-label-row">
                <span>正文</span>
                <span v-if="compareCanTextDiff" class="compare-diff-hint text-muted">显示模式与左侧「原预览 / 文本对比」同步</span>
              </div>
              <div
                v-show="compareShowTextDiff && compareDiffSides"
                class="editor-wrapper compare-diff-plain"
                :style="compareTextDiffBoxStyle"
                :data-diff-mode="compareDiffVisualMode"
                v-html="compareDiffRightHtml"
              />
              <div
                v-show="!compareShowTextDiff || !compareDiffSides"
                class="editor-wrapper"
                :style="compareTextBodyBoxStyle"
              >
                <editor :value="compareRight.contentFormatted" :readOnly="true" :height="compareEditorHeight" :key="'cr'+compareEditorKeyRight" />
              </div>
            </div>
            <div v-else class="preview-card compare-no-html-card">
              <div class="content-label">文档预览</div>
              <div class="compare-no-html-body">
                <p class="text-muted">HTML 预览未生成或暂不可用，可下载原始上传文件查看内容。</p>
                <div v-if="compareRight.fileList && compareRight.fileList.length" class="flow-snapshot-download-row">
                  <el-button
                    v-for="(file, i) in compareRight.fileList"
                    :key="'crdl' + i"
                    type="primary"
                    size="small"
                    icon="el-icon-download"
                    @click="handleDownloadAttachment(file)"
                  >下载源文件 · {{ file.name }}</el-button>
                </div>
                <p v-else class="text-muted">暂无源文件下载地址</p>
              </div>
            </div>
            <div v-if="compareIsText" class="preview-card attachment-card">
              <div class="content-label">附件</div>
              <div v-if="compareRight.fileList && compareRight.fileList.length" class="file-list">
                <div v-for="(file, i) in compareRight.fileList" :key="'rf'+i" class="file-item" @click="handleDownloadAttachment(file)">
                  <i class="el-icon-document"></i>
                  <span class="file-name">{{ file.name }}</span>
                  <i class="el-icon-download download-icon"></i>
                </div>
              </div>
              <div v-else class="attachment-empty">暂无附件</div>
            </div>
          </template>
        </div>
      </div>
      <span slot="footer" class="dialog-footer">
        <el-button type="primary" @click="compareVisible = false">关 闭</el-button>
      </span>
    </el-dialog>

    <!-- 流程弹框 -->
    <el-dialog
      title="文档流程"
      :visible.sync="flowDialogVisible"
      width="560px"
      top="8vh"
      append-to-body
      custom-class="flow-dialog"
      class="flow-dialog"
      @close="flowDialogClose"
    >
      <div class="flow-dialog-body">
        <div v-if="flowLoading" class="flow-loading"><i class="el-icon-loading"></i> 加载中...</div>
        <div v-else-if="flowList.length === 0" class="flow-empty">暂无流程记录</div>
        <el-timeline v-else>
        <el-timeline-item
          v-for="node in flowList"
          :key="node.id"
          :timestamp="parseTime(node.createTime)"
          placement="top"
        >
          <el-card shadow="hover" :class="['flow-node-card', { 'flow-node-clickable': hasFlowSnapshot(node) }]" @click.native="hasFlowSnapshot(node) && handleFlowNodeClick(node)">
            <div class="flow-node-header">
              <el-tag size="mini" :type="getFlowNodeTagType(node.nodeType, node.nodeStatus)">
                {{ getFlowNodeText(node.nodeType, node.nodeStatus) }}
              </el-tag>
              <span class="flow-node-operator">{{ node.operatorName || node.operatorId || '—' }}</span>
            </div>
            <div v-if="(node.nodeType === 'approve' && (node.nodeStatus === 'pass' || node.nodeStatus === 'reject')) && (node.comment || node.Comment)" class="flow-node-comment">{{ node.comment || node.Comment }}</div>
            <div v-if="hasFlowSnapshot(node)" class="flow-node-hint"><i class="el-icon-view"></i> {{ flowSnapshotHintText(node.nodeType) }}</div>
          </el-card>
        </el-timeline-item>
      </el-timeline>
      </div>
    </el-dialog>

    <!-- 流程节点：单栏文件内容（加宽容器 + 大预览区，挂载 body 样式见文件末尾非 scoped） -->
    <el-dialog
      :visible.sync="flowSnapshotVisible"
      :width="flowSnapshotDialogWidth"
      top="8vh"
      append-to-body
      custom-class="text-preview-dialog flow-snapshot-dialog--wide"
      :show-close="true"
      @close="onFlowSnapshotDialogClose"
    >
      <div slot="title" class="text-preview-header">
        <span class="header-label">文件内容</span>
      </div>
      <div v-if="flowSnapshotLoading" class="text-preview-loading flow-snapshot-dialog-loading">
        <i class="el-icon-loading"></i>
        <span>加载中...</span>
      </div>
      <div v-else class="text-preview-content flow-snapshot-content">
        <div class="preview-card title-card flow-snapshot-title-card">
          <div class="title-keyword-row">
            <h2 class="article-title">{{ flowSnapshotData.title || '—' }}</h2>
            <div v-if="flowSnapshotData.tags && flowSnapshotData.tags.length" class="keyword-row">
              <span v-for="(tag, i) in flowSnapshotData.tags" :key="i" class="keyword-pill">{{ tag }}</span>
            </div>
          </div>
        </div>
        <div v-if="flowSnapshotShowIframe" class="preview-card flow-snapshot-preview-card">
          <div class="content-label flow-snapshot-preview-toolbar">
            <span>文档预览（HTML）</span>
            <el-button type="text" size="mini" class="compare-open-full-btn" @click="openFlowSnapshotPreviewInNewTab">新窗口全屏</el-button>
          </div>
          <iframe :src="flowSnapshotIframeSrc" class="flow-snapshot-iframe" :style="flowSnapshotIframeBoxStyle" frameborder="0" />
        </div>
        <div v-else-if="isFlowSnapshotTextDoc" class="preview-card content-card flow-snapshot-editor-card">
          <div class="content-label">正文</div>
          <div class="editor-wrapper flow-snapshot-editor-wrap">
            <editor :value="flowSnapshotContent" :readOnly="true" :height="flowSnapshotEditorHeightPx" :key="flowSnapshotEditorKey" />
          </div>
        </div>
        <div v-else-if="showFlowVueOfficePreview" class="preview-card flow-snapshot-preview-card">
          <div class="content-label">文档预览</div>
          <div class="flow-snapshot-office-wrap" :style="flowSnapshotIframeBoxStyle">
            <div v-if="flowOfficePreviewLoading" class="flow-snapshot-office-loading">
              <i class="el-icon-loading" /> 正在加载预览…
            </div>
            <template v-else-if="flowOfficePreviewSrc">
              <vue-office-docx v-if="flowSnapshotOfficeDocType === 'docx'" :src="flowOfficePreviewSrc" class="flow-snapshot-office-src" />
              <vue-office-pptx v-else-if="flowSnapshotOfficeDocType === 'pptx'" :src="flowOfficePreviewSrc" class="flow-snapshot-office-src" />
              <pdf-text-preview v-else-if="flowSnapshotOfficeDocType === 'pdf'" :src="flowOfficePreviewSrc" class="flow-snapshot-office-src" />
            </template>
            <div v-else class="flow-snapshot-no-html-body">
              <p class="text-muted flow-snapshot-no-html-tip">{{ flowOfficePreviewError || '预览加载失败，可下载源文件查看。' }}</p>
              <div v-if="flowSnapshotData.fileList && flowSnapshotData.fileList.length" class="flow-snapshot-download-row">
                <el-button
                  v-for="(file, i) in flowSnapshotData.fileList"
                  :key="'fso' + i"
                  type="primary"
                  size="small"
                  icon="el-icon-download"
                  @click="handleDownloadAttachment(file)"
                >下载源文件 · {{ file.name }}</el-button>
              </div>
            </div>
          </div>
        </div>
        <div v-else-if="showFlowImagePreview" class="preview-card flow-snapshot-preview-card">
          <div class="content-label">文档预览</div>
          <div class="flow-snapshot-image-wrap">
            <img :src="flowSnapshotImageUrl" alt="图片预览" class="flow-snapshot-image" />
          </div>
        </div>
        <div v-else-if="flowSnapshotPreviewIsPending" class="preview-card flow-snapshot-no-html-card flow-snapshot-preview-state-card">
          <div class="content-label">文档预览</div>
          <div class="flow-snapshot-no-html-body">
            <p class="text-muted flow-snapshot-no-html-tip"><i class="el-icon-loading" /> 预览生成中，请稍候再试或下载源文件查看。</p>
            <div v-if="flowSnapshotData.fileList && flowSnapshotData.fileList.length" class="flow-snapshot-download-row">
              <el-button
                v-for="(file, i) in flowSnapshotData.fileList"
                :key="'fsp' + i"
                type="primary"
                size="small"
                icon="el-icon-download"
                @click="handleDownloadAttachment(file)"
              >下载源文件 · {{ file.name }}</el-button>
            </div>
            <p v-else class="text-muted">暂无源文件下载地址</p>
          </div>
        </div>
        <div v-else-if="flowSnapshotPreviewIsFailed" class="preview-card flow-snapshot-no-html-card flow-snapshot-preview-state-card">
          <div class="content-label">文档预览</div>
          <div class="flow-snapshot-no-html-body">
            <p class="text-muted flow-snapshot-no-html-tip">预览生成失败。</p>
            <p v-if="flowSnapshotData.previewError" class="flow-snapshot-preview-error">{{ flowSnapshotData.previewError }}</p>
            <div v-if="flowSnapshotData.fileList && flowSnapshotData.fileList.length" class="flow-snapshot-download-row">
              <el-button
                v-for="(file, i) in flowSnapshotData.fileList"
                :key="'fsf' + i"
                type="primary"
                size="small"
                icon="el-icon-download"
                @click="handleDownloadAttachment(file)"
              >下载源文件 · {{ file.name }}</el-button>
            </div>
            <p v-else class="text-muted">暂无源文件下载地址</p>
          </div>
        </div>
        <div v-else class="preview-card flow-snapshot-no-html-card">
          <div class="content-label">文档预览</div>
          <div class="flow-snapshot-no-html-body">
            <p class="text-muted flow-snapshot-no-html-tip">当前类型暂不支持在线预览，可下载原始上传文件查看内容。</p>
            <div v-if="flowSnapshotData.fileList && flowSnapshotData.fileList.length" class="flow-snapshot-download-row">
              <el-button
                v-for="(file, i) in flowSnapshotData.fileList"
                :key="'fsdl' + i"
                type="primary"
                size="small"
                icon="el-icon-download"
                @click="handleDownloadAttachment(file)"
              >下载源文件 · {{ file.name }}</el-button>
            </div>
            <p v-else class="text-muted">暂无源文件下载地址</p>
          </div>
        </div>
        <div class="preview-card attachment-card flow-snapshot-attachment-card">
          <div class="content-label">附件</div>
          <div v-if="flowSnapshotData.fileList && flowSnapshotData.fileList.length" class="file-list">
            <div v-for="(file, i) in flowSnapshotData.fileList" :key="i" class="file-item" @click="handleDownloadAttachment(file)">
              <i class="el-icon-document"></i>
              <span class="file-name">{{ file.name }}</span>
              <i class="el-icon-download download-icon"></i>
            </div>
          </div>
          <div v-else class="attachment-empty">暂无附件</div>
        </div>
      </div>
      <span slot="footer" class="dialog-footer">
        <el-button @click="onFlowSnapshotDialogClose">关 闭</el-button>
      </span>
    </el-dialog>

  </div>
</template>

<script>
import Editor from '@/components/Editor'
import PdfTextPreview from '@/views/knowledgeBaseManagement/PdfTextPreview.vue'
import VueOfficeDocx from '@vue-office/docx'
import '@vue-office/docx/lib/index.css'
import VueOfficePptx from '@vue-office/pptx'
import request from '@/utils/request'
import { documentAuditList, docDetail, documentAudit, documentAuditBatch, documentWithdraw, documentResubmit, documentAuditPermission, documentFlow, documentFlowSnapshot } from '@/api/knowledgeBaseManagement'
import {
  buildSideBySidePlainDiff,
  htmlToPlainForDiff,
  stripPreviewPageHtmlForTextDiff
} from '@/utils/plainTextDiff'
import { getToken } from '@/utils/auth'

export default {
  name: 'AuditRecord',
  components: { Editor, VueOfficeDocx, VueOfficePptx, PdfTextPreview },
  data() {
    return {
      loading: false,
      auditList: [],
      auditTableHeight: 400,
      total: 0,
      showSearch: true,
      isDeptLeader: false,
      // 默认展示「待审核」记录
      activeResultTab: 'pending',
      resultTabs: [
        { name: 'pending', label: '待审核', icon: 'el-icon-time' },
        { name: 'pass', label: '通过', icon: 'el-icon-circle-check' },
        { name: 'reject', label: '驳回', icon: 'el-icon-circle-close' },
        { name: 'withdrawn', label: '撤回', icon: 'el-icon-refresh-left' }
      ],
      dateRange: [],
      queryParams: {
        pageNum: 1,
        pageSize: 10,
        documentTitle: '',
        applicant: '',
        auditor: ''
      },
      compareVisible: false,
      compareLoading: false,
      compareIsText: false,
      compareEditorHeight: 340,
      compareEditorKeyLeft: 0,
      compareEditorKeyRight: 0,
      /** TEXT 双栏均有内容时：true=文本对比，false=原预览（富文本编辑器） */
      compareShowTextDiff: false,
      /** 差异标色方式：ribbon=左侧色条+浅底；fill=大块色底（原样式） */
      compareDiffVisualMode: 'ribbon',
      /** 非 TEXT：从预览 URL 拉取 HTML 后做文本差异（同源网页预览页） */
      compareFileDiffShow: false,
      compareFileDiffLoading: false,
      compareFileDiffError: '',
      compareFileDiffResult: null,
      compareLeft: { empty: true, label: '上一版', emptyHint: '—', title: '', tags: [], htmlPath: '', contentFormatted: '', fileList: [], previewStatus: '', previewError: '' },
      compareRight: { empty: true, label: '最新版', emptyHint: '—', title: '', tags: [], htmlPath: '', contentFormatted: '', fileList: [], previewStatus: '', previewError: '' },
      knowledgeScoreOptions: [1, 2, 3, 4, 5],
      auditForm: { documentId: null, result: '', comment: '', score: 1 },
      auditDialogVisible: false,
      auditLoading: false,
      commentDialogVisible: false,
      commentDialogText: '',
      flowDialogVisible: false,
      flowLoading: false,
      flowList: [],
      flowSnapshotVisible: false,
      flowSnapshotLoading: false,
      flowSnapshotData: { title: '', tags: [], htmlPath: '', docType: '', fileList: [], previewStatus: '', previewError: '' },
      flowSnapshotEditorKey: 0,
      flowOfficePreviewSrc: null,
      flowOfficePreviewLoading: false,
      flowOfficePreviewError: '',
      multipleSelection: [],
      batchRejectDialogVisible: false,
      batchRejectComment: '',
      batchPassDialogVisible: false,
      batchPassScore: 1,
      batchAuditLoading: false
    }
  },
  computed: {
    flowSnapshotIframeSrc() {
      const htmlPath = this.flowSnapshotData?.htmlPath
      if (htmlPath == null || htmlPath === '') return ''
      const s = String(htmlPath).trim()
      if (!s) return ''
      const base = process.env.VUE_APP_BASE_API || ''
      const path = s.startsWith('/') ? s : '/' + s
      return base + path
    },
    flowSnapshotContent() {
      const data = this.flowSnapshotData
      if (!data?.chunks || !data.chunks[0]) return ''
      return data.chunks[0].contentFormatted || ''
    },
    /** 单栏「文件内容」宽度；预览区固定高度，避免弹窗过高 */
    flowSnapshotDialogWidth() {
      return '70%'
    },
    flowSnapshotIframeBoxStyle() {
      return {
        height: '420px',
        minHeight: '420px',
        maxHeight: '420px',
        width: '100%',
        border: 'none',
        borderRadius: '6px',
        display: 'block',
        boxSizing: 'border-box',
        overflow: 'auto'
      }
    },
    flowSnapshotEditorHeightPx() {
      return 420
    },
    isFlowSnapshotTextDoc() {
      return (this.flowSnapshotData.docType || '').toLowerCase() === 'text'
    },
    flowSnapshotSourcePath() {
      const list = this.flowSnapshotData && this.flowSnapshotData.fileList
      if (!list || !list.length) return ''
      const p = list[0] && list[0].fileName
      return p ? String(p).trim() : ''
    },
    flowSnapshotOfficeDocType() {
      let t = String(this.flowSnapshotData.docType || '').toLowerCase().trim()
      if (['docx', 'pptx', 'pdf'].includes(t)) return t
      const path = this.flowSnapshotSourcePath || ''
      const m = path.toLowerCase().match(/\.([a-z0-9]+)(?:\?|$)/)
      if (m && ['docx', 'pptx', 'pdf'].includes(m[1])) return m[1]
      const name = (this.flowSnapshotData.fileList && this.flowSnapshotData.fileList[0] && this.flowSnapshotData.fileList[0].name) || ''
      const m2 = String(name).toLowerCase().match(/\.([a-z0-9]+)$/)
      if (m2 && ['docx', 'pptx', 'pdf'].includes(m2[1])) return m2[1]
      return t
    },
    showFlowVueOfficePreview() {
      if (this.isFlowSnapshotTextDoc || this.flowSnapshotShowIframe) return false
      if (!this.flowSnapshotSourcePath) return false
      return ['docx', 'pptx', 'pdf'].includes(this.flowSnapshotOfficeDocType)
    },
    showFlowImagePreview() {
      if (this.isFlowSnapshotTextDoc || this.flowSnapshotShowIframe || this.showFlowVueOfficePreview) return false
      if (!this.flowSnapshotSourcePath) return false
      const t = String(this.flowSnapshotData.docType || '').toLowerCase()
      if (t === 'image' || ['jpg', 'jpeg', 'png', 'bmp', 'gif'].includes(t)) return true
      return /\.(jpe?g|png|bmp|gif)(?:\?|$)/i.test(this.flowSnapshotSourcePath)
    },
    flowSnapshotImageUrl() {
      const s = this.flowSnapshotSourcePath
      if (!s) return ''
      if (/^https?:\/\//i.test(s)) return s
      const base = process.env.VUE_APP_BASE_API || ''
      return base + (s.startsWith('/') ? s : '/' + s)
    },
    flowSnapshotPreviewStatusNorm() {
      return String(this.flowSnapshotData.previewStatus || '').toLowerCase().trim()
    },
    flowSnapshotShowIframe() {
      if (this.isFlowSnapshotTextDoc) return false
      const ps = this.flowSnapshotPreviewStatusNorm
      if (ps === 'failed' || ps === 'pending') return false
      const hp = this.flowSnapshotData.htmlPath
      return !!(hp && String(hp).trim())
    },
    flowSnapshotPreviewIsPending() {
      return !this.isFlowSnapshotTextDoc && this.flowSnapshotPreviewStatusNorm === 'pending'
    },
    flowSnapshotPreviewIsFailed() {
      return !this.isFlowSnapshotTextDoc && this.flowSnapshotPreviewStatusNorm === 'failed'
    },
    compareCanTextDiff() {
      return (
        this.compareVisible &&
        this.compareIsText &&
        !this.compareLeft.empty &&
        !this.compareRight.empty
      )
    },
    /** 非 TEXT 且两侧均有 html 预览地址：可尝试 fetch 网页后做文本对比 */
    compareCanHtmlPreviewDiff() {
      return (
        this.compareVisible &&
        !this.compareIsText &&
        !this.compareLeft.empty &&
        !this.compareRight.empty &&
        this.panelShowsHtmlIframe(this.compareLeft) &&
        this.panelShowsHtmlIframe(this.compareRight)
      )
    },
    compareDiffSides() {
      try {
        if (!this.compareCanTextDiff || !this.compareShowTextDiff) return null
        const l = htmlToPlainForDiff(this.compareLeft.contentFormatted)
        const r = htmlToPlainForDiff(this.compareRight.contentFormatted)
        return buildSideBySidePlainDiff(l, r)
      } catch (e) {
        console.warn('compareDiffSides', e)
        return null
      }
    },
    compareDiffLeftHtml() {
      return this.compareDiffSides ? this.compareDiffSides.leftHtml : ''
    },
    compareDiffRightHtml() {
      return this.compareDiffSides ? this.compareDiffSides.rightHtml : ''
    },
    /** TEXT 略宽；非 TEXT 双栏也不铺满全屏 */
    compareDialogWidth() {
      if (this.compareVisible && !this.compareIsText) {
        return '86%'
      }
      return '80%'
    },
    /** 非 TEXT 双栏对比：预览区固定高度，与流程快照弹窗一致 */
    compareFilePreviewHeightPx() {
      return 420
    },
    compareFilePreviewBoxStyle() {
      const h = this.compareFilePreviewHeightPx
      return {
        height: `${h}px`,
        minHeight: `${h}px`,
        maxHeight: `${h}px`,
        boxSizing: 'border-box',
        overflow: 'hidden'
      }
    },
    /** 与 Editor :height 一致，切换「标出差异」时正文区高度不变 */
    compareTextBodyBoxStyle() {
      const h = this.compareEditorHeight
      return {
        height: `${h}px`,
        minHeight: `${h}px`,
        maxHeight: `${h}px`,
        boxSizing: 'border-box',
        overflow: 'hidden'
      }
    },
    compareTextDiffBoxStyle() {
      const h = this.compareEditorHeight
      return {
        height: `${h}px`,
        minHeight: `${h}px`,
        maxHeight: `${h}px`,
        boxSizing: 'border-box',
        overflowY: 'auto',
        overflowX: 'hidden'
      }
    },
    /** 固定在 compare-preview-swap 内铺满剩余高度并内部滚动（与 iframe 视区同高，切换不撑高弹窗） */
    compareTextDiffFillStyle() {
      return {
        flex: '1 1 0',
        minHeight: '0',
        width: '100%',
        boxSizing: 'border-box',
        overflowY: 'auto',
        overflowX: 'hidden'
      }
    }
  },
  watch: {
    compareFileDiffShow(val) {
      if (!this.compareVisible) return
      if (!val) {
        this.compareFileDiffLoading = false
        this.compareFileDiffError = ''
        this.compareFileDiffResult = null
        return
      }
      if (!this.compareCanHtmlPreviewDiff) return
      this.$nextTick(() => {
        this.loadCompareFileDiff().catch((e) => {
          console.error(e)
          this.compareFileDiffError = (e && e.message) ? e.message : '对比过程异常'
          this.compareFileDiffLoading = false
        })
      })
    },
    showSearch() {
      this.scheduleAuditTableHeightUpdate()
    },
    activeResultTab() {
      this.scheduleAuditTableHeightUpdate()
    },
    isDeptLeader() {
      this.scheduleAuditTableHeightUpdate()
    }
  },
  created() {
    this.fetchPermission()
    this.getList()
  },
  mounted() {
    this.updateAuditTableHeight()
    window.addEventListener('resize', this.updateAuditTableHeight)
  },
  beforeDestroy() {
    window.removeEventListener('resize', this.updateAuditTableHeight)
  },
  methods: {
    isValidKnowledgeScore(score) {
      const n = Number(score)
      return Number.isInteger(n) && n >= 1 && n <= 5
    },
    scheduleAuditTableHeightUpdate() {
      this.$nextTick(() => this.updateAuditTableHeight())
    },
    /** 表格区域占满剩余视口，表头固定、表体纵向滚动 */
    updateAuditTableHeight() {
      this.$nextTick(() => {
        const wrap = this.$el && this.$el.querySelector('.table-wrapper')
        if (!wrap) return
        const pagination = wrap.querySelector('.pagination-wrap')
        const paginationH = pagination ? pagination.offsetHeight : 52
        const h = wrap.clientHeight - paginationH
        this.auditTableHeight = Math.max(240, Math.floor(h))
        this.$nextTick(() => {
          const table = this.$refs.auditTable
          if (table && typeof table.doLayout === 'function') {
            table.doLayout()
          }
        })
      })
    },
    getList() {
      if (this.activeResultTab === 'pending' && this.isDeptLeader) {
        this.clearAuditTableSelection()
      }
      this.loading = true
      const params = { ...this.queryParams }
      // 按当前 Tab 结果筛选
      if (this.activeResultTab) {
        params.result = this.activeResultTab
      }
      if (this.dateRange && this.dateRange.length === 2) {
        params.startDate = this.dateRange[0]
        params.endDate = this.dateRange[1]
      }
      documentAuditList(params).then(res => {
        if (res && res.code === 200) {
          this.auditList = res.rows || []
          this.total = Number(res.total) || 0
        } else {
          this.$modal.msgError(res.msg || '加载失败')
        }
      }).finally(() => {
        this.loading = false
        this.scheduleAuditTableHeightUpdate()
      })
    },
    handleQuery() {
      this.queryParams.pageNum = 1
      this.getList()
    },
    resetQuery() {
      this.dateRange = []
      this.resetForm('queryForm')
      // 重置后仍停留在当前结果 Tab（默认是待审核）
      this.handleQuery()
    },
    handleTabChange() {
      this.queryParams.pageNum = 1
      this.clearAuditTableSelection()
      this.getList()
    },
    selectResultTab(name) {
      if (!name || this.activeResultTab === name) return
      this.activeResultTab = name
      this.handleTabChange()
    },
    auditRowKey(row) {
      const aid = row.auditId != null ? row.auditId : row.audit_id
      const did = row.documentId != null ? row.documentId : row.document_id
      if (aid != null) return 'a-' + aid
      if (did != null) return 'd-' + did
      return 'r-' + (row.createTime || '') + '-' + (row.documentTitle || '')
    },
    handleAuditSelectionChange(rows) {
      if (this.activeResultTab !== 'pending' || !this.isDeptLeader) {
        this.multipleSelection = []
        return
      }
      const pageKeys = new Set((this.auditList || []).map(r => this.auditRowKey(r)))
      this.multipleSelection = (rows || []).filter(r => pageKeys.has(this.auditRowKey(r)))
    },
    /** 表头全选：仅允许选中当前页 `auditList`（换页/搜索会在 getList 开头清空勾选） */
    handleAuditSelectAll(selection) {
      if (this.activeResultTab !== 'pending' || !this.isDeptLeader) {
        return
      }
      this.$nextTick(() => {
        const table = this.$refs.auditTable
        if (!table || typeof table.toggleRowSelection !== 'function') {
          return
        }
        const pageKeySet = new Set((this.auditList || []).map(r => this.auditRowKey(r)))
        for (const row of selection || []) {
          if (!pageKeySet.has(this.auditRowKey(row))) {
            table.toggleRowSelection(row, false)
          }
        }
      })
    },
    clearAuditTableSelection() {
      this.multipleSelection = []
      this.$nextTick(() => {
        if (this.$refs.auditTable && typeof this.$refs.auditTable.clearSelection === 'function') {
          this.$refs.auditTable.clearSelection()
        }
      })
    },
    collectBatchDocumentIds() {
      const ids = []
      const seen = new Set()
      for (const row of this.multipleSelection) {
        const did = row.documentId != null ? row.documentId : row.document_id
        if (did == null || seen.has(did)) continue
        seen.add(did)
        ids.push(did)
      }
      return ids
    },
    handleBatchPass() {
      if (!this.multipleSelection.length) return
      const documentIds = this.collectBatchDocumentIds()
      if (!documentIds.length) {
        this.$message.warning('所选记录缺少文档 ID')
        return
      }
      this.batchPassScore = 1
      this.batchPassDialogVisible = true
    },
    confirmBatchPass() {
      const documentIds = this.collectBatchDocumentIds()
      if (!documentIds.length) {
        this.$message.warning('所选记录缺少文档 ID')
        return
      }
      if (!this.isValidKnowledgeScore(this.batchPassScore)) {
        this.$message.warning('请选择知识分数（1-5分）')
        return
      }
      this.batchAuditLoading = true
      documentAuditBatch({ documentIds, result: 'pass', comment: '', score: this.batchPassScore }).then(res => {
        if (res && res.code === 200) {
          this.$message.success(res.msg || '批量审核成功')
          this.batchPassDialogVisible = false
          this.clearAuditTableSelection()
          this.getList()
        } else {
          this.$message.error(res.msg || '批量审核失败')
        }
      }).finally(() => {
        this.batchAuditLoading = false
      })
    },
    handleBatchRejectOpen() {
      if (!this.multipleSelection.length) return
      this.batchRejectComment = ''
      this.batchRejectDialogVisible = true
    },
    batchRejectDialogClose() {
      this.batchRejectComment = ''
    },
    submitBatchReject() {
      const comment = (this.batchRejectComment || '').trim()
      if (!comment) {
        this.$message.warning('驳回时必须填写反馈原因')
        return
      }
      if (comment.length > 200) {
        this.$message.warning('反馈原因不能超过200字')
        return
      }
      const documentIds = this.collectBatchDocumentIds()
      if (!documentIds.length) {
        this.$message.warning('所选记录缺少文档 ID')
        return
      }
      this.batchAuditLoading = true
      documentAuditBatch({ documentIds, result: 'reject', comment }).then(res => {
        if (res && res.code === 200) {
          this.$message.success(res.msg || '批量驳回成功')
          this.batchRejectDialogVisible = false
          this.clearAuditTableSelection()
          this.getList()
        } else {
          this.$message.error(res.msg || '批量驳回失败')
        }
      }).finally(() => {
        this.batchAuditLoading = false
      })
    },
    getOperationText(operation) {
      const map = { approve: '审核', withdraw: '撤回', submit: '提交审核', resubmit: '重新提交', edit: '编辑' }
      return map[operation] || operation || '—'
    },
    getShortOperationText(operation) {
      const map = { submit: '新增', resubmit: '新增', edit: '编辑', delete: '删除' }
      return map[operation] || '—'
    },
    getResultText(result) {
      const map = { pass: '通过', reject: '驳回', withdrawn: '撤回', pending: '待审核', edited: '编辑' }
      return map[result] || result || '—'
    },
    getResultTagType(result) {
      const map = { pass: 'success', reject: 'danger', withdrawn: 'info', pending: 'warning', edited: 'info' }
      return map[result] || 'info'
    },
    getDocumentStatusText(status) {
      const map = { pending: '待审核', enabled: '已通过', rejected: '已驳回', withdrawn: '已撤回', deleted: '已删除', processing: '处理中', failed: '失败' }
      return map[status] || status || '—'
    },
    getDocumentStatusTagType(status) {
      const map = { pending: 'warning', enabled: 'success', rejected: 'danger', withdrawn: 'info', deleted: 'info', processing: 'info', failed: 'danger' }
      return map[status] || 'info'
    },
    fetchPermission() {
      documentAuditPermission().then(res => {
        if (res && res.code === 200 && res.data) {
          this.isDeptLeader = res.data.isDeptLeader === true
        }
      }).catch(() => {})
    },
    isApplicant(row) {
      const currentUser = this.$store.state.user?.name || ''
      return currentUser && row.applicantId && row.applicantId === currentUser
    },
    handleAudit(row, result) {
      this.auditForm = { documentId: row.documentId, result, comment: '', score: 1 }
      this.auditDialogVisible = true
    },
    getRowComment(row) {
      return row?.comment ?? row?.Comment ?? ''
    },
    handleShowComment(comment) {
      this.commentDialogText = comment || ''
      this.commentDialogVisible = true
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
          this.getList()
        } else {
          this.$message.error(res.msg || '审核失败')
        }
      }).finally(() => {
        this.auditLoading = false
      })
    },
    handleWithdraw(row) {
      this.$confirm('确定撤回该文档吗？撤回后会记录审核流程，文档状态将变为「已撤回」，可重新提交审核。', '提示', {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
      }).then(() => {
        documentWithdraw(row.documentId).then(res => {
          if (res && res.code === 200) {
            this.$message.success('撤回成功')
            this.getList()
          } else {
            this.$message.error(res.msg || '撤回失败')
          }
        })
      })
    },
    handleResubmit(row) {
      const knowId = row.knowledgeId
      const docId = row.documentId
      if (!knowId || !docId) {
        this.$message.warning('无法获取知识库或文档信息，请从知识库文档列表操作')
        return
      }
      const dt = (row.docType || '').toLowerCase()
      // 与文档列表页一致：TEXT 进编辑页；其它类型打开重新上传
      if (dt === 'text') {
        this.$router.push({
          path: '/knowledgeBaseManagement/addEditPage',
          query: { type: 'edit', id: docId, resubmit: '1' }
        })
        return
      }
      const q = {
        knowledgeId: knowId,
        documentId: docId,
        openResubmit: '1'
      }
      if (row.knowledgeParentId != null && row.knowledgeParentId !== '') {
        q.parentId = row.knowledgeParentId
      }
      this.$router.push({
        path: '/knowledgeBaseManagement/allKnowledgePage',
        query: q
      })
    },
    handleFlow(row) {
      if (!row.documentId) return
      this.flowDialogVisible = true
      this.flowList = []
      this.flowLoading = true
      documentFlow(row.documentId).then(res => {
        if (res && res.code === 200 && res.data) {
          this.flowList = Array.isArray(res.data) ? res.data : []
        } else {
          this.$modal.msgError(res?.msg || '加载流程失败')
        }
      }).catch(() => this.$modal.msgError('加载流程失败')).finally(() => {
        this.flowLoading = false
      })
    },
    flowDialogClose() {
      this.flowList = []
    },
    getFlowNodeText(nodeType, nodeStatus) {
      const typeMap = { submit: '提交审核', approve: '审核', resubmit: '重新提交', withdraw: '撤回', edit: '编辑', delete: '删除' }
      const statusMap = { pass: '通过', reject: '驳回', pending: '待审核', withdrawn: '已撤回', edited: '已编辑' }
      if (nodeType === 'approve' && nodeStatus) {
        return statusMap[nodeStatus] || nodeStatus
      }
      return typeMap[nodeType] || nodeType || '—'
    },
    getFlowNodeTagType(nodeType, nodeStatus) {
      if (nodeStatus === 'pass') return 'success'
      if (nodeStatus === 'reject') return 'danger'
      if (nodeStatus === 'withdrawn') return 'info'
      if (nodeStatus === 'pending') return 'warning'
      return 'info'
    },
    /** 流程时间线上可点击加载快照的节点（含删除申请） */
    hasFlowSnapshot(node) {
      return node && node.id && ['submit', 'resubmit', 'edit', 'delete'].includes(node.nodeType)
    },
    /** 参与「版本对比」的上一版/最新版（不含 delete 单点快照） */
    isContentSnapshotNode(node) {
      return node && ['submit', 'resubmit', 'edit'].includes(node.nodeType)
    },
    flowSnapshotHintText(nodeType) {
      const map = {
        edit: '点击查看编辑内容',
        delete: '点击查看删除申请内容',
        submit: '点击查看提交内容',
        resubmit: '点击查看提交内容'
      }
      return map[nodeType] || '点击查看提交内容'
    },
    /** 从流程列表末尾向前查找指定类型的节点 */
    findLastFlowNodeByType(flowList, nodeType) {
      if (!Array.isArray(flowList) || !nodeType) return null
      for (let i = flowList.length - 1; i >= 0; i--) {
        if (flowList[i].nodeType === nodeType) return flowList[i]
      }
      return null
    },
    /**
     * 从快照解析附件：优先 attachments（TEXT 等多带此项）；为空时再尝试源文件路径字段（非 TEXT 预览场景）
     */
    buildFlowSnapshotFileList(data) {
      if (!data) return []
      const fromAttachments = this.parseAttachments(data.attachments)
      if (fromAttachments.length) return fromAttachments
      const raw =
        data.originalFilePath ||
        data.filePath ||
        data.sourceFile ||
        data.uploadPath ||
        (typeof data.fileName === 'string' && /[\\/]/.test(data.fileName) ? data.fileName : null)
      if (raw != null && String(raw).trim()) {
        const p = String(raw).trim()
        const baseName =
          data.originalFilename ||
          data.originalFileName ||
          p.split(/[/\\]/).pop() ||
          '源文件'
        const fileName = p.startsWith('http') ? p : (p.startsWith('/') ? p : '/' + p)
        return [{ name: String(baseName), fileName }]
      }
      return []
    },
    openFlowSnapshotPreviewInNewTab() {
      const url = this.flowSnapshotIframeSrc
      if (!url) {
        this.$message.info('无预览地址')
        return
      }
      window.open(url, '_blank', 'noopener,noreferrer')
    },
    /** 可选拉取当前文档详情：文档已删时不弹全局错误（对比兜底用） */
    fetchDocDetailOptional(documentId) {
      if (!documentId) return Promise.resolve(null)
      return docDetail(documentId, { skipErrorHandler: true })
        .then(r => (r && r.code === 200 && r.data) ? r.data : null)
        .catch(() => null)
    },
    /**
     * 加载流程节点内容到单栏「文件内容」弹窗。
     * 只用流程快照，不请求当前文档详情——文档删除后仍可查看审核当时内容，且不会弹「文档不存在」。
     */
    loadFlowSnapshotIntoDialog(node) {
      const flowId = node && node.id
      if (!flowId) {
        this.$modal.msgError('暂无文件内容')
        return Promise.resolve(false)
      }
      this.clearFlowOfficePreview()
      return documentFlowSnapshot(flowId).then(res => {
        if (!(res && res.code === 200 && res.data)) {
          this.$modal.msgError('暂无文件内容')
          return false
        }
        const data = res.data
        this.flowSnapshotData = {
          title: data.title || '',
          tags: this.parseTags(data.tags),
          htmlPath: data.htmlPath || '',
          docType: data.docType || '',
          chunks: data.chunks,
          fileList: this.buildFlowSnapshotFileList(data),
          previewStatus: data.previewStatus != null ? String(data.previewStatus) : '',
          previewError: data.previewError || ''
        }
        this.flowSnapshotEditorKey++
        this.$nextTick(() => this.maybeLoadFlowOfficePreview())
        return true
      })
    },
    handleFlowNodeClick(node) {
      if (!node.id) return
      this.flowSnapshotVisible = true
      this.flowSnapshotLoading = true
      this.clearFlowOfficePreview()
      this.flowSnapshotData = { title: '', tags: [], htmlPath: '', docType: '', fileList: [], previewStatus: '', previewError: '' }
      this.loadFlowSnapshotIntoDialog(node)
        .catch(() => this.$modal.msgError('加载文件内容失败'))
        .finally(() => {
          this.flowSnapshotLoading = false
        })
    },
    onFlowSnapshotDialogClose() {
      this.flowSnapshotVisible = false
      this.clearFlowOfficePreview()
    },
    clearFlowOfficePreview() {
      this.flowOfficePreviewSrc = null
      this.flowOfficePreviewLoading = false
      this.flowOfficePreviewError = ''
    },
    normalizeStoragePathForRequest(path) {
      if (!path || typeof path !== 'string') return ''
      const p = path.trim()
      if (!p) return ''
      return p.startsWith('/') ? p : '/' + p
    },
    maybeLoadFlowOfficePreview() {
      if (!this.showFlowVueOfficePreview) return
      const path = this.flowSnapshotSourcePath
      if (!path) return
      this.loadFlowOfficePreview(path)
    },
    async loadFlowOfficePreview(storagePath) {
      this.flowOfficePreviewLoading = true
      this.flowOfficePreviewSrc = null
      this.flowOfficePreviewError = ''
      try {
        const raw = String(storagePath || '').trim()
        if (/^https?:\/\//i.test(raw)) {
          const token = getToken()
          const headers = {}
          if (token) headers.Authorization = 'Bearer ' + token
          const res = await fetch(raw, { method: 'GET', headers, credentials: 'include' })
          if (!res.ok) throw new Error(`HTTP ${res.status}`)
          const buf = await res.arrayBuffer()
          if (!buf || buf.byteLength === 0) throw new Error('文件内容为空')
          this.flowOfficePreviewSrc = buf
          return
        }
        const buf = await request({
          url: this.normalizeStoragePathForRequest(raw),
          method: 'get',
          responseType: 'arraybuffer',
          timeout: 120000
        })
        if (!buf || !(buf instanceof ArrayBuffer) || buf.byteLength === 0) {
          throw new Error('文件内容为空')
        }
        this.flowOfficePreviewSrc = buf
      } catch (e) {
        this.flowOfficePreviewSrc = null
        this.flowOfficePreviewError =
          (e && e.message) || (typeof e === 'string' ? e : '') || '无法加载预览，请下载源文件查看'
      } finally {
        this.flowOfficePreviewLoading = false
      }
    },
    parseTags(tagsStr) {
      if (!tagsStr) return []
      try {
        if (typeof tagsStr === 'string' && tagsStr.startsWith('[') && tagsStr.endsWith(']')) {
          return JSON.parse(tagsStr)
        }
        if (Array.isArray(tagsStr)) return tagsStr
        return []
      } catch {
        return []
      }
    },
    parseAttachments(attachments) {
      if (!attachments) return []
      if (Array.isArray(attachments)) {
        return attachments.map((a, i) => ({
          name: (typeof a === 'object' && a.name) ? a.name : (a.fileName ? a.fileName.split(/[/\\]/).pop() : `文件${i + 1}`),
          fileName: typeof a === 'object' ? (a.fileName || a.url || a.filePath || '') : String(a)
        })).filter(f => f.fileName)
      }
      const paths = String(attachments).split(';').map(p => p.trim()).filter(p => p)
      return paths.map((p, index) => ({
        name: p.split(/[/\\]/).pop() || `文件${index + 1}`,
        fileName: p
      }))
    },
    handleDownloadAttachment(file) {
      if (file.fileName) {
        const url = (process.env.VUE_APP_BASE_API || '') + (file.fileName.startsWith('/') ? file.fileName : '/' + file.fileName)
        const link = document.createElement('a')
        link.href = url
        link.target = '_blank'
        link.download = file.name
        document.body.appendChild(link)
        link.click()
        document.body.removeChild(link)
      }
    },
    compareDialogClose() {
      this.teardownComparePreviewIframes()
      this.compareShowTextDiff = false
      this.compareDiffVisualMode = 'ribbon'
      this.compareFileDiffShow = false
      this.compareFileDiffLoading = false
      this.compareFileDiffError = ''
      this.compareFileDiffResult = null
      this.compareLeft = this.emptyComparePanel('上一版', '—')
      this.compareRight = this.emptyComparePanel('最新版', '—')
    },
    teardownComparePreviewIframes() {
      if (this._compareIframeExpandTimers && this._compareIframeExpandTimers.length) {
        this._compareIframeExpandTimers.forEach(id => clearTimeout(id))
      }
      this._compareIframeExpandTimers = []
      ;['compareIframeLeft', 'compareIframeRight'].forEach(refName => {
        const el = this.$refs[refName]
        if (el && el.style) {
          el.style.height = ''
          el.style.overflow = ''
        }
        if (el) el.removeAttribute('scrolling')
      })
    },
    /** 同源 HTML 预览：按内容撑满 iframe 高度，由外层 compare-body 统一滚动，两侧一起动 */
    expandCompareIframeToContent(iframe, retry = 0) {
      if (!iframe || !this.compareVisible) return
      if (iframe.classList && iframe.classList.contains('compare-pane-iframe--fill')) {
        return
      }
      try {
        const doc = iframe.contentDocument
        if (!doc || !doc.body) return
        const h = Math.max(
          doc.documentElement.scrollHeight || 0,
          doc.body.scrollHeight || 0,
          doc.documentElement.offsetHeight || 0
        )
        if (h < 80 && retry < 8) {
          if (!this._compareIframeExpandTimers) this._compareIframeExpandTimers = []
          this._compareIframeExpandTimers.push(setTimeout(() => {
            this.expandCompareIframeToContent(iframe, retry + 1)
          }, 150))
          return
        }
        if (h >= 80) {
          iframe.style.height = `${Math.min(h + 32, 60000)}px`
          iframe.style.overflow = 'hidden'
          iframe.setAttribute('scrolling', 'no')
        }
      } catch (e) {
        /* 跨域或 PDF 插件：无法读高度，保留样式默认高度与内部滚动 */
      }
    },
    onComparePreviewIframeLoad() {
      if (!this.compareVisible || this.compareIsText) return
      this.$nextTick(() => {
        const left = this.$refs.compareIframeLeft
        const right = this.$refs.compareIframeRight
        if (left) this.expandCompareIframeToContent(left, 0)
        if (right) this.expandCompareIframeToContent(right, 0)
      })
    },
    emptyComparePanel(label, emptyHint) {
      return {
        empty: true,
        label,
        emptyHint,
        title: '',
        tags: [],
        docType: '',
        htmlPath: '',
        contentFormatted: '',
        fileList: [],
        previewStatus: '',
        previewError: ''
      }
    },
    /** 非 TEXT：pending/failed 不挂 iframe；无 previewStatus 时与同列有 htmlPath 的旧数据兼容 */
    panelShowsHtmlIframe(panel) {
      if (!panel || panel.empty) return false
      if (String(panel.docType || '').toLowerCase() === 'text') return false
      const ps = String(panel.previewStatus || '').toLowerCase().trim()
      if (ps === 'failed' || ps === 'pending') return false
      const hp = panel.htmlPath
      return !!(hp && String(hp).trim())
    },
    panelPreviewIsPending(panel) {
      if (!panel || panel.empty || String(panel.docType || '').toLowerCase() === 'text') return false
      return String(panel.previewStatus || '').toLowerCase().trim() === 'pending'
    },
    panelPreviewIsFailed(panel) {
      if (!panel || panel.empty || String(panel.docType || '').toLowerCase() === 'text') return false
      return String(panel.previewStatus || '').toLowerCase().trim() === 'failed'
    },
    normalizeSnapshotPayload(data) {
      const tags = this.parseTags(data?.tags)
      let contentFormatted = (data?.chunks && data.chunks[0]) ? data.chunks[0].contentFormatted : ''
      const contentPlain = (data?.chunks && data.chunks[0]) ? data.chunks[0].contentPlain : ''
      if (contentFormatted) {
        contentFormatted = contentFormatted.replace(/<\s+/g, '<').replace(/\s+>/g, '>')
      } else if (contentPlain) {
        contentFormatted = contentPlain
      }
      const fileList = this.buildFlowSnapshotFileList(data)
      return {
        title: data?.title || '',
        tags,
        docType: data?.docType || '',
        htmlPath: data?.htmlPath || '',
        contentFormatted: contentFormatted || '',
        fileList,
        previewStatus: data?.previewStatus != null ? String(data.previewStatus) : '',
        previewError: data?.previewError || ''
      }
    },
    buildComparePanel(node, data, sidePrefix) {
      const base = this.normalizeSnapshotPayload(data)
      const label = node
        ? `${sidePrefix} · ${this.parseTime(node.createTime)} · ${this.getFlowNodeText(node.nodeType, node.nodeStatus)}`
        : sidePrefix
      return { empty: false, label, emptyHint: '', ...base }
    },
    compareIframeSrc(htmlPath) {
      if (htmlPath == null || htmlPath === '') return ''
      const s = String(htmlPath).trim()
      if (!s) return ''
      const base = process.env.VUE_APP_BASE_API || ''
      const path = s.startsWith('/') ? s : '/' + s
      return base + path
    },
    openComparePreviewInNewTab(htmlPath) {
      const url = this.compareIframeSrc(htmlPath)
      if (!url) {
        this.$message.info('无预览地址')
        return
      }
      window.open(url, '_blank', 'noopener,noreferrer')
    },
    /** 色条/色块始终占位，避免切换「原预览/文本对比」时工具栏行高变化 */
    compareDiffModeGroupVisibilityStyle(kind) {
      const visible =
        kind === 'file'
          ? this.compareFileDiffShow && !!this.compareFileDiffResult
          : this.compareShowTextDiff && !!this.compareDiffSides
      return {
        visibility: visible ? 'visible' : 'hidden',
        pointerEvents: visible ? 'auto' : 'none'
      }
    },
    /** 拉取预览 URL 响应体（需与前端同源或带 Cookie，且返回 HTML/文本） */
    async fetchPreviewPageHtml(htmlPath) {
      const url = this.compareIframeSrc(htmlPath)
      if (!url) throw new Error('预览地址为空')
      const headers = {}
      const token = getToken()
      if (token) headers['Authorization'] = 'Bearer ' + token
      const res = await fetch(url, { headers, credentials: 'include' })
      if (!res.ok) throw new Error(`加载预览失败（${res.status}）`)
      const ct = (res.headers.get('content-type') || '').toLowerCase()
      let text = await res.text()
      const MAX_FETCH = 600000
      if (text.length > MAX_FETCH) {
        text = text.slice(0, MAX_FETCH)
      }
      const head = (text || '').slice(0, 1200).trim()
      const lower = head.toLowerCase()
      const looksHtml =
        ct.includes('text/html') ||
        ct.includes('text/plain') ||
        lower.startsWith('<!doctype') ||
        lower.startsWith('<html') ||
        (lower.includes('<body') && lower.includes('</')) ||
        (lower.includes('<div') && lower.includes('</'))
      if (!looksHtml) {
        throw new Error('该预览不是可解析的网页（如直链 PDF 二进制），无法抽取文本对比')
      }
      return text
    },
    async loadCompareFileDiff() {
      if (!this.compareCanHtmlPreviewDiff) return
      this.compareFileDiffLoading = true
      this.compareFileDiffError = ''
      this.compareFileDiffResult = null
      try {
        const [leftRaw, rightRaw] = await Promise.all([
          this.fetchPreviewPageHtml(this.compareLeft.htmlPath),
          this.fetchPreviewPageHtml(this.compareRight.htmlPath)
        ])
        const leftPlain = htmlToPlainForDiff(stripPreviewPageHtmlForTextDiff(leftRaw))
        const rightPlain = htmlToPlainForDiff(stripPreviewPageHtmlForTextDiff(rightRaw))
        this.compareFileDiffResult = buildSideBySidePlainDiff(leftPlain, rightPlain)
      } catch (e) {
        this.compareFileDiffError = (e && e.message) ? e.message : '无法完成预览页文本对比'
        this.compareFileDiffResult = null
      } finally {
        this.compareFileDiffLoading = false
      }
    },
    loadFlowSnapshotData(node) {
      if (!node || !node.id) return Promise.resolve(null)
      return documentFlowSnapshot(node.id).then(res =>
        (res && res.code === 200 && res.data) ? res.data : null
      )
    },
    /** 其它操作类型：沿用「最近两次内容快照」双栏对比 */
    fillCompareLegacy(row, list) {
      const snapNodes = list.filter(n => this.isContentSnapshotNode(n))
      const prevNode = snapNodes.length >= 2 ? snapNodes[snapNodes.length - 2] : null
      const latestNode = snapNodes.length >= 1 ? snapNodes[snapNodes.length - 1] : null
      const applyFallbackRight = () => {
        return this.fetchDocDetailOptional(row.documentId).then(d => {
          if (d) {
            const payload = this.normalizeSnapshotPayload(d)
            this.compareRight = {
              empty: false,
              label: '最新版 · 当前文档',
              emptyHint: '',
              ...payload
            }
            this.compareEditorKeyRight++
          } else {
            this.compareRight = this.emptyComparePanel('最新版', '文档已删除或暂无内容，请查看流程节点快照')
          }
        })
      }
      return Promise.all([this.loadFlowSnapshotData(prevNode), this.loadFlowSnapshotData(latestNode)]).then(([prevData, latestData]) => {
        if (latestData && latestNode) {
          this.compareRight = this.buildComparePanel(latestNode, latestData, '最新版')
          this.compareEditorKeyRight++
          if (prevData && prevNode) {
            this.compareLeft = this.buildComparePanel(prevNode, prevData, '上一版')
            this.compareEditorKeyLeft++
          } else {
            this.compareLeft = this.emptyComparePanel('上一版', '暂无更早提交快照')
          }
          return
        }
        return applyFallbackRight().then(() => {
          if (prevData && prevNode) {
            this.compareLeft = this.buildComparePanel(prevNode, prevData, '上一版')
            this.compareEditorKeyLeft++
          } else {
            this.compareLeft = this.emptyComparePanel('上一版', '暂无流程快照')
          }
        })
      })
    },
    /** 编辑：左侧为上一版内容快照，若无则正式文档；右侧为本次编辑快照 */
    fillCompareForEdit(row, list) {
      let editIdx = -1
      let editNode = null
      for (let i = list.length - 1; i >= 0; i--) {
        if (list[i].nodeType === 'edit') {
          editNode = list[i]
          editIdx = i
          break
        }
      }
      if (!editNode) {
        return this.fillCompareLegacy(row, list)
      }
      let prevNode = null
      for (let i = editIdx - 1; i >= 0; i--) {
        const t = list[i].nodeType
        if (['submit', 'resubmit', 'edit'].includes(t)) {
          prevNode = list[i]
          break
        }
      }
      const applyFallbackRight = () => {
        return this.fetchDocDetailOptional(row.documentId).then(d => {
          if (d) {
            const payload = this.normalizeSnapshotPayload(d)
            this.compareRight = {
              empty: false,
              label: '最新版 · 当前文档',
              emptyHint: '',
              ...payload
            }
            this.compareEditorKeyRight++
          } else {
            this.compareRight = this.emptyComparePanel('最新版', '文档已删除或暂无内容，请查看流程节点快照')
          }
        })
      }
      const leftPromise = prevNode
        ? this.loadFlowSnapshotData(prevNode)
        : this.fetchDocDetailOptional(row.documentId).then(d =>
          d ? this.normalizeSnapshotPayload(d) : null
        )
      return Promise.all([leftPromise, this.loadFlowSnapshotData(editNode)]).then(([leftPayload, editData]) => {
        if (editData) {
          this.compareRight = this.buildComparePanel(editNode, editData, '当前编辑')
          this.compareEditorKeyRight++
          if (prevNode) {
            if (leftPayload) {
              this.compareLeft = this.buildComparePanel(prevNode, leftPayload, '上一版')
              this.compareEditorKeyLeft++
            } else {
              this.compareLeft = this.emptyComparePanel('上一版', '无法加载上一版快照')
            }
          } else if (leftPayload) {
            this.compareLeft = {
              empty: false,
              label: '正式文档 · 当前库中内容',
              emptyHint: '',
              ...leftPayload
            }
            this.compareEditorKeyLeft++
          } else {
            this.compareLeft = this.emptyComparePanel('正式文档', '文档已删除或暂无内容')
          }
          return
        }
        return applyFallbackRight().then(() => {
          if (prevNode && leftPayload) {
            this.compareLeft = this.buildComparePanel(prevNode, leftPayload, '上一版')
            this.compareEditorKeyLeft++
          } else if (!prevNode && leftPayload) {
            this.compareLeft = {
              empty: false,
              label: '正式文档 · 当前库中内容',
              emptyHint: '',
              ...leftPayload
            }
            this.compareEditorKeyLeft++
          } else {
            this.compareLeft = this.emptyComparePanel('上一版', '暂无流程快照')
          }
        })
      })
    },
    /**
     * 点击文档名称：
     * - 删除 / 新增（submit、resubmit、add）：仅打开当前单栏快照
     * - 编辑：双栏对比，优先上一版内容快照，无则左侧为正式文档
     * - 其它：最近两次内容快照双栏对比
     */
    handleView(row) {
      if (row.documentStatus === 'deleted' || !row.documentId) {
        this.$message.info('该文档已撤回或不存在，无法查看')
        return
      }
      this.teardownComparePreviewIframes()
      this.compareShowTextDiff = false
      this.compareFileDiffShow = false
      this.compareFileDiffLoading = false
      this.compareFileDiffError = ''
      this.compareFileDiffResult = null
      this.compareIsText = (row.docType || '').toLowerCase() === 'text'

      const op = (row.operation || '').toLowerCase()
      const singleViewOps = ['delete', 'submit', 'resubmit', 'add']
      const isSingleView = singleViewOps.includes(op)
      const flowTypeForSingle = op === 'add' ? 'submit' : op

      if (isSingleView) {
        this.compareVisible = false
        this.flowSnapshotVisible = true
        this.flowSnapshotLoading = true
        this.flowSnapshotData = { title: '', tags: [], htmlPath: '', docType: '', fileList: [], previewStatus: '', previewError: '' }
        documentFlow(row.documentId)
          .then(flowRes => {
            const list = (flowRes && flowRes.code === 200 && Array.isArray(flowRes.data)) ? flowRes.data : []
            const node = this.findLastFlowNodeByType(list, flowTypeForSingle)
            if (!node) {
              this.flowSnapshotVisible = false
              this.$message.warning('未找到对应流程内容')
              return
            }
            return this.loadFlowSnapshotIntoDialog(node)
              .then(ok => {
                if (!ok) this.flowSnapshotVisible = false
              })
              .catch(() => {
                this.flowSnapshotVisible = false
                this.$modal.msgError('加载文件内容失败')
              })
          })
          .catch(() => {
            this.flowSnapshotVisible = false
            this.$modal.msgError('加载流程失败')
          })
          .finally(() => {
            this.flowSnapshotLoading = false
          })
        return
      }

      this.compareVisible = true
      this.compareLoading = true
      this.compareLeft = this.emptyComparePanel('上一版', '加载中…')
      this.compareRight = this.emptyComparePanel('最新版', '加载中…')

      const applyFallbackRight = () => {
        return this.fetchDocDetailOptional(row.documentId).then(d => {
          if (d) {
            const payload = this.normalizeSnapshotPayload(d)
            this.compareRight = {
              empty: false,
              label: '最新版 · 当前文档',
              emptyHint: '',
              ...payload
            }
            this.compareEditorKeyRight++
          } else {
            this.compareRight = this.emptyComparePanel('最新版', '文档已删除或暂无内容，请查看流程节点快照')
          }
        })
      }

      documentFlow(row.documentId)
        .then(flowRes => {
          const list = (flowRes && flowRes.code === 200 && Array.isArray(flowRes.data)) ? flowRes.data : []
          if (op === 'edit') {
            return this.fillCompareForEdit(row, list)
          }
          return this.fillCompareLegacy(row, list)
        })
        .catch(() => applyFallbackRight().then(() => {
          this.compareLeft = this.emptyComparePanel('上一版', '暂无流程快照')
        }))
        .finally(() => {
          this.compareLoading = false
          this.$nextTick(() => {
            this.patchComparePanelsFileListFromDoc(row.documentId).then(() =>
              this.patchCompareRightLivePreviewFromDoc(row.documentId)
            )
          })
        })
    },
    /** 右侧为「当前文档」兜底时：用 docDetail 覆盖实时预览；双历史快照右侧保持节点快照 */
    patchCompareRightLivePreviewFromDoc(documentId) {
      if (!documentId || !this.compareVisible || this.compareIsText) return Promise.resolve()
      if (!this.compareRight || this.compareRight.empty) return Promise.resolve()
      if (String(this.compareRight.docType || '').toLowerCase() === 'text') return Promise.resolve()
      const label = this.compareRight.label || ''
      if (!label.includes('当前文档')) return Promise.resolve()
      return this.fetchDocDetailOptional(documentId).then(d => {
        if (!d) return
        this.$set(this.compareRight, 'htmlPath', d.htmlPath || '')
        this.$set(this.compareRight, 'previewStatus', d.previewStatus != null ? String(d.previewStatus) : '')
        this.$set(this.compareRight, 'previewError', d.previewError || '')
      })
    },
    /** 旧流程快照 JSON 未含 filePath 时，用当前文档详情补全非 TEXT 侧下载列表 */
    patchComparePanelsFileListFromDoc(documentId) {
      if (!documentId || !this.compareVisible) return Promise.resolve()
      const tryOne = (panel) => {
        if (!panel || panel.empty) return Promise.resolve()
        if (String(panel.docType || '').toLowerCase() === 'text') return Promise.resolve()
        if (panel.fileList && panel.fileList.length) return Promise.resolve()
        return this.fetchDocDetailOptional(documentId).then(d => {
          if (!d) return
          const fl = this.buildFlowSnapshotFileList(d)
          if (fl.length) this.$set(panel, 'fileList', fl)
        })
      }
      return Promise.all([tryOne(this.compareLeft), tryOne(this.compareRight)])
    }
  }
}
</script>

<style lang="scss" scoped>
/* 按字典管理页风格：背景平铺，四周边距一致 */
.audit-record-page.app-container {
  margin: 20px;
  padding: 20px;
  height: calc(100vh - 90px);
  box-sizing: border-box;
  overflow: hidden;
  background: #fff;
  display: flex;
  flex-direction: column;
}

.audit-record-page {
  ::v-deep .el-form {
    flex-shrink: 0;
  }
}

/* PC：搜索/重置与其它筛选项同行；窄屏：独占一行，工具栏靠右 */
.search-actions {
  ::v-deep .el-form-item__content {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 8px;

    .top-right-btn {
      float: none;
      margin-left: auto;
    }
  }
}

@media (max-width: 768px) {
  .search-actions {
    display: block !important;
    width: 100% !important;
    margin-left: 0 !important;

    ::v-deep .el-form-item__content {
      display: flex !important;
      align-items: center;
      width: 100%;
      margin-left: 0 !important;

      .top-right-btn {
        margin-left: auto;
      }
    }
  }
}

/* 对比弹窗：固定高度，加载态与内容态同高，避免跳动 */
.compare-dialog.text-preview-dialog {
  ::v-deep .el-dialog {
    margin-top: 8vh !important;
    margin-bottom: 2vh;
  }
  ::v-deep .el-dialog__body {
    height: 68vh !important;
    max-height: 68vh !important;
    overflow: hidden;
    padding: 12px 20px 4px !important;
    display: flex;
    flex-direction: column;
    min-height: 0;
    box-sizing: border-box;
  }
  .compare-dialog-loading {
    flex: 1 1 auto;
    min-height: 0;
    height: 100%;
    margin: 0;
    padding: 0;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    box-sizing: border-box;
  }
}
/* 非 TEXT：加宽容器，预览区固定高度 */
.compare-dialog.compare-dialog--file-mode.text-preview-dialog {
  ::v-deep .el-dialog {
    max-width: 1100px;
    width: 86% !important;
  }
  ::v-deep .el-dialog__body {
    height: 68vh !important;
    max-height: 68vh !important;
    padding: 10px 12px 4px !important;
  }
  .compare-body {
    gap: 10px;
  }
  .compare-pane {
    padding: 10px;
  }
  .compare-pane-head {
    margin-bottom: 8px;
    .preview-card.title-card {
      padding: 14px 16px;
    }
  }
}
.compare-open-full-btn {
  padding: 0 6px !important;
  font-size: 12px;
  color: #409eff;
}
/* 仅此处滚动：左右两栏同步；滚动条隐藏（仍可滚轮/触控滑动） */
.compare-body {
  flex: 1;
  min-height: 0;
  overflow-x: hidden;
  overflow-y: auto;
  display: flex;
  gap: 16px;
  align-items: stretch;
  min-height: 200px;
  scrollbar-width: none; /* Firefox */
  -ms-overflow-style: none; /* IE / 旧 Edge */
  &::-webkit-scrollbar {
    display: none; /* Chrome / Safari / 新版 Edge */
    width: 0;
    height: 0;
  }
}
.compare-pane {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  border: 1px solid #ebeef5;
  border-radius: 8px;
  padding: 12px;
  background: #fafbfc;
}
.compare-pane-title {
  font-size: 13px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 10px;
  padding-bottom: 8px;
  border-bottom: 1px solid #ebeef5;
  flex-shrink: 0;
}
/* 版本信息 + 文件名称（标题）/关键词：随外层滚动时置顶不滚走 */
.compare-pane-head {
  position: sticky;
  top: 0;
  z-index: 6;
  margin: -2px -2px 12px;
  padding: 8px 10px 12px;
  background: #fafbfc;
  border-radius: 8px 8px 0 0;
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.06);
  .compare-pane-title {
    margin-top: 0;
    margin-bottom: 10px;
  }
  .preview-card.title-card {
    margin-bottom: 0;
  }
}
.compare-pane-empty {
  color: #909399;
  font-size: 13px;
  text-align: center;
  padding: 48px 12px;
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
}
.compare-pane-iframe {
  width: 100%;
  display: block;
  min-height: 360px;
  height: 66vh; /* 跨域/PDF 等无法撑高时的回退；同源 HTML onload 后会改为内容高度 */
  max-height: none;
  overflow: hidden;
  border: none;
  border-radius: 6px;
  background: #fff;
}
/* 对比弹窗内：固定视区高度，iframe 内滚动，与文本对比同高，避免切换撑高 el-dialog */
.compare-preview-swap {
  position: relative;
  flex-shrink: 0;
}
.compare-preview-swap-layer {
  position: absolute;
  left: 0;
  right: 0;
  top: 0;
  bottom: 0;
  display: flex;
  flex-direction: column;
  min-height: 0;
}
.compare-preview-swap .compare-pane-iframe--fill {
  width: 100%;
  height: 100%;
  min-height: 0 !important;
  max-height: 100% !important;
  flex: 1 1 auto;
  border: none;
  border-radius: 6px;
  background: #fff;
}
.compare-file-diff-status--in-swap {
  flex: 1 1 auto;
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 0;
  padding: 12px;
  margin: 0;
}
.compare-file-diff-error--in-swap {
  flex: 1 1 auto;
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 0;
  margin: 0 !important;
  overflow: auto;
  text-align: center;
}
.compare-file-diff-pane--in-swap {
  margin-bottom: 0 !important;
}
.compare-title-card {
  .article-title {
    font-size: 16px;
  }
}
/* 由外层 compare-body 统一滚动，不再限制编辑器外框高度以免出现第二根竖向滚动条 */
.compare-editor-card .editor-wrapper {
  max-height: none;
}
.compare-body-label-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px 16px;
  min-height: 40px;
  .el-switch {
    margin-left: 4px;
  }
  .compare-preview-view-toggle {
    margin-left: 4px;
  }
}
.compare-diff-hint {
  font-size: 12px;
  font-weight: normal;
}
/* 纯文本差异：与对侧联动；高度由 compareTextDiffBoxStyle 与 Editor 一致 */
.compare-diff-mode-group {
  margin-left: 8px;
  vertical-align: middle;
}
.compare-file-diff-status {
  padding: 10px 0;
  color: #909399;
  font-size: 13px;
  i {
    margin-right: 6px;
  }
}
.compare-file-diff-error {
  padding: 10px 12px;
  margin-bottom: 10px;
  font-size: 13px;
  color: #f56c6c;
  background: #fef0f0;
  border-radius: 6px;
  border: 1px solid #fde2e2;
}
.compare-file-diff-pane {
  margin-bottom: 12px;
}
/* v-html 插入的节点无 scoped data-v，必须用 ::v-deep 才能命中 .diff-text-* */
.compare-diff-plain {
  background: #fff;
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  padding: 16px;
  line-height: 1.65;
  font-size: 14px;
  color: #303133;
  word-break: break-word;
  ::v-deep .diff-text-muted {
    color: #c0c4cc;
    font-size: 13px;
  }
  &[data-diff-mode='ribbon'] {
    ::v-deep .diff-text-del {
      display: inline;
      box-decoration-break: clone;
      -webkit-box-decoration-break: clone;
      border-left: 3px solid #f56c6c;
      padding: 1px 4px 1px 8px;
      margin: 0 1px;
      background: rgba(245, 108, 108, 0.1);
      text-decoration: line-through;
      text-decoration-color: rgba(245, 108, 108, 0.75);
      color: #606266;
      border-radius: 0 3px 3px 0;
    }
    ::v-deep .diff-text-ins {
      display: inline;
      box-decoration-break: clone;
      -webkit-box-decoration-break: clone;
      border-left: 3px solid #67c23a;
      padding: 1px 4px 1px 8px;
      margin: 0 1px;
      background: rgba(103, 194, 58, 0.12);
      border-radius: 0 3px 3px 0;
    }
  }
  &[data-diff-mode='fill'] {
    ::v-deep .diff-text-del {
      background: rgba(245, 108, 108, 0.38);
      text-decoration: line-through;
      border-radius: 2px;
      padding: 0 3px;
    }
    ::v-deep .diff-text-ins {
      background: rgba(103, 194, 58, 0.38);
      border-radius: 2px;
      padding: 0 3px;
    }
  }
}
.compare-iframe-card .content-label {
  font-size: 13px;
  font-weight: 500;
  color: #606266;
  margin-bottom: 8px;
}
.compare-no-preview,
.compare-no-html-card {
  padding: 16px 20px;
}
.compare-no-html-body {
  font-size: 14px;
  line-height: 1.6;
}
.compare-no-html-body .flow-snapshot-download-row {
  margin-top: 12px;
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.compare-preview-error-text,
.flow-snapshot-preview-error {
  margin-top: 8px;
  color: #f56c6c;
  font-size: 13px;
  word-break: break-word;
}

.text-preview-dialog {
  ::v-deep .el-dialog__header {
    padding: 0;
    margin: 0;
  }
  ::v-deep .el-dialog__body {
    padding: 0 24px 20px;
    max-height: 70vh;
    overflow-y: auto;
  }
  ::v-deep .el-dialog__footer {
    padding: 12px 24px 20px;
    border-top: 1px solid #ebeef5;
  }
  .text-preview-header {
    padding: 20px 24px;
    font-size: 16px;
    font-weight: 600;
    color: #303133;
    border-bottom: 1px solid #ebeef5;
  }
  .text-preview-loading {
    padding: 60px 24px;
    text-align: center;
    color: #909399;
    font-size: 14px;
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 12px;
    i {
      font-size: 28px;
    }
  }
  .text-preview-content {
    padding-top: 20px;
  }
  .preview-card {
    margin-bottom: 20px;
    padding: 20px;
    background: #fafbfc;
    border-radius: 8px;
    border: 1px solid #ebeef5;
    &:last-child {
      margin-bottom: 0;
    }
  }
  .title-card {
    background: linear-gradient(135deg, #f8fafc 0%, #f1f5f9 100%);
    padding: 24px;
    .title-keyword-row {
      display: flex;
      align-items: center;
      gap: 16px;
      flex-wrap: wrap;
    }
    .article-title {
      margin: 0;
      font-size: 18px;
      font-weight: 600;
      color: #1e293b;
      line-height: 1.5;
      letter-spacing: 0.3px;
    }
    .keyword-row {
      display: flex;
      flex-wrap: wrap;
      gap: 10px;
    }
    .keyword-pill {
      display: inline-flex;
      align-items: center;
      padding: 4px 14px;
      font-size: 13px;
      color: #409eff;
      background: rgba(64, 158, 255, 0.08);
      border: 1px solid rgba(64, 158, 255, 0.3);
      border-radius: 20px;
    }
  }
  .content-card,
  .attachment-card {
    .content-label {
      font-size: 13px;
      font-weight: 500;
      color: #606266;
      margin-bottom: 12px;
    }
  }
  .content-card .editor-wrapper {
    background: #fff;
    border: 1px solid #e4e7ed;
    border-radius: 6px;
    overflow: hidden;
    min-height: 200px;
    max-height: 360px;
    display: flex;
    flex-direction: column;
    ::v-deep .ql-toolbar {
      display: none;
    }
    ::v-deep .ql-container {
      border: none;
      overflow-y: auto;
      flex: 1;
      min-height: 0;
    }
    ::v-deep .ql-editor {
      padding: 16px;
    }
  }
  .file-list {
    display: flex;
    flex-wrap: wrap;
    gap: 10px;
  }
  .attachment-empty {
    color: #909399;
    font-size: 13px;
  }
  .file-item {
    display: inline-flex;
    align-items: center;
    padding: 8px 14px;
    background: #fff;
    border: 1px solid #e4e7ed;
    border-radius: 6px;
    cursor: pointer;
    font-size: 13px;
    transition: all 0.2s;
    &:hover {
      border-color: #409eff;
      background: #ecf5ff;
      .file-name {
        color: #409eff;
      }
    }
    .el-icon-document {
      color: #909399;
      margin-right: 8px;
      font-size: 16px;
    }
    .file-name {
      max-width: 220px;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
      color: #606266;
    }
    .download-icon {
      margin-left: 10px;
      color: #67c23a;
      font-size: 14px;
    }
  }
}

.reject-btn {
  color: #f56c6c;
  &:hover {
    color: #f78989;
  }
}

.text-muted {
  color: #909399;
}

.tabs-wrapper {
  margin: 4px 0 12px;
  flex-shrink: 0;
}

.audit-result-tabs {
  display: flex;
  align-items: center;
  width: 100%;
  gap: 2px;
  height: 36px;
  padding: 3px;
  box-sizing: border-box;
  background: #f5f7fa;
  border: 1px solid #e4e7ed;
  border-radius: 4px;
}

.audit-result-tab {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  flex: 1;
  min-width: 0;
  height: 100%;
  padding: 0 10px;
  border: none;
  border-radius: 2px;
  background: transparent;
  color: #606266;
  font-size: 13px;
  line-height: 1;
  cursor: pointer;
  transition: color 0.15s ease, background 0.15s ease;

  &__icon {
    font-size: 14px;
    color: inherit;
  }

  &__label {
    font-weight: 400;
  }

  &:hover:not(.is-active) {
    color: #409eff;
  }

  &.is-active {
    background: #fff;
    color: #409eff;
    font-weight: 500;
    box-shadow: 0 1px 2px rgba(0, 0, 0, 0.04);

    .audit-result-tab__label {
      font-weight: 500;
    }
  }
}

.batch-audit-bar {
  margin-bottom: 10px;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  flex-shrink: 0;
}
.batch-audit-hint {
  font-size: 13px;
  color: #606266;
}

.table-wrapper {
  flex: 1 1 auto;
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;

  /* 去掉表格底部伪边框，避免分页上方出现分隔线 */
  ::v-deep .el-table::before,
  ::v-deep .el-table::after {
    display: none;
  }

  /* 表体可滚动，滚动条隐藏（滚轮/触控仍可用） */
  ::v-deep .el-table__body-wrapper,
  ::v-deep .el-table__fixed-body-wrapper {
    scrollbar-width: none;
    -ms-overflow-style: none;

    &::-webkit-scrollbar {
      display: none;
      width: 0;
      height: 0;
    }
  }
}

.pagination-wrap {
  flex-shrink: 0;
  padding: 16px 0;
  display: flex;
  justify-content: flex-end;
  border-top: none;
}

.comment-content {
  white-space: pre-wrap;
  word-break: break-word;
  line-height: 1.6;
  max-height: 300px;
  overflow-y: auto;
}

.flow-dialog-body {
  height: 60vh;
  max-height: 60vh;
  overflow-y: auto;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
}
.flow-loading,
.flow-empty {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px;
  text-align: center;
  color: #909399;
  font-size: 14px;
  box-sizing: border-box;
}
.flow-node-card {
  transition: all 0.2s;
  &.flow-node-clickable {
    cursor: pointer;
    &:hover {
      border-color: #409eff;
      background: #f0f9ff;
    }
  }
}
.flow-node-header {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 4px;
}
.flow-node-operator {
  font-size: 13px;
  color: #606266;
}
.flow-node-comment {
  font-size: 12px;
  color: #909399;
  margin-top: 6px;
  line-height: 1.5;
}
.flow-node-hint {
  font-size: 12px;
  color: #409eff;
  margin-top: 6px;
  i { margin-right: 4px; }
}
.flow-snapshot-preview-toolbar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px 12px;
  margin-bottom: 10px;
}
.flow-snapshot-title-card {
  padding: 16px 18px !important;
  .article-title {
    font-size: 17px;
  }
}
.flow-snapshot-editor-wrap {
  min-height: 200px;
}
.flow-snapshot-attachment-card {
  flex-shrink: 0;
}
.flow-snapshot-office-wrap {
  width: 100%;
  box-sizing: border-box;
  overflow: auto; // 内容超宽时可左右滑动，避免被裁切后看不到/滑不到
  background: #f5f7fa;
  border-radius: 6px;
  padding: 12px;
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
.flow-snapshot-office-loading {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 240px;
  color: #909399;
  font-size: 14px;
  i { margin-right: 8px; }
}
.flow-snapshot-office-src {
  width: 100%;
  min-width: 0; // 允许内部内容收缩到容器宽度，配合上方图片自适应，避免窄屏被撑出/裁切
}
.flow-snapshot-image-wrap {
  width: 100%;
  max-height: 70vh;
  overflow: auto;
  text-align: center;
  background: #f5f7fa;
  border-radius: 6px;
  padding: 12px;
}
.flow-snapshot-image {
  max-width: 100%;
  height: auto;
}

.name-cell {
  display: flex;
  align-items: center;
  cursor: pointer;
  &:hover .title-text {
    color: #409eff;
  }
  .op-tag {
    margin-right: 8px;
    padding: 0 6px;
    font-size: 12px;
    border-radius: 2px;
    flex-shrink: 0;
  }
  .op-tag-submit, .op-tag-resubmit {
    color: #409eff;
    background: #ecf5ff;
  }
  .op-tag-edit {
    color: #67c23a;
    background: #f0f9eb;
  }
  .op-tag-delete {
    color: #f56c6c;
    background: #fef0f0;
  }
  .op-tag-approve, .op-tag-withdraw {
    color: #606266;
    background: #f0f2f5;
  }
  .doc-icon {
    margin-right: 8px;
    width: 20px;
    height: 20px;
    flex-shrink: 0;
  }
  .title-text {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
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

<style lang="scss">
/* 文件内容弹窗 custom-class 挂 body，非 scoped */
.flow-dialog.el-dialog {
  margin-top: 8vh !important;
}
.flow-dialog .el-dialog__body {
  padding-top: 12px;
  padding-bottom: 16px;
}
.flow-snapshot-dialog--wide.el-dialog {
  margin-top: 8vh !important;
  max-width: 960px !important;
}
.flow-snapshot-dialog--wide .el-dialog__body {
  height: 68vh !important;
  max-height: 68vh !important;
  overflow-y: auto;
  padding: 10px 18px 8px !important;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
}
.flow-snapshot-dialog--wide .flow-snapshot-dialog-loading {
  flex: 1 1 auto;
  min-height: 0;
  height: 100%;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  box-sizing: border-box;
}
.flow-snapshot-dialog--wide .flow-snapshot-content {
  flex: 1 1 auto;
  min-height: 0;
}
.flow-snapshot-dialog--wide .flow-snapshot-office-wrap,
.flow-snapshot-dialog--wide .flow-snapshot-iframe {
  height: 420px !important;
  min-height: 420px !important;
  max-height: 420px !important;
  overflow: auto;
}
</style>
