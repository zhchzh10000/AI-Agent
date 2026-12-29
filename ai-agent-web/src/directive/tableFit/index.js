import { applyTableFit } from '@/utils/tableFit'

function scheduleFit(el, binding, vnode) {
  requestAnimationFrame(() => {
    const table = vnode.componentInstance
    if (!table) {
      return
    }
    if (binding.modifiers && binding.modifiers.skip) {
      return
    }
    applyTableFit(table, binding.value || {})
  })
}

function bindTableFit(el, binding, vnode) {
  const table = vnode.componentInstance
  if (!table) {
    return
  }

  const run = () => scheduleFit(el, binding, vnode)
  run()

  el.__tableFitResize__ = run
  window.addEventListener('resize', run)

  if (window.ResizeObserver) {
    const container = el.closest('.app-container')
    if (container) {
      el.__tableFitRo__ = new ResizeObserver(run)
      el.__tableFitRo__.observe(container)
    }
  }

  if (table.$watch) {
    el.__tableFitUnwatchLoading__ = table.$watch('loading', (val) => {
      if (!val) {
        run()
      }
    })
    el.__tableFitUnwatchData__ = table.$watch('data', () => run())
  }
}

function unbindTableFit(el) {
  if (el.__tableFitResize__) {
    window.removeEventListener('resize', el.__tableFitResize__)
    delete el.__tableFitResize__
  }
  if (el.__tableFitRo__) {
    el.__tableFitRo__.disconnect()
    delete el.__tableFitRo__
  }
  if (typeof el.__tableFitUnwatchLoading__ === 'function') {
    el.__tableFitUnwatchLoading__()
    delete el.__tableFitUnwatchLoading__
  }
  if (typeof el.__tableFitUnwatchData__ === 'function') {
    el.__tableFitUnwatchData__()
    delete el.__tableFitUnwatchData__
  }
}

export default {
  inserted: bindTableFit,
  componentUpdated(el, binding, vnode) {
    scheduleFit(el, binding, vnode)
  },
  unbind: unbindTableFit
}
