const { request } = require('./request')
const { requireRole } = require('./navigation')
const { getSession } = require('./session')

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

function listPage({ path, role = 0, query = () => ({}), data = {}, setup, prepare, decorate = (row) => row, compare, methods = {} }) {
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
        const endpoint = typeof path === 'function' ? path(this) : path
        const filters = query(this)
        if (compare) {
          const userId = getSession()?.userId
          if (this.sortedOwner !== userId) {
            this.sortedOwner = userId
            this.sortedRecords = []
            this.setData({ records: [], more: false })
          }
          if (page === 1) {
            // 服务端分页顺序可能与页面要求不同，先取齐记录，避免最新操作排在后页。
            const source = []
            let current = 1
            let pages
            do {
              const result = await request({ path: endpoint, query: { ...filters, page: current++, pageSize: 100 } })
              source.push(...result.records)
              pages = result.pages
              if (getSession()?.userId !== userId) return
            } while (current <= pages)
            const records = prepare ? await prepare(source, this) : source
            if (getSession()?.userId !== userId) return
            this.sortedRecords = records.map((row) => decorate(row, this)).sort(compare)
          }
          const limit = page * 10
          const count = this.sortedRecords.length
          this.pageNumber = page
          this.setData({ records: this.sortedRecords.slice(0, limit), more: count > limit })
          return
        }
        const result = await request({ path: endpoint, query: { ...filters, page } })
        const records = prepare ? await prepare(result.records, this) : result.records
        const rows = records.map((row) => decorate(row, this))
        this.pageNumber = page
        this.setData({ records: page === 1 ? rows : this.data.records.concat(rows), more: page < result.pages })
      })
    },
    openPage,
    ...methods,
  })
}

module.exports = { openPage, pageUrl, load, listPage }
