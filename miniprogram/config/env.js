// 联调时填入队友提供的服务地址，然后将 USE_MOCK 改为 false。
// BASE_URL 只填协议、主机和端口，无 /api 前缀。
module.exports = {
  BASE_URL: '',
  WS_URL: '',
  USE_MOCK: true,
  // demo 为演示会员准备预约、候补及拼团截图；standard 使用常规 Mock。
  MOCK_RESERVATIONS_SCENARIO: 'standard',
  // 截图场景：visual、payment-failure、payment-expiry、group-messages、assets-visual、assets-empty、catalog-visual、member-repair、venue-detail、wechat-declined、coach-teaching。
  MOCK_TRANSACTION_SCENARIO: 'standard',
  // 训练首页截图状态：empty、existing、partial、draft。仅影响离线 Mock。
  MOCK_TRAINING_SCENARIO: 'empty',
  // 微信后台的真实模板 ID，以 API 3.1.10 的模板标识为键。
  SUBSCRIBE_TEMPLATE_IDS: {},
}
