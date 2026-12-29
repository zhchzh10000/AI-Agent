/** 从 /know/documents/audit/permission 响应解析当前用户是否需审核 */
export function parseNeedAudit(permissionData) {
  if (!permissionData) return true
  return permissionData.needAudit !== false
}

export function deleteDocConfirmMessage(isEnabledOrDisabled, needAudit) {
  if (isEnabledOrDisabled && needAudit) {
    return '确认提交删除申请？待审核通过后将删除该文档。'
  }
  return '确定删除该文档吗？'
}

export function deleteDocSuccessMessage(isEnabledOrDisabled, needAudit) {
  if (isEnabledOrDisabled && needAudit) {
    return '已提交删除申请，待审核'
  }
  return '删除成功'
}

export function replaceFileSuccessTitle(needAudit) {
  return needAudit ? '文档已解析完成，已提交审核' : '文档已解析完成'
}

export function replaceFileSuccessToast(needAudit) {
  return needAudit ? '已提交审核' : '保存成功'
}

export function editResubmitSuccessMessage(needAudit) {
  return needAudit ? '已修改并重新提交，等待审核' : '已修改并保存成功'
}

export function kbSupplementStatusHint(status, needAudit) {
  const s = String(status || '').toLowerCase()
  if (s === 'withdrawn') {
    return needAudit ? '已撤回，修改内容后可重新提交审核' : '已撤回，修改内容后可重新提交'
  }
  if (s === 'rejected') {
    return needAudit ? '已驳回，修改内容后可重新提交审核' : '已驳回，修改内容后可重新提交'
  }
  return ''
}
