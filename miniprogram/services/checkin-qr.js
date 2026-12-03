const QRCode = require('../vendor/qrcode/index')
const { M } = require('../vendor/qrcode/QRErrorCorrectLevel')

function drawCode(context, content, size) {
  // 核销协议内容为 ASCII。编码原样保留服务端的码及 URL。
  if (!/^[!-~]{1,160}$/.test(content)) throw new Error('核销二维码内容无效')
  const qr = new QRCode(-1, M)
  qr.addData(content)
  qr.make()
  const modules = qr.getModuleCount()
  const cell = Math.floor(size / (modules + 8))
  const inset = Math.floor((size - modules * cell) / 2)
  context.setFillStyle('#ffffff')
  context.fillRect(0, 0, size, size)
  context.setFillStyle('#141414')
  for (let row = 0; row < modules; row += 1) {
    for (let col = 0; col < modules; col += 1) {
      if (qr.isDark(row, col)) context.fillRect(inset + col * cell, inset + row * cell, cell, cell)
    }
  }
  context.draw()
}

module.exports = { drawCode }
