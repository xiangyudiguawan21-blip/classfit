const cardStatuses = ['未生效', '可用', '已用完', '已过期', '已退款']
const cardTypes = ['次卡', '月卡', '年卡']
const deductionTypes = ['全部流水', '扣次', '退次', '扣费', '退款', '冻结惩罚', '购卡入账']
const money = (amount) => Number(amount).toFixed(2)
const date = (value) => value ? value.slice(0, 10) : ''

function displayCard(card) {
  return { ...card, statusLabel: cardStatuses[card.status], typeLabel: cardTypes[card.type - 1],
    startDate: date(card.validFrom), validDate: date(card.validUntil), purchaseDate: date(card.createTime) }
}

function displayDeduction(entry) {
  const increase = entry.credits > 0 || (!entry.credits && entry.type === 4)
  const change = entry.credits > 0 ? '+' + entry.credits : entry.credits
  const amountSign = entry.type === 4 ? '+' : entry.type === 3 ? '−' : ''
  const amountLabel = entry.amount ? amountSign + '¥' + money(Math.abs(entry.amount)) : '—'
  return { ...entry, increase, change, typeLabel: deductionTypes[entry.type],
    changeLabel: entry.credits ? change + ' 次' : amountLabel }
}

function displayCoupon(row) {
  return { ...row, statusLabel: ['可用', '已用', '已过期'][row.status],
    valueLabel: row.type === 2 ? Number((row.discountRatio * 10).toFixed(2)) + ' 折' : '¥' + Number(row.discountAmount),
    thresholdLabel: row.thresholdAmount > 0 ? '满 ' + row.thresholdAmount + ' 元可用' : '无金额门槛',
    expiryDate: date(row.expiredAt) }
}

module.exports = { cardStatuses, deductionTypes, displayCard, displayDeduction, displayCoupon, money }
