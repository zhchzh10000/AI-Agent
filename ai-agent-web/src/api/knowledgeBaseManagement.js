import request, { download } from '@/utils/request'
import { isManualKbSupplementMessageId, normalizeSupplementSessionId } from '@/utils/chatKbSupplement'

export function listIndex(data) {
    return request({
        url: '/know/knowledge/index',
        method: 'get',
        params: data
    })
}
/** 他部门共享知识库卡片列表 */
export function listSharedIndex(data) {
    return request({
        url: '/know/knowledge/shared/index',
        method: 'get',
        params: data
    })
}
// 获取知识库列表（用于下拉选择）
export function list(data) {
    return request({
        url: '/know/knowledge/index',
        method: 'get',
        params: data || {}
    })
}
export function add_knowledge(data) {
    return request({
        url: '/know/knowledge',
        method: 'post',
        data: data
    })
}
export function edit_knowledge(id, data) {
    return request({
        url: '/know/knowledge/' + id,
        method: 'put',
        data: data
    })
}
export function del_knowledge(ids) {
    return request({
        url: '/know/knowledge/' + ids,
        method: 'delete'
    })
}
export const data_list = (id) => {
    return request({
        url: '/know/data/list',
        method: 'get',
        params: id
    })
}
export function add_data(data) {
    return request({
        url: '/know/documents',
        method: 'post',
        data: data
    })
}
export function edit_data1(id, data, params) {
    return request({
        url: '/know/documents/' + id,
        method: 'put',
        data: data,
        params: params
    })
}
export function edit_data(id, data) {
    return request({
        url: '/know/documents/' + id,
        method: 'put',
        data: data
    })
}
export function del_data(ids) {
    return request({
        url: '/know/documents/' + ids,
        method: 'delete',
    })
}
// 获取知识库树形结构
export function knowledge_tree(data) {
    return request({
        url: '/know/knowledge/tree',
        method: 'get',
        params: data
    })
}
/** 他部门共享知识库树（仅含已共享二级目录） */
export function shared_knowledge_tree(data) {
    return request({
        url: '/know/knowledge/shared/tree',
        method: 'get',
        params: data
    })
}
/** 切换二级知识库共享状态；deptIds 空/不传表示全部其他部门 */
export function toggle_knowledge_share(id, shared, deptIds) {
    return request({
        url: '/know/knowledge/' + id + '/share',
        method: 'put',
        data: {
            shared: !!shared,
            deptIds: Array.isArray(deptIds) ? deptIds : []
        }
    })
}

/** 查询共享部门范围 */
export function get_knowledge_share_depts(id) {
    return request({
        url: '/know/knowledge/' + id + '/share-depts',
        method: 'get'
    })
}
export function tokens(data) {
    return request({
        url: '/know/documents/tokens',
        method: 'post',
        data: data
    })
}
export const data_getInfo = (id) => {
    return request({
        url: '/know/data/getInfo/' + id,
        method: 'get',
    })
}
export const setLike = (id, data) => {
    return request({
        url: '/know/data/setLike/' + id,
        method: 'get',
        params: data
    })
}
export const docList = (data) => {
    return request({
        url: '/know/documents/list',
        method: 'get',
        params: data
    })
}
export const docDetail = (id, config = {}) => {
    return request({
        url: '/know/documents/' + id,
        method: 'get',
        ...config
    })
}

/** 仅重新生成 HTML 预览（异步） */
export function docPreviewRetry(id) {
    return request({
        url: '/know/documents/' + id + '/preview/retry',
        method: 'post'
    })
}
export const doc_status = (id, params) => {
    return request({
        url: '/know/documents/status/' + id,
        method: 'put',
        params: params || {}
    })
}
/** 重新处理知识库文档 */
export function rehandle(id) {
    return request({
        url: '/know/documents/rehandle/' + id,
        method: 'put'
    })
}
/** 非 TEXT 文档重新上传文件（替换后重新解析，成功后进待审核） */
export function replaceFile(id, formData) {
    return request({
        url: '/know/documents/' + id + '/replace-file',
        method: 'post',
        data: formData
    })
}
/** 文档审核（通过/驳回） */
export function documentAudit(id, data) {
    return request({
        url: '/know/documents/audit/' + id,
        method: 'put',
        data
    })
}
/** 批量审核（管理员/部门经理），驳回时 data.comment 必填 */
export function documentAuditBatch(data) {
    return request({
        url: '/know/documents/audit/batch',
        method: 'post',
        data
    })
}
/** 重新提交审核 */
export function documentResubmit(id) {
    return request({
        url: '/know/documents/resubmit/' + id,
        method: 'put'
    })
}
/** 撤回待审核文档（创建人操作，先写入审核记录再删除） */
export function documentWithdraw(id) {
    return request({
        url: '/know/documents/withdraw/' + id,
        method: 'put'
    })
}
/** 审核记录列表 */
export function documentAuditList(params) {
    return request({
        url: '/know/documents/audit/list',
        method: 'get',
        params
    })
}
/** 获取审核记录内容快照（审核时的文档内容） */
export function documentAuditSnapshot(auditId) {
    return request({
        url: '/know/documents/audit/snapshot/' + auditId,
        method: 'get'
    })
}
/** 审核权限（是否部门经理，用于控制通过/驳回/撤回按钮） */
export function documentAuditPermission() {
    return request({
        url: '/know/documents/audit/permission',
        method: 'get'
    })
}
/** 文档流程节点列表（按文档ID） */
export function documentFlow(documentId) {
    return request({
        url: '/know/documents/flow/' + documentId,
        method: 'get'
    })
}
/** 流程节点文件内容 */
export function documentFlowSnapshot(flowId) {
    return request({
        url: '/know/documents/flow/snapshot/' + flowId,
        method: 'get'
    })
}
/** 文档处理队列状态（处理中/待处理/并发上限），供文档列表页与统计首页轮询回显 */
export function getProcessStatus() {
    return request({
        url: '/know/documents/process-status',
        method: 'get'
    })
}
export function useTree(data) {
    return request({
        url: '/know/knowledge/use/tree',
        method: 'get',
        params: data
    })
}
//-----------------------------------------------------------------------------智能体
export const list_agent = (query) => {
    return request({
        url: '/know/agent/list',
        method: 'get',
        params: query
    })
}

/** 智能体卡片等：当前已启用的对话模型（无密钥；与 list 同为 know:agent:list） */
export function getAgentEnabledChatModels() {
    return request({
        url: '/know/agent/chat/enabled',
        method: 'get'
    })
}
export function add_agent(data) {
    return request({
        url: '/know/agent',
        method: 'post',
        data: data
    })
}
export function edit_agent(data) {
    return request({
        url: '/know/agent',
        method: 'put',
        data: data
    })
}
export function del_agent(ids) {
    return request({
        url: '/know/agent/' + ids,
        method: 'delete'
    })
}

//-----------------------------------------------------------------------------聊天（原有接口）
export function chatSend(data) {
    return request({
        url: '/know/chat/send',
        method: 'post',
        data: data
    })
}

export function chatCreateSession(data) {
    return request({
        url: '/know/chat/session',
        method: 'post',
        params: data
    })
}

export function chatGetSessions(data) {
    return request({
        url: '/know/chat/sessions',
        method: 'get',
        params: data
    })
}

export function chatGetMessages(sessionId, params) {
    return request({
        url: '/know/chat/messages/' + sessionId,
        method: 'get',
        params: params || {}
    })
}

export function chatDeleteSession(sessionId) {
    return request({
        url: '/know/chat/session/' + sessionId,
        method: 'delete'
    })
}

export function chatSetSessionTop(sessionId, top) {
    return request({
        url: '/know/chat/session/' + sessionId + '/top',
        method: 'put',
        params: { top }
    })
}

// 获取智能体关联的知识库列表
export function chatGetKnowledgeBases(uniqueKey) {
    return request({
        url: '/know/chat/knowledge-bases',
        method: 'get',
        params: { uniqueKey }
    })
}

// 更新会话标题
export function chatUpdateSession(sessionId, title) {
    return request({
        url: '/know/chat/session/' + sessionId,
        method: 'put',
        data: { title }
    })
}

// 获取会话知识库选择（从 Redis 恢复，跨浏览器有效）
export function chatGetKnowledgeSelection(sessionId) {
    return request({
        url: '/know/chat/session/' + sessionId + '/knowledge-selection',
        method: 'get'
    })
}

// 保存会话知识库选择（存 Redis）；enableWebSearch / enableKnowledge / selectedSkillKey 可选
export function chatSaveKnowledgeSelection(sessionId, selectedKnowledgeIds, enableWebSearch, enableKnowledge, selectedSkillKey, selectionMode) {
    const data = { selectedKnowledgeIds: selectedKnowledgeIds || [] }
    if (enableWebSearch !== undefined && enableWebSearch !== null) data.enableWebSearch = !!enableWebSearch
    if (enableKnowledge !== undefined && enableKnowledge !== null) data.enableKnowledge = !!enableKnowledge
    if (selectedSkillKey !== undefined && selectedSkillKey !== null) {
        data.selectedSkillKey = selectedSkillKey ? String(selectedSkillKey) : ''
    }
    if (selectionMode !== undefined && selectionMode !== null) {
        data.selectionMode = String(selectionMode)
    }
    return request({
        url: '/know/chat/session/' + sessionId + '/knowledge-selection',
        method: 'put',
        data
    })
}

// 删除消息
export function chatDeleteMessage(messageId) {
    return request({
        url: '/know/chat/message/' + messageId,
        method: 'delete'
    })
}

// ========== 附件相关接口 ==========

// 创建附件记录（文件已通过/common/upload上传）
export function createChatAttachment(data) {
    return request({
        url: '/know/chat/attachments',
        method: 'post',
        data: data,
        // 由附件组件展示具体错误，避免全局拦截器与组件双弹窗
        skipErrorHandler: true
    })
}

/** 查询会话有效对话模型能力（多模态/OCR 是否可用） */
export function getChatSessionCapability(sessionId) {
    return request({
        url: `/know/chat/session/${sessionId}/capability`,
        method: 'get'
    })
}

// 获取附件信息
export function getChatAttachment(attachmentId) {
    return request({
        url: `/know/chat/attachments/${attachmentId}`,
        method: 'get'
    })
}

// 获取会话的所有附件
export function getChatAttachmentsBySession(sessionId) {
    return request({
        url: `/know/chat/attachments/session/${sessionId}`,
        method: 'get'
    })
}

// 删除附件
export function deleteChatAttachment(attachmentId) {
    return request({
        url: `/know/chat/attachments/${attachmentId}`,
        method: 'delete'
    })
}

// 重新生成回答；enableWebSearch 可选
export function chatRegenerateMessage(messageId, sessionId, enableWebSearch) {
    const data = { sessionId }
    if (enableWebSearch !== undefined && enableWebSearch !== null) data.enableWebSearch = !!enableWebSearch
    return request({
        url: '/know/chat/message/' + messageId + '/regenerate',
        method: 'post',
        data
    })
}

// 中断流式回答
export function chatAbortStream(sessionId) {
    return request({
        url: '/know/chat/abort',
        method: 'post',
        params: { sessionId }
    })
}

// 提交反馈（versionOrder: 0/不传=最新版本，1/2/3...=历史版本；reasonTags: 原因标签数组；score: 试运营打分1-10）
export function chatSubmitFeedback(messageId, type, content, versionOrder, reasonTags, score) {
    const data = { messageId, type, content }
    if (versionOrder !== undefined && versionOrder !== null) {
        data.versionOrder = versionOrder
    }
    if (reasonTags && Array.isArray(reasonTags) && reasonTags.length > 0) {
        data.reasonTags = reasonTags
    }
    if (score !== undefined && score !== null) {
        data.score = score
    }
    return request({
        url: '/know/chat/feedback',
        method: 'post',
        data
    })
}

// 取消反馈（删除点赞/拉踩）- 使用 POST 避免部分环境 DELETE 不支持
export function chatCancelFeedback(messageId, versionOrder) {
    const data = { messageId }
    if (versionOrder !== undefined && versionOrder !== null) data.versionOrder = versionOrder
    return request({ url: '/know/chat/feedback/cancel', method: 'post', data })
}

/** 智能体建议反馈 */
export function chatSubmitSuggestionFeedback(data) {
    return request({ url: '/know/chat/suggestion-feedback', method: 'post', data })
}
export function chatListSuggestionFeedback(params) {
    return request({ url: '/know/chat/suggestion-feedback/list', method: 'get', params })
}
export function publicSubmitSuggestionFeedback(data) {
    return request({ url: '/public/chat/suggestion-feedback', method: 'post', data })
}
export function publicListSuggestionFeedback(params) {
    return request({ url: '/public/chat/suggestion-feedback/list', method: 'get', params })
}

// ========== 聊天问答补充录入知识库 ==========
export function chatKbSupplementSubmit(data) {
  return request({ url: '/know/chat/kb-supplement', method: 'post', data })
}
export function buildKbSupplementByMessageParams(messageId, versionOrder, sessionId) {
  const params = {
    messageId,
    versionOrder: versionOrder != null ? versionOrder : 0
  }
  if (isManualKbSupplementMessageId(messageId)) {
    const sid = normalizeSupplementSessionId(sessionId)
    if (sid != null) params.sessionId = sid
  }
  return params
}

export function chatKbSupplementGetByMessage(messageId, versionOrder, sessionId) {
  return request({
    url: '/know/chat/kb-supplement/by-message',
    method: 'get',
    params: buildKbSupplementByMessageParams(messageId, versionOrder, sessionId)
  })
}
export function chatKbSupplementBatch(messageIds) {
  const ids = Array.isArray(messageIds) ? messageIds.join(',') : messageIds
  return request({
    url: '/know/chat/kb-supplement/batch',
    method: 'get',
    params: { messageIds: ids }
  })
}
export function chatKbSupplementWithdraw(supplementId) {
  return request({ url: '/know/chat/kb-supplement/' + supplementId + '/withdraw', method: 'put' })
}
export function chatKbSupplementStats(agentId, sessionId) {
  const params = { agentId }
  if (sessionId != null) params.sessionId = sessionId
  return request({ url: '/know/chat/kb-supplement/stats', method: 'get', params })
}
export function chatKbSupplementStatsGrouped(agentId) {
  return request({ url: '/know/chat/kb-supplement/stats/grouped', method: 'get', params: { agentId } })
}

const publicKbSupplement = (path, config) =>
  request({ url: '/public/chat/kb-supplement' + path, ...config })

export function publicChatKbSupplementSubmit(data) {
  return publicKbSupplement('', { method: 'post', data })
}
export function publicChatKbSupplementGetByMessage(messageId, versionOrder, sessionId) {
  return publicKbSupplement('/by-message', {
    method: 'get',
    params: buildKbSupplementByMessageParams(messageId, versionOrder, sessionId)
  })
}
export function publicChatKbSupplementBatch(messageIds) {
  const ids = Array.isArray(messageIds) ? messageIds.join(',') : messageIds
  return publicKbSupplement('/batch', { method: 'get', params: { messageIds: ids } })
}
export function publicChatKbSupplementWithdraw(supplementId) {
  return publicKbSupplement('/' + supplementId + '/withdraw', { method: 'put' })
}
export function publicChatKbSupplementStats(agentId, sessionId) {
  const params = { agentId }
  if (sessionId != null) params.sessionId = sessionId
  return publicKbSupplement('/stats', { method: 'get', params })
}
export function publicChatKbSupplementStatsGrouped(agentId) {
  return publicKbSupplement('/stats/grouped', { method: 'get', params: { agentId } })
}

// 统一 chatApi 对象（供页面按是否公开页切换）
export const chatApi = {
    createSession: chatCreateSession,
    getSessions: chatGetSessions,
    getMessages: chatGetMessages,
    deleteSession: chatDeleteSession,
    setSessionTop: chatSetSessionTop,
    updateSession: chatUpdateSession,
    getKnowledgeBases: chatGetKnowledgeBases,
    getKnowledgeSelection: chatGetKnowledgeSelection,
    saveKnowledgeSelection: chatSaveKnowledgeSelection,
    deleteMessage: chatDeleteMessage,
    abortStream: chatAbortStream,
    submitFeedback: chatSubmitFeedback,
    cancelFeedback: chatCancelFeedback,
    submitSuggestionFeedback: chatSubmitSuggestionFeedback,
    listSuggestionFeedback: chatListSuggestionFeedback,
    regenerateMessage: chatRegenerateMessage,
    createAttachment: createChatAttachment,
    getSessionCapability: getChatSessionCapability,
    getAttachment: getChatAttachment,
    getAttachmentsBySession: getChatAttachmentsBySession,
    deleteAttachment: deleteChatAttachment,
    kbSupplementSubmit: chatKbSupplementSubmit,
    kbSupplementGetByMessage: chatKbSupplementGetByMessage,
    kbSupplementBatch: chatKbSupplementBatch,
    kbSupplementWithdraw: chatKbSupplementWithdraw,
    kbSupplementStats: chatKbSupplementStats,
    kbSupplementStatsGrouped: chatKbSupplementStatsGrouped
}

// ========== 统计首页 ==========
export function getStatisticsKnowledge(params) {
    return request({
        url: '/know/statistics/knowledge',
        method: 'get',
        params: params || {}
    })
}

// 按部门统计知识库可用文档数（仅管理员）
export function getStatisticsDeptDocCount() {
    return request({
        url: '/know/statistics/knowledge/dept-doc-count',
        method: 'get'
    })
}

// 文档处理成功/失败总计（管理员可传 deptId 按部门，不传则全部；普通用户本部门）
export function getDocumentProcessStats(params) {
    return request({
        url: '/know/statistics/document-process',
        method: 'get',
        params: params || {}
    })
}

// 处理失败文档分页列表（作用域同总计）
export function listFailedDocuments(params) {
    return request({
        url: '/know/statistics/documents/failed',
        method: 'get',
        params: params || {}
    })
}
export function getStatisticsAgent(params) {
    return request({
        url: '/know/statistics/agent',
        method: 'get',
        params: params || {}
    })
}

// 智能体打分统计（试运营）
export function getStatisticsAgentScore(params) {
    return request({
        url: '/know/statistics/agent/score',
        method: 'get',
        params: params || {}
    })
}

// 用户提问详情分页（试运营打分统计）
export function getFeedbackDetails(params) {
    return request({
        url: '/know/statistics/agent/feedback-details',
        method: 'get',
        params: params || {}
    })
}

// 询问统计-用户提问详情分页（试运营/正式，不依赖打分）
export function getAgentQueryDetails(params) {
    return request({
        url: '/know/statistics/agent/query-details',
        method: 'get',
        params: params || {}
    })
}

/** 用户分组统计分页（按用户：询问次数、数值打分反馈次数） */
export function getAgentUserGroupStats(params) {
    return request({
        url: '/know/statistics/agent/user-group-stats',
        method: 'get',
        params: params || {}
    })
}

/** 用户分组统计导出 */
export function exportAgentUserGroupStats(params, filename) {
    return download(
        'know/statistics/agent/user-group-stats/export',
        params,
        filename || `用户分组统计_${new Date().getTime()}.xlsx`
    )
}

/** 询问统计-用户提问详情导出（与 feedback-details 导出用法一致：POST + form） */
export function exportAgentQueryDetails(params, filename) {
    return download(
        'know/statistics/agent/query-details/export',
        params,
        filename || `询问统计用户提问详情_${new Date().getTime()}.xlsx`
    )
}

// ========== 公开聊天接口（发布链接使用，无需登录）==========
const PUBLIC_CHAT_BASE = '/public/chat'

// 获取智能体信息
export function chatGetAgentInfo(uniqueKey) {
    return request({
        url: '/know/chat/agent/' + uniqueKey,
        method: 'get'
    })
}

/** 智能体发布详情（页面+API 说明页数据） */
export function getPublicAgentPublishDetail(uniqueKey) {
    return request({
        url: PUBLIC_CHAT_BASE + '/publish-detail',
        method: 'get',
        params: { uniqueKey }
    })
}

export const publicChatApi = {
    getPublishDetail(uniqueKey) {
        return request({ url: PUBLIC_CHAT_BASE + '/publish-detail', method: 'get', params: { uniqueKey } })
    },
    sendMessage(data) {
        return request({ url: PUBLIC_CHAT_BASE + '/send', method: 'post', data })
    },
    crmVisit(params) {
        return request({ url: PUBLIC_CHAT_BASE + '/crm/visit', method: 'get', params })
    },
    getAgentInfo(uniqueKey, config = {}) {
        return request({ url: PUBLIC_CHAT_BASE + '/agent-info', method: 'get', params: { uniqueKey }, ...config })
    },
    createSession(data) {
        return request({ url: PUBLIC_CHAT_BASE + '/session', method: 'post', params: data })
    },
    getSessions(data) {
        return request({ url: PUBLIC_CHAT_BASE + '/sessions', method: 'get', params: data })
    },
    getMessages(sessionId, params) {
        return request({ url: PUBLIC_CHAT_BASE + '/messages/' + sessionId, method: 'get', params: params || {} })
    },
    deleteSession(sessionId) {
        return request({ url: PUBLIC_CHAT_BASE + '/session/' + sessionId, method: 'delete' })
    },
    setSessionTop(sessionId, top) {
        return request({ url: PUBLIC_CHAT_BASE + '/session/' + sessionId + '/top', method: 'put', params: { top } })
    },
    updateSession(sessionId, title) {
        return request({ url: PUBLIC_CHAT_BASE + '/session/' + sessionId, method: 'put', data: { title } })
    },
    getKnowledgeBases(uniqueKey) {
        // 使用与平台页相同的接口，确保返回 parentName 以正确展示树形结构
        return request({ url: '/know/chat/knowledge-bases', method: 'get', params: { uniqueKey } })
    },
    getKnowledgeSelection(sessionId, userKey) {
        return request({ url: PUBLIC_CHAT_BASE + '/session/' + sessionId + '/knowledge-selection', method: 'get', params: userKey ? { userKey } : {} })
    },
    saveKnowledgeSelection(sessionId, selectedKnowledgeIds, userKey, enableWebSearch, enableKnowledge, selectedSkillKey, selectionMode) {
        const data = { selectedKnowledgeIds: selectedKnowledgeIds || [], userKey: userKey || '' }
        if (enableWebSearch !== undefined && enableWebSearch !== null) data.enableWebSearch = !!enableWebSearch
        if (enableKnowledge !== undefined && enableKnowledge !== null) data.enableKnowledge = !!enableKnowledge
        if (selectedSkillKey !== undefined && selectedSkillKey !== null) {
            data.selectedSkillKey = selectedSkillKey ? String(selectedSkillKey) : ''
        }
        if (selectionMode !== undefined && selectionMode !== null) {
            data.selectionMode = String(selectionMode)
        }
        return request({ url: PUBLIC_CHAT_BASE + '/session/' + sessionId + '/knowledge-selection', method: 'put', data })
    },
    deleteMessage(messageId) {
        return request({ url: PUBLIC_CHAT_BASE + '/message/' + messageId, method: 'delete' })
    },
    abortStream(sessionId) {
        return request({ url: PUBLIC_CHAT_BASE + '/abort', method: 'post', params: { sessionId } })
    },
    submitFeedback(messageId, type, content, versionOrder, reasonTags, score) {
        const data = { messageId, type, content }
        if (versionOrder !== undefined && versionOrder !== null) data.versionOrder = versionOrder
        if (reasonTags && Array.isArray(reasonTags) && reasonTags.length > 0) data.reasonTags = reasonTags
        if (score !== undefined && score !== null) data.score = score
        return request({ url: PUBLIC_CHAT_BASE + '/feedback', method: 'post', data })
    },
    cancelFeedback(messageId, versionOrder) {
        const data = { messageId }
        if (versionOrder !== undefined && versionOrder !== null) data.versionOrder = versionOrder
        return request({ url: PUBLIC_CHAT_BASE + '/feedback/cancel', method: 'post', data })
    },
    submitSuggestionFeedback: publicSubmitSuggestionFeedback,
    listSuggestionFeedback: publicListSuggestionFeedback,
    regenerateMessage(messageId, sessionId) {
        return request({ url: PUBLIC_CHAT_BASE + '/message/' + messageId + '/regenerate', method: 'post', data: { sessionId } })
    },
    createAttachment(data) {
        return request({
            url: PUBLIC_CHAT_BASE + '/attachments',
            method: 'post',
            data,
            // 由附件组件展示具体错误，避免全局拦截器与组件双弹窗
            skipErrorHandler: true
        })
    },
    getSessionCapability(sessionId) {
        return request({ url: PUBLIC_CHAT_BASE + '/session/' + sessionId + '/capability', method: 'get' })
    },
    getAttachment(attachmentId) {
        return request({ url: PUBLIC_CHAT_BASE + '/attachments/' + attachmentId, method: 'get' })
    },
    getAttachmentsBySession(sessionId) {
        return request({ url: PUBLIC_CHAT_BASE + '/attachments/session/' + sessionId, method: 'get' })
    },
    deleteAttachment(attachmentId) {
        return request({ url: PUBLIC_CHAT_BASE + '/attachments/' + attachmentId, method: 'delete' })
    },
    kbSupplementSubmit: publicChatKbSupplementSubmit,
    kbSupplementGetByMessage: publicChatKbSupplementGetByMessage,
    kbSupplementBatch: publicChatKbSupplementBatch,
    kbSupplementWithdraw: publicChatKbSupplementWithdraw,
    kbSupplementStats: publicChatKbSupplementStats,
    kbSupplementStatsGrouped: publicChatKbSupplementStatsGrouped
}

// 联网检索额度与配置（登录用户可用）
export function getWebSearchQuota() {
    return request({ url: '/know/web-search/quota', method: 'get' })
}

/** 批量查询智能体是否支持联网检索（根据部门配置） */
export function getWebSearchAgentFlags(agentIds) {
    if (!agentIds || !agentIds.length) return Promise.resolve({ code: 200, data: {} })
    const ids = Array.isArray(agentIds) ? agentIds.join(',') : String(agentIds)
    return request({ url: '/know/web-search/agent-flags', method: 'get', params: { agentIds: ids } })
}

// 获取部门联网检索配置（管理端）
// deptId 必填，后端会校验「部门ID不能为空」
export function getWebSearchDeptConfig(deptId) {
    if (deptId == null || deptId === '') {
        return Promise.resolve({ code: 500, msg: '部门ID不能为空' })
    }
    return request({ url: '/know/web-search/dept-config', method: 'get', params: { deptId } })
}

// 保存部门联网检索配置（管理端）
// 仅提交 deptId 有效的项，避免后端「部门ID不能为空」报错
export function putWebSearchDeptConfig(list) {
    const validList = (list || []).filter(item => item && (item.deptId != null && item.deptId !== ''))
    return request({ url: '/know/web-search/dept-config', method: 'put', data: { list: validList } })
}
