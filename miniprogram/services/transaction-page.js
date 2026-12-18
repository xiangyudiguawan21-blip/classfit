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

function measureTabViewport() {
  const info = wx.getWindowInfo ? wx.getWindowInfo() : wx.getSystemInfoSync?.()
  const capsule = wx.getMenuButtonBoundingClientRect?.()
  const topInset = Math.max((info?.statusBarHeight || 0) + 8, capsule?.bottom || 48)
  const contentHeight = info?.windowHeight ? Math.max(0, info.windowHeight - topInset) : 0
  this.setData({ topInset, contentHeight })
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
            this.setData({ records: [], more: false, recordTotal: 0 })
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
          this.setData({ records: this.sortedRecords.slice(0, limit), more: count > limit, recordTotal: count })
          return
        }
        const result = await request({ path: endpoint, query: { ...filters, page } })
        const records = prepare ? await prepare(result.records, this) : result.records
        const rows = records.map((row) => decorate(row, this))
        this.pageNumber = page
        this.setData({ records: page === 1 ? rows : this.data.records.concat(rows), more: page < result.pages, recordTotal: result.total })
      })
    },
    openPage,
    ...methods,
  })
}

async function findWaitlistRecord(id) {
  let page = 1
  let pages
  do {
    const result = await request({ path: '/waitlist/my', query: { page: page++, pageSize: 100 } })
    const row = result.records.find((item) => item.id === id)
    if (row) return row
    pages = result.pages
  } while (page <= pages)
  return null
}

const courseTypes = ['全部', '瑜伽', '搏击', '舞蹈', '力量', '单车', '普拉提', '其他']
const scheduleStatuses = ['未开售', '可约', '已满', '已结束', '已取消']
const selectedPhoto = (row) => row.coverUrl?.trim() || ''

function venueDisplay(row) {
  return { ...row, photo: selectedPhoto(row), fullAddress: [row.city, row.district, row.address].filter(Boolean).join(' '),
    badge: row.status === 1 ? '营业中' : '' }
}

function courseDisplay(row) {
  return { ...row, photo: selectedPhoto(row), badge: courseTypes[row.type],
    durationLabel: row.durationMinutes > 0 ? row.durationMinutes + ' 分钟' : '',
    ratingLabel: row.avgRating > 0 && row.reviewCount !== 0 ? Number(row.avgRating).toFixed(1) + ' 分' : '暂无评分' }
}

function scheduleDisplay(row) {
  const state = row.status
  return { ...row, dateLabel: row.startTime?.slice(0, 10), timeLabel: row.startTime?.slice(11, 16),
    priceLabel: row.price == null ? '' : '¥' + Number(row.price).toFixed(2), statusLabel: scheduleStatuses[state],
    stockLabel: state === 1 && row.remain != null ? '余 ' + row.remain + ' 位' : '',
    saleLabel: state === 0 && row.saleTime ? row.saleTime.slice(5, 16) + ' 开售' : '' }
}

function hideRecordPhoto(event) {
  const { id, source } = event.currentTarget.dataset
  this.setData({ records: this.data.records.map((row) => row.id === id && row.photo === source ? { ...row, photo: '' } : row) })
}

function hideDetailPhoto(event) {
  const { source } = event.currentTarget.dataset
  const { detail } = this.data
  if (detail?.photo === source) {
    this.failedPhoto = source
    this.setData({ detail: { ...detail, photo: '' } })
  }
}

function catalogList({ path, decorate, types }) {
  listPage({
    path, decorate,
    data: { keyword: '', searchText: '', type: 0, ...(types ? { types } : {}) },
    setup({ keyword }) {
      if (typeof keyword !== 'string' || !keyword) return
      let searchText = keyword
      try { searchText = decodeURIComponent(keyword) } catch (_) { /* 保留无效转义中的原文。 */ }
      this.setData({ keyword: searchText, searchText })
    },
    query: ({ data }) => ({ keyword: data.keyword || undefined, type: data.type || undefined }),
    methods: {
      changeKeyword({ detail }) { this.setData({ searchText: detail.value }) },
      search() {
        const keyword = this.data.searchText.trim()
        return this.changeSearch({ keyword, searchText: keyword })
      },
      clearSearch() { return this.changeSearch({ keyword: '', searchText: '' }) },
      chooseType(event) { return this.changeSearch({ type: event.currentTarget.dataset.type }) },
      changeSearch(filters) {
        if (this.data.loading) return
        this.setData({ ...filters, records: [], more: false })
        return this.refresh()
      },
      photoFailed: hideRecordPhoto,
    },
  })
}

module.exports = {
  openPage, pageUrl, measureTabViewport, load, listPage, findWaitlistRecord,
  catalogList, courseTypes, venueDisplay, courseDisplay, scheduleDisplay, hideDetailPhoto,
}
