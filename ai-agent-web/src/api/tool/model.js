import request from '@/utils/request'

/**
 * 分页查询模型列表
 */
export function listModel(query) {
  return request({
    url: '/tool/model/list',
    method: 'get',
    params: query
  })
}

/**
 * 查询模型详情
 */
export function getModel(id) {
  return request({
    url: '/tool/model/' + id,
    method: 'get'
  })
}

/**
 * 新增模型
 */
export function addModel(data) {
  return request({
    url: '/tool/model',
    method: 'post',
    data: data
  })
}

/**
 * 修改模型
 */
export function updateModel(data) {
  return request({
    url: '/tool/model',
    method: 'put',
    data: data
  })
}

/**
 * 删除模型
 * @param {Number|Number[]} ids 单个ID或ID数组
 */
export function delModel(ids) {
  const idStr = Array.isArray(ids) ? ids.join(',') : ids
  return request({
    url: '/tool/model/' + idStr,
    method: 'delete'
  })
}

/**
 * 切换模型状态
 */
export function changeModelStatus(id, status) {
  return request({
    url: '/tool/model/changeStatus',
    method: 'put',
    data: { id, status }
  })
}
