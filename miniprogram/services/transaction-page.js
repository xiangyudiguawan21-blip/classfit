const { request } = require('./request')
const { requireRole } = require('./navigation')

function openPage(event) {
  wx.navigateTo({ url: event.currentTarget.dataset.url })
}

function pageUrl(route, query) {
  const suffix = Object.keys(query).filter((key) => query[key] != null)
    .map((key) => encodeURIComponent(key) + '=' + encodeURIComponent(query[key])).join('&')
  return '/pages/' + route + '/index' + (suffix ? '?' + suffix : '')
}

async function load(page, action) {
  if (page.data.loading) return
  page.setData({ loading: true, error: '' })
  try {
    await action()
  } catch (error) {
    page.setData({ error: error.message })
  } finally {
    page.setData({ loading: false })
  }
}

function listPage({ path, role = 0, query = () => ({}), data = {}, setup, decorate = (row) => row, compare, methods = {} }) {
  Page({
    data: { records: [], more: false, loading: false, error: '', ...data },
    onLoad(options) {
      this.queryOptions = options
      if (setup) setup.call(this, options)
    },
    onShow() {
      this.setData({ authorized: Boolean(requireRole(role)) })
      if (this.data.authorized) return this.refresh()
    },
    refresh() { return this.fetchPage(1) },
    loadMore() { return this.fetchPage(this.pageNumber + 1) },
    fetchPage(page) {
      if (!this.data.authorized) return
      return load(this, async () => {
        const result = await request({ path: typeof path === 'function' ? path(this) : path, query: { ...query(this), page } })
        this.pageNumber = page
        const rows = result.records.map((row) => decorate(row, this))
        const merged = page === 1 ? rows : this.data.records.concat(rows)
        if (compare) merged.sort(compare)
        this.setData({ records: merged, more: page < result.pages })
      })
    },
    openPage,
    ...methods,
  })
}

module.exports = { openPage, pageUrl, load, listPage }
