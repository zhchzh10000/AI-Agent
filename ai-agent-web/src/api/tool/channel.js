import request from '@/utils/request'

export function listChannel(query) {
  return request({
    url: '/tool/channel/list',
    method: 'get',
    params: query
  })
}

export function getChannel(id) {
  return request({
    url: '/tool/channel/' + id,
    method: 'get'
  })
}

export function addChannel(data) {
  return request({
    url: '/tool/channel',
    method: 'post',
    data: data
  })
}

export function updateChannel(data) {
  return request({
    url: '/tool/channel',
    method: 'put',
    data: data
  })
}

export function delChannel(ids) {
  return request({
    url: '/tool/channel/' + ids,
    method: 'delete'
  })
}

export function changeChannelStatus(data) {
  return request({
    url: '/tool/channel/changeStatus',
    method: 'put',
    data: data
  })
}
