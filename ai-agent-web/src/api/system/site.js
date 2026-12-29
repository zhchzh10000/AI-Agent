import request from '@/utils/request'

// 查询站点外观信息（匿名接口，登录页/发布页可用）
export function getSiteInfo(config) {
  return request({
    url: '/system/site/info',
    method: 'get',
    ...config
  })
}

// 保存站点外观信息（站点名称 + Logo；空字符串表示恢复默认）
export function updateSiteInfo(data) {
  return request({
    url: '/system/site',
    method: 'put',
    data: data
  })
}
