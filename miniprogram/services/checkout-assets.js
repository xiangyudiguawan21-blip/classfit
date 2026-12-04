const { request } = require('./request')

async function loadCards() {
  const cards = []
  let page = 1
  let pages
  do {
    const result = await request({ path: '/card/list', query: { status: 1, page: page++, pageSize: 100 } })
    cards.push(...result.records.filter((card) => card.status === 1 &&
      (card.type === 1 ? card.remainCredits > 0 : [2, 3].includes(card.type))))
    pages = result.pages
  } while (page <= pages)
  return cards
}

function cardChoices(cards) {
  return ['在线支付', ...cards.map((card) => card.name + (card.type === 1 ? ' · 剩余 ' + card.remainCredits + ' 次' : ' · 不限次'))]
}

function loadCoupons(scheduleId, cardId) {
  return request({ path: '/coupon/usable', query: { scheduleId, cardId } })
}

function couponChoices(coupons) {
  return ['不使用优惠券', ...coupons.map((coupon) => coupon.name + ' · 减 ¥' + coupon.discountAmount)]
}

module.exports = { loadCards, cardChoices, loadCoupons, couponChoices }
