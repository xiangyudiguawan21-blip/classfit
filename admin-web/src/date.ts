const shanghaiDate = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Shanghai' })

export function todayInShanghai(): string {
  return shanghaiDate.format()
}
