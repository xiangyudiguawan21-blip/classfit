# 约课健身 ClassFit API 接口文档

> **基线定位**：前后端全新单库并行开发权威基线（与同目录《数据库表结构设计文档.md》及 `classfit_init.sql` 100% 同源对齐）
> **接口总数**：**122 个**（小程序会员端与教练端 **76** 个 + Web 管理后台 **46** 个）
> **Base URL**：本地开发 `http://localhost:8080`（无 `/api` 前缀）　·　生产 `https://api.classfit.example.com`
> **配套文档**：同目录《数据库表结构设计文档.md》、《classfit_init.sql》、《AI协同前后端开发指南与注意事项.md》
> 本文档是前后端两名开发者及其各自 AI 编码助手独立开发与联调的唯一接口契约：路径、HTTP 方法、请求头、入参、返回结构、错误码与枚举值一律以本文档为准；响应字段小驼峰命名与数据库表结构下划线字段严格一一对应。

## 一、文档概述

### 1.1 接口概述

本文档描述约课健身 ClassFit 的 HTTP / SSE / WebSocket 接口，面向三类调用方：**微信小程序会员端**、**微信小程序教练端**（同一小程序、按角色区分入口）、**Web 管理后台**。后端采用 Java 17 + SpringBoot 3 + MyBatis-Plus + MySQL 8.0 + Redis 7 实现，所有业务接口统一返回 HTTP 200 + 业务码结构。

平台核心能力包括：场馆与课程浏览、课表与定时开售、高并发约课（Redis Lua 扣库存 + 同步事务落单）、模拟支付、阶梯扣费取消与退款、候补递补、会员卡扣次、优惠券、积分签到与兑换、课后评价、训练日历与统计、AI 训练计划、教练扫码核销、拼团、站内消息与微信订阅消息、AI 对话助手（SSE / WebSocket、RAG 知识问答、Agent 多步工具编排），以及管理端的基础数据维护、预约退款、评价审核、看板、风控日志与知识库管理。

**修订记录**：

| 版本   | 日期         | 修订内容                                                                                                                                                                                                                                                 |
| ---- | ---------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| v1.0 | 2026-10-10 | 基础版本：账号、场馆课程、课表、约课、支付、候补、卡券、管理端骨架                                                                                                                                                                                                                    |
| v1.1 | 2026-10-24 | 新增评价、优惠券、积分、训练日历、教练端、拼团、数据看板、知识库、定时开售、Agent SSE                                                                                                                                                                                                      |
| v2.0 | 2026-10-30 | **全量定稿**：按契约基线重排为 113 个接口（小程序端 70 + 管理端 43）；补齐统一错误码 24 个、38 组枚举；补全 SSE 六类事件与小程序 WebSocket 方案；明确模拟支付边界、幂等键、乐观锁与库存对账；所有 long 型 ID 字符串化；新增 `GET /common/time`、`POST /subscribe`、`GET /schedule/{id}/availability`、`GET /chat/sessions` 等契约缺口接口并合并旧版重复接口 |
| v2.1 | 2026-10-30 | 项目定名 **约课健身 ClassFit（团课名额分配与流转平台）**：服务域名 `api.classfit.example.com`、扫码协议 `classfit://checkin`、新建账号默认密码 `ClassFit@123`；**接口数量、路径、参数、返回结构与错误码均不变**                                                                                                     |
| **v2.0-r1** | 2026-11-05 | 新增**课程编辑—审核—发布**流程：接口 113→121（小程序端 70→76、管理端 43→45）；新增 3.17 教练课程管理 6 个接口、4.15 课程审核 2 个接口；错误码 24→27（新增 `1601`/`1602`/`1603`）；枚举新增 `course.audit_status`；修订 3.2.3/3.2.4、4.3.1~4.3.4 与 5.1~5.4 |
| v2.0-r2 | 2026-11-08 | 与《软件需求规格说明书 V1.1》同步核对：33 条功能需求、30 个用例、30 张表覆盖核验 |
| **当前开发基线** | 2026-12-02 | **收敛 D1–D9 全部业务规则与最终参数，对齐全新单库 `classfit_init.sql`**：接口总数定格 **122 个**（新增 `4.13.6 POST /admin/knowledge/{id}/retry-index`）；全面统一普通待支付截止 `MIN(createTime+15m, startTime)`（v2.0-r3 起改为下单事务内固化落库 `booking.pay_expire_time`）、拼团先付后团双时钟（`paymentOrderId`/`payExpireTime`）、取消阶梯三档（`0%/30%/50%`）与规则快照免责（`cancelRuleSnapshot`/`liabilityType`）、常规核销 `±30m` 与 `24h` 教练补核销（`checkinType`/`checkinReason`/`checkinBy`）、课程审核与独立上下架解耦、知识库发布态/索引四态解耦（`publishStatus`/`indexStatus`），以及 AI 助手只读工具白名单 + `build_plan_draft` 30 分钟 Redis 草稿确认落库机制 |
| v2.0-r3 | 2026-12-05 | **支付截止时间口径收敛（Batch 1 契约澄清）**：普通约课待支付截止由“按场次开课时间实时重算”改为**下单事务内固化落库 `booking.pay_expire_time`**，3.4.2 下单响应、3.5.1 支付截止守卫、3.5.2 查询支付单、超时关单任务四处统一读取该字段；明确**场次改期不延长已有订单截止时间，仅在开课时间提前时收紧**，4.5.3 新增「改期对待支付订单的处理」与改期示例；3.5.2 明确 `expireTime` 返回条件为支付单 `status=0` **且** `bookingStatus=0` |
| v2.0-r4 | 2026-12-16 | **教练撤回课程审核契约对齐（DEF-CF-004 收敛）**：3.17.6 `POST /coach/course/{id}/withdraw` 明确 JSON 请求体必填乐观锁版本号 `{"version": 1}`，并补充 `1208` 并发版本冲突分支，与 SRS `BR-29-2` 及后端控制器校验保持一致 |

**阅读约定**：

1. 每个接口固定包含：**地址**（方法 + 路径）、**请求头**、**说明**、请求参数表、成功返回示例、失败分支；写接口额外给出幂等 / 事务 / 并发说明；列表接口额外说明分页与筛选。
2. 返回示例只展示 `data` 的业务字段，外层固定为 `{"code":0,"msg":"ok","data":...}`；字段顺序不代表契约，前端按名取值。
3. 示例中的 ID 全部为字符串（如 `"1847362910283746701"`），字符串长度 19 位，禁止前端转 `Number`；金额为 JSON 数字（两位小数），比例为 0~1 的小数。
4. 路径参数统一写在 URL 末尾，如 `{id}`、`{orderNo}`、`{sessionId}`；查询参数按 2.2 约定拼接。

### 1.2 终端与角色

| 终端       | 使用者           | 鉴权方式                                                          | 接口范围                          |
| -------- | ------------- | ------------------------------------------------------------- | ----------------------------- |
| 微信小程序    | 会员（`role=0`）  | `wx.login` code → `POST /user/wxLogin` 换取 JWT                 | 第三章全部会员接口（3.1~3.12、3.14~3.16） |
| 微信小程序    | 教练（`role=1`）  | 同上；账号须存在 `coach.user_id` 关联                                   | 3.1~3.3 公共查询、3.13 / 3.17 教练端接口       |
| Web 管理后台 | 管理员（`role=2`） | `POST /admin/login` 手机号密码登录换取 JWT | 第四章全部 `/admin/*` 接口           |
| 服务端      | 定时任务 / MQ 消费者 | 内网调用，不经网关                                                     | 不对外暴露                         |

**角色取值**（`user.role`，与数据库文档一致）：

| 值   | 角色  | 说明                                                    |
| --- | --- | ----------------------------------------------------- |
| 0   | 会员  | 小程序主用户，可约课、买卡、评价、使用 AI 助手                             |
| 1   | 教练  | 必须存在 `coach` 资料（`coach.user_id` 关联），可查看本人课表、学员名单、扫码核销 |
| 2   | 管理员 | 仅可访问 `/admin/*`；访问小程序业务接口按会员处理或返回 1002                |

**鉴权边界**：

1. 小程序端 JWT 与 Web 管理端 JWT 使用同一签名密钥，但载荷中的 `role` 与 `terminal` 不同；管理端 token 不能调用教练核销接口，教练 token 不能调用 `/admin/*`。
2. 越权访问统一返回 `1002`（HTTP 仍为 200），前端根据 `1002` 跳转对应登录页或隐藏入口，不得仅依赖前端路由守卫。
3. 教练身份校验顺序：`token` 有效 → `role=1` → `coach.status=1` 且在岗；任一不满足返回 `1002` 或 `1004`。
4. 账号被禁用 / 冻结（`user.status=0`）时，除 `GET /user/info`、`POST /user/logout` 外全部返回 `1004`。

**Base URL 与代理**：

| 环境   | Base URL                                | 说明                    |
| ---- | --------------------------------------- | --------------------- |
| 本地开发 | `http://localhost:8080`（跨机联调为 `http://<后端局域网IP或穿透域名>:8080`） | 后端直连，无 `/api` 前缀；前端通过环境变量配置 |
| 测试环境 | `https://test-api.classfit.example.com` | 与生产同构，允许 Mock 开关      |
| 生产环境 | `https://api.classfit.example.com`      | 仅 HTTPS；小程序需在后台配置合法域名 |

> 旧版文档中的 `http://localhost:8080/api` 前缀已废弃。前端统一把 Base URL 配到域名（含端口），请求路径直接以 `/user/...`、`/admin/...` 开头，禁止再拼接 `/api`，避免出现 `/api/api` 双重前缀。

## 二、通用约定

### 2.1 请求方式

遵循 RESTful 语义，方法使用规则如下：

| 方法     | 语义        | 典型场景              | 请求体                    |
| ------ | --------- | ----------------- | ---------------------- |
| GET    | 查询，幂等，可缓存 | 列表、详情、余量、看板       | 无                      |
| POST   | 新增或执行动作   | 登录、下单、支付、核销、AI 对话 | JSON（上传与导入为 multipart） |
| PUT    | 全量/局部更新   | 修改资料、上下架、审核、状态流转  | JSON                   |
| DELETE | 删除或取消     | 取消候补、放弃计划、删除会话    | 无（参数在路径/查询串）           |

- 请求与响应默认 `Content-Type: application/json; charset=UTF-8`；文件上传 `multipart/form-data`；AI 对话 `text/event-stream`。
- GET 请求参数一律放在 query string，不放入 body；POST/PUT 参数放在 JSON body，路径参数除外。
- 所有时间字符串均为服务器本地时间（`Asia/Shanghai`），不接受客户端时区换算。
- 单次请求体不超过 2MB；上传文件单文件不超过 10MB。

### 2.2 URL 约定

1. **不使用 `/api` 前缀，不带版本号**：`POST /user/login`、`GET /admin/venue/page`。
2. 资源命名使用小写单词，多词用中划线：`/group-buy`、`/points-goods`、`/cancel-rule`、`/unread-count`。
3. 路径参数使用 `{name}` 占位：`/booking/{id}`、`/payment/{orderNo}`、`/chat/session/{sessionId}`、`/waitlist/position/{scheduleId}`。
4. 管理端接口统一 `/admin` 前缀，第二段为业务域，第三段为动作：`/admin/schedule/status`。
5. 分页查询使用 `page`、`pageSize`；筛选参数使用数据库字段的小驼峰形式：`venueId`、`courseId`、`status`、`startDate`、`endDate`。
6. URL 中不允许出现中文与空格；关键词统一做 URL encode（UTF-8）。
7. 不在 URL 中传递用户 ID（`userId` 一律从 token 解析），防止越权探测。

### 2.3 身份认证

**小程序登录流程**：

1. 小程序调用 `wx.login()` 获取临时 `code`（5 分钟有效，一次性）。
2. 调用 `POST /user/wxLogin`，后端调用微信 `jscode2session` 换取 `openid`，按 `openid` 查找或创建 `user` 记录。
3. 返回 JWT `token` 与用户基础信息；后续请求统一在请求头携带 `Authorization: Bearer {token}`。
4. 需要手机号时，用户点击授权按钮后调用 `POST /user/bindPhone` 绑定；未绑定手机号不阻断浏览与约课，但购买会员卡、退款等场景要求已绑定。

**请求头规范**：

| 请求头               | 必填         | 说明                                         |
| ----------------- | ---------- | ------------------------------------------ |
| `Authorization`   | 鉴权接口必填     | 固定格式 `Bearer {token}`，中间一个空格，区分大小写         |
| `Content-Type`    | 有 body 时必填 | `application/json` / `multipart/form-data` |
| `X-Device-Id`     | 写接口建议必填    | 前端安装时生成的 UUID，用于风控滑动窗口；缺省时退化为 IP 维度        |
| `Idempotency-Key` | 指定写接口必填    | 见 2.7；值建议为 UUID v4，长度 8~64                 |
| `X-Request-Id`    | 否          | 前端链路追踪 ID，后端原样回写响应头并写入日志                   |

**JWT 与 Redis 白名单**：

- JWT 载荷：`userId`、`role`、`terminal`（`mp` / `admin`）、`jti`、`exp`；有效期 7 天，管理端 8 小时。
- 登录成功写入 `login:token:{jti}`（String，TTL 与 JWT 一致）；每次请求校验签名 + 白名单是否存在。
- 退出登录删除 `login:token:{jti}`，使 token 立即失效；重复退出返回成功。
- 小程序端 token 过期统一返回 `1001`，前端静默调用 `wxLogin` 重新换取，最多重试 1 次；重试仍失败跳转登录页。
- 管理端 token 过期返回 `1001`，前端跳转 `/login` 并清理本地缓存。

**角色校验**：后端在 Controller 层通过注解声明所需角色，越权返回 `1002`；教练端接口额外校验 `coach.user_id = token.userId`，跨教练查询返回 `1002`。

### 2.4 统一返回结构

所有接口（含失败）HTTP 状态码固定为 `200`，网络/网关异常（如 502、504）不在业务契约内。响应体结构：

| 字段     | 类型                    | 说明                                |
| ------ | --------------------- | --------------------------------- |
| `code` | integer               | 业务码，`0` 表示成功，非 0 见错误码表            |
| `msg`  | string                | 提示文案，成功固定为 `ok`；失败为可直接展示的中文提示     |
| `data` | object / array / null | 业务数据；失败时通常为 `null`，部分场景返回上下文（如余量） |

```json
{"code":0,"msg":"ok","data":{"success":true}}
```

```json
{"code":1201,"msg":"该场次已约满，可加入候补","data":{"remain":0,"waitlistCount":12}}
```

**错误码总表**（唯一权威，前端按 `code` 分支，禁止匹配 `msg` 文案）：

| code | 含义                         | 触发场景                                      | 前端动作建议                          |
| ---- | -------------------------- | ----------------------------------------- | ------------------------------- |
| 0    | 成功                         | 业务处理成功                                    | 按接口文档读取 `data`                  |
| 1001 | 未登录 / token 失效             | 未携带 token、JWT 过期、Redis 白名单不存在、签名错误        | 清理本地 token；小程序静默重登一次，管理端跳登录页    |
| 1002 | 无权限 / 角色不符                 | 会员调 `/admin/*`、非本人教练调教练接口、越权操作他人订单        | 提示无权限并隐藏入口，禁止重试                 |
| 1003 | 参数校验失败                     | 必填缺失、手机号/密码格式不符、枚举越界、金额为负、时间倒置            | 取 `msg` 做表单内联提示，不弹全局 toast      |
| 1004 | 账号不可用（禁用/冻结）               | `user.status=0`、爽约冻结期内下单                  | 展示冻结原因与解冻时间，引导联系客服              |
| 1201 | 已约满（可加入候补）                 | Redis 库存为 0 或 `booked_count>=capacity`    | 弹窗引导加入候补，刷新余量                   |
| 1202 | 请求过于频繁（限流/风控拦截）            | 约课 60s 超 10 次、领券 60s 超 20 次、同 IP 刷接口      | 按钮禁用并倒计时，禁止自动重试风暴               |
| 1203 | 重复提交 / 重复下单                | 同 `Idempotency-Key` 已完成、同用户同场次已有有效预约、重复领券 | 视为已成功：刷新订单/券列表，不重复提交            |
| 1204 | 卡次数不足                      | 次卡剩余 0 次、卡已过期、卡与课程不匹配                     | 引导购买会员卡或改用在线支付                  |
| 1205 | 账号被冻结（爽约惩罚）                | 连续爽约触发冻结、命中黑名单设备                          | 展示解冻时间，禁用约课按钮                   |
| 1206 | 未到开售时间                     | 当前时间早于 `sale_time`                        | 展示倒计时，不弹错误 toast（属于正常态）         |
| 1207 | 场次不可约（已结束/已取消/已满）          | `status` 为 2/3/4、已过 `end_time`、开课后        | 刷新场次状态并返回列表                     |
| 1208 | 系统繁忙，请重试（乐观锁冲突/并发）         | 场次/卡/券 `version` 冲突、库存对账中、热点锁等待超时         | 指数退避重试 ≤3 次，每次间隔 300/600/1200ms |
| 1209 | 场次不存在                      | `scheduleId` 不存在或已删除                      | 返回课表页并提示场次已下架                   |
| 1301 | 已在候补队列                     | 同一用户对同一场次重复加入候补                           | 跳转候补详情，展示当前排位                   |
| 1302 | 候补记录不存在或已失效                | 候补已取消/已过期/已递补完成                           | 刷新候补列表                          |
| 1303 | 递补确认已超时                    | 超过 `expire_at`（递补后 10 分钟）未确认              | 关闭确认弹窗，提示名额已顺延下一位               |
| 1401 | 优惠券不可用（门槛/过期/已用/不适用）       | 未达门槛、券已过期/已用、课程类型不适用、场次不匹配                | 展示具体原因，清除选券后重新预结算               |
| 1402 | 积分不足                       | 兑换所需积分大于当前余额                              | 展示差额，引导签到/约课获取积分                |
| 1403 | 拼团失败（已满/超时/已结束）            | 团已满员、已过 `expire_time`、团已失败/成团             | 展示退款进度，提供“开新团”入口                |
| 1404 | 支付失败 / 订单状态异常              | 支付单非待支付、金额校验不一致、booking 状态非 0             | 刷新支付单与预约状态，重新发起支付               |
| 1405 | 当前状态不可取消（已核销/已开始/已取消）      | booking 状态为 2/3/4/5/6、已开课                 | 刷新预约详情，隐藏取消按钮                   |
| 1406 | 积分商品库存不足                   | `points_goods.stock<=0` 或并发兑换失败           | 刷新商品列表，置灰按钮                     |
| 1500 | 系统内部错误                     | 未捕获异常、数据库超时、空指针                           | 兜底提示“服务开小差了”，上报 traceId         |
| 1501 | 第三方服务异常（微信/LLM/ASR/地图），已降级 | 微信接口超时、LLM 超时/限流、ASR 失败                   | 展示降级说明；AI 可切普通模式重试              |
| 1502 | 文件上传失败（类型/大小不合法）           | 非 jpg/png/webp、超过 10MB、OSS 上传失败           | 提示允许的格式与大小，支持重选                 |
| 1601 | 课程当前状态不允许该操作               | 非草稿/已驳回课程编辑；非待审核状态提交、审核、撤回；非已通过课程上架 | 刷新课程状态，按 `auditStatus` 展示可用操作   |
| 1602 | 课程未通过审核                    | 未通过/待审核课程被会员查看、创建场次、上架              | 提示"课程审核通过后方可操作"，引导先提交审核      |
| 1603 | 非本人课程                      | 教练查看/编辑/提交/撤回他人课程                     | 隐藏入口，返回本人"我的课程"列表              |

> 说明：`1001` 不改变 HTTP 状态码，前端拦截器必须在业务层判断 `code`；`1206` 与 `1301` 属于可预期业务态，UI 用引导而非报错。

### 2.5 分页约定

全站列表接口统一分页结构，前端封装一套逻辑即可覆盖所有列表。

**请求参数**（所有分页接口通用，均为可选）：

| 参数名        | 类型      | 必填  | 默认值 | 说明                            |
| ---------- | ------- | --- | --- | ----------------------------- |
| `page`     | integer | 否   | 1   | 页码，从 1 开始；小于 1 按 1 处理         |
| `pageSize` | integer | 否   | 10  | 每页条数，范围 1~100；超过 100 按 100 处理 |

**响应结构**（固定放在 `data` 中）：

| 字段        | 类型      | 说明                                        |
| --------- | ------- | ----------------------------------------- |
| `total`   | integer | 符合条件的总条数（`long` 转 number，前端无需精度处理）        |
| `pages`   | integer | 总页数，`ceil(total/pageSize)`；`total=0` 时为 0 |
| `records` | array   | 当前页数据数组                                   |

```json
{"code":0,"msg":"ok","data":{"total":35,"pages":4,"records":[{"id":"1847362910283746701"}]}}
```

**约定细则**：

1. 筛选条件为空字符串或 `null` 时表示不筛选；数组类筛选使用逗号分隔，如 `status=1,2`。
2. 列表默认排序在接口内注明；未注明时按 `create_time DESC, id DESC`，保证翻页稳定。
3. 分页接口的 `data` 不额外包裹 `list` 字段；非分页列表（如 `GET /schedule/onsale`、`GET /card/list` 的简单模式）返回 `data.list`，在对应接口中单独说明。
4. 前端下拉选择等需要全量数据的场景，使用 `pageSize=100` 拉取，禁止通过循环翻页拉全表。

### 2.6 字段与业务约定

1. **命名**：JSON 字段统一小驼峰，由数据库下划线字段自动映射（`checkin_code` → `checkinCode`，`sale_time` → `saleTime`）。禁止出现同义别名（如 `avatarUrl` 与 `avatar` 并存），以本文档示例为准。
2. **ID 字符串化**：所有 `bigint` 主键与外键在 JSON 中一律为 **string**（雪花 ID 19 位，超出 JS `Number.MAX_SAFE_INTEGER`）；请求参数可传字符串或数字，后端按字符串解析。
3. **金额**：`decimal(10,2)`，JSON 用 number，保留两位小数；比例 `decimal(3,2)`（`0.90` 表示 9 折）；积分、次数用 integer。
4. **时间**：日期时间 `yyyy-MM-dd HH:mm:ss`；日期 `yyyy-MM-dd`；月份 `yyyy-MM`；时区固定 `Asia/Shanghai`；时间戳字段（如 `timestamp`）为毫秒。
5. **枚举**：状态、类型字段均为 integer，取值见 5.2；前端下拉文案由前端硬编码，后端不下发字典接口。
6. **布尔**：使用 `true/false`；数据库 `tinyint(1)` 映射。
7. **空值**：可选字段未填写时返回 `null`（数组返回 `[]`，字符串返回 `""` 视字段语义而定，以示例为准）；前端需做空值兜底。
8. **软删除**：所有业务表 `deleted=0/1`，删除接口为逻辑删除；已删除数据不出现在任何查询中，ID 不可复用。
9. **扩展字段**：后端可能追加新字段，前端必须忽略未知字段；不得因新增字段导致解析失败。
10. **金额与积分展示**：`payAmount` 为实际支付金额；`originAmount` 为原价；`discountAmount` 为优惠合计；`cancelPenalty` 为取消费用；均以服务端计算为准，前端不得自行计算后提交。
11. **截止时间类字段**：`expireTime`（普通约课待支付）、`payExpireTime`（拼团成员支付）、`expireAt`（候补递补锁位）均由服务端生成，一律以接口返回为准；前端不得用本地时间加固定时长推算，也不得因场次信息变化自行改写倒计时终点。

### 2.7 幂等与并发

**幂等键 `Idempotency-Key`**：

| 接口                                | 是否强制 | 缓存 Key                            | TTL   | 命中行为                                  |
| --------------------------------- | ---- | --------------------------------- | ----- | ------------------------------------- |
| `POST /booking`                   | 强制   | `idem:booking:{userId}:{key}`     | 10 分钟 | 直接返回首次成功结果（相同 `code/data`）            |
| `POST /payment/mock-pay`          | 强制   | `idem:pay:{orderNo}:{key}`        | 10 分钟 | 返回首次支付结果，不重复扣减                        |
| `POST /coupon/receive`            | 强制   | `idem:coupon:{userId}:{couponId}` | 24 小时 | 返回首次领取结果；超 `per_user_limit` 返回 `1401` |
| `POST /group-buy`                 | 强制   | `idem:group:{userId}:{key}`       | 10 分钟 | 返回已创建的团                               |
| `POST /group-buy/{id}/join`       | 强制   | `idem:join:{userId}:{groupId}`    | 10 分钟 | 重复参团返回 `1203`                         |
| `POST /waitlist/{id}/confirm`     | 强制   | `idem:waitlist:{id}:{key}`        | 10 分钟 | 返回首次转正预约单，防重复转正                        |
| `POST /admin/booking/{id}/refund` | 强制   | `idem:refund:{bookingId}:{key}`   | 24 小时 | 返回首次退款单                               |
| `POST /plan`                      | 建议（`draftId` 确认模式强制） | `idem:plan:{userId}:{key}` | 30 分钟 | 返回已确认生成的正式计划，防重复落表 |
| `POST /review`                    | 建议   | 唯一索引 `uk_booking(booking_id)` 兜底  | —     | 重复评价返回 `1203`                         |
| `POST /points/exchange`           | 建议   | `idem:exchange:{userId}:{key}`    | 10 分钟 | 返回首次兑换单                               |

实现约定：服务端以 `SET NX EX` 预占幂等键，处理完成后写入序列化结果；处理中重复请求返回 `1208`（可重试），已完成返回缓存结果。请求未带键时，`POST /booking` 直接返回 `1003`。

**乐观锁**：`course`、`course_schedule`、`membership_card`、`coupon` 带 `version` 字段。

- 更新语句必须带 `WHERE id=? AND version=?`，`affected_rows=0` 返回 `1208`。
- 场次容量调整、卡次数变更、券发放量调整必须走乐观锁；前端提交时回传查询得到的 `version`。课程编辑、提交审核、审核通过/驳回同样走 `course.version` 乐观锁，冲突返回 `1208`。
- 并发扣减库存不使用乐观锁，使用 Redis Lua + DB 条件更新兜底，失败返回 `1201`/`1208`。

**分布式锁与唯一索引**：

- **Redis 快速过滤 + MySQL 统一容量守卫**：Redis `schedule:stock:{id}` 执行 Lua 原子预扣承担高并发快速过滤；数据库事务内固定按 **`L1(course_schedule FOR UPDATE) → L2(group_buy) → L3(waitlist) → L4(booking) → L5(payment_order) → L6(卡/券/积分)`** 全局锁顺序加锁，并在 `L1` 下强制校验统一容量不等式 **`booked_count + activeHold + groupLocked < capacity`**（`activeHold` 为未过期未转正已通知候补数，`groupLocked` 为进行中拼团待成团成员数），杜绝跨通道超卖。
- 防重复下单：`booking:lock:{userId}:{scheduleId}`（SET NX EX 10s）+ `booking`/`waitlist` 表 `STORED` 生成列唯一索引 `uk_user_schedule(user_id, schedule_id, active_flag)`。
- 防重复领券：`user_coupon` 不建唯一索引（`per_user_limit` 可大于 1），限领由事务内 `COUNT(*)` + Redis `coupon:lock:{userId}:{couponId}`（SET NX EX 5s）串行化保证；超限返回 `1401`。
- 候补队列：Redis ZSet `waitlist:queue:{scheduleId}`（score=入队毫秒时间戳）。
- 库存安全对账：每 5 分钟扫描未来可约场次，仅当无在途锁且连续两个周期偏差一致时，使用 Lua CAS 条件更新缓存并记录 `operation_log`，严禁盲目覆盖 Redis。

**事务边界**：约课、取消、退款、拼团成团为本地事务；通知、积分发放、评分聚合走 MQ（outbox 表 `mq_outbox` 保障最终一致），事务提交后异步执行，失败重试 3 次并记录。

### 2.8 环境与 Mock / SSE / WS

**环境变量**：

| 项         | 开发                            | 生产                                       | 说明          |
| --------- | ----------------------------- | ---------------------------------------- | ----------- |
| Base URL  | `http://localhost:8080`       | `https://api.classfit.example.com`       | 无 `/api`    |
| WebSocket | `ws://localhost:8080/ws/chat` | `wss://api.classfit.example.com/ws/chat` | 小程序必须 `wss` |
| 上传域名      | OSS 测试 Bucket                 | OSS 生产 Bucket                            | 返回完整 URL    |
| 模拟支付      | 开启                            | 开启（演示边界）                                 | 不接真实资金流     |

**Mock 约定**：

1. 使用 Apifox 维护接口集合，目录与本文档章节一致（会员端 17 个目录、管理端 15 个目录）。
2. Mock 环境 Base URL 指向 Apifox Mock 地址，通过请求头 `X-Mock: 1` 区分；真实联调时移除该头。
3. Mock 数据必须满足：ID 为 19 位字符串、时间格式正确、枚举在 5.2 范围内、分页结构完整；成功与失败样例各一份，失败样例至少覆盖本章节核心错误码。
4. AI 对话、支付、上传三个接口不做静态 Mock，联调时使用后端测试环境。

**SSE（`POST /chat`）**：

- 响应头 `Content-Type: text/event-stream; charset=UTF-8`、`Cache-Control: no-cache`、`Connection: keep-alive`、`X-Accel-Buffering: no`。
- 每 15 秒发送一次注释帧 `: ping` 保活；服务端处理完成发送 `event: done` 后关闭连接。
- 事件类型固定六类：`tool_call`、`tool_result`、`answer`、`plan`、`done`、`error`；`data` 为单行 JSON，不含换行。
- 前端使用 `fetch` + `ReadableStream` 解析（小程序用 `wx.request` 的 `enableChunked`），逐帧按 `\n\n` 切分；禁止使用 `EventSource`（无法携带 `Authorization` 头）。

**WebSocket（`WS /ws/chat`）**：

- 连接地址携带一次性票据：`wss://.../ws/chat?ticket={ticket}`；票据由 `POST /chat` 返回的 `wsTicket` 或登录后 `GET /chat/sessions` 响应中的 `wsTicket` 提供，5 分钟有效。
- 帧协议：客户端发送 `{"type":"chat","sessionId":"...","message":"..."}`；服务端回推与 SSE 相同六类事件，另加 `{"type":"pong"}` 心跳。
- 断线重连退避 1s/2s/4s，最多 3 次；重连后通过 `GET /chat/history` 补齐消息。

## 三、会员端接口（小程序，共 76 个）

> 本章接口供微信小程序会员与教练使用。除标注“公开”的接口外，均需在请求头携带 `Authorization: Bearer {token}`；写接口建议携带 `X-Device-Id`。教练端接口（3.13、3.17）要求 `role=1`，其余接口 `role=0` 或 `role=1` 均可访问（教练账号同样具备会员能力，用于演示）。

### 3.1 账号与通用（10 个）

> 承载登录注册、资料维护、文件上传、服务器对时与订阅消息授权，是其余模块的前置。

#### 3.1.1 手机号密码注册

**地址**：`POST /user/register`　**请求头**：无（公开接口，建议携带 `X-Device-Id`）　**说明**：使用手机号与密码创建会员账号，用于 Web 端兼容调试与演示环境；小程序主流程走 3.1.3 微信登录。

| 参数名      | 类型     | 必填  | 说明                                  |
| -------- | ------ | --- | ----------------------------------- |
| phone    | string | 是   | 手机号，11 位，正则 `^1[3-9]\d{9}$`         |
| password | string | 是   | 密码，6~32 位，至少包含字母与数字                 |
| nickname | string | 否   | 昵称，≤50 字符；缺省时按“会员+手机号后四位”生成         |
| code     | string | 否   | 短信验证码，演示环境固定 `123456`，生产环境接入短信服务后校验 |

返回示例：

```json
{"code":0,"msg":"ok","data":{"userId":"1847362910283746305","nickname":"练练","role":0,"token":"eyJhbGciOiJIUzI1NiJ9.eyJ1c2VySWQiOiIxODQ3In0.xxx"}}
```

**失败分支**：

| 场景      | code | msg                |
| ------- | ---- | ------------------ |
| 手机号格式非法 | 1003 | 手机号格式不正确           |
| 手机号已注册  | 1003 | 该手机号已注册，请直接登录      |
| 密码强度不足  | 1003 | 密码需 6~32 位且包含字母与数字 |

> 业务说明：注册成功即写入 `user`（`role=0`、`status=1`、`points=0`、`credit_score=100`），密码使用 BCrypt 存储；同一手机号软删除后重新注册仍视为已存在，需走账号找回流程。该接口不幂等，重复提交由手机号唯一索引拦截并返回 1003。

#### 3.1.2 手机号密码登录

**地址**：`POST /user/login`　**请求头**：无（公开接口）　**说明**：手机号 + 密码登录，返回 JWT；管理端账号不可通过本接口登录（返回 1002），须使用 4.1.1。

| 参数名      | 类型     | 必填  | 说明                           |
| -------- | ------ | --- | ---------------------------- |
| phone    | string | 是   | 手机号                          |
| password | string | 是   | 密码明文（HTTPS 传输，服务端 BCrypt 校验） |

返回示例：

```json
{"code":0,"msg":"ok","data":{"token":"eyJhbGciOiJIUzI1NiJ9.eyJ1c2VySWQiOiIxODQ3In0.xxx","userId":"1847362910283746305","role":0,"nickname":"练练","avatarUrl":"","isNewUser":false}}
```

**失败分支**：

| 场景           | code | msg                             |
| ------------ | ---- | ------------------------------- |
| 手机号或密码错误     | 1003 | 手机号或密码错误                        |
| 账号被禁用或冻结     | 1004 | 账号已被冻结，解冻时间 2026-11-06 00:00:00 |
| 管理端账号调用小程序登录 | 1002 | 请使用管理端登录入口                      |

> 业务说明：连续 5 次密码错误锁定 10 分钟并记录风控日志；登录成功写入 `login:token:{jti}` 白名单，同一账号允许最多 5 个终端在线。

#### 3.1.3 微信小程序登录

**地址**：`POST /user/wxLogin`　**请求头**：无（公开接口）　**说明**：小程序调用 `wx.login` 获取 code 后换取登录态，首次登录自动创建会员账号并返回 `isNewUser=true`。

| 参数名       | 类型     | 必填  | 说明                             |
| --------- | ------ | --- | ------------------------------ |
| code      | string | 是   | `wx.login` 返回的临时凭证，5 分钟有效且一次性  |
| nickname  | string | 否   | 昵称，仅首次登录时写入                    |
| avatarUrl | string | 否   | 头像 URL，仅首次登录时写入                |
| deviceId  | string | 否   | 设备 UUID，缺省时读取请求头 `X-Device-Id` |

返回示例：

```json
{"code":0,"msg":"ok","data":{"token":"eyJhbGciOiJIUzI1NiJ9.eyJ1c2VySWQiOiIxODQ3In0.xxx","userId":"1847362910283746305","role":0,"isNewUser":true,"needBindPhone":true,"nickname":"","avatarUrl":"","coachId":null}}
```

**失败分支**：

| 场景          | code | msg            |
| ----------- | ---- | -------------- |
| code 为空或已使用 | 1003 | 登录凭证无效，请重新授权   |
| 微信接口超时      | 1501 | 微信服务暂不可用，请稍后重试 |
| 账号被禁用       | 1004 | 账号已被禁用         |

> 业务说明：后端以 `openid` 唯一索引查找账号；`coach` 表存在 `user_id` 关联时返回 `coachId` 并置 `role=1`。`code` 只能消费一次，前端不得缓存复用；`needBindPhone=true` 表示尚未绑定手机号。

#### 3.1.4 绑定手机号

**地址**：`POST /user/bindPhone`　**请求头**：`Authorization: Bearer {token}`，`X-Device-Id`　**说明**：用户点击授权按钮后，用微信手机号快速验证组件的 code 绑定手机号。

| 参数名     | 类型     | 必填  | 说明                              |
| ------- | ------ | --- | ------------------------------- |
| code    | string | 是   | `getPhoneNumber` 回调返回的动态令牌 code |
| phone   | string | 否   | 备用方式：短信验证码绑定时的手机号               |
| smsCode | string | 否   | 备用方式：短信验证码，与 phone 同时传          |

返回示例：

```json
{"code":0,"msg":"ok","data":{"phone":"13800001234","bound":true}}
```

**失败分支**：

| 场景          | code | msg              |
| ----------- | ---- | ---------------- |
| code 过期或无效  | 1501 | 手机号授权已过期，请重新点击授权 |
| 手机号已被其他账号绑定 | 1003 | 该手机号已绑定其他账号      |
| 当前账号已绑定     | 1203 | 已绑定手机号，请勿重复操作    |

> 业务说明：一个手机号全局唯一；绑定成功后同一 openid 与手机号账号合并（以当前登录账号为主账号，历史订单保留）。本接口幂等，重复绑定同一手机号返回 1203。

#### 3.1.5 退出登录

**地址**：`POST /user/logout`　**请求头**：`Authorization: Bearer {token}`　**说明**：删除 Redis token 白名单，使当前 JWT 立即失效。

无请求参数。

返回示例：`{"code":0,"msg":"ok","data":null}`

**失败分支**：`1001`（msg「登录已过期」，触发：token 已失效）——前端按已退出处理，清理本地缓存即可。

> 业务说明：只注销当前 token，同账号其他设备不受影响；重复退出视为成功，保证幂等。

#### 3.1.6 查询当前用户信息

**地址**：`GET /user/info`　**请求头**：`Authorization: Bearer {token}`　**说明**：用于“我的”页面展示账号、会员权益概览与未读消息数。

无请求参数。

返回示例：

```json
{"code":0,"msg":"ok","data":{"id":"1847362910283746305","phone":"13800001234","nickname":"练练","realName":"","avatarUrl":"https://oss.classfit.example.com/avatar/1.png","gender":2,"role":0,"status":1,"points":320,"creditScore":100,"freezeUntil":null,"coachId":null,"cardCount":2,"couponCount":5,"unreadCount":3,"createTime":"2026-09-01 10:20:00"}}
```

**失败分支**：`1001`（未登录）；`1004`（账号被禁用，msg「账号已被禁用」）；`1500`（聚合查询超时）。

> 业务说明：`cardCount` 为状态可用的会员卡数，`couponCount` 为未使用且未过期的券数，`unreadCount` 为站内消息未读数，三者实时聚合（Redis 缓存 60 秒）。`freezeUntil` 非空表示爽约冻结中。

#### 3.1.7 修改用户资料

**地址**：`PUT /user/info`　**请求头**：`Authorization: Bearer {token}`　**说明**：修改当前登录用户的昵称、头像、性别等资料；手机号变更需走 3.1.4。

| 参数名       | 类型      | 必填  | 说明                            |
| --------- | ------- | --- | ----------------------------- |
| nickname  | string  | 否   | 昵称，1~50 字符；敏感词校验不通过返回 1003    |
| avatarUrl | string  | 否   | 头像 URL，须为 3.1.8 返回的地址，≤255 字符 |
| gender    | integer | 否   | 0 未知 1 男 2 女                  |

返回示例：`{"code":0,"msg":"ok","data":null}`

**失败分支**：

| 场景           | code | msg              |
| ------------ | ---- | ---------------- |
| 昵称含敏感词       | 1003 | 昵称包含违规内容         |
| 身高/体重超范围     | 1003 | 身高需在 50~250cm 之间 |
| 头像地址非本系统 OSS | 1003 | 头像地址不合法          |

> 业务说明：字段可选，未传保持原值；只允许修改本人资料。更新后昵称/头像在历史订单中的快照不回溯。接口幂等，重复提交结果一致。

#### 3.1.8 通用文件上传

**地址**：`POST /upload`　**请求头**：`Authorization: Bearer {token}`，`Content-Type: multipart/form-data`　**说明**：通用图片上传，用于头像、课程封面、场馆封面、知识库封面等。

| 参数名     | 类型     | 必填  | 说明                                                 |
| ------- | ------ | --- | -------------------------------------------------- |
| file    | file   | 是   | 表单文件字段，支持 jpg/jpeg/png/webp，单文件 ≤10MB              |
| bizType | string | 否   | 业务类型：avatar / review / knowledge，默认 avatar，仅用于目录归类 |

返回示例：

```json
{"code":0,"msg":"ok","data":{"url":"https://oss.classfit.example.com/upload/2026/10/30/9f2c1a7e.png","fileName":"9f2c1a7e.png","size":182734,"mimeType":"image/png"}}
```

**失败分支**：

| 场景        | code | msg                 |
| --------- | ---- | ------------------- |
| 文件类型不支持   | 1502 | 仅支持 jpg/png/webp 格式 |
| 文件超过 10MB | 1502 | 文件大小不能超过 10MB       |
| OSS 上传失败  | 1502 | 文件上传失败，请稍后重试        |

> 业务说明：后端生成 UUID 文件名，按 `bizType/yyyy/MM/dd` 分目录；返回的 `url` 为完整可访问地址，前端直接存入 `avatar` 等字段。上传与业务保存是两次独立请求，先上传后保存。单文件上传非幂等，但相同文件重复上传会产生不同 URL，前端以最后一次返回为准。

#### 3.1.9 服务器时间

**地址**：`GET /common/time`　**请求头**：无（公开接口）　**说明**：返回服务端当前时间与时间戳，用于开售倒计时、候补确认倒计时对时，避免手机本地时间偏差。

无请求参数。

返回示例：

```json
{"code":0,"msg":"ok","data":{"serverTime":"2026-10-30 19:59:58","timestamp":1793889598000,"timezone":"Asia/Shanghai","offsetSeconds":0}}
```

**失败分支**：`1500`（msg「系统内部错误」，触发：NTP 同步异常）。

> 业务说明：前端以 `timestamp` 为基准计算剩余秒数，并在本地每 30 秒校准一次；倒计时归零只触发按钮可用，最终以下单接口返回的 1206/1207 为准，禁止仅靠本地倒计时绕过服务端校验。

#### 3.1.10 记录订阅消息授权

**地址**：`POST /subscribe`　**请求头**：`Authorization: Bearer {token}`　**说明**：用户点击 `wx.requestSubscribeMessage` 后，将授权结果上报后端，用于开课提醒、候补递补、退款结果等微信订阅消息下发。

| 参数名         | 类型              | 必填  | 说明                                                                                                         |
| ----------- | --------------- | --- | ---------------------------------------------------------------------------------------------------------- |
| templateIds | array\<string\> | 是   | 模板 ID 数组，1~3 个，取值为 `CLASS_REMIND` / `WAITLIST_CALL` / `BOOKING_RESULT` / `REFUND_RESULT` / `SYSTEM_NOTICE` |
| results     | array\<string\> | 否   | 与 `templateIds` 一一对应的授权结果：accept / reject / ban / filter                                                   |
| scene       | string          | 否   | 授权场景：booking / waitlist / card / review，默认 booking                                                         |

返回示例：

```json
{"code":0,"msg":"ok","data":{"subscribed":["CLASS_REMIND","WAITLIST_CALL"],"rejected":["BOOKING_RESULT"]}}
```

**失败分支**：

| 场景                    | code | msg              |
| --------------------- | ---- | ---------------- |
| templateIds 为空或超过 3 个 | 1003 | 订阅模板数量需在 1~3 个之间 |
| 模板 ID 非法              | 1003 | 订阅模板不存在          |

> 业务说明：每次授权都会覆盖更新 `user_subscribe`（按 `user_id + template_id` 唯一），`status` 记录 0 拒绝 / 1 同意；微信订阅消息为一次性授权，下发一条后需用户再次授权，后端在每次关键节点前检查授权状态并降级为站内消息。

### 3.2 场馆与课程（4 个）

> 场馆与课程为只读基础数据，公开可浏览（携带 token 时返回个性化距离与收藏状态）。

#### 3.2.1 场馆列表

**地址**：`GET /venue/list`　**请求头**：无（公开）；携带 token 时补充距离排序所需用户定位　**说明**：分页查询营业中场馆，支持城市、关键词与距离排序。

| 参数名       | 类型      | 必填  | 说明                                        |
| --------- | ------- | --- | ----------------------------------------- |
| city      | string  | 否   | 城市名，如“杭州”，≤20 字符                          |
| keyword   | string  | 否   | 场馆名/地址模糊搜索，≤50 字符                         |
| longitude | number  | 否   | 用户经度，-180~180；与 latitude 同时传才计算距离         |
| latitude  | number  | 否   | 用户纬度，-90~90                               |
| sortBy    | string  | 否   | distance（距离升序）/ rating（评分降序）/ default（默认） |
| page      | integer | 否   | 页码，默认 1                                   |
| pageSize  | integer | 否   | 每页条数，默认 10，最大 100                         |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":2,"pages":1,"records":[{"id":"1847362910283746501","name":"ClassFit 滨江旗舰店","city":"杭州","district":"滨江区","address":"江南大道 588 号 3 层","longitude":120.211,"latitude":30.208,"phone":"0571-88886666","businessHours":"09:00-22:00","status":1,"distanceKm":1.8,"courseCount":12}]}}
```

**失败分支**：`1003`（经纬度越界，msg「坐标参数不合法」）；`1500`（地图服务异常）。

> 分页与筛选：仅返回 `status=1` 的场馆；`sortBy=distance` 时必须传经纬度，否则降级为默认排序；结果默认按距离升序（无坐标时按 `id ASC`）。

#### 3.2.2 场馆详情

**地址**：`GET /venue/{id}`　**请求头**：无（公开）　**说明**：查询单个场馆详情及在售课程、教练概览。

| 参数名       | 类型     | 必填  | 说明          |
| --------- | ------ | --- | ----------- |
| id        | string | 是   | 场馆 ID（路径参数） |
| longitude | number | 否   | 经度，用于返回距离   |
| latitude  | number | 否   | 纬度，用于返回距离   |

返回示例：

```json
{"code":0,"msg":"ok","data":{"id":"1847362910283746501","name":"ClassFit 滨江旗舰店","city":"杭州","district":"滨江区","address":"江南大道 588 号 3 层","longitude":120.211,"latitude":30.208,"phone":"0571-88886666","businessHours":"09:00-22:00","status":1,"distanceKm":1.8,"coverUrl":"https://oss.classfit.example.com/venue/1.jpg","description":"请提前 10 分钟到店，自带运动鞋","courses":[{"id":"1847362910283746601","name":"燃脂搏击","type":2,"durationMinutes":60,"avgRating":4.8}],"coaches":[{"id":"1847362910283746401","realName":"Leo","specialties":"搏击/体能","rating":4.9}]}}
```

**失败分支**：`1003`（id 非法，msg「场馆 ID 不合法」）；`1003`（场馆不存在或已停业，msg「场馆不存在」）。

> 业务说明：已停业场馆（`status=0`）返回 1003 而非空对象，前端展示“场馆已停业”；`courses`、`coaches` 最多各返回 10 条，全量数据走对应列表接口。

#### 3.2.3 课程列表

**地址**：`GET /course/list`　**请求头**：无（公开）　**说明**：分页查询上架且审核通过的课程，支持课型、难度与关键词筛选，用于课程库与 AI 推荐结果展示。

| 参数名        | 类型      | 必填  | 说明                                       |
| ---------- | ------- | --- | ---------------------------------------- |
| type       | integer | 否   | 课程类型：1 瑜伽 2 搏击 3 舞蹈 4 力量 5 单车 6 普拉提 7 其他 |
| difficulty | integer | 否   | 难度：1 入门 2 进阶 3 高级                        |
| keyword    | string  | 否   | 课程名模糊搜索，≤50 字符                           |
| minRating  | number  | 否   | 最低评分，0~5                                 |
| sortBy     | string  | 否   | rating（评分降序）/ hot（评价数降序）/ default        |
| page       | integer | 否   | 页码，默认 1                                  |
| pageSize   | integer | 否   | 每页条数，默认 10，最大 100                        |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"id":"1847362910283746601","name":"燃脂搏击","type":2,"difficulty":2,"durationMinutes":60,"coachId":"1847362910283746401","coachName":"Leo","coverUrl":"https://oss.classfit.example.com/course/boxing.jpg","avgRating":4.8,"reviewCount":126,"status":1}]}}
```

**失败分支**：`1003`（type/difficulty 枚举越界，msg「课程类型不合法」）；`1500`（查询超时）。

> 分页与筛选：仅返回 `status=1`（上架）**且** `audit_status=2`（审核通过）的课程；多个筛选条件为 AND 关系；默认按 `review_count DESC, id DESC` 排序。`coachId`/`coachName` 为课程归属教练（`coach_id=0` 的平台课程返回 `null`）。

#### 3.2.4 课程详情

**地址**：`GET /course/{id}`　**请求头**：无（公开）　**说明**：查询课程详情、近期评价与可约场次概览。

| 参数名 | 类型     | 必填  | 说明          |
| --- | ------ | --- | ----------- |
| id  | string | 是   | 课程 ID（路径参数） |

返回示例：

```json
{"code":0,"msg":"ok","data":{"id":"1847362910283746601","name":"燃脂搏击","type":2,"difficulty":2,"durationMinutes":60,"coachId":"1847362910283746401","coachName":"Leo","coverUrl":"https://oss.classfit.example.com/course/boxing.jpg","description":"高强度间歇搏击，燃脂效率高，适合有基础学员。","avgRating":4.8,"reviewCount":126,"status":1,"calories":450,"recentReviews":[{"id":"1847362910283747301","nickname":"练练","rating":5,"content":"教练很专业，节奏紧凑","createTime":"2026-10-28 21:10:00"}],"nextSchedules":[{"id":"1847362910283746701","startTime":"2026-10-31 19:30:00","venueName":"ClassFit 滨江旗舰店","coachName":"Leo","remain":6,"price":49.00,"saleTime":"2026-10-30 20:00:00","status":1}]}}
```

**失败分支**：`1003`（课程不存在或已下架，msg「课程不存在」）；`1602`（课程未通过审核或已下架，msg「课程审核通过后方可查看」）；`1500`（聚合评价超时）。

> 业务说明：仅返回 `status=1 AND audit_status=2` 的课程详情，未通过审核/下架的课程对会员不可见；`recentReviews` 仅返回 `status=1` 已发布评价，最多 3 条；`nextSchedules` 为未来 7 天可约场次，最多 5 条，按 `start_time ASC`。课程下架后详情返回 1003/1602，但历史订单中的课程快照仍可查。`coachId`/`coachName` 为课程归属教练（平台课程为 `null`）。

### 3.3 课表与开售（4 个）

> 课表按“场馆 + 日期”组织，场次带 `saleTime` 定时开售。开售前 `status=0`、不可约（1206）；到点由定时任务置 `status=1` 并预热 Redis 库存；满员置 2、下课置 3、取消置 4。

#### 3.3.1 课表列表

**地址**：`GET /schedule/list`　**请求头**：无（公开）；携带 token 时返回 `myBookingStatus`　**说明**：按场馆、课程、教练与日期查询课表，返回场次余量与状态。

| 参数名       | 类型      | 必填  | 说明                                       |
| --------- | ------- | --- | ---------------------------------------- |
| venueId   | string  | 否   | 场馆 ID；与 courseId 至少传一个                   |
| courseId  | string  | 否   | 课程 ID                                    |
| coachId   | string  | 否   | 教练 ID                                    |
| date      | string  | 否   | 指定日期，`yyyy-MM-dd`；与 startDate/endDate 互斥 |
| startDate | string  | 否   | 起始日期（含），`yyyy-MM-dd`                     |
| endDate   | string  | 否   | 截止日期（含），`yyyy-MM-dd`，跨度 ≤31 天            |
| type      | integer | 否   | 课程类型：1~7，见 5.2                           |
| status    | integer | 否   | 场次状态：0 未开售 1 可约 2 已约满 3 已结束 4 已取消        |
| page      | integer | 否   | 页码，默认 1                                  |
| pageSize  | integer | 否   | 每页条数，默认 10，最大 100                        |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"id":"1847362910283746701","venueId":"1847362910283746501","venueName":"ClassFit 滨江旗舰店","courseId":"1847362910283746601","courseName":"燃脂搏击","courseType":2,"coachId":"1847362910283746401","coachName":"Leo","startTime":"2026-10-31 19:30:00","endTime":"2026-10-31 20:30:00","saleTime":"2026-10-30 20:00:00","capacity":20,"bookedCount":14,"remain":6,"waitlistCount":2,"price":49.00,"status":1,"myBookingStatus":null}]}}
```

**失败分支**：`1003`（日期跨度超过 31 天，msg「查询日期跨度过大」）；`1003`（venueId 与 courseId 均未传，msg「请至少指定场馆或课程」）；`1500`。

> 分页与筛选：默认按 `start_time ASC, id ASC` 排序；`status` 省略时返回 0~3 的场次（不含已取消）；已取消场次仅在明确传 `status=4` 时返回。`remain` 取 Redis 库存，未预热时取 `capacity-bookedCount`。

#### 3.3.2 即将开售列表

**地址**：`GET /schedule/onsale`　**请求头**：无（公开）　**说明**：返回 `saleTime` 在未来的场次，按开售时间升序，供首页“即将开售”倒计时列表使用；响应带 `serverTime` 用于对时。

| 参数名     | 类型      | 必填  | 说明                             |
| ------- | ------- | --- | ------------------------------ |
| venueId | string  | 否   | 场馆 ID，不传返回全部场馆                 |
| date    | string  | 否   | 开售日期筛选，`yyyy-MM-dd`            |
| type    | integer | 否   | 课程类型 1~7                       |
| limit   | integer | 否   | 返回条数，默认 10，最大 50（本接口不分页）       |
| page    | integer | 否   | 兼容分页参数，传了则按分页返回；默认走 `limit` 模式 |

返回示例：

```json
{"code":0,"msg":"ok","data":{"serverTime":"2026-10-30 19:59:58","timestamp":1793889598000,"total":2,"list":[{"id":"1847362910283746701","courseName":"燃脂搏击","courseType":2,"coachName":"Leo","venueName":"ClassFit 滨江旗舰店","startTime":"2026-10-31 19:30:00","saleTime":"2026-10-30 20:00:00","countdownSeconds":2,"capacity":20,"price":49.00,"status":0}]}}
```

**失败分支**：`1003`（limit 超过 50，msg「返回条数不能超过 50」）；`1500`。

> 分页与筛选：默认非分页，返回 `data.list`；仅返回 `status=0` 且 `sale_time > now()` 的场次；`countdownSeconds = saleTime - serverTime`，前端每 30 秒调用一次 `GET /common/time` 校准。开售瞬间前端无需刷新，按钮转为可点后调用 3.4.1 预结算即可。

#### 3.3.3 场次详情

**地址**：`GET /schedule/{id}`　**请求头**：无（公开）；携带 token 时返回我的预约/候补状态　**说明**：查询单个场次的完整信息，用于详情页与下单前确认。

| 参数名 | 类型     | 必填  | 说明          |
| --- | ------ | --- | ----------- |
| id  | string | 是   | 场次 ID（路径参数） |

返回示例：

```json
{"code":0,"msg":"ok","data":{"id":"1847362910283746701","venueId":"1847362910283746501","venueName":"ClassFit 滨江旗舰店","venueAddress":"江南大道 588 号 3 层","courseId":"1847362910283746601","courseName":"燃脂搏击","courseType":2,"difficulty":2,"durationMinutes":60,"coachId":"1847362910283746401","coachName":"Leo","coachAvatar":"https://oss.classfit.example.com/coach/leo.png","startTime":"2026-10-31 19:30:00","endTime":"2026-10-31 20:30:00","saleTime":"2026-10-30 20:00:00","capacity":20,"bookedCount":14,"remain":6,"waitlistCount":2,"price":49.00,"status":1,"myBookingStatus":null,"myWaitlistStatus":null,"serverTime":"2026-10-30 19:59:58"}}
```

**失败分支**：`1209`（场次不存在，msg「场次不存在或已下架」）；`1003`（id 格式非法）；`1500`。

> 业务说明：`status=4`（已取消）场次仍可查询详情，但下单返回 1207；`myBookingStatus` 取值见 `booking.status`，`myWaitlistStatus` 取值见 `waitlist.status`，未参与时为 `null`。

#### 3.3.4 场次实时余量

**地址**：`GET /schedule/{id}/availability`　**请求头**：无（公开）；携带 token 时返回 `myPosition`　**说明**：轻量接口，供下单页轮询余量与候补排位，单次响应 < 100ms。

| 参数名 | 类型     | 必填  | 说明          |
| --- | ------ | --- | ----------- |
| id  | string | 是   | 场次 ID（路径参数） |

返回示例：

```json
{"code":0,"msg":"ok","data":{"scheduleId":"1847362910283746701","status":1,"capacity":20,"bookedCount":14,"remain":6,"waitlistCount":2,"saleTime":"2026-10-30 20:00:00","serverTime":"2026-10-30 19:59:58","canBook":true,"reason":null,"myBookingId":null,"myWaitlistId":null,"myPosition":null,"waitlistExpireAt":null}}
```

**失败分支**：`1209`（场次不存在）；`1207`（场次已结束/已取消，msg「该场次已结束」）；`1500`。

> 业务说明：`canBook=false` 时 `reason` 返回机器可读原因：`NOT_ONSALE`（未开售）、`SOLD_OUT`（已满）、`ENDED`（已结束）、`CANCELLED`（已取消）、`FROZEN`（账号冻结）；前端据 `reason` 展示不同引导。接口只读、不幂等要求，前端建议 5~10 秒轮询一次，禁止高频轰炸（>1 次/秒触发 1202）。

### 3.4 约课（6 个，核心链路）

> **主链路**：`POST /booking/preview`（只读预结算）→ `POST /booking`（校验场次/开售/重复 → Redis Lua 扣库存 → 本地事务写 booking + 核销券 + 扣卡次 + 写流水 + 写支付单 + `booked_count+1` → 提交，失败补偿 Redis）→ 需支付时 `POST /payment/mock-pay` → 预约确认 → 到店由教练 `POST /coach/checkin` 核销完成。
> **并发控制**：库存以 Redis `schedule:stock:{id}` 为准，Lua 原子判断并扣减；DB `booked_count` 条件更新兜底；重复下单由 `Idempotency-Key` + `booking:lock:{userId}:{scheduleId}` + 唯一索引三重防护。

#### 3.4.1 约课预结算

**地址**：`POST /booking/preview`　**请求头**：`Authorization: Bearer {token}`，`X-Device-Id`　**说明**：只读预结算，计算卡次抵扣、优惠券折扣与应付金额，并返回可用性提示；不锁库存、不落单、不核销任何资产。

| 参数名          | 类型      | 必填  | 说明                                  |
| ------------ | ------- | --- | ----------------------------------- |
| scheduleId   | string  | 是   | 场次 ID                               |
| cardId       | string  | 否   | 使用的会员卡 ID；不传则按次在线支付                 |
| userCouponId | string  | 否   | 使用的用户券 ID（`user_coupon.id`），非券模板 ID |
| quantity     | integer | 否   | 预约人数，默认 1，当前版本仅支持 1                 |

返回示例：

```json
{"code":0,"msg":"ok","data":{"scheduleId":"1847362910283746701","totalAmount":49.00,"cardDeduct":0.00,"couponDiscount":20.00,"payAmount":29.00,"pointsEarned":10,"remain":6,"canBook":true,"needPay":true,"cardUsable":true,"couponUsable":true,"cardId":"1847362910283747101","userCouponId":"1847362910283747001","failCode":null,"failMsg":null,"priceDetail":[{"name":"课程原价","amount":49.00},{"name":"满99减20","amount":-20.00}]}}
```

**失败分支**：

| 场景                | code | msg                          |
| ----------------- | ---- | ---------------------------- |
| 未到开售时间            | 1206 | 该场次将于 2026-10-30 20:00:00 开售 |
| 场次已约满             | 1201 | 该场次已约满，可加入候补                 |
| 卡次数不足/卡不适用        | 1204 | 会员卡剩余次数不足                    |
| 优惠券不可用（门槛/过期/不适用） | 1401 | 未满 99 元，该券不可用                |
| 当前用户已预约该场次        | 1203 | 您已预约该场次，请勿重复下单               |

> 业务说明：本接口为只读，允许重复调用，不加幂等键。`canBook=false` 时仍返回 HTTP 200 + `code=0`，具体原因放在 `failCode/failMsg`（如 1206/1201/1207），供前端渲染引导；真正的错误码只在“请求本身不可处理”（如 1209 场次不存在、1004 冻结）时返回。`couponDiscount` 由服务端按券类型计算，前端不得传金额。

#### 3.4.2 提交约课订单

**地址**：`POST /booking`　**请求头**：`Authorization: Bearer {token}`，`X-Device-Id`，**`Idempotency-Key: {uuid}`（强制）**　**说明**：抢课下单核心接口；同事务内完成预约、扣卡次、核销券、写支付单与库存落库。

| 参数名            | 类型     | 必填  | 说明                                                   |
| -------------- | ------ | --- | ---------------------------------------------------- |
| scheduleId     | string | 是   | 场次 ID                                                |
| cardId         | string | 否   | 会员卡 ID；传了则优先扣卡次，不足返回 1204                            |
| userCouponId   | string | 否   | 用户券 ID（`user_coupon.id`）                             |
| remark         | string | 否   | 备注，≤100 字符                                           |
| source         | string | 否   | 来源：`miniapp` / `web` / `agent`，默认 `miniapp`；从 AI 会话推荐卡片跳转确认下单时传 `agent`（D9：AI 自身不直接代下单） |
| agentSessionId | string | 否   | AI 会话 ID，`source=agent` 时**必传**（缺省返回 `1003`），用于会话推荐引流追溯 |

> **字段说明**：`source`/`agentSessionId` 落库为 `booking.source`/`booking.agent_session_id`（用于审计与 Agent 工具追溯）；响应中的 `couponDiscount`、`deductCredits`、`needPay`、`remain` 为派生字段，不单独落库；**`expireTime` 为唯一例外，取值来自下单事务内固化落库的 `booking.pay_expire_time`**（见业务说明第 4 条），不接受前端传入或重算。
> 
> **`source` 字符串 → `booking.source` 枚举映射（唯一口径，后端统一转换，前端不传数字）**：
> 
> | 请求值       | 落库值 | 含义         | 备注                                 |
> | --------- | --- | ---------- | ---------------------------------- |
> | `miniapp` | 1   | 小程序会员端     | 默认值，缺省或传空串按此处理                     |
> | `web`     | 2   | Web 端下单    | 仅预留，当前版本小程序不会传                     |
> | `agent`   | 3   | AI 会话推荐引流 | 必须同时传 `agentSessionId`，否则返回 `1003` |
> 
> 转换规则：只接受上表三个小写字符串（忽略首尾空格与大小写），其余取值一律返回 `1003`（msg「来源参数不合法」）；映射在 Controller 入参解析阶段完成，Service 与 Mapper 只认 `tinyint`。

返回示例（需支付）：

```json
{"code":0,"msg":"ok","data":{"bookingId":"1847362910283746801","orderNo":"B20261030193000001","status":0,"totalAmount":49.00,"discountAmount":20.00,"payAmount":29.00,"couponDiscount":20.00,"deductCredits":0,"needPay":true,"paymentOrderNo":"P20261030193000001","expireTime":"2026-10-30 19:45:00","remain":5,"scheduleId":"1847362910283746701"}}
```

返回示例（次卡全额抵扣、免支付）：

```json
{"code":0,"msg":"ok","data":{"bookingId":"1847362910283746802","orderNo":"B20261030193000002","status":1,"totalAmount":49.00,"discountAmount":0.00,"payAmount":0.00,"couponDiscount":0.00,"deductCredits":1,"needPay":false,"paymentOrderNo":null,"expireTime":null,"remain":4,"scheduleId":"1847362910283746701"}}
```

**失败分支**：

| 场景     | code | msg                   | 触发条件                                       |
| ------ | ---- | --------------------- | ------------------------------------------ |
| 已约满    | 1201 | 该场次已约满，可加入候补          | Lua 扣减时 stock=0 / `booked_count>=capacity` |
| 重复下单   | 1203 | 您已预约该场次，请勿重复下单        | 唯一索引命中或幂等键结果已存在                            |
| 未到开售时间 | 1206 | 该场次尚未开售               | `now < sale_time`                          |
| 场次不可约  | 1207 | 该场次已结束或已取消            | `status in (2,3,4)` 或已过 `end_time`         |
| 场次不存在  | 1209 | 场次不存在                 | `scheduleId` 查询为空                          |
| 系统繁忙   | 1208 | 系统繁忙，请重试              | Lua/DB 库存不一致、锁等待超时                         |
| 卡次数不足  | 1204 | 会员卡剩余次数不足             | 卡状态非 1 / `used_credits>=total_credits`     |
| 优惠券不可用 | 1401 | 优惠券不可用：已过期            | 券状态/门槛/适用性校验失败                             |
| 账号冻结   | 1205 | 账号因爽约被冻结至 2026-11-06  | `user.freeze_until > now`                  |
| 请求过频   | 1202 | 操作过于频繁，请稍后再试          | 60 秒内下单超过 10 次                             |
| 账号禁用   | 1004 | 账号已被禁用                | `user.status=0`                            |
| 缺少幂等键  | 1003 | 缺少幂等键 Idempotency-Key | 请求头未携带                                     |

**业务说明（事务与幂等）**：

1. 幂等：`Idempotency-Key` 必填，服务端 `SET NX` 占位 `idem:booking:{userId}:{key}`（10 分钟）；处理中重复请求返回 1208，已完成请求原样返回首次结果。普通约课改期后，继续支付以 3.5.2 查询返回的当前截止时间为准。
2. 库存：先 `EVAL` Lua 判断 `schedule:stock:{id}` 并扣减；DB 事务内执行 `UPDATE course_schedule SET booked_count=booked_count+1, version=version+1 WHERE id=? AND booked_count<capacity`，影响行数为 0 则事务回滚并向 Redis 归还库存（补偿）。
3. 本地事务边界：`booking` 插入 → `user_coupon` 置已用 → `membership_card` 扣次（乐观锁）→ `deduction_record` 流水 → `payment_order`（`pay_amount>0` 时）→ `booked_count+1`；全部成功才提交。
4. 状态与支付截止窗口：下单事务同步固化当前生效的 `cancel_rule` 列表至 `booking.cancel_rule_snapshot`（D5）。若 `payAmount>0` → `booking.status=0` 待支付，同一事务内计算并落库 **`booking.pay_expire_time = MIN(booking.create_time + 15min, 下单当时的 course_schedule.start_time)`**（开课时间落在 15 分钟窗口内时直接以开课时间为截止），响应 `expireTime` 原值返回该字段（前端倒计时以服务端返回值为准）；若 `payAmount=0`（次卡全额抵扣）→ 直接置 `status=1` 已确认，此时 `paymentOrderNo`、`expireTime` 为 `null`、`pay_expire_time` 为空。

5. 通知与积分：预约确认后通过 outbox 异步发送“预约成功”通知；积分在课程完成核销后 +10，不在下单时发放。
6. 风控：下单前经过设备/IP 滑动窗口（60 秒 10 次）；超阈值返回 1202 并写 `risk_log(level=2)`。

> **支付截止时间唯一口径（`booking.pay_expire_time` 落库）**：`expireTime` 为**下单时一次性固化的值**，不再按 `course_schedule.start_time` 实时重算。以下四处必须统一读取 `booking.pay_expire_time`，任何一处都不得自行用 `create_time + 15min` 或场次开课时间复算：
>
> | 位置 | 取值与行为 |
> | --- | --- |
> | 3.4.2 下单响应 | 事务内写入后原值返回；`payAmount=0` 时为 `null` |
> | 3.5.2 查询支付单 | 读取 `booking.pay_expire_time`；仅 `payment_order.status=0` **且** `bookingStatus=0` 时返回，其余为 `null` |
> | 3.5.1 模拟支付截止守卫 | 校验 `now <= booking.pay_expire_time`，逾时拒绝推进并返回 `1404` |
> | 超时关单任务 | 每分钟扫描 `booking.status=0 AND pay_expire_time < now()`，原子置 `booking.status=2`（系统取消）、`pay_expire_time` 保留、关支付单置 `status=2`、释放名额并按 3.6 规则触发候补；券与卡次按 3.4.5 取消口径原路退回 |
>
> 场次改期（4.5.3）**不回写**已有订单的 `pay_expire_time`，唯一例外是改期把开课时间提前到早于该订单原截止时间，此时按 4.5.3「改期对待支付订单的处理」收紧为新的 `start_time`（只收紧、不延长）。上线需先补齐已有普通约课待支付订单的 `pay_expire_time`。优先恢复可核验的原截止时间；无法恢复时按 `MIN(booking.create_time + 15min, 迁移时的 course_schedule.start_time)` 一次性回填。回填后按同一落库值处理查询、支付校验、改期和超时关单；已经过期的订单进入正常关单流程。验收须覆盖原字段为空且回填后已过期的订单，确认支付返回 `1404`、关单释放名额。

#### 3.4.3 我的预约列表

**地址**：`GET /booking/my`　**请求头**：`Authorization: Bearer {token}`　**说明**：分页查询当前用户预约，支持状态筛选与时间范围，用于“我的课程”页。

| 参数名       | 类型      | 必填  | 说明                                                     |
| --------- | ------- | --- | ------------------------------------------------------ |
| status    | integer | 否   | 预约状态：0 待支付 1 已确认 2 已取消 3 已完成 4 已爽约 5 退款中 6 已退款；多个用逗号分隔 |
| type      | string  | 否   | 时间筛选：upcoming（未开始）/ history（已结束），默认全部                  |
| startDate | string  | 否   | 开课日期起（含），`yyyy-MM-dd`                                  |
| endDate   | string  | 否   | 开课日期止（含），`yyyy-MM-dd`                                  |
| page      | integer | 否   | 页码，默认 1                                                |
| pageSize  | integer | 否   | 每页条数，默认 10，最大 100                                      |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"id":"1847362910283746801","orderNo":"B20261030193000001","scheduleId":"1847362910283746701","courseName":"燃脂搏击","courseType":2,"coachName":"Leo","venueName":"ClassFit 滨江旗舰店","startTime":"2026-10-31 19:30:00","endTime":"2026-10-31 20:30:00","status":1,"payAmount":29.00,"checkinCode":"CF8K2M9Q","canCancel":true,"canReview":false,"createTime":"2026-10-30 19:30:00"}]}}
```

**失败分支**：`1001`（未登录）；`1003`（日期格式错误）；`1500`。

> 分页与筛选：默认按 `start_time DESC, id DESC`；`type=upcoming` 仅返回 `start_time>=now()` 且状态 0/1 的记录；`canCancel` 由服务端按“状态 0/1 且未开课”计算，`canReview` 由“状态 3 且无评价”计算，前端不要自行推断。

#### 3.4.4 预约详情

**地址**：`GET /booking/{id}`　**请求头**：`Authorization: Bearer {token}`　**说明**：查询单笔预约详情，含场次快照、支付、卡券与退款信息，仅本人可查。

| 参数名 | 类型     | 必填  | 说明          |
| --- | ------ | --- | ----------- |
| id  | string | 是   | 预约 ID（路径参数） |

返回示例：

```json
{"code":0,"msg":"ok","data":{"id":"1847362910283746801","orderNo":"B20261030193000001","status":1,"schedule":{"id":"1847362910283746701","courseName":"燃脂搏击","courseType":2,"coachName":"Leo","coachAvatar":"https://oss.classfit.example.com/coach/leo.png","venueName":"ClassFit 滨江旗舰店","venueAddress":"江南大道 588 号 3 层","startTime":"2026-10-31 19:30:00","endTime":"2026-10-31 20:30:00"},"totalAmount":49.00,"discountAmount":20.00,"payAmount":29.00,"cardId":null,"deductCredits":0,"userCouponId":"1847362910283747001","couponName":"满99减20","payment":{"orderNo":"P20261030193000001","status":1,"channel":1,"payTime":"2026-10-30 19:31:00"},"checkinCode":"CF8K2M9Q","checkinTime":null,"checkinType":null,"checkinReason":"","checkinBy":null,"cancelTime":null,"cancelPenalty":0.00,"cancelRuleSnapshot":[{"hoursBefore":24,"feeRatio":0.00,"deductCredits":0},{"hoursBefore":12,"feeRatio":0.30,"deductCredits":0},{"hoursBefore":0,"feeRatio":0.50,"deductCredits":0}],"liabilityType":0,"refund":null,"remark":"","createTime":"2026-10-30 19:30:00","canCancel":true,"canReview":false}}
```

**失败分支**：`1002`（查询他人预约，msg「无权查看该预约」）；`1003`（预约不存在，msg「预约记录不存在」）；`1001`。

> 业务说明：`schedule` 展示排课与课程快照信息；`checkinCode` 在 `status=1` 时返回完整 8 位码，其他状态返回 `null`；完成核销后返回 `checkinType`（`1` 常规核销 / `2` 异常补核销）、`checkinReason`（补核销原因）与 `checkinBy`（核销教练 `userId` 字符串）；`cancelRuleSnapshot` 返回下单锁定的阶梯规则快照，`liabilityType` 返回责任类型（`0` 用户常规 / `1..3` 平台免责）；在常规核销截止后 `24h` 待补核销期且未核销时订单仍保持 `status=1`（前端可结合时间提示“已下课·待核销确认”），直至窗口届满方结算为 `4 已爽约`。

#### 3.4.5 取消预约

**地址**：`POST /booking/{id}/cancel`　**请求头**：`Authorization: Bearer {token}`，`X-Device-Id`　**说明**：取消待支付或已确认且未开始的预约，按 `cancel_rule` 阶梯扣费，退还卡次/券/积分并生成退款单，同时触发候补递补。

| 参数名            | 类型      | 必填  | 说明                                            |
| -------------- | ------- | --- | --------------------------------------------- |
| id             | string  | 是   | 预约 ID（路径参数）                                   |
| reason         | string  | 否   | 取消原因，≤100 字符                                  |
| confirmPenalty | boolean | 否   | 是否已确认扣费提示，默认 false；存在扣费且为 false 时返回 1003 二次确认 |

返回示例：

```json
{"code":0,"msg":"ok","data":{"bookingId":"1847362910283746801","status":5,"liabilityType":0,"cancelTime":"2026-10-30 21:05:00","cancelPenalty":14.70,"refundAmount":14.30,"refundCredits":0,"couponReturned":true,"pointsDeducted":0,"refundNo":"R20261030210500001","refundStatus":0,"ruleName":"开课前12至24小时取消（扣30%）","waitlistNotified":true}}
```

**失败分支**：

| 场景          | code | msg                 |
| ----------- | ---- | ------------------- |
| 已核销/已开始/已取消 | 1405 | 当前状态不可取消            |
| 未确认扣费       | 1003 | 取消将扣除 9.80 元，请确认后重试 |
| 预约不存在或非本人   | 1002 | 无权操作该预约             |
| 系统繁忙        | 1208 | 系统繁忙，请重试            |

> **阶梯扣费与次卡规则（D4/D5/D6）**：优先读取本单 `booking.cancel_rule_snapshot` 锁定快照（若为空回退当前启用表），匹配 `hoursBefore <= 距开课小时数` 中最大的一档。默认确认参数：**距开课 ≥24h `feeRatio=0.00`**；**12h≤距开课<24h `feeRatio=0.30`**；**未开课且<12h `feeRatio=0.50`**；开课后用户不可取消（返 `1405`）；平台责任免责（`liabilityType ∈ {1,2,3}`）一律 `0%`。现金违约金 `cancelPenalty = MIN(payAmount, ROUND(totalAmount * feeRatio, 2))`，`refundAmount = payAmount - cancelPenalty`。次卡订单在免费档（`0%`）或平台免责档返还原扣整次（`refundCredits=1`，写 `deduction_record.type=2`）；收费档（`feeRatio>0`）默认保留原扣 1 次、不额外扣次（`refundCredits=0`，仍兼容读取快照中的 `deductCredits` 配置）。
> **原路退回、终态与权限边界（D3/D7）**：优惠券仅当 `feeRatio == 0`（或免责）且券仍在有效期内方退回未使用（`couponReturned=true`），收费档取消券已消费不退；涉及现金应退额（`refundAmount > 0`）时生成 `refund_record(status=0)` 并将 `booking.status` 置为 **`5 退款中`**（模拟通道同步落账变体置 `6 已退款`），无现金退款时置 **`2 已取消`**。仅允许订单本人或同门店主管/店长代操作取消，普通前台无权代取消（返 `1002`）。释放名额后若 `now < schedule.startTime` 且候补非空，触发队首递补锁位 `expire_at = MIN(now + 10min, schedule.startTime)`，否则回补可售库存。

#### 3.4.6 预约核销二维码

**地址**：`GET /booking/{id}/qrcode`　**请求头**：`Authorization: Bearer {token}`　**说明**：获取到店核销二维码内容，教练扫码后调用 3.13.3 完成核销。

| 参数名 | 类型     | 必填  | 说明          |
| --- | ------ | --- | ----------- |
| id  | string | 是   | 预约 ID（路径参数） |

返回示例：

```json
{"code":0,"msg":"ok","data":{"bookingId":"1847362910283746801","checkinCode":"CF8K2M9Q","qrContent":"classfit://checkin?code=CF8K2M9Q&bookingId=1847362910283746801","expireTime":"2026-10-31 20:00:00","status":1,"courseName":"燃脂搏击","startTime":"2026-10-31 19:30:00"}}
```

**失败分支**：`1405`（预约已取消/已退款，msg「当前预约状态不可核销」）；`1002`（非本人预约）；`1003`（预约不存在）。

> 业务说明：`checkinCode` 为 8 位大写字母数字，全局唯一（`booking.checkin_code` 唯一索引），下单时生成并写入 Redis `checkin:code:{code} -> bookingId`；二维码内容仅编码 `checkinCode`，前端不要解析出金额等敏感信息。页面展示建议 60 秒自动刷新，接口本身可重复调用。

### 3.5 支付（2 个）

> **模拟支付边界**：平台不接真实微信支付资金流，`POST /payment/mock-pay` 直接完成支付单状态流转，用于课程演示与联调。真实微信支付仅预留 `channel=2`，当前版本调用返回 1501 并提示“支付通道未开通”。

#### 3.5.1 模拟支付

**地址**：`POST /payment/mock-pay`　**请求头**：`Authorization: Bearer {token}`，`X-Device-Id`，**`Idempotency-Key: {uuid}`（强制）**　**说明**：对购卡、约课补差、拼团三类支付单执行模拟支付，支付成功后联动业务状态。

| 参数名        | 类型      | 必填  | 说明                                         |
| ---------- | ------- | --- | ------------------------------------------ |
| orderNo    | string  | 是   | 支付单号，`P` + `yyyyMMddHHmmss` + 6 位序列，共 21 位 |
| channel    | integer | 否   | 支付渠道：1 模拟支付（默认）2 微信支付（预留，当前返回 1501）        |
| mockResult | string  | 否   | 模拟结果：success（默认）/ fail，用于联调失败分支            |

返回示例：

```json
{"code":0,"msg":"ok","data":{"orderNo":"P20261030193000001","status":1,"amount":29.00,"channel":1,"payTime":"2026-10-30 19:31:00","bizType":2,"bookingId":"1847362910283746801","bookingStatus":1,"cardId":null,"cardStatus":null,"pointsEarned":0}}
```

**失败分支**：

| 场景      | code | msg            |
| ------- | ---- | -------------- |
| 支付单不存在  | 1003 | 支付单不存在         |
| 支付单非待支付 | 1404 | 支付单状态异常，请刷新后重试 |
| 金额校验不一致 | 1404 | 支付金额与订单不一致     |
| 模拟失败    | 1404 | 模拟支付失败（联调用）    |
| 重复支付    | 1203 | 该支付单已支付，请勿重复操作 |

> **事务、截止守卫与关单竞态控制**：必须在同一数据库事务内先对业务单与 `payment_order` 加锁校验状态守卫——仅当 `payment_order.status = 0` 且服务端当前时间未超过截止窗口时允许推进为 `1 已支付`：
> - `biz_type=1`（购卡）：联动 `membership_card.status 0→1`；
> - `biz_type=2`（普通约课）：校验 `booking.status = 0`（即响应中 `bookingStatus=0`）且 `now <= booking.pay_expire_time`（下单时固化值，**不随场次改期变化**，仅可能在改期提前时被收紧），通过后在同一事务内原子推进 `payment_order.status 0→1` 与 `booking.status 0→1`；若已被超时关单置为 `2 已取消`、预约已取消或已逾 `pay_expire_time`，拒绝支付推进并返回 `1404`，保证同一订单绝不同时发生关单与支付成功；
> - `biz_type=3`（拼团先付后团 · D1/D2）：按 `L1(course_schedule) → L2(group_buy) → L5(payment_order)` 顺序加锁，校验 `group_buy.status = 0`、`member.status = 0` 且 `now <= member.pay_expire_time`（`MIN(joined_at + 15min, group.expire_time, schedule.start_time)`）；支付确认后统计本团已付齐成员数（`pay_amount=0` 或关联 `payment_order.status=1`），**当已付齐人数达到 `min_members` 时在同一事务内触发成团**：`group_buy.status 0→1`，批量为全体成员创建 `booking(status=1)`、回填 `member.booking_id` 并同步 `booked_count += min_members`。

#### 3.5.2 查询支付单

**地址**：`GET /payment/{orderNo}`　**请求头**：`Authorization: Bearer {token}`　**说明**：按支付单号查询支付状态与业务联动结果，用于支付回调后轮询确认。

| 参数名     | 类型     | 必填  | 说明         |
| ------- | ------ | --- | ---------- |
| orderNo | string | 是   | 支付单号（路径参数） |

**成功返回字段**：

| 字段名           | 类型             | 说明                                                                 |
| ------------- | -------------- | ------------------------------------------------------------------ |
| orderNo       | string         | 支付单号                                                               |
| bizType       | integer        | 业务类型：1 购卡 2 约课补差 3 拼团                                                |
| bizId         | string         | 业务对象 ID（`bizType=2` 时为 `bookingId`）                                 |
| amount        | number         | 应付金额（元，两位小数）                                                       |
| channel       | integer        | 支付渠道：1 模拟支付 2 微信支付（预留）                                             |
| status        | integer        | 支付状态：0 待支付 1 已支付 2 已关闭 3 已退款                                       |
| payTime       | string / null  | 支付成功时间 `yyyy-MM-dd HH:mm:ss`，未支付为 `null`                           |
| createTime    | string         | 支付单创建时间 `yyyy-MM-dd HH:mm:ss`                                      |
| bookingStatus | integer / null | 业务联动后的预约状态（`bizType=2` 时返回，其余为 `null`）                             |
| cardStatus    | integer / null | 业务联动后的会员卡状态（`bizType=1` 时返回，其余为 `null`）                            |
| refundAmount  | number         | 已退款金额（元）                                                           |
| refundStatus  | integer / null | 最近一笔退款单状态：0 处理中 1 成功 2 失败；无退款记录为 `null`                             |
| expireTime    | string / null  | **普通约课待支付截止时间**（北京时间 `yyyy-MM-dd HH:mm:ss`）：仅 `bizType=2` 且支付单 `status=0`、预约 `bookingStatus=0` **同时成立**时返回；取 `booking.pay_expire_time`（下单事务内固化值），首次取值与下单响应一致，改期提前时可按 4.5.3 收紧，查询本身不会修改此值；支付单或预约任一不为 `status=0`/`bookingStatus=0`（已支付、已关闭、已取消等）返回 `null` |

**返回示例（普通约课·待支付，含 expireTime）**：

```json
{"code":0,"msg":"ok","data":{"orderNo":"P20261030193000001","bizType":2,"bizId":"1847362910283746801","amount":29.00,"channel":1,"status":0,"payTime":null,"createTime":"2026-10-30 19:30:00","bookingStatus":0,"cardStatus":null,"refundAmount":0.00,"refundStatus":null,"expireTime":"2026-10-30 19:45:00"}}
```

**返回示例（普通约课·场次改期后，截止时间仍为下单时固化值）**：

```json
{"code":0,"msg":"ok","data":{"orderNo":"P20261030193000001","bizType":2,"bizId":"1847362910283746801","amount":29.00,"channel":1,"status":0,"payTime":null,"createTime":"2026-10-30 19:30:00","bookingStatus":0,"cardStatus":null,"refundAmount":0.00,"refundStatus":null,"expireTime":"2026-10-30 19:45:00"}}
```

> 该订单对应场次已由 `2026-10-31 19:30:00` 改期至 `2026-11-01 19:30:00`，`expireTime` 仍为下单时固化的 `2026-10-30 19:45:00`，未被延长。

**返回示例（普通约课·已关闭，expireTime 为 null）**：

```json
{"code":0,"msg":"ok","data":{"orderNo":"P20261030193000002","bizType":2,"bizId":"1847362910283746802","amount":49.00,"channel":1,"status":2,"payTime":null,"createTime":"2026-10-30 19:30:00","bookingStatus":2,"cardStatus":null,"refundAmount":0.00,"refundStatus":null,"expireTime":null}}
```

**失败分支**：`1002`（查询他人支付单，msg「无权查看该支付单」）；`1003`（支付单不存在）；`1001`。

> 业务说明：仅支付单所属用户可查；`status` 取值 0 待支付 1 已支付 2 已关闭 3 已退款；`bookingStatus`/`cardStatus` 为业务联动后的最新状态，方便前端一次刷新；`refundStatus` 取该支付单最近一笔退款单状态，无记录返回 `null`。接口只读、幂等。
>
> `expireTime` 计算口径：直接读取 `booking.pay_expire_time`——下单事务内按 `MIN(booking.create_time + 15 分钟, 下单当时的 course_schedule.start_time)` 计算并落库的**固化值**，首次取值与 3.4.2 下单响应一致；查询始终返回当前落库值，包括按 4.5.3 收紧后的值。返回条件为 `payment_order.status=0` **且** `booking.status=0` 同时满足，任一不满足（已支付、已关闭、已取消等）返回 `null`。历史待支付订单按 3.4.2 的上线规则回填。

### 3.6 候补（5 个）

> 场次满员时可加入候补。队列使用 Redis ZSet `waitlist:queue:{scheduleId}`（score=入队毫秒时间戳）；当开课前（`now < schedule.start_time`）有名额释放时，取队首置 `status=1 已递补` 并设置锁位截止 **`expire_at = MIN(notified_at + 10min, schedule.start_time)`** 发送通知（已到开课时间不再新发递补锁位）；用户在窗口内确认则生成正式预约，超时未确认置 `3 已过期` 并顺延或回补库存。

#### 3.6.1 加入候补

**地址**：`POST /waitlist`　**请求头**：`Authorization: Bearer {token}`，`X-Device-Id`　**说明**：场次已约满时加入候补队列，返回当前排位。

| 参数名          | 类型     | 必填  | 说明               |
| ------------ | ------ | --- | ---------------- |
| scheduleId   | string | 是   | 场次 ID            |
| cardId       | string | 否   | 预留：递补确认时默认使用的会员卡 |
| userCouponId | string | 否   | 预留：递补确认时默认使用的用户券 |

返回示例：

```json
{"code":0,"msg":"ok","data":{"waitlistId":"1847362910283747201","scheduleId":"1847362910283746701","position":3,"waitlistCount":3,"status":0,"expireAt":null,"createTime":"2026-10-30 19:35:00"}}
```

**失败分支**：

| 场景        | code | msg            |
| --------- | ---- | -------------- |
| 已在候补队列    | 1301 | 您已在该场次候补队列中    |
| 场次未满员     | 1207 | 当前场次仍有余量，请直接预约 |
| 场次已结束/已取消 | 1207 | 该场次已结束或已取消     |
| 场次不存在     | 1209 | 场次不存在          |
| 账号冻结      | 1205 | 账号因爽约被冻结       |

> **幂等与并发**：以 `uk_user_schedule(user_id,schedule_id,active_flag)` 生成列唯一索引兜底防重复（`active_flag` 在 `deleted=0 AND status IN (0,1) AND converted_booking_id IS NULL` 时均为 `1`，排队中与 10 分钟锁位期内均严禁重复入队；退出/过期/已转正后释放唯一性），重复加入返回 1301；入队为 `ZADD` 原子操作，`position` 通过 `ZRANK+1` 实时计算。加入候补不锁库存、不扣资产，仅在递补确认时才生成预约与扣减。用户取消/爽约释放库存后由定时任务或取消逻辑触发递补。

#### 3.6.2 我的候补列表

**地址**：`GET /waitlist/my`　**请求头**：`Authorization: Bearer {token}`　**说明**：分页查询当前用户的候补记录，用于“我的候补”页。

| 参数名      | 类型      | 必填  | 说明                              |
| -------- | ------- | --- | ------------------------------- |
| status   | integer | 否   | 0 候补中 1 已递补 2 已取消 3 已过期；多个用逗号分隔 |
| page     | integer | 否   | 页码，默认 1                         |
| pageSize | integer | 否   | 每页条数，默认 10，最大 100               |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"id":"1847362910283747201","scheduleId":"1847362910283746701","courseName":"燃脂搏击","coachName":"Leo","venueName":"ClassFit 滨江旗舰店","startTime":"2026-10-31 19:30:00","status":0,"position":3,"waitlistCount":3,"expireAt":null,"createTime":"2026-10-30 19:35:00"}]}}
```

**失败分支**：`1001`（未登录）；`1500`。

> 分页与筛选：默认按 `create_time DESC`；`position` 仅在 `status=0` 时有意义，已取消/已过期返回 `null`；已递补记录返回 `convertedBookingId` 与 `expireAt`。

#### 3.6.3 查询候补排位

**地址**：`GET /waitlist/position/{scheduleId}`　**请求头**：`Authorization: Bearer {token}`　**说明**：查询当前用户在某场次的候补排位与整体队列长度，供候补页轮询。

| 参数名        | 类型     | 必填  | 说明          |
| ---------- | ------ | --- | ----------- |
| scheduleId | string | 是   | 场次 ID（路径参数） |

返回示例：

```json
{"code":0,"msg":"ok","data":{"scheduleId":"1847362910283746701","waitlistId":"1847362910283747201","position":3,"waitlistCount":5,"status":0,"expireAt":null,"remain":0,"serverTime":"2026-10-30 19:36:00","updatedAt":"2026-10-30 19:36:00"}}
```

**失败分支**：`1302`（未加入候补，msg「您尚未加入该场次候补」）；`1209`（场次不存在）；`1001`。

> 业务说明：`position` 为实时排位（前面已递补/取消的人会实时前移）；`waitlistCount` 为有效队列总人数；当递补成功时 `status=1` 且返回 `expireAt`，前端应弹确认框并跳 3.6.4。

#### 3.6.4 候补递补确认

**地址**：`POST /waitlist/{id}/confirm`　**请求头**：`Authorization: Bearer {token}`，`X-Device-Id`，**`Idempotency-Key: {uuid}`（强制）**　**说明**：收到递补通知后，在 10 分钟窗口内确认，系统按当前价格与资产生成正式预约。

| 参数名          | 类型     | 必填  | 说明               |
| ------------ | ------ | --- | ---------------- |
| id           | string | 是   | 候补记录 ID（路径参数）    |
| cardId       | string | 否   | 本次使用的会员卡；不传按在线支付 |
| userCouponId | string | 否   | 本次使用的用户券         |

返回示例：

```json
{"code":0,"msg":"ok","data":{"waitlistId":"1847362910283747201","waitlistStatus":1,"bookingId":"1847362910283746803","orderNo":"B20261030194000003","bookingStatus":1,"payAmount":0.00,"needPay":false,"paymentOrderNo":null,"remain":0,"expireAt":"2026-10-30 19:50:00","convertedAt":"2026-10-30 19:40:00"}}
```

**失败分支**：

| 场景          | code | msg           |
| ----------- | ---- | ------------- |
| 确认已超时       | 1303 | 递补确认已超时，名额已顺延 |
| 候补记录不存在/已失效 | 1302 | 候补记录不存在或已失效   |
| 库存已被他人抢占    | 1201 | 手慢了，名额已被抢走    |
| 重复确认        | 1203 | 该候补已确认，请勿重复操作 |

> **并发与幂等**：确认时以 Redisson 锁 `schedule:lock:{scheduleId}` 串行化递补，先校验 `waitlist.status=1` 且 `now<=expire_at`，再执行与 3.4.2 相同的下单事务；成功后 `waitlist.status=1`、回填 `converted_booking_id`。超时由定时任务每分钟扫描 `status=1 AND expire_at<now`，置 3 并顺延下一位；用户主动确认晚于 `expire_at` 返回 1303，**不补偿**。`Idempotency-Key` 必填，重复确认返回首次结果或 1203。

##### 3.6.5 取消候补

**地址**：`DELETE /waitlist/{id}`　**请求头**：`Authorization: Bearer {token}`　**说明**：主动退出排队中（`status=0`）或已递补通知但尚未确认转正（`status=1` 且 `convertedBookingId=null`）的候补记录。

| 参数名 | 类型     | 必填  | 说明            |
| --- | ------ | --- | ------------- |
| id  | string | 是   | 候补记录 ID（路径参数） |

返回示例：`{"code":0,"msg":"ok","data":{"waitlistId":"1847362910283747201","status":2,"cancelTime":"2026-10-30 19:37:00","nextWaitlistNotified":false}}`

**失败分支**：`1302`（候补不存在、已取消或已过期）；`1002`（非本人候补）；`1405`（已确认转正生成正式预约，msg「已生成正式预约，请前往我的预约取消」）。

> 业务说明：允许（1）`status=0` 排队中退出：移除 ZSet、`waitlist_count - 1`、置 `status=2`；（2）`status=1 AND converted_booking_id IS NULL` 锁位期内主动放弃：置 `status=2` 并立即释放该锁位名额——若 `now < schedule.start_time` 且队列仍有下一位则顺延通知，否则回补场次可售库存。若 `converted_booking_id` 非空，返回 `1405` 引导走预约取消。

### 3.7 卡券（4 个）

> 会员卡类型：1 次卡（按次扣减，`total_credits` 固定）、2 月卡、3 年卡（有效期内不限次）。购卡走模拟支付：创建卡（`status=0` 未生效）+ 支付单，支付成功后卡置 1 可用。

#### 3.7.1 我的会员卡列表

**地址**：`GET /card/list`　**请求头**：`Authorization: Bearer {token}`　**说明**：分页查询当前用户的会员卡及剩余权益。

| 参数名      | 类型      | 必填  | 说明                                  |
| -------- | ------- | --- | ----------------------------------- |
| status   | integer | 否   | 0 未生效 1 可用 2 已用完 3 已过期 4 已退款；多个逗号分隔 |
| page     | integer | 否   | 页码，默认 1                             |
| pageSize | integer | 否   | 每页条数，默认 10，最大 100                   |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"id":"1847362910283747101","name":"10 次搏击卡","type":1,"totalCredits":10,"usedCredits":3,"remainCredits":7,"price":399.00,"validFrom":"2026-09-01 00:00:00","validUntil":"2027-03-01 00:00:00","status":1,"version":2,"createTime":"2026-09-01 10:00:00"}]}}
```

**失败分支**：`1001`（未登录）；`1500`。

> 分页与筛选：默认按 `create_time DESC`；`remainCredits = totalCredits - usedCredits`；月卡/年卡 `totalCredits=0` 表示不限次，此时 `remainCredits` 返回 `null`；已过期卡由定时任务每日 00:05 批量置 3。

#### 3.7.2 会员卡详情

**地址**：`GET /card/{id}`　**请求头**：`Authorization: Bearer {token}`　**说明**：查询会员卡详情与最近扣次记录，仅本人可查。

| 参数名 | 类型     | 必填  | 说明           |
| --- | ------ | --- | ------------ |
| id  | string | 是   | 会员卡 ID（路径参数） |

返回示例：

```json
{"code":0,"msg":"ok","data":{"id":"1847362910283747101","name":"10 次搏击卡","type":1,"totalCredits":10,"usedCredits":3,"remainCredits":7,"price":399.00,"validFrom":"2026-09-01 00:00:00","validUntil":"2027-03-01 00:00:00","status":1,"version":2,"createTime":"2026-09-01 10:00:00","recentDeductions":[{"id":"1847362910283748101","type":1,"credits":-1,"bookingId":"1847362910283746802","remark":"预约燃脂搏击扣次","createTime":"2026-10-20 18:00:00"}]}}
```

**失败分支**：`1002`（非本人卡，msg「无权查看该会员卡」）；`1003`（卡不存在）；`1001`。

> 业务说明：`recentDeductions` 最多 5 条，按 `create_time DESC`；卡状态为 4 已退款时仍可查看历史，但不可用于预约。
>
> `3.7.1` 与 `3.7.2` 均增加 `paymentOrderNo`（string|null）及 `payExpireTime`（datetime|null）。仅当前登录会员的未生效卡存在尚未支付、未过期的购卡支付单（bizType=1、status=0）时返回原支付单号与服务端计算的 15 分钟截止时间，其他情况均返回 null。用于跨设备续付，不允许重新生成订单或延长截止。

#### 3.7.3 购买会员卡

**地址**：`POST /card/purchase`　**请求头**：`Authorization: Bearer {token}`，`X-Device-Id`，**`Idempotency-Key: {uuid}`（强制）**　**说明**：购买会员卡并生成模拟支付单；支付成功后卡生效。

| 参数名     | 类型      | 必填  | 说明                                    |
| ------- | ------- | --- | ------------------------------------- |
| type    | integer | 是   | 卡类型：1 次卡 2 月卡 3 年卡                    |
| credits | integer | 否   | 次卡次数，仅 `type=1` 时生效，可选 10/20/50，默认 10 |
| name    | string  | 否   | 自定义卡名，≤50 字符；缺省由服务端生成                 |
| channel | integer | 否   | 支付渠道：1 模拟支付（默认）                       |

返回示例：

```json
{"code":0,"msg":"ok","data":{"cardId":"1847362910283747101","cardNo":"C20261030200000000001","cardStatus":0,"type":1,"name":"10 次搏击卡","totalCredits":10,"price":399.00,"paymentOrderNo":"P20261030200000002","amount":399.00,"needPay":true,"payExpireTime":"2026-10-30 20:15:00"}}
```

**失败分支**：

| 场景     | code | msg              |
| ------ | ---- | ---------------- |
| 卡类型非法  | 1003 | 会员卡类型不合法         |
| 次卡次数非法 | 1003 | 次卡次数仅支持 10/20/50 |
| 未绑定手机号 | 1003 | 请先绑定手机号再购买会员卡    |
| 重复提交   | 1203 | 订单已创建，请勿重复提交     |

> **事务与幂等**：本地事务内插入 `membership_card`（`card_no` 按 `C` + `yyyyMMddHHmmss` + 6 位序列生成，`status=0`、`used_credits=0`、`version=0`）与 `payment_order`（`biz_type=1`）；支付成功后卡置 1、`valid_from=now`、`valid_until` 按类型计算（次卡不限时，`valid_until` 为空；月卡 +1 个月、年卡 +1 年）。金额由服务端价格表计算，前端不得传金额。`Idempotency-Key` 必填，重复请求返回同一 `cardId` 与支付单。

#### 3.7.4 扣次流水

**地址**：`GET /card/deductions`　**请求头**：`Authorization: Bearer {token}`　**说明**：分页查询当前用户的卡次与金额变动流水，可按卡与类型筛选。

| 参数名       | 类型      | 必填  | 说明                                       |
| --------- | ------- | --- | ---------------------------------------- |
| cardId    | string  | 否   | 会员卡 ID，不传返回全部卡流水                         |
| type      | integer | 否   | 1 扣次 2 退次 3 扣费 4 退款 5 冻结惩罚 6 购卡入账；多个逗号分隔 |
| startDate | string  | 否   | 起始日期，`yyyy-MM-dd`                        |
| endDate   | string  | 否   | 截止日期，`yyyy-MM-dd`                        |
| page      | integer | 否   | 页码，默认 1                                  |
| pageSize  | integer | 否   | 每页条数，默认 10，最大 100                        |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"id":"1847362910283748101","cardId":"1847362910283747101","bookingId":"1847362910283746802","type":1,"credits":-1,"amount":0.00,"balanceCredits":7,"remark":"预约燃脂搏击扣次","createTime":"2026-10-20 18:00:00"}]}}
```

**失败分支**：`1002`（cardId 非本人）；`1001`；`1003`（日期格式错误）。

> 分页与筛选：默认按 `create_time DESC`；`credits` 正数表示增加、负数表示扣减；`balanceCredits` 为变动后剩余次数；金额类流水（扣费/退款）`amount` 非 0、`credits` 为 0。

### 3.8 评价（3 个）

> **一单一评**：仅 `booking.status=3`（已完成）的预约可评价，`booking_id` 唯一索引防重复。评分 1~5 星，支持标签；提交后 `status=0` 待审核，审核通过（1）才对外展示；敏感词/刷评自动置 2 已隐藏。评分聚合由 MQ 异步更新 `course.avg_rating`、`coach.rating`。

#### 3.8.1 提交评价

**地址**：`POST /review`　**请求头**：`Authorization: Bearer {token}`　**说明**：对已完成的预约提交课后评价，一单一评。

| 参数名       | 类型              | 必填  | 说明                                |
| --------- | --------------- | --- | --------------------------------- |
| bookingId | string          | 是   | 预约 ID，须为本人且状态为 3 已完成              |
| rating    | integer         | 是   | 评分，1~5 星                          |
| content   | string          | 否   | 评价内容，≤500 字符；rating≤2 时建议填写       |
| tags      | array\<string\> | 否   | 标签数组，最多 5 个，每个 ≤10 字符，如“氛围好”“强度大” |
| anonymous | boolean         | 否   | 是否匿名，默认 false；匿名时列表不返回昵称与头像       |

返回示例：

```json
{"code":0,"msg":"ok","data":{"reviewId":"1847362910283747301","bookingId":"1847362910283746801","rating":5,"status":0,"pointsEarned":0,"createTime":"2026-10-31 21:10:00"}}
```

**失败分支**：

| 场景    | code | msg           |
| ----- | ---- | ------------- |
| 预约未完成 | 1003 | 仅已完成的预约可评价    |
| 重复评价  | 1203 | 该预约已评价，请勿重复提交 |
| 非本人预约 | 1002 | 无权评价该预约       |
| 评分越界  | 1003 | 评分需在 1~5 之间   |

> **幂等与异步**：`uk_booking(booking_id)` 唯一索引保证一单一评（不做软删除兼容，隐藏只改 `status`），重复提交返回 1203；提交成功后 MQ 异步重算课程/教练评分（评价本身不发放积分，积分只在核销完成 `+10` 与签到 `+5` 发放，见 3.10）。审核通过前评价仅本人可见；内容命中敏感词直接 `status=2`。

#### 3.8.2 课程/教练评价列表

**地址**：`GET /review/list`　**请求头**：无（公开，携带 token 时返回 `isMine`）　**说明**：分页查询某课程或教练的已发布评价，用于课程详情与教练主页。

| 参数名      | 类型      | 必填  | 说明                             |
| -------- | ------- | --- | ------------------------------ |
| courseId | string  | 否   | 课程 ID；与 coachId 至少传一个          |
| coachId  | string  | 否   | 教练 ID                          |
| rating   | integer | 否   | 按星级筛选 1~5                      |
| hasImage | boolean | 否   | 是否只看有图评价                       |
| sortBy   | string  | 否   | latest（默认，按时间倒序）/ rating（高分优先） |
| page     | integer | 否   | 页码，默认 1                        |
| pageSize | integer | 否   | 每页条数，默认 10，最大 100              |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"id":"1847362910283747301","nickname":"练**","avatarUrl":"https://oss.classfit.example.com/avatar/1.png","rating":5,"content":"教练很专业，节奏紧凑","tags":["氛围好","强度大"],"anonymous":false,"courseName":"燃脂搏击","coachName":"Leo","createTime":"2026-10-28 21:10:00","isMine":false}]}}
```

**失败分支**：`1003`（courseId 与 coachId 均未传，msg「请指定课程或教练」）；`1500`。

> 分页与筛选：仅返回 `status=1` 已发布评价，按 `create_time DESC`；匿名评价的 `nickname` 统一脱敏为“练**”、`avatar` 返回默认头像；`isMine` 需登录且评价人为当前用户。

#### 3.8.3 我的评价

**地址**：`GET /review/my`　**请求头**：`Authorization: Bearer {token}`　**说明**：分页查询当前用户发表过的评价及审核状态。

| 参数名      | 类型      | 必填  | 说明                |
| -------- | ------- | --- | ----------------- |
| status   | integer | 否   | 0 待审核 1 已发布 2 已隐藏 |
| page     | integer | 否   | 页码，默认 1           |
| pageSize | integer | 否   | 每页条数，默认 10，最大 100 |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"id":"1847362910283747301","bookingId":"1847362910283746801","courseName":"燃脂搏击","coachName":"Leo","rating":5,"content":"教练很专业，节奏紧凑","tags":["氛围好"],"status":0,"createTime":"2026-10-31 21:10:00"}]}}
```

**失败分支**：`1001`（未登录）；`1500`。

> 分页与筛选：默认按 `create_time DESC`；状态为 2 已隐藏时返回 `hiddenReason`（如“含敏感词”）；评价提交后 30 天内不可修改删除。

### 3.9 优惠券（4 个）

> 券类型：1 满减、2 折扣、3 次卡立减。领取库存以 Redis `coupon:stock:{couponId}` 为准，Lua 原子扣减防超发，`per_user_limit` 控制每人限领。下单时校验门槛/有效期/适用场次，不满足返回 1401；核销后 `user_coupon.status=1`，取消预约时未过期原路退回。

#### 3.9.1 可领取优惠券列表

**地址**：`GET /coupon/list`　**请求头**：`Authorization: Bearer {token}`　**说明**：分页查询发放中的券模板，返回剩余库存与当前用户已领数量。

| 参数名      | 类型      | 必填  | 说明                   |
| -------- | ------- | --- | -------------------- |
| type     | integer | 否   | 券类型：1 满减 2 折扣 3 次卡立减 |
| page     | integer | 否   | 页码，默认 1              |
| pageSize | integer | 否   | 每页条数，默认 10，最大 100    |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"id":"1847362910283746901","name":"满 99 减 20","type":1,"thresholdAmount":99.00,"discountAmount":20.00,"discountRatio":null,"validDays":7,"perUserLimit":2,"remainStock":88,"receivedCount":1,"canReceive":true,"endTime":"2026-11-30 23:59:59"}]}}
```

**失败分支**：`1001`（未登录）；`1500`。

> 分页与筛选：仅返回 `status=1` 发放中且未到领取截止时间的券；`remainStock` 取 Redis 库存（未初始化时取 `total_num-issued_num`，`total_num=0` 为不限量）；`canReceive = remainStock>0 && receivedCount<perUserLimit`；默认按 `create_time DESC`。

#### 3.9.2 领取优惠券

**地址**：`POST /coupon/receive`　**请求头**：`Authorization: Bearer {token}`，`X-Device-Id`，**`Idempotency-Key: {uuid}`（强制）**　**说明**：领取一张优惠券到账户，Lua 原子扣减库存并校验限领。

| 参数名      | 类型     | 必填  | 说明                  |
| -------- | ------ | --- | ------------------- |
| couponId | string | 是   | 券模板 ID（`coupon.id`） |

返回示例：

```json
{"code":0,"msg":"ok","data":{"userCouponId":"1847362910283747001","couponId":"1847362910283746901","name":"满 99 减 20","type":1,"thresholdAmount":99.00,"discountAmount":20.00,"validDays":7,"expiredAt":"2026-11-06 19:40:00","receivedAt":"2026-10-30 19:40:00","remainStock":87}}
```

**失败分支**：

| 场景                 | code | msg           |
| ------------------ | ---- | ------------- |
| 已领完                | 1401 | 该券已领完         |
| 超过每人限领             | 1401 | 每人限领 2 张，您已领满 |
| 活动已结束              | 1401 | 该券已停止发放       |
| 并发重复提交（同一 key 处理中） | 1208 | 系统繁忙，请重试      |
| 请求过频               | 1202 | 操作过于频繁，请稍后再试  |

> **事务与幂等**：先 `EVAL` Lua 原子执行“库存>0 → 库存-1”，成功后在同一事务内 `SELECT COUNT(*)` 校验 `per_user_limit`、插入 `user_coupon`（`status=0`，`expired_at=received_at+valid_days`，`valid_days=0` 时取 `coupon.end_time`）并条件更新 `coupon.issued_num`（`WHERE total_num=0 OR issued_num<total_num`，影响行数 0 则回滚并归还 Redis 库存）。`Idempotency-Key` 必填；`user_coupon` 无唯一索引，防重靠事务内计数 + `coupon:lock:{userId}:{couponId}`，超过限领返回 1401。领券 60 秒超过 20 次触发 1202。

#### 3.9.3 我的优惠券

**地址**：`GET /coupon/my`　**请求头**：`Authorization: Bearer {token}`　**说明**：分页查询当前用户已领取的券，支持状态筛选，用于“我的优惠券”页。

| 参数名      | 类型      | 必填  | 说明                       |
| -------- | ------- | --- | ------------------------ |
| status   | integer | 否   | 0 未使用 1 已使用 2 已过期；默认返回全部 |
| type     | integer | 否   | 券类型 1/2/3                |
| page     | integer | 否   | 页码，默认 1                  |
| pageSize | integer | 否   | 每页条数，默认 10，最大 100        |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"id":"1847362910283747001","couponId":"1847362910283746901","name":"满 99 减 20","type":1,"thresholdAmount":99.00,"discountAmount":20.00,"status":0,"validFrom":"2026-10-30 19:40:00","expiredAt":"2026-11-06 19:40:00","usedBookingId":null,"receivedAt":"2026-10-30 19:40:00"}]}}
```

**失败分支**：`1001`（未登录）；`1500`。

> 分页与筛选：默认按 `status ASC, expired_at ASC`（未使用优先、临期靠前）；`status=2` 的券仍展示但置灰；过期由定时任务每分钟扫描置 2，查询时也会二次判断 `expired_at<now()`。

#### 3.9.4 场次可用优惠券

**地址**：`GET /coupon/usable`　**请求头**：`Authorization: Bearer {token}`　**说明**：查询某场次下当前用户可用的券并预计算优惠金额，供下单页与 AI 工具 `check_my_coupons` 使用。

| 参数名        | 类型     | 必填  | 说明                   |
| ---------- | ------ | --- | -------------------- |
| scheduleId | string | 是   | 场次 ID，用于校验适用性与计算门槛   |
| cardId     | string | 否   | 若使用会员卡，次卡立减券按卡订单金额计算 |
| amount     | number | 否   | 待支付金额；不传则按场次价格计算     |

返回示例：

```json
{"code":0,"msg":"ok","data":{"scheduleId":"1847362910283746701","totalAmount":49.00,"usable":[{"userCouponId":"1847362910283747001","name":"满 99 减 20","type":1,"discountAmount":20.00,"payAmount":29.00}],"unusable":[{"userCouponId":"1847362910283747002","name":"9 折券","type":2,"reason":"未达门槛 99 元","code":1401}]}}
```

**失败分支**：`1209`（场次不存在）；`1001`（未登录）；`1500`。

> 业务说明：`usable` 按优惠金额降序，最多返回 10 张；`unusable` 返回 `reason` 与对应错误码 1401，前端展示置灰原因。计算完全在服务端完成，前端只展示结果；下单时仍会重新校验，避免价格变动导致不一致。

### 3.10 积分（5 个）

> 积分规则：每日签到 +5（当日唯一）、课程完成核销 +10、兑换扣减（原子 `WHERE points>=cost`）。所有变动写 `points_record` 并记录变动后余额 `balance`。签到与约课积分由 MQ 异步发放，**不阻塞主链路**；评价不发放积分。

#### 3.10.1 积分余额

**地址**：`GET /points/balance`　**请求头**：`Authorization: Bearer {token}`　**说明**：查询当前积分余额、今日签到状态与累计获得。

无请求参数。

返回示例：

```json
{"code":0,"msg":"ok","data":{"points":320,"todaySigned":false,"continuousDays":6,"totalEarned":580,"totalSpent":260,"expiringPoints":0,"serverTime":"2026-10-30 19:45:00"}}
```

**失败分支**：`1001`（未登录）；`1500`。

> 业务说明：`points` 与 `user.points` 实时一致（Redis 缓存 60 秒）；`continuousDays` 为连续签到天数（断签重置为 1）；`expiringPoints` 为 30 天内将过期的积分（当前版本积分不过期，固定 0）。

#### 3.10.2 积分流水

**地址**：`GET /points/records`　**请求头**：`Authorization: Bearer {token}`　**说明**：分页查询积分变动流水，展示每笔变动类型与变动后余额。

| 参数名       | 类型      | 必填  | 说明                                         |
| --------- | ------- | --- | ------------------------------------------ |
| type      | integer | 否   | 1 约课获得 2 签到获得 3 兑换消耗 4 过期扣减 5 管理员调整 6 退款回退 |
| startDate | string  | 否   | 起始日期，`yyyy-MM-dd`                          |
| endDate   | string  | 否   | 截止日期，`yyyy-MM-dd`                          |
| page      | integer | 否   | 页码，默认 1                                    |
| pageSize  | integer | 否   | 每页条数，默认 10，最大 100                          |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"id":"1847362910283748201","type":2,"changePoints":5,"balance":320,"remark":"每日签到","createTime":"2026-10-30 08:00:00"}]}}
```

**失败分支**：`1001`（未登录）；`1003`（type 越界）；`1500`。

> 分页与筛选：默认按 `create_time DESC, id DESC`；`changePoints` 正数为获得、负数为消耗；`balance` 为该笔变动后的余额，前端可直接用于展示。

#### 3.10.3 每日签到

**地址**：`POST /points/sign-in`　**请求头**：`Authorization: Bearer {token}`　**说明**：每日签到获得 5 积分，当日重复签到返回已签到状态。

无请求参数。

返回示例：

```json
{"code":0,"msg":"ok","data":{"signed":true,"points":325,"changePoints":5,"continuousDays":7,"reward":5,"signDate":"2026-10-30"}}
```

**失败分支**：

| 场景    | code | msg      |
| ----- | ---- | -------- |
| 今日已签到 | 1203 | 今日已签到    |
| 账号冻结  | 1205 | 账号因爽约被冻结 |
| 系统繁忙  | 1208 | 系统繁忙，请重试 |

> **幂等与并发**：以 `uk_user_sign_date(user_id,sign_date)` 唯一索引保证“一人一天一次”（非签到流水 `sign_date` 为 `NULL`，不受约束），重复签到返回 1203（不视为错误，前端展示已签到文案）；积分更新使用 `UPDATE user SET points=points+5 WHERE id=? AND points+5>=0` 原子自增，流水在事务内写入。签到成功后可额外触发连续签到奖励（当前版本演示固定 +5）。

#### 3.10.4 积分商品列表

**地址**：`GET /points/goods`　**请求头**：`Authorization: Bearer {token}`　**说明**：分页查询上架的积分兑换商品，返回所需积分与库存。

| 参数名      | 类型      | 必填  | 说明                |
| -------- | ------- | --- | ----------------- |
| page     | integer | 否   | 页码，默认 1           |
| pageSize | integer | 否   | 每页条数，默认 10，最大 100 |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"id":"1847362910283747701","name":"满 99 减 20 券","costPoints":200,"couponId":"1847362910283746901","couponName":"满 99 减 20","stock":50,"status":1,"canExchange":true}]}}
```

**失败分支**：`1001`（未登录）；`1500`。

> 分页与筛选：仅返回 `status=1` 上架商品，按 `cost_points ASC`；`canExchange = stock>0` 且用户积分足够（积分不足时 `false`，前端展示差额）。

#### 3.10.5 积分兑换

**地址**：`POST /points/exchange`　**请求头**：`Authorization: Bearer {token}`，`X-Device-Id`，**`Idempotency-Key: {uuid}`（建议）**　**说明**：使用积分兑换商品（当前版本商品为优惠券），兑换成功后发放对应券并写积分流水。

| 参数名             | 类型     | 必填  | 说明                                     |
| --------------- | ------ | --- | -------------------------------------- |
| goodsId         | string | 是   | 积分商品 ID                                |
| Idempotency-Key | string | 否   | 请求头，建议携带；不传时以 `userId+goodsId+当日` 兜底去重 |

返回示例：

```json
{"code":0,"msg":"ok","data":{"exchangeId":"1847362910283747801","goodsId":"1847362910283747701","costPoints":200,"status":1,"points":120,"userCouponId":"1847362910283747003","couponName":"满 99 减 20","createTime":"2026-10-30 19:50:00"}}
```

**失败分支**：

| 场景     | code | msg          |
| ------ | ---- | ------------ |
| 积分不足   | 1402 | 积分不足，还差 80 分 |
| 商品库存不足 | 1406 | 商品已兑完        |
| 商品已下架  | 1003 | 商品已下架        |
| 重复兑换   | 1203 | 请勿重复兑换       |
| 系统繁忙   | 1208 | 系统繁忙，请重试     |

> **事务与并发**：本地事务内执行 `UPDATE user SET points=points-? WHERE id=? AND points>=?`（影响行数 0 → 1402）、`UPDATE points_goods SET exchanged_num=exchanged_num+1 WHERE id=? AND status=1 AND exchanged_num<stock`（影响行数 0 → 1406）、插入 `points_exchange` 与 `points_record(type=3)`、发放 `user_coupon`（`source=2`）并回填 `points_exchange.user_coupon_id`、同步累加 `coupon.issued_num`。Redis 锁 `goods:lock:{goodsId}` 防并发重复兑换。`status` 0 处理中 1 成功 2 失败；任一步失败整体回滚。

### 3.11 训练日历与统计（2 个）

> 日历聚合用户在某月的预约、候补与训练记录；统计用于“训练报告”，数据来自已完成预约与课程时长/卡路里估算（课程 `calories` 字段）。

#### 3.11.1 训练日历

**地址**：`GET /training/calendar`　**请求头**：`Authorization: Bearer {token}`　**说明**：按月查询训练日历，返回每日课程与预约标记，用于日历视图。

| 参数名     | 类型     | 必填  | 说明                                      |
| ------- | ------ | --- | --------------------------------------- |
| month   | string | 是   | 月份，`yyyy-MM`，如 `2026-10`；仅支持当前月及前后 3 个月 |
| venueId | string | 否   | 按场馆过滤                                   |

返回示例：

```json
{"code":0,"msg":"ok","data":{"month":"2026-10","totalCount":8,"doneCount":5,"days":[{"date":"2026-10-30","hasTraining":true,"bookingCount":1,"items":[{"bookingId":"1847362910283746801","courseName":"燃脂搏击","courseType":2,"startTime":"2026-10-30 19:30:00","status":1,"coachName":"Leo","venueName":"ClassFit 滨江旗舰店"}]},{"date":"2026-10-31","hasTraining":false,"bookingCount":0,"items":[]}]}}
```

**失败分支**：`1003`（月份格式错误，msg「月份格式应为 yyyy-MM」）；`1003`（超出可查询范围）；`1001`。

> 业务说明：返回自然月内每一天（含无训练日），`items` 为该日预约（含待支付/已确认/已完成，不含已取消）；同一天多节课按 `start_time ASC`；跨天课程按开始日期归属。

#### 3.11.2 训练统计

**地址**：`GET /training/stats`　**请求头**：`Authorization: Bearer {token}`　**说明**：按月统计训练次数、时长、卡路里与连续训练天数，用于训练报告页。

| 参数名   | 类型     | 必填  | 说明                 |
| ----- | ------ | --- | ------------------ |
| month | string | 否   | 月份，`yyyy-MM`，默认当前月 |

返回示例：

```json
{"code":0,"msg":"ok","data":{"month":"2026-10","totalCount":8,"doneCount":5,"totalMinutes":300,"totalCalories":2250,"streakDays":6,"favoriteType":2,"favoriteTypeName":"搏击","avgRating":4.8,"compareLastMonth":{"countDiff":2,"minutesDiff":60}}}
```

**失败分支**：`1003`（月份格式错误）；`1001`；`1500`。

> 业务说明：仅统计 `booking.status=3` 已完成预约；`totalMinutes` 按课程 `duration_minutes` 累加；`totalCalories` 按课程 `calories` 估算（缺失时按 7 kcal/分钟）；`streakDays` 为截至今日的连续训练天数（按自然日）；`favoriteType` 为当月训练次数最多的课程类型。

### 3.12 训练计划（5 个）

> 训练计划由 AI Agent 或用户手动创建，`training_plan` + 7 条 `training_plan_item`。执行计划时逐条检索课表并自动约课，失败项保持“待执行”并汇报；放弃计划释放未完成项关联的预约。

#### 3.12.1 我的训练计划列表

**地址**：`GET /plan/list`　**请求头**：`Authorization: Bearer {token}`　**说明**：分页查询当前用户的训练计划及进度。

| 参数名      | 类型      | 必填  | 说明                     |
| -------- | ------- | --- | ---------------------- |
| status   | integer | 否   | 0 草稿 1 执行中 2 已完成 3 已放弃 |
| page     | integer | 否   | 页码，默认 1                |
| pageSize | integer | 否   | 每页条数，默认 10，最大 100      |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"id":"1847362910283747401","name":"一周增肌计划","goal":"增肌","weeks":1,"status":1,"source":1,"itemCount":7,"bookedCount":5,"doneCount":2,"createTime":"2026-10-25 10:00:00"}]}}
```

**失败分支**：`1001`（未登录）；`1500`。

> 分页与筛选：默认按 `create_time DESC`；`source` 1 Agent 生成 2 手动创建；`bookedCount` 为已约课项数，`doneCount` 为已完成项数，由服务端聚合。

#### 3.12.2 训练计划详情

**地址**：`GET /plan/{id}`　**请求头**：`Authorization: Bearer {token}`　**说明**：查询计划详情与每日明细，含关联场次和预约状态。

| 参数名 | 类型     | 必填  | 说明          |
| --- | ------ | --- | ----------- |
| id  | string | 是   | 计划 ID（路径参数） |

返回示例：

```json
{"code":0,"msg":"ok","data":{"id":"1847362910283747401","name":"一周增肌计划","goal":"增肌","weeks":1,"status":1,"source":1,"createTime":"2026-10-25 10:00:00","finishedCount":2,"items":[{"id":"1847362910283748301","dayIndex":1,"courseType":"力量","courseTypeCode":4,"intensity":2,"note":"练后拉伸 10 分钟","status":1,"scheduleId":"1847362910283746702","bookingId":"1847362910283746804","startTime":"2026-10-26 19:00:00"}]}}
```

**失败分支**：`1002`（非本人计划）；`1003`（计划不存在）；`1001`。

> 业务说明：`items` 按 `day_index ASC` 返回全部 7 条；`status` 0 待执行 1 已约课 2 已完成 3 已跳过；`scheduleId`/`bookingId` 在自动约课后回填，未约课为 `null`。

#### 3.12.3 创建训练计划（支持 AI 草稿确认落库与手动创建）

**地址**：`POST /plan`　**请求头**：`Authorization: Bearer {token}`，**`Idempotency-Key: {uuid}`（传 `draftId` 时强制，同时作为客户端提交参考号）**　**说明**：统一承接两类建计划入口——① **AI 草稿确认模式（D9）**：传入 3.16.1 SSE `event: plan` 返回的 `draftId`，服务端校验本人归属与 30 分钟 Redis 草稿有效期后正式落库（`source=1, status=1`）；② **手动创建模式**：不传 `draftId`，直接传 `name/goal/items` 创建（`source=2, status=0`）。

| 参数名                | 类型              | 必填       | 说明                                                             |
| ------------------ | --------------- | -------- | -------------------------------------------------------------- |
| draftId            | string          | 否        | AI 训练计划草稿 ID（来自 `event: plan`）；传入时启用 D9 草稿确认模式，服务端从 Redis 读取草稿内容 |
| name               | string          | 手动模式必填   | 计划名称，1~100 字符（`draftId` 模式下可省略或覆盖草稿默认名）                        |
| goal               | string          | 手动模式必填   | 目标：减脂 / 增肌 / 塑形 / 体能                                           |
| weeks              | integer         | 否        | 周期周数，1~12，默认 1                                                 |
| items              | array\<object\> | 手动模式必填   | 计划明细，1~28 条（`draftId` 模式下以服务端草稿快照为准）                           |
| items[].dayIndex   | integer         | 明细内必填    | 第几天，1~7                                                        |
| items[].courseType | string          | 明细内必填    | 推荐课型名称，须在课程类型枚举内                                               |
| items[].intensity  | integer         | 否        | 强度：1 低 2 中 3 高，默认 2                                            |
| items[].note       | string          | 否        | 说明，≤255 字符                                                     |

返回示例（AI 草稿确认成功）：

```json
{"code":0,"msg":"ok","data":{"planId":"1847362910283747401","draftId":"draft_9f8e7d6c5b","status":1,"source":1,"itemCount":7,"createTime":"2026-10-30 20:05:00"}}
```

**失败分支**：

| 场景              | code | msg                       |
| --------------- | ---- | ------------------------- |
| AI 草稿已过期或不存在    | 1003 | 训练计划草稿已过期，请重新生成           |
| 草稿非当前用户所有       | 1002 | 无权确认该训练计划草稿               |
| 重复确认同一草稿或提交参考号  | 1203 | 该训练计划已创建，请勿重复提交           |
| 手动模式明细为空或超 28 条 | 1003 | 计划明细需在 1~28 条之间           |
| 同名未完成计划已存在      | 1203 | 已存在同名进行中计划                |

> **D9 草稿确认与双层幂等规则**：AI 对话期间调用 `build_plan_draft` 仅写入 Redis `ai:draft:{userId}:{draftId}`（默认 **TTL 30 分钟**），绝不写 `training_plan` 表。用户点击「确认采用」调用本接口时，服务端先校验 `idem:plan:{userId}:{Idempotency-Key}` 与草稿键归属；事务内写入 `training_plan(source=1, status=1)` 及 `training_plan_item` 明细，提交后删除草稿键并持久化幂等结果键（即使草稿 TTL 已消亡，后续重放相同 `Idempotency-Key` 仍稳定返回已建 `planId` 或 `1203`，不依赖草稿缓存生命周期）。

#### 3.12.4 执行训练计划

**地址**：`POST /plan/{id}/execute`　**请求头**：`Authorization: Bearer {token}`，`X-Device-Id`，**`Idempotency-Key: {uuid}`（建议）**　**说明**：按计划明细自动检索课表并批量约课（AI Agent 的 `execute_plan` 工具亦调用本接口）。

| 参数名             | 类型      | 必填  | 说明                       |
| --------------- | ------- | --- | ------------------------ |
| id              | string  | 是   | 计划 ID（路径参数）              |
| startDate       | string  | 否   | 计划开始日期，`yyyy-MM-dd`，默认明天 |
| cardId          | string  | 否   | 批量约课默认使用的会员卡             |
| autoWaitlist    | boolean | 否   | 无余量时是否自动加入候补，默认 true     |
| Idempotency-Key | string  | 否   | 防止重复执行产生多笔预约             |

返回示例：

```json
{"code":0,"msg":"ok","data":{"planId":"1847362910283747401","planStatus":1,"totalCount":7,"successCount":5,"waitlistCount":1,"skippedCount":1,"failedCount":0,"items":[{"itemId":"1847362910283748301","dayIndex":1,"result":"BOOKED","scheduleId":"1847362910283746702","bookingId":"1847362910283746804"},{"itemId":"1847362910283748302","dayIndex":3,"result":"WAITLIST","waitlistId":"1847362910283747202"},{"itemId":"1847362910283748303","dayIndex":5,"result":"SKIPPED","reason":"当天无可约场次"}]}}
```

**失败分支**：

| 场景        | code | msg               |
| --------- | ---- | ----------------- |
| 计划非草稿/已放弃 | 1003 | 当前计划状态不可执行        |
| 卡次数不足     | 1204 | 会员卡剩余次数不足，已停止批量约课 |
| 账号冻结      | 1205 | 账号因爽约被冻结          |
| 重复执行      | 1203 | 该计划已执行，请勿重复操作     |
| 部分失败      | 1208 | 部分课程约课失败，请查看明细    |

> **并发与一致性**：执行使用 Redisson 锁 `plan:lock:{planId}` 串行化；逐条调用约课核心逻辑（与 3.4.2 同事务），单条失败不影响其余条目，最终汇总返回。成功项 `training_plan_item.status=1` 并回填 `schedule_id/booking_id`；课满且 `autoWaitlist=true` 时调用候补逻辑；无合适场次置 3 已跳过并记录原因。执行成功后计划置 `status=1` 执行中。`Idempotency-Key` 建议携带，重复执行返回首次结果。

#### 3.12.5 放弃训练计划

**地址**：`DELETE /plan/{id}`　**请求头**：`Authorization: Bearer {token}`　**说明**：放弃当前训练计划，仅将计划自身置为 `3 已放弃` 并将未执行明细置为 `3 已跳过`；**严格遵循 D9 边界，绝不自动取消用户已生成的任何正式预约单或候补记录**。

| 参数名    | 类型     | 必填  | 说明            |
| ------ | ------ | --- | ------------- |
| id     | string | 是   | 计划 ID（路径参数）   |
| reason | string | 否   | 放弃原因，≤100 字符 |

返回示例：

```json
{"code":0,"msg":"ok","data":{"planId":"1847362910283747401","status":3,"keptBookingCount":2,"abandonTime":"2026-10-30 20:10:00"}}
```

**失败分支**：`1002`（非本人计划）；`1003`（计划不存在、已完成或已放弃）。

> 业务说明：仅 `status IN (0,1)` 的本人计划可放弃；放弃操作仅更新 `training_plan` 与待执行 `training_plan_item`，已关联的 `booking` / `waitlist` 保持原状（`keptBookingCount` 返回当前有效关联预约数，若用户需退课须前往「我的预约」单独按阶梯规则取消）。

### 3.13 教练端（3 个，角色=教练）

> 教练端接口要求 `role=1` 且 `coach.status=1`；后端强制以 `token.userId` 关联的 `coach` 作为数据边界，教练只能查看本人课表与学员，越权返回 1002。教练账号同时具备会员能力，可约课与评价。

#### 3.13.1 教练今日课表

**地址**：`GET /coach/schedule/today`　**请求头**：`Authorization: Bearer {token}`，角色 `role=1`　**说明**：查询当前教练指定日期的排课，默认今天，用于教练工作台。

| 参数名      | 类型      | 必填  | 说明                   |
| -------- | ------- | --- | -------------------- |
| date     | string  | 否   | 日期，`yyyy-MM-dd`，默认今天 |
| page     | integer | 否   | 页码，默认 1              |
| pageSize | integer | 否   | 每页条数，默认 10，最大 100    |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"scheduleId":"1847362910283746701","courseName":"燃脂搏击","courseType":2,"venueName":"ClassFit 滨江旗舰店","startTime":"2026-10-30 19:30:00","endTime":"2026-10-30 20:30:00","capacity":20,"bookedCount":14,"checkedInCount":0,"status":1,"checkinStartTime":"2026-10-30 19:00:00","regularCheckinEndTime":"2026-10-30 20:00:00","makeupDeadline":"2026-10-31 20:00:00"}]}}
```

**失败分支**：`1002`（非教练角色，msg「仅教练可访问」）；`1004`（教练已停用）；`1003`（日期格式错误）。

> 分页与筛选：按 `start_time ASC`；`checkedInCount` 为已核销人数；`checkinStartTime` 为 `startTime - 30min`（常规核销开启），`regularCheckinEndTime` 为 `startTime + 30min`（常规核销截止），`makeupDeadline` 为 `startTime + 30min + 24h`（教练异常补核销截止）；只返回本人（`coach_id`）的场次。

#### 3.13.2 场次学员名单

**地址**：`GET /coach/schedule/{id}/students`　**请求头**：`Authorization: Bearer {token}`，角色 `role=1`　**说明**：查询某场次已确认/已完成的学员名单与核销状态，支持手动核销前核对。

| 参数名      | 类型      | 必填  | 说明                              |
| -------- | ------- | --- | ------------------------------- |
| id       | string  | 是   | 场次 ID（路径参数）                     |
| status   | integer | 否   | 预约状态筛选：1 已确认 3 已完成 4 已爽约，默认 1,3 |
| page     | integer | 否   | 页码，默认 1                         |
| pageSize | integer | 否   | 每页条数，默认 20，最大 100               |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":2,"pages":1,"records":[{"bookingId":"1847362910283746801","userId":"1847362910283746305","nickname":"练练","avatarUrl":"https://oss.classfit.example.com/avatar/1.png","phone":"138****1234","status":1,"checkinCode":"CF8K2M9Q","checkinTime":null,"isNewUser":false,"bookingTime":"2026-10-30 19:30:00"}]}}
```

**失败分支**：`1002`（越权查询非本人场次，msg「无权查看该场次学员」）；`1209`（场次不存在）；`1001`。

> 分页与筛选：按 `create_time ASC`（先约先到）；手机号脱敏返回；`isNewUser` 标记首次到店（由历史已完成预约数判断）。名单仅含状态 1/3/4，待支付 0 不展示。

#### 3.13.3 扫码核销与异常补核销

**地址**：`POST /coach/checkin`　**请求头**：`Authorization: Bearer {token}`，角色 `role=1`，`X-Device-Id`　**说明**：统一承接本场授课教练的**常规核销**（`[startTime - 30min, startTime + 30min]`）与**异常补核销**（`(startTime + 30min, startTime + 30min + 24h]`，D8），将 `booking.status` 原子推进为 `3 已完成` 并落库核销类型、原因与核销人。

| 参数名         | 类型     | 必填        | 说明                                                                 |
| ----------- | ------ | --------- | ------------------------------------------------------------------ |
| checkinCode | string | 二选一       | 8 位核销码（常规扫码或口头报码必填；补核销时也可直接传 `bookingId`）                          |
| bookingId   | string | 二选一       | 预约 ID（教练在学员名单页点「补核销」时可直接传 `bookingId`）                             |
| scheduleId  | string | 否         | 场次 ID；传入时强校验预约归属该场次                                                |
| checkinType | integer| 否         | 1 常规核销 / 2 异常补核销；缺省由服务端按当前服务端时间所处窗口自动判定                            |
| reason      | string | **补核销必填** | 补核销原因（1~255 字符），落库 `booking.checkin_reason`；处于补核销窗口时为空返回 `1003` |

返回示例（常规核销）：

```json
{"code":0,"msg":"ok","data":{"bookingId":"1847362910283746801","scheduleId":"1847362910283746701","userId":"1847362910283746305","nickname":"练练","status":3,"checkinType":1,"checkinReason":"","checkinTime":"2026-10-31 19:28:36","checkinBy":"1847362910283746302","pointsEarned":10,"courseName":"燃脂搏击","startTime":"2026-10-31 19:30:00"}}
```

返回示例（异常补核销）：

```json
{"code":0,"msg":"ok","data":{"bookingId":"1847362910283746801","scheduleId":"1847362910283746701","userId":"1847362910283746305","nickname":"练练","status":3,"checkinType":2,"checkinReason":"学员准时到课训练，现场设备离线未及时扫码","checkinTime":"2026-10-31 21:15:00","checkinBy":"1847362910283746302","pointsEarned":10,"courseName":"燃脂搏击","startTime":"2026-10-31 19:30:00"}}
```

**失败分支**：

| 场景                   | code | msg                       |
| -------------------- | ---- | ------------------------- |
| 核销码与预约 ID 均未传或无效     | 1003 | 核销凭证无效，请核对后重试             |
| 补核销窗口未填写原因           | 1003 | 异常补核销必须填写具体原因             |
| 早于常规窗口或已逾 24h 补核销截止  | 1207 | 不在核销有效时间窗口内               |
| 非本场次排课在岗教练           | 1002 | 仅本场授课教练可执行核销              |
| 教练尝试核销本人预约订单         | 1002 | 禁止教练核销本人预约订单              |
| 已核销                  | 1203 | 该预约已核销，请勿重复操作             |
| 已结算爽约 / 已取消 / 退款中    | 1405 | 当前预约状态不可核销                |

> **D8 时间窗口、权限边界与爽约竞态防护**：
> 1. **三段式窗口（以服务端时钟为准）**：常规窗口 `[startTime - 30min, startTime + 30min]` 记 `checkin_type = 1`；补核销窗口 `(startTime + 30min, startTime + 30min + 24h]` 记 `checkin_type = 2` 且强制 `reason` 非空并写 `operation_log(action=MAKEUP_CHECKIN)`；早于 `startTime - 30min` 或晚于 `startTime + 30min + 24h` 一律拒绝返回 `1207`。
> 2. **履职与自核销禁令**：操作人须满足 `coach.user_id == token.userId AND coach.status == 1 AND schedule.coach_id == coach.id`，且严格校验 **`booking.user_id != token.userId`**（禁止教练核销自己作为会员下的单），落库真实操作教练 `booking.checkin_by = token.userId`。
> 3. **与爽约结算互斥守卫**：定时爽约结算任务仅扫描 `now > startTime + 30min + 24h` 的未核销订单；两端在同一行锁/原子条件更新 `UPDATE booking SET status=3, checkin_time=NOW(), checkin_type=?, checkin_reason=?, checkin_by=? WHERE id=? AND status=1` 上严格互斥，绝不发生既核销又扣爽约信用分的冲突。

### 3.14 拼团（5 个）

> **拼团先付后团与双独立时钟规则（D1 / D2）**：
> 1. **先支付确认、全员付齐后成团（D1）**：团长开团与团员参团均先预锁 1 个场次名额并生成 `group_buy_member(status=0)` 与个人支付单 `payment_order(biz_type=3)`（若使用次卡全额抵扣 `payAmount=0` 则视为入团即付齐）；**仅参团人数达到 `min_members` 但尚有成员未完成支付时，`group_buy.status` 仍保持 `0 拼团中`、不生成 `booking`**；直至全体 `min_members` 名成员均完成支付确认时，才在支付确认（或 0 元入团）事务内原子置 `group_buy.status = 1 已成团` 并批量生成全体成员的正式 `booking(status=1)`。
> 2. **双独立时钟互不合并（D2）**：① **拼团活动时钟** `group_buy.expire_time`（默认 `MIN(create_time + 2h, schedule.start_time - 30min)`）；② **成员个人支付时钟** `group_buy_member.pay_expire_time = MIN(joined_at + 15min, group_buy.expire_time, schedule.start_time)`。前端同时接收两个独立截止时间，严禁混用。
> 3. **超时收敛**：个人逾 `pay_expire_time` 未付仅淘汰该成员（`member.status=2`，关个人支付单；若团长未付超时则整团置 `2` 解散）；活动逾 `expire_time` 未成团则整团置 `2 失败已退款`，对已付成员原路全额退费/退次/退券（置 `member.status=3`），对未付成员直接关单置 `member.status=2`，统一释放名额。

#### 3.14.1 发起拼团

**地址**：`POST /group-buy`　**请求头**：`Authorization: Bearer {token}`，`X-Device-Id`，**`Idempotency-Key: {uuid}`（强制）**　**说明**：以团长身份发起拼团、预锁 1 个场次名额并生成团长个人支付单（次卡全额抵扣时免支付直接记已付齐）。

| 参数名          | 类型      | 必填  | 说明            |
| ------------ | ------- | --- | ------------- |
| scheduleId   | string  | 是   | 场次 ID，须为可约状态且距开课 >30 分钟 |
| minMembers   | integer | 否   | 成团人数，2~5，默认 2 |
| cardId       | string  | 否   | 团长使用的会员卡      |
| userCouponId | string  | 否   | 团长使用的用户券      |

返回示例：

```json
{"code":0,"msg":"ok","data":{"groupBuyId":"1847362910283747501","memberId":"1847362910283748400","scheduleId":"1847362910283746701","groupPrice":39.00,"originPrice":49.00,"minMembers":2,"joinedCount":1,"paidCount":0,"status":0,"expireTime":"2026-10-30 21:55:00","payExpireTime":"2026-10-30 20:10:00","memberStatus":0,"needPay":true,"paymentOrderId":"1847362910283749001","paymentOrderNo":"P20261030195500003","payAmount":39.00}}
```

**失败分支**：

| 场景       | code | msg             |
| -------- | ---- | --------------- |
| 已约满      | 1201 | 该场次已约满，无法发起拼团   |
| 重复发起或参团  | 1203 | 您已在该场次预约或参与拼团   |
| 未到开售时间   | 1206 | 该场次尚未开售         |
| 场次临近或不可约 | 1207 | 距开课不足 30 分钟不可开团 |
| 优惠券不可用   | 1401 | 优惠券不可用          |

> **并发与幂等**：Redis 预扣 1 个库存后，本地事务按 `L1(course_schedule FOR UPDATE) → L2(group_buy)` 校验统一容量不等式 `booked_count + activeHold + groupLocked < capacity`，创建 `group_buy(status=0, expire_time)`、`group_buy_member(status=0, payment_order_id, pay_expire_time)` 与 `payment_order(biz_type=3)`。前端分别按 `expireTime` 渲染活动倒计时、按 `payExpireTime` 渲染个人 15 分钟支付倒计时。

#### 3.14.2 参团

**地址**：`POST /group-buy/{id}/join`　**请求头**：`Authorization: Bearer {token}`，`X-Device-Id`，**`Idempotency-Key: {uuid}`（强制）**　**说明**：加入进行中的拼团并预锁 1 个名额；若需现金支付则返回个人 `paymentOrderNo` 与 `payExpireTime`（待全员付齐后由 `3.5.1` 触发成团），若全员均已付齐（如本次用次卡 0 元抵扣且其余成员均已支付）则当场成团生成预约。

| 参数名          | 类型     | 必填  | 说明          |
| ------------ | ------ | --- | ----------- |
| id           | string | 是   | 拼团 ID（路径参数） |
| cardId       | string | 否   | 本人使用的会员卡    |
| userCouponId | string | 否   | 本人使用的用户券    |

返回示例（需现金支付，满席位等待个人支付完成）：

```json
{"code":0,"msg":"ok","data":{"groupBuyId":"1847362910283747501","memberId":"1847362910283748401","joinedCount":2,"paidCount":1,"minMembers":2,"status":0,"grouped":false,"bookingId":null,"orderNo":null,"payAmount":39.00,"needPay":true,"paymentOrderId":"1847362910283749002","paymentOrderNo":"P20261030200000005","expireTime":"2026-10-30 21:55:00","payExpireTime":"2026-10-30 20:15:00"}}
```

**失败分支**：

| 场景       | code | msg           |
| -------- | ---- | ------------- |
| 团席位已满/已成团 | 1403 | 该团席位已满        |
| 团已失败/已截止 | 1403 | 拼团活动已结束       |
| 重复参团     | 1203 | 您已参与该团        |
| 场次库存不足   | 1201 | 该场次剩余名额不足     |
| 团长重复参团   | 1003 | 您已是团长，请邀请好友参团 |

> **并发与幂等**：事务内按 `L1(course_schedule FOR UPDATE) → L2(group_buy FOR UPDATE)` 锁定，校验 `group.status=0 AND now < group.expire_time AND joined_count < min_members` 及场次统一容量不等式；递增 `joined_count` 并写入 `group_buy_member(payment_order_id, pay_expire_time)`。仅当 `needPay=false` 且全团已付齐人数 `== min_members` 时当场推进 `group.status=1` 并批量创建 `booking`；否则返回 `grouped=false` 引导调用 `POST /payment/mock-pay`。

#### 3.14.3 拼团详情

**地址**：`GET /group-buy/{id}`　**请求头**：`Authorization: Bearer {token}`　**说明**：查询拼团实时进度、活动截止倒计时及各成员个人支付窗口与状态，用于拼团详情/分享页展示。

| 参数名 | 类型     | 必填  | 说明          |
| --- | ------ | --- | ----------- |
| id  | string | 是   | 拼团 ID（路径参数） |

返回示例：

```json
{"code":0,"msg":"ok","data":{"id":"1847362910283747501","scheduleId":"1847362910283746701","courseName":"燃脂搏击","coachName":"Leo","venueName":"ClassFit 滨江旗舰店","startTime":"2026-10-31 19:30:00","originPrice":49.00,"groupPrice":39.00,"minMembers":2,"joinedCount":2,"paidCount":1,"status":0,"expireTime":"2026-10-30 21:55:00","remainSeconds":6900,"members":[{"memberId":"1847362910283748400","userId":"1847362910283746305","nickname":"练练","avatarUrl":"https://oss.classfit.example.com/avatar/1.png","isCreator":true,"status":0,"paid":true,"paymentOrderId":"1847362910283749001","paymentOrderNo":"P20261030195500003","payExpireTime":"2026-10-30 20:10:00","bookingId":null,"joinedAt":"2026-10-30 19:55:00"}]}}
```

**失败分支**：`1003`（拼团不存在）；`1001`（未登录）；`1500`。

> 业务说明：`expireTime` / `remainSeconds` 为拼团活动总截止时钟；`members[].payExpireTime` 与 `paid` 展示成员个人 15 分钟支付截止时钟与支付状态（`paymentOrderNo` 仅对当前登录成员本人返回实际单号，其他成员脱敏返回 `null`）。`status=1` 时回显本人 `bookingId`。

#### 3.14.4 我的拼团

**地址**：`GET /group-buy/my`　**请求头**：`Authorization: Bearer {token}`　**说明**：分页查询当前用户发起或参与的拼团。

| 参数名      | 类型      | 必填  | 说明                  |
| -------- | ------- | --- | ------------------- |
| status   | integer | 否   | 0 拼团中 1 已成团 2 失败已退款 |
| page     | integer | 否   | 页码，默认 1             |
| pageSize | integer | 否   | 每页条数，默认 10，最大 100   |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"groupBuyId":"1847362910283747501","scheduleId":"1847362910283746701","courseName":"燃脂搏击","startTime":"2026-10-31 19:30:00","groupPrice":39.00,"minMembers":2,"joinedCount":1,"status":0,"role":"creator","expireTime":"2026-10-30 20:30:00","bookingId":null}]}}
```

**失败分支**：`1001`（未登录）；`1500`。

> 分页与筛选：默认按 `create_time DESC`；`role` 为 creator / member；已成团返回 `bookingId`；失败已退款返回 `refundAmount` 与 `refundStatus`。

#### 3.14.5 场次进行中的拼团

**地址**：`GET /group-buy/schedule/{scheduleId}`　**请求头**：`Authorization: Bearer {token}`　**说明**：查询某场次下仍在拼团中的团，供用户选择加入或分享。

| 参数名        | 类型      | 必填  | 说明                |
| ---------- | ------- | --- | ----------------- |
| scheduleId | string  | 是   | 场次 ID（路径参数）       |
| page       | integer | 否   | 页码，默认 1           |
| pageSize   | integer | 否   | 每页条数，默认 10，最大 100 |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"groupBuyId":"1847362910283747501","creatorNickname":"练练","creatorAvatar":"https://oss.classfit.example.com/avatar/1.png","joinedCount":1,"minMembers":2,"groupPrice":39.00,"remainSeconds":1800,"expireTime":"2026-10-30 20:30:00","joined":false}]}}
```

**失败分支**：`1209`（场次不存在）；`1001`；`1500`。

> 分页与筛选：仅返回 `status=0` 且 `expire_time>now()` 的团，按 `expire_time ASC`（即将结束优先）；`joined` 表示当前用户是否已在该团中；满员团不返回（已成团由场次详情展示）。

### 3.15 消息通知（3 个）

> 站内消息与微信订阅消息双通道。站内 `notification` 必达；订阅消息依赖 `user_subscribe` 授权，未授权或次数用尽时降级为站内消息。消息类型见 5.2：1 开课提醒 2 候补递补 3 取消结果 4 系统通知 5 预约成功 6 退款结果。

#### 3.15.1 消息列表

**地址**：`GET /notification/list`　**请求头**：`Authorization: Bearer {token}`　**说明**：分页查询当前用户站内消息，支持类型与已读状态筛选。

| 参数名      | 类型      | 必填  | 说明                |
| -------- | ------- | --- | ----------------- |
| type     | integer | 否   | 消息类型 1~6；多个逗号分隔   |
| isRead   | boolean | 否   | 是否已读；不传返回全部       |
| page     | integer | 否   | 页码，默认 1           |
| pageSize | integer | 否   | 每页条数，默认 10，最大 100 |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"id":"1847362910283747601","type":5,"title":"预约成功","content":"您已成功预约 10 月 31 日 19:30 燃脂搏击，请提前 10 分钟到店。","isRead":false,"bizType":"booking","bizId":"1847362910283746801","createTime":"2026-10-30 19:30:10"}]}}
```

**失败分支**：`1001`（未登录）；`1003`（type 越界）；`1500`。

> 分页与筛选：默认按 `create_time DESC, id DESC`；`bizType/bizId` 用于点击跳转（booking → 预约详情、waitlist → 候补页、refund → 退款详情）；仅返回本人消息。

#### 3.15.2 标记消息已读

**地址**：`PUT /notification/read`　**请求头**：`Authorization: Bearer {token}`　**说明**：将指定消息或全部消息标记为已读。

| 参数名  | 类型              | 必填  | 说明                                 |
| ---- | --------------- | --- | ---------------------------------- |
| ids  | array\<string\> | 否   | 消息 ID 数组，最多 100 个；与 `all=true` 二选一 |
| all  | boolean         | 否   | 是否全部已读，默认 false                    |
| type | integer         | 否   | 配合 `all=true`，仅标记该类型全部已读           |

返回示例：

```json
{"code":0,"msg":"ok","data":{"updated":3,"unreadCount":2}}
```

**失败分支**：`1003`（ids 与 all 同时为空，msg「请指定消息或全部已读」）；`1002`（包含他人消息 ID，msg「无权操作该消息」）；`1001`。

> 业务说明：`ids` 与 `all=true` 二选一；重复标记已读幂等；返回最新未读数供 tab 红点直接更新。

#### 3.15.3 未读消息数

**地址**：`GET /notification/unread-count`　**请求头**：`Authorization: Bearer {token}`　**说明**：查询未读消息总数与按类型分布，用于 tabBar 红点与消息中心角标。

无请求参数。

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":3,"byType":{"1":0,"2":1,"3":0,"4":1,"5":1,"6":0}}}
```

**失败分支**：`1001`（未登录）；`1500`。

> 业务说明：Redis 缓存 10 秒；消息读取不改变未读状态，必须调用 3.15.2；`total=0` 时前端隐藏红点。

### 3.16 AI 助手（5 个）

> **AI 架构隔离与工具白名单契约（D9）**：
> 1. **只读检索 + 草稿预览，严禁 AI 直接改写核心业务表**：后端 `extension.ai` 模块不直接注入交易域 Mapper，仅允许通过 `AgentToolPort` 调用 **5 个只读工具**（`search_schedules`、`check_availability`、`list_usable_assets`、`get_points_balance`、`query_fitness_knowledge`）及 **1 个训练计划草稿构建工具** `build_plan_draft`。**严禁提供任何直接落单、取消预约、加入候补或直接写 `training_plan` 表的 AI 工具**。
> 2. **训练计划 30 分钟 Redis 草稿确认机制**：普通问答与课表查询不写草稿；仅当用户请求定制训练计划且 Agent 调用 `build_plan_draft` 时，将草稿写入 Redis `ai:draft:{userId}:{draftId}`（默认 **TTL 30 分钟**）并通过 SSE/WS 推送 `event: plan`（含 `draftId`、`expireAt`、`items`）。用户点击卡片「确认采用」后由前端调用 `3.12.3 POST /plan` 完成正式建表；用户点击「暂不采用」仅前端关闭卡片，不产生后端脏数据。
> 3. **纯 Redis 会话存储与安全降级**：会话列表与上下文统一存 Redis（`chat:sessions:{userId}` ZSet + `chat:session:{sessionId}` List，保留最近 10 轮，30 天 TTL，**不设 MySQL 对话表**）。RAG 仅检索 `publish_status = 1 AND index_status = 2` 的知识切片；模型或向量异常自动降级为关键词检索并返回 `1501` 标识；医疗诊断/处方请求一律礼貌拒答。

#### 3.16.1 AI 对话（SSE）

**地址**：`POST /chat`　**请求头**：`Authorization: Bearer {token}`，`Accept: text/event-stream`，`X-Device-Id`　**说明**：发起一轮 AI 对话，以 SSE 流式返回只读工具调用、回答增量、训练计划预览草稿与结束事件。

| 参数名       | 类型      | 必填  | 说明                                            |
| --------- | ------- | --- | --------------------------------------------- |
| message   | string  | 是   | 用户输入，1~2000 字符                                |
| sessionId | string  | 否   | 会话 ID；不传则新建会话并在 `done` 事件返回                   |
| scene     | string  | 否   | 场景：`book`（选课推荐）/ `plan`（计划草稿）/ `knowledge`（知识问答），默认自动识别 |
| location  | object  | 否   | 定位信息 `{longitude,latitude}`，用于就近场馆推荐          |
| stream    | boolean | 否   | 是否流式，默认 `true`；`false` 时转为普通 JSON 响应          |

**请求示例**：

```json
{"message":"帮我制定一份未来一周的减脂搏击与力量训练计划","sessionId":null,"scene":"plan","location":{"longitude":113.3612,"latitude":23.1065}}
```

**SSE 响应示例**（`Content-Type: text/event-stream`）：

```text
event: tool_call
data: {"tool":"search_schedules","arguments":{"type":2,"date":"2026-12-04","timeRange":"19:00-21:00"}}

event: tool_result
data: {"tool":"search_schedules","result":{"count":1,"items":[{"scheduleId":"5001","courseName":"燃脂搏击","startTime":"2026-12-04 19:30:00","remain":16,"price":49.00}]}}

event: tool_call
data: {"tool":"build_plan_draft","arguments":{"goal":"减脂","weeks":1}}

event: plan
data: {"draftId":"draft_9f8e7d6c5b","expireAt":"2026-12-02 23:45:00","name":"一周燃脂塑形计划","goal":"减脂","items":[{"dayIndex":1,"courseType":"搏击","intensity":3,"note":"高心率燃脂搏击 45 分钟"},{"dayIndex":3,"courseType":"力量","intensity":2,"note":"全身复合力量塑形 50 分钟"},{"dayIndex":6,"courseType":"瑜伽","intensity":1,"note":"流瑜伽主动恢复与拉伸"}]}

event: answer
data: {"delta":"已结合近期可约课表为您生成一份一周减脂训练草稿（30 分钟内有效），"}

event: answer
data: {"delta":"请核对下方卡片，点击「确认采用」即可保存为正式计划，也可直接点击推荐场次前往确认约课。"}

event: done
data: {"sessionId":"sess_8f2c1a7e9b","messageId":"msg_10021","suggestions":["确认采用该计划","查看明晚搏击课详情","运动后如何科学拉伸"]}
```

**失败事件示例**（流内降级或错误，HTTP 仍 200）：

```text
event: error
data: {"code":1501,"message":"AI 模型响应超时，已为您切换基础课表与知识关键词检索","recoverable":true}
```

**建立连接阶段的失败分支**：

| 场景           | code | msg                 |
| ------------ | ---- | ------------------- |
| 未登录/token 失效 | 1001 | 登录已过期               |
| 消息为空或超长      | 1003 | 消息长度需在 1~2000 字符之间  |
| 请求过于频繁       | 1202 | 操作过于频繁，请稍后再试        |
| AI 服务降级      | 1501 | AI 服务暂不可用，已切换基础检索   |

**事件协议**：

| event         | data 字段                                       | 说明                                                        |
| ------------- | --------------------------------------------- | --------------------------------------------------------- |
| `tool_call`   | `tool`、`arguments`                            | Agent 调用只读工具或 `build_plan_draft`，前端展示“正在查询…”              |
| `tool_result` | `tool`、`result`                               | 工具返回结果；RAG 检索在 `result.sources` 中返回 `docId`、`title`、`score` |
| `answer`      | `delta`                                       | 回答文本增量，前端追加渲染                                             |
| `plan`        | `draftId`、`expireAt`、`name`、`goal`、`items`    | 训练计划预览草稿事件（Redis 30m 有效），前端渲染「确认采用 / 暂不采用」按钮              |
| `done`        | `sessionId`、`messageId`、`suggestions`         | 流结束，返回会话 ID 与快捷追问                                         |
| `error`       | `code`、`message`、`recoverable`                | 流内异常或降级提示                                                 |

> **实现说明**：响应头 `X-Accel-Buffering: no` 防止代理缓冲；每 15 秒发送 `: ping` 保活。若用户询问约课并选中某场次，前端从推荐卡片跳转预约确认页调用 `3.4.1 POST /booking/preview` 与 `3.4.2 POST /booking`（携带 `source="agent"` 与 `agentSessionId`）完成正式下单。

#### 3.16.2 会话列表

**地址**：`GET /chat/sessions`　**请求头**：`Authorization: Bearer {token}`　**说明**：分页查询当前用户的 AI 会话列表，按最近活跃时间倒序。

| 参数名      | 类型      | 必填  | 说明                |
| -------- | ------- | --- | ----------------- |
| page     | integer | 否   | 页码，默认 1           |
| pageSize | integer | 否   | 每页条数，默认 20，最大 100 |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"sessionId":"sess_8f2c1a7e9b","title":"帮我制定一份未来一周的减脂计划","lastMessage":"已结合近期可约课表为您生成一份一周减脂训练草稿…","messageCount":4,"lastActiveTime":"2026-10-30 20:15:00","createTime":"2026-10-30 20:10:00"}],"wsTicket":"wt_9a8b7c6d5e"}}
```

**失败分支**：`1001`（未登录）；`1500`。

> 存储说明：会话索引与摘要存 Redis（`chat:sessions:{userId}` ZSet + Hash 元数据，30 天过期，无 MySQL 表）；`wsTicket` 为一次性 WebSocket 握手票据（5 分钟有效），供 3.16.5 使用。

#### 3.16.3 会话历史

**地址**：`GET /chat/history`　**请求头**：`Authorization: Bearer {token}`　**说明**：查询指定会话的消息历史（Redis `chat:session:{sessionId}`），用于进入会话回显与断线补齐。

| 参数名             | 类型      | 必填  | 说明                               |
| --------------- | ------- | --- | -------------------------------- |
| sessionId       | string  | 是   | 会话 ID                            |
| limit           | integer | 否   | 返回条数，默认 20，最大 100；最多回溯最近 10 轮上下文 |
| beforeMessageId | string  | 否   | 游标：返回该消息 ID 之前的历史                |

返回示例：

```json
{"code":0,"msg":"ok","data":{"sessionId":"sess_8f2c1a7e9b","hasMore":false,"messages":[{"messageId":"msg_10020","role":"user","content":"运动后为什么要拉伸？","createTime":"2026-10-30 20:10:00"},{"messageId":"msg_10021","role":"assistant","content":"高强度训练后进行 5~10 分钟静态拉伸有助于缓解肌肉紧张…","toolCalls":[{"tool":"query_fitness_knowledge","arguments":{"query":"训练后拉伸"}}],"sources":[{"docId":"9001","title":"力量与搏击训练后科学拉伸指南","score":0.91}],"createTime":"2026-10-30 20:10:03"}]}}
```

**失败分支**：`1002`（非本人会话）；`1003`（会话不存在或已过期）；`1001`。

#### 3.16.4 删除会话

**地址**：`DELETE /chat/session/{sessionId}`　**请求头**：`Authorization: Bearer {token}`　**说明**：删除当前用户指定 AI 会话的 Redis 上下文与索引记录。

| 参数名       | 类型     | 必填  | 说明          |
| --------- | ------ | --- | ----------- |
| sessionId | string | 是   | 会话 ID（路径参数） |

返回示例：`{"code":0,"msg":"ok","data":{"sessionId":"sess_8f2c1a7e9b","deleted":true}}`

**失败分支**：`1002`（非本人会话）；`1003`（会话不存在或已删除）；`1001`。

> 业务说明：清理 Redis `chat:session:{sessionId}` 与 `chat:sessions:{userId}` 对应成员；已确认生成的正式训练计划或订单不受影响。

#### 3.16.5 小程序 WebSocket 对话（协议）

**地址**：`WS /ws/chat`（连接查询参数 `?ticket={ticket}`）　**请求头**：握手携带 `Authorization: Bearer {token}`　**说明**：小程序端长连接流式对话通道，帧语义与 3.16.1 SSE 六类事件完全一致。

**连接参数**：

| 参数名       | 类型     | 必填  | 说明                                           |
| --------- | ------ | --- | -------------------------------------------- |
| ticket    | string | 是   | 一次性握手票据，由 `GET /chat/sessions` 返回（5 分钟有效）    |
| sessionId | string | 否   | 续接已有会话；不传则新建                                 |
| token     | string | 是   | 通过握手 Header 传递，禁止拼接在 URL 中                   |

**客户端帧**：

```json
{"type":"chat","sessionId":"sess_8f2c1a7e9b","message":"查一下明晚有什么搏击课","scene":"book","requestId":"req-1001"}
```

**服务端帧**（每行一个 JSON 帧，与 SSE 事件一一对应）：

```text
{"type":"tool_call","requestId":"req-1001","data":{"tool":"search_schedules","arguments":{"type":2,"date":"2026-12-04"}}}
{"type":"tool_result","requestId":"req-1001","data":{"tool":"search_schedules","result":{"count":1}}}
{"type":"answer","requestId":"req-1001","data":{"delta":"为您查到明晚 19:30 有一节燃脂搏击（余量 16），点击卡片即可确认预约。"}}
{"type":"done","requestId":"req-1001","data":{"sessionId":"sess_8f2c1a7e9b","messageId":"msg_10022"}}
```

**失败与断线**：

| 场景      | 表现                                            | 处理                                                  |
| ------- | --------------------------------------------- | --------------------------------------------------- |
| 票据无效/过期 | 握手返回 HTTP 401 后关闭                             | 重新调用 `GET /chat/sessions` 获取新票据                     |
| 心跳超时    | 服务端 30 秒无 `pong` 主动断开                         | 客户端每 15 秒发 `{"type":"ping"}`，收到 `{"type":"pong"}` 续期 |
| 网络断开    | `onClose` 回调触发                                | 指数退避 1s/2s/4s 重连（≤3 次），重连后调 3.16.3 补齐               |
| 发送过频    | 服务端返回 `{"type":"error","data":{"code":1202}}` | 停止发送并提示稍后再试                                         |

> 业务说明：WebSocket 同样严格遵守 D9 只读工具 + 草稿预览边界，不直接执行写表交易；同一会话按 `requestId` 串行生成，并发发送返回 `1208`。

### 3.17 教练课程管理（6 个，角色=教练）

> 本组接口属于"教练编辑 → 提交审核 → 管理端审核 → 发布"链路中教练侧能力（业务规则见《数据库表结构设计文档.md》5.15）。教练只能管理本人课程（`course.coach_id = 当前 coach.id`），查看/编辑/提交/撤回他人课程返回 `1603`；教练新建课程为草稿（`auditStatus=0`、`status=0`），仅 `auditStatus` 为 0 草稿或 3 已驳回时可编辑与提交，审核中（1）不可编辑但可撤回。

#### 3.17.1 我的课程分页

**地址**：`GET /coach/course/page`　**请求头**：`Authorization: Bearer {token}`，角色 `role=1`　**说明**：分页查询当前教练的课程列表，支持审核状态、上下架状态与关键词筛选，用于教练端"我的课程"。

| 参数名        | 类型      | 必填  | 说明                                          |
| ---------- | ------- | --- | ------------------------------------------- |
| auditStatus | integer | 否   | 审核状态：0 草稿 1 待审核 2 已通过 3 已驳回，省略返回全部       |
| status     | integer | 否   | 上下架状态：0 下架 1 上架，省略返回全部                      |
| keyword    | string  | 否   | 课程名模糊搜索，≤50 字符                              |
| page       | integer | 否   | 页码，默认 1                                     |
| pageSize   | integer | 否   | 每页条数，默认 10，最大 100                           |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":2,"pages":1,"records":[{"id":"1847362910283746601","name":"燃脂搏击","type":2,"difficulty":2,"durationMinutes":60,"calories":450,"coverUrl":"https://oss.classfit.example.com/course/boxing.jpg","status":1,"auditStatus":2,"auditRemark":"","submitTime":"2026-10-28 10:00:00","auditTime":"2026-10-28 15:30:00","publishTime":"2026-10-28 15:30:00","version":3,"createTime":"2026-10-26 09:00:00"},{"id":"1847362910283746602","name":"流瑜伽","type":1,"difficulty":1,"durationMinutes":60,"calories":200,"coverUrl":"https://oss.classfit.example.com/course/yoga.jpg","status":0,"auditStatus":1,"auditRemark":"","submitTime":"2026-10-30 20:00:00","auditTime":null,"publishTime":null,"version":2,"createTime":"2026-10-30 19:30:00"}]}}
```

**失败分支**：`1002`（非教练角色，msg「仅教练可访问」）；`1004`（教练已停用）；`1001`（未登录）；`1500`。

> 分页与筛选：服务端强制 `coach_id = 当前教练`，不接受前端传 `coachId`；默认按 `create_time DESC, id DESC`；审核中（1）/已驳回（3）课程仅本人与管理员可见；`version` 用于后续编辑/提交的乐观锁。

#### 3.17.2 教练课程详情

**地址**：`GET /coach/course/{id}`　**请求头**：`Authorization: Bearer {token}`，角色 `role=1`　**说明**：查询本人课程详情，用于编辑回显与审核状态展示。

| 参数名 | 类型     | 必填  | 说明          |
| --- | ------ | --- | ----------- |
| id  | string | 是   | 课程 ID（路径参数） |

返回示例：

```json
{"code":0,"msg":"ok","data":{"id":"1847362910283746601","name":"燃脂搏击","type":2,"difficulty":2,"durationMinutes":60,"calories":450,"coverUrl":"https://oss.classfit.example.com/course/boxing.jpg","description":"融合拳击与 HIIT 的高燃脂课程。","status":1,"auditStatus":2,"auditRemark":"","submitTime":"2026-10-28 10:00:00","auditTime":"2026-10-28 15:30:00","publishTime":"2026-10-28 15:30:00","version":3,"createTime":"2026-10-26 09:00:00","updateTime":"2026-10-28 15:30:00"}}
```

**失败分支**：`1603`（非本人课程，msg「无权操作该课程」）；`1003`（课程不存在或已删除，msg「课程不存在」）；`1002`（非教练角色）；`1001`。

> 业务说明：返回编辑回显所需的全部字段与 `version`；`auditStatus=1` 时前端隐藏编辑入口，展示"审核中"；`auditStatus=3` 时展示 `auditRemark` 驳回原因并允许修改后重新提交；已通过课程教练不可直接编辑。

#### 3.17.3 新建课程草稿

**地址**：`POST /coach/course`　**请求头**：`Authorization: Bearer {token}`，角色 `role=1`，`X-Device-Id`　**说明**：教练新建课程，保存为草稿（`auditStatus=0`、`status=0`），提交审核前可反复编辑。

| 参数名             | 类型      | 必填  | 说明                  |
| --------------- | ------- | --- | ------------------- |
| name            | string  | 是   | 课程名，1~100 字符        |
| type            | integer | 是   | 课程类型 1~7，见 5.2      |
| difficulty      | integer | 否   | 难度 1 入门 2 进阶 3 高级，默认 1 |
| durationMinutes | integer | 是   | 单节时长（分钟），15~180     |
| calories        | integer | 否   | 单节约消耗热量，0~2000，默认 0 |
| coverUrl        | string  | 否   | 课程封面图 URL，≤255 字符   |
| description     | string  | 否   | 课程介绍，≤2000 字符       |

返回示例：

```json
{"code":0,"msg":"ok","data":{"id":"1847362910283746603","name":"力量塑形","auditStatus":0,"status":0,"coachId":"1847362910283746401","version":0,"createTime":"2026-10-31 10:00:00"}}
```

**失败分支**：`1003`（必填缺失/枚举越界/时长越界）；`1002`（非教练角色）；`1004`（教练已停用）；`1500`。

> 业务说明：服务端写入 `audit_status=0`、`status=0`、`coach_id=当前教练`，`submit_time`/`audit_time`/`publish_time` 为 `null`；写 `operation_log(action=COURSE_CREATE)`；返回的 `id` 用于后续编辑与提交。非幂等，重复提交会创建多门课程。

#### 3.17.4 编辑课程草稿

**地址**：`PUT /coach/course`　**请求头**：`Authorization: Bearer {token}`，角色 `role=1`，`X-Device-Id`　**说明**：编辑本人课程；仅草稿（0）与已驳回（3）状态可编辑，审核中与已通过不可编辑。

| 参数名             | 类型      | 必填  | 说明                  |
| --------------- | ------- | --- | ------------------- |
| id              | string  | 是   | 课程 ID               |
| version         | integer | 是   | 当前版本号（乐观锁），来自详情/分页 |
| name            | string  | 否   | 课程名，1~100 字符        |
| type            | integer | 否   | 课程类型 1~7            |
| difficulty      | integer | 否   | 难度 1~3               |
| durationMinutes | integer | 否   | 单节时长（分钟），15~180     |
| calories        | integer | 否   | 单节约消耗热量，0~2000      |
| coverUrl        | string  | 否   | 封面图 URL，≤255 字符     |
| description     | string  | 否   | 课程介绍，≤2000 字符       |

返回示例：

```json
{"code":0,"msg":"ok","data":{"id":"1847362910283746603","auditStatus":0,"version":1,"updateTime":"2026-10-31 11:20:00"}}
```

**失败分支**：

| 场景        | code | msg              |
| --------- | ---- | ---------------- |
| 非本人课程     | 1603 | 无权操作该课程          |
| 审核中/已通过不可编辑 | 1601 | 当前课程状态不允许编辑      |
| 版本冲突      | 1208 | 系统繁忙，请重试         |
| 课程不存在     | 1003 | 课程不存在            |
| 参数越界      | 1003 | 课程名/时长/枚举参数不合法    |

> 业务说明：仅 `auditStatus ∈ (0,3)` 可编辑，否则返回 1601；编辑成功后 `version = version + 1`，前端必须回传查询到的 `version`，冲突时重新拉取详情后再提交；已通过课程如需修改由管理员处理；写 `operation_log(action=COURSE_UPDATE)`。接口按 `version` 幂等，重复提交同一版本第二次返回 1208。

#### 3.17.5 提交课程审核

**地址**：`POST /coach/course/{id}/submit`　**请求头**：`Authorization: Bearer {token}`，角色 `role=1`，`X-Device-Id`　**说明**：将草稿/已驳回课程提交管理端审核，状态由 0/3 → 1 待审核，提交后不可编辑、可撤回。

| 参数名     | 类型      | 必填  | 说明                         |
| ------- | ------- | --- | -------------------------- |
| id      | string  | 是   | 课程 ID（路径参数）                |
| version | integer | 是   | 当前版本号（乐观锁），来自详情/分页        |

返回示例：

```json
{"code":0,"msg":"ok","data":{"id":"1847362910283746603","auditStatus":1,"submitTime":"2026-10-31 11:30:00","version":2}}
```

**失败分支**：

| 场景            | code | msg               |
| ------------- | ---- | ----------------- |
| 非本人课程         | 1603 | 无权操作该课程           |
| 当前状态非草稿/已驳回   | 1601 | 当前课程状态不允许提交审核     |
| 必填字段缺失        | 1003 | 课程名称/类型/难度/时长不能为空 |
| 版本冲突          | 1208 | 系统繁忙，请重试          |
| 课程不存在         | 1003 | 课程不存在             |

> 业务说明：仅 `auditStatus ∈ (0,3)` 可提交，且必须满足 `name`/`type`/`difficulty`/`durationMinutes` 必填校验；提交后 `auditStatus=1`、`submitTime=NOW()`、`version+1`，写 `course_audit_log(action=1)` 与 `operation_log(action=COURSE_SUBMIT)`；重复提交（已是待审核）按状态返回 1601，不产生重复日志。

#### 3.17.6 撤回课程审核

**地址**：`POST /coach/course/{id}/withdraw`　**请求头**：`Authorization: Bearer {token}`，角色 `role=1`，`X-Device-Id`　**说明**：将待审核课程撤回为草稿，状态由 1 → 0，撤回后可继续编辑并重新提交。需携带当前乐观锁版本号 `version`，防止与管理员审核并发冲突。

| 参数名     | 类型      | 必填  | 说明                                       |
| ------- | ------- | --- | ---------------------------------------- |
| id      | string  | 是   | 课程 ID（路径参数）                              |
| version | integer | 是   | 乐观锁版本号（JSON 请求体，取自提审结果或 `3.17.2` 课程详情） |

请求体示例：

```json
{"version": 1}
```

返回示例：

```json
{"code":0,"msg":"ok","data":{"id":"1847362910283746603","auditStatus":0,"version":3,"updateTime":"2026-10-31 12:00:00"}}
```

**失败分支**：

| 场景        | code | msg               |
| --------- | ---- | ----------------- |
| 非本人课程     | 1603 | 无权操作该课程           |
| 当前状态非待审核  | 1601 | 当前课程状态不允许撤回       |
| 版本号并发冲突   | 1208 | 课程已被修改或审核，请刷新后重试  |
| 课程不存在/缺版本 | 1003 | 课程不存在或版本号格式错误     |

> 业务说明：仅 `auditStatus=1` 且 `version` 匹配时可撤回，撤回后 `auditStatus=0`、`version+1`，写 `course_audit_log(action=4, from_status=1, to_status=0)` 与 `operation_log(action=COURSE_WITHDRAW)`；撤回不改变 `status` 与 `submit_time` 历史值，重复撤回归 1601，与管理端审核并发冲突返回 1208。

## 四、管理端接口（Web 后台，共 45 个）

> 本章接口统一 `/admin` 前缀，全部要求 `Authorization: Bearer {token}` 且 **`role=2`（管理员）**；会员/教练 token 调用一律返回 `1002`。管理端写操作（新增、编辑、状态变更、退款、审核、导入）必须写 `operation_log`（操作人、角色、IP、请求参数摘要、结果），用于审计追溯。
> 管理端登录独立：`POST /admin/login` 签发 `terminal=admin` 的 JWT，有效期 8 小时；小程序 token 不能用于管理端接口（1002）。

### 4.1 管理员登录（3 个）

#### 4.1.1 管理员登录

**地址**：`POST /admin/login`　**请求头**：无（公开接口）　**说明**：管理员使用手机号 + 密码登录 Web 后台，返回管理端专用 token。

| 参数名      | 类型     | 必填  | 说明          |
| -------- | ------ | --- | ----------- |
| phone    | string | 是   | 管理员手机号，11 位 |
| password | string | 是   | 密码，6~32 位   |

返回示例：

```json
{"code":0,"msg":"ok","data":{"token":"eyJhbGciOiJIUzI1NiJ9.admin.xxx","adminId":"1847362910283746001","nickname":"超级管理员","role":2,"terminal":"admin","expireTime":"2026-10-31 04:00:00"}}
```

**失败分支**：

| 场景       | code | msg               |
| -------- | ---- | ----------------- |
| 手机号或密码错误 | 1003 | 账号或密码错误           |
| 非管理员账号   | 1002 | 该账号无管理端权限         |
| 账号被禁用    | 1004 | 管理员账号已停用          |
| 连续失败过多   | 1202 | 尝试过于频繁，请 10 分钟后再试 |

> 业务说明：连续 5 次失败锁定 10 分钟并写风控日志；登录成功写 `login:token:{jti}` 并记录 `operation_log(action=ADMIN_LOGIN)`。token 载荷含 `terminal=admin`，小程序端拦截器应拒绝保存该 token。

#### 4.1.2 管理员信息

**地址**：`GET /admin/info`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：获取当前登录管理员信息与权限菜单，用于后台首屏渲染。

无请求参数。

返回示例：

```json
{"code":0,"msg":"ok","data":{"id":"1847362910283746001","phone":"13900000001","nickname":"超级管理员","avatarUrl":"","role":2,"permissions":["venue","course","coach","schedule","booking","review","coupon","points","user","dashboard","risk","knowledge","cancel-rule"],"lastLoginTime":"2026-10-30 09:00:00"}}
```

**失败分支**：`1001`（token 失效）；`1002`（非管理员）；`1004`（账号停用）。

> 业务说明：`permissions` 为功能菜单标识，前端据此控制菜单显隐；后端仍按接口独立鉴权，菜单隐藏不等于接口放行。

#### 4.1.3 管理员退出

**地址**：`POST /admin/logout`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：注销当前管理端 token 白名单。

无请求参数。

返回示例：`{"code":0,"msg":"ok","data":null}`

**失败分支**：`1001`（token 已失效）；`1002`（非管理员）。

> 业务说明：删除 `login:token:{jti}`，当前 token 立即失效；重复退出幂等返回成功；写 `operation_log(action=ADMIN_LOGOUT)`。

### 4.2 场馆管理（4 个）

#### 4.2.1 场馆分页

**地址**：`GET /admin/venue/page`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：分页查询全部场馆（含停业），用于场馆列表页。

| 参数名      | 类型      | 必填  | 说明                |
| -------- | ------- | --- | ----------------- |
| keyword  | string  | 否   | 场馆名/地址模糊搜索，≤50 字符 |
| city     | string  | 否   | 城市筛选              |
| status   | integer | 否   | 0 停业 1 营业         |
| page     | integer | 否   | 页码，默认 1           |
| pageSize | integer | 否   | 每页条数，默认 10，最大 100 |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"id":"1847362910283746501","name":"ClassFit 滨江旗舰店","city":"杭州","district":"滨江区","address":"江南大道 588 号 3 层","phone":"0571-88886666","businessHours":"09:00-22:00","status":1,"courseCount":12,"scheduleCount":86,"createTime":"2026-08-01 10:00:00"}]}}
```

**失败分支**：`1002`（非管理员）；`1001`；`1500`。

> 分页与筛选：默认按 `create_time DESC`；`courseCount` 为关联上架课程数，`scheduleCount` 为未来 7 天场次数，由服务端聚合；数据范围不受场馆限制（管理员可见全部）。

#### 4.2.2 新增场馆

**地址**：`POST /admin/venue`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：创建新场馆。

| 参数名           | 类型      | 必填  | 说明                   |
| ------------- | ------- | --- | -------------------- |
| name          | string  | 是   | 场馆名，1~100 字符，全局唯一    |
| city          | string  | 是   | 城市，≤20 字符            |
| district      | string  | 否   | 区县，≤30 字符            |
| address       | string  | 是   | 详细地址，≤255 字符         |
| longitude     | number  | 是   | 经度，-180~180，保留 6 位小数 |
| latitude      | number  | 是   | 纬度，-90~90，保留 6 位小数   |
| phone         | string  | 否   | 前台电话，≤20 字符          |
| businessHours | string  | 否   | 营业时间，如 `09:00-22:00` |
| coverUrl      | string  | 否   | 门店封面图 URL，≤512 字符    |
| description   | string  | 否   | 场馆介绍，≤1000 字符        |
| status        | integer | 否   | 0 停业 1 营业，默认 1       |

返回示例：`{"code":0,"msg":"ok","data":{"id":"1847362910283746502","name":"ClassFit 西湖店"}}`

**失败分支**：

| 场景     | code | msg             |
| ------ | ---- | --------------- |
| 场馆名重复  | 1003 | 场馆名称已存在         |
| 经纬度越界  | 1003 | 坐标不合法           |
| 封面地址过长 | 1003 | 封面地址不能超过 512 字符 |

> 业务说明：写操作记录 `operation_log(action=VENUE_CREATE)`；场馆名唯一索引（`name,deleted`）防重；创建后可继续配置课程与场次。非幂等，重复提交由唯一索引拦截。

#### 4.2.3 编辑场馆

**地址**：`PUT /admin/venue`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：编辑场馆基础信息，含经纬度与营业时间。

| 参数名                       | 类型     | 必填  | 说明                  |
| ------------------------- | ------ | --- | ------------------- |
| id                        | string | 是   | 场馆 ID               |
| name                      | string | 否   | 场馆名，改名需唯一           |
| city / district / address | string | 否   | 地址信息，未传保持原值         |
| longitude / latitude      | number | 否   | 坐标，成对更新             |
| phone                     | string | 否   | 前台电话                |
| businessHours             | string | 否   | 营业时间                |
| coverUrl                  | string | 否   | 门店封面图 URL，传空字符串表示清空 |
| description               | string | 否   | 场馆介绍                |

返回示例：`{"code":0,"msg":"ok","data":null}`

**失败分支**：`1003`（场馆不存在，msg「场馆不存在」）；`1003`（名称重复）；`1002`（非管理员）。

> 业务说明：字段可选、未传保持原值；更新不影响历史场次与订单中的场馆快照；写 `operation_log(action=VENUE_UPDATE)`。接口幂等。

#### 4.2.4 场馆营业状态

**地址**：`PUT /admin/venue/status`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：切换场馆营业/停业状态。

| 参数名    | 类型      | 必填  | 说明                   |
| ------ | ------- | --- | -------------------- |
| id     | string  | 是   | 场馆 ID                |
| status | integer | 是   | 0 停业 1 营业            |
| reason | string  | 否   | 变更原因，停业时建议填写，≤100 字符 |

返回示例：`{"code":0,"msg":"ok","data":{"id":"1847362910283746501","status":0,"affectedSchedules":12}}`

**失败分支**：`1003`（状态值非法，msg「状态仅支持 0 或 1」）；`1002`；`1500`。

> 业务说明：停业后该场馆所有未开售/可约场次自动置 4 已取消，已确认预约走退款流程（异步），返回 `affectedSchedules` 便于前端提示；写 `operation_log(action=VENUE_STATUS)`。状态变更幂等，重复设置相同状态返回成功。

### 4.3 课程管理（4 个）

#### 4.3.1 课程分页

**地址**：`GET /admin/course/page`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：分页查询全部课程（含下架、草稿、待审核、已驳回），用于课程库管理与审核结果查看。

| 参数名        | 类型      | 必填  | 说明                |
| ---------- | ------- | --- | ----------------- |
| keyword    | string  | 否   | 课程名模糊搜索           |
| type       | integer | 否   | 课程类型 1~7          |
| difficulty | integer | 否   | 1 入门 2 进阶 3 高级    |
| status     | integer | 否   | 0 下架 1 上架         |
| auditStatus | integer | 否   | 审核状态：0 草稿 1 待审核 2 已通过 3 已驳回，见 5.2 |
| page       | integer | 否   | 页码，默认 1           |
| pageSize   | integer | 否   | 每页条数，默认 10，最大 100 |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"id":"1847362910283746601","name":"燃脂搏击","type":2,"difficulty":2,"durationMinutes":60,"avgRating":4.8,"reviewCount":126,"status":1,"auditStatus":2,"auditRemark":"","coachId":"1847362910283746401","coachName":"Leo","publishTime":"2026-10-28 15:30:00","scheduleCount":35,"createTime":"2026-08-05 10:00:00"}]}}
```

**失败分支**：`1002`（非管理员）；`1001`；`1500`。

> 分页与筛选：默认按 `create_time DESC`；`auditStatus` 省略时返回全部审核状态；`coachId=0` 表示平台/管理员创建（`coachName` 返回 `null`）；`scheduleCount` 为未来 7 天场次数；课程模板本身不存价格，具体定价在排课场次 `course_schedule.price` 中维护。

#### 4.3.2 新增课程

**地址**：`POST /admin/course`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：创建课程模板；管理员创建的课程默认审核通过（`auditStatus=2`、`coachId=0`），可直接设置上下架状态。

| 参数名             | 类型      | 必填  | 说明                  |
| --------------- | ------- | --- | ------------------- |
| name            | string  | 是   | 课程名，1~100 字符，唯一     |
| type            | integer | 是   | 课程类型 1~7，见 5.2      |
| difficulty      | integer | 否   | 1 入门 2 进阶 3 高级，默认 1 |
| durationMinutes | integer | 是   | 时长（分钟），15~180       |
| calories        | integer | 否   | 预估卡路里，0~2000        |
| coverUrl        | string  | 否   | 封面图 URL，≤255 字符     |
| description     | string  | 否   | 课程介绍，≤2000 字符       |
| status          | integer | 否   | 0 下架 1 上架，默认 0      |

返回示例：`{"code":0,"msg":"ok","data":{"id":"1847362910283746602","name":"流瑜伽","auditStatus":2,"coachId":"0","status":0}}`

**失败分支**：`1003`（课程名重复，msg「课程名称已存在」）；`1003`（时长越界）；`1003`（type 枚举越界）。

> 业务说明：新增默认 `avg_rating=5.0`、`review_count=0`、`audit_status=2`（管理员创建视为已审核）、`coach_id=0`（平台课程）、`version=0`；`status` 按入参设置（默认 0 下架）；写 `operation_log(action=COURSE_CREATE)`；课程名唯一索引防重。非幂等。

#### 4.3.3 编辑课程

**地址**：`PUT /admin/course`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：编辑课程模板信息。

| 参数名                    | 类型      | 必填  | 说明        |
| ---------------------- | ------- | --- | --------- |
| id                     | string  | 是   | 课程 ID     |
| version                | integer | 是   | 当前版本号（乐观锁），来自分页/详情 |
| name                   | string  | 否   | 课程名，改名需唯一 |
| type / difficulty      | integer | 否   | 类型/难度     |
| durationMinutes        | integer | 否   | 时长 15~180 |
| calories               | integer | 否   | 预估卡路里     |
| coverUrl / description | —       | 否   | 同新增       |
| status                 | integer | 否   | 0 下架 1 上架；上架仍需审核通过（`auditStatus=2`），否则 1602 |

返回示例：`{"code":0,"msg":"ok","data":{"id":"1847362910283746601","version":4}}`

**失败分支**：`1003`（课程不存在）；`1003`（名称重复）；`1208`（`version` 冲突）；`1602`（设置上架但课程未通过审核）；`1002`。

> 业务说明：管理员编辑不受课程审核状态限制（草稿/待审核/已驳回均可改），但**上架仍需审核通过**（`auditStatus=2`），否则返回 1602；编辑使用 `course.version` 乐观锁，前端回传查询到的 `version`，成功后 `version+1`，冲突返回 1208 并需重新拉取详情；`auditStatus`/`auditRemark` 不接受本接口直接修改（审核走 4.15）；修改不影响已创建场次的价格与历史订单快照；`avgRating`/`reviewCount` 为聚合字段，不接受手工修改；写 `operation_log(action=COURSE_UPDATE)`。接口按 `version` 幂等。

#### 4.3.4 课程上下架

**地址**：`PUT /admin/course/status`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：上架或下架课程模板。

| 参数名    | 类型      | 必填  | 说明           |
| ------ | ------- | --- | ------------ |
| id     | string  | 是   | 课程 ID        |
| status | integer | 是   | 0 下架 1 上架    |
| reason | string  | 否   | 下架原因，≤100 字符 |

返回示例：`{"code":0,"msg":"ok","data":{"id":"1847362910283746601","status":0,"affectedSchedules":8}}`

**失败分支**：`1602`（上架时课程未通过审核，msg「课程审核通过后方可上架」）；`1003`（课程不存在）；`1003`（状态值非法）；`1002`。

> 业务说明：**上架前校验 `auditStatus=2`（审核通过），否则返回 1602**；下架不改变审核状态。下架后未开售场次同步置 4 已取消，已开售场次不再新增预约但已有预约不受影响；返回 `affectedSchedules`；写 `operation_log(action=COURSE_STATUS)`。幂等。

### 4.4 教练管理（4 个）

#### 4.4.1 教练分页

**地址**：`GET /admin/coach/page`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：分页查询教练档案，含关联账号与排课量。

| 参数名      | 类型      | 必填  | 说明                |
| -------- | ------- | --- | ----------------- |
| keyword  | string  | 否   | 姓名/手机号模糊搜索        |
| status   | integer | 否   | 0 停用 1 在岗         |
| page     | integer | 否   | 页码，默认 1           |
| pageSize | integer | 否   | 每页条数，默认 10，最大 100 |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"id":"1847362910283746401","userId":"1847362910283746306","realName":"Leo","phone":"137****5678","gender":1,"avatarUrl":"https://oss.classfit.example.com/coach/leo.png","specialties":"搏击/体能","years":6,"rating":4.9,"status":1,"scheduleCount":28,"createTime":"2026-08-10 10:00:00"}]}}
```

**失败分支**：`1002`（非管理员）；`1001`；`1500`。

> 分页与筛选：默认按 `create_time DESC`；`scheduleCount` 为未来 7 天排课数；`rating` 由评价聚合，只读。

#### 4.4.2 新增教练

**地址**：`POST /admin/coach`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：创建教练档案；可关联已有账号或同时创建教练账号。

| 参数名         | 类型      | 必填  | 说明                                 |
| ----------- | ------- | --- | ---------------------------------- |
| userId      | string  | 否   | 已有用户 ID；传了则把该用户 `role` 置 1 并建立关联   |
| phone       | string  | 否   | 新账号手机号；`userId` 为空时必填，用于创建教练账号     |
| password    | string  | 否   | 新账号初始密码，缺省 `ClassFit@123`，首次登录强制修改 |
| realName    | string  | 是   | 教练姓名，1~50 字符                       |
| gender      | integer | 否   | 0 未知 1 男 2 女                       |
| avatarUrl   | string  | 否   | 头像 URL                             |
| intro       | string  | 否   | 个人简介，≤1000 字符                      |
| specialties | string  | 否   | 擅长项目，逗号分隔，≤100 字符                  |
| years       | integer | 否   | 从业年限，0~50                          |
| status      | integer | 否   | 0 停用 1 在岗，默认 1                     |

返回示例：`{"code":0,"msg":"ok","data":{"id":"1847362910283746402","userId":"1847362910283746307","realName":"Mia","phone":"13700005678","initialPassword":"ClassFit@123"}}`

**失败分支**：

| 场景       | code | msg                   |
| -------- | ---- | --------------------- |
| 手机号已注册   | 1003 | 该手机号已注册，请传入 userId 关联 |
| 用户已有教练档案 | 1003 | 该用户已是教练               |
| 手机号格式错误  | 1003 | 手机号格式不正确              |

> 业务说明：本地事务内更新 `user.role=1`、插入 `coach`；同一用户仅一个教练档案（唯一索引）；初始密码仅本次返回，日志脱敏；写 `operation_log(action=COACH_CREATE)`。非幂等。

#### 4.4.3 编辑教练

**地址**：`PUT /admin/coach`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：编辑教练档案信息。

| 参数名         | 类型      | 必填  | 说明        |
| ----------- | ------- | --- | --------- |
| id          | string  | 是   | 教练 ID     |
| realName    | string  | 否   | 姓名        |
| gender      | integer | 否   | 性别 0/1/2  |
| avatarUrl   | string  | 否   | 头像 URL    |
| intro       | string  | 否   | 简介        |
| specialties | string  | 否   | 擅长项目      |
| years       | integer | 否   | 从业年限 0~50 |
| status      | integer | 否   | 0 停用 1 在岗 |

返回示例：`{"code":0,"msg":"ok","data":null}`

**失败分支**：`1003`（教练不存在）；`1002`（非管理员）；`1004`（关联账号被禁用）。

> 业务说明：不修改关联账号手机号与密码；停用教练不删除历史排课；写 `operation_log(action=COACH_UPDATE)`。接口幂等。

#### 4.4.4 教练在岗状态

**地址**：`PUT /admin/coach/status`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：设置教练在岗/停用。

| 参数名    | 类型      | 必填  | 说明           |
| ------ | ------- | --- | ------------ |
| id     | string  | 是   | 教练 ID        |
| status | integer | 是   | 0 停用 1 在岗    |
| reason | string  | 否   | 变更原因，≤100 字符 |

返回示例：`{"code":0,"msg":"ok","data":{"id":"1847362910283746401","status":0,"affectedSchedules":3}}`

**失败分支**：`1003`（状态非法）；`1003`（教练不存在）；`1002`。

> 业务说明：停用后该教练未开售/可约场次置 4 已取消并通知已约学员，返回 `affectedSchedules`；写 `operation_log(action=COACH_STATUS)`。幂等。

### 4.5 场次管理（4 个）

#### 4.5.1 场次分页

**地址**：`GET /admin/schedule/page`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：分页查询场次，支持场馆/课程/教练/日期/状态筛选。

| 参数名       | 类型      | 必填  | 说明                           |
| --------- | ------- | --- | ---------------------------- |
| venueId   | string  | 否   | 场馆 ID                        |
| courseId  | string  | 否   | 课程 ID                        |
| coachId   | string  | 否   | 教练 ID                        |
| date      | string  | 否   | 开课日期，`yyyy-MM-dd`            |
| startDate | string  | 否   | 起始日期（含）                      |
| endDate   | string  | 否   | 截止日期（含），跨度 ≤31 天             |
| status    | integer | 否   | 0 未开售 1 可约 2 已约满 3 已结束 4 已取消 |
| page      | integer | 否   | 页码，默认 1                      |
| pageSize  | integer | 否   | 每页条数，默认 10，最大 100            |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"id":"1847362910283746701","venueId":"1847362910283746501","venueName":"ClassFit 滨江旗舰店","courseId":"1847362910283746601","courseName":"燃脂搏击","coachId":"1847362910283746401","coachName":"Leo","startTime":"2026-10-31 19:30:00","endTime":"2026-10-31 20:30:00","saleTime":"2026-10-30 20:00:00","capacity":20,"bookedCount":14,"waitlistCount":2,"price":49.00,"status":1,"version":3,"createTime":"2026-10-25 10:00:00"}]}}
```

**失败分支**：`1002`（非管理员）；`1001`；`1003`（日期跨度超限）。

> 分页与筛选：默认按 `start_time DESC`；`bookedCount`/`waitlistCount` 取 DB 冗余计数（每 5 分钟与 Redis 对账）；`version` 用于后续编辑乐观锁。

#### 4.5.2 新增场次

**地址**：`POST /admin/schedule`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：创建课表场次并设置开售时间、容量与价格；到点由定时任务置为可约并预热库存。

| 参数名       | 类型      | 必填  | 说明                                 |
| --------- | ------- | --- | ---------------------------------- |
| venueId   | string  | 是   | 场馆 ID，须为营业状态                       |
| courseId  | string  | 是   | 课程 ID，须为 `status=1` 且 `audit_status=2`（上架且审核通过） |
| coachId   | string  | 是   | 教练 ID，须为在岗状态                       |
| startTime | string  | 是   | 开课时间，`yyyy-MM-dd HH:mm:ss`，须晚于当前时间 |
| endTime   | string  | 是   | 下课时间，须晚于 startTime                 |
| saleTime  | string  | 是   | 开售时间，须早于 startTime                 |
| capacity  | integer | 是   | 容量，1~200（演示建议 10~30）               |
| price     | number  | 是   | 单价，≥0，两位小数                         |
| status    | integer | 否   | 初始状态：0 未开售（默认）1 可约（立即开售）           |

返回示例：

```json
{"code":0,"msg":"ok","data":{"id":"1847362910283746703","status":0,"saleTime":"2026-10-30 20:00:00","capacity":20,"price":49.00,"redisStockInit":true}}
```

**失败分支**：

| 场景          | code | msg          |
| ----------- | ---- | ------------ |
| 场馆/课程/教练不可用 | 1003 | 场馆已停业，无法创建场次 |
| 时间关系错误      | 1003 | 开售时间必须早于开课时间 |
| 时间已过期       | 1003 | 开课时间必须晚于当前时间 |
| 教练时间冲突      | 1003 | 该教练在此时间段已有排课 |
| 课程未通过审核     | 1602 | 课程审核通过后方可排期 |

> **并发与库存**：创建成功后若 `saleTime<=now` 或 `status=1`，立即初始化 Redis `schedule:stock:{id}=capacity` 并置可约；否则由定时任务每分钟扫描开售。写 `operation_log(action=SCHEDULE_CREATE)`；教练同时间段排课冲突校验在事务内完成。非幂等。

#### 4.5.3 编辑场次

**地址**：`PUT /admin/schedule`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：修改场次容量、价格、时间等；容量调整需 `version` 乐观锁并同步 Redis 库存。**改期不影响已生成订单的成交价格，普通约课待支付截止时间按下文规则只收紧、不延长**（处理规则见下方「改期对待支付订单的处理」）。

| 参数名                 | 类型      | 必填  | 说明                     |
| ------------------- | ------- | --- | ---------------------- |
| id                  | string  | 是   | 场次 ID                  |
| version             | integer | 是   | 乐观锁版本号，取自 4.5.1 列表     |
| capacity            | integer | 否   | 新容量，不得小于 `bookedCount` |
| price               | number  | 否   | 新单价，不影响已生成订单           |
| startTime / endTime | string  | 否   | 调整时间，须满足先后关系且未开始；成交价格保持不变；普通约课待支付截止时间按下文处理 |
| saleTime            | string  | 否   | 调整开售时间                 |
| coachId             | string  | 否   | 更换教练，须在岗且无时间冲突         |

返回示例：

```json
{"code":0,"msg":"ok","data":{"id":"1847362910283746701","version":4,"capacity":24,"remain":10,"redisStockSynced":true,"rescheduled":true,"oldStartTime":"2026-10-31 19:30:00","newStartTime":"2026-11-01 19:30:00","affectedPendingBookings":1,"tightenedBookings":0}}
```

> `rescheduled` / `oldStartTime` / `newStartTime` / `affectedPendingBookings` / `tightenedBookings` 中，`rescheduled` 始终返回；仅实际修改 `startTime` 时返回其余四个字段，未修改时返回 `"rescheduled":false`，其余四个字段不出现。`affectedPendingBookings` 为受影响场次下 `status=0` 的普通约课待支付订单数，`tightenedBookings` 为其中被下方规则收紧截止时间的订单数。

**失败分支**：

| 场景       | code | msg                |
| -------- | ---- | ------------------ |
| 版本冲突     | 1208 | 场次已被其他管理员修改，请刷新后重试 |
| 容量小于已约人数 | 1003 | 容量不能小于已预约人数 14     |
| 场次已开始    | 1405 | 场次已开始，不可修改         |
| 教练冲突     | 1003 | 该教练在此时间段已有排课       |

> **并发与库存**：`UPDATE course_schedule SET ..., version=version+1 WHERE id=? AND version=?`，影响行数 0 返回 1208；容量变更后同步 `schedule:stock:{id}`（`newCapacity-bookedCount`）并写对账日志；已售出订单价格不回溯。写 `operation_log(action=SCHEDULE_UPDATE)`。接口以 `version` 保证幂等语义。

> **改期对待支付订单的处理（与 3.4.2 / 3.5.1 / 3.5.2 同一口径）**：
>
> 1. 成交价格快照和 `cancel_rule_snapshot` 保持原值。以下截止时间收紧规则仅适用于普通约课（`bizType=2`）。拼团活动 `expireTime` 和成员 `payExpireTime` 仍按 3.14 的独立规则处理，本节不改写这两个字段。
> 2. 常态（开课时间不变或推后）：待支付订单按原 `pay_expire_time` 关单，支付窗口既不被延长也不被提前；已支付订单按新时间正常上课，不产生退款、不重签。
> 3. 唯一例外（本次改期把开课时间提前到早于某笔待支付订单的原截止时间）：在同一事务内将受影响 `status=0` 订单的 `pay_expire_time` **截断为新的 `schedule.start_time`**，即「只收紧、不延长」。截断后 3.5.2 查询返回新值、3.5.1 校验按新值拒绝逾时支付（返回 `1404`）、关单任务按新值扫描，三处同步生效；并向用户推送「课程时间调整，支付截止提前至 {新截止时间}」通知。
> 4. 已过 `pay_expire_time` 但尚未被关单任务处理的待支付订单，不因改期而复活；关单任务仍按落库值正常关单。
> 5. 改期事务结束时写 `operation_log(action=SCHEDULE_RESCHEDULE)`，记录改期前后 `start_time`、`affectedPendingBookings`、`tightenedBookings`，便于事后核对。
>
> **改期示例**：
>
> 场景 A（推后，截止时间不变）：场次 `1847362910283746701` 由 `2026-10-31 19:30:00` 改为 `2026-11-01 19:30:00`，用户 2026-10-30 19:30 下单的待支付订单截止时间仍为 `2026-10-30 19:45:00`：
>
> ```json
> {"code":0,"msg":"ok","data":{"id":"1847362910283746701","version":4,"capacity":24,"remain":10,"redisStockSynced":true,"rescheduled":true,"oldStartTime":"2026-10-31 19:30:00","newStartTime":"2026-11-01 19:30:00","affectedPendingBookings":1,"tightenedBookings":0}}
> ```
>
> 改期后调用 `GET /payment/P20261030193000001`，`expireTime` 仍返回 `2026-10-30 19:45:00`。
>
> 场景 B（提前，截止时间收紧）：同一场次改为 `2026-10-30 19:40:00`（早于原截止 19:45），响应 `tightenedBookings=1`，该订单 `pay_expire_time` 落库为 `2026-10-30 19:40:00`；此后支付单查询返回 `"expireTime":"2026-10-30 19:40:00"`，19:40 之后调用 `POST /payment/mock-pay` 返回 `1404`（支付单状态异常，请刷新后重试），由关单任务置 `booking.status=2` 并释放名额。

#### 4.5.4 场次状态变更

**地址**：`PUT /admin/schedule/status`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：取消场次或恢复场次状态（主要用户取消）。

| 参数名     | 类型      | 必填  | 说明                             |
| ------- | ------- | --- | ------------------------------ |
| id      | string  | 是   | 场次 ID                          |
| status  | integer | 是   | 目标状态：1 恢复可约 / 4 取消（仅支持这两种人工变更） |
| version | integer | 是   | 乐观锁版本号                         |
| reason  | string  | 是   | 变更原因，≤200 字符，取消时必填             |

返回示例：`{"code":0,"msg":"ok","data":{"id":"1847362910283746701","status":4,"version":5,"affectedBookings":14,"affectedWaitlists":2,"refundAmount":686.00}}`

**失败分支**：

| 场景       | code | msg          |
| -------- | ---- | ------------ |
| 状态不可人工变更 | 1003 | 仅支持恢复可约或取消场次 |
| 版本冲突     | 1208 | 场次已被其他管理员修改  |
| 场次已结束    | 1405 | 场次已结束，不可变更   |

> **事务与退款**：取消场次时置 `status=4`、清空 Redis 库存、批量将 `status IN (0,1)` 的预约按系统取消处理（`cancel_source=2`，平台责任免责 `liability_type=3`、`cancel_penalty=0`、次卡退整次，有支付金额的先生成全额退款单并置 `status=5 退款中`，退款成功再置 `6 已退款`；无支付的直接置 `2 已取消`），候补全部置 3 已过期；异步通知受影响用户。写 `operation_log(action=SCHEDULE_CANCEL)`；恢复可约仅允许原状态为 4 且未到开课时间。接口以 `version` 防并发。

### 4.6 预约与退款（3 个）

#### 4.6.1 预约分页

**地址**：`GET /admin/booking/page`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：分页查询全平台预约单，支持用户、场次、状态与时间筛选。

| 参数名        | 类型      | 必填  | 说明                                               |
| ---------- | ------- | --- | ------------------------------------------------ |
| keyword    | string  | 否   | 订单号/用户昵称/手机号模糊搜索                                 |
| userId     | string  | 否   | 用户 ID                                            |
| scheduleId | string  | 否   | 场次 ID                                            |
| status     | integer | 否   | 0 待支付 1 已确认 2 已取消 3 已完成 4 已爽约 5 退款中 6 已退款；多个逗号分隔 |
| startDate  | string  | 否   | 开课日期起（含），`yyyy-MM-dd`                            |
| endDate    | string  | 否   | 开课日期止（含）                                         |
| page       | integer | 否   | 页码，默认 1                                          |
| pageSize   | integer | 否   | 每页条数，默认 10，最大 100                                |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"id":"1847362910283746801","orderNo":"B20261030193000001","userId":"1847362910283746305","nickname":"练练","phone":"138****1234","scheduleId":"1847362910283746701","courseName":"燃脂搏击","coachName":"Leo","venueName":"ClassFit 滨江旗舰店","startTime":"2026-10-31 19:30:00","status":1,"payAmount":29.00,"checkinTime":null,"createTime":"2026-10-30 19:30:00"}]}}
```

**失败分支**：`1002`（非管理员）；`1001`；`1003`（日期跨度超限）。

> 分页与筛选：默认按 `create_time DESC, id DESC`；手机号脱敏；`status` 省略返回全部；已退款订单同时返回 `refundStatus`。导出功能不在接口范围内（前端按页拉取后本地导出）。

#### 4.6.2 预约详情

**地址**：`GET /admin/booking/{id}`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：查看预约完整信息，含支付、卡券、退款与操作日志，用于售后处理。

| 参数名 | 类型     | 必填  | 说明          |
| --- | ------ | --- | ----------- |
| id  | string | 是   | 预约 ID（路径参数） |

返回示例：

```json
{"code":0,"msg":"ok","data":{"id":"1847362910283746801","orderNo":"B20261030193000001","status":1,"user":{"id":"1847362910283746305","nickname":"练练","phone":"13800001234","creditScore":100},"schedule":{"id":"1847362910283746701","courseName":"燃脂搏击","coachName":"Leo","venueName":"ClassFit 滨江旗舰店","startTime":"2026-10-31 19:30:00","endTime":"2026-10-31 20:30:00"},"totalAmount":49.00,"discountAmount":20.00,"payAmount":29.00,"userCouponId":"1847362910283747001","cardId":null,"checkinCode":"CF8K2M9Q","checkinTime":null,"checkinType":null,"checkinReason":"","checkinBy":null,"cancelTime":null,"cancelPenalty":0.00,"cancelRuleSnapshot":[{"hoursBefore":24,"feeRatio":0.00,"deductCredits":0},{"hoursBefore":12,"feeRatio":0.30,"deductCredits":0},{"hoursBefore":0,"feeRatio":0.50,"deductCredits":0}],"liabilityType":0,"refund":null,"createTime":"2026-10-30 19:30:00"}}
```

**失败分支**：`1003`（预约不存在）；`1002`（非管理员）；`1001`。

> 业务说明：管理员可见完整手机号（审计需要），前端不落地缓存；`refund` 非空时返回退款单号、金额与状态；点击“退款”前必须调用本接口确认状态。

#### 4.6.3 售后退款

**地址**：`POST /admin/booking/{id}/refund`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`，**`Idempotency-Key: {uuid}`（强制）**　**说明**：对指定预约发起全额或部分退款，写退款单并联动预约状态。

| 参数名           | 类型      | 必填  | 说明                                               |
| ------------- | ------- | --- | ------------------------------------------------ |
| id            | string  | 是   | 预约 ID（路径参数）                                      |
| amount        | number  | 否   | 退款金额，缺省为可退金额（`payAmount-cancelPenalty`）；不得大于可退金额 |
| reason        | string  | 是   | 退款原因，1~200 字符                                    |
| refundCredits | boolean | 否   | 是否同时退回卡次，默认 true                                 |
| refundCoupon  | boolean | 否   | 是否退回优惠券（未过期），默认 true                             |

返回示例：

```json
{"code":0,"msg":"ok","data":{"refundNo":"R20261030210500002","bookingId":"1847362910283746801","refundAmount":29.00,"refundCredits":0,"couponReturned":true,"status":0,"bookingStatus":5,"applyTime":"2026-10-30 21:10:00","estimatedArriveTime":"2026-10-31 21:10:00"}}
```

**失败分支**：

| 场景     | code | msg                |
| ------ | ---- | ------------------ |
| 状态不可退款 | 1405 | 当前预约状态不可退款         |
| 退款金额超限 | 1003 | 退款金额不能超过可退金额 29.00 |
| 重复退款   | 1203 | 该预约已发起退款，请勿重复操作    |
| 系统繁忙   | 1208 | 系统繁忙，请重试           |

> **事务与幂等**：本地事务内创建 `refund_record`（`status=0` 处理中）、`booking.status=5` 退款中、写 `deduction_record(type=4)`；退款成功后 `refund_record.status=1`、`payment_order.status=3`、`booking.status=6` 已退款，并回退卡次/券/积分。`Idempotency-Key` 必填，重复提交返回首次退款单（1203）。所有退款为管理员免责，不扣手续费；写 `operation_log(action=BOOKING_REFUND)`，记录操作人与原因。

### 4.7 评价审核（2 个）

#### 4.7.1 评价分页

**地址**：`GET /admin/review/page`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：分页查询评价，支持审核状态、课程、教练与评分筛选。

| 参数名      | 类型      | 必填  | 说明                     |
| -------- | ------- | --- | ---------------------- |
| status   | integer | 否   | 0 待审核 1 已发布 2 已隐藏，默认 0 |
| courseId | string  | 否   | 课程 ID                  |
| coachId  | string  | 否   | 教练 ID                  |
| rating   | integer | 否   | 星级 1~5                 |
| keyword  | string  | 否   | 评价内容模糊搜索               |
| page     | integer | 否   | 页码，默认 1                |
| pageSize | integer | 否   | 每页条数，默认 10，最大 100      |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"id":"1847362910283747301","bookingId":"1847362910283746801","userId":"1847362910283746305","nickname":"练练","courseName":"燃脂搏击","coachName":"Leo","rating":5,"content":"教练很专业，节奏紧凑","tags":["氛围好"],"status":0,"riskFlag":false,"createTime":"2026-10-31 21:10:00"}]}}
```

**失败分支**：`1002`（非管理员）；`1001`；`1500`。

> 分页与筛选：默认按 `create_time DESC`；`riskFlag=true` 表示命中敏感词或刷评规则（自动隐藏候选），优先审核；待审核数量在 `data` 外不返回，另由看板统计。

#### 4.7.2 评价审核

**地址**：`PUT /admin/review/status`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：审核通过或隐藏评价，审核结果影响课程/教练评分聚合。

| 参数名    | 类型      | 必填  | 说明                         |
| ------ | ------- | --- | -------------------------- |
| id     | string  | 是   | 评价 ID                      |
| status | integer | 是   | 1 发布 / 2 隐藏（0 待审核 不允许手工回置） |
| reason | string  | 否   | 隐藏原因，status=2 时必填，≤200 字符  |

返回示例：`{"code":0,"msg":"ok","data":{"id":"1847362910283747301","status":1,"publishedTime":"2026-10-31 21:15:00","courseRatingUpdated":4.8,"coachRatingUpdated":4.9}}`

**失败分支**：`1003`（评价不存在）；`1003`（目标状态非法，msg「仅支持发布或隐藏」）；`1208`（并发审核冲突）；`1002`。

> 业务说明：审核通过后评价对外可见，并异步重算 `course.avg_rating`、`course.review_count`、`coach.rating`；隐藏后不再计入聚合。写 `operation_log(action=REVIEW_AUDIT)`；同一评价重复审核幂等（状态相同返回成功）。

### 4.8 优惠券管理（3 个）

#### 4.8.1 优惠券分页

**地址**：`GET /admin/coupon/page`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：分页查询券模板及发放情况。

| 参数名      | 类型      | 必填  | 说明                |
| -------- | ------- | --- | ----------------- |
| type     | integer | 否   | 1 满减 2 折扣 3 次卡立减  |
| status   | integer | 否   | 0 停止发放 1 发放中      |
| keyword  | string  | 否   | 券名模糊搜索            |
| page     | integer | 否   | 页码，默认 1           |
| pageSize | integer | 否   | 每页条数，默认 10，最大 100 |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"id":"1847362910283746901","name":"满 99 减 20","type":1,"thresholdAmount":99.00,"discountAmount":20.00,"discountRatio":null,"totalNum":100,"issuedNum":12,"usedNum":5,"perUserLimit":2,"validDays":7,"remainStock":88,"status":1,"version":1,"createTime":"2026-10-01 10:00:00"}]}}
```

**失败分支**：`1002`（非管理员）；`1001`；`1500`。

> 分页与筛选：默认按 `create_time DESC`；`issuedNum` 为已领取数，`usedNum` 为已核销数；`remainStock` 取 Redis 库存并以 DB 兜底。

#### 4.8.2 新增优惠券

**地址**：`POST /admin/coupon`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：创建券模板并初始化 Redis 库存。

| 参数名             | 类型      | 必填  | 说明                           |
| --------------- | ------- | --- | ---------------------------- |
| name            | string  | 是   | 券名，1~50 字符                   |
| type            | integer | 是   | 1 满减 2 折扣 3 次卡立减             |
| thresholdAmount | number  | 否   | 门槛金额，≥0；满减/折扣必填              |
| discountAmount  | number  | 否   | 立减金额，>0；type=1/3 时必填         |
| discountRatio   | number  | 否   | 折扣比例，0.01~0.99；type=2 时必填    |
| totalNum        | integer | 是   | 发行总量，1~100000                |
| perUserLimit    | integer | 否   | 每人限领，1~10，默认 1               |
| validDays       | integer | 是   | 领取后有效天数，1~365                |
| receiveEndTime  | string  | 否   | 领取截止时间，`yyyy-MM-dd HH:mm:ss` |
| status          | integer | 否   | 0 停止发放 1 发放中，默认 1            |

返回示例：`{"code":0,"msg":"ok","data":{"id":"1847362910283746902","name":"新用户 9 折券","redisStockInit":true}}`

**失败分支**：

| 场景          | code | msg                 |
| ----------- | ---- | ------------------- |
| 券类型与金额参数不匹配 | 1003 | 满减券需填写门槛金额与立减金额     |
| 折扣比例越界      | 1003 | 折扣比例需在 0.01~0.99 之间 |
| 券名重复        | 1003 | 券名称已存在              |

> 业务说明：创建成功后初始化 `coupon:stock:{id}=totalNum`；`type=2` 折扣券的 `discountRatio` 表示折扣（0.90 = 9 折），计算优惠金额时按 `原价*(1-ratio)` 四舍五入；写 `operation_log(action=COUPON_CREATE)`。非幂等。

#### 4.8.3 优惠券发放状态

**地址**：`PUT /admin/coupon/status`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：开始或停止券模板发放。

| 参数名     | 类型      | 必填  | 说明           |
| ------- | ------- | --- | ------------ |
| id      | string  | 是   | 券模板 ID       |
| status  | integer | 是   | 0 停止发放 1 发放中 |
| version | integer | 是   | 乐观锁版本号       |
| reason  | string  | 否   | 变更原因，≤100 字符 |

返回示例：`{"code":0,"msg":"ok","data":{"id":"1847362910283746901","status":0,"version":2,"revokedStock":88}}`

**失败分支**：`1208`（版本冲突，msg「优惠券已被修改，请刷新后重试」）；`1003`（券不存在）；`1002`。

> 业务说明：停止发放后删除 Redis `coupon:stock:{id}`，已领取未使用的券仍可正常使用；重新发放时按剩余量重建库存；写 `operation_log(action=COUPON_STATUS)`。以 `version` 保证并发安全。

### 4.9 积分商品（3 个）

#### 4.9.1 积分商品分页

**地址**：`GET /admin/points-goods/page`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：分页查询积分商品及兑换情况。

| 参数名      | 类型      | 必填  | 说明                |
| -------- | ------- | --- | ----------------- |
| status   | integer | 否   | 0 下架 1 上架         |
| keyword  | string  | 否   | 商品名模糊搜索           |
| page     | integer | 否   | 页码，默认 1           |
| pageSize | integer | 否   | 每页条数，默认 10，最大 100 |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"id":"1847362910283747701","name":"满 99 减 20 券","costPoints":200,"couponId":"1847362910283746901","couponName":"满 99 减 20","stock":50,"exchangedNum":18,"status":1,"createTime":"2026-10-01 10:00:00"}]}}
```

**失败分支**：`1002`（非管理员）；`1001`；`1500`。

> 分页与筛选：默认按 `create_time DESC`；`exchangedCount` 为成功兑换单数；仅展示未删除商品。

#### 4.9.2 新增积分商品

**地址**：`POST /admin/points-goods`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：创建积分兑换商品，绑定发放的券模板。

| 参数名        | 类型      | 必填  | 说明                 |
| ---------- | ------- | --- | ------------------ |
| name       | string  | 是   | 商品名，1~100 字符       |
| costPoints | integer | 是   | 所需积分，1~100000      |
| couponId   | string  | 是   | 兑换后发放的券模板 ID，须为发放中 |
| stock      | integer | 是   | 库存，0~100000        |
| status     | integer | 否   | 0 下架 1 上架，默认 0     |

返回示例：`{"code":0,"msg":"ok","data":{"id":"1847362910283747702","name":"9 折券兑换","costPoints":150,"stock":30}}`

**失败分支**：`1003`（券模板不存在或已停止发放，msg「关联优惠券不可用」）；`1003`（积分值越界）；`1002`。

> 业务说明：商品与券模板为多对一；写 `operation_log(action=POINTS_GOODS_CREATE)`；上下架控制是否展示在 3.10.4。非幂等。

#### 4.9.3 编辑积分商品

**地址**：`PUT /admin/points-goods`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：编辑积分商品价格、库存与状态。

| 参数名        | 类型      | 必填  | 说明        |
| ---------- | ------- | --- | --------- |
| id         | string  | 是   | 商品 ID     |
| name       | string  | 否   | 商品名       |
| costPoints | integer | 否   | 所需积分      |
| couponId   | string  | 否   | 关联券模板 ID  |
| stock      | integer | 否   | 库存，不得小于 0 |
| status     | integer | 否   | 0 下架 1 上架 |

返回示例：`{"code":0,"msg":"ok","data":null}`

**失败分支**：`1003`（商品不存在）；`1003`（库存为负，msg「库存不能为负数」）；`1002`。

> 业务说明：已兑换记录保留原价格与券快照，不随编辑变化；写 `operation_log(action=POINTS_GOODS_UPDATE)`。接口幂等。

### 4.10 会员管理（2 个）

#### 4.10.1 会员分页

**地址**：`GET /admin/user/page`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：分页查询会员账号，支持手机号/昵称、角色与状态筛选。

| 参数名      | 类型      | 必填  | 说明                    |
| -------- | ------- | --- | --------------------- |
| keyword  | string  | 否   | 手机号/昵称模糊搜索            |
| role     | integer | 否   | 0 会员 1 教练 2 管理员；默认查全部 |
| status   | integer | 否   | 0 禁用 1 正常             |
| page     | integer | 否   | 页码，默认 1               |
| pageSize | integer | 否   | 每页条数，默认 10，最大 100     |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"id":"1847362910283746305","phone":"138****1234","nickname":"练练","avatarUrl":"https://oss.classfit.example.com/avatar/1.png","role":0,"status":1,"points":320,"creditScore":100,"freezeUntil":null,"bookingCount":18,"noShowCount":1,"createTime":"2026-09-01 10:20:00"}]}}
```

**失败分支**：`1002`（非管理员）；`1001`；`1500`。

> 分页与筛选：默认按 `create_time DESC`；手机号脱敏；`bookingCount` 为累计预约数，`noShowCount` 为爽约次数；管理员账号仅在 `role=2` 时展示。

#### 4.10.2 会员状态管理

**地址**：`PUT /admin/user/status`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：启用/禁用会员账号，或设置爽约冻结截止时间。

| 参数名         | 类型      | 必填  | 说明                                                    |
| ----------- | ------- | --- | ----------------------------------------------------- |
| id          | string  | 是   | 用户 ID                                                 |
| status      | integer | 是   | 0 禁用 1 正常                                             |
| freezeUntil | string  | 否   | 冻结截止时间，`yyyy-MM-dd HH:mm:ss`；传了则 `status=1` 但冻结期内不可约课 |
| reason      | string  | 是   | 操作原因，≤200 字符                                          |

返回示例：`{"code":0,"msg":"ok","data":{"id":"1847362910283746305","status":1,"freezeUntil":"2026-11-06 00:00:00","creditScore":90}}`

**失败分支**：

| 场景       | code | msg            |
| -------- | ---- | -------------- |
| 用户不存在    | 1003 | 用户不存在          |
| 操作管理员账号  | 1002 | 不可操作管理员账号      |
| 冻结时间早于当前 | 1003 | 冻结截止时间必须晚于当前时间 |

> 业务说明：禁用后所有接口返回 1004（`GET /user/info` 除外）；冻结不改变 `status`，仅限制约课/领券，冻结期内下单返回 1205；写 `operation_log(action=USER_STATUS)`；可同步调整 `credit_score`（爽约惩罚 -10，可后台修正）。幂等。

### 4.11 数据看板（3 个）

#### 4.11.1 看板总览

**地址**：`GET /admin/dashboard/summary`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：查询指定日期的核心经营指标，用于后台首页数字卡片。

| 参数名  | 类型     | 必填  | 说明                     |
| ---- | ------ | --- | ---------------------- |
| date | string | 否   | 统计日期，`yyyy-MM-dd`，默认今天 |

返回示例：

```json
{"code":0,"msg":"ok","data":{"date":"2026-10-30","bookingCount":86,"checkedInCount":61,"noShowCount":5,"occupancyRate":0.82,"checkinRate":0.71,"noShowRate":0.06,"revenue":3560.00,"newUserCount":12,"activeWaitlistCount":9,"activeGroupBuyCount":3,"pendingReviewCount":4,"pendingRefundCount":1,"capacityTotal":105,"bookedTotal":86}}
```

**失败分支**：`1002`（非管理员）；`1001`；`1003`（日期格式错误）；`1500`。

> 业务说明：`occupancyRate = bookedTotal/capacityTotal`，`checkinRate = checkedInCount/bookingCount`，`noShowRate = noShowCount/bookingCount`，比例均为 0~1 两位小数；统计口径按场次 `start_time` 归属当日；Redis 缓存 60 秒。

#### 4.11.2 经营趋势

**地址**：`GET /admin/dashboard/trend`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：查询最近 N 天的预约、收入、新增用户趋势，用于折线图。

| 参数名     | 类型      | 必填  | 说明                                       |
| ------- | ------- | --- | ---------------------------------------- |
| days    | integer | 否   | 天数，1~90，默认 30                            |
| metric  | string  | 否   | 指标：booking / revenue / user / all，默认 all |
| venueId | string  | 否   | 按场馆筛选                                    |

返回示例：

```json
{"code":0,"msg":"ok","data":{"days":30,"dates":["2026-10-01","2026-10-02"],"series":{"bookingCount":[72,80],"revenue":[2880.00,3200.00],"newUserCount":[9,12],"checkedInCount":[50,58]}}}
```

**失败分支**：`1003`（days 超过 90，msg「查询天数不能超过 90 天」）；`1002`；`1500`。

> 业务说明：`dates` 与 `series` 中每个数组等长且一一对应；无数据的日期补 0，保证前端图表连续；按日期升序；`metric` 只影响返回的 `series` 字段数量，不影响结构。

#### 4.11.3 热门课程 TOP

**地址**：`GET /admin/dashboard/top-courses`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：查询指定周期内预约量最高的课程排行，用于运营分析。

| 参数名    | 类型      | 必填  | 说明                                       |
| ------ | ------- | --- | ---------------------------------------- |
| days   | integer | 否   | 统计周期，1~90，默认 30                          |
| limit  | integer | 否   | 返回条数，1~20，默认 10                          |
| sortBy | string  | 否   | booking（预约量，默认）/ revenue（收入）/ rating（评分） |

返回示例：

```json
{"code":0,"msg":"ok","data":{"days":30,"list":[{"rank":1,"courseId":"1847362910283746601","courseName":"燃脂搏击","type":2,"bookingCount":128,"checkedInCount":102,"revenue":6272.00,"avgRating":4.8,"occupancyRate":0.86}]}}
```

**失败分支**：`1003`（limit 超过 20）；`1002`；`1500`。

> 业务说明：仅统计已支付/已确认/已完成预约（不含取消）；`rank` 从 1 开始；同分按 `courseId ASC` 稳定排序；结果按 `sortBy` 降序。

### 4.12 风控日志（1 个）

#### 4.12.1 风控日志列表

**地址**：`GET /admin/risk/list`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：分页查询设备/IP 风控命中记录，用于排查异常约课、刷券与黑名单。

| 参数名       | 类型      | 必填  | 说明                                        |
| --------- | ------- | --- | ----------------------------------------- |
| userId    | string  | 否   | 用户 ID                                     |
| ip        | string  | 否   | IP 地址，支持前缀匹配                              |
| deviceId  | string  | 否   | 设备指纹                                      |
| action    | string  | 否   | 触发动作：booking / coupon / group-buy / login |
| level     | integer | 否   | 1 观察 2 限流 3 拉黑                            |
| startTime | string  | 否   | 起始时间，`yyyy-MM-dd HH:mm:ss`                |
| endTime   | string  | 否   | 截止时间，`yyyy-MM-dd HH:mm:ss`                |
| page      | integer | 否   | 页码，默认 1                                   |
| pageSize  | integer | 否   | 每页条数，默认 20，最大 100                         |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"id":"1847362910283748001","userId":"1847362910283746305","nickname":"练＊","deviceId":"••••5f60","ip":"120.55.*.*","action":"booking","hitRule":"同设备 60 秒内约课 10 次","level":2,"requestPath":"/booking","createTime":"2026-10-30 19:30:00"}]}}
```

**失败分支**：`1002`（非管理员）；`1001`；`1003`（时间范围超过 30 天）。

> 分页与筛选：默认按 `create_time DESC`；支持组合筛选（AND）；`level=3` 拉黑记录会展示关联的账号冻结状态；日志只读，不提供删除接口，保留 90 天后归档。服务端响应中 nickname 仅保留首个字符（单字符昵称全部遮盖），deviceId 仅保留末四字符（短值全部遮盖），IPv4 仅保留前两段，其他 IP 全部遮盖；requestPath 去除查询参数和片段。筛选条件仍按原字段匹配，分页与 19 位 ID 字符串化保持原约定。

### 4.13 知识库（6 个）

> **发布状态与四态向量索引解耦规则**：
> - **`publishStatus`（发布状态）**：`0` 未发布/已下架、`1` 已发布；控制运营侧是否对外启用该文档。
> - **`indexStatus`（向量索引四态）**：`0` 待索引、`1` 索引中、`2` 已索引、`3` 索引失败（失败原因记录在 `indexFailReason`）。
> - **AI RAG 检索过滤条件**：严格限定 **`publishStatus = 1 AND indexStatus = 2`** 且切片 `deleted = 0`。当索引失败（`indexStatus = 3`）时，管理员无需改动正文或发布态，可直接调用 `4.13.6 POST /admin/knowledge/{id}/retry-index` 重新投递向量化任务。

#### 4.13.1 知识库分页

**地址**：`GET /admin/knowledge/page`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：分页查询知识库文档、发布状态、四态索引进度与失败原因。

| 参数名           | 类型      | 必填  | 说明                             |
| ------------- | ------- | --- | ------------------------------ |
| keyword       | string  | 否   | 标题/摘要模糊搜索                      |
| category      | string  | 否   | 分类精确筛选                         |
| publishStatus | integer | 否   | 发布状态：0 未发布/已下架 1 已发布           |
| indexStatus   | integer | 否   | 索引状态：0 待索引 1 索引中 2 已索引 3 索引失败  |
| page          | integer | 否   | 页码，默认 1                        |
| pageSize      | integer | 否   | 每页条数，默认 10，最大 100              |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":2,"pages":1,"records":[{"id":"9001","title":"力量与搏击训练后科学拉伸指南","source":"运动科学公开科普改编","category":"恢复","summary":"训练后静态拉伸有助于缓解肌肉紧张与改善关节活动度","chunkCount":2,"publishStatus":1,"indexStatus":2,"indexFailReason":"","createTime":"2026-12-01 10:00:00","publishTime":"2026-12-01 10:05:00"},{"id":"9002","title":"HIIT 心率区间控制要点","source":"内部教研","category":"有氧","summary":"最大心率百分比与间歇比设定","chunkCount":0,"publishStatus":0,"indexStatus":3,"indexFailReason":"Embedding 服务连接超时","createTime":"2026-12-01 11:00:00","publishTime":null}]}}
```

**失败分支**：`1002`（非管理员）；`1001`；`1500`。

#### 4.13.2 新增知识库文档

**地址**：`POST /admin/knowledge`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：新增知识库文档，初始置 `indexStatus=0 待索引` 并异步触发切片与向量化。

| 参数名           | 类型              | 必填  | 说明                           |
| ------------- | --------------- | --- | ---------------------------- |
| title         | string          | 是   | 标题，1~200 字符                  |
| category      | string          | 否   | 分类，≤50 字符                    |
| content       | string          | 是   | 正文，1~50000 字符，支持纯文本/Markdown |
| summary       | string          | 否   | 摘要，≤500 字符                   |
| source        | string          | 否   | 来源说明，≤255 字符                 |
| tags          | array\<string\> | 否   | 标签数组，最多 10 个（落库逗号拼接）         |
| publishStatus | integer         | 否   | 初始发布意向：0 未发布（默认）1 索引完成后自动生效  |

返回示例：

```json
{"code":0,"msg":"ok","data":{"id":"1847362910283747902","publishStatus":0,"indexStatus":0,"chunkCount":0,"embeddingTaskId":"task_kb_20261202_001"}}
```

**失败分支**：`1003`（标题重复或正文为空）；`1002`。

> 业务说明：保存后异步执行解析 → 切片 → Embedding → 写入 `knowledge_chunk` 与 Redis `kb:vec:{chunkId}`：执行中置 `indexStatus=1`，成功置 `indexStatus=2` 并清空 `indexFailReason`，异常置 `indexStatus=3` 并记录错误摘要；写 `operation_log(action=KNOWLEDGE_CREATE)`。

#### 4.13.3 编辑知识库文档

**地址**：`PUT /admin/knowledge`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：修改知识库文档；若修改了 `content` 正文，自动重置 `indexStatus=0` 并重新切片建索引。

| 参数名      | 类型              | 必填  | 说明              |
| -------- | --------------- | --- | --------------- |
| id       | string          | 是   | 文档 ID           |
| title    | string          | 否   | 标题              |
| category | string          | 否   | 分类，≤50 字符       |
| content  | string          | 否   | 正文，变更后自动触发重建索引  |
| summary  | string          | 否   | 摘要，≤500 字符      |
| source   | string          | 否   | 来源说明            |
| tags     | array\<string\> | 否   | 标签数组，传空数组清空     |

返回示例：`{"code":0,"msg":"ok","data":{"id":"9001","publishStatus":1,"indexStatus":0,"chunkCount":0,"reindexed":true}}`

**失败分支**：`1003`（文档不存在或标题重复）；`1002`。

> 业务说明：仅修改标题/分类/摘要不重建向量；修改 `content` 时软删旧切片、置 `indexStatus=0` 重新异步构建（构建完成前因 `indexStatus != 2` 暂不参与 RAG 检索）；写 `operation_log(action=KNOWLEDGE_UPDATE)`。

#### 4.13.4 知识库发布上下线

**地址**：`PUT /admin/knowledge/status`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：独立控制知识文档的发布上线（`publishStatus=1`）或下架停用（`publishStatus=0`）。

| 参数名           | 类型      | 必填  | 说明                  |
| ------------- | ------- | --- | ------------------- |
| id            | string  | 是   | 文档 ID               |
| publishStatus | integer | 是   | 0 下架（未发布） / 1 发布上线  |
| reason        | string  | 否   | 变更原因，下架时建议填写        |

返回示例：`{"code":0,"msg":"ok","data":{"id":"9001","publishStatus":1,"indexStatus":2,"publishTime":"2026-12-02 20:20:00","searchable":true}}`

**失败分支**：`1003`（文档不存在，或 `publishStatus=1` 时 `indexStatus != 2` msg「文档尚未完成向量索引，请待索引成功后再发布」）；`1002`。

> 业务说明：发布（`publishStatus=1`）前置强校验 `indexStatus == 2`；下架（`publishStatus=0`）立即停止被 RAG 检索，但保留 `indexStatus=2` 与切片缓存以便一键重新发布；写 `operation_log(action=KNOWLEDGE_STATUS)`。

#### 4.13.5 批量导入知识库

**地址**：`POST /admin/knowledge/import`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`，`Content-Type: multipart/form-data`　**说明**：批量上传 Markdown/TXT 文件或远程 URL 列表导入文档并逐篇异步切片索引。

| 参数名                  | 类型              | 必填  | 说明                                 |
| -------------------- | --------------- | --- | ---------------------------------- |
| file                 | file            | 否   | 单个 .md/.txt 文件，≤10MB；与 urls 二选一    |
| urls                 | array\<string\> | 否   | 远程文档 URL 数组，最多 20 条，仅支持 http/https |
| defaultPublishStatus | integer         | 否   | 导入后发布状态：0 未发布（默认）1 索引完成后自动生效       |
| tag                  | string          | 否   | 统一标签，≤20 字符                        |

返回示例：

```json
{"code":0,"msg":"ok","data":{"batchId":"kb_batch_20261202_01","total":2,"accepted":2,"rejected":0,"tasks":[{"docId":"1847362910283747903","title":"力量训练基础","indexStatus":0},{"docId":"1847362910283747904","title":"科学补水指南","indexStatus":0}]}}
```

**失败分支**：`1003`（未上传文件且未提供 URL，或 URL 超 20 条）；`1502`（非 md/txt 格式）；`1501`（远端抓取失败）。

#### 4.13.6 失败索引重试

**地址**：`POST /admin/knowledge/{id}/retry-index`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：针对索引失败（`indexStatus=3`）或长时间滞留待索引（`indexStatus=0`）的知识文档重新投递异步切片与向量构建任务，不影响 `publishStatus`。

| 参数名 | 类型     | 必填  | 说明            |
| --- | ------ | --- | ------------- |
| id  | string | 是   | 知识文档 ID（路径参数） |

返回示例：

```json
{"code":0,"msg":"ok","data":{"id":"9002","publishStatus":0,"indexStatus":1,"indexFailReason":"","embeddingTaskId":"task_kb_retry_20261202_01"}}
```

**失败分支**：

| 场景        | code | msg                 |
| --------- | ---- | ------------------- |
| 文档不存在     | 1003 | 知识文档不存在             |
| 当前正在索引中   | 1208 | 文档正在建立索引中，请勿重复提交    |
| 当前已是已索引状态 | 1203 | 文档已完成索引，无需重试        |
| 非管理员      | 1002 | 无权限                 |

> 业务说明：使用条件更新 `UPDATE knowledge_doc SET index_status=1, index_fail_reason='' WHERE id=? AND deleted=0 AND index_status IN (0,3)` 防并发重复投递；写 `operation_log(action=KNOWLEDGE_RETRY_INDEX)`。

### 4.14 取消规则（2 个）

#### 4.14.1 取消规则列表

**地址**：`GET /admin/cancel-rule/list`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：查询阶梯取消规则全量配置，按 `hours_before` 降序返回。

无请求参数。

返回示例：

```json
{"code":0,"msg":"ok","data":{"list":[{"id":"6001","name":"开课前24小时及以上免费取消","hoursBefore":24,"feeRatio":0.00,"deductCredits":false,"sort":1,"enabled":true},{"id":"6002","name":"开课前12至24小时取消","hoursBefore":12,"feeRatio":0.30,"deductCredits":false,"sort":2,"enabled":true},{"id":"6003","name":"开课前不足12小时取消","hoursBefore":0,"feeRatio":0.50,"deductCredits":false,"sort":3,"enabled":true}],"updatedAt":"2026-12-01 10:00:00"}}
```

**失败分支**：`1002`（非管理员）；`1001`；`1500`。

> 业务说明：列表按 `hours_before DESC` 返回；匹配时取 `enabled=true AND hours_before <= 距开课小时数` 中 `hours_before` 最大的一条（`sort` 仅用于后台展示顺序，不参与匹配）。`feeRatio` 为扣费比例（0.30 即扣总额 30%，按 `booking.total_amount` 计算并封顶到 `pay_amount`）；收费档（`feeRatio > 0`）次卡订单默认保留原下单扣除的 1 次且不额外扣次（`deductCredits=false`），同时支持管理端按配置化需求开启或调整；历史已生成订单继续适用其 `booking.cancel_rule_snapshot` 快照版本（D5）。

#### 4.14.2 更新取消规则

**地址**：`PUT /admin/cancel-rule`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：批量保存阶梯取消规则（全量覆盖），保存后立即对新的取消请求生效。

| 参数名                   | 类型              | 必填  | 说明                                                |
| --------------------- | --------------- | --- | ------------------------------------------------- |
| rules                 | array\<object\> | 是   | 规则数组，1~10 条，全量覆盖                                  |
| rules[].id            | string          | 否   | 规则 ID；不传表示新增，传了表示更新                               |
| rules[].name          | string          | 是   | 规则名称，≤50 字符                                       |
| rules[].hoursBefore   | integer         | 是   | 距开课小时数，0~168，同一数组内不得重复                            |
| rules[].feeRatio      | number          | 是   | 扣费比例，0~1，两位小数                                     |
| rules[].deductCredits | boolean         | 是   | 该档是否扣 1 次卡（`cancel_rule.deduct_credits`），次卡预约按此判断 |
| rules[].sort          | integer         | 是   | 后台展示顺序，1~10（不参与匹配）                                |
| rules[].enabled       | boolean         | 是   | 是否启用                                              |

返回示例：`{"code":0,"msg":"ok","data":{"saved":3,"enabledCount":3,"effectiveTime":"2026-10-30 20:25:00"}}`

**失败分支**：

| 场景             | code | msg                      |
| -------------- | ---- | ------------------------ |
| rules 为空       | 1003 | 至少保留 1 条取消规则             |
| hoursBefore 重复 | 1003 | 距开课小时数不能重复               |
| 缺少开课前不可取消规则    | 1003 | 必须保留一条 hoursBefore=0 的规则 |
| 扣费比例越界         | 1003 | 扣费比例需在 0~1 之间            |

> 业务说明：保存为全量覆盖（未传的旧规则将被删除或停用），建议前端展示编辑后的完整列表再提交；规则变更只影响保存后的新取消请求，历史订单按下单时的规则快照结算；写 `operation_log(action=CANCEL_RULE_UPDATE)`。接口幂等，相同规则重复保存结果一致。

### 4.15 课程审核（2 个，角色=管理员）

> 管理端课程审核与上下架发布采用**显式解耦**设计（见《数据库表结构设计文档.md》5.15）：仅 `auditStatus=1`（待审核）的课程可审核；**审核通过**仅将 `auditStatus` 置为 `2 已通过`（**保持 `status=0 下架` 不自动上架**），由管理员确认排期准备就绪后调用 `4.3.4 PUT /admin/course/status` 显式上架（置 `status=1` 并记录 `publishTime`），此时同时满足 `status=1 AND auditStatus=2` 方对会员端可见；**审核驳回**必填 `remark`，课程置 `auditStatus=3` 供教练修改后重新提审。

#### 4.15.1 课程审核分页

**地址**：`GET /admin/course/audit/page`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：分页查询课程审核列表，默认只看待审核课程，支持按审核状态、教练与关键词筛选。

| 参数名        | 类型      | 必填  | 说明                                  |
| ---------- | ------- | --- | ----------------------------------- |
| auditStatus | integer | 否   | 审核状态：0 草稿 1 待审核 2 已通过 3 已驳回，默认 1 待审核 |
| coachId    | string  | 否   | 教练 ID，筛选某教练提交的课程                    |
| keyword    | string  | 否   | 课程名模糊搜索，≤50 字符                      |
| type       | integer | 否   | 课程类型 1~7                            |
| page       | integer | 否   | 页码，默认 1                             |
| pageSize   | integer | 否   | 每页条数，默认 10，最大 100                   |

返回示例：

```json
{"code":0,"msg":"ok","data":{"total":1,"pages":1,"records":[{"id":"1847362910283746602","name":"流瑜伽","type":1,"difficulty":1,"durationMinutes":60,"calories":200,"coverUrl":"https://oss.classfit.example.com/course/yoga.jpg","description":"以呼吸串联体式，改善柔韧与体态。","coachId":"1847362910283746401","coachName":"Leo","status":0,"auditStatus":1,"auditRemark":"","submitTime":"2026-10-30 20:00:00","auditTime":null,"publishTime":null,"version":2,"createTime":"2026-10-30 19:30:00"}]}}
```

**失败分支**：`1002`（非管理员）；`1003`（auditStatus 枚举越界）；`1001`；`1500`。

> 分页与筛选：默认 `auditStatus=1`（待审核），按 `submit_time ASC` 排队（先提交先审核）；返回课程字段 + `coachId`/`coachName` + 审核字段；`coachId=0` 的平台课程 `coachName` 为 `null`；`version` 用于审核乐观锁。

#### 4.15.2 课程审核

**地址**：`PUT /admin/course/audit`　**请求头**：`Authorization: Bearer {token}`，角色 `role=2`　**说明**：对单门待审核课程执行审核通过（置 `auditStatus=2`，保持当前 `status` 待管理员独立上架）或驳回（置 `auditStatus=3` 并记录驳回原因）。

| 参数名        | 类型      | 必填  | 说明                                  |
| ---------- | ------- | --- | ----------------------------------- |
| courseId   | string  | 是   | 课程 ID                               |
| auditStatus | integer | 是   | 审核结果：2 已通过 / 3 已驳回（只允许这两个值）         |
| remark     | string  | 否   | 审核意见/驳回原因；`auditStatus=3` 时必填，≤255 字符 |
| version    | integer | 是   | 当前版本号（乐观锁），来自审核分页/课程详情              |

返回示例（通过）：

```json
{"code":0,"msg":"ok","data":{"courseId":"1847362910283746602","auditStatus":2,"status":0,"auditRemark":"内容规范，准予排期上架","auditTime":"2026-10-31 09:00:00","publishTime":null,"version":3}}
```

返回示例（驳回）：

```json
{"code":0,"msg":"ok","data":{"courseId":"1847362910283746602","auditStatus":3,"status":0,"auditRemark":"课程介绍过于简略，请补充课程目标与适合人群","auditTime":"2026-10-31 09:00:00","publishTime":null,"version":3}}
```

**失败分支**：

| 场景            | code | msg                |
| ------------- | ---- | ------------------ |
| 非管理员          | 1002 | 无权限                |
| 课程当前状态非待审核    | 1601 | 当前课程状态不允许审核        |
| 驳回未填原因        | 1003 | 驳回时必须填写审核意见        |
| 审核结果非 2/3     | 1003 | 审核结果不合法            |
| 版本冲突          | 1208 | 系统繁忙，请重试           |
| 课程不存在         | 1003 | 课程不存在              |

> **业务与事务**：仅 `auditStatus=1` 可审核，否则返回 1601；**通过** → `auditStatus=2`、`auditTime=NOW()`、`auditBy=管理员 user.id`（保持 `status=0` 不自动上架，后续由管理员调用 `PUT /admin/course/status` 显式上架后会员端可见）；**驳回** → `auditStatus=3`、`auditRemark`（必填）、`auditTime=NOW()`，课程保持 `status=0`，仅教练本人与管理员可见；两者均写 `course_audit_log`（通过 `action=2`、驳回 `action=3`）与 `operation_log(action=COURSE_AUDIT)`；使用 `version` 乐观锁，成功后 `version+1`，冲突返回 1208；接口按状态机幂等，重复审核返回 1601。

## 五、附录

### 5.1 接口清单速查

> 全量 **122 个接口**（小程序端 **76** + 管理端 **46**），与第三章、第四章一一对应；“鉴权”列中 `公开` 表示无需 token，`会员` 表示 `role=0/1`，`教练` 表示 `role=1`，`管理员` 表示 `role=2`。

**小程序端（76 个）**：

| 序号  | 模块  | 方法     | 路径                               | 鉴权  | 说明               |
| --- | --- | ------ | -------------------------------- | --- | ---------------- |
| 1   | 账号  | POST   | /user/register                   | 公开  | 手机号密码注册          |
| 2   | 账号  | POST   | /user/login                      | 公开  | 手机号密码登录          |
| 3   | 账号  | POST   | /user/wxLogin                    | 公开  | 小程序 code 登录      |
| 4   | 账号  | POST   | /user/bindPhone                  | 会员  | 绑定手机号            |
| 5   | 账号  | POST   | /user/logout                     | 会员  | 退出登录             |
| 6   | 账号  | GET    | /user/info                       | 会员  | 当前用户信息           |
| 7   | 账号  | PUT    | /user/info                       | 会员  | 修改用户资料           |
| 8   | 账号  | POST   | /upload                          | 会员  | 通用文件上传           |
| 9   | 账号  | GET    | /common/time                     | 公开  | 服务器时间            |
| 10  | 账号  | POST   | /subscribe                       | 会员  | 记录订阅消息授权         |
| 11  | 场馆  | GET    | /venue/list                      | 公开  | 场馆列表             |
| 12  | 场馆  | GET    | /venue/{id}                      | 公开  | 场馆详情             |
| 13  | 课程  | GET    | /course/list                     | 公开  | 课程列表             |
| 14  | 课程  | GET    | /course/{id}                     | 公开  | 课程详情             |
| 15  | 课表  | GET    | /schedule/list                   | 公开  | 课表列表             |
| 16  | 课表  | GET    | /schedule/onsale                 | 公开  | 即将开售列表           |
| 17  | 课表  | GET    | /schedule/{id}                   | 公开  | 场次详情             |
| 18  | 课表  | GET    | /schedule/{id}/availability      | 公开  | 场次实时余量           |
| 19  | 约课  | POST   | /booking/preview                 | 会员  | 约课预结算            |
| 20  | 约课  | POST   | /booking                         | 会员  | 提交约课订单           |
| 21  | 约课  | GET    | /booking/my                      | 会员  | 我的预约列表           |
| 22  | 约课  | GET    | /booking/{id}                    | 会员  | 预约详情             |
| 23  | 约课  | POST   | /booking/{id}/cancel             | 会员  | 取消预约             |
| 24  | 约课  | GET    | /booking/{id}/qrcode             | 会员  | 预约核销二维码          |
| 25  | 支付  | POST   | /payment/mock-pay                | 会员  | 模拟支付             |
| 26  | 支付  | GET    | /payment/{orderNo}               | 会员  | 查询支付单            |
| 27  | 候补  | POST   | /waitlist                        | 会员  | 加入候补             |
| 28  | 候补  | GET    | /waitlist/my                     | 会员  | 我的候补列表           |
| 29  | 候补  | GET    | /waitlist/position/{scheduleId}  | 会员  | 查询候补排位           |
| 30  | 候补  | POST   | /waitlist/{id}/confirm           | 会员  | 候补递补确认           |
| 31  | 候补  | DELETE | /waitlist/{id}                   | 会员  | 取消候补             |
| 32  | 卡券  | GET    | /card/list                       | 会员  | 我的会员卡列表          |
| 33  | 卡券  | GET    | /card/{id}                       | 会员  | 会员卡详情            |
| 34  | 卡券  | POST   | /card/purchase                   | 会员  | 购买会员卡            |
| 35  | 卡券  | GET    | /card/deductions                 | 会员  | 扣次流水             |
| 36  | 评价  | POST   | /review                          | 会员  | 提交评价             |
| 37  | 评价  | GET    | /review/list                     | 公开  | 课程/教练评价列表        |
| 38  | 评价  | GET    | /review/my                       | 会员  | 我的评价             |
| 39  | 优惠券 | GET    | /coupon/list                     | 会员  | 可领取优惠券列表         |
| 40  | 优惠券 | POST   | /coupon/receive                  | 会员  | 领取优惠券            |
| 41  | 优惠券 | GET    | /coupon/my                       | 会员  | 我的优惠券            |
| 42  | 优惠券 | GET    | /coupon/usable                   | 会员  | 场次可用优惠券          |
| 43  | 积分  | GET    | /points/balance                  | 会员  | 积分余额             |
| 44  | 积分  | GET    | /points/records                  | 会员  | 积分流水             |
| 45  | 积分  | POST   | /points/sign-in                  | 会员  | 每日签到             |
| 46  | 积分  | GET    | /points/goods                    | 会员  | 积分商品列表           |
| 47  | 积分  | POST   | /points/exchange                 | 会员  | 积分兑换             |
| 48  | 训练  | GET    | /training/calendar               | 会员  | 训练日历             |
| 49  | 训练  | GET    | /training/stats                  | 会员  | 训练统计             |
| 50  | 计划  | GET    | /plan/list                       | 会员  | 我的训练计划列表         |
| 51  | 计划  | GET    | /plan/{id}                       | 会员  | 训练计划详情           |
| 52  | 计划  | POST   | /plan                            | 会员  | 创建训练计划           |
| 53  | 计划  | POST   | /plan/{id}/execute               | 会员  | 执行训练计划           |
| 54  | 计划  | DELETE | /plan/{id}                       | 会员  | 放弃训练计划           |
| 55  | 教练  | GET    | /coach/schedule/today            | 教练  | 教练今日课表           |
| 56  | 教练  | GET    | /coach/schedule/{id}/students    | 教练  | 场次学员名单           |
| 57  | 教练  | POST   | /coach/checkin                   | 教练  | 扫码核销与24h异常补核销    |
| 58  | 拼团  | POST   | /group-buy                       | 会员  | 发起拼团             |
| 59  | 拼团  | POST   | /group-buy/{id}/join             | 会员  | 参团               |
| 60  | 拼团  | GET    | /group-buy/{id}                  | 会员  | 拼团详情             |
| 61  | 拼团  | GET    | /group-buy/my                    | 会员  | 我的拼团             |
| 62  | 拼团  | GET    | /group-buy/schedule/{scheduleId} | 会员  | 场次进行中的拼团         |
| 63  | 消息  | GET    | /notification/list               | 会员  | 消息列表             |
| 64  | 消息  | PUT    | /notification/read               | 会员  | 标记消息已读           |
| 65  | 消息  | GET    | /notification/unread-count       | 会员  | 未读消息数            |
| 66  | AI  | POST   | /chat                            | 会员  | AI 对话（SSE）       |
| 67  | AI  | GET    | /chat/sessions                   | 会员  | 会话列表             |
| 68  | AI  | GET    | /chat/history                    | 会员  | 会话历史             |
| 69  | AI  | DELETE | /chat/session/{sessionId}        | 会员  | 删除会话             |
| 70  | AI  | WS     | /ws/chat                         | 会员  | 小程序 WebSocket 对话 |
| 71  | 教练  | GET    | /coach/course/page               | 教练  | 我的课程分页           |
| 72  | 教练  | GET    | /coach/course/{id}               | 教练  | 教练课程详情           |
| 73  | 教练  | POST   | /coach/course                    | 教练  | 新建课程草稿           |
| 74  | 教练  | PUT    | /coach/course                    | 教练  | 编辑课程草稿           |
| 75  | 教练  | POST   | /coach/course/{id}/submit        | 教练  | 提交课程审核           |
| 76  | 教练  | POST   | /coach/course/{id}/withdraw      | 教练  | 撤回课程审核           |

**管理端（46 个）**：

| 序号  | 模块   | 方法   | 路径                           | 鉴权  | 说明       |
| --- | ---- | ---- | ---------------------------- | --- | -------- |
| 77  | 登录   | POST | /admin/login                 | 公开  | 管理员登录    |
| 78  | 登录   | GET  | /admin/info                  | 管理员 | 管理员信息    |
| 79  | 登录   | POST | /admin/logout                | 管理员 | 管理员退出    |
| 80  | 场馆   | GET  | /admin/venue/page            | 管理员 | 场馆分页     |
| 81  | 场馆   | POST | /admin/venue                 | 管理员 | 新增场馆     |
| 82  | 场馆   | PUT  | /admin/venue                 | 管理员 | 编辑场馆     |
| 83  | 场馆   | PUT  | /admin/venue/status          | 管理员 | 场馆营业状态   |
| 84  | 课程   | GET  | /admin/course/page           | 管理员 | 课程分页     |
| 85  | 课程   | POST | /admin/course                | 管理员 | 新增课程     |
| 86  | 课程   | PUT  | /admin/course                | 管理员 | 编辑课程     |
| 87  | 课程   | PUT  | /admin/course/status         | 管理员 | 课程上下架    |
| 88  | 教练   | GET  | /admin/coach/page            | 管理员 | 教练分页     |
| 89  | 教练   | POST | /admin/coach                 | 管理员 | 新增教练     |
| 90  | 教练   | PUT  | /admin/coach                 | 管理员 | 编辑教练     |
| 91  | 教练   | PUT  | /admin/coach/status          | 管理员 | 教练在岗状态   |
| 92  | 场次   | GET  | /admin/schedule/page         | 管理员 | 场次分页     |
| 93  | 场次   | POST | /admin/schedule              | 管理员 | 新增场次     |
| 94  | 场次   | PUT  | /admin/schedule              | 管理员 | 编辑场次     |
| 95  | 场次   | PUT  | /admin/schedule/status       | 管理员 | 场次状态变更   |
| 96  | 预约   | GET  | /admin/booking/page          | 管理员 | 预约分页     |
| 97  | 预约   | GET  | /admin/booking/{id}          | 管理员 | 预约详情     |
| 98  | 退款   | POST | /admin/booking/{id}/refund   | 管理员 | 售后退款     |
| 99  | 评价   | GET  | /admin/review/page           | 管理员 | 评价分页     |
| 100 | 评价   | PUT  | /admin/review/status         | 管理员 | 评价审核     |
| 101 | 优惠券  | GET  | /admin/coupon/page           | 管理员 | 优惠券分页    |
| 102 | 优惠券  | POST | /admin/coupon                | 管理员 | 新增优惠券    |
| 103 | 优惠券  | PUT  | /admin/coupon/status         | 管理员 | 优惠券发放状态  |
| 104 | 积分商品 | GET  | /admin/points-goods/page     | 管理员 | 积分商品分页   |
| 105 | 积分商品 | POST | /admin/points-goods          | 管理员 | 新增积分商品   |
| 106 | 积分商品 | PUT  | /admin/points-goods          | 管理员 | 编辑积分商品   |
| 107 | 会员   | GET  | /admin/user/page             | 管理员 | 会员分页     |
| 108 | 会员   | PUT  | /admin/user/status           | 管理员 | 会员状态管理   |
| 109 | 看板   | GET  | /admin/dashboard/summary     | 管理员 | 看板总览     |
| 110 | 看板   | GET  | /admin/dashboard/trend       | 管理员 | 经营趋势     |
| 111 | 看板   | GET  | /admin/dashboard/top-courses | 管理员 | 热门课程 TOP |
| 112 | 风控   | GET  | /admin/risk/list             | 管理员 | 风控日志列表   |
| 113 | 知识库  | GET  | /admin/knowledge/page        | 管理员 | 知识库分页    |
| 114 | 知识库  | POST | /admin/knowledge             | 管理员 | 新增知识库文档  |
| 115 | 知识库  | PUT  | /admin/knowledge             | 管理员 | 编辑知识库文档  |
| 116 | 知识库  | PUT  | /admin/knowledge/status            | 管理员 | 知识库发布上下线 |
| 117 | 知识库  | POST | /admin/knowledge/import            | 管理员 | 批量导入知识库  |
| 118 | 知识库  | POST | /admin/knowledge/{id}/retry-index  | 管理员 | 失败索引重试   |
| 119 | 取消规则 | GET  | /admin/cancel-rule/list            | 管理员 | 取消规则列表   |
| 120 | 取消规则 | PUT  | /admin/cancel-rule                 | 管理员 | 更新取消规则   |
| 121 | 课程   | GET  | /admin/course/audit/page           | 管理员 | 课程审核分页   |
| 122 | 课程   | PUT  | /admin/course/audit                | 管理员 | 课程审核     |

### 5.2 枚举取值对照

> 与数据库文档字典完全一致，前端下拉文案由前端硬编码；后端返回 integer 值。`null` 表示未设置。

| 枚举     | 字段                          | 取值                                                              |
| ------ | --------------------------- | --------------------------------------------------------------- |
| 用户角色   | user.role                   | 0 会员 1 教练 2 管理员                                                 |
| 性别     | gender                      | 0 未知 1 男 2 女                                                    |
| 用户状态   | user.status                 | 0 禁用 1 正常                                                       |
| 教练状态   | coach.status                | 0 停用 1 在岗                                                       |
| 场馆状态   | venue.status                | 0 停业 1 营业                                                       |
| 课程类型   | course.type                 | 1 瑜伽 2 搏击 3 舞蹈 4 力量 5 单车 6 普拉提 7 其他                             |
| 课程难度   | course.difficulty           | 1 入门 2 进阶 3 高级                                                  |
| 课程状态   | course.status               | 0 下架 1 上架                                                       |
| 课程审核状态 | course.audit_status         | 0 草稿 1 待审核 2 已通过 3 已驳回（会员可见条件：`status=1` 且 `auditStatus=2`）      |
| 场次状态   | course_schedule.status      | 0 未开售 1 可约 2 已约满 3 已结束 4 已取消                                    |
| 预约状态   | booking.status              | 0 待支付 1 已确认 2 已取消 3 已完成 4 已爽约 5 退款中（D3现金退款正式终态） 6 已退款（模拟落账变体） |
| 取消来源   | booking.cancel_source       | 1 用户 2 系统 3 管理员                                                 |
| 取消责任类型 | booking.liability_type      | 0 用户常规取消 1 教练取消免责 2 课程下架免责 3 不可抗力免责（D6 免责 0%）                   |
| 核销类型   | booking.checkin_type        | 1 常规核销（±30m） 2 异常补核销（常规截止后 24h 内，必填原因，D8）                        |
| 候补状态   | waitlist.status             | 0 候补中 1 已递补 2 已取消 3 已过期                                         |
| 会员卡类型  | membership_card.type        | 1 次卡 2 月卡 3 年卡                                                  |
| 会员卡状态  | membership_card.status      | 0 未生效 1 可用 2 已用完 3 已过期 4 已退款                                    |
| 扣费流水类型 | deduction_record.type       | 1 扣次 2 退次 3 扣费 4 退款 5 冻结惩罚 6 购卡入账                               |
| 支付业务类型 | payment_order.biz_type      | 1 购卡 2 约课补差 3 拼团                                                |
| 支付渠道   | payment_order.channel       | 1 模拟支付 2 微信支付（预留）                                               |
| 支付单状态  | payment_order.status        | 0 待支付 1 已支付 2 已关闭 3 已退款                                         |
| 退款单状态  | refund_record.status        | 0 处理中 1 成功 2 失败                                                 |
| 优惠券类型  | coupon.type                 | 1 满减 2 折扣 3 次卡立减                                                |
| 优惠券状态  | coupon.status               | 0 停止发放 1 发放中                                                    |
| 用户券状态  | user_coupon.status          | 0 未使用 1 已使用 2 已过期                                               |
| 积分流水类型 | points_record.type          | 1 约课获得 2 签到获得 3 兑换消耗 4 过期扣减 5 管理员调整 6 退款回退                      |
| 积分商品状态 | points_goods.status         | 0 下架 1 上架                                                       |
| 积分兑换状态 | points_exchange.status      | 0 处理中 1 成功 2 失败                                                 |
| 评价状态   | review.status               | 0 待审核 1 已发布 2 已隐藏                                               |
| 消息类型   | notification.type           | 1 开课提醒 2 候补递补 3 取消结果 4 系统通知 5 预约成功 6 退款结果                       |
| 订阅授权状态 | user_subscribe.status       | 0 拒绝/已消费 1 同意                                                   |
| 训练计划状态 | training_plan.status        | 0 草稿 1 执行中 2 已完成 3 已放弃                                          |
| 训练计划来源 | training_plan.source        | 1 Agent 生成 2 手动创建                                               |
| 计划项状态  | training_plan_item.status   | 0 待执行 1 已约课 2 已完成 3 已跳过                                         |
| 拼团状态   | group_buy.status            | 0 拼团中 1 已成团 2 失败已退款                                             |
| 拼团成员状态 | group_buy_member.status     | 0 待成团 1 已成团 2 已退出 3 已退款                                         |
| 风控等级   | risk_log.level              | 1 观察 2 限流 3 拉黑                                                  |
| 知识库发布态 | knowledge_doc.publish_status | 0 未发布/已下架 1 已发布（与 `index_status=2` 共同决定 RAG 可检索性）               |
| 知识库索引态 | knowledge_doc.index_status   | 0 待索引 1 索引中 2 已索引 3 索引失败（支持 `retry-index` 重试）                    |
| 发件箱状态  | mq_outbox.status            | 0 待发送 1 已发送 2 失败                                                |
| 下单来源   | booking.source              | 1 小程序 2 Web 3 AI会话推荐引流（请求层传 `miniapp`/`web`/`agent` 字符串，映射见 3.4.2） |
| 操作人角色  | operation_log.operator_role | 0 会员 1 教练 2 管理员                                                 |

### 5.3 联调注意事项

1. **鉴权与 1001**：除公开接口外，所有请求必须携带 `Authorization: Bearer {token}`。token 失效返回业务码 `1001`（HTTP 仍 200）；小程序端静默重登一次后重放原请求，管理端直接跳登录页。禁止按 HTTP 401 判断登录态。
2. **HTTP 200 + code**：所有业务响应 HTTP 状态码均为 200，前端必须以 `code` 判断成功与否；`msg` 仅用于展示，禁止用 `msg` 做逻辑分支。
3. **ID 字符串**：19 位雪花 ID 一律按字符串处理；`JSON.parse` 后保持 string，禁止 `Number(id)`、禁止用 `==` 与数字比较。路径参数同样以字符串拼接。
4. **时间与倒计时**：时间格式 `yyyy-MM-dd HH:mm:ss`、日期 `yyyy-MM-dd`、月份 `yyyy-MM`。开售倒计时以 `GET /common/time` 的 `timestamp` 为准，每 30 秒校准；本地时钟偏差超过 30 秒时以服务端为准。倒计时结束只代表可点击，最终以 1206/1207 校验为准。
5. **分页**：统一 `page/pageSize` → `data.{total,pages,records}`，默认每页 10、最大 100。列表请求封装只写一套；筛选参数为空串时前端不传，避免后端把 `""` 当条件。
6. **幂等**：`POST /booking`、`/payment/mock-pay`、`/coupon/receive`、`/group-buy`、`/group-buy/{id}/join`、`/admin/booking/{id}/refund` 必须带 `Idempotency-Key`（UUID v4）。网络超时重试时复用同一个 key，禁止重新生成；收到 1203 视为已成功，刷新列表而不是重复提交。
7. **库存与超卖**：余量以 `GET /schedule/{id}/availability` 与 `remain` 为准；下单返回 1201 引导候补，返回 1208 指数退避重试（≤3 次）。前端本地库存只做展示，不得据此拦截请求。
8. **模拟支付**：平台不接真实微信资金流，`channel=1` 即完成支付；前端不得引导用户进行真实微信支付。联调失败分支时传 `mockResult=fail`，后端返回 1404。
9. **候补递补**：递补后 `expireAt` 为 10 分钟窗口，前端展示倒计时并在归零后关闭确认入口；超时确认返回 1303，不补偿。同一场次重复加入候补返回 1301，前端跳候补详情而非报错。
10. **评价一单一评**：仅 `booking.status=3` 可评价，重复评价返回 1203；提交后 `status=0` 待审核，前端展示“审核中”，审核通过后才出现在公开列表。
11. **SSE / WebSocket**：`POST /chat` 使用 `fetch` 流式读取，逐帧按 `\n\n` 解析，`event:` 与 `data:` 成对处理；禁止用 `EventSource`（无法带 token）。小程序优先使用 `WS /ws/chat`（`wss://`），票据 5 分钟有效且一次性；断线重连后用 `GET /chat/history` 补齐。
12. **订阅消息**：`POST /subscribe` 只记录授权结果，真正的订阅消息由后端在开课提醒、候补递补、退款结果时下发；微信一次性订阅授权用尽后需用户再次点击授权，前端在关键操作后主动调用 `wx.requestSubscribeMessage` 并上报。
13. **管理端权限**：`/admin/*` 需要 `role=2`，越权返回 1002；管理端 token 有效期 8 小时，过期跳登录页。所有写操作后端会写 `operation_log`，前端提交原因字段（退款/下架/审核）不可为空。
14. **错误兜底**：`1500` 展示统一兜底文案并带 `X-Request-Id` 上报；`1501` 展示降级提示（AI 切基础检索、地图隐藏距离）；`1502` 提示格式/大小限制并允许重选文件。
15. **课程审核与上下架解耦**：会员端仅可见 `status=1` **且** `auditStatus=2` 的课程与课表；管理端审核通过（`4.15.2`）仅置 `auditStatus=2`，不自动置 `status=1`，须由管理员调用 `4.3.4 PUT /admin/course/status` 显式上架并写入 `publishTime`；驳回必填 `remark`；审核中不可编辑（`1601`）但可撤回；全链路带 `version` 乐观锁（冲突返 `1208`）。
16. **支付截止时间**：普通约课首次支付使用下单响应的 `expireTime`，继续支付及刷新使用 3.5.2 返回的当前值（落库 `booking.pay_expire_time`），前端不自行按 `createTime + 15min` 或场次开课时间推算；倒计时归零后仅收起支付入口，最终以 `POST /payment/mock-pay` 的 `1404` 或支付单 `status=2` 为准。场次改期不会延长已下单订单的截止时间，仅当改期把开课时间提前时才可能收紧，前端按 3.5.2 返回的最新 `expireTime` 刷新倒计时。

### 5.4 Mock 数据约定

**Apifox 目录结构**（与章节一一对应）：

```text
ClassFit API
├── 01 会员端：3.1 账号与通用 ~ 3.17 教练课程管理，共 17 个模块目录（3.16 SSE/WS 用文档示例，不做静态 Mock）
└── 02 管理端：4.1 管理员登录 ~ 4.15 课程审核，共 15 个模块目录
```

**公共约定**：

1. Mock 环境 Base URL 使用 Apifox 生成的地址；请求头加 `X-Mock: 1` 触发 Mock，联调真实环境时移除。
2. 所有 Mock 响应必须包裹 `{"code":0,"msg":"ok","data":...}`；分页响应必须含 `total/pages/records`。
3. 时间字段使用固定样例值，避免使用 `{{now}}` 导致格式漂移；日期示例统一 `2026-10-30` / `2026-10-30 19:30:00`。
4. ID 统一使用下表的样例值，跨接口保持同一实体同一 ID，便于串联调试。

**样例 ID 映射**：

| 实体                | 样例 ID               | 实体               | 样例 ID               |
| ----------------- | ------------------- | ---------------- | ------------------- |
| 用户 userId         | 1847362910283746305 | 教练 coachId       | 1847362910283746401 |
| 场馆 venueId        | 1847362910283746501 | 课程 courseId      | 1847362910283746601 |
| 场次 scheduleId     | 1847362910283746701 | 预约 bookingId     | 1847362910283746801 |
| 约课订单号             | B20261030193000001  | 支付单号             | P20261030193000001  |
| 退款单号              | R20261030210500001  | 用户券 userCouponId | 1847362910283747001 |
| 券模板 couponId      | 1847362910283746901 | 会员卡 cardId       | 1847362910283747101 |
| 候补 waitlistId     | 1847362910283747201 | 评价 reviewId      | 1847362910283747301 |
| 计划 planId         | 1847362910283747401 | 拼团 groupBuyId    | 1847362910283747501 |
| 消息 notificationId | 1847362910283747601 | 积分商品 goodsId     | 1847362910283747701 |
| 兑换单 exchangeId    | 1847362910283747801 | 知识文档 docId       | 1847362910283747901 |
| 核销码 checkinCode   | CF8K2M9Q            | 会话 sessionId     | sess_8f2c1a7e9b     |

**成功样例**（约课下单）：

```json
{"code":0,"msg":"ok","data":{"bookingId":"1847362910283746801","orderNo":"B20261030193000001","status":0,"totalAmount":49.00,"discountAmount":20.00,"payAmount":29.00,"couponDiscount":20.00,"deductCredits":0,"needPay":true,"paymentOrderNo":"P20261030193000001","expireTime":"2026-10-30 19:45:00","remain":5,"scheduleId":"1847362910283746701"}}
```

**课程审核样例**（待审核 / 已通过 / 已驳回 三门课程，用于 3.17、4.3、4.15）：

```json
{"code":0,"msg":"ok","data":{"total":3,"pages":1,"records":[{"id":"1847362910283746601","name":"燃脂搏击","coachId":"1847362910283746401","coachName":"Leo","auditStatus":2,"auditRemark":"","publishTime":"2026-10-28 15:30:00","status":1,"version":3},{"id":"1847362910283746602","name":"流瑜伽","coachId":"1847362910283746401","coachName":"Leo","auditStatus":1,"auditRemark":"","submitTime":"2026-10-30 20:00:00","status":0,"version":2},{"id":"1847362910283746603","name":"力量塑形","coachId":"1847362910283746401","coachName":"Leo","auditStatus":3,"auditRemark":"课程介绍过于简略，请补充课程目标与适合人群","auditTime":"2026-10-30 21:00:00","status":0,"version":2}]}}
```

**失败样例**（每个模块至少配置一条，Apifox 中以“示例”方式保存）：

| 场景     | 响应示例                                                                        |
| ------ | --------------------------------------------------------------------------- |
| 未登录    | `{"code":1001,"msg":"登录已过期，请重新登录","data":null}`                             |
| 越权     | `{"code":1002,"msg":"无权访问该资源","data":null}`                                 |
| 参数错误   | `{"code":1003,"msg":"参数校验失败：scheduleId 不能为空","data":null}`                  |
| 约满     | `{"code":1201,"msg":"该场次已约满，可加入候补","data":{"remain":0,"waitlistCount":12}}` |
| 重复下单   | `{"code":1203,"msg":"您已预约该场次，请勿重复下单","data":null}`                          |
| 未开售    | `{"code":1206,"msg":"该场次将于 2026-10-30 20:00:00 开售","data":null}`            |
| 乐观锁冲突  | `{"code":1208,"msg":"系统繁忙，请重试","data":null}`                                |
| 递补超时   | `{"code":1303,"msg":"递补确认已超时，名额已顺延","data":null}`                           |
| 券不可用   | `{"code":1401,"msg":"未满 99 元，该券不可用","data":null}`                           |
| 缓存穿透兜底 | `{"code":1501,"msg":"第三方服务异常，已降级","data":null}`                             |
| 课程状态不允许 | `{"code":1601,"msg":"当前课程状态不允许编辑","data":null}`                            |
| 课程未通过审核 | `{"code":1602,"msg":"课程审核通过后方可上架","data":null}`                            |
| 非本人课程   | `{"code":1603,"msg":"无权操作该课程","data":null}`                                |

**Mock 自检清单**：

1. 122 个接口在 Apifox 中全部存在，路径与方法与 5.1 完全一致，无多余、无缺失。
2. 每个接口至少有 1 条成功样例；写接口至少 1 条失败样例；列表接口样例含 2 条以上 `records`。
3. 每条样例 JSON 可被 `JSON.parse` 通过，ID 均为字符串，时间为文档格式。
4. 管理端接口样例请求头带 `Authorization`，Mock 规则中校验缺失时返回 1001。
5. 变更接口时先更新本文档与 5.1，再更新 Apifox，保持“文档—Mock—代码”三方一致。

### 5.5 预留扩展说明（不纳入当前 122 接口开发范围）

> 以下 7 项属于低频运维/售后辅助能力，数据库表结构与索引均已预留支撑，但**不纳入当前 122 个正式接口的前后端开发范围**；前后端 AI 均无需自行扩写以下路由，保持 122 个接口契约严格封闭。

| 编号  | 缺口          | 数据库依据                                                                    | 影响                                                          | 建议补齐方式                                                      |
| --- | ----------- | ------------------------------------------------------------------------ | ----------------------------------------------------------- | ----------------------------------------------------------- |
| G1  | 拼团成员退出      | 5.10 第 5 条：`status=0` 成员可退出（置 2、释放库存、关单/退款）；`group_buy_member.quit_time` | 用户参团后无法在 App 内退出，只能联系客服                                     | `DELETE /group-buy/{id}/join`                               |
| G2  | 管理员积分调整     | 5.8 第 1 条：`type=5` 管理员调整，必须写备注与操作日志；`points_record` 已含该枚举                | 积分补偿只能改库，无审计入口                                              | `POST /admin/user/{id}/points-adjust`                       |
| G3  | 会员卡管理端查询与退款 | 5.4 第 6 条“购卡退款（管理员操作，`membership_card.status 1→4`）”；5.7 第 4 条整卡退款        | 购卡退款无对外入口，只能改状态                                             | `GET /admin/card/page`、`POST /admin/card/{id}/refund`       |
| G4  | 用户侧退款单查询    | `refund_record` 的 `idx_user_status (user_id, status)` 即为“用户退款进度查询”而建     | 用户只能通过 `GET /payment/{orderNo}` 间接看到 `refundAmount`，看不到失败原因 | `GET /refund/my`、`GET /refund/{refundNo}`                   |
| G5  | 我的积分兑换记录    | 4.17 `idx_user_time (user_id, create_time)` 注明服务于“我的兑换记录”                | 兑换后无法回查兑换单与发放的券                                             | `GET /points/exchanges`                                     |
| G6  | 风控黑名单维护     | 5.11 第 5 条：管理员可将设备/IP 加入 Redis 黑名单并写 `operation_log`                     | 只有 `GET /admin/risk/list` 可查不可处置                            | `POST /admin/risk/blacklist`、`DELETE /admin/risk/blacklist` |
| G7  | 训练计划单项跳过    | 4.22 / 6.31：明细 `status=3 已跳过` 由“用户主动跳过”触发                                | 现有 `DELETE /plan/{id}` 只能整体放弃，无法跳过某一天                       | `PUT /plan/{planId}/item/{itemId}/skip`                     |

> 上述缺口不影响当前基线主链路（浏览 → 约课 → 支付 → 核销 → 评价 → 退款）闭环，仅影响运营与售后补偿类操作；对应表结构与索引已就位，补齐接口不需要 DDL 变更。
