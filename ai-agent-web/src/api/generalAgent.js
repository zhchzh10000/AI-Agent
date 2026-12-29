import request from '@/utils/request'

/** 查询通用智能体配置 */
export function getGeneralAgentConfig() {
  return request({
    url: '/know/general/config',
    method: 'get'
  })
}

/** 更新通用智能体配置 */
export function updateGeneralAgentConfig(data) {
  return request({
    url: '/know/general/config',
    method: 'put',
    data: data
  })
}

/** 通用智能体审计会话分页 */
export function listGeneralAuditSessions(query) {
  return request({
    url: '/know/general/audit/sessions',
    method: 'get',
    params: query
  })
}

/** 通用智能体审计消息详情 */
export function getGeneralAuditMessages(sessionId) {
  return request({
    url: '/know/general/audit/messages/' + sessionId,
    method: 'get'
  })
}
