import request from '@/utils/request'

export function listMyInstances() {
  return request({
    url: '/know/partner/my-instances',
    method: 'get'
  })
}

export function getInstanceDetail(instanceId) {
  return request({
    url: '/know/partner/instances/' + instanceId,
    method: 'get'
  })
}

export function installCatalogSkill(catalogId) {
  return request({
    url: '/know/partner/catalog/' + catalogId + '/install',
    method: 'post'
  })
}

export function uninstallInstance(instanceId) {
  return request({
    url: '/know/partner/instances/' + instanceId,
    method: 'delete'
  })
}

export function listPublicCatalog(query) {
  return request({
    url: '/know/partner/catalog/public',
    method: 'get',
    params: query
  })
}

export function getInstanceWorkspace(instanceId) {
  return request({
    url: '/know/partner/instances/' + instanceId + '/workspace',
    method: 'get'
  })
}

export function getPartnerWorkspace() {
  return request({
    url: '/know/partner/workspace',
    method: 'get'
  })
}

export function listPartnerSkillModels(params) {
  return request({
    url: '/know/partner/skill-models',
    method: 'get',
    params
  })
}

export function getPartnerPreferences() {
  return request({
    url: '/know/partner/preferences',
    method: 'get'
  })
}

export function savePartnerPreferences(data) {
  return request({
    url: '/know/partner/preferences',
    method: 'put',
    data
  })
}

export function partnerChatGetThread() {
  return request({
    url: '/know/partner/chat/thread',
    method: 'get'
  })
}

export function listPartnerAgents() {
  return request({
    url: '/know/partner/agents',
    method: 'get'
  })
}

export function partnerChatGetMessages(sessionId) {
  return request({
    url: '/know/partner/chat/messages/' + sessionId,
    method: 'get'
  })
}

export function partnerChatAppendMessage(data) {
  return request({
    url: '/know/partner/chat/message',
    method: 'post',
    data
  })
}

export function partnerChatSend(data) {
  return request({
    url: '/know/partner/chat/send',
    method: 'post',
    data: data || {},
    timeout: 1800000
  })
}

export function partnerAgentStreamUrl() {
  const base = process.env.VUE_APP_BASE_API || ''
  return `${base}/know/partner/chat/agent/stream`
}

export function partnerChatDeleteMessage(messageId) {
  return request({
    url: '/know/partner/chat/message/' + messageId,
    method: 'delete'
  })
}

export function partnerChatClearThread() {
  return request({
    url: '/know/partner/chat/thread/clear',
    method: 'post'
  })
}
