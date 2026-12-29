import request from '@/utils/request'
import { saveAs } from 'file-saver'

/** 创建任务 */
export function batchQaCreateTask(data) {
  return request({ url: '/know/batch-qa/tasks', method: 'post', data })
}

/** 更新任务 */
export function batchQaUpdateTask(taskId, data) {
  return request({ url: '/know/batch-qa/tasks/' + taskId, method: 'put', data })
}

export function batchQaGetTask(taskId) {
  return request({ url: '/know/batch-qa/tasks/' + taskId, method: 'get' })
}

/** 当前任务下所有已评分明细的满意度分布（与智能体打分统计结构一致） */
export function batchQaTaskRatingStats(taskId) {
  return request({ url: '/know/batch-qa/tasks/' + taskId + '/rating-stats', method: 'get' })
}

/** 任务分页（pageNum、pageSize，可选 name 按任务名模糊过滤）；兼容旧版仅认 limit 的后端可继续传 limit */
export function batchQaPageTasks(params) {
  return request({ url: '/know/batch-qa/tasks', method: 'get', params })
}

export function batchQaListTasks(limit) {
  return batchQaPageTasks({ pageNum: 1, pageSize: limit, limit })
}

/** 删除任务（逻辑删除；存在排队中/进行中的执行时后端会拒绝） */
export function batchQaDeleteTask(taskId) {
  return request({ url: '/know/batch-qa/tasks/' + taskId, method: 'delete' })
}

export function batchQaStartRun(taskId) {
  return request({ url: '/know/batch-qa/tasks/' + taskId + '/runs', method: 'post' })
}

/** 重试执行记录中的失败/超时明细 */
export function batchQaRetryFailed(runId) {
  return request({ url: '/know/batch-qa/runs/' + runId + '/retry-failed', method: 'post' })
}

export function batchQaGetRun(runId) {
  return request({ url: '/know/batch-qa/runs/' + runId, method: 'get' })
}

export function batchQaPageRuns(params) {
  return request({ url: '/know/batch-qa/runs', method: 'get', params })
}

export function batchQaCancelRun(runId) {
  return request({ url: '/know/batch-qa/runs/' + runId + '/cancel', method: 'post' })
}

/** 删除执行记录 */
export function batchQaDeleteRun(runId) {
  return request({ url: '/know/batch-qa/runs/' + runId, method: 'delete' })
}

export function batchQaPageItems(runId, params) {
  return request({ url: '/know/batch-qa/runs/' + runId + '/items', method: 'get', params })
}

/** 对比评分：勾选的多条执行记录 id 列表（顺序与表格勾选一致） */
export function batchQaCompareRating(runIdsInOrder) {
  return request({ url: '/know/batch-qa/compare-rating', method: 'post', data: runIdsInOrder })
}

/** 单条明细人工评分（1～10 分，与强反馈一致 + 可选备注） */
export function batchQaPutItemRating(itemId, data) {
  return request({ url: '/know/batch-qa/items/' + itemId + '/rating', method: 'put', data })
}

function postCsvBlob(url, body, filename) {
  return request({
    url,
    method: 'post',
    data: body,
    responseType: 'blob'
  }).then((data) => {
    const blob = new Blob([data], { type: 'text/csv;charset=utf-8' })
    saveAs(blob, filename)
  })
}

export function batchQaExportLong(runIds) {
  return postCsvBlob('/know/batch-qa/export/long', runIds, 'batch_qa_long.csv')
}

export function batchQaExportWide(runId) {
  return postCsvBlob('/know/batch-qa/export/wide', [runId], 'batch_qa_wide.csv')
}

export function batchQaExportMergedWide(runIdsInOrder) {
  return postCsvBlob('/know/batch-qa/export/merged-wide', runIdsInOrder, 'batch_qa_merged_wide.csv')
}
