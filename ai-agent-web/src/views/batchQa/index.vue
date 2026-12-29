<template>
  <div class="batch-qa-container">
    <el-row type="flex" :gutter="16" class="batch-qa-main-row">
      <el-col :span="10" class="batch-qa-col">
        <div class="section-card batch-qa-card">
          <div class="section-header batch-qa-task-list-head">
            <h3>任务列表</h3>
            <div class="batch-qa-task-filter">
              <el-input
                v-model="taskQuery.name"
                placeholder="名称筛选"
                clearable
                size="small"
                @clear="onTaskNameSearch"
                @keyup.enter.native="onTaskNameSearch"
              />
              <el-button size="small" icon="el-icon-search" @click="onTaskNameSearch">查询</el-button>
            </div>
            <div class="section-header-actions">
              <el-button type="primary" size="small" icon="el-icon-plus" @click="openCreate">新建任务</el-button>
            </div>
          </div>
          <div ref="taskTableWrap" class="batch-qa-table-wrap">
            <el-table
              ref="taskTable"
              v-loading="tasksLoading"
              :data="tasks"
              size="small"
              stripe
              highlight-current-row
              class="batch-qa-table"
              :height="taskTableHeight"
              @current-change="onTaskRow"
            >
              <el-table-column prop="id" label="ID" width="70" align="center" />
              <el-table-column prop="name" label="名称" min-width="100" show-overflow-tooltip />
              <el-table-column prop="questionCount" label="题数" width="72" align="center" />
              <el-table-column label="更新时间" width="158" align="center" show-overflow-tooltip>
                <template slot-scope="scope">
                  {{ scope.row.updateTime || scope.row.update_time || '—' }}
                </template>
              </el-table-column>
              <el-table-column label="操作" width="196" align="center" fixed="right">
                <template slot-scope="scope">
                  <el-button type="text" size="small" icon="el-icon-video-play" @click.stop="runTask(scope.row)">执行</el-button>
                  <el-button type="text" size="small" icon="el-icon-edit" @click.stop="openEdit(scope.row)">编辑</el-button>
                  <el-button type="text" size="small" icon="el-icon-delete" class="batch-qa-btn-danger" @click.stop="deleteTask(scope.row)">删除</el-button>
                </template>
              </el-table-column>
            </el-table>
          </div>
          <el-pagination
            class="batch-qa-pagination"
            background
            small
            layout="total, sizes, prev, pager, next"
            :current-page="taskQuery.pageNum"
            :page-size="taskQuery.pageSize"
            :page-sizes="[10, 20, 50, 100]"
            :total="taskTotal"
            @current-change="onTaskPageChange"
            @size-change="onTaskSizeChange"
          />
        </div>
      </el-col>
      <el-col :span="14" class="batch-qa-col">
        <div class="section-card batch-qa-card">
          <div class="section-header">
            <h3>
              执行记录
              <small v-if="selectedTask" class="section-header__sub">任务 #{{ selectedTask.id }}</small>
              <small v-else class="section-header__sub section-header__sub--muted">请在左侧选择任务</small>
            </h3>
            <el-button
              size="small"
              icon="el-icon-refresh"
              :loading="runsLoading"
              :disabled="!selectedTask"
              @click="loadRuns"
            >刷新</el-button>
          </div>
          <div ref="runsTableWrap" class="batch-qa-table-wrap">
            <el-table
              ref="runsTable"
              :data="runs"
              v-loading="runsLoading"
              size="small"
              stripe
              class="batch-qa-table"
              :height="runsTableHeight"
              @selection-change="onRunsSelection"
            >
              <el-table-column type="selection" width="48" align="center" />
              <el-table-column prop="id" label="运行 ID" width="88" align="center" />
              <el-table-column prop="chatModelNames" label="对话模型" min-width="140" align="center" show-overflow-tooltip />
              <el-table-column label="状态" min-width="118" align="center">
                <template slot-scope="scope">
                  <div class="batch-qa-run-status">
                    <el-tag :type="runStatusTagType(scope.row.status)" size="mini" effect="plain" class="batch-qa-status-tag">
                      {{ runStatusLabel(scope.row.status) }}
                    </el-tag>
                  </div>
                </template>
              </el-table-column>
              <el-table-column label="进度" min-width="132" align="center">
                <template slot-scope="scope">
                  <div class="batch-qa-run-progress-cell">
                    <span class="batch-qa-run-progress-text">{{ runDoneCount(scope.row) }} / {{ runTotalItems(scope.row) }}</span>
                    <el-progress
                      v-if="scope.row.status === 'running' || scope.row.status === 'queued'"
                      :percentage="runProgressPercent(scope.row)"
                      :show-text="false"
                      :stroke-width="5"
                      class="batch-qa-run-progress-bar"
                    />
                  </div>
                </template>
              </el-table-column>
              <el-table-column label="已评分 / 总数" width="130" align="center">
                <template slot-scope="scope">
                  <span>{{ runRatedProgressText(scope.row) }}</span>
                </template>
              </el-table-column>
              <el-table-column prop="createTime" label="创建时间" width="168" align="center" />
              <el-table-column label="操作" min-width="360" align="center" fixed="right">
                <template slot-scope="scope">
                  <el-button type="text" size="small" @click="openRun(scope.row)">明细</el-button>
                  <el-button type="text" size="small" @click="exportLongOne(scope.row)">长表</el-button>
                  <el-button type="text" size="small" @click="exportWideOne(scope.row)">宽表</el-button>
                  <el-button
                    type="text"
                    size="small"
                    class="batch-qa-btn-danger"
                    :disabled="scope.row.status !== 'running' && scope.row.status !== 'queued'"
                    @click="cancelRun(scope.row)"
                  >终止</el-button>
                  <el-button
                    type="text"
                    size="small"
                    :disabled="!canRetryFailed(scope.row)"
                    @click="retryFailed(scope.row)"
                  >重试失败</el-button>
                  <el-button
                    type="text"
                    size="small"
                    class="batch-qa-btn-danger"
                    :disabled="scope.row.status === 'running' || scope.row.status === 'queued'"
                    @click="deleteRun(scope.row)"
                  >删除</el-button>
                </template>
              </el-table-column>
            </el-table>
          </div>
          <div class="batch-qa-card-footer batch-qa-runs-toolbar">
            <div class="batch-qa-merge-bar">
              <el-button type="success" plain size="small" icon="el-icon-s-data" :disabled="mergeRunIds.length < 2" @click="openCompareRating">对比评分</el-button>
              <el-button type="primary" plain size="small" icon="el-icon-download" :disabled="mergeRunIds.length < 2" @click="exportMerged">合并导出（长表）</el-button>
              <el-button type="primary" plain size="small" icon="el-icon-download" :disabled="mergeRunIds.length < 2" @click="exportMergedWide">合并宽表</el-button>
            </div>
            <el-pagination
              class="batch-qa-pagination batch-qa-pagination--runs-inline"
              background
              small
              layout="total, sizes, prev, pager, next"
              :disabled="!selectedTask"
              :current-page="runsQuery.pageNum"
              :page-size="runsQuery.pageSize"
              :page-sizes="[10, 20, 50, 100]"
              :total="runsTotal"
              @current-change="onRunsPageChange"
              @size-change="onRunsSizeChange"
            />
          </div>
        </div>
      </el-col>
    </el-row>

    <el-drawer :title="runDrawerTitle" :visible.sync="runDrawer" size="70%" append-to-body custom-class="batch-qa-drawer" @close="onDrawerClose">
      <div class="batch-qa-drawer-body">
        <div class="batch-qa-drawer-toolbar">
          <p class="batch-qa-drawer-tip">每 {{ pollIntervalMs / 1000 }} 秒自动刷新进行中记录；可手动刷新本页明细。</p>
          <el-button size="small" type="primary" plain icon="el-icon-star-off" :disabled="!currentRunId || !itemsTotal" @click="openRatingFlow">评分反馈</el-button>
          <el-button size="small" icon="el-icon-refresh" :loading="itemsLoading" :disabled="!currentRunId" @click="onRefreshDrawerItems">刷新明细</el-button>
        </div>
        <div v-if="selectedTask" class="batch-qa-rating-stats-wrap batch-qa-drawer-rating-stats">
          <div v-if="taskRatingStatsLoading" class="batch-qa-stats-loading">
            <i class="el-icon-loading"></i>
            <span>评分统计加载中…</span>
          </div>
          <div v-else-if="taskRatingStatsFetchFailed" class="batch-qa-stats-fallback muted">评分统计加载失败，请稍后重试</div>
          <template v-else-if="taskRatingStats">
            <div class="batch-qa-stats-help-row">
              <div class="batch-qa-stats-help-card batch-qa-stats-help-card--compact">
                <h4 class="batch-qa-stats-help-title">说明</h4>
                <p class="batch-qa-stats-help-body">
                  统计<strong>当前本次执行记录</strong>内已保存人工评分的明细（随切换明细或刷新而更新）。分档：6 分以下不满意，6～8 分满意，9～10 分特别满意。
                </p>
              </div>
            </div>
            <div class="batch-qa-score-charts-row">
              <div v-if="hasBatchTaskScoreData" class="batch-qa-score-chart-section">
                <div class="batch-qa-score-chart-header">
                  <span class="batch-qa-score-chart-title">总打分分布</span>
                  <span class="batch-qa-score-chart-hint">共 {{ batchTaskScoreTotal }} 条</span>
                </div>
                <div class="batch-qa-score-chart-wrap">
                  <div ref="batchQaDrawerScoreChartTotal" class="batch-qa-score-chart" />
                  <div class="batch-qa-score-legend">
                    <div class="legend-item"><span class="dot below6"></span>6 分以下（不满意）：{{ taskRatingStats.total.below6 }} ({{ batchTaskPctBelow6 }})</div>
                    <div class="legend-item"><span class="dot range6to8"></span>6–8 分（满意）：{{ taskRatingStats.total.range6to8 }} ({{ batchTaskPct6to8 }})</div>
                    <div class="legend-item"><span class="dot range9to10"></span>9–10 分（特别满意）：{{ taskRatingStats.total.range9to10 }} ({{ batchTaskPct9to10 }})</div>
                  </div>
                </div>
              </div>
              <div v-else class="batch-qa-score-chart-section batch-qa-score-chart-empty">
                <div class="batch-qa-score-chart-header"><span class="batch-qa-score-chart-title">总打分分布</span></div>
                <div class="batch-qa-score-empty-inline"><span>暂无已评分数据</span></div>
              </div>
              <div v-if="hasBatchTaskWebScoreData" class="batch-qa-score-chart-section">
                <div class="batch-qa-score-chart-header">
                  <span class="batch-qa-score-chart-title">联网评分分布</span>
                  <span class="batch-qa-score-chart-hint">共 {{ batchTaskWebTotal }} 条</span>
                </div>
                <div class="batch-qa-score-chart-wrap">
                  <div ref="batchQaDrawerScoreChartWeb" class="batch-qa-score-chart" />
                  <div class="batch-qa-score-legend">
                    <div class="legend-item"><span class="dot below6"></span>6 分以下：{{ taskRatingStats.webSearchScore.below6 }} ({{ batchTaskWebPctBelow6 }})</div>
                    <div class="legend-item"><span class="dot range6to8"></span>6–8 分：{{ taskRatingStats.webSearchScore.range6to8 }} ({{ batchTaskWebPct6to8 }})</div>
                    <div class="legend-item"><span class="dot range9to10"></span>9–10 分：{{ taskRatingStats.webSearchScore.range9to10 }} ({{ batchTaskWebPct9to10 }})</div>
                  </div>
                </div>
              </div>
              <div v-else class="batch-qa-score-chart-section batch-qa-score-chart-empty">
                <div class="batch-qa-score-chart-header"><span class="batch-qa-score-chart-title">联网评分分布</span></div>
                <div class="batch-qa-score-empty-inline"><span>暂无数据</span></div>
              </div>
              <div v-if="hasBatchTaskKbScoreData" class="batch-qa-score-chart-section">
                <div class="batch-qa-score-chart-header">
                  <span class="batch-qa-score-chart-title">知识库评分分布</span>
                  <span class="batch-qa-score-chart-hint">共 {{ batchTaskKbTotal }} 条</span>
                </div>
                <div class="batch-qa-score-chart-wrap">
                  <div ref="batchQaDrawerScoreChartKb" class="batch-qa-score-chart" />
                  <div class="batch-qa-score-legend">
                    <div class="legend-item"><span class="dot below6"></span>6 分以下：{{ taskRatingStats.knowledgeBaseScore.below6 }} ({{ batchTaskKbPctBelow6 }})</div>
                    <div class="legend-item"><span class="dot range6to8"></span>6–8 分：{{ taskRatingStats.knowledgeBaseScore.range6to8 }} ({{ batchTaskKbPct6to8 }})</div>
                    <div class="legend-item"><span class="dot range9to10"></span>9–10 分：{{ taskRatingStats.knowledgeBaseScore.range9to10 }} ({{ batchTaskKbPct9to10 }})</div>
                  </div>
                </div>
              </div>
              <div v-else class="batch-qa-score-chart-section batch-qa-score-chart-empty">
                <div class="batch-qa-score-chart-header"><span class="batch-qa-score-chart-title">知识库评分分布</span></div>
                <div class="batch-qa-score-empty-inline"><span>暂无数据</span></div>
              </div>
            </div>
          </template>
        </div>
        <el-table :data="runItems" v-loading="itemsLoading" size="small" stripe class="batch-qa-table" max-height="520">
          <el-table-column prop="seq" label="#" width="50" />
          <el-table-column prop="variantIdx" label="臂" width="50" />
          <el-table-column prop="model" label="模型" width="120" show-overflow-tooltip />
          <el-table-column label="状态" width="100" align="center">
            <template slot-scope="scope">
              <el-tag :type="itemStatusTagType(scope.row.status)" size="mini" effect="plain">
                {{ itemStatusLabel(scope.row.status) }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="评分" width="118" align="center">
            <template slot-scope="scope">
              <template v-if="itemRatingTier(scope.row)">
                <el-tag :type="itemRatingTier(scope.row).tagType" size="mini" effect="plain">
                  {{ itemRatingScore(scope.row) }} 分 · {{ itemRatingTier(scope.row).label }}
                </el-tag>
              </template>
              <span v-else class="batch-qa-rating-empty">—</span>
            </template>
          </el-table-column>
          <el-table-column prop="question" label="问题" min-width="160" show-overflow-tooltip />
          <el-table-column prop="answer" label="答案" min-width="220" show-overflow-tooltip />
          <el-table-column label="操作" width="100" align="center" fixed="right">
            <template slot-scope="scope">
              <el-button type="text" size="small" @click="openRatingForItem(scope.row)">
                {{ itemHasRating(scope.row) ? '重新评分' : '评分' }}
              </el-button>
            </template>
          </el-table-column>
        </el-table>
        <div class="batch-qa-drawer-pagination">
          <el-pagination
            background
            small
            layout="total, sizes, prev, pager, next"
            :disabled="!currentRunId"
            :current-page="itemsQuery.pageNum"
            :page-size="itemsQuery.pageSize"
            :page-sizes="[10, 20, 50, 100]"
            :total="itemsTotal"
            @current-change="onItemsPageChange"
            @size-change="onItemsSizeChange"
          />
        </div>
      </div>
    </el-drawer>

    <el-dialog
      :title="ratingDialogTitle"
      :visible.sync="ratingDialogVisible"
      width="720px"
      append-to-body
      custom-class="batch-qa-rating-dialog"
      :close-on-click-modal="false"
      @closed="onRatingDialogClosed"
    >
      <div v-if="ratingCurrentItem" class="batch-qa-rating-body">
        <p class="batch-qa-rating-progress">{{ ratingProgressHint }}</p>
        <div class="batch-qa-rating-block">
          <div class="batch-qa-rating-label">问题</div>
          <div class="batch-qa-rating-md markdown-body">
            <MarkdownPreview :key="'q-' + ratingCurrentItem.id" :content="ratingQuestionMd" mermaid-lazy-mode="echo" />
          </div>
        </div>
        <div class="batch-qa-rating-block">
          <div class="batch-qa-rating-label">回答</div>
          <template v-if="ratingThinkParts.length">
            <div class="batch-qa-think">
              <div class="batch-qa-think-header" @click="ratingThinkExpanded = !ratingThinkExpanded">
                <span>思考过程</span>
                <i :class="ratingThinkExpanded ? 'el-icon-arrow-up' : 'el-icon-arrow-down'" />
              </div>
              <div v-show="ratingThinkExpanded" class="batch-qa-think-body markdown-body">
                <MarkdownPreview
                  v-for="(part, pi) in ratingThinkParts"
                  :key="'think-' + ratingCurrentItem.id + '-' + pi"
                  :content="part"
                  mermaid-lazy-mode="echo"
                />
              </div>
            </div>
          </template>
          <div v-if="ratingMainAnswerMd" class="batch-qa-rating-md markdown-body">
            <MarkdownPreview :key="'a-' + ratingCurrentItem.id" :content="ratingMainAnswerMd" mermaid-lazy-mode="echo" />
          </div>
          <div v-if="ratingItemReferences.length" class="batch-qa-ref-cards">
            <div class="batch-qa-ref-cards-header" @click="ratingRefsExpanded = !ratingRefsExpanded">
              <div class="batch-qa-ref-cards-title-text">
                <i class="el-icon-document" />
                <span>参考来源</span>
                <span class="batch-qa-ref-cards-count">（{{ ratingItemReferences.length }}）</span>
              </div>
              <i :class="ratingRefsExpanded ? 'el-icon-arrow-up' : 'el-icon-arrow-down'" />
            </div>
            <div v-show="ratingRefsExpanded" class="batch-qa-ref-cards-list">
              <div
                v-for="(ref, idx) in ratingItemReferences"
                :key="'batch-ref-' + ratingCurrentItem.id + '-' + idx"
                class="batch-qa-ref-card-item"
                :title="ref.documentName || ref.document_name || ref.title || '来源'"
                @click="onBatchRatingRefCardClick(ref)"
              >
                <span class="batch-qa-ref-card-num">{{ idx + 1 }}</span>
                <span class="batch-qa-ref-card-title">
                  {{ ref.documentName || ref.document_name || ref.title || '来源' }}
                </span>
                <el-tag v-if="isBatchRatingRefWeb(ref)" type="info" size="mini" effect="plain" class="batch-qa-ref-tag">联网</el-tag>
              </div>
            </div>
          </div>
          <div
            v-if="!ratingMainAnswerMd && !ratingThinkParts.length && !ratingItemReferences.length"
            class="batch-qa-rating-empty-answer"
          >（无答案内容）</div>
        </div>
        <el-form label-width="72px" size="small" class="batch-qa-rating-form">
          <el-form-item label="评分" required>
            <p class="batch-qa-score-hint">1～10 分：6 分以下为<span class="batch-qa-tier-warn">不满意</span>，6～8 分为<span class="batch-qa-tier-info">满意</span>，9～10 分为<span class="batch-qa-tier-ok">特别满意</span>（与试运营强反馈一致）</p>
            <div class="batch-qa-score-select">
              <span
                v-for="n in 10"
                :key="'batch-qa-sc-' + n"
                class="batch-qa-score-num"
                :class="{ active: ratingForm.score === n }"
                @click="ratingForm.score = n"
              >{{ n }}</span>
            </div>
            <p v-if="ratingForm.score != null" class="batch-qa-rating-tier-line">
              当前选择：<el-tag :type="itemRatingTierByScore(ratingForm.score).tagType" size="mini">{{ itemRatingTierByScore(ratingForm.score).label }}</el-tag>
            </p>
          </el-form-item>
          <el-form-item label="反馈原因" label-width="92px" :required="isDissatisfiedScore(ratingForm.score)">
            <el-input
              v-model="ratingForm.comment"
              type="textarea"
              :rows="2"
              maxlength="2000"
              show-word-limit
              :placeholder="isDissatisfiedScore(ratingForm.score) ? '请输入不满意原因（必填）' : '可选'"
            />
          </el-form-item>
        </el-form>
      </div>
      <span slot="footer" class="dialog-footer">
        <el-button size="small" @click="ratingDefer">稍后继续</el-button>
        <el-button type="primary" size="small" :loading="ratingSaving" :disabled="!ratingForm.score" @click="submitRatingAndNext">提交并下一题</el-button>
      </span>
    </el-dialog>

    <el-dialog
      :title="compareRatingDialogTitle"
      :visible.sync="compareDialogVisible"
      width="92%"
      top="3vh"
      append-to-body
      custom-class="batch-qa-compare-dialog"
      :close-on-click-modal="false"
      @closed="onCompareDialogClosed"
    >
      <div v-loading="compareLoading" class="batch-qa-compare-wrap">
        <template v-if="!compareLoading && currentCompareGroup">
          <div class="batch-qa-compare-toolbar">
            <el-button size="small" :disabled="compareQuestionIndex <= 0" @click="comparePrevQuestion">上一题</el-button>
            <span class="batch-qa-compare-progress"
              >第 {{ compareQuestionIndex + 1 }} / {{ compareGroups.length }} 题 · 题目行号 {{ currentCompareGroup.seq }}</span
            >
            <el-button size="small" :disabled="compareQuestionIndex >= compareGroups.length - 1" @click="compareNextQuestion">下一题</el-button>
          </div>
          <el-alert
            v-if="currentCompareGroup.questionMismatch"
            type="warning"
            :closable="false"
            show-icon
            title="提示：所选执行记录中，该行题干文本不完全一致，请人工确认是否为同一题。"
            class="batch-qa-compare-alert"
          />
          <div class="batch-qa-compare-question">
            <div class="batch-qa-rating-label">问题</div>
            <div class="batch-qa-rating-md markdown-body">
              <MarkdownPreview :key="'cq-' + compareQuestionIndex" :content="currentCompareGroup.question || ''" mermaid-lazy-mode="echo" />
            </div>
          </div>
          <div class="batch-qa-compare-grid">
            <div v-for="v in currentCompareGroup.variants" :key="'cv-' + v.id" class="batch-qa-compare-card">
              <div class="batch-qa-compare-card-head">
                <div class="batch-qa-compare-card-title">
                  <span>执行 #{{ v.runId }}</span>
                  <el-tag size="mini" effect="plain" type="info">{{ v.chatModelName || v.model || '—' }}</el-tag>
                  <el-tag size="mini" effect="plain">{{ compareVariantWebLabel(v) }}</el-tag>
                </div>
                <div class="batch-qa-compare-card-meta muted">
                  <span v-if="v.runChatModelNames">本执行：{{ v.runChatModelNames }}</span>
                  <span> · 知识库：{{ kbSnapshotBrief(v.knowledgeSnapshot) }}</span>
                  <span v-if="v.agentUniqueKey"> · {{ v.agentUniqueKey }}</span>
                </div>
                <div v-if="itemRatingTier(v)" class="batch-qa-compare-rated-badge">
                  <el-tag :type="itemRatingTier(v).tagType" size="mini" effect="plain">已评 {{ itemRatingScore(v) }} 分 · {{ itemRatingTier(v).label }}</el-tag>
                </div>
              </div>
              <div class="batch-qa-compare-card-body">
                <template v-if="compareVariantThinkParts(v).length">
                  <div class="batch-qa-think">
                    <div class="batch-qa-think-header" @click="toggleCompareThink(v.id)">
                      <span>思考过程</span>
                      <i :class="compareThinkOpen(v.id) ? 'el-icon-arrow-up' : 'el-icon-arrow-down'" />
                    </div>
                    <div v-show="compareThinkOpen(v.id)" class="batch-qa-think-body markdown-body">
                      <MarkdownPreview
                        v-for="(part, pi) in compareVariantThinkParts(v)"
                        :key="'ct-' + v.id + '-' + pi"
                        :content="part"
                        mermaid-lazy-mode="echo"
                      />
                    </div>
                  </div>
                </template>
                <div v-if="compareVariantMainAnswer(v)" class="batch-qa-rating-md markdown-body">
                  <MarkdownPreview :key="'ca-' + v.id" :content="compareVariantMainAnswer(v)" mermaid-lazy-mode="echo" />
                </div>
                <div v-if="compareVariantRefs(v).length" class="batch-qa-ref-cards">
                  <div class="batch-qa-ref-cards-header" @click="toggleCompareRefs(v.id)">
                    <div class="batch-qa-ref-cards-title-text">
                      <i class="el-icon-document" />
                      <span>参考来源</span>
                      <span class="batch-qa-ref-cards-count">（{{ compareVariantRefs(v).length }}）</span>
                    </div>
                    <i :class="compareRefsOpen(v.id) ? 'el-icon-arrow-up' : 'el-icon-arrow-down'" />
                  </div>
                  <div v-show="compareRefsOpen(v.id)" class="batch-qa-ref-cards-list">
                    <div
                      v-for="(ref, idx) in compareVariantRefs(v)"
                      :key="'cref-' + v.id + '-' + idx"
                      class="batch-qa-ref-card-item"
                      :title="ref.documentName || ref.document_name || ref.title || '来源'"
                      @click="onBatchRatingRefCardClick(ref)"
                    >
                      <span class="batch-qa-ref-card-num">{{ idx + 1 }}</span>
                      <span class="batch-qa-ref-card-title">
                        {{ ref.documentName || ref.document_name || ref.title || "来源" }}
                      </span>
                      <el-tag v-if="isBatchRatingRefWeb(ref)" type="info" size="mini" effect="plain" class="batch-qa-ref-tag">联网</el-tag>
                    </div>
                  </div>
                </div>
                <div v-if="compareVariantEmptyAnswer(v)" class="batch-qa-rating-empty-answer">（无答案内容）</div>
                <p v-if="v.errorMessage" class="batch-qa-compare-error">错误：{{ v.errorMessage }}</p>
              </div>
              <div v-if="compareVariantForms[v.id]" class="batch-qa-compare-card-rating">
                <p class="batch-qa-score-hint batch-qa-compare-score-hint">评分 1～10 分（与单条评分规则一致）</p>
                <div class="batch-qa-score-select">
                  <span
                    v-for="n in 10"
                    :key="'csc-' + v.id + '-' + n"
                    class="batch-qa-score-num"
                    :class="{ active: compareVariantForm(v, 'score') === n }"
                    @click="setCompareVariantScore(v.id, n)"
                  >{{ n }}</span>
                </div>
                <p v-if="compareVariantForm(v, 'score') != null" class="batch-qa-rating-tier-line">
                  当前选择：<el-tag :type="itemRatingTierByScore(compareVariantForm(v, 'score')).tagType" size="mini">{{
                    itemRatingTierByScore(compareVariantForm(v, 'score')).label
                  }}</el-tag>
                </p>
                <el-input
                  v-model="compareVariantForms[v.id].comment"
                  type="textarea"
                  :rows="2"
                  size="small"
                  maxlength="2000"
                  show-word-limit
                  :placeholder="compareVariantCommentPlaceholder(v)"
                  class="batch-qa-compare-comment"
                />
                <el-button type="primary" size="small" :loading="compareSavingId === v.id" :disabled="!compareVariantForm(v, 'score')" @click="submitCompareVariantRating(v)">保存本回答评分</el-button>
              </div>
            </div>
          </div>
        </template>
        <p v-else-if="!compareLoading && !compareGroups.length" class="muted">暂无数据</p>
      </div>
      <span slot="footer" class="dialog-footer">
        <el-button size="small" @click="compareDialogVisible = false">关闭</el-button>
      </span>
    </el-dialog>

    <el-dialog :title="dialogTitle" :visible.sync="dialogVisible" width="680px" append-to-body custom-class="batch-qa-dialog" @close="resetForm">
      <el-form ref="form" :model="form" label-width="110px" size="small">
        <el-form-item label="任务名称">
          <el-input v-model="form.name" maxlength="128" show-word-limit placeholder="可选" />
        </el-form-item>
        <el-form-item label="智能体" required>
          <el-select v-model="form.agentUniqueKey" filterable placeholder="选择智能体" style="width:100%" @change="onAgentSelectByUser">
            <el-option v-for="a in agents" :key="a.uniqueKey" :label="a.name + ' (' + a.uniqueKey + ')'" :value="a.uniqueKey" />
          </el-select>
        </el-form-item>
        <el-form-item label="知识库" required>
          <div class="batch-qa-kb-shell">
            <div v-if="!form.agentUniqueKey" class="batch-qa-kb-placeholder">请先选择智能体</div>
            <div v-else class="batch-qa-kb-inner">
              <div v-if="knowledgeBases.length > 5" class="batch-qa-kb-search">
                <el-input
                  v-model="knowledgeSearchKeyword"
                  placeholder="搜索知识库名称"
                  prefix-icon="el-icon-search"
                  size="small"
                  clearable
                />
              </div>
              <div class="batch-qa-kb-tree-body">
                <el-tree
                  v-if="knowledgeTreeData.length > 0"
                  :key="'batch-kb-' + String(form.agentUniqueKey || '') + '-' + knowledgeBases.length"
                  ref="kbTree"
                  :data="knowledgeTreeData"
                  :props="knowledgeTreeProps"
                  :filter-node-method="filterKnowledgeNode"
                  :indent="20"
                  node-key="id"
                  show-checkbox
                  default-expand-all
                  @check="handleKbTreeCheck"
                >
                  <span slot-scope="{ node, data }" class="batch-qa-kb-tree-node">
                    <i :class="node.childNodes.length ? 'el-icon-folder-opened' : 'el-icon-document'" />
                    <span class="batch-qa-kb-tree-label" :title="data.label">{{ data.label }}</span>
                  </span>
                </el-tree>
                <div v-else class="batch-qa-kb-empty">该智能体暂无可用知识库</div>
              </div>
            </div>
          </div>
        </el-form-item>
        <el-form-item label="联网检索">
          <el-switch v-model="form.enableWebSearch" />
        </el-form-item>
        <el-form-item label="多模型（可选）">
          <el-select v-model="form.modelIds" multiple filterable clearable collapse-tags placeholder="留空则用当前默认 Chat 模型" style="width:100%">
            <el-option v-for="m in chatModels" :key="m.id" :label="m.modelName + ' (id=' + m.id + ')'" :value="m.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="题目列表" required>
          <el-input v-model="form.questionsText" type="textarea" :rows="12" placeholder="每行一题" />
        </el-form-item>
      </el-form>
      <span slot="footer" class="dialog-footer">
        <el-button size="small" @click="dialogVisible = false">取 消</el-button>
        <el-button type="primary" size="small" :loading="saving" @click="submitForm">{{ editingTaskId ? '保 存' : '创 建' }}</el-button>
      </span>
    </el-dialog>
  </div>
</template>

<script>
import { list_agent, chatGetKnowledgeBases } from '@/api/knowledgeBaseManagement'
import { listModel } from '@/api/tool/model'
import {
  batchQaPageTasks,
  batchQaGetTask,
  batchQaCreateTask,
  batchQaUpdateTask,
  batchQaDeleteTask,
  batchQaStartRun,
  batchQaRetryFailed,
  batchQaPageRuns,
  batchQaGetRun,
  batchQaPageItems,
  batchQaPutItemRating,
  batchQaCancelRun,
  batchQaDeleteRun,
  batchQaExportLong,
  batchQaExportWide,
  batchQaExportMergedWide,
  batchQaCompareRating
} from '@/api/batchQa'
import * as echarts from 'echarts'
import MarkdownPreview from '@/components/MarkdownPreview'
import { openEditorInNewTab } from '@/utils/openEditorDocument'
import { stripReferenceAppendicesFromMarkdown } from '@/utils/markdownPreview'
import { Message } from 'element-ui'

export default {
  name: 'BatchQaIndex',
  components: { MarkdownPreview },
  data() {
    return {
      tasks: [],
      tasksLoading: false,
      taskQuery: { pageNum: 1, pageSize: 20, name: '' },
      taskTotal: 0,
      taskTableHeight: 320,
      selectedTask: null,
      runs: [],
      runsLoading: false,
      runsQuery: { pageNum: 1, pageSize: 20 },
      runsTotal: 0,
      runsTableHeight: 280,
      _tableResizeObserver: null,
      _winResizeHandler: null,
      agents: [],
      chatModels: [],
      /** 与聊天页一致：含 parentName / name / id，用于拼二级树 */
      knowledgeBases: [],
      knowledgeSearchKeyword: '',
      /** setCheckedKeys 时暂停 @check 写回；编辑回填期间阻止智能体 change 清空 knowledgeIds */
      knowledgeKeyFromForm: false,
      _batchQaKbHydrating: false,
      knowledgeTreeProps: { label: 'label', children: 'children' },
      dialogVisible: false,
      dialogTitle: '新建批量评测任务',
      editingTaskId: null,
      saving: false,
      form: {
        name: '',
        agentUniqueKey: '',
        knowledgeIds: [],
        enableWebSearch: false,
        modelIds: [],
        questionsText: ''
      },
      runDrawer: false,
      runDrawerTitle: '',
      currentRunId: null,
      runItems: [],
      itemsQuery: { pageNum: 1, pageSize: 20 },
      itemsTotal: 0,
      itemsLoading: false,
      taskRatingStats: null,
      taskRatingStatsLoading: false,
      taskRatingStatsFetchFailed: false,
      drawerBatchTaskScoreChartInst: null,
      drawerBatchTaskScoreChartWebInst: null,
      drawerBatchTaskScoreChartKbInst: null,
      pollTimer: null,
      runsPollTimer: null,
      pollIntervalMs: 3000,
      mergeRunIds: [],
      compareDialogVisible: false,
      compareLoading: false,
      compareGroups: [],
      compareQuestionIndex: 0,
      compareVariantForms: {},
      compareSavingId: null,
      compareThinkExpandedMap: {},
      compareRefsExpandedMap: {},
      ratingDialogVisible: false,
      ratingCurrentItem: null,
      ratingForm: { score: null, comment: '' },
      ratingThinkExpanded: false,
      ratingRefsExpanded: false,
      ratingSaving: false
    }
  },
  computed: {
    batchTaskScoreTotal() {
      if (!this.taskRatingStats || !this.taskRatingStats.total) return 0
      const t = this.taskRatingStats.total
      return (t.below6 || 0) + (t.range6to8 || 0) + (t.range9to10 || 0)
    },
    hasBatchTaskScoreData() {
      return this.batchTaskScoreTotal > 0
    },
    batchTaskPctBelow6() {
      if (!this.taskRatingStats || !this.taskRatingStats.total || !this.batchTaskScoreTotal) return '0%'
      return (((this.taskRatingStats.total.below6 || 0) / this.batchTaskScoreTotal) * 100).toFixed(1) + '%'
    },
    batchTaskPct6to8() {
      if (!this.taskRatingStats || !this.taskRatingStats.total || !this.batchTaskScoreTotal) return '0%'
      return (((this.taskRatingStats.total.range6to8 || 0) / this.batchTaskScoreTotal) * 100).toFixed(1) + '%'
    },
    batchTaskPct9to10() {
      if (!this.taskRatingStats || !this.taskRatingStats.total || !this.batchTaskScoreTotal) return '0%'
      return (((this.taskRatingStats.total.range9to10 || 0) / this.batchTaskScoreTotal) * 100).toFixed(1) + '%'
    },
    batchTaskWebTotal() {
      const ws = this.taskRatingStats && this.taskRatingStats.webSearchScore
      if (!ws) return 0
      return (ws.below6 || 0) + (ws.range6to8 || 0) + (ws.range9to10 || 0)
    },
    hasBatchTaskWebScoreData() {
      return this.batchTaskWebTotal > 0
    },
    batchTaskWebPctBelow6() {
      if (!this.batchTaskWebTotal || !this.taskRatingStats) return '0%'
      const ws = this.taskRatingStats.webSearchScore
      return ws ? (((ws.below6 || 0) / this.batchTaskWebTotal) * 100).toFixed(1) + '%' : '0%'
    },
    batchTaskWebPct6to8() {
      if (!this.batchTaskWebTotal || !this.taskRatingStats) return '0%'
      const ws = this.taskRatingStats.webSearchScore
      return ws ? (((ws.range6to8 || 0) / this.batchTaskWebTotal) * 100).toFixed(1) + '%' : '0%'
    },
    batchTaskWebPct9to10() {
      if (!this.batchTaskWebTotal || !this.taskRatingStats) return '0%'
      const ws = this.taskRatingStats.webSearchScore
      return ws ? (((ws.range9to10 || 0) / this.batchTaskWebTotal) * 100).toFixed(1) + '%' : '0%'
    },
    batchTaskKbTotal() {
      const kb = this.taskRatingStats && this.taskRatingStats.knowledgeBaseScore
      if (!kb) return 0
      return (kb.below6 || 0) + (kb.range6to8 || 0) + (kb.range9to10 || 0)
    },
    hasBatchTaskKbScoreData() {
      return this.batchTaskKbTotal > 0
    },
    batchTaskKbPctBelow6() {
      if (!this.batchTaskKbTotal || !this.taskRatingStats) return '0%'
      const kb = this.taskRatingStats.knowledgeBaseScore
      return kb ? (((kb.below6 || 0) / this.batchTaskKbTotal) * 100).toFixed(1) + '%' : '0%'
    },
    batchTaskKbPct6to8() {
      if (!this.batchTaskKbTotal || !this.taskRatingStats) return '0%'
      const kb = this.taskRatingStats.knowledgeBaseScore
      return kb ? (((kb.range6to8 || 0) / this.batchTaskKbTotal) * 100).toFixed(1) + '%' : '0%'
    },
    batchTaskKbPct9to10() {
      if (!this.batchTaskKbTotal || !this.taskRatingStats) return '0%'
      const kb = this.taskRatingStats.knowledgeBaseScore
      return kb ? (((kb.range9to10 || 0) / this.batchTaskKbTotal) * 100).toFixed(1) + '%' : '0%'
    },
    ratingDialogTitle() {
      return this.currentRunId ? '评分反馈 · 执行 #' + this.currentRunId : '评分反馈'
    },
    ratingQuestionMd() {
      if (!this.ratingCurrentItem) return ''
      return this.ratingCurrentItem.question || ''
    },
    ratingThinkParts() {
      if (!this.ratingCurrentItem) return []
      return this.parseThinkBlocks(this.ratingCurrentItem.answer || '').thinkParts
    },
    ratingMainAnswerMd() {
      if (!this.ratingCurrentItem) return ''
      const main = this.parseThinkBlocks(this.ratingCurrentItem.answer || '').mainContent
      return stripReferenceAppendicesFromMarkdown(main)
    },
    ratingProgressHint() {
      if (!this.ratingCurrentItem) return ''
      const sorted = this.sortRunItems(this.runItems)
      const total = sorted.length
      const idx = Math.max(0, sorted.findIndex((r) => r.id === this.ratingCurrentItem.id)) + 1
      const left = sorted.filter((r) => !this.itemHasRating(r)).length
      return '第 ' + idx + ' / ' + total + ' 条 · 剩余未评 ' + left + ' 条'
    },
    /** 与后端 references_json / referencesJson 一致，用于下方参考来源卡片 */
    ratingItemReferences() {
      return this.getReferencesArrayFromRow(this.ratingCurrentItem)
    },
    compareRatingDialogTitle() {
      const n = this.mergeRunIds.length
      return '对比评分' + (n ? '（' + n + ' 条执行记录）' : '')
    },
    currentCompareGroup() {
      const g = this.compareGroups[this.compareQuestionIndex]
      return g || null
    },
    /** 与 agentChat 相同：一级目录 / 二级目录；无一级时按 parentName 虚拟分组 */
    knowledgeTreeData() {
      const toNodeId = (raw) => {
        if (raw == null) return raw
        return typeof raw === 'string' ? raw : String(raw)
      }
      const list = this.knowledgeBases || []
      const roots = list.filter((kb) => !(kb.parentName || '').trim())
      if (roots.length > 0) {
        return roots.map((r) => {
          const children = list.filter((kb) => (kb.parentName || '').trim() === (r.name || '').trim())
          return {
            id: toNodeId(r.id),
            label: r.name || '',
            description: r.description,
            disabled: false,
            children:
              children.length > 0
                ? children.map((c) => ({
                  id: toNodeId(c.id),
                  label: c.name || '',
                  description: c.description,
                  disabled: false
                }))
                : undefined
          }
        })
      }
      const byParent = {}
      list.forEach((kb) => {
        const p = (kb.parentName || '').trim() || '未分组'
        if (!byParent[p]) byParent[p] = []
        byParent[p].push(kb)
      })
      return Object.entries(byParent).map(([parentName, children]) => ({
        id: 'p-' + parentName,
        label: parentName,
        children: children.map((c) => ({
          id: toNodeId(c.id),
          label: c.name || '',
          description: c.description,
          disabled: false
        }))
      }))
    }
  },
  watch: {
    knowledgeSearchKeyword(val) {
      const tree = this.$refs.kbTree
      if (tree) tree.filter(val || '')
    },
    dialogVisible(val) {
      if (val && this.form.agentUniqueKey && this.knowledgeTreeData.length) {
        this.syncKbTreeChecked()
      }
    }
  },
  created() {
    this.loadAgents()
    this.loadChatModels()
    this.refreshTasks()
  },
  mounted() {
    this._batchQaChartResize = () => {
      ;[this.drawerBatchTaskScoreChartInst, this.drawerBatchTaskScoreChartWebInst, this.drawerBatchTaskScoreChartKbInst].forEach((c) => {
        if (c) try { c.resize() } catch (e) {}
      })
    }
    window.addEventListener('resize', this._batchQaChartResize)
    this.bindTableLayoutObserver()
  },
  beforeDestroy() {
    this.unbindTableLayoutObserver()
    this.clearPoll()
    this.clearRunsPoll()
    if (this._batchQaChartResize) {
      window.removeEventListener('resize', this._batchQaChartResize)
    }
    this.disposeBatchTaskRatingCharts()
  },
  methods: {
    /** 与 runItems 中最新一行对齐，避免列表刷新后仍指向旧对象导致缺字段 */
    pickRunItemRow(rowOrId) {
      const id = rowOrId && typeof rowOrId === 'object' ? rowOrId.id : rowOrId
      if (id == null) return null
      return this.runItems.find((r) => r.id === id) || null
    },
    /** 解析单条明细上的参考文献 JSON（兼容字符串、双重 JSON 字符串、已解析数组） */
    getReferencesArrayFromRow(row) {
      if (!row) return []
      const raw =
        row.referencesJson ??
        row.references_json ??
        row.referencesJSON
      if (raw == null || raw === '') return []
      if (Array.isArray(raw)) return raw
      if (typeof raw === 'object') {
        if (raw.documentId != null || raw.documentName != null || raw.sourceType != null || raw.source_type != null) {
          return [raw]
        }
        return []
      }
      if (typeof raw !== 'string') return []
      let s = raw.trim()
      if (!s) return []
      try {
        let parsed = JSON.parse(s)
        if (Array.isArray(parsed)) return parsed
        if (typeof parsed === 'string') {
          try {
            const p2 = JSON.parse(parsed.trim())
            return Array.isArray(p2) ? p2 : []
          } catch (e2) {
            return []
          }
        }
        if (parsed && typeof parsed === 'object') {
          return [parsed]
        }
        return []
      } catch (e) {
        return []
      }
    },
    isBatchRatingRefWeb(ref) {
      if (!ref) return false
      const st = ref.sourceType || ref.source_type
      return st === 'web'
    },
    onBatchRatingRefCardClick(ref) {
      if (!ref) return
      const st = ref.sourceType || ref.source_type
      const url = ref.url
      if (st === 'web' && url) {
        window.open(url, '_blank')
        return
      }
      const docId = ref.documentId != null && ref.documentId !== '' ? ref.documentId : ref.document_id
      if (docId == null || docId === '') {
        Message.warning('无法打开该来源')
        return
      }
      openEditorInNewTab(this.$router, String(docId))
    },
    runStatusLabel(status) {
      const s = String(status || '').toLowerCase().replace(/-/g, '_')
      const map = {
        queued: '排队中',
        running: '运行中',
        paused: '已暂停',
        succeeded: '已完成',
        success: '已完成',
        partial_failed: '部分失败',
        timeout: '有超时',
        aborted: '已中止',
        failed: '失败'
      }
      return map[s] || (status ? String(status) : '—')
    },
    runStatusTagType(status) {
      const s = String(status || '').toLowerCase().replace(/-/g, '_')
      const map = {
        queued: 'info',
        running: 'warning',
        paused: 'info',
        succeeded: 'success',
        success: 'success',
        partial_failed: 'warning',
        timeout: 'warning',
        aborted: 'danger',
        failed: 'danger'
      }
      return map[s] || 'info'
    },
    runProgressPercent(row) {
      const total = this.runTotalItems(row)
      if (total <= 0) return 0
      const done = Number(row && (row.doneCount ?? row.done_count)) || 0
      return Math.min(100, Math.round((done * 100) / total))
    },
    runCompletedRatingCount(row) {
      if (!row) return 0
      const raw =
        row.completedRatingCount ??
        row.completed_rating_count ??
        row.ratedCount ??
        row.rated_count ??
        row.ratingDoneCount ??
        row.rating_done_count ??
        row.scoredCount ??
        row.scored_count
      const n = Number(raw)
      return Number.isFinite(n) && n >= 0 ? n : 0
    },
    /** 执行记录行上的总条数（兼容后端 snake_case） */
    runTotalItems(row) {
      if (!row) return 0
      const raw =
        row.totalItems ??
        row.total_items ??
        row.itemCount ??
        row.item_count ??
        row.total
      const n = Number(raw)
      return Number.isFinite(n) && n >= 0 ? n : 0
    },
    runDoneCount(row) {
      if (!row) return 0
      const n = Number(row.doneCount ?? row.done_count)
      return Number.isFinite(n) && n >= 0 ? n : 0
    },
    runRatedProgressText(row) {
      if (!row) return '0 / 0'
      const total = this.runTotalItems(row)
      const rated = this.runCompletedRatingCount(row)
      return `${rated} / ${total}`
    },
    itemStatusLabel(status) {
      const s = String(status || '').toLowerCase().replace(/-/g, '_')
      const map = {
        pending: '待处理',
        queued: '排队',
        running: '生成中',
        success: '成功',
        succeeded: '成功',
        failed: '失败',
        fail: '失败',
        timeout: '超时',
        cancelled: '已取消',
        canceled: '已取消'
      }
      return map[s] || (status ? String(status) : '—')
    },
    itemStatusTagType(status) {
      const s = String(status || '').toLowerCase().replace(/-/g, '_')
      const map = {
        pending: 'info',
        queued: 'info',
        running: 'warning',
        success: 'success',
        succeeded: 'success',
        failed: 'danger',
        fail: 'danger',
        timeout: 'warning',
        cancelled: 'info',
        canceled: 'info'
      }
      return map[s] || 'info'
    },
    /** 与智能体聊天页一致的思考标签解析（仅用于评测回显） */
    parseThinkBlocks(content) {
      if (!content || typeof content !== 'string') return { thinkParts: [], mainContent: content || '' }
      const TAG = '(?:redacted_thinking|thinking|think)'
      const regex = new RegExp('<' + TAG + '>([\\s\\S]*?)</' + TAG + '>', 'gi')
      const thinkParts = []
      let mainContent = content
      let match
      while ((match = regex.exec(content)) !== null) {
        thinkParts.push(match[1].trim())
      }
      mainContent = content.replace(regex, '').trim()
      const openTagRegex = new RegExp('<' + TAG + '>', 'i')
      const openCaptureRegex = new RegExp('<' + TAG + '>([\\s\\S]*)', 'i')
      const openIdx = mainContent.search(openTagRegex)
      if (openIdx >= 0) {
        const unclosedMatch = mainContent.match(openCaptureRegex)
        if (unclosedMatch) {
          thinkParts.push(unclosedMatch[1].trim())
          mainContent = mainContent.slice(0, openIdx).trim()
        }
      }
      return { thinkParts, mainContent }
    },
    itemRatingScore(row) {
      if (!row) return null
      const nested =
        row.rating && typeof row.rating === 'object'
          ? row.rating.score ?? row.rating.ratingScore ?? row.rating.rating_score
          : null
      const s =
        nested ??
        row.ratingScore ??
        row.rating_score ??
        row.feedbackScore ??
        row.feedback_score ??
        row.userScore ??
        row.user_score ??
        row.evaluationScore ??
        row.evaluation_score ??
        row.rateScore ??
        row.rate_score ??
        row.manualScore ??
        row.manual_score ??
        row.humanScore ??
        row.human_score ??
        row.score
      if (s != null && s !== '') {
        const n = Number(s)
        if (Number.isFinite(n) && n > 0) return n
      }
      for (const k of Object.keys(row)) {
        const low = k.toLowerCase()
        if (!low.includes('score') && !low.includes('rating')) continue
        if (
          low.includes('token') ||
          low.includes('max') ||
          low.includes('count') ||
          low.includes('relevance') ||
          low.includes('similarity') ||
          low.includes('rerank')
        ) {
          continue
        }
        const v = row[k]
        if (v == null || v === '' || typeof v === 'object') continue
        const n = Number(v)
        if (Number.isFinite(n) && n > 0) return n
      }
      return null
    },
    /** 与表单文案一致：<6 不满意，6～8 满意，9～10 特别满意 */
    itemRatingTierByScore(score) {
      const n = Number(score)
      if (!Number.isFinite(n) || n < 1) return { label: '—', tagType: 'info' }
      if (n < 6) return { label: '不满意', tagType: 'warning' }
      if (n <= 8) return { label: '满意', tagType: 'primary' }
      return { label: '特别满意', tagType: 'success' }
    },
    itemRatingTier(row) {
      const n = this.itemRatingScore(row)
      if (n == null) return null
      return this.itemRatingTierByScore(n)
    },
    isDissatisfiedScore(score) {
      const n = Number(score)
      return Number.isFinite(n) && n >= 1 && n < 6
    },
    normalizeRatingComment(comment) {
      return comment == null ? '' : String(comment).trim()
    },
    itemHasRating(row) {
      return this.itemRatingScore(row) != null
    },
    itemRowEnableWebSearch(row) {
      if (!row) return false
      const v = row.enableWebSearch != null ? row.enableWebSearch : row.enable_web_search
      return v === true || v === 1 || v === '1'
    },
    /** 当前 run 全量明细分档汇总（与后端任务级接口结构一致，便于复用饼图） */
    aggregateRunRatingStatsFromItems(items) {
      const empty = () => ({ below6: 0, range6to8: 0, range9to10: 0 })
      const total = empty()
      const webSearchScore = empty()
      const knowledgeBaseScore = empty()
      const bump = (bucket, score) => {
        if (score < 6) bucket.below6++
        else if (score <= 8) bucket.range6to8++
        else bucket.range9to10++
      }
      for (const row of Array.isArray(items) ? items : []) {
        const sc = this.itemRatingScore(row)
        if (sc == null) continue
        bump(total, sc)
        if (this.itemRowEnableWebSearch(row)) bump(webSearchScore, sc)
        else bump(knowledgeBaseScore, sc)
      }
      return { total, webSearchScore, knowledgeBaseScore }
    },
    sortRunItems(items) {
      const list = Array.isArray(items) ? items.slice() : []
      return list.sort((a, b) => {
        const s1 = Number(a.seq) || 0
        const s2 = Number(b.seq) || 0
        if (s1 !== s2) return s1 - s2
        const v1 = Number(a.variantIdx != null ? a.variantIdx : a.variant_idx) || 0
        const v2 = Number(b.variantIdx != null ? b.variantIdx : b.variant_idx) || 0
        return v1 - v2
      })
    },
    firstUnratedItemSorted(sorted) {
      return sorted.find((r) => !this.itemHasRating(r)) || null
    },
    /** 从行数据回填表单（重新评分或已全部评过后从首条进入） */
    hydrateRatingFormFromRow(row) {
      const sc = this.itemRatingScore(row)
      const c = row != null ? (row.ratingComment != null ? row.ratingComment : row.rating_comment) : null
      this.ratingForm = {
        score: sc != null ? sc : null,
        comment: c != null && String(c).trim() !== '' ? String(c) : ''
      }
    },
    /** 从明细表打开：支持未评与已评后重新提交 */
    openRatingForItem(row) {
      if (!row) return
      if (!this.currentRunId) {
        Message.warning('请先打开执行记录')
        return
      }
      this.ratingCurrentItem = this.pickRunItemRow(row) || row
      if (this.itemHasRating(row)) {
        this.hydrateRatingFormFromRow(row)
      } else {
        this.ratingForm = { score: null, comment: '' }
      }
      this.ratingThinkExpanded = false
      this.ratingRefsExpanded = false
      this.ratingDialogVisible = true
    },
    openRatingFlow() {
      if (!this.currentRunId) {
        Message.warning('请先打开执行记录')
        return
      }
      if (!this.itemsTotal) {
        Message.warning('暂无明细，请先刷新')
        return
      }
      if (!this.runItems.length) {
        Message.warning('当前页无数据，请切换分页或刷新')
        return
      }
      const sorted = this.sortRunItems(this.runItems)
      let next = this.firstUnratedItemSorted(sorted)
      if (!next) {
        next = sorted[0]
        Message.info('均已评分，可从首条修改或点击表格「重新评分」')
      }
      this.ratingCurrentItem = this.pickRunItemRow(next) || next
      if (this.itemHasRating(next)) {
        this.hydrateRatingFormFromRow(next)
      } else {
        this.ratingForm = { score: null, comment: '' }
      }
      this.ratingThinkExpanded = false
      this.ratingRefsExpanded = false
      this.ratingDialogVisible = true
    },
    ratingDefer() {
      this.ratingDialogVisible = false
    },
    onRatingDialogClosed() {
      this.ratingCurrentItem = null
      this.ratingForm = { score: null, comment: '' }
      this.ratingRefsExpanded = false
    },
    async submitRatingAndNext() {
      if (!this.ratingCurrentItem) return
      const sc = Number(this.ratingForm.score)
      if (!Number.isFinite(sc) || sc < 1 || sc > 10) {
        Message.warning('请选择 1～10 分')
        return
      }
      const ratingComment = this.normalizeRatingComment(this.ratingForm.comment)
      if (this.isDissatisfiedScore(sc) && !ratingComment) {
        Message.warning('评分为不满意时，请填写反馈原因')
        return
      }
      const id = this.ratingCurrentItem.id
      this.ratingSaving = true
      try {
        await batchQaPutItemRating(id, {
          ratingScore: sc,
          ratingComment: ratingComment || undefined
        })
        await this.fetchRunItems()
        await this.loadRunRatingStats(this.currentRunId)
        if (this.selectedTask) {
          await this.loadRuns()
        }
        const sorted = this.sortRunItems(this.runItems)
        let next = this.firstUnratedItemSorted(sorted)
        if (next && next.id === id) {
          next = this.firstUnratedItemSorted(sorted.filter((r) => r.id !== id))
        }
        if (!next) {
          const ix = sorted.findIndex((r) => r.id === id)
          next = ix >= 0 && ix < sorted.length - 1 ? sorted[ix + 1] : null
        }
        this.ratingThinkExpanded = false
        if (!next) {
          this.ratingDialogVisible = false
          this.ratingCurrentItem = null
          this.ratingForm = { score: null, comment: '' }
          Message.success('已保存，本批已处理完毕')
        } else {
          const resolved = this.pickRunItemRow(next) || next
          this.ratingCurrentItem = resolved
          if (this.itemHasRating(resolved)) {
            this.hydrateRatingFormFromRow(resolved)
          } else {
            this.ratingForm = { score: null, comment: '' }
          }
        }
      } catch (e) {
        /* 全局拦截 */
      } finally {
        this.ratingSaving = false
      }
    },
    async loadAgents() {
      const res = await list_agent({ pageNum: 1, pageSize: 500 })
      this.agents = res.rows || []
    },
    async loadChatModels() {
      try {
        const res = await listModel({ pageNum: 1, pageSize: 200, modelType: 'chat', status: '1' })
        this.chatModels = res.rows || []
      } catch (e) {
        this.chatModels = []
      }
    },
    /** 解析分页：支持 MyBatis Page（data.records/total）、RuoYi（rows/total）、或纯数组（前端切片） */
    normalizeTaskPage(res) {
      const d = res && res.data
      if (d && typeof d === 'object' && !Array.isArray(d) && Array.isArray(d.records)) {
        const total = d.total != null && d.total !== '' ? Number(d.total) : d.records.length
        return { records: d.records, total }
      }
      if (Array.isArray(d)) {
        const all = d
        const total = all.length
        const start = (this.taskQuery.pageNum - 1) * this.taskQuery.pageSize
        return {
          records: all.slice(start, start + this.taskQuery.pageSize),
          total
        }
      }
      if (res && Array.isArray(res.rows)) {
        const total = res.total != null && res.total !== '' ? Number(res.total) : res.rows.length
        return { records: res.rows, total }
      }
      return { records: [], total: 0 }
    },
    normalizeRunPage(res) {
      const d = res && res.data
      if (d && typeof d === 'object' && !Array.isArray(d) && Array.isArray(d.records)) {
        const total = d.total != null && d.total !== '' ? Number(d.total) : d.records.length
        return { records: d.records, total }
      }
      if (d && typeof d === 'object' && !Array.isArray(d) && Array.isArray(d.rows)) {
        const total = d.total != null && d.total !== '' ? Number(d.total) : d.rows.length
        return { records: d.rows, total }
      }
      if (Array.isArray(d)) {
        const all = d
        const total = all.length
        const start = (this.runsQuery.pageNum - 1) * this.runsQuery.pageSize
        return {
          records: all.slice(start, start + this.runsQuery.pageSize),
          total
        }
      }
      if (res && Array.isArray(res.rows)) {
        const total = res.total != null && res.total !== '' ? Number(res.total) : res.rows.length
        return { records: res.rows, total }
      }
      return { records: [], total: 0 }
    },
    /**
     * 批量评测「执行明细」分页：与 normalizeRunPage / 其它列表接口一致，兼容 data.records、data.rows、顶层 rows。
     */
    normalizeBatchQaItemsPage(res) {
      if (!res || typeof res !== 'object') return { rows: [], total: 0 }
      const numTotal = (v, fallback) => {
        if (v == null || v === '') return fallback
        const n = Number(v)
        return Number.isFinite(n) ? n : fallback
      }
      const fromPageLike = (obj) => {
        if (!obj || typeof obj !== 'object' || Array.isArray(obj)) return null
        const arrays = [
          obj.records,
          obj.rows,
          obj.list,
          obj.content,
          obj.items,
          obj.result
        ].filter((x) => Array.isArray(x))
        for (const arr of arrays) {
          if (!arr.length) continue
          const first = arr[0]
          if (first != null && typeof first === 'object') {
            const t = numTotal(obj.total ?? obj.totalCount ?? obj.total_count, arr.length)
            return { rows: arr, total: t }
          }
        }
        return null
      }
      if (Array.isArray(res.records)) {
        return { rows: res.records, total: numTotal(res.total, res.records.length) }
      }
      if (Array.isArray(res.rows)) {
        return { rows: res.rows, total: numTotal(res.total, res.rows.length) }
      }
      const d = res.data
      let out = fromPageLike(d)
      if (out) return out
      if (Array.isArray(d)) {
        return { rows: d, total: d.length }
      }
      if (d && typeof d === 'object' && d.data && typeof d.data === 'object' && !Array.isArray(d.data)) {
        out = fromPageLike(d.data)
        if (out) return out
      }
      if (d && Array.isArray(d.data) && d.data.length && typeof d.data[0] === 'object') {
        return { rows: d.data, total: numTotal(d.total, d.data.length) }
      }
      return { rows: [], total: 0 }
    },
    /** 按当前执行记录 run 拉全部分页明细后在前端汇总评分分布（切换「明细」即变） */
    async loadRunRatingStats(runId) {
      if (!runId) {
        this.taskRatingStats = null
        this.taskRatingStatsFetchFailed = false
        this.disposeBatchTaskRatingCharts()
        return
      }
      this.taskRatingStatsLoading = true
      this.taskRatingStatsFetchFailed = false
      try {
        const all = []
        let pageNum = 1
        const pageSize = 500
        let totalExpected = null
        for (;;) {
          const res = await batchQaPageItems(runId, { pageNum, pageSize })
          const { rows, total: pageTotal } = this.normalizeBatchQaItemsPage(res)
          if (pageTotal != null && pageTotal !== '' && !Number.isNaN(Number(pageTotal))) {
            totalExpected = Number(pageTotal)
          }
          all.push(...rows)
          if (rows.length === 0) break
          if (totalExpected != null && !Number.isNaN(totalExpected) && all.length >= totalExpected) break
          if (rows.length < pageSize) break
          pageNum += 1
        }
        this.taskRatingStats = this.aggregateRunRatingStatsFromItems(all)
      } catch (e) {
        this.taskRatingStats = null
        this.taskRatingStatsFetchFailed = true
        this.disposeBatchTaskRatingCharts()
      } finally {
        this.taskRatingStatsLoading = false
      }
      /* loading 为 true 时 v-if 不渲染饼图节点，refs 为空会导致 init 跳过；须等关闭 loading 后再画 */
      if (this.taskRatingStats && !this.taskRatingStatsFetchFailed) {
        await this.$nextTick()
        await this.$nextTick()
        this.renderBatchTaskRatingCharts()
      }
    },
    disposeBatchTaskRatingCharts() {
      ;[this.drawerBatchTaskScoreChartInst, this.drawerBatchTaskScoreChartWebInst, this.drawerBatchTaskScoreChartKbInst].forEach((inst) => {
        if (inst) {
          try {
            inst.dispose()
          } catch (e) {}
        }
      })
      this.drawerBatchTaskScoreChartInst = null
      this.drawerBatchTaskScoreChartWebInst = null
      this.drawerBatchTaskScoreChartKbInst = null
    },
    batchQaRatingPieOption(below6, range6to8, range9to10, total) {
      const colors = ['#E6A23C', '#F2C94C', '#67C23A']
      return {
        grid: { left: 4, right: 4, top: 4, bottom: 4, containLabel: false },
        tooltip: { trigger: 'item', formatter: '{b}: {c}次 ({d}%)' },
        series: [{
          type: 'pie',
          radius: ['50%', '72%'],
          center: ['50%', '48%'],
          avoidLabelOverlap: false,
          itemStyle: { borderRadius: 4 },
          label: { show: false },
          emphasis: { scale: true, itemStyle: { shadowBlur: 12, shadowOffsetY: 2 } },
          data: [
            { value: below6 || 0, name: '6分以下', itemStyle: { color: colors[0] } },
            { value: range6to8 || 0, name: '6-8分', itemStyle: { color: colors[1] } },
            { value: range9to10 || 0, name: '9-10分', itemStyle: { color: colors[2] } }
          ].filter((d) => d.value > 0)
        }],
        graphic: total > 0 ? [{
          type: 'text',
          left: 'center',
          top: 'middle',
          style: {
            text: total + '\n次',
            fontSize: 18,
            fontWeight: 600,
            fill: '#334155',
            textAlign: 'center',
            lineHeight: 22
          },
          z: 10
        }] : []
      }
    },
    renderBatchTaskRatingCharts() {
      this.disposeBatchTaskRatingCharts()
      const pie = (...a) => this.batchQaRatingPieOption(...a)
      if (this.$refs.batchQaDrawerScoreChartTotal && this.taskRatingStats && this.hasBatchTaskScoreData) {
        const t = this.taskRatingStats.total
        this.drawerBatchTaskScoreChartInst = echarts.init(this.$refs.batchQaDrawerScoreChartTotal)
        this.drawerBatchTaskScoreChartInst.setOption(pie(t.below6, t.range6to8, t.range9to10, this.batchTaskScoreTotal))
        this.drawerBatchTaskScoreChartInst.resize()
      }
      if (this.$refs.batchQaDrawerScoreChartWeb && this.taskRatingStats && this.hasBatchTaskWebScoreData) {
        const ws = this.taskRatingStats.webSearchScore || {}
        this.drawerBatchTaskScoreChartWebInst = echarts.init(this.$refs.batchQaDrawerScoreChartWeb)
        this.drawerBatchTaskScoreChartWebInst.setOption(pie(ws.below6, ws.range6to8, ws.range9to10, this.batchTaskWebTotal))
        this.drawerBatchTaskScoreChartWebInst.resize()
      }
      if (this.$refs.batchQaDrawerScoreChartKb && this.taskRatingStats && this.hasBatchTaskKbScoreData) {
        const kb = this.taskRatingStats.knowledgeBaseScore || {}
        this.drawerBatchTaskScoreChartKbInst = echarts.init(this.$refs.batchQaDrawerScoreChartKb)
        this.drawerBatchTaskScoreChartKbInst.setOption(pie(kb.below6, kb.range6to8, kb.range9to10, this.batchTaskKbTotal))
        this.drawerBatchTaskScoreChartKbInst.resize()
      }
    },
    onItemsPageChange(p) {
      this.itemsQuery.pageNum = p
      this.fetchRunItems()
    },
    onItemsSizeChange(s) {
      this.itemsQuery.pageSize = s
      this.itemsQuery.pageNum = 1
      this.fetchRunItems()
    },
    measureTableHeights() {
      this.$nextTick(() => {
        const tw = this.$refs.taskTableWrap
        const rw = this.$refs.runsTableWrap
        if (tw && tw.clientHeight >= 80) this.taskTableHeight = tw.clientHeight
        if (rw && rw.clientHeight >= 80) this.runsTableHeight = rw.clientHeight
      })
    },
    bindTableLayoutObserver() {
      this.unbindTableLayoutObserver()
      const onResize = () => {
        this.measureTableHeights()
        if (this._batchQaChartResize) this._batchQaChartResize()
      }
      if (typeof ResizeObserver !== 'undefined') {
        this._tableResizeObserver = new ResizeObserver(onResize)
        this.$nextTick(() => {
          const tw = this.$refs.taskTableWrap
          const rw = this.$refs.runsTableWrap
          if (tw) this._tableResizeObserver.observe(tw)
          if (rw) this._tableResizeObserver.observe(rw)
          this.measureTableHeights()
        })
      } else {
        this._winResizeHandler = onResize
        window.addEventListener('resize', this._winResizeHandler)
        this.measureTableHeights()
      }
    },
    unbindTableLayoutObserver() {
      if (this._tableResizeObserver) {
        this._tableResizeObserver.disconnect()
        this._tableResizeObserver = null
      }
      if (this._winResizeHandler) {
        window.removeEventListener('resize', this._winResizeHandler)
        this._winResizeHandler = null
      }
    },
    onTaskNameSearch() {
      this.taskQuery.pageNum = 1
      this.refreshTasks()
    },
    onTaskPageChange(p) {
      this.taskQuery.pageNum = p
      this.refreshTasks()
    },
    onTaskSizeChange(s) {
      this.taskQuery.pageSize = s
      this.taskQuery.pageNum = 1
      this.refreshTasks()
    },
    onRunsPageChange(p) {
      this.runsQuery.pageNum = p
      this.loadRuns()
    },
    onRunsSizeChange(s) {
      this.runsQuery.pageSize = s
      this.runsQuery.pageNum = 1
      this.loadRuns()
    },
    async refreshTasks() {
      this.tasksLoading = true
      try {
        const name = (this.taskQuery.name && String(this.taskQuery.name).trim()) || ''
        const res = await batchQaPageTasks({
          pageNum: this.taskQuery.pageNum,
          pageSize: this.taskQuery.pageSize,
          ...(name ? { name } : {})
        })
        const { records, total } = this.normalizeTaskPage(res)
        this.tasks = records
        this.taskTotal = total
        if (this.selectedTask) {
          const t = this.tasks.find((x) => x.id === this.selectedTask.id)
          this.syncTaskCurrentRow(t || null)
        }
      } finally {
        this.tasksLoading = false
      }
      this.measureTableHeights()
    },
    syncTaskCurrentRow(row) {
      this.$nextTick(() => {
        const t = this.$refs.taskTable
        if (t && typeof t.setCurrentRow === 'function') {
          try {
            t.setCurrentRow(row || null)
          } catch (e) {}
        }
      })
    },
    filterKnowledgeNode(value, data) {
      if (!value || !String(value).trim()) return true
      const kw = String(value).toLowerCase().trim()
      const label = (data.label || data.name || '').toLowerCase()
      return label.includes(kw)
    },
    /** 仅保留真实知识库 id（排除虚拟父节点 p-） */
    handleKbTreeCheck() {
      if (this.knowledgeKeyFromForm) return
      const tree = this.$refs.kbTree
      if (!tree) return
      this.form.knowledgeIds = tree
        .getCheckedKeys()
        .filter((k) => k != null && k !== '' && !String(k).startsWith('p-'))
    },
    /**
     * 将表单中的知识库 id 与树节点 id 对齐（后端 JSON 可能为数字，树节点可能为 number/string，避免 setCheckedKeys 对不上）
     */
    normalizeKbIdsToTreeKeys(wantedIds) {
      const want = new Set(
        (wantedIds || [])
          .filter((id) => id != null && id !== '')
          .map((id) => String(id))
      )
      if (want.size === 0) return []
      const keys = []
      const walk = (nodes) => {
        if (!nodes || !nodes.length) return
        for (const n of nodes) {
          const nid = n.id
          if (nid != null && !String(nid).startsWith('p-') && want.has(String(nid))) {
            keys.push(nid)
          }
          if (n.children && n.children.length) walk(n.children)
        }
      }
      walk(this.knowledgeTreeData)
      return keys
    },
    syncKbTreeChecked() {
      const apply = () => {
        const tree = this.$refs.kbTree
        if (!tree || !this.knowledgeTreeData.length) return
        const keys = this.normalizeKbIdsToTreeKeys(this.form.knowledgeIds)
        // Element Tree 内部用 node.data.id.toString() 与 Object.keys 比对，统一成字符串更稳
        const strKeys = keys.map((k) => (k != null ? String(k) : '')).filter(Boolean)
        this.knowledgeKeyFromForm = true
        try {
          tree.setCheckedKeys(strKeys)
        } finally {
          this.$nextTick(() => {
            this.knowledgeKeyFromForm = false
          })
        }
      }
      this.$nextTick(() => {
        this.$nextTick(apply)
      })
      // 再等一轮：弹窗、:key 换新树后 store 注册节点偶发偏晚
      setTimeout(apply, 50)
    },
    /**
     * 从 "[1,2,3]" / '["a"]' 原文拆出元素，避免超过 2^53-1 的 Long 经 JSON.parse 丢精度
     */
    parseJsonArrayStringPreservingIds(str) {
      const s = (str || '').trim()
      if (!s.startsWith('[') || !s.endsWith(']')) return null
      const inner = s.slice(1, -1).trim()
      if (!inner) return []
      const out = []
      let i = 0
      const len = inner.length
      while (i < len) {
        while (i < len && (inner[i] === ' ' || inner[i] === '\t' || inner[i] === ',')) i++
        if (i >= len) break
        if (inner[i] === '"' || inner[i] === "'") {
          const q = inner[i++]
          const start = i
          while (i < len && inner[i] !== q) i++
          out.push(inner.slice(start, i))
          i++
          continue
        }
        const start = i
        while (i < len && inner[i] !== ',') i++
        out.push(inner.slice(start, i).trim())
      }
      return out.filter((x) => x != null && x !== '')
    },
    /** 从任务详情解析知识库 id（兼容命名/结构）；Snowflake 以字符串保留精度 */
    parseTaskKnowledgeIds(t) {
      if (!t || typeof t !== 'object') return []
      if (Array.isArray(t.knowledgeIds)) {
        return t.knowledgeIds
          .filter((x) => x != null && x !== '')
          .map((x) => (typeof x === 'string' ? x : String(x)))
      }
      const raw =
        t.knowledgeIdsJson ??
        t.knowledge_ids_json ??
        t.knowledgeIdsJSON ??
        t.knowledge_ids
      if (Array.isArray(raw)) {
        return raw
          .filter((x) => x != null && x !== '')
          .map((x) => (typeof x === 'string' ? x : String(x)))
      }
      if (raw == null || raw === '') return []
      if (typeof raw === 'string') {
        const bracket = this.parseJsonArrayStringPreservingIds(raw)
        if (bracket != null) {
          return bracket.map((x) => String(x).trim()).filter(Boolean)
        }
        try {
          const arr = JSON.parse(raw)
          if (!Array.isArray(arr)) return []
          return arr
            .filter((x) => x != null && x !== '')
            .map((x) => (typeof x === 'string' ? x : String(x)))
        } catch (e) {
          return []
        }
      }
      return []
    },
    /** 仅拉树数据，不清空已选 id（编辑回填时用） */
    async loadKnowledgeBasesForAgent(uniqueKey) {
      this.knowledgeSearchKeyword = ''
      this.knowledgeBases = []
      if (!uniqueKey) return
      try {
        const res = await chatGetKnowledgeBases(uniqueKey)
        const list = res.data || []
        this.knowledgeBases = Array.isArray(list) ? list : []
      } catch (e) {
        Message.error('加载知识库失败')
      }
    },
    /** 用户在下拉框里换智能体：清空已选知识库再加载 */
    async onAgentSelectByUser(uniqueKey) {
      if (this._batchQaKbHydrating) return
      this.form.knowledgeIds = []
      await this.loadKnowledgeBasesForAgent(uniqueKey)
    },
    onTaskRow(row) {
      this.selectedTask = row
      this.runsQuery.pageNum = 1
      this.loadRuns()
    },
    onRunsSelection(rows) {
      this.mergeRunIds = (rows || []).map((r) => r.id)
    },
    async loadRuns() {
      if (!this.selectedTask) {
        this.runs = []
        this.runsTotal = 0
        this.runRatedProgressMap = {}
        this.mergeRunIds = []
        this.taskRatingStats = null
        this.taskRatingStatsFetchFailed = false
        this.clearRunsPoll()
        this.disposeBatchTaskRatingCharts()
        return
      }
      this.runsLoading = true
      try {
        const res = await batchQaPageRuns({
          pageNum: this.runsQuery.pageNum,
          pageSize: this.runsQuery.pageSize,
          taskId: this.selectedTask.id
        })
        const { records, total } = this.normalizeRunPage(res)
        this.runs = records
        this.runsTotal = total
        this.mergeRunIds = []
      } finally {
        this.runsLoading = false
      }
      this.scheduleRunsPoll()
      this.measureTableHeights()
    },
    scheduleRunsPoll() {
      const active = (this.runs || []).some((r) => {
        const st = String((r && r.status) || '').toLowerCase()
        return st === 'queued' || st === 'running'
      })
      if (!active) {
        this.clearRunsPoll()
        return
      }
      if (this.runsPollTimer) return
      this.runsPollTimer = setInterval(async () => {
        if (this.runsLoading || !this.selectedTask) return
        await this.loadRuns()
      }, this.pollIntervalMs)
    },
    clearRunsPoll() {
      if (this.runsPollTimer) {
        clearInterval(this.runsPollTimer)
        this.runsPollTimer = null
      }
    },
    openCreate() {
      this.dialogTitle = '新建批量评测任务'
      this.editingTaskId = null
      this.resetForm()
      this.dialogVisible = true
    },
    async openEdit(row) {
      this.dialogTitle = '编辑任务 #' + row.id
      this.editingTaskId = row.id
      const res = await batchQaGetTask(row.id)
      const t = res.data || {}
      this._batchQaKbHydrating = true
      try {
        this.form.name = t.name || ''
        const agentKey = t.agentUniqueKey || t.agent_unique_key || ''
        this.form.agentUniqueKey = agentKey
        await this.loadKnowledgeBasesForAgent(agentKey)
        this.form.knowledgeIds = this.parseTaskKnowledgeIds(t).slice()
        this.form.enableWebSearch = !!t.enableWebSearch
        try {
          this.form.modelIds = JSON.parse(t.modelIdsJson || t.model_ids_json || '[]')
        } catch (e) {
          this.form.modelIds = []
        }
        try {
          const qs = JSON.parse(t.questionsJson || t.questions_json || '[]')
          this.form.questionsText = Array.isArray(qs) ? qs.join('\n') : ''
        } catch (e) {
          this.form.questionsText = ''
        }
        this.dialogVisible = true
        this.syncKbTreeChecked()
      } finally {
        // 推迟关闭：避免 el-select 在弹窗打开后异步触发 change 把已回填的 knowledgeIds 清空
        setTimeout(() => {
          this._batchQaKbHydrating = false
        }, 300)
      }
    },
    resetForm() {
      this.form = {
        name: '',
        agentUniqueKey: '',
        knowledgeIds: [],
        enableWebSearch: false,
        modelIds: [],
        questionsText: ''
      }
      this.knowledgeBases = []
      this.knowledgeSearchKeyword = ''
      this.knowledgeKeyFromForm = false
    },
    buildPayload() {
      const lines = this.form.questionsText.split(/\r?\n/).map((s) => s.trim()).filter(Boolean)
      return {
        name: this.form.name || undefined,
        agentUniqueKey: this.form.agentUniqueKey,
        knowledgeIds: this.form.knowledgeIds,
        enableWebSearch: this.form.enableWebSearch,
        modelIds: this.form.modelIds && this.form.modelIds.length ? this.form.modelIds : [],
        questions: lines
      }
    },
    async submitForm() {
      const p = this.buildPayload()
      if (!p.agentUniqueKey || !p.knowledgeIds || !p.knowledgeIds.length || !p.questions.length) {
        Message.warning('请填写智能体、知识库与题目')
        return
      }
      this.saving = true
      try {
        if (this.editingTaskId) {
          await batchQaUpdateTask(this.editingTaskId, p)
          Message.success('已保存')
        } else {
          await batchQaCreateTask(p)
          Message.success('已创建')
        }
        this.dialogVisible = false
        if (!this.editingTaskId) this.taskQuery.pageNum = 1
        await this.refreshTasks()
        await this.loadRuns()
      } catch (e) {
        /* 全局已提示 */
      } finally {
        this.saving = false
      }
    },
    async runTask(row) {
      try {
        const res = await batchQaStartRun(row.id)
        const rid = res.data
        Message.success('已开始执行 runId=' + rid)
        this.selectedTask = row
        this.runsQuery.pageNum = 1
        await this.loadRuns()
        this.syncTaskCurrentRow(row)
      } catch (e) {}
    },
    canRetryFailed(row) {
      const st = String((row && row.status) || '').toLowerCase()
      const fail = Number(row && (row.failCount != null ? row.failCount : row.fail_count)) || 0
      return (st === 'partial_failed' || st === 'timeout') && fail > 0
    },
    async retryFailed(row) {
      try {
        await this.$confirm('将重新执行该记录中所有失败/超时的明细，确认继续？', '重试失败项', {
          type: 'warning',
          confirmButtonText: '重试',
          cancelButtonText: '取消'
        })
      } catch (e) {
        return
      }
      try {
        const res = await batchQaRetryFailed(row.id)
        Message.success('已提交重试，runId=' + (res.data || row.id))
        await this.loadRuns()
        if (this.currentRunId === row.id) {
          await this.fetchRunItems()
        }
      } catch (e) {}
    },
    async deleteTask(row) {
      try {
        await this.$confirm('删除任务「' + (row.name || row.id) + '」？历史执行记录会保留但不再在任务列表显示。', '删除任务', {
          type: 'warning',
          confirmButtonText: '删除',
          cancelButtonText: '取消'
        })
      } catch (e) {
        return
      }
      try {
        await batchQaDeleteTask(row.id)
        Message.success('任务已删除')
        if (this.selectedTask && this.selectedTask.id === row.id) {
          this.selectedTask = null
          this.runs = []
          this.runsTotal = 0
          this.mergeRunIds = []
          this.runDrawer = false
          this.currentRunId = null
          this.clearRunsPoll()
        }
        await this.refreshTasks()
      } catch (e) {}
    },
    clearPoll() {
      if (this.pollTimer) {
        clearInterval(this.pollTimer)
        this.pollTimer = null
      }
    },
    onDrawerClose() {
      this.clearPoll()
      this.disposeBatchTaskRatingCharts()
      this.ratingDialogVisible = false
      this.ratingCurrentItem = null
      this.currentRunId = null
      this.runItems = []
      this.itemsTotal = 0
      this.itemsQuery = { pageNum: 1, pageSize: this.itemsQuery.pageSize || 20 }
    },
    async openRun(run) {
      this.currentRunId = run.id
      this.runDrawerTitle = '执行记录 #' + run.id + ' · ' + run.status
      this.runDrawer = true
      this.itemsQuery = { pageNum: 1, pageSize: this.itemsQuery.pageSize || 20 }
      await this.$nextTick()
      await this.fetchRunItems()
      await this.loadRunRatingStats(run.id)
      this.clearPoll()
      this.pollTimer = setInterval(async () => {
        if (!this.runDrawer || !this.currentRunId) return
        const res = await batchQaGetRun(this.currentRunId)
        const runRow = res.data
        if (runRow) {
          this.runDrawerTitle = '执行记录 #' + runRow.id + ' · ' + runRow.status
          if (runRow.status === 'running' || runRow.status === 'queued') {
            await this.fetchRunItems()
          }
        }
      }, this.pollIntervalMs)
    },
    async onRefreshDrawerItems() {
      if (!this.currentRunId) return
      await this.fetchRunItems()
      await this.loadRunRatingStats(this.currentRunId)
    },
    async fetchRunItems() {
      if (!this.currentRunId) return
      this.itemsLoading = true
      try {
        const res = await batchQaPageItems(this.currentRunId, {
          pageNum: this.itemsQuery.pageNum,
          pageSize: this.itemsQuery.pageSize
        })
        const { rows: list, total: pageTotal } = this.normalizeBatchQaItemsPage(res)
        this.runItems = Array.isArray(list) ? list : []
        this.itemsTotal =
          pageTotal != null && pageTotal !== '' && !Number.isNaN(Number(pageTotal))
            ? Number(pageTotal)
            : this.runItems.length
        if (this.ratingDialogVisible && this.ratingCurrentItem != null) {
          const fid = this.ratingCurrentItem.id
          const fresh = fid != null ? this.runItems.find((r) => r.id === fid) : null
          if (fresh) this.ratingCurrentItem = this.pickRunItemRow(fresh) || fresh
        }
      } finally {
        this.itemsLoading = false
      }
    },
    async cancelRun(run) {
      try {
        await batchQaCancelRun(run.id)
        Message.success('已请求终止')
        await this.loadRuns()
      } catch (e) {}
    },
    async deleteRun(run) {
      try {
        await this.$modal.confirm('确认删除运行记录 #' + run.id + ' 吗？删除后不可恢复。')
        await batchQaDeleteRun(run.id)
        Message.success('已删除')
        if (this.currentRunId === run.id) {
          this.onDrawerClose()
        }
        await this.loadRuns()
      } catch (e) {}
    },
    exportLongOne(run) {
      batchQaExportLong([run.id]).then(() => Message.success('已下载')).catch(() => {})
    },
    exportWideOne(run) {
      batchQaExportWide(run.id).then(() => Message.success('已下载')).catch(() => {})
    },
    orderedMergeRunIds() {
      const set = new Set(this.mergeRunIds)
      return this.runs.filter((r) => set.has(r.id)).map((r) => r.id)
    },
    exportMerged() {
      const ids = this.orderedMergeRunIds()
      if (ids.length < 2) {
        Message.warning('请勾选至少 2 条执行记录')
        return
      }
      batchQaExportLong(ids).then(() => Message.success('已下载')).catch(() => {})
    },
    exportMergedWide() {
      const ids = this.orderedMergeRunIds()
      if (ids.length < 2) {
        Message.warning('请勾选至少 2 条执行记录')
        return
      }
      batchQaExportMergedWide(ids).then(() => Message.success('已下载')).catch(() => {})
    },
    onCompareDialogClosed() {
      this.compareGroups = []
      this.compareQuestionIndex = 0
      this.compareVariantForms = {}
      this.compareThinkExpandedMap = {}
      this.compareRefsExpandedMap = {}
      this.compareSavingId = null
    },
    async openCompareRating() {
      const ids = this.orderedMergeRunIds()
      if (ids.length < 2) {
        Message.warning('请勾选至少 2 条执行记录')
        return
      }
      this.compareLoading = true
      this.compareDialogVisible = true
      this.compareQuestionIndex = 0
      this.compareVariantForms = {}
      this.compareThinkExpandedMap = {}
      this.compareRefsExpandedMap = {}
      try {
        const res = await batchQaCompareRating(ids)
        const groups = res && res.data
        this.compareGroups = Array.isArray(groups) ? groups : []
        if (!this.compareGroups.length) {
          Message.warning('暂无可对齐的题目数据')
          this.compareDialogVisible = false
          return
        }
        this.hydrateCompareFormsFromGroups()
      } catch (e) {
        this.compareDialogVisible = false
      } finally {
        this.compareLoading = false
      }
    },
    hydrateCompareFormsFromGroups() {
      const forms = {}
      for (const g of this.compareGroups) {
        for (const v of g.variants || []) {
          if (v.id == null) continue
          const sc = v.ratingScore != null ? v.ratingScore : v.rating_score
          const c = v.ratingComment != null ? v.ratingComment : v.rating_comment
          forms[v.id] = {
            score: sc != null && Number(sc) > 0 ? Number(sc) : null,
            comment: c != null && String(c).trim() !== '' ? String(c) : ''
          }
        }
      }
      this.compareVariantForms = forms
    },
    comparePrevQuestion() {
      if (this.compareQuestionIndex > 0) this.compareQuestionIndex--
    },
    compareNextQuestion() {
      if (this.compareQuestionIndex < this.compareGroups.length - 1) this.compareQuestionIndex++
    },
    kbSnapshotBrief(json) {
      if (json == null || String(json).trim() === '') return '—'
      try {
        const a = JSON.parse(String(json))
        return Array.isArray(a) ? '已选 ' + a.length + ' 个库' : '—'
      } catch (e) {
        return '—'
      }
    },
    compareVariantWebLabel(v) {
      return this.itemRowEnableWebSearch(v) ? '联网' : '仅知识库'
    },
    compareVariantThinkParts(v) {
      return this.parseThinkBlocks((v && v.answer) || '').thinkParts
    },
    compareVariantMainAnswer(v) {
      const main = this.parseThinkBlocks((v && v.answer) || '').mainContent
      return stripReferenceAppendicesFromMarkdown(main)
    },
    compareVariantRefs(v) {
      return this.getReferencesArrayFromRow(v)
    },
    compareVariantEmptyAnswer(v) {
      return (
        !this.compareVariantMainAnswer(v) &&
        !this.compareVariantThinkParts(v).length &&
        !this.compareVariantRefs(v).length
      )
    },
    compareVariantForm(v, key) {
      const f = v && v.id != null ? this.compareVariantForms[v.id] : null
      if (!f) return null
      return key === 'score' ? f.score : f.comment
    },
    compareVariantCommentPlaceholder(v) {
      return this.isDissatisfiedScore(this.compareVariantForm(v, 'score')) ? '请输入不满意原因（必填）' : '可选'
    },
    setCompareVariantScore(id, n) {
      const f = this.compareVariantForms[id]
      if (!f) return
      this.$set(f, 'score', n)
    },
    toggleCompareThink(id) {
      this.$set(this.compareThinkExpandedMap, id, !this.compareThinkExpandedMap[id])
    },
    compareThinkOpen(id) {
      return !!this.compareThinkExpandedMap[id]
    },
    toggleCompareRefs(id) {
      this.$set(this.compareRefsExpandedMap, id, !this.compareRefsExpandedMap[id])
    },
    compareRefsOpen(id) {
      return !!this.compareRefsExpandedMap[id]
    },
    async submitCompareVariantRating(v) {
      if (!v || v.id == null) return
      const form = this.compareVariantForms[v.id]
      if (!form) return
      const sc = Number(form.score)
      if (!Number.isFinite(sc) || sc < 1 || sc > 10) {
        Message.warning('请选择 1～10 分')
        return
      }
      const ratingComment = this.normalizeRatingComment(form.comment)
      if (this.isDissatisfiedScore(sc) && !ratingComment) {
        Message.warning('评分为不满意时，请填写反馈原因')
        return
      }
      this.compareSavingId = v.id
      try {
        await batchQaPutItemRating(v.id, {
          ratingScore: sc,
          ratingComment: ratingComment || undefined
        })
        this.$set(v, 'ratingScore', sc)
        this.$set(v, 'ratingComment', form.comment || '')
        Message.success('已保存')
        if (this.runDrawer && this.currentRunId && Number(this.currentRunId) === Number(v.runId)) {
          await this.fetchRunItems()
          await this.loadRunRatingStats(this.currentRunId)
        }
        if (this.selectedTask) {
          await this.loadRuns()
        }
      } catch (e) {
        /* 全局拦截 */
      } finally {
        this.compareSavingId = null
      }
    }
  }
}
</script>

<style lang="scss" scoped>
/* 与同路由下「统计首页」一致的页面底色与卡片层级；双列在视口内纵向铺满 */
.muted {
  color: #909399;
}
.batch-qa-container {
  display: flex;
  flex-direction: column;
  box-sizing: border-box;
  height: calc(100vh - 84px);
  min-height: 480px;
  padding: 16px;
  background: #f5f7fa;
}
.batch-qa-main-row {
  flex: 1;
  min-height: 0;
  align-items: stretch;
}
.batch-qa-main-row.el-row--flex {
  display: flex;
  flex-wrap: nowrap;
}
.batch-qa-col {
  display: flex;
  flex-direction: column;
  min-height: 0;
}
.batch-qa-card {
  flex: 1;
  display: flex;
  flex-direction: column;
  min-height: 0;
}
.section-card.batch-qa-card {
  margin-bottom: 0;
}
.batch-qa-table-wrap {
  flex: 1;
  min-height: 120px;
  overflow: hidden;
}
.batch-qa-card-footer {
  flex-shrink: 0;
}
.batch-qa-runs-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding-top: 12px;
  border-top: 1px solid #ebeef5;
}
.batch-qa-runs-toolbar .batch-qa-merge-bar {
  margin-top: 0;
  padding-top: 0;
  border-top: none;
  flex: 0 1 auto;
}
.batch-qa-runs-toolbar .batch-qa-pagination--runs-inline {
  margin-top: 0;
  flex: 0 0 auto;
}
.batch-qa-pagination {
  margin-top: 10px;
  display: flex;
  justify-content: flex-end;
  flex-wrap: wrap;
}
.section-card {
  background: #fff;
  border-radius: 8px;
  padding: 16px;
  margin-bottom: 16px;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.08);
}
.section-header {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 16px;
  h3 {
    margin: 0;
    font-size: 16px;
    font-weight: 600;
    color: #1a1a2e;
    flex: 1;
    display: flex;
    align-items: baseline;
    flex-wrap: wrap;
    gap: 8px;
  }
}
.batch-qa-task-list-head {
  flex-wrap: wrap;
}
.batch-qa-task-filter {
  display: flex;
  align-items: center;
  gap: 8px;
  flex: 1;
  min-width: 200px;
  max-width: 320px;
}
.batch-qa-task-filter .el-input {
  flex: 1;
  min-width: 120px;
}
.section-header-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}
.batch-qa-run-status {
  display: flex;
  justify-content: center;
}
.batch-qa-status-tag {
  border-radius: 4px;
  font-weight: 500;
}
.batch-qa-run-progress-cell {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 6px;
  padding: 2px 4px 0;
}
.batch-qa-run-progress-text {
  font-size: 12px;
  color: #606266;
  line-height: 1.2;
}
.batch-qa-run-progress-bar {
  max-width: 120px;
  margin: 0 auto;
  width: 100%;
}
.section-header__sub {
  font-size: 13px;
  font-weight: 500;
  color: #409eff;
}
.section-header__sub--muted {
  color: #94a3b8;
  font-weight: 400;
}
.batch-qa-table {
  width: 100%;
}
.batch-qa-merge-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}
.batch-qa-btn-danger {
  color: #f56c6c;
  &:hover {
    color: #f78989;
  }
  &.is-disabled {
    color: #c0c4cc;
  }
}
.batch-qa-drawer-body {
  padding: 0 20px 20px;
}
.batch-qa-drawer-toolbar {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}
.batch-qa-drawer-tip {
  margin: 0;
  font-size: 13px;
  color: #64748b;
  line-height: 1.5;
  flex: 1;
}
.dialog-footer {
  display: flex;
  justify-content: flex-end;
  align-items: center;
  gap: 10px;
}
/* 固定高度，避免选智能体 / 树节点多少导致弹窗整体高度跳动 */
.batch-qa-kb-shell {
  height: 240px;
  box-sizing: border-box;
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  background: #f5f7fa;
  overflow: hidden;
}
.batch-qa-kb-placeholder {
  height: 100%;
  box-sizing: border-box;
  display: flex;
  align-items: center;
  justify-content: center;
  text-align: center;
  padding: 12px 16px;
  color: #909399;
  font-size: 13px;
  line-height: 1.5;
}
.batch-qa-kb-inner {
  height: 100%;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-height: 0;
  padding: 8px 10px 10px;
}
.batch-qa-kb-search {
  flex-shrink: 0;
  margin: 0;
}
.batch-qa-kb-tree-body {
  flex: 1;
  min-height: 0;
  overflow-x: hidden;
  overflow-y: auto;
  padding: 8px;
  border-radius: 4px;
  background: #fff;
  border: 1px solid #ebeef5;
  box-sizing: border-box;
}
.batch-qa-kb-empty {
  min-height: 120px;
  height: 100%;
  box-sizing: border-box;
  display: flex;
  align-items: center;
  justify-content: center;
  text-align: center;
  padding: 12px;
  color: #909399;
  font-size: 13px;
  line-height: 1.5;
}
.batch-qa-kb-tree-node {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
}
.batch-qa-kb-tree-node .el-icon-folder-opened,
.batch-qa-kb-tree-node .el-icon-document {
  color: #909399;
}
.batch-qa-kb-tree-label {
  overflow: hidden;
  text-overflow: ellipsis;
}
.batch-qa-rating-stats-wrap {
  margin-bottom: 12px;
}
.batch-qa-drawer-rating-stats {
  margin-bottom: 14px;
}
.batch-qa-stats-help-card--compact {
  padding: 10px 12px;
}
.batch-qa-stats-help-card--compact .batch-qa-stats-help-body {
  font-size: 12px;
  line-height: 1.55;
}
.batch-qa-stats-loading,
.batch-qa-stats-fallback {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 12px 14px;
  background: #fafbfc;
  border-radius: 8px;
  border: 1px solid #eef1f5;
  font-size: 13px;
  color: #64748b;
  margin-bottom: 10px;
}
.batch-qa-stats-fallback.muted {
  color: #94a3b8;
}
.batch-qa-stats-help-row {
  margin-bottom: 12px;
}
.batch-qa-stats-help-card {
  padding: 12px 14px;
  background: #f8fafc;
  border-radius: 10px;
  border: 1px solid #e2e8f0;
}
.batch-qa-stats-help-title {
  margin: 0 0 8px;
  font-size: 13px;
  font-weight: 600;
  color: #334155;
}
.batch-qa-stats-help-body {
  margin: 0;
  font-size: 12px;
  line-height: 1.65;
  color: #64748b;
}
.batch-qa-score-charts-row {
  display: flex;
  gap: 16px;
  flex-wrap: wrap;
  margin-bottom: 8px;
}
.batch-qa-score-chart-section {
  flex: 1;
  min-width: 260px;
  padding: 16px;
  background: #fafbfc;
  border-radius: 12px;
  border: 1px solid #eef1f5;
}
.batch-qa-score-chart-section.batch-qa-score-chart-empty {
  display: flex;
  flex-direction: column;
}
.batch-qa-score-chart-section.batch-qa-score-chart-empty .batch-qa-score-empty-inline {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 160px;
  color: #94a3b8;
  font-size: 13px;
}
.batch-qa-score-chart-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
}
.batch-qa-score-chart-title {
  font-size: 14px;
  font-weight: 600;
  color: #334155;
}
.batch-qa-score-chart-hint {
  font-size: 12px;
  color: #94a3b8;
}
.batch-qa-score-chart-wrap .batch-qa-score-chart {
  width: 100%;
  height: 180px;
  min-height: 160px;
}
.batch-qa-score-chart-wrap .batch-qa-score-legend {
  margin-top: 14px;
  padding-top: 12px;
  border-top: 1px dashed #e2e8f0;
  display: flex;
  flex-wrap: wrap;
  gap: 10px 16px;
  font-size: 12px;
  color: #475569;
}
.batch-qa-score-chart-wrap .batch-qa-score-legend .legend-item {
  display: flex;
  align-items: center;
}
.batch-qa-score-chart-wrap .batch-qa-score-legend .legend-item .dot {
  display: inline-block;
  width: 10px;
  height: 10px;
  border-radius: 50%;
  margin-right: 6px;
  flex-shrink: 0;
}
.batch-qa-score-chart-wrap .batch-qa-score-legend .legend-item .dot.below6 {
  background: #e6a23c;
}
.batch-qa-score-chart-wrap .batch-qa-score-legend .legend-item .dot.range6to8 {
  background: #f2c94c;
}
.batch-qa-score-chart-wrap .batch-qa-score-legend .legend-item .dot.range9to10 {
  background: #67c23a;
}
.batch-qa-rating-empty {
  color: #c0c4cc;
}
.batch-qa-rating-body {
  font-size: 13px;
}
.batch-qa-rating-progress {
  margin: 0 0 12px;
  color: #606266;
  font-size: 12px;
}
.batch-qa-rating-block {
  margin-bottom: 16px;
}
.batch-qa-rating-label {
  font-weight: 600;
  color: #303133;
  margin-bottom: 8px;
}
.batch-qa-rating-md {
  max-height: 240px;
  overflow: auto;
  padding: 10px 12px;
  background: #f8fafc;
  border-radius: 6px;
  border: 1px solid #ebeef5;
}
.batch-qa-ref-cards {
  margin-top: 10px;
  padding: 10px 12px;
  background: linear-gradient(135deg, #f8fafc 0%, #f1f5f9 100%);
  border-radius: 10px;
  border: 1px solid #e2e8f0;
}
.batch-qa-ref-cards-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 4px 2px 8px;
  margin: -2px 0 0;
  cursor: pointer;
  user-select: none;
  border-bottom: 1px solid #e2e8f0;
  font-size: 13px;
  font-weight: 600;
  color: #374151;
}
.batch-qa-ref-cards-header:hover {
  color: #1e40af;
}
.batch-qa-ref-cards-title-text {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}
.batch-qa-ref-cards-title-text .el-icon-document {
  color: #3b82f6;
  font-size: 15px;
  flex-shrink: 0;
}
.batch-qa-ref-cards-count {
  font-weight: 400;
  font-size: 12px;
  color: #64748b;
}
.batch-qa-ref-cards-list {
  padding-top: 10px;
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px 10px;
}
.batch-qa-ref-card-item {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 6px 10px;
  min-width: 0;
  background: #fff;
  border-radius: 6px;
  border: 1px solid #e2e8f0;
  cursor: pointer;
  transition: border-color 0.2s, background 0.2s;
}
.batch-qa-ref-card-item:hover {
  background: #eff6ff;
  border-color: #3b82f6;
}
.batch-qa-ref-card-num {
  flex-shrink: 0;
  width: 18px;
  height: 18px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #3b82f6;
  color: #fff;
  border-radius: 4px;
  font-size: 11px;
  font-weight: 600;
}
.batch-qa-ref-card-title {
  flex: 1;
  min-width: 0;
  font-size: 12px;
  color: #303133;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.batch-qa-ref-tag {
  flex-shrink: 0;
}
.batch-qa-rating-empty-answer {
  color: #909399;
  padding: 8px 0;
}
.batch-qa-think {
  margin-bottom: 10px;
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  overflow: hidden;
}
.batch-qa-think-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 12px;
  background: #f0f2f5;
  cursor: pointer;
  font-size: 12px;
  color: #606266;
}
.batch-qa-think-body {
  padding: 8px 12px;
  max-height: 200px;
  overflow: auto;
  background: #fafafa;
}
.batch-qa-rating-form {
  margin-top: 8px;
}
.batch-qa-score-hint {
  font-size: 13px;
  color: #606266;
  line-height: 1.6;
  margin: 0 0 12px;
}
.batch-qa-tier-warn {
  color: #e6a23c;
  font-weight: 600;
}
.batch-qa-tier-info {
  color: #409eff;
  font-weight: 600;
}
.batch-qa-tier-ok {
  color: #67c23a;
  font-weight: 600;
}
.batch-qa-score-select {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 8px;
}
.batch-qa-score-num {
  width: 36px;
  height: 36px;
  line-height: 36px;
  text-align: center;
  border: 1px solid #dcdfe6;
  border-radius: 8px;
  cursor: pointer;
  font-size: 15px;
  font-weight: 500;
  color: #606266;
  transition: all 0.2s;
}
.batch-qa-score-num:hover {
  border-color: #6366f1;
  color: #6366f1;
}
.batch-qa-score-num.active {
  border-color: #6366f1;
  background: rgba(99, 102, 241, 0.1);
  color: #6366f1;
}
.batch-qa-rating-tier-line {
  margin: 4px 0 0;
  font-size: 13px;
  color: #606266;
}
</style>
<style lang="scss">
/* drawer / dialog 挂载在 body 上，需非 scoped */
.batch-qa-drawer .el-drawer__header {
  margin-bottom: 12px;
  padding: 16px 20px 0;
  font-weight: 600;
  color: #1a1a2e;
}
.batch-qa-dialog {
  margin-top: 5vh !important;
  max-height: 90vh;
  display: flex;
  flex-direction: column;
}
.batch-qa-dialog .el-dialog__header {
  padding: 16px 20px 8px;
  flex-shrink: 0;
}
.batch-qa-dialog .el-dialog__title {
  font-weight: 600;
  color: #1a1a2e;
}
.batch-qa-dialog .el-dialog__body {
  padding: 8px 20px 4px;
  max-height: calc(90vh - 150px);
  overflow-x: hidden;
  overflow-y: auto;
  flex: 1;
  min-height: 0;
}
.batch-qa-dialog .el-dialog__footer {
  padding: 12px 20px 16px;
  flex-shrink: 0;
}
.batch-qa-rating-dialog .el-dialog__body {
  max-height: 65vh;
  overflow: auto;
  padding-top: 8px;
}
.batch-qa-compare-dialog {
  margin-top: 2vh !important;
}
.batch-qa-compare-dialog .el-dialog__body {
  padding: 10px 16px 6px;
  max-height: calc(100vh - 120px);
  overflow: hidden;
}
.batch-qa-compare-dialog .el-dialog__footer {
  padding: 10px 16px 14px;
}
.batch-qa-compare-wrap {
  min-height: 200px;
  max-height: calc(100vh - 150px);
  overflow: auto;
}
.batch-qa-compare-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
  flex-wrap: wrap;
}
.batch-qa-compare-progress {
  flex: 1;
  text-align: center;
  color: #606266;
  font-size: 13px;
}
.batch-qa-compare-alert {
  margin-bottom: 12px;
}
.batch-qa-compare-question {
  margin-bottom: 16px;
}
.batch-qa-compare-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
  align-items: stretch;
}
.batch-qa-compare-card {
  flex: 1 1 300px;
  max-width: 100%;
  border: 1px solid #ebeef5;
  border-radius: 8px;
  padding: 12px;
  background: #fafafa;
  display: flex;
  flex-direction: column;
  gap: 10px;
  box-sizing: border-box;
}
.batch-qa-compare-card-head {
  border-bottom: 1px solid #ebeef5;
  padding-bottom: 8px;
}
.batch-qa-compare-card-title {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  font-weight: 600;
}
.batch-qa-compare-card-meta {
  font-size: 12px;
  margin-top: 6px;
  line-height: 1.45;
}
.batch-qa-compare-rated-badge {
  margin-top: 8px;
}
.batch-qa-compare-card-body {
  flex: 1;
  min-height: 60px;
  max-height: 340px;
  overflow: auto;
  background: #fff;
  border-radius: 6px;
  padding: 8px;
}
.batch-qa-compare-error {
  color: #f56c6c;
  font-size: 13px;
  margin: 6px 0 0;
}
.batch-qa-compare-card-rating {
  border-top: 1px solid #ebeef5;
  padding-top: 10px;
}
.batch-qa-compare-score-hint {
  margin: 0 0 8px;
  font-size: 12px;
}
.batch-qa-compare-comment {
  margin-top: 4px;
}
.batch-qa-drawer-pagination {
  display: flex;
  justify-content: center;
  padding: 12px 0 4px;
}
</style>
