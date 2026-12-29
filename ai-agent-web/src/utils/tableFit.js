/**
 * 列表页表格自适应视口高度：表头固定、表体内部滚动，分页不被顶出视口。
 */
export function findAppContainer(el) {
  let node = el
  while (node) {
    if (node.classList && node.classList.contains('app-container')) {
      return node
    }
    node = node.parentElement
  }
  return null
}

export function calcTableFitMaxHeight(tableEl, options = {}) {
  if (!tableEl || typeof tableEl.getBoundingClientRect !== 'function') {
    return null
  }
  const container = findAppContainer(tableEl)
  if (!container) {
    return null
  }

  container.classList.add('table-page')

  const bottomGap = Number(options.bottomGap) || 16
  const minHeight = Number(options.minHeight) || 200
  const paginationSelector = options.paginationSelector || '.pagination-container, .pagination-wrap, .model-pagination-wrap'

  const tableTop = tableEl.getBoundingClientRect().top
  const pagination = container.querySelector(paginationSelector)
  let paginationHeight = 0
  if (pagination && pagination.offsetParent !== null) {
    paginationHeight = pagination.offsetHeight + 8
  }

  return Math.max(minHeight, Math.floor(window.innerHeight - tableTop - paginationHeight - bottomGap))
}

export function applyTableFit(tableComponent, options = {}) {
  if (!tableComponent || !tableComponent.$el) {
    return
  }
  const maxHeight = calcTableFitMaxHeight(tableComponent.$el, options)
  if (maxHeight == null) {
    return
  }
  tableComponent.maxHeight = maxHeight
  if (typeof tableComponent.layout === 'function') {
    tableComponent.layout()
  }
}
