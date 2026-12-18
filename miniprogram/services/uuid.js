function uuidV4() {
  // 设备和请求关联标识，不用作登录凭证。
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (letter) => {
    const value = Math.floor(Math.random() * 16)
    return (letter === 'x' ? value : (value & 3) | 8).toString(16)
  })
}

module.exports = { uuidV4 }
