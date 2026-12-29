<template>
  <div class="statistics-container">
    <div class="overview-cards">
      <div class="overview-header">
        <div class="overview-title-wrap">
          <h2 class="overview-title">{{ pageTitle }}</h2>
          <span class="overview-subtitle">{{ pageSubtitle }}</span>
        </div>
        <div class="overview-controls">
          <el-date-picker
            v-model="scoreDateRange"
            type="datetimerange"
            range-separator="至"
            start-placeholder="开始时间"
            end-placeholder="结束时间"
            value-format="yyyy-MM-dd HH:mm:ss"
            format="yyyy-MM-dd HH:mm"
            :default-time="['00:00:00', '23:59:59']"
            size="small"
            class="overview-date-picker"
            @change="onScoreDateChange"
          />
          <el-button type="primary" size="small" icon="el-icon-refresh" :loading="scoreLoading" @click="loadScoreData">刷新</el-button>
        </div>
      </div>

      <div v-if="scoreLoading" class="score-page-loading">
        <i class="el-icon-loading"></i>
        <span>加载中...</span>
      </div>
      <template v-else>
        <template v-if="scoreData">
          <el-tabs v-if="isTrial" v-model="statsTab" class="agent-stats-tabs">
            <el-tab-pane label="询问统计" name="inquiry">
              <div class="tab-pane-inner">
                <el-row :gutter="20" class="stat-cards-row">
                  <el-col :xs="24" :sm="12" :md="8">
                    <div class="stat-card stat-card-primary">
                      <div class="stat-icon"><i class="el-icon-chat-line-round"></i></div>
                      <div class="stat-content">
                        <div class="stat-value">{{ inquiryTotalQueries }}</div>
                        <div class="stat-label">询问次数</div>
                      </div>
                    </div>
                  </el-col>
                  <el-col :xs="24" :sm="12" :md="8">
                    <div class="stat-card stat-card-usage">
                      <div class="stat-icon"><i class="el-icon-s-data"></i></div>
                      <div class="stat-content">
                        <div class="stat-value">{{ formatPercent(scoreData.usageRate) }}</div>
                        <div class="stat-label">活跃使用率</div>
                      </div>
                    </div>
                  </el-col>
                  <el-col :xs="24" :sm="12" :md="8">
                    <div class="stat-card stat-card-info">
                      <div class="stat-icon"><i class="el-icon-circle-check"></i></div>
                      <div class="stat-content">
                        <div class="stat-value">{{ formatPercent(scoreData.onceResolvedRate) }}</div>
                        <div class="stat-label">一次解决率</div>
                      </div>
                    </div>
                  </el-col>
                </el-row>
                <div class="metric-explain">
                  <p><strong>询问次数</strong>：在所选起止时间内，该智能体下用户发出的提问消息条数。</p>
                  <p><strong>活跃使用率</strong>：活跃使用率 = （在指定周期内，至少提问过1次的去重用户数 / 智能体覆盖范围内的有效用户总数） × 100%</p>
                  <p><strong>一次解决率</strong>：在所选起止时间内，只统计该智能体的助手回复。从未出现过「重新生成」的助手回复条数，除以该时段内助手回复总条数；若没有助手回复则为零。本页以百分比展示。</p>
                </div>
                <div class="section-card">
                  <div class="section-header">
                    <h3>用户提问详情</h3>
                    <el-button type="primary" size="small" icon="el-icon-download" @click="exportQueryDetails">导出</el-button>
                  </div>
                  <el-table v-loading="queryDetailsLoading" :data="queryDetailsList || []" border size="small" class="score-detail-table">
                    <el-table-column type="index" label="序号" width="55" :index="queryDetailIndex" />
                    <el-table-column prop="question" label="问题" min-width="180" show-overflow-tooltip />
                    <el-table-column label="回答" min-width="140">
                      <template slot-scope="scope">
                        <span
                          v-if="hasAnswerText(scope.row)"
                          class="answer-preview-link"
                          @click="openAnswerPreview(scope.row)"
                        >{{ truncateAnswerCell(scope.row.answer) }}</span>
                        <span v-else>—</span>
                      </template>
                    </el-table-column>
                    <el-table-column label="绑定知识库(父级)" min-width="140" show-overflow-tooltip>
                      <template slot-scope="scope">
                        <span>{{ scope.row.boundKnowledgeParents || scope.row.bound_knowledge_parents || '—' }}</span>
                      </template>
                    </el-table-column>
                    <el-table-column prop="referenceSource" label="参考来源" width="100" show-overflow-tooltip />
                    <el-table-column prop="chatModelName" label="大模型" min-width="120" show-overflow-tooltip />
                    <el-table-column prop="webSearchEngine" label="搜索引擎" min-width="160" show-overflow-tooltip />
                    <el-table-column label="反馈分数" width="108" align="center">
                      <template slot-scope="scope">
                        <template v-if="scope.row.feedbackScore != null && scope.row.feedbackScore !== ''">
                          <el-tag v-if="Number(scope.row.feedbackScore) >= 1 && Number(scope.row.feedbackScore) < 6" type="warning" size="mini">{{ scope.row.feedbackScore }}</el-tag>
                          <el-tag v-else-if="Number(scope.row.feedbackScore) >= 6 && Number(scope.row.feedbackScore) <= 8" type="primary" size="mini">{{ scope.row.feedbackScore }}</el-tag>
                          <el-tag v-else-if="Number(scope.row.feedbackScore) >= 9 && Number(scope.row.feedbackScore) <= 10" type="success" size="mini">{{ scope.row.feedbackScore }}</el-tag>
                          <span v-else>{{ scope.row.feedbackScore }}</span>
                        </template>
                        <span v-else>—</span>
                      </template>
                    </el-table-column>
                    <el-table-column label="反馈内容" min-width="140" show-overflow-tooltip>
                      <template slot-scope="scope">
                        <span>{{ formatQueryDetailFeedbackContent(scope.row) }}</span>
                      </template>
                    </el-table-column>
                    <el-table-column prop="createTime" label="提问时间" width="155" />
                    <el-table-column prop="userKey" label="提问人" width="90" show-overflow-tooltip />
                  </el-table>
                  <div v-if="!(queryDetailsList || []).length && !queryDetailsLoading" class="score-detail-empty">暂无提问详情</div>
                  <el-pagination
                    v-if="queryDetailsTotal > 0"
                    small
                    layout="total, prev, pager, next, sizes"
                    :total="queryDetailsTotal"
                    :current-page="queryDetailsPageNum"
                    :page-size="queryDetailsPageSize"
                    :page-sizes="[10, 20, 50]"
                    @current-change="onQueryDetailPageChange"
                    @size-change="onQueryDetailSizeChange"
                    class="detail-pagination"
                  />
                </div>
              </div>
            </el-tab-pane>
            <el-tab-pane label="打分统计" name="score">
              <div class="tab-pane-inner score-tab-inner">
                <el-row :gutter="20" class="stat-cards-row score-tab-summary-row">
                  <el-col :xs="24" :sm="12" :md="8">
                    <div class="stat-card stat-card-primary">
                      <div class="stat-icon"><i class="el-icon-star-on"></i></div>
                      <div class="stat-content">
                        <div class="stat-value">{{ scoreTotal }}</div>
                        <div class="stat-label">有效反馈数</div>
                      </div>
                    </div>
                  </el-col>
                </el-row>
                <div class="score-help-cards-wrap">
                  <div class="score-help-card">
                    <h4 class="score-help-card-title">有效反馈数</h4>
                    <p class="score-help-card-body">
                      在当前所选时间范围内，用户对带数值打分的回答所提交的评次数量；其数值等于下方「总打分分布」中「6分以下」「6–8分」「9–10分」三个档次次数之和。饼图与图例里，各分数段占比为：该分数段次数除以有效反馈总次数。
                    </p>
                  </div>
                  <div class="score-help-card">
                    <h4 class="score-help-card-title">说明</h4>
                    <p class="score-help-card-body">
                      <strong>总打分分布</strong>为全体用户的打分分布；<strong>联网评分分布</strong>为使用联网检索作答时的打分分布；<strong>知识库评分分布</strong>为仅走知识库作答时的打分分布。满意度划分：6分以下为「不满意」，6–8分为「满意」，9–10分为「特别满意」。
                    </p>
                  </div>
                </div>
                <div class="score-charts-row">
                  <div v-if="hasScoreData" class="score-chart-section">
                    <div class="score-chart-header">
                      <span class="score-chart-title">总打分分布</span>
                      <span class="score-chart-hint">共 {{ scoreTotal }} 次</span>
                    </div>
                    <div class="score-chart-wrap">
                      <div ref="scoreChart" class="score-chart"></div>
                      <div class="score-legend">
                        <div class="legend-item"><span class="dot below6"></span>6分以下：{{ scoreData.below6 }} ({{ scorePctBelow6 }})</div>
                        <div class="legend-item"><span class="dot range6to8"></span>6-8分：{{ scoreData.range6to8 }} ({{ scorePct6to8 }})</div>
                        <div class="legend-item"><span class="dot range9to10"></span>9-10分：{{ scoreData.range9to10 }} ({{ scorePct9to10 }})</div>
                      </div>
                    </div>
                  </div>
                  <div v-else class="score-chart-section score-chart-empty">
                    <div class="score-chart-header"><span class="score-chart-title">总打分分布</span></div>
                    <div class="score-empty-inline"><span>暂无评分数据</span></div>
                  </div>
                  <div v-if="hasWebSearchScoreData" class="score-chart-section">
                    <div class="score-chart-header">
                      <span class="score-chart-title">联网评分分布</span>
                      <span class="score-chart-hint">共 {{ webSearchTotal }} 次</span>
                    </div>
                    <div class="score-chart-wrap">
                      <div ref="scoreChartWeb" class="score-chart"></div>
                      <div class="score-legend">
                        <div class="legend-item"><span class="dot below6"></span>6分以下：{{ (scoreData.webSearchScore || {}).below6 || 0 }} ({{ webSearchPctBelow6 }})</div>
                        <div class="legend-item"><span class="dot range6to8"></span>6-8分：{{ (scoreData.webSearchScore || {}).range6to8 || 0 }} ({{ webSearchPct6to8 }})</div>
                        <div class="legend-item"><span class="dot range9to10"></span>9-10分：{{ (scoreData.webSearchScore || {}).range9to10 || 0 }} ({{ webSearchPct9to10 }})</div>
                      </div>
                    </div>
                  </div>
                  <div v-else class="score-chart-section score-chart-empty">
                    <div class="score-chart-header"><span class="score-chart-title">联网评分分布</span></div>
                    <div class="score-empty-inline"><span>暂无评分数据</span></div>
                  </div>
                  <div v-if="hasKnowledgeBaseScoreData" class="score-chart-section">
                    <div class="score-chart-header">
                      <span class="score-chart-title">知识库评分分布</span>
                      <span class="score-chart-hint">共 {{ knowledgeBaseTotal }} 次</span>
                    </div>
                    <div class="score-chart-wrap">
                      <div ref="scoreChartKb" class="score-chart"></div>
                      <div class="score-legend">
                        <div class="legend-item"><span class="dot below6"></span>6分以下：{{ (scoreData.knowledgeBaseScore || {}).below6 || 0 }} ({{ knowledgeBasePctBelow6 }})</div>
                        <div class="legend-item"><span class="dot range6to8"></span>6-8分：{{ (scoreData.knowledgeBaseScore || {}).range6to8 || 0 }} ({{ knowledgeBasePct6to8 }})</div>
                        <div class="legend-item"><span class="dot range9to10"></span>9-10分：{{ (scoreData.knowledgeBaseScore || {}).range9to10 || 0 }} ({{ knowledgeBasePct9to10 }})</div>
                      </div>
                    </div>
                  </div>
                  <div v-else class="score-chart-section score-chart-empty">
                    <div class="score-chart-header"><span class="score-chart-title">知识库评分分布</span></div>
                    <div class="score-empty-inline"><span>暂无评分数据</span></div>
                  </div>
                </div>
                <div class="section-card">
                  <div class="section-header">
                    <h3>打分反馈明细</h3>
                    <div class="detail-header-actions">
                      <el-select v-model="feedbackDetailsSatisfaction" placeholder="满意度" size="small" clearable class="detail-satisfaction-filter" @change="onSatisfactionFilterChange">
                        <el-option label="全部" value="" />
                        <el-option label="不满意" value="below6" />
                        <el-option label="满意" value="6to8" />
                        <el-option label="特别满意" value="9to10" />
                      </el-select>
                      <el-button type="primary" size="small" icon="el-icon-download" @click="exportFeedbackDetails">导出</el-button>
                    </div>
                  </div>
                  <el-table v-loading="feedbackDetailsLoading" :data="feedbackDetailsList || []" border size="small" class="score-detail-table">
                    <el-table-column type="index" label="序号" width="55" :index="feedbackDetailIndex" />
                    <el-table-column prop="question" label="问题" min-width="200" show-overflow-tooltip />
                    <el-table-column label="回答" min-width="140">
                      <template slot-scope="scope">
                        <span
                          v-if="hasAnswerText(scope.row)"
                          class="answer-preview-link"
                          @click="openAnswerPreview(scope.row)"
                        >{{ truncateAnswerCell(scope.row.answer) }}</span>
                        <span v-else>—</span>
                      </template>
                    </el-table-column>
                    <el-table-column label="绑定知识库(父级)" min-width="140" show-overflow-tooltip>
                      <template slot-scope="scope">
                        <span>{{ scope.row.boundKnowledgeParents || scope.row.bound_knowledge_parents || '—' }}</span>
                      </template>
                    </el-table-column>
                    <el-table-column prop="satisfaction" label="满意度" width="95" align="center">
                      <template slot-scope="scope">
                        <el-tag v-if="scope.row.score >= 1 && scope.row.score < 6" type="warning" size="mini">不满意</el-tag>
                        <el-tag v-else-if="scope.row.score >= 6 && scope.row.score <= 8" type="primary" size="mini">满意</el-tag>
                        <el-tag v-else-if="scope.row.score >= 9 && scope.row.score <= 10" type="success" size="mini">特别满意</el-tag>
                        <span v-else>-</span>
                      </template>
                    </el-table-column>
                    <el-table-column prop="reasonTags" label="原因标签" min-width="120" show-overflow-tooltip>
                      <template slot-scope="scope">
                        <span>{{ scope.row.reasonTags || '-' }}</span>
                      </template>
                    </el-table-column>
                    <el-table-column prop="feedbackContent" label="反馈原因" min-width="100" show-overflow-tooltip />
                    <el-table-column prop="chatModelName" label="大模型" min-width="140" show-overflow-tooltip>
                      <template slot-scope="scope">
                        <span>{{ scope.row.chatModelName || '-' }}</span>
                      </template>
                    </el-table-column>
                    <el-table-column prop="referenceSource" label="参考来源" width="85" align="center" />
                    <el-table-column prop="webSearchEngine" label="搜索引擎" min-width="200" show-overflow-tooltip>
                      <template slot-scope="scope">
                        <span>{{ formatSearchEngineDisplay(scope.row) }}</span>
                      </template>
                    </el-table-column>
                    <el-table-column prop="createTime" label="创建时间" width="155" />
                    <el-table-column prop="userKey" label="提问人" width="90" show-overflow-tooltip />
                  </el-table>
                  <div v-if="!(feedbackDetailsList || []).length && !feedbackDetailsLoading" class="score-detail-empty">暂无反馈明细</div>
                  <el-pagination
                    v-if="feedbackDetailsTotal > 0"
                    small
                    layout="total, prev, pager, next, sizes"
                    :total="feedbackDetailsTotal"
                    :current-page="feedbackDetailsPageNum"
                    :page-size="feedbackDetailsPageSize"
                    :page-sizes="[10, 20, 50]"
                    @current-change="onFeedbackDetailPageChange"
                    @size-change="onFeedbackDetailSizeChange"
                    class="detail-pagination"
                  />
                </div>
              </div>
            </el-tab-pane>
            <el-tab-pane label="用户分组统计" name="userGroup">
              <div class="tab-pane-inner">
                <div class="user-group-stats-fullbleed">
                  <div class="section-card">
                    <div class="section-header">
                      <h3>用户分组统计</h3>
                      <el-button type="primary" size="small" icon="el-icon-download" @click="exportUserGroupStats">导出</el-button>
                    </div>
                    <div class="metric-explain user-group-explain">
                      <p>按用户汇总所选时间内的数据：询问次数、数值打分反馈次数、知识分数（审核通过 1-5 分求和，驳回不计）、反馈建议。任一维度有数据即计入列表；询问/打分反馈/建议反馈按当前智能体统计，知识分数按申请人汇总（不限本智能体）。伙伴入口（partner:账号）与同账号合并展示。可点击列头排序。</p>
                    </div>
                    <el-table
                      v-loading="userGroupLoading"
                      :data="userGroupList || []"
                      border
                      size="small"
                      class="score-detail-table user-group-stats-table"
                      @sort-change="onUserGroupSortChange"
                    >
                      <el-table-column type="index" label="序号" width="56" :index="userGroupIndexBase" />
                      <el-table-column label="用户名称" min-width="180" show-overflow-tooltip class-name="user-group-name-col">
                        <template slot-scope="scope">
                          <span class="user-group-name-text">{{ scope.row.userName || scope.row.user_name || scope.row.userKey || scope.row.user_key || '—' }}</span>
                        </template>
                      </el-table-column>
                      <el-table-column label="询问次数" prop="queryCount" width="120" align="center" sortable="custom">
                        <template slot-scope="scope">{{ userGroupColNum(scope.row, 'query') }}</template>
                      </el-table-column>
                      <el-table-column label="反馈次数" prop="feedbackCount" width="120" align="center" sortable="custom">
                        <template slot-scope="scope">{{ userGroupColNum(scope.row, 'feedback') }}</template>
                      </el-table-column>
                      <el-table-column label="知识分数" prop="knowledgeScore" width="120" align="center" sortable="custom">
                        <template slot-scope="scope">{{ userGroupColNum(scope.row, 'knowledge') }}</template>
                      </el-table-column>
                      <el-table-column label="反馈建议" min-width="200" class-name="user-group-suggest-col">
                        <template slot-scope="scope">
                          <div class="user-group-suggest-cell">{{ formatSuggestionTexts(scope.row) }}</div>
                        </template>
                      </el-table-column>
                    </el-table>
                    <div v-if="!(userGroupList || []).length && !userGroupLoading" class="score-detail-empty">暂无数据</div>
                    <el-pagination
                      v-if="userGroupTotal > 0"
                      small
                      layout="total, prev, pager, next, sizes"
                      :total="userGroupTotal"
                      :current-page="userGroupPageNum"
                      :page-size="userGroupPageSize"
                      :page-sizes="[10, 20, 50]"
                      @current-change="onUserGroupPageChange"
                      @size-change="onUserGroupSizeChange"
                      class="detail-pagination"
                    />
                  </div>
                </div>
              </div>
            </el-tab-pane>
          </el-tabs>
          <el-tabs v-else v-model="statsTab" class="agent-stats-tabs">
            <el-tab-pane label="询问统计" name="inquiry">
              <div class="tab-pane-inner inquiry-only-wrap">
            <el-row :gutter="20" class="stat-cards-row">
              <el-col :xs="24" :sm="12" :md="8">
                <div class="stat-card stat-card-primary">
                  <div class="stat-icon"><i class="el-icon-chat-line-round"></i></div>
                  <div class="stat-content">
                    <div class="stat-value">{{ inquiryTotalQueries }}</div>
                    <div class="stat-label">询问次数</div>
                  </div>
                </div>
              </el-col>
              <el-col :xs="24" :sm="12" :md="8">
                <div class="stat-card stat-card-usage">
                  <div class="stat-icon"><i class="el-icon-s-data"></i></div>
                  <div class="stat-content">
                    <div class="stat-value">{{ formatPercent(scoreData.usageRate) }}</div>
                    <div class="stat-label">活跃使用率</div>
                  </div>
                </div>
              </el-col>
              <el-col :xs="24" :sm="12" :md="8">
                <div class="stat-card stat-card-info">
                  <div class="stat-icon"><i class="el-icon-circle-check"></i></div>
                  <div class="stat-content">
                    <div class="stat-value">{{ formatPercent(scoreData.onceResolvedRate) }}</div>
                    <div class="stat-label">一次解决率</div>
                  </div>
                </div>
              </el-col>
            </el-row>
            <div class="metric-explain">
              <p><strong>询问次数</strong>：在所选起止时间内，该智能体下用户发出的提问消息条数。</p>
              <p><strong>活跃使用率</strong>：活跃使用率 = （在指定周期内，至少提问过1次的去重用户数 / 智能体覆盖范围内的有效用户总数） × 100%</p>
              <p><strong>一次解决率</strong>：在所选起止时间内，只统计该智能体的助手回复。从未出现过「重新生成」的助手回复条数，除以该时段内助手回复总条数；若没有助手回复则为零。本页以百分比展示。</p>
            </div>
            <div class="section-card">
              <div class="section-header">
                <h3>用户提问详情</h3>
                <el-button type="primary" size="small" icon="el-icon-download" @click="exportQueryDetails">导出</el-button>
              </div>
              <el-table v-loading="queryDetailsLoading" :data="queryDetailsList || []" border size="small" class="score-detail-table">
                <el-table-column type="index" label="序号" width="55" :index="queryDetailIndex" />
                <el-table-column prop="question" label="问题" min-width="180" show-overflow-tooltip />
                <el-table-column label="回答" min-width="140">
                  <template slot-scope="scope">
                    <span
                      v-if="hasAnswerText(scope.row)"
                      class="answer-preview-link"
                      @click="openAnswerPreview(scope.row)"
                    >{{ truncateAnswerCell(scope.row.answer) }}</span>
                    <span v-else>—</span>
                  </template>
                </el-table-column>
                <el-table-column prop="referenceSource" label="参考来源" width="100" show-overflow-tooltip />
                <el-table-column prop="chatModelName" label="大模型" min-width="120" show-overflow-tooltip />
                <el-table-column prop="webSearchEngine" label="搜索引擎" min-width="160" show-overflow-tooltip />
                <el-table-column label="反馈分数" width="108" align="center">
                  <template slot-scope="scope">
                    <template v-if="scope.row.feedbackScore != null && scope.row.feedbackScore !== ''">
                      <el-tag v-if="Number(scope.row.feedbackScore) >= 1 && Number(scope.row.feedbackScore) < 6" type="warning" size="mini">{{ scope.row.feedbackScore }}</el-tag>
                      <el-tag v-else-if="Number(scope.row.feedbackScore) >= 6 && Number(scope.row.feedbackScore) <= 8" type="primary" size="mini">{{ scope.row.feedbackScore }}</el-tag>
                      <el-tag v-else-if="Number(scope.row.feedbackScore) >= 9 && Number(scope.row.feedbackScore) <= 10" type="success" size="mini">{{ scope.row.feedbackScore }}</el-tag>
                      <span v-else>{{ scope.row.feedbackScore }}</span>
                    </template>
                    <span v-else>—</span>
                  </template>
                </el-table-column>
                <el-table-column label="反馈内容" min-width="140" show-overflow-tooltip>
                  <template slot-scope="scope">
                    <span>{{ formatQueryDetailFeedbackContent(scope.row) }}</span>
                  </template>
                </el-table-column>
                <el-table-column prop="createTime" label="提问时间" width="155" />
                <el-table-column prop="userKey" label="提问人" width="90" show-overflow-tooltip />
              </el-table>
              <div v-if="!(queryDetailsList || []).length && !queryDetailsLoading" class="score-detail-empty">暂无提问详情</div>
              <el-pagination
                v-if="queryDetailsTotal > 0"
                small
                layout="total, prev, pager, next, sizes"
                :total="queryDetailsTotal"
                :current-page="queryDetailsPageNum"
                :page-size="queryDetailsPageSize"
                :page-sizes="[10, 20, 50]"
                @current-change="onQueryDetailPageChange"
                @size-change="onQueryDetailSizeChange"
                class="detail-pagination"
              />
            </div>
              </div>
            </el-tab-pane>
            <el-tab-pane label="用户分组统计" name="userGroup">
              <div class="tab-pane-inner">
                <div class="user-group-stats-fullbleed">
                  <div class="section-card">
                    <div class="section-header">
                      <h3>用户分组统计</h3>
                      <el-button type="primary" size="small" icon="el-icon-download" @click="exportUserGroupStats">导出</el-button>
                    </div>
                    <div class="metric-explain user-group-explain">
                      <p>按用户汇总所选时间内的数据：询问次数、数值打分反馈次数、知识分数（审核通过 1-5 分求和，驳回不计）、反馈建议。任一维度有数据即计入列表；询问/打分反馈/建议反馈按当前智能体统计，知识分数按申请人汇总（不限本智能体）。伙伴入口（partner:账号）与同账号合并展示。可点击列头排序。</p>
                    </div>
                    <el-table
                      v-loading="userGroupLoading"
                      :data="userGroupList || []"
                      border
                      size="small"
                      class="score-detail-table user-group-stats-table"
                      @sort-change="onUserGroupSortChange"
                    >
                      <el-table-column type="index" label="序号" width="56" :index="userGroupIndexBase" />
                      <el-table-column label="用户名称" min-width="180" show-overflow-tooltip class-name="user-group-name-col">
                        <template slot-scope="scope">
                          <span class="user-group-name-text">{{ scope.row.userName || scope.row.user_name || scope.row.userKey || scope.row.user_key || '—' }}</span>
                        </template>
                      </el-table-column>
                      <el-table-column label="询问次数" prop="queryCount" width="120" align="center" sortable="custom">
                        <template slot-scope="scope">{{ userGroupColNum(scope.row, 'query') }}</template>
                      </el-table-column>
                      <el-table-column label="反馈次数" prop="feedbackCount" width="120" align="center" sortable="custom">
                        <template slot-scope="scope">{{ userGroupColNum(scope.row, 'feedback') }}</template>
                      </el-table-column>
                      <el-table-column label="知识分数" prop="knowledgeScore" width="120" align="center" sortable="custom">
                        <template slot-scope="scope">{{ userGroupColNum(scope.row, 'knowledge') }}</template>
                      </el-table-column>
                      <el-table-column label="反馈建议" min-width="200" class-name="user-group-suggest-col">
                        <template slot-scope="scope">
                          <div class="user-group-suggest-cell">{{ formatSuggestionTexts(scope.row) }}</div>
                        </template>
                      </el-table-column>
                    </el-table>
                    <div v-if="!(userGroupList || []).length && !userGroupLoading" class="score-detail-empty">暂无数据</div>
                    <el-pagination
                      v-if="userGroupTotal > 0"
                      small
                      layout="total, prev, pager, next, sizes"
                      :total="userGroupTotal"
                      :current-page="userGroupPageNum"
                      :page-size="userGroupPageSize"
                      :page-sizes="[10, 20, 50]"
                      @current-change="onUserGroupPageChange"
                      @size-change="onUserGroupSizeChange"
                      class="detail-pagination"
                    />
                  </div>
                </div>
              </div>
            </el-tab-pane>
          </el-tabs>
        </template>
        <template v-else>
          <div class="score-empty">
            <i class="el-icon-document"></i>
            <p>暂无数据</p>
            <span class="score-empty-hint">请调整时间范围后重试</span>
          </div>
        </template>
      </template>
    </div>

    <el-dialog
      title="回答详情"
      :visible.sync="answerPreviewVisible"
      width="760px"
      append-to-body
      custom-class="stats-answer-preview-dialog"
      @closed="onAnswerPreviewClosed"
    >
      <div v-if="answerPreviewQuestion" class="stats-answer-preview-q">
        <div class="stats-answer-preview-label">问题</div>
        <div class="stats-answer-preview-q-text">{{ answerPreviewQuestion }}</div>
      </div>
      <div class="stats-answer-preview-label">回答</div>
      <div class="stats-answer-preview-body">
        <MarkdownPreview
          v-if="answerPreviewVisible && answerPreviewMarkdown"
          :key="'stats-ans-' + answerPreviewKey"
          :content="answerPreviewMarkdown"
          mermaid-lazy-mode="echo"
        />
        <div v-else class="stats-answer-preview-empty">暂无回答内容</div>
      </div>
    </el-dialog>
  </div>
</template>

<script>
import {
  getStatisticsAgentScore,
  getFeedbackDetails,
  getAgentQueryDetails,
  getAgentUserGroupStats,
  exportAgentUserGroupStats,
  list_agent,
  exportAgentQueryDetails
} from '@/api/knowledgeBaseManagement'
import * as echarts from 'echarts'
import MarkdownPreview from '@/components/MarkdownPreview'

export default {
  name: 'AgentScoreStats',
  components: { MarkdownPreview },
  data() {
    return {
      scoreDialogAgent: null,
      scoreDateRange: [],
      scoreData: null,
      scoreLoading: false,
      scoreChartInstance: null,
      scoreChartWebInstance: null,
      scoreChartKbInstance: null,
      feedbackDetailsList: [],
      feedbackDetailsTotal: 0,
      feedbackDetailsPageNum: 1,
      feedbackDetailsPageSize: 10,
      feedbackDetailsSatisfaction: '',
      feedbackDetailsLoading: false,
      _scoreDateFromOpen: true,
      statsTab: 'inquiry',
      agentStage: 'official',
      queryDetailsList: [],
      queryDetailsTotal: 0,
      queryDetailsPageNum: 1,
      queryDetailsPageSize: 10,
      queryDetailsLoading: false,
      userGroupList: [],
      userGroupTotal: 0,
      userGroupPageNum: 1,
      userGroupPageSize: 10,
      userGroupLoading: false,
      userGroupOrderBy: 'queryCount',
      userGroupOrderDir: 'desc',
      answerPreviewVisible: false,
      answerPreviewQuestion: '',
      answerPreviewMarkdown: '',
      answerPreviewKey: 0
    }
  },
  computed: {
    isTrial() {
      return this.agentStage === 'trial'
    },
    pageTitle() {
      return this.scoreDialogAgent ? `${this.scoreDialogAgent.name} - 数据统计` : '数据统计'
    },
    pageSubtitle() {
      return this.isTrial
        ? '询问统计、打分统计与用户分组统计'
        : '询问统计（指标与提问详情）与用户分组统计'
    },
    inquiryTotalQueries() {
      if (!this.scoreData || this.scoreData.totalQueries == null) return 0
      return Number(this.scoreData.totalQueries)
    },
    scoreTotal() {
      if (!this.scoreData) return 0
      return (this.scoreData.below6 || 0) + (this.scoreData.range6to8 || 0) + (this.scoreData.range9to10 || 0)
    },
    scorePctBelow6() {
      if (!this.scoreData || this.scoreTotal === 0) return '0%'
      return ((this.scoreData.below6 || 0) / this.scoreTotal * 100).toFixed(1) + '%'
    },
    scorePct6to8() {
      if (!this.scoreData || this.scoreTotal === 0) return '0%'
      return ((this.scoreData.range6to8 || 0) / this.scoreTotal * 100).toFixed(1) + '%'
    },
    scorePct9to10() {
      if (!this.scoreData || this.scoreTotal === 0) return '0%'
      return ((this.scoreData.range9to10 || 0) / this.scoreTotal * 100).toFixed(1) + '%'
    },
    hasScoreData() {
      return this.scoreTotal > 0
    },
    webSearchTotal() {
      const ws = this.scoreData && this.scoreData.webSearchScore
      if (!ws) return 0
      return (ws.below6 || 0) + (ws.range6to8 || 0) + (ws.range9to10 || 0)
    },
    knowledgeBaseTotal() {
      const kb = this.scoreData && this.scoreData.knowledgeBaseScore
      if (!kb) return 0
      return (kb.below6 || 0) + (kb.range6to8 || 0) + (kb.range9to10 || 0)
    },
    hasWebSearchScoreData() {
      return this.webSearchTotal > 0
    },
    webSearchPctBelow6() {
      if (!this.webSearchTotal) return '0%'
      const ws = this.scoreData && this.scoreData.webSearchScore
      return ws ? (((ws.below6 || 0) / this.webSearchTotal * 100).toFixed(1) + '%') : '0%'
    },
    webSearchPct6to8() {
      if (!this.webSearchTotal) return '0%'
      const ws = this.scoreData && this.scoreData.webSearchScore
      return ws ? (((ws.range6to8 || 0) / this.webSearchTotal * 100).toFixed(1) + '%') : '0%'
    },
    webSearchPct9to10() {
      if (!this.webSearchTotal) return '0%'
      const ws = this.scoreData && this.scoreData.webSearchScore
      return ws ? (((ws.range9to10 || 0) / this.webSearchTotal * 100).toFixed(1) + '%') : '0%'
    },
    knowledgeBasePctBelow6() {
      if (!this.knowledgeBaseTotal) return '0%'
      const kb = this.scoreData && this.scoreData.knowledgeBaseScore
      return kb ? (((kb.below6 || 0) / this.knowledgeBaseTotal * 100).toFixed(1) + '%') : '0%'
    },
    knowledgeBasePct6to8() {
      if (!this.knowledgeBaseTotal) return '0%'
      const kb = this.scoreData && this.scoreData.knowledgeBaseScore
      return kb ? (((kb.range6to8 || 0) / this.knowledgeBaseTotal * 100).toFixed(1) + '%') : '0%'
    },
    knowledgeBasePct9to10() {
      if (!this.knowledgeBaseTotal) return '0%'
      const kb = this.scoreData && this.scoreData.knowledgeBaseScore
      return kb ? (((kb.range9to10 || 0) / this.knowledgeBaseTotal * 100).toFixed(1) + '%') : '0%'
    },
    hasKnowledgeBaseScoreData() {
      return this.knowledgeBaseTotal > 0
    },
    feedbackDetailIndex() {
      return (this.feedbackDetailsPageNum - 1) * this.feedbackDetailsPageSize + 1
    },
    queryDetailIndex() {
      return (this.queryDetailsPageNum - 1) * this.queryDetailsPageSize + 1
    },
    /** 与 queryDetailIndex 相同：Element UI 用 i = $index + index（数字） */
    userGroupIndexBase() {
      const page = Number(this.userGroupPageNum) || 1
      const size = Number(this.userGroupPageSize) || 10
      return (page - 1) * size + 1
    }
  },
  watch: {
    '$route.params.agentId'() {
      this.disposeCharts()
      this.initFromRoute()
      this.feedbackDetailsPageNum = 1
      this.feedbackDetailsSatisfaction = ''
      this.queryDetailsPageNum = 1
      this.userGroupPageNum = 1
      this.statsTab = 'inquiry'
      this.resetDateRange()
      this.$nextTick(async () => {
        this._scoreDateFromOpen = false
        await this.hydrateStageIfMissing()
        this.loadScoreData()
      })
    },
    '$route.query.stage'() {
      const prevTrial = this.agentStage === 'trial'
      this.initFromRoute()
      if ((this.agentStage === 'trial') !== prevTrial) {
        this.statsTab = 'inquiry'
        this.queryDetailsPageNum = 1
        this.userGroupPageNum = 1
        this.feedbackDetailsPageNum = 1
        this.feedbackDetailsSatisfaction = ''
        this.disposeCharts()
      }
      if (!this._scoreDateFromOpen) {
        this.$nextTick(() => this.loadScoreData())
      }
    },
    statsTab(name) {
      if (name === 'score' && this.isTrial) {
        this.$nextTick(() => {
          this.afterScoreDataLoaded()
        })
      }
      if (name === 'userGroup') {
        this.$nextTick(() => {
          if (this.scoreData) {
            this.loadUserGroupStats()
          }
        })
      }
    },
    isTrial: {
      handler() {
        this.normalizeStatsTabForStage()
      },
      immediate: true
    }
  },
  async created() {
    this.scoreLoading = true
    this.initFromRoute()
    await this.hydrateStageIfMissing()
    this.normalizeStatsTabForStage()
    this.resetDateRange()
    this.$nextTick(() => {
      this._scoreDateFromOpen = false
      this.loadScoreData()
    })
  },
  beforeDestroy() {
    this.disposeCharts()
  },
  methods: {
    initFromRoute() {
      const id = this.$route.params.agentId
      const name = this.$route.query.name
      const rawStage = this.$route.query.stage
      if (rawStage != null && String(rawStage).trim() !== '') {
        const stageNorm = String(rawStage).trim().toLowerCase()
        this.agentStage = stageNorm === 'trial' ? 'trial' : 'official'
      } else {
        this.agentStage = 'official'
      }
      this.scoreDialogAgent = {
        id: id != null && id !== '' ? Number(id) : null,
        name: (name && String(name).trim()) || (id != null ? `智能体 #${id}` : '')
      }
    },
    /** 路由未带 stage 时（收藏夹/直链），用列表接口回补尝试识别试运营，避免 Tab 丢失 */
    async hydrateStageIfMissing() {
      const raw = this.$route.query.stage
      if (raw != null && String(raw).trim() !== '') {
        return
      }
      const id = this.scoreDialogAgent && this.scoreDialogAgent.id
      if (!id) return
      try {
        const res = await list_agent({ pageNum: 1, pageSize: 999, name: '' })
        if (!res || res.code !== 200) return
        const rows = res.rows || []
        const row = rows.find(a => Number(a.id) === Number(id))
        if (row && String(row.stage || '').trim().toLowerCase() === 'trial') {
          this.agentStage = 'trial'
        }
      } catch (e) {
        /* 保持 official */
      }
    },
    resetDateRange() {
      this._scoreDateFromOpen = true
      const end = new Date()
      const start = new Date()
      start.setMonth(start.getMonth() - 1)
      this.scoreDateRange = [this.formatDateTime(start), this.formatDateTime(end)]
    },
    disposeCharts() {
      if (this.scoreChartInstance) {
        this.scoreChartInstance.dispose()
        this.scoreChartInstance = null
      }
      if (this.scoreChartWebInstance) {
        this.scoreChartWebInstance.dispose()
        this.scoreChartWebInstance = null
      }
      if (this.scoreChartKbInstance) {
        this.scoreChartKbInstance.dispose()
        this.scoreChartKbInstance = null
      }
      this.feedbackDetailsList = []
      this.feedbackDetailsTotal = 0
      this.queryDetailsList = []
      this.queryDetailsTotal = 0
      this.userGroupList = []
      this.userGroupTotal = 0
    },
    /** 正式环境无「打分统计」Tab，避免 v-model 仍为 score 导致 el-tabs 内部读 undefined.length */
    normalizeStatsTabForStage() {
      if (!this.isTrial && this.statsTab === 'score') {
        this.statsTab = 'inquiry'
      }
    },
    formatDateTime(d) {
      const pad = (n) => String(n).padStart(2, '0')
      return (
        d.getFullYear() +
        '-' +
        pad(d.getMonth() + 1) +
        '-' +
        pad(d.getDate()) +
        ' ' +
        pad(d.getHours()) +
        ':' +
        pad(d.getMinutes()) +
        ':' +
        pad(d.getSeconds())
      )
    },
    onScoreDateChange() {
      if (this._scoreDateFromOpen) return
      this.feedbackDetailsPageNum = 1
      this.queryDetailsPageNum = 1
      this.userGroupPageNum = 1
      this.loadScoreData()
    },
    formatPercent(val) {
      if (val == null || val === '' || isNaN(Number(val))) return '0%'
      return (Number(val) * 100).toFixed(1) + '%'
    },
    formatQueryDetailFeedbackContent(row) {
      if (!row || row.feedbackContent == null) return '—'
      const t = String(row.feedbackContent).trim()
      return t || '—'
    },
    hasAnswerText(row) {
      return !!(row && row.answer != null && String(row.answer).trim())
    },
    truncateAnswerCell(text) {
      const s = String(text || '').replace(/\s+/g, ' ').trim()
      if (!s) return '—'
      return s.length > 48 ? s.slice(0, 48) + '…' : s
    },
    prepareAnswerMarkdown(raw) {
      let s = String(raw || '')
      s = s.replace(/<(redacted_thinking|think|thinking)\b[^>]*>[\s\S]*?<\/\1>/gi, '')
      s = s.replace(/<(redacted_thinking|think|thinking)\b[^>]*>[\s\S]*$/gi, '')
      return s.trim()
    },
    openAnswerPreview(row) {
      if (!this.hasAnswerText(row)) return
      this.answerPreviewQuestion = row.question ? String(row.question).trim() : ''
      this.answerPreviewMarkdown = this.prepareAnswerMarkdown(row.answer)
      this.answerPreviewKey += 1
      this.answerPreviewVisible = true
    },
    onAnswerPreviewClosed() {
      this.answerPreviewQuestion = ''
      this.answerPreviewMarkdown = ''
    },
    async loadScoreData() {
      if (!this.scoreDialogAgent || !this.scoreDialogAgent.id) return
      this._scoreDateFromOpen = false
      this.scoreLoading = true
      this.scoreData = null
      const timeoutMs = 15000
      const timeoutPromise = new Promise((_, reject) => {
        setTimeout(() => reject(new Error('请求超时')), timeoutMs)
      })
      try {
        const [startDate, endDate] = this.scoreDateRange || []
        const res = await Promise.race([
          getStatisticsAgentScore({
            agentId: this.scoreDialogAgent.id,
            startDate: startDate || '',
            endDate: endDate || ''
          }),
          timeoutPromise
        ])
        const payload = res && res.data !== undefined ? res.data : res
        const raw = (payload && typeof payload === 'object') ? payload : {}
        const ws = raw.webSearchScore || {}
        const kb = raw.knowledgeBaseScore || {}
        this.scoreData = {
          totalQueries: raw.totalQueries != null ? Number(raw.totalQueries) : 0,
          below6: raw.below6 != null ? Number(raw.below6) : 0,
          range6to8: raw.range6to8 != null ? Number(raw.range6to8) : 0,
          range9to10: raw.range9to10 != null ? Number(raw.range9to10) : 0,
          usageRate: raw.usageRate != null ? Number(raw.usageRate) : 0,
          onceResolvedRate: raw.onceResolvedRate != null ? Number(raw.onceResolvedRate) : 0,
          webSearchScore: {
            below6: ws.below6 != null ? Number(ws.below6) : 0,
            range6to8: ws.range6to8 != null ? Number(ws.range6to8) : 0,
            range9to10: ws.range9to10 != null ? Number(ws.range9to10) : 0,
            total: ws.total != null ? Number(ws.total) : 0
          },
          knowledgeBaseScore: {
            below6: kb.below6 != null ? Number(kb.below6) : 0,
            range6to8: kb.range6to8 != null ? Number(kb.range6to8) : 0,
            range9to10: kb.range9to10 != null ? Number(kb.range9to10) : 0,
            total: kb.total != null ? Number(kb.total) : 0
          }
        }
        await this.loadQueryDetails()
        if (this.statsTab === 'userGroup') {
          await this.loadUserGroupStats()
        }
        this.$nextTick(() => {
          this.afterScoreDataLoaded()
        })
      } catch (e) {
        this.scoreData = {
          totalQueries: 0,
          below6: 0,
          range6to8: 0,
          range9to10: 0,
          usageRate: 0,
          onceResolvedRate: 0,
          webSearchScore: {},
          knowledgeBaseScore: {}
        }
        this.$message.error(e && e.message ? e.message : '加载失败，请稍后重试')
      } finally {
        this.scoreLoading = false
      }
    },
    afterScoreDataLoaded() {
      if (!(this.isTrial && this.statsTab === 'score')) {
        return
      }
      this.loadFeedbackDetails()
      setTimeout(() => {
        try {
          this.renderScoreCharts()
        } catch (err) {
          console.warn('渲染图表失败:', err)
        }
      }, 350)
    },
    async loadQueryDetails() {
      if (!this.scoreDialogAgent || !this.scoreDialogAgent.id) return
      const [startDate, endDate] = this.scoreDateRange || []
      this.queryDetailsLoading = true
      try {
        const res = await getAgentQueryDetails({
          agentId: this.scoreDialogAgent.id,
          startDate: startDate || '',
          endDate: endDate || '',
          pageNum: this.queryDetailsPageNum,
          pageSize: this.queryDetailsPageSize
        })
        const payload = (res && res.data !== undefined) ? res.data : res
        const rows = (payload && payload.rows) || (res && res.rows) || []
        const total = (payload && payload.total != null) ? Number(payload.total) : (res && res.total != null ? Number(res.total) : 0)
        this.queryDetailsList = rows
        this.queryDetailsTotal = total
      } catch (e) {
        this.queryDetailsList = []
        this.queryDetailsTotal = 0
        if (e && e.response && e.response.status === 403) {
          this.$message.warning('无权限查看询问统计详情')
        }
      } finally {
        this.queryDetailsLoading = false
      }
    },
    onQueryDetailPageChange(page) {
      this.queryDetailsPageNum = page
      this.loadQueryDetails()
    },
    onQueryDetailSizeChange(size) {
      this.queryDetailsPageSize = size
      this.queryDetailsPageNum = 1
      this.loadQueryDetails()
    },
    exportQueryDetails() {
      if (!this.scoreDialogAgent || !this.scoreDialogAgent.id) return
      const [startDate, endDate] = this.scoreDateRange || []
      if (!startDate || !endDate) {
        this.$message.warning('请先选择时间范围')
        return
      }
      exportAgentQueryDetails(
        {
          agentId: this.scoreDialogAgent.id,
          startDate,
          endDate
        },
        `询问统计用户提问详情_${new Date().getTime()}.xlsx`
      )
    },
    userGroupColNum(row, kind) {
      if (!row) return 0
      if (kind === 'query') {
        const v = row.queryCount != null ? row.queryCount : row.query_count
        return v != null ? Number(v) : 0
      }
      if (kind === 'knowledge') {
        const v = row.knowledgeScore != null ? row.knowledgeScore : row.knowledge_score
        return v != null ? Number(v) : 0
      }
      const v = row.feedbackCount != null ? row.feedbackCount : row.feedback_count
      return v != null ? Number(v) : 0
    },
    formatSuggestionTexts(row) {
      if (!row) return '—'
      const t = row.suggestionTexts != null ? row.suggestionTexts : row.suggestion_texts
      if (t == null || String(t).trim() === '') return '—'
      return String(t)
    },
    onUserGroupSortChange({ prop, order }) {
      const map = {
        queryCount: 'queryCount',
        feedbackCount: 'feedbackCount',
        knowledgeScore: 'knowledgeScore'
      }
      this.userGroupOrderBy = map[prop] || 'queryCount'
      this.userGroupOrderDir = order === 'ascending' ? 'asc' : 'desc'
      this.userGroupPageNum = 1
      this.loadUserGroupStats()
    },
    async loadUserGroupStats() {
      if (!this.scoreDialogAgent || !this.scoreDialogAgent.id) return
      const [startDate, endDate] = this.scoreDateRange || []
      if (!startDate || !endDate) {
        this.userGroupList = []
        this.userGroupTotal = 0
        return
      }
      this.userGroupLoading = true
      try {
        const res = await getAgentUserGroupStats({
          agentId: this.scoreDialogAgent.id,
          startDate,
          endDate,
          pageNum: this.userGroupPageNum,
          pageSize: this.userGroupPageSize,
          orderBy: this.userGroupOrderBy,
          orderDir: this.userGroupOrderDir
        })
        const payload = (res && res.data !== undefined) ? res.data : res
        const rows = (payload && payload.rows) || (res && res.rows) || []
        const total = (payload && payload.total != null) ? Number(payload.total) : (res && res.total != null ? Number(res.total) : 0)
        this.userGroupList = rows
        this.userGroupTotal = total
      } catch (e) {
        this.userGroupList = []
        this.userGroupTotal = 0
        if (e && e.response && e.response.status === 403) {
          this.$message.warning('无权限查看用户分组统计')
        }
      } finally {
        this.userGroupLoading = false
      }
    },
    onUserGroupPageChange(page) {
      this.userGroupPageNum = page
      this.loadUserGroupStats()
    },
    onUserGroupSizeChange(size) {
      this.userGroupPageSize = size
      this.userGroupPageNum = 1
      this.loadUserGroupStats()
    },
    exportUserGroupStats() {
      if (!this.scoreDialogAgent || !this.scoreDialogAgent.id) return
      const [startDate, endDate] = this.scoreDateRange || []
      if (!startDate || !endDate) {
        this.$message.warning('请先选择时间范围')
        return
      }
      exportAgentUserGroupStats(
        {
          agentId: this.scoreDialogAgent.id,
          startDate,
          endDate,
          orderBy: this.userGroupOrderBy,
          orderDir: this.userGroupOrderDir
        },
        `用户分组统计_${new Date().getTime()}.xlsx`
      )
    },
    renderScoreCharts() {
      const pieOption = (below6, range6to8, range9to10, total) => {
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
            ].filter(d => d.value > 0)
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
      }
      if (this.$refs.scoreChart && this.scoreData && this.hasScoreData) {
        if (this.scoreChartInstance) {
          this.scoreChartInstance.dispose()
          this.scoreChartInstance = null
        }
        this.scoreChartInstance = echarts.init(this.$refs.scoreChart)
        this.scoreChartInstance.setOption(pieOption(this.scoreData.below6, this.scoreData.range6to8, this.scoreData.range9to10, this.scoreTotal))
        this.scoreChartInstance.resize()
      }
      if (this.$refs.scoreChartWeb && this.hasWebSearchScoreData) {
        const ws = this.scoreData.webSearchScore || {}
        if (this.scoreChartWebInstance) {
          this.scoreChartWebInstance.dispose()
          this.scoreChartWebInstance = null
        }
        this.scoreChartWebInstance = echarts.init(this.$refs.scoreChartWeb)
        this.scoreChartWebInstance.setOption(pieOption(ws.below6, ws.range6to8, ws.range9to10, this.webSearchTotal))
        this.scoreChartWebInstance.resize()
      }
      if (this.$refs.scoreChartKb && this.hasKnowledgeBaseScoreData) {
        const kb = this.scoreData.knowledgeBaseScore || {}
        if (this.scoreChartKbInstance) {
          this.scoreChartKbInstance.dispose()
          this.scoreChartKbInstance = null
        }
        this.scoreChartKbInstance = echarts.init(this.$refs.scoreChartKb)
        this.scoreChartKbInstance.setOption(pieOption(kb.below6, kb.range6to8, kb.range9to10, this.knowledgeBaseTotal))
        this.scoreChartKbInstance.resize()
      }
    },
    async loadFeedbackDetails() {
      if (!this.scoreDialogAgent || !this.scoreDialogAgent.id) return
      const [startDate, endDate] = this.scoreDateRange || []
      this.feedbackDetailsLoading = true
      try {
        const res = await getFeedbackDetails({
          agentId: this.scoreDialogAgent.id,
          startDate: startDate || '',
          endDate: endDate || '',
          satisfaction: this.feedbackDetailsSatisfaction || undefined,
          pageNum: this.feedbackDetailsPageNum,
          pageSize: this.feedbackDetailsPageSize
        })
        const payload = (res && res.data !== undefined) ? res.data : res
        const rows = (payload && payload.rows) || (res && res.rows) || []
        const total = (payload && payload.total != null) ? Number(payload.total) : (res && res.total != null ? Number(res.total) : 0)
        this.feedbackDetailsList = rows
        this.feedbackDetailsTotal = total
      } catch (e) {
        this.feedbackDetailsList = []
        this.feedbackDetailsTotal = 0
        if (e && e.response && e.response.status === 403) {
          this.$message.warning('无权限查看用户提问详情')
        }
      } finally {
        this.feedbackDetailsLoading = false
      }
    },
    onSatisfactionFilterChange() {
      this.feedbackDetailsPageNum = 1
      this.loadFeedbackDetails()
    },
    onFeedbackDetailPageChange(page) {
      this.feedbackDetailsPageNum = page
      this.loadFeedbackDetails()
    },
    onFeedbackDetailSizeChange(size) {
      this.feedbackDetailsPageSize = size
      this.feedbackDetailsPageNum = 1
      this.loadFeedbackDetails()
    },
    /** 搜索引擎列：拼接对话模型名称与联网检索引擎（与导出一致） */
    formatSearchEngineDisplay(row) {
      if (!row) return '-'
      const m = (row.chatModelName && String(row.chatModelName).trim()) || ''
      const s = (row.webSearchEngine && String(row.webSearchEngine).trim()) || ''
      if (m && s) return `${m} / ${s}`
      if (m) return m
      if (s) return s
      return '-'
    },
    /** 按当前时间范围与满意度筛选导出 Excel（与表格条件一致） */
    exportFeedbackDetails() {
      if (!this.scoreDialogAgent || !this.scoreDialogAgent.id) return
      const [startDate, endDate] = this.scoreDateRange || []
      if (!startDate || !endDate) {
        this.$message.warning('请先选择时间范围')
        return
      }
      const params = {
        agentId: this.scoreDialogAgent.id,
        startDate,
        endDate
      }
      if (this.feedbackDetailsSatisfaction) {
        params.satisfaction = this.feedbackDetailsSatisfaction
      }
      this.download('know/statistics/agent/feedback-details/export', params, `用户提问详情_${new Date().getTime()}.xlsx`)
    }
  }
}
</script>

<style lang="scss" scoped>
/* 与统计首页 statistics/index.vue 一致的页面骨架 */
.statistics-container {
  padding: 16px;
  background: #f5f7fa;
  min-height: calc(100vh - 84px);
}
.overview-cards {
  margin-bottom: 24px;
  background: linear-gradient(135deg, #ffffff 0%, #f8fafc 100%);
  border-radius: 12px;
  padding: 24px;
  box-shadow: 0 2px 12px rgba(0, 0, 0, 0.06);
  border: 1px solid rgba(0, 0, 0, 0.04);
}
.overview-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 16px;
  margin-bottom: 24px;
  padding-bottom: 20px;
  border-bottom: 1px solid rgba(0, 0, 0, 0.06);
}
.overview-title-wrap {
  display: flex;
  flex-direction: column;
  gap: 4px;
  .overview-title {
    margin: 0;
    font-size: 20px;
    font-weight: 600;
    color: #1a1a2e;
    letter-spacing: 0.5px;
  }
}
.overview-subtitle {
  font-size: 13px;
  color: #64748b;
}
.overview-controls {
  display: flex;
  align-items: center;
  gap: 12px;
}
.overview-date-picker {
  ::v-deep .el-range-input { background: #fff; }
}
.stat-cards-row {
  margin-bottom: -20px;
  .el-col { margin-bottom: 20px; }
}
.stat-card {
  display: flex;
  align-items: center;
  padding: 20px 22px;
  border-radius: 12px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
  background: #fff;
  border: 1px solid rgba(0, 0, 0, 0.04);
  transition: transform 0.2s, box-shadow 0.2s;
  &:hover {
    transform: translateY(-2px);
    box-shadow: 0 6px 16px rgba(0, 0, 0, 0.1);
  }
  .stat-icon {
    width: 52px;
    height: 52px;
    border-radius: 12px;
    display: flex;
    align-items: center;
    justify-content: center;
    font-size: 24px;
    margin-right: 18px;
    flex-shrink: 0;
  }
  .stat-content { flex: 1; min-width: 0; }
  .stat-value {
    font-size: 26px;
    font-weight: 700;
    color: #1a1a2e;
    letter-spacing: -0.5px;
    line-height: 1.2;
  }
  .stat-label {
    font-size: 13px;
    color: #64748b;
    margin-top: 6px;
  }
  &.stat-card-primary .stat-icon {
    background: linear-gradient(135deg, #eff6ff 0%, #dbeafe 100%);
    color: #3b82f6;
  }
  &.stat-card-usage .stat-icon {
    background: linear-gradient(135deg, #fef2f2 0%, #fecaca 100%);
    color: #ef4444;
  }
  &.stat-card-info .stat-icon {
    background: linear-gradient(135deg, #f0f9ff 0%, #e0f2fe 100%);
    color: #0ea5e9;
  }
}
.user-group-explain {
  margin-bottom: 12px;
}
.metric-explain {
  font-size: 12px;
  color: #64748b;
  line-height: 1.55;
  margin-bottom: 12px;
  padding: 10px 14px;
  background: #f1f5f9;
  border-radius: 8px;
  border: 1px solid #e2e8f0;
  p { margin: 0; }
  p + p { margin-top: 8px; }
}
.chart-legend-tip {
  font-size: 12px;
  color: #64748b;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  padding: 10px 14px;
  margin-bottom: 16px;
  line-height: 1.5;
  .tip-label { font-weight: 500; color: #475569; }
}
.section-card {
  background: #fff;
  border-radius: 8px;
  padding: 16px;
  margin-bottom: 16px;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.08);
}
/* 打分 Tab：覆盖部分主题下 el-tab-pane 内容居中 */
.tab-pane-inner.score-tab-inner {
  text-align: left !important;
  width: 100%;
}
.score-tab-inner .stat-cards-row {
  text-align: left;
}
.agent-stats-tabs {
  margin-top: 8px;
  text-align: left !important;
  &::v-deep .el-tabs__header {
    margin: 0 0 20px;
    border: none;
  }
  &::v-deep .el-tabs__nav-wrap {
    margin-bottom: 0;
    &::after {
      display: none;
    }
  }
  &::v-deep .el-tabs__nav-scroll {
    overflow: visible;
  }
  &::v-deep .el-tabs__nav {
    float: none;
    display: flex;
    width: 100%;
    box-sizing: border-box;
    align-items: stretch;
    gap: 0;
    padding: 4px;
    border-radius: 12px;
    background: linear-gradient(180deg, #e8edf5 0%, #e2e8f0 100%);
    border: 1px solid #cdd5e1;
    box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.65);
  }
  &::v-deep .el-tabs__item {
    flex: 1;
    text-align: center;
    height: auto;
    min-height: 38px;
    line-height: 1.35;
    padding: 9px 16px;
    margin: 0;
    border: none;
    border-radius: 9px;
    font-size: 14px;
    font-weight: 500;
    color: #64748b;
    background: transparent;
    transition: color 0.2s ease, background 0.2s ease, box-shadow 0.2s ease;
    &:focus.is-focus.is-active:not(:active) {
      box-shadow: none;
    }
    &:hover {
      color: #334155;
    }
    &.is-active {
      color: #1d4ed8;
      font-weight: 600;
      background: #fff;
      box-shadow: 0 2px 8px rgba(15, 23, 42, 0.1), 0 1px 2px rgba(15, 23, 42, 0.06);
    }
  }
  &::v-deep .el-tabs__active-bar {
    display: none;
  }
  &::v-deep .el-tabs__body {
    text-align: left !important;
    width: 100%;
  }
  &::v-deep .el-tabs__content {
    overflow: visible;
    text-align: left !important;
    width: 100%;
  }
  &::v-deep .el-tab-pane {
    text-align: left !important;
    width: 100%;
  }
}
.score-help-cards-wrap {
  text-align: left !important;
  width: 100%;
  display: block;
}
.score-help-card {
  display: flex;
  align-items: flex-start;
  gap: 10px 12px;
  width: 100%;
  box-sizing: border-box;
  margin-bottom: 12px;
  padding: 14px 16px;
  text-align: left !important;
  background: linear-gradient(180deg, #f1f4f8 0%, #ebeff5 100%);
  border: 1px solid #dce2eb;
  border-radius: 10px;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.06);
}
.score-help-card-title {
  flex-shrink: 0;
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: #1a1a2e;
  line-height: 1.65;
  text-align: left !important;
  white-space: nowrap;
}
.score-help-card-body {
  flex: 1;
  min-width: 0;
  margin: 0;
  font-size: 13px;
  color: #475569;
  line-height: 1.65;
  text-align: left !important;
}
.section-header {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 16px;
  h3 { margin: 0; font-size: 16px; flex: 1; color: #1a1a2e; }
}
.detail-header-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}
.detail-satisfaction-filter {
  width: 120px;
}
.score-page-loading {
  padding: 48px 24px;
  text-align: center;
  color: #64748b;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
  i {
    font-size: 28px;
    color: #1990ff;
  }
}
.score-empty {
  padding: 40px 24px;
  text-align: center;
  color: #94a3b8;
  i {
    font-size: 48px;
    display: block;
    margin-bottom: 12px;
    opacity: 0.5;
  }
  p {
    margin: 0 0 8px 0;
    font-size: 15px;
    color: #64748b;
  }
  .score-empty-hint {
    font-size: 12px;
    color: #94a3b8;
  }
}
.score-charts-row {
  display: flex;
  gap: 16px;
  flex-wrap: wrap;
}
.score-chart-section {
  flex: 1;
  min-width: 260px;
  padding: 16px;
  background: #fafbfc;
  border-radius: 12px;
  border: 1px solid #eef1f5;
}
.score-chart-section.score-chart-empty {
  display: flex;
  flex-direction: column;
  .score-empty-inline {
    flex: 1;
    display: flex;
    align-items: center;
    justify-content: center;
    min-height: 160px;
    color: #94a3b8;
    font-size: 13px;
  }
}
.score-chart-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
  .score-chart-title {
    font-size: 14px;
    font-weight: 600;
    color: #334155;
  }
  .score-chart-hint {
    font-size: 12px;
    color: #94a3b8;
  }
}
.score-chart-wrap {
  .score-chart {
    width: 100%;
    height: 180px;
    min-height: 160px;
  }
  .score-legend {
    margin-top: 14px;
    padding-top: 12px;
    border-top: 1px dashed #e2e8f0;
    display: flex;
    flex-wrap: wrap;
    gap: 10px 16px;
    font-size: 12px;
    color: #475569;
    .legend-item {
      display: flex;
      align-items: center;
      .dot {
        display: inline-block;
        width: 10px;
        height: 10px;
        border-radius: 50%;
        margin-right: 6px;
        flex-shrink: 0;
      }
      .dot.below6 { background: #E6A23C; }
      .dot.range6to8 { background: #F2C94C; }
      .dot.range9to10 { background: #67C23A; }
    }
  }
}
.score-detail-table {
  margin-bottom: 12px;
  &::v-deep .el-table__body-wrapper {
    max-height: none !important;
  }
}
/* 用户分组统计：与 overview-cards 同宽平铺，表格占满横向空间 */
.user-group-stats-fullbleed {
  margin-left: -24px;
  margin-right: -24px;
  padding-left: 24px;
  padding-right: 24px;
  width: calc(100% + 48px);
  box-sizing: border-box;
}
.user-group-stats-table {
  width: 100% !important;
  &::v-deep .el-table__body-wrapper,
  &::v-deep .el-table__header-wrapper {
    width: 100% !important;
  }
  &::v-deep table {
    width: 100% !important;
    table-layout: auto;
  }
  &::v-deep td.user-group-name-col .cell,
  &::v-deep th.user-group-name-col .cell {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .user-group-name-text {
    display: inline-block;
    max-width: 100%;
    vertical-align: middle;
  }
  &::v-deep td.user-group-suggest-col .cell {
    white-space: normal;
    line-height: 1.45;
  }
  .user-group-suggest-cell {
    white-space: pre-line;
    word-break: break-word;
    max-height: 120px;
    overflow-y: auto;
    font-size: 12px;
    color: #475569;
    text-align: left;
  }
}
.score-detail-empty {
  text-align: center;
  padding: 24px;
  color: #94a3b8;
  font-size: 13px;
}
.detail-pagination {
  display: flex;
  justify-content: center;
  padding: 8px 0;
}
.tab-pane-inner {
  padding-top: 16px;
}
.inquiry-only-wrap {
  padding-top: 4px;
}
.answer-preview-link {
  color: #2563eb;
  cursor: pointer;
  line-height: 1.4;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  word-break: break-word;
}
.answer-preview-link:hover {
  color: #1d4ed8;
  text-decoration: underline;
}
</style>

<style lang="scss">
.stats-answer-preview-dialog {
  .el-dialog__body {
    padding: 12px 20px 20px;
  }
}
.stats-answer-preview-label {
  font-size: 13px;
  font-weight: 600;
  color: #374151;
  margin: 0 0 8px;
}
.stats-answer-preview-q {
  margin-bottom: 16px;
  padding-bottom: 12px;
  border-bottom: 1px solid #e5e7eb;
}
.stats-answer-preview-q-text {
  font-size: 14px;
  color: #111827;
  line-height: 1.55;
  white-space: pre-wrap;
  word-break: break-word;
}
.stats-answer-preview-body {
  max-height: min(65vh, 640px);
  overflow: auto;
  -webkit-overflow-scrolling: touch;
  padding-right: 4px;
}
.stats-answer-preview-empty {
  color: #9ca3af;
  font-size: 13px;
  text-align: center;
  padding: 32px 0;
}
@media (max-width: 768px) {
  .stats-answer-preview-dialog {
    width: calc(100vw - 24px) !important;
    max-width: 100% !important;
  }
  .stats-answer-preview-body {
    max-height: calc(100vh - 220px);
  }
}
</style>
