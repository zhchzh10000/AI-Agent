import request from '@/utils/request'
import { getToken } from '@/utils/auth'

export function listSessions(query) {
  return request({
    url: '/know/agent/workbench/sessions',
    method: 'get',
    params: query || {}
  })
}

export function createSession(data) {
  return request({
    url: '/know/agent/workbench/sessions',
    method: 'post',
    data: data || {}
  })
}

export function renameSession(id, title) {
  return request({
    url: '/know/agent/workbench/sessions/' + id,
    method: 'put',
    data: { title }
  })
}

export function deleteSession(id) {
  return request({
    url: '/know/agent/workbench/sessions/' + id,
    method: 'delete'
  })
}

export function listMessages(sessionId) {
  return request({
    url: '/know/agent/workbench/sessions/' + sessionId + '/messages',
    method: 'get'
  })
}

export function listSkills() {
  return request({
    url: '/know/agent/workbench/skills',
    method: 'get'
  })
}

export function setSkillEnabled(instanceId, enabled) {
  return request({
    url: '/know/agent/workbench/skills/' + instanceId + '/enabled',
    method: 'put',
    data: { enabled }
  })
}

export function getSkillMaxEnabled() {
  return request({
    url: '/know/agent/workbench/skills/max-enabled',
    method: 'get'
  })
}

export function adminListSkills() {
  return request({
    url: '/know/agent/workbench/admin/skills',
    method: 'get'
  })
}

export function adminSkillDetail(skillId) {
  return request({
    url: '/know/agent/workbench/admin/skills/' + skillId,
    method: 'get'
  })
}

export function adminImportSkill(file, scope) {
  const data = new FormData()
  data.append('file', file)
  if (scope) data.append('scope', scope)
  return request({
    url: '/know/agent/workbench/admin/skills/import',
    method: 'post',
    data,
    timeout: 120000
  })
}

export function adminDeleteSkill(skillId) {
  return request({
    url: '/know/agent/workbench/admin/skills/' + skillId,
    method: 'delete'
  })
}

export function listMcpServers() {
  return request({
    url: '/know/agent/workbench/mcp/servers',
    method: 'get'
  })
}

export function setMcpServerEnabled(serverId, enabled) {
  return request({
    url: '/know/agent/workbench/mcp/servers/' + serverId + '/enabled',
    method: 'put',
    data: { enabled }
  })
}

export function refreshMcpServer(serverId) {
  return request({
    url: '/know/agent/workbench/mcp/servers/' + serverId + '/refresh',
    method: 'post'
  })
}

export function setMcpToolEnabled(serverId, toolName, enabled) {
  return request({
    url: '/know/agent/workbench/mcp/servers/' + serverId + '/tools/' + encodeURIComponent(toolName) + '/enabled',
    method: 'put',
    data: { enabled }
  })
}

export function adminListMcpServers() {
  return request({
    url: '/know/agent/workbench/admin/mcp/servers',
    method: 'get'
  })
}

export function adminCreateMcpServer(data) {
  return request({
    url: '/know/agent/workbench/admin/mcp/servers',
    method: 'post',
    data
  })
}

export function adminUpdateMcpServer(serverId, data) {
  return request({
    url: '/know/agent/workbench/admin/mcp/servers/' + serverId,
    method: 'put',
    data
  })
}

export function adminDeleteMcpServer(serverId) {
  return request({
    url: '/know/agent/workbench/admin/mcp/servers/' + serverId,
    method: 'delete'
  })
}

export function adminTestMcpServer(serverId) {
  return request({
    url: '/know/agent/workbench/admin/mcp/servers/' + serverId + '/test',
    method: 'post'
  })
}

export function listArtifacts(sessionId) {
  return request({
    url: '/know/agent/workbench/artifacts',
    method: 'get',
    params: { sessionId }
  })
}

export function downloadArtifact(artifactId) {
  return request({
    url: '/know/agent/workbench/artifacts/' + artifactId,
    method: 'get',
    responseType: 'blob'
  })
}

export function cancelRun(runId) {
  return request({
    url: '/know/agent/workbench/runs/' + runId + '/cancel',
    method: 'post'
  })
}

export function getRun(runId) {
  return request({
    url: '/know/agent/workbench/runs/' + runId,
    method: 'get'
  })
}

export function getActiveRun(sessionId) {
  return request({
    url: '/know/agent/workbench/sessions/' + sessionId + '/active-run',
    method: 'get'
  })
}

export function getRunEvents(runId, afterSeq) {
  return request({
    url: '/know/agent/workbench/runs/' + runId + '/events',
    method: 'get',
    params: { afterSeq: afterSeq || 0 }
  })
}

export function workbenchStreamUrl() {
  const base = process.env.VUE_APP_BASE_API || ''
  return base + '/know/agent/workbench/stream'
}

export function workbenchToken() {
  return getToken()
}

export function listAuditRuns(query) {
  return request({
    url: '/know/agent/workbench/audit/runs',
    method: 'get',
    params: query || {}
  })
}

export function getAuditRun(runId) {
  return request({
    url: '/know/agent/workbench/audit/runs/' + runId,
    method: 'get'
  })
}

/**
 * 供 agentChat 统一模式使用的适配器，方法签名与 chatApi 对齐。
 */
export const workbenchChatApi = {
  getSessions: (params = {}) => listSessions({ agentUniqueKey: params.uniqueKey || params.agentUniqueKey }),
  createSession: (params = {}) => createSession({
    agentUniqueKey: params.uniqueKey || params.agentUniqueKey,
    title: params.title
  }),
  getMessages: (sessionId) => listMessages(sessionId),
  updateSession: (sessionId, title) => renameSession(sessionId, title),
  deleteSession: (sessionId) => deleteSession(sessionId),
  setSessionTop: () => Promise.resolve({ code: 200 })
}

export function getSkillCapabilities() {
  return request({
    url: '/know/agent/workbench/skills/capabilities',
    method: 'get'
  })
}

export function getSkillDetail(instanceId) {
  return request({
    url: '/know/agent/workbench/skills/' + instanceId,
    method: 'get'
  })
}

export function importPrivateSkill(file, scope) {
  const data = new FormData()
  data.append('file', file)
  if (scope) data.append('scope', scope)
  return request({
    url: '/know/agent/workbench/skills/import',
    method: 'post',
    data,
    timeout: 120000
  })
}

export function deletePrivateSkill(instanceId) {
  return request({
    url: '/know/agent/workbench/skills/' + instanceId,
    method: 'delete'
  })
}

export function applySkillPublish(instanceId, data) {
  return request({
    url: '/know/agent/workbench/skills/' + instanceId + '/publish-apply',
    method: 'post',
    data: data || {}
  })
}

export function getPublishReviewers() {
  return request({
    url: '/know/agent/workbench/skills/publish-reviewers',
    method: 'get'
  })
}

export function cancelSkillPublish(instanceId) {
  return request({
    url: '/know/agent/workbench/skills/' + instanceId + '/publish-cancel',
    method: 'post'
  })
}

export function getSkillPublishStatus(instanceId) {
  return request({
    url: '/know/agent/workbench/skills/' + instanceId + '/publish-status',
    method: 'get'
  })
}

export function offlineOwnSkill(instanceId, reason) {
  return request({
    url: '/know/agent/workbench/skills/' + instanceId + '/offline',
    method: 'post',
    data: { reason }
  })
}

export function renameSkill(instanceId, name) {
  return request({
    url: '/know/agent/workbench/skills/' + instanceId + '/rename',
    method: 'put',
    data: { name }
  })
}

export function adminListPublishRequests(params) {
  return request({
    url: '/know/agent/workbench/admin/skill-publish',
    method: 'get',
    params: params || {}
  })
}

export function getPublishRequestDetail(requestId) {
  return request({
    url: '/know/agent/workbench/admin/skill-publish/' + requestId,
    method: 'get'
  })
}

export function getPublishRequestLogs(requestId) {
  return request({
    url: '/know/agent/workbench/admin/skill-publish/' + requestId + '/logs',
    method: 'get'
  })
}

export function adminReviewPublishRequest(requestId, data) {
  return request({
    url: '/know/agent/workbench/admin/skill-publish/' + requestId,
    method: 'put',
    data: data || {}
  })
}

export function adminReassignPublishRequest(requestId, data) {
  return request({
    url: '/know/agent/workbench/admin/skill-publish/' + requestId + '/reassign',
    method: 'put',
    data: data || {}
  })
}

export function adminOfflineSkill(skillId, reason) {
  return request({
    url: '/know/agent/workbench/admin/skills/' + skillId + '/offline',
    method: 'post',
    data: { reason }
  })
}

export function adminExemptPublishSkill(skillId, reason) {
  return request({
    url: '/know/agent/workbench/admin/skills/' + skillId + '/publish',
    method: 'post',
    data: { reason }
  })
}

export function getSkillFileContent(instanceId, path) {
  return request({
    url: '/know/agent/workbench/skills/' + instanceId + '/files/content',
    method: 'get',
    params: { path }
  })
}

export function getPublishFileContent(requestId, path) {
  return request({
    url: '/know/agent/workbench/admin/skill-publish/' + requestId + '/files/content',
    method: 'get',
    params: { path }
  })
}

export function downloadSkillFile(instanceId, path) {
  return request({
    url: '/know/agent/workbench/skills/' + instanceId + '/files/download',
    method: 'get',
    params: { path },
    responseType: 'blob'
  })
}

export function downloadPublishFile(requestId, path) {
  return request({
    url: '/know/agent/workbench/admin/skill-publish/' + requestId + '/files/download',
    method: 'get',
    params: { path },
    responseType: 'blob'
  })
}

export function getAdminSkillFileContent(skillId, path) {
  return request({
    url: '/know/agent/workbench/admin/skills/' + skillId + '/files/content',
    method: 'get',
    params: { path }
  })
}

export function downloadAdminSkillFile(skillId, path) {
  return request({
    url: '/know/agent/workbench/admin/skills/' + skillId + '/files/download',
    method: 'get',
    params: { path },
    responseType: 'blob'
  })
}
