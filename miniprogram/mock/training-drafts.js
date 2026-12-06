const { shanghaiTime } = require('../services/transaction-time')

const drafts = new Map()
let sequence = 0

function createFixture(userId, now) {
  const draftId = 'draft_mock_' + ++sequence
  const expires = now + 30 * 60000
  const draft = { draftId, expireAt: shanghaiTime(expires), name: '一周燃脂塑形计划', goal: '减脂', weeks: 1,
    items: [
      { dayIndex: 1, courseType: '搏击', intensity: 3, note: '提升心肺耐力' },
      { dayIndex: 3, courseType: '力量', intensity: 2, note: '全身复合训练' },
      { dayIndex: 6, courseType: '瑜伽', intensity: 1, note: '主动恢复与拉伸' },
    ] }
  for (const [id, value] of drafts) if (value.expires <= now) drafts.delete(id)
  drafts.set(draftId, { userId, expires, draft })
  return draft
}

function lookup(draftId) { return drafts.get(draftId) }
function consume(draftId) { drafts.delete(draftId) }

module.exports = { createFixture, lookup, consume }
