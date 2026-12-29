import request from '@/utils/request'
import { getToken } from '@/utils/auth'

/**
 * 技能模拟流式对话（POST SSE），需自行解析正文（可用 @/utils/skillMockStreamSse.consumeSkillMockStreamResponse）。
 * JSON body：message、attachmentUrls、sessionId；对话编辑技能时可传 refineSkill: true。
 */
export function mockSkillStreamUrl(id) {
  const base = process.env.VUE_APP_BASE_API || ''
  return base + '/know/skill/' + id + '/mock-stream'
}

/**
 * @param {number|string} id 技能 id
 * @param {{ message: string, attachmentUrls?: string[], sessionId?: number|string, refineSkill?: boolean }} payload
 * @param {AbortSignal} [signal]
 */
export function fetchMockSkillStream(id, payload, signal) {
  const body =
    typeof payload === 'string'
      ? { message: payload || '', attachmentUrls: [], sessionId: null }
      : {
          message: (payload && payload.message) || '',
          attachmentUrls: (payload && payload.attachmentUrls) || [],
          sessionId: payload && payload.sessionId != null ? payload.sessionId : null,
          ...(payload && payload.refineSkill === true ? { refineSkill: true } : {})
        }
  return fetch(mockSkillStreamUrl(id), {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'text/event-stream',
      Authorization: 'Bearer ' + getToken()
    },
    body: JSON.stringify(body),
    signal
  })
}

export function listSkill(query) {
  return request({
    url: '/know/skill/list',
    method: 'get',
    params: query
  })
}

export function getSkill(id) {
  return request({
    url: '/know/skill/' + id,
    method: 'get'
  })
}

/**
 * body.files：技能包；可选 draft_skill_id/draftSkillId 收尾更新创建向导草稿。
 */
export function addSkill(data) {
  return request({
    url: '/know/skill',
    method: 'post',
    data
  })
}

export function updateSkill(id, data) {
  return request({
    url: '/know/skill/' + id,
    method: 'put',
    data
  })
}

export function delSkill(ids) {
  return request({
    url: '/know/skill/' + ids,
    method: 'delete'
  })
}

export function publishSkill(id) {
  return request({
    url: '/know/skill/' + id + '/publish',
    method: 'post'
  })
}

/** 对外发布（同时开通页面 + API） */
export function externalPublishSkill(id) {
  return request({
    url: '/know/skill/' + id + '/external-publish',
    method: 'post'
  })
}

/** 对外下线 */
export function externalOfflineSkill(id) {
  return request({
    url: '/know/skill/' + id + '/external-offline',
    method: 'post'
  })
}

/** 平台内查询对外发布状态 */
export function getSkillPublishInfo(id) {
  return request({
    url: '/know/skill/' + id + '/publish-info',
    method: 'get'
  })
}

/** 公开发布详情（免登录） */
export function getPublicSkillDetail(publishKey) {
  return request({
    url: '/public/skill/detail',
    method: 'get',
    params: { publishKey }
  })
}

/** 发布页使用：技能信息（需登录） */
export function getPublicSkillInfo(publishKey) {
  return request({
    url: '/public/skill/info',
    method: 'get',
    params: { publishKey }
  })
}

const PUBLIC_SKILL_CHAT = '/public/skill/chat'

export function publicSkillChatListSessions(publishKey) {
  return request({
    url: PUBLIC_SKILL_CHAT + '/sessions',
    method: 'get',
    params: { publishKey }
  })
}

export function publicSkillChatCreateSession(publishKey, title) {
  return request({
    url: PUBLIC_SKILL_CHAT + '/session',
    method: 'post',
    params: { publishKey, title: title || '新会话' }
  })
}

export function publicSkillChatDeleteSession(sessionId) {
  return request({
    url: PUBLIC_SKILL_CHAT + '/session/' + sessionId,
    method: 'delete'
  })
}

export function publicSkillChatUpdateSessionTitle(sessionId, title) {
  return request({
    url: PUBLIC_SKILL_CHAT + '/session/' + sessionId,
    method: 'put',
    data: { title }
  })
}

export function publicSkillChatGetMessages(sessionId) {
  return request({
    url: PUBLIC_SKILL_CHAT + '/messages/' + sessionId,
    method: 'get'
  })
}

export function publicSkillChatAppendMessage(data) {
  return request({
    url: PUBLIC_SKILL_CHAT + '/message',
    method: 'post',
    data
  })
}

export function publicSkillChatDeleteMessage(messageId) {
  return request({
    url: PUBLIC_SKILL_CHAT + '/message/' + messageId,
    method: 'delete'
  })
}

/**
 * 对外发布技能非流式发送
 * @param {string} publishKey
 * @param {{ sessionId, userMessageId, message?, attachmentUrls? }} data
 */
export function publicSkillChatSend(publishKey, data) {
  return request({
    url: PUBLIC_SKILL_CHAT + '/send',
    method: 'post',
    params: { publishKey },
    data: data || {},
    timeout: 1800000
  })
}

export function setSkillVisibility(id, isPublic) {
  return request({
    url: '/know/skill/' + id + '/visibility',
    method: 'put',
    data: { isPublic }
  })
}

/** 技能使用页：会话列表 */
export function skillChatListSessions(skillId) {
  return request({
    url: '/know/skill/chat/sessions',
    method: 'get',
    params: { skillId }
  })
}

export function skillChatCreateSession(skillId, title) {
  return request({
    url: '/know/skill/chat/session',
    method: 'post',
    params: { skillId, title: title || '新会话' }
  })
}

export function skillChatDeleteSession(sessionId) {
  return request({
    url: '/know/skill/chat/session/' + sessionId,
    method: 'delete'
  })
}

export function skillChatUpdateSessionTitle(sessionId, title) {
  return request({
    url: '/know/skill/chat/session/' + sessionId,
    method: 'put',
    data: { title }
  })
}

export function skillChatGetMessages(sessionId) {
  return request({
    url: '/know/skill/chat/messages/' + sessionId,
    method: 'get'
  })
}

export function skillChatAppendMessage(data) {
  return request({
    url: '/know/skill/chat/message',
    method: 'post',
    data
  })
}

export function skillChatDeleteMessage(messageId) {
  return request({
    url: '/know/skill/chat/message/' + messageId,
    method: 'delete'
  })
}

/**
 * 技能对话整包发送（非流式）：用户消息需已入库；返回助手消息与引用元数据。
 * @param {{ skillId: number|string, sessionId: number|string, userMessageId: number|string, message: string, attachmentUrls?: string[], refineSkill?: boolean }} data
 */
export function skillChatSend(data) {
  return request({
    url: '/know/skill/chat/send',
    method: 'post',
    data: data || {},
    timeout: 1800000
  })
}

/** 从 zip 解压到技能工作区（覆盖同名目录下已有文件） */
export function importSkillWorkspaceZip(formData, params) {
  return request({
    url: '/know/skill/workspace/import-zip',
    method: 'post',
    params: params || {},
    data: formData,
    timeout: 120000
  })
}

/** 第一步「下一步」：在服务器上创建工作区磁盘并确保 {@code ai_skill} 草稿，返回状态中含 skillId */
export function initSkillWorkspace(data) {
  return request({
    url: '/know/skill/workspace/init',
    method: 'post',
    data
  })
}

/** 将 SKILL.md 写回工作区磁盘 */
export function saveSkillWorkspaceSkillMd(data) {
  return request({
    url: '/know/skill/workspace/skill-md',
    method: 'put',
    data
  })
}

/**
 * 一键生成下发的附属路径文件增量写入磁盘（禁止写入 SKILL.md，请改用 saveSkillWorkspaceSkillMd）。
 */
export function mergeSkillWorkspaceFiles(data) {
  return request({
    url: '/know/skill/workspace/merge-files',
    method: 'post',
    data: data || {}
  })
}

export function deleteSkillWorkspaceFile(params) {
  return request({
    url: '/know/skill/workspace/file',
    method: 'delete',
    params
  })
}

/** 模型工厂：根据 name/displayName/description/tags 一键生成 SKILL.md 与按需附属路径（JSON 字段 content、files） */
export function generateSkillMd(data, requestConfig) {
  return request({
    url: '/know/skill/generate-skill-md',
    method: 'post',
    data,
    ...(requestConfig || {})
  })
}

/**
 * 公开端已发布技能列表（无鉴权）：供 agentChat 公开页技能选择。
 * 返回 [{ publishKey, skillId, displayName, name, description, iconUrl }]
 */
export function listPublicSkills() {
  return request({
    url: '/public/skill/list',
    method: 'get'
  })
}
