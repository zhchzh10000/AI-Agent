import request from '@/utils/request'

/** 定时任务表单选项：可见智能体 + 已启用模型 */
export function getScheduleOptions () {
  return request({
    url: '/know/schedules/options',
    method: 'get'
  })
}

/** 当前用户任务列表 */
export function listSchedules (config) {
  return request({
    url: '/know/schedules',
    method: 'get',
    ...(config || {})
  })
}

/** 创建任务 */
export function createSchedule (data) {
  return request({
    url: '/know/schedules',
    method: 'post',
    data
  })
}

/** 编辑任务 */
export function updateSchedule (id, data) {
  return request({
    url: '/know/schedules/' + id,
    method: 'put',
    data
  })
}

/** 删除任务 */
export function deleteSchedule (id) {
  return request({
    url: '/know/schedules/' + id,
    method: 'delete'
  })
}

/** 暂停任务 */
export function pauseSchedule (id) {
  return request({
    url: '/know/schedules/' + id + '/pause',
    method: 'post'
  })
}

/** 恢复任务 */
export function resumeSchedule (id) {
  return request({
    url: '/know/schedules/' + id + '/resume',
    method: 'post'
  })
}

/** 立即执行，返回 runId */
export function executeSchedule (id) {
  return request({
    url: '/know/schedules/' + id + '/execute',
    method: 'post'
  })
}

/** 执行历史；before 为上一批最后一条运行 ID */
export function getScheduleHistory (id, before) {
  return request({
    url: '/know/schedules/' + id + '/history',
    method: 'get',
    params: before ? { before } : {}
  })
}

/** 运行中进度；轮询失败不弹全局提示 */
export function getScheduleProgress (id) {
  return request({
    url: '/know/schedules/' + id + '/progress',
    method: 'get',
    skipErrorHandler: true
  })
}

/** 标记已读；轮询失败不弹全局提示 */
export function markScheduleRead (id, through) {
  return request({
    url: '/know/schedules/' + id + '/read/' + through,
    method: 'post',
    skipErrorHandler: true
  })
}

/** 工作模式定时任务草案：按会话倒序游标分页（每页 30 条） */
export function listScheduleProposals (sessionId, beforeId) {
  return request({
    url: '/know/schedules/proposals',
    method: 'get',
    headers: { skipErrorHandler: true },
    params: {
      sessionId,
      ...(beforeId != null ? { beforeId } : {})
    }
  })
}

/** 确认草案并创建定时任务 */
export function confirmScheduleProposal (id) {
  return request({
    url: '/know/schedules/proposals/' + id + '/confirm',
    method: 'post',
    headers: { skipErrorHandler: true }
  })
}

/** 取消草案 */
export function cancelScheduleProposal (id) {
  return request({
    url: '/know/schedules/proposals/' + id + '/cancel',
    method: 'post',
    headers: { skipErrorHandler: true }
  })
}
