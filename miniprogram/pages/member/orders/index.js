const { listPage, pageUrl } = require('../../../services/transaction-page')
const { bookingStatuses, storedCardOrder } = require('../../../services/booking-state')
const { groupLabels, groupTones } = require('../../../services/group-display')

const sections = [
  { label: '预约', path: '/booking/my', route: 'reservation', statuses: bookingStatuses, tones: ['warn', 'good', '', 'good', '', 'warn', ''] },
  { label: '购卡', path: '/card/list', route: 'card', statuses: ['未生效', '可用', '已用完', '已过期', '已退款'], tones: ['warn', 'good'] },
  { label: '拼团', path: '/group-buy/my', route: 'group', statuses: groupLabels, tones: groupTones },
]

listPage({
  path: ({ data }) => sections[data.section].path,
  data: { sections, section: 0 },
  decorate(row, { data }) {
    const section = sections[data.section]
    const id = row.groupBuyId || row.id
    const orderNo = data.section === 0 ? row.orderNo : ''
    const paymentNo = row.paymentOrderNo || (data.section === 1 && storedCardOrder(id)) || ''
    const paymentQuery = data.section === 2 ? { groupBuyId: id, paymentOrderId: row.paymentOrderId } : {}
    return { id, title: row.name || row.courseName, orderNo, paymentNo, status: section.statuses[row.status], tone: section.tones[row.status] || '',
      url: pageUrl('member/' + section.route, { id }),
      paymentUrl: paymentNo ? pageUrl('member/payment', { orderNo: paymentNo, ...paymentQuery }) : '' }
  },
  methods: {
    chooseSection(event) {
      const { index } = event.currentTarget.dataset
      if (this.data.loading || this.data.section === index || !sections[index]) return
      this.setData({ section: index, records: [], more: false })
      return this.refresh()
    },
  },
})
