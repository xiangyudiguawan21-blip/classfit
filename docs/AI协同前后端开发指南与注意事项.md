# 约课健身 ClassFit｜前后端双 AI 协同开发指南与注意事项

> **适用场景**：2 人团队分处**两台不同电脑**各自独立开发（1 人负责前端：微信小程序会员端/教练端 + Vue 3 Web 管理后台；1 人负责后端：Java 17 + Spring Boot 3.5 + MySQL 8.0 + Redis 7），**各自驱动本机 AI 编码助手从零新库并行开发**。
> **核心原则**：两个 AI 运行在两台互不相通的电脑上，**契约文档同步 + 可配置联调地址**就是生命线。两台电脑必须先同步同一份 `前后端开发基线/` 目录，且禁止任一方私自让 AI 更改接口路径、字段名或枚举值。

---

## 一、交付包文件清单与「喂给各自 AI」的标准姿势

### 1.1 本目录（`前后端开发基线/`）四件套定位

| 文件名                                               | 内容说明                                                                                  | 后端 AI 必读 | 前端 AI 必读    |
| ------------------------------------------------- | ------------------------------------------------------------------------------------- |:--------:|:-----------:|
| `classfit_init.sql`                               | **唯一全新单库初始化脚本**（含建库、30 张表完整 MySQL 8.0 DDL、`CHECK` 约束、`STORED` 生成列及开箱即用联调种子数据）         | **是**    | 否（无需占用上下文）  |
| `数据库表结构设计文档.md`                                   | **30 张表结构、全局并发锁序（`L1→L6`）、`D1–D9` 事务规则与 42 组字典枚举权威说明**（与 `classfit_init.sql` 100% 同源） | **是**    | 按需查阅第 6 章枚举 |
| `API接口文档.md`                                      | **122 个接口完整契约**（小程序端 76 个 + 管理端 46 个，含路径、Header、入参、JSON 响应样例、错误码、SSE/WS 帧格式）          | **是**    | **是**       |
| `AI协同前后端开发指南与注意事项.md` | **本文档**：双 AI 启动提示词、十大防踩坑红线、联调端口/代理/幂等约定与 4 阶段并行推进表                                    | **是**    | **是**       |

### 1.2 两台电脑的分发与投喂边界（防止上下文污染与双端漂移）

> **开工前先把文件同步到两台电脑**：由于前后端在两台电脑开发，建议将整个 `前后端开发基线/` 文件夹直接打包发给队友，或统一提交到共享 Git 仓库的 `docs/baseline/` 目录；**后续若确实需要修改某个字段/接口，必须两人确认后先改文档、发给对方同步，再让各自 AI 改代码**，严禁单边私改！

1. **后端电脑（喂给后端 AI）**：
   - 必喂：本目录下全部 **4 个文件**；
   - 可选参考：遇到复杂状态机或架构分层（如 `AgentToolPort` 隔离、Lua CAS 库存对账）时，可补充查阅 `实验7附件/软件详细设计说明.docx`。
2. **前端电脑（喂给前端 AI）**：
   - 必喂：`API接口文档.md` + `AI协同前后端开发指南与注意事项.md` + `用户界面设计/` 下的页面原型与交互说明（不需要传 SQL 文件）。
3. **绝对禁止喂给开发 AI 的文件（避坑红线）**：
   - **严禁投喂** `用户界面设计/0_原始材料/API接口文档v2.0.md` 与 `数据库表结构设计文档v2.0.md`（那是早期历史归档原件，缺少补核销、拼团双时钟、规则快照、知识库四态索引等字段，喂进去会导致 AI 写错字段名和接口逻辑！）；
   - **严禁投喂** `实验7附件/classfit_schema.sql`（该文件为前序课程实验静态归档件，实际建库请唯一使用本目录的 **`classfit_init.sql`**）。

---

## 二、直接复制给各自 AI 的「首轮启动提示词（Kickoff Prompts）」

### 2.1 复制给【后端 AI】的首轮提示词

```markdown
你现在负责开发「约课健身 ClassFit」后端系统（全新单库从零构建）。
技术栈固定为：Java 17 + Spring Boot 3.5.x + MyBatis-Plus 3.5.x + MySQL 8.0 + Redis 7（Redisson / StringRedisTemplate）+ JWT。

请先完整阅读工作区 `前后端开发基线/` 目录下的以下 4 份唯一权威契约：
1. `AI协同前后端开发指南与注意事项.md`（十大联调铁律与分批计划）
2. `classfit_init.sql`（已导入本地 MySQL 8.0 的唯一表结构与种子数据）
3. `数据库表结构设计文档.md`（30 张表约束、5.1~5.15 事务并发规则、42 组枚举）
4. `API接口文档.md`（全量 122 个接口路径、参数、返回结构与错误码）

全局硬性编码红线（任何模块不得违背）：
1. 路由零前缀与跨机监听：`server.port=8080`、`server.address=0.0.0.0`、`context-path=/`，严禁擅自给接口加 `/api` 前缀；CORS 必须配置 `allowedOriginPatterns("*")`（支持队友电脑局域网 IP / 穿透域名访问，严禁写死 `localhost`）并放行 `Authorization, Content-Type, Accept, X-Device-Id, Idempotency-Key, X-Request-Id, X-Mock`。
2. 响应与错误码：所有业务成功与业务失败一律返回 HTTP 200 + `{"code": 0或四位错误码, "msg": "...", "data": ...}`；枚举值严格返回整数。
3. 雪花 ID 字符串化：所有实体主键使用 MyBatis-Plus `IdType.ASSIGN_ID`（严禁用 AUTO）；Jackson 全局配置将 `Long` / `BigInteger` 序列化为 JSON String（注意分页包装类 `total`/`pages` 保持数值型 JSON Number 以对齐接口文档示例）。
4. STORED 生成列保护：`booking.active_flag`、`waitlist.active_flag`、`knowledge_chunk.active_flag` 在实体类中必须标注 `@TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)`，严禁在 INSERT/UPDATE SQL 中包含这三列。
5. 时钟可测性：全局注册 `java.time.Clock` Bean，所有开售、待支付截止、候补锁位、核销窗口、拼团双时钟判定一律使用 `LocalDateTime.now(clock)`，禁止硬编码 `LocalDateTime.now()`。
6. 启动自举器 `DataInitializer`：实现 `ApplicationRunner`，启动时自动将 `user` 表中值为 `'BCRYPT_INIT_ClassFit@123'` 的初始密码加密替换为 `BCryptPasswordEncoder.encode("ClassFit@123")`，并按 `capacity - booked_count - activeHold - groupLocked` 预热未来可约场次的 `schedule:stock:{id}` 与限量券 `coupon:stock:{id}`。
7. 严格遵守表结构与 122 个接口定义：禁止私自增删改数据库字段、禁止私自更改 JSON 字段名或新增未定义接口。

请先按 Batch 0 输出项目模块结构设计并实现基础底座（统一返回体、全局异常、Jackson 配置、JWT 角色拦截器、CORS、Clock、幂等键切面、`DataInitializer`、登录与 `/common/time` 接口），完成后等我确认再进入下一批次。
```

### 2.2 复制给【前端 AI · 微信小程序端（会员 + 教练共用）】的首轮提示词

```markdown
你现在负责开发「约课健身 ClassFit」微信小程序端（同一小程序按登录用户 `role` 区分会员端 `role=0` 与教练工作台 `role=1`）。

请严格以 `前后端开发基线/API接口文档.md` 和 `AI协同前后端开发指南与注意事项.md` 作为唯一接口契约，结合 `用户界面设计/` 下的页面规范进行开发。

前端硬性联调红线（任何页面不得违背）：
1. 可配置 Base URL 与离线 Mock 开关（两台电脑开发必备）：**严禁在业务代码里写死 `http://localhost:8080`**！统一抽离到 `config/env.js`（同时提供 `BASE_URL` 与 `WS_URL`，且**无 `/api` 前缀**，如 `http://192.168.x.x:8080` 或内网穿透域名）并支持 `USE_MOCK` 开关——后端队友未开机时可先用本地 Mock 独立画页面，联调时只需修改 `env.js` 中的后端电脑地址即可直连。
2. HTTP 200 + 业务码拦截：后端所有业务错误均返回 HTTP 200，必须根据 `res.data.code === 0` 判断成功；当 `code === 1001` 时触发登录态失效处理，当 `code === 1002` 时提示无权限并回退，严禁只根据 HTTP 401 判断登录过期，严禁用 `msg` 文本做 `if/else` 分支。
3. 19 位雪花 ID 字符串铁律：所有 `id`、`scheduleId`、`bookingId`、`cardId`、`userCouponId` 等全部按 `string` 存储、传参与 `===` 比较，严禁调用 `Number(id)` 或 `parseInt(id)`（会丢失精度导致查不到单！）。
4. 幂等键 `Idempotency-Key`：调用 `POST /booking`、`POST /payment/mock-pay`、`POST /coupon/receive`、`POST /waitlist/{id}/confirm`、`POST /group-buy`、`POST /group-buy/{id}/join`、`POST /plan`（含 `draftId` 确认模式）时，Header 必须携带 `Idempotency-Key: <uuid-v4>`；同一次点击因网络超时重试时必须复用同一个 UUID，用户重新发起新操作时才生成新 UUID。
5. 服务端时钟与双倒计时：进入页面定期通过 `GET /common/time` 校准本地时钟偏移；普通待支付倒计时以服务端返回的 `expireTime` 为准；拼团详情页必须独立展示活动截止 `expireTime` 与个人支付截止 `payExpireTime` 两个倒计时，严禁混用。
6. AI 对话与草稿确认（D9）：优先对接 `WS /ws/chat`（或 `enableChunked` 流式解析 `POST /chat`），处理 `tool_call / tool_result / answer / plan / done / error` 六类事件；收到 `event: plan` 时渲染草稿预览卡片（含 `draftId` 与 30 分钟 `expireAt`），用户点击「确认采用」时调用 `POST /plan` 传入 `{ draftId }` 正式建表，点击「暂不采用」仅关闭卡片。

请先按 Batch 0 搭建小程序工程骨架、全局请求封装（自动注入 `Authorization`、`X-Device-Id`、`Idempotency-Key`）、时间校准工具、登录/角色分流与 TabBar 骨架，完成后告诉我进入业务页面开发。
```

### 2.3 复制给【前端 AI · Vue 3 Web 管理后台】的首轮提示词

```markdown
你现在负责开发「约课健身 ClassFit」Web 管理后台（Vue 3 + TypeScript + Vite + Pinia + Element Plus，面向管理员 `role=2`）。

请严格以 `前后端开发基线/API接口文档.md`（第四章 `/admin/*` 共 46 个接口及第五章枚举）和 `AI协同前后端开发指南与注意事项.md` 作为唯一接口契约。

管理端硬性联调红线：
1. Vite 代理前缀剥离与可配置后端地址（两台电脑开发必备）：后端真实路径无 `/api` 前缀（例如登录就是 `POST /admin/login`）。`vite.config.ts` 中 `/dev-api` 代理目标必须读取环境变量 `VITE_API_TARGET`（写在 `.env.development` / `.env.local` 中，如 `http://192.168.x.x:8080` 或内网穿透地址，**严禁写死 `localhost:8080`**），且必须配置 `rewrite: (path) => path.replace(/^\/dev-api/, '')` 与 `changeOrigin: true`。同时支持前端独立开发阶段按需开启本地 Mock，联调时切换环境变量即可直连后端电脑。
2. HTTP 200 + `code` 与 19 位 ID 字符串：Axios 响应拦截器按 `data.code === 0` 判成功，`code === 1001` 清空 Token 跳登录页；所有雪花 ID 在 TS 类型中一律声明为 `string`，严禁转 `number`。
3. 乐观锁 `version` 必传：编辑场次（`PUT /admin/schedule`）、变更场次状态（`PUT /admin/schedule/status`）、编辑课程（`PUT /admin/course`）与课程审核（`PUT /admin/course/audit`）时，必须原样回传列表/详情返回的 `version` 字段；若收到 `1208` 提示管理员刷新页面重试。
4. 课程审核与上下架两步解耦：管理员在 `PUT /admin/course/audit` 审核通过仅将 `auditStatus` 置为 `2 已通过`（此时 `status` 仍为 `0 下架`），界面需引导或提供独立「上架」按钮调用 `PUT /admin/course/status`（置 `status=1`）后会员端才可见；审核驳回时 `remark` 必填。
5. 知识库双状态与失败重试：知识库列表与操作严格区分 `publishStatus`（`0` 未发布/下架、`1` 已发布）与 `indexStatus`（`0` 待索引、`1` 索引中、`2` 已索引、`3` 索引失败 + `indexFailReason`）；仅 `indexStatus === 2` 允许点击发布；当 `indexStatus === 3` 时展示失败原因并提供「重试索引」按钮调用 `POST /admin/knowledge/{id}/retry-index`。
6. 售后退款幂等：`POST /admin/booking/{id}/refund` 必须携带 `Idempotency-Key` 请求头且 `reason` 必填；预约详情抽屉完整展示核销类型 `checkinType`（常规/补核销）、补核销原因 `checkinReason`、取消规则快照 `cancelRuleSnapshot` 与免责类型 `liabilityType`。

请先按 Batch 0 搭建管理后台工程、Vite 代理、Axios 拦截器、路由权限守卫与登录页，完成后向我汇报。
```

---

## 三、前后端双 AI 零偏差「十大技术铁律」（联调避坑核心）

### 铁律 1：跨机联调地址配置 + 路由零 `/api` 前缀 + 跨域（CORS）全放行

- **后端电脑**：
  - `application.yml` 配置 `server.port: 8080`、`server.address: 0.0.0.0`，**不要配 `servlet.context-path: /api`**！Controller 路径严格写成 `@PostMapping("/booking")`、`@PostMapping("/admin/login")`。
  - **Windows 防火墙放行 8080 端口**（同一局域网/宿舍 Wi-Fi 下直接把 `ipconfig` 查到的局域网 IP `http://192.168.x.x:8080` 发给前端队友；若两台电脑不在同一局域网，后端电脑开启 cpolar / ngrok / frp 等内网穿透把公网转发地址发给前端队友）。
  - **后端 CORS 配置**：全局 `CorsFilter` 必须允许：
    - `AllowedOriginPatterns`: `*`（严禁写死 `localhost:5173`，否则前端队友从另一台电脑 IP 访问必报跨域）
    - `AllowedMethods`: `GET, POST, PUT, DELETE, OPTIONS`
    - `AllowedHeaders`: `Authorization, Content-Type, Accept, X-Device-Id, Idempotency-Key, X-Request-Id, X-Mock`
- **前端电脑**：
  - **严禁写死 `http://localhost:8080`**（那是前端自己的电脑，上面没跑后端！）。
  - 小程序端在 `config/env.js` 中配置 `BASE_URL = 'http://<后端队友IP>:8080'` 与 `WS_URL = 'ws://<后端队友IP>:8080/ws/chat'`（微信开发者工具勾选「不校验合法域名、web-view、TLS 版本以及 HTTPS 证书」）；
  - Vue 3 管理后台在 `.env.local`（加入 `.gitignore`，避免覆盖队友配置）中配置 `VITE_API_TARGET=http://<后端队友IP>:8080`，并在 `vite.config.ts` 的 `/dev-api` 代理中 `rewrite` 去掉 `/dev-api`！

### 铁律 2：统一响应结构与数值类型边界（防止 `Long -> String` 误伤分页）

- 外层固定：`{"code": 0, "msg": "ok", "data": ...}`，业务报错 HTTP 状态码**仍然是 200**。
- **后端 Jackson 序列化细节（极易踩坑）**：
  - 将 `Long.class` / `Long.TYPE` 序列化为 `String`，确保所有 19 位雪花 ID（`id`, `userId`, `scheduleId`, `bookingId`, `checkinBy` 等）输出为字符串 `"1847362910283746801"`；
  - **注意分页包装类 `PageResult<T>`**：《API接口文档.md》中分页对象 `{"total": 12, "pages": 2, "records": [...]}` 的 `total` 和 `pages` 是 JSON 数字！因此后端 `PageResult` 中的 `total` 与 `pages` 建议定义为 `Integer`（或单独加 `@JsonFormat(shape = JsonFormat.Shape.NUMBER)`），避免被全局 `Long -> String` 变成 `"12"` 导致 Element Plus `el-pagination` 组件类型告警！

### 铁律 3：MySQL 8.0 `STORED` 生成列严禁写入

数据库中以下 **3 张表的 `active_flag` 列**是 `GENERATED ALWAYS AS (...) STORED` 生成列，用于实现“仅活跃记录占用唯一索引，取消/软删后可重新约同场次”：

1. `booking.active_flag`（`deleted = 0 AND status IN (0, 1)` 时为 `1`，否则 `NULL`）

2. `waitlist.active_flag`（`deleted = 0 AND status IN (0, 1) AND converted_booking_id IS NULL` 时为 `1`，否则 `NULL`）

3. `knowledge_chunk.active_flag`（`deleted = 0` 时为 `1`，否则 `NULL`）
- **后端 AI 必做**：在这 3 个 Entity 中要么不声明 `activeFlag` 属性，要么加上 `@TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)`。一旦 MyBatis-Plus 把 `active_flag` 拼进 `INSERT` 或 `UPDATE`，MySQL 8.0 会立刻抛错 `Error 3105`！

### 铁律 4：新库一键启动联调账号与 `DataInitializer` 约定

导入 `classfit_init.sql` 后，库内自带 3 个全角色联调账号、2 家营业场馆、3 门已审核上架课程、3 个不同状态场次（`5001` 可约余量 16、`5002` 满额可候补、`5003` 未开售）、确认版 3 档取消规则、3 类优惠券、1 张 10 次会员卡与 1 篇已索引知识文档：

| 角色             | 登录手机号         | 初始明文密码         | `user.id` | 关联档案 / 初始资产                                           |
| -------------- | ------------- | -------------- | --------- | ----------------------------------------------------- |
| 平台管理员（Web 管理端） | `13800000001` | `ClassFit@123` | `"1001"`  | `role=2`，可登录 `/admin/login`                           |
| 在岗教练（小程序教练端）   | `13800000002` | `ClassFit@123` | `"1002"`  | `role=1`，关联 `coach.id="4001"`（排课 5001/5002/5003 授课教练） |
| 普通会员（小程序会员端）   | `13800000003` | `ClassFit@123` | `"1003"`  | `role=0`，积分 `300`，持可用 10 次卡 `card.id="1101"`          |

- **后端 AI 必做**：SQL 中密码列初始值为 `'BCRYPT_INIT_ClassFit@123'`。后端在 `DataInitializer` 启动时检查 `password LIKE 'BCRYPT_INIT_%'`，自动截取 `'ClassFit@123'` 用项目的 `BCryptPasswordEncoder` 加密后 `UPDATE` 回库，并同步初始化 Redis 库存键 `schedule:stock:5001 = 16`、`schedule:stock:5002 = 0`、`coupon:stock:7001 = 1000`、`coupon:stock:7002 = 500`、`coupon:stock:7003 = 200`。这样前后端启动后**零手工改库即可直接登录联调**！

### 铁律 5：强制幂等键 `Idempotency-Key` 接口清单

以下写接口前端**必须**在请求头传 `Idempotency-Key`（UUID v4），后端缺失该头时直接返回 `code=1003`：

1. `POST /booking`（提交约课）
2. `POST /payment/mock-pay`（模拟支付）
3. `POST /coupon/receive`（领券）
4. `POST /waitlist/{id}/confirm`（候补递补转正确认）
5. `POST /group-buy`（发起拼团）
6. `POST /group-buy/{id}/join`（参与拼团）
7. `POST /admin/booking/{id}/refund`（管理端售后退款）
8. `POST /plan`（当传入 `draftId` 确认 AI 训练计划草稿时强制携带）

### 铁律 6：四大核心时间截止公式（前后端展示与后端事务守卫完全对齐）

全部以**服务端时钟 `Clock`** 为准，事务内状态更新必须先校验截止时间：

| 业务场景                     | 唯一计算公式                                                                                                                                                                            | 超时处理动作与竞态守卫                                                                                    |
| ------------------------ | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------- |
| **1. 普通待支付订单截止**         | `payExpireAt = MIN(createTime + 15min, schedule.startTime)`                                                                                                                       | `mock-pay` 与超时关单定时任务在事务内竞争 `booking.status = 0` 行锁/条件更新，确保只发生一次合法状态迁移（关单或已确认二选一）               |
| **2. 候补递补锁位截止**          | `expireAt = MIN(notifiedAt + 10min, schedule.startTime)`                                                                                                                          | `now >= schedule.startTime` 时不再触发新递补；`status=1` 且未转正期间允许用户调 `DELETE /waitlist/{id}` 主动放弃并顺延下一位 |
| **3. 拼团双独立时钟（D2）**       | 活动截止：`expireTime = MIN(createTime + 2h, startTime - 30min)`<br>个人支付：`payExpireTime = MIN(joinedAt + 15min, expireTime, startTime)`                                                | 两个时钟独立计时、严禁合并！个人支付超时仅淘汰该成员（团长超时则散团）；活动截止时尚未成团则已付成员全退（置 `3`）、未付成员直接关单（置 `2`）                    |
| **4. 常规核销、补核销与爽约结算（D8）** | 常规窗口：`[startTime - 30min, startTime + 30min]`（`checkinType=1`）<br>补核销窗口：`(startTime + 30min, startTime + 30min + 24h]`（`checkinType=2`）<br>爽约结算触发：`now > startTime + 30min + 24h` | 等待补核销的 24h 内未核销订单保持 `status=1`，**严禁提前判爽约扣信用分**；窗口届满后爽约任务与补核销通过 `WHERE id=? AND status=1` 互斥推进  |

### 铁律 7：高并发容量守恒不等式与全局加锁顺序（`L1 → L6`）

- **Redis 与 MySQL 职责定位**：Redis `schedule:stock:{id}` 仅作高频快速过滤层，**MySQL 事务内锁定 `course_schedule`（`L1`）后的统一容量检查才是防超卖最终依据**。
- **跨通道统一容量不等式**（普通约课、候补锁位、拼团预占共用同一池子）：
  $$\text{booked\_count} + \text{activeHold} + \text{groupLocked} < \text{capacity}$$
  其中：
  - `activeHold` = 该场次 `waitlist` 中 `deleted=0 AND status=1 AND converted_booking_id IS NULL AND expire_at > NOW()` 的记录数；
  - `groupLocked` = 该场次进行中拼团（`group_buy.status=0 AND expire_time > NOW()`）下 `group_buy_member.status=0` 的预锁成员数。
- **固定锁顺序防死锁**：任何涉及多表的事务必须严格按 **`L1(course_schedule) → L2(group_buy) → L3(waitlist) → L4(booking) → L5(payment_order) → L6(membership_card / user_coupon / user)`** 顺序加锁，严禁逆序加锁。
- **5 分钟库存对账**：仅在无活跃在途锁且连续两个周期偏差相同时，用 Lua CAS（`if redis.call('GET', KEYS[1]) == ARGV[1] then redis.call('SET', KEYS[1], ARGV[2])`）校准缓存并写 `operation_log`，严禁直接 `SET` 覆盖。

### 铁律 8：取消阶梯、次卡、原路退回与权限红线（`D3–D7`）

1. **三档现金违约金比例（D4）**：距开课 **≥24h：`0%`**；**12h≤距开课<24h：`30%`**；**未开课且<12h：`50%`**；开课后不可取消（`1405`）/爽约 `100%`；**平台责任免责（`liabilityType ∈ {1,2,3}`）：一律 `0%`**。
2. **次卡与优惠券规则（D5）**：
   - 免费档（`0%`）或平台免责档：次卡返还原扣除的 **1 整次**（写 `deduction_record.type=2`）；未过期优惠券原路退回 `status=0`。
   - 收费档（`30%` / `50%`）：次卡订单**默认保留原下单扣除的 1 次，不退次也不额外多扣次**（同时兼容按快照 `deduct_credits` 配置读取）；优惠券视为已消费不退回。
   - **快照隔离**：下单时将当前启用规则写入 `booking.cancel_rule_snapshot`，后续取消结算优先读取该单快照，管理员修改新规则不影响历史已下订单。
3. **现金退款终态（D3）**：只要存在现金应退金额（`refundAmount > 0`），生成 `refund_record(status=0)` 并将 `booking.status` 置为 **`5 退款中`** 作为取消接口的正式返回状态（纯卡次或 0 元退费直接置 **`2 已取消`**）。
4. **取消与补核销权限（D7 / D8）**：
   - 取消仅限会员本人或同门店主管/店长/管理员操作（普通前台越权返 `1002`）；
   - 补核销仅限**本场次排课在岗教练本人**操作，必填非空 `reason`，且**严禁教练核销自己作为会员预约的订单**（`booking.user_id == token.userId` 返 `1002`）。

### 铁律 9：课程审核、知识库四态与 AI 边界（`D9`）

1. **课程审核与上架解耦**：教练新建草稿（`auditStatus=0, status=0`）→ 提交审核（`auditStatus=1`）→ 管理员审核通过（**仅置 `auditStatus=2`，保持 `status=0` 不自动上架**）→ 管理员显式调用 `PUT /admin/course/status` 上架（置 `status=1`）。会员端查询课程与课表必须同时过滤 `course.status = 1 AND course.audit_status = 2`。
2. **知识库双字段**：数据库与 API 统一使用 `publishStatus`（`0/1`）+ `indexStatus`（`0`待索引 / `1`索引中 / `2`已索引 / `3`索引失败）+ `indexFailReason`（**不存在旧单字段 `status`**）。RAG 检索必须同时满足 `publish_status = 1 AND index_status = 2`。
3. **AI 助手严格隔离（D9）**：
   - AI 仅可调用 5 个只读工具 + `build_plan_draft`（生成 30 分钟 TTL Redis 草稿 `ai:draft:{userId}:{draftId}`）；
   - **AI 严禁直接创建预约、取消预约、加入候补或直接写 `training_plan` 表**；
   - 用户放弃训练计划（`DELETE /plan/{id}`）仅把计划置 `3 已放弃`，**严禁联动取消任何已生成的 `booking` 或 `waitlist`**！

### 铁律 10：入参格式与特殊转换约定

- `POST /booking` 的 `source` 字段：前端传字符串 `"miniapp"` / `"web"` / `"agent"`，后端在 Controller 入参层转为 `1 / 2 / 3` 存入 `booking.source`（传 `"agent"` 时必传 `agentSessionId`）。
- 时间格式：全局统一字符串 `"yyyy-MM-dd HH:mm:ss"`（日期 `"yyyy-MM-dd"`，月份 `"yyyy-MM"`），时区固定 `Asia/Shanghai`。
- 列表空筛选：前端筛选框为空时**不要传空字符串 `""`**（直接省略该 query 参数或传 `undefined`），后端查询条件统一使用 `StringUtils.hasText(...)` 判空。

---

## 四、2 人双 AI 并行开发分批推进与联调打勾表

建议前后端按以下 **4 个批次（Batch 0 ~ Batch 3）** 同步给各自 AI 下达开发指令，每完成一个批次会合联调一次（比一次性让 AI 生成几万行代码再联调成功率高 10 倍）：

### 环境准备（第 0 步 · 两台电脑分别准备）

- **仅后端电脑需要**：
  - [ ] 安装并启动 **MySQL 8.0+**（确认 `SELECT VERSION();` ≥ `8.0`）与 **Redis 7**。
  - [ ] 执行 `mysql -u root -p < 前后端开发基线/classfit_init.sql`，确认 `USE classfit; SHOW TABLES;` 输出 **30 张表**，`SELECT COUNT(*) FROM cancel_rule;` 输出 **3 条**。
  - [ ] 放行本机 Windows 防火墙 `8080` 端口（或启动内网穿透工具），把联调地址 `http://<后端IP或穿透域名>:8080` 发给前端队友。
- **仅前端电脑需要（无需安装 MySQL / Redis / Java）**：
  - [ ] 接收同一份 `前后端开发基线/` 文件夹，安装 Node.js 18+ 与微信开发者工具。
  - [ ] 在 `.env.local` / `config/env.js` 中填入后端队友提供的联调地址（平时后端未开机时开启本地 Mock 独立画页面，约定时间段直连后端电脑联调）。

### Batch 0：工程底座与三角色鉴权跑通

- **后端 AI 任务**：Maven 工程、统一返回体 `Result<T>`、错误码枚举、Jackson `Long->String`、MyBatis-Plus 分页与乐观锁插件、`Clock` Bean、CORS、JWT 过滤器、幂等键切面、`DataInitializer`、账号通用接口（`3.1.1~3.1.10`）与管理员登录接口（`4.1.1~4.1.3`）。
- **前端 AI 任务**：小程序端与 Vue 3 管理端脚手架、请求拦截器（`code===0/1001/1002`、`Idempotency-Key`）、时间校准、登录页与角色布局骨架。
- **会合联调验收点**：
  - [ ] 用 `13800000001 / ClassFit@123` 成功登录 Web 管理后台；
  - [ ] 用 `13800000003 / ClassFit@123`（会员）和 `13800000002 / ClassFit@123`（教练）成功登录小程序并正确展示对应角色工作台；
  - [ ] `GET /common/time` 返回正确时间戳，响应中所有 ID 均为双引号字符串。

### Batch 1：P0 核心交易闭环（浏览排课 → 抢课支付 → 核销/补核销 → 阶梯取消退款）

- **后端 AI 任务**：场馆/课程/教练/排课 CRUD 与公开查询（`3.2~3.3`, `4.2~4.5`）、预结算与抢课落单（`3.4.1~3.4.4`, `3.4.6`）、模拟支付（`3.5`）、教练工作台与常规/24h补核销（`3.13`）、阶梯取消与管理端售后退款（`3.4.5`, `4.6`, `4.14`）。
- **前端 AI 任务**：会员端首页/课表/详情/预结算确认页/模拟收银台/我的预约详情与核销码页；教练端今日课表/学员名单/扫码与补核销弹窗；管理端场馆/教练/排课/预约售后/取消规则页。
- **会合联调验收点**：
  - [ ] 会员预约场次 `5001`（分别测次卡 `1101` 免支付直通 `status=1`，以及现金支付生成 `expireTime = MIN(createTime+15m, startTime)` 后调 `mock-pay` 转 `status=1`）；
  - [ ] 教练登录查看 `5001` 学员名单，验证常规核销（`checkinType=1`）、补核销未填原因拦截（`1003`）、补核销成功（`checkinType=2` 且详情回显原因）、教练核销自己订单拦截（`1002`）；
  - [ ] 验证 `<24h` 收费取消生成 `refund_record(status=0)` 且订单置 `status=5 退款中`，次卡收费档保留原扣 1 次不额外扣次。

### Batch 2：P1 候补流转、课程提审解耦、卡券评价与定时任务

- **后端 AI 任务**：候补入队/10m 递补确认/锁位期主动退出（`3.6`）、教练课程草稿/提审/撤回与管理端审核/独立上下架（`3.17`, `4.15`）、会员卡购买与优惠券领取（`3.7`, `3.9`, `4.8`）、课后评价与审核（`3.8`, `4.7`）、消息通知与 `mq_outbox` 投递（`3.15`）、5 大定时任务（开售预热、待支付关单、候补锁位超时顺延、`24h` 窗口后爽约结算、`5min` Lua CAS 库存对账）及经营看板/风控/会员管理（`4.10~4.12`）。
- **前端 AI 任务**：会员端候补列表与 10m 递补确认弹窗、购卡中心、领券中心、评价页、消息中心；教练端我的课程与提审页；管理端课程审核台、评价审核、优惠券、会员管理、数据看板与风控日志页。
- **会合联调验收点**：
  - [ ] 对满额场次 `5002` 加入候补，模拟名额释放后收到递补锁位通知，验证锁位期内确认转正与主动放弃顺延；
  - [ ] 教练新建课程并提审 → 管理员审核通过（确认 `auditStatus=2` 但 `status=0` 会员端仍不可见）→ 管理员点击上架（`status=1`）后会员端立即可见。

### Batch 3：P2 拼团双时钟、积分计划、知识库四态与 AI 助手

- **后端 AI 任务**：拼团发起/参团/先付后团成团/双时钟超时回收（`3.14`）、积分签到兑换与训练日历统计（`3.10~3.11`, `4.9`）、训练计划管理（`3.12`）、知识库管理与失败索引重试（`4.13.1~4.13.6`）、AI 对话 SSE/WS + `AgentToolPort` 白名单工具 + `build_plan_draft` 30m 草稿缓存（`3.16`）。
- **前端 AI 任务**：会员端拼团开团/分享参团页（双倒计时）、积分商城与签到页、训练日历与训练计划页、AI 助手对话页（流式气泡 + 草稿确认卡片）；管理端积分商品页、知识库管理页（四态徽标 + 重试索引按钮）。
- **会合联调验收点**：
  - [ ] 2 人拼团验证：第 2 人参团未支付时团状态保持 `0 拼团中`；第 2 人完成 `mock-pay` 后自动成团（`status=1`）并生成双人正式 `booking`；
  - [ ] 知识库验证：`indexStatus=3` 时展示失败原因，点击「重试索引」调 `POST /admin/knowledge/{id}/retry-index` 恢复为 `2 已索引` 后发布；
  - [ ] AI 助手验证：提问拉伸知识返回 `9001` 来源引用；让 AI 生成一周计划弹出 `event: plan` 草稿卡片，点击「确认采用」调 `POST /plan` 落库，放弃计划不取消已有预约。

---

## 五、常见联调报错速查表（出问题先查这里）

| 联调现象                                               | 99% 的根因                                                                                     | 解决方式（责任方）                                                                                                      |
| -------------------------------------------------- | ------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------- |
| 前端请求报 `ERR_CONNECTION_REFUSED` 或一直超时               | 前端电脑仍连着 `http://localhost:8080`，或后端电脑 Windows 防火墙拦住了 8080 端口 / 两人不在同一局域网                    | **双端排查**：前端检查 `.env.local`/`env.js` 是否填了后端电脑 IP；后端在浏览器/命令行测通后放行 8080 防火墙入站规则（异地则改用内网穿透）                        |
| 管理后台所有请求报 `404 Not Found`                          | 请求路径多了 `/api` 或 `/dev-api` 前缀（如发成了 `/api/admin/login`）                                      | **前端**：检查 Vite `proxy.rewrite` 是否剥离了前缀                                                                         |
| 浏览器 Console 报 `CORS policy: ... is not allowed`    | 后端 CORS `AllowedOriginPatterns` 写死了 `localhost`、漏配自定义头，或 Spring Security 拦截了 `OPTIONS` 预检请求 | **后端**：放行 `OPTIONS` 请求，配置 `AllowedOriginPatterns("*")` 并在 `AllowedHeaders` 中加入 `Idempotency-Key`、`X-Device-Id` |
| 列表能刷出来，一点详情/取消就报“记录不存在（1003）”                      | 19 位雪花 ID 被转成了 JS `Number`，末三位变成 `000`                                                      | **双端排查**：打开 Network 看响应原始文本 ID 是否有双引号（无引号改后端 Jackson；有引号改前端代码去掉 `Number()`）                                    |
| 下单或加入候补时报数据库 500（日志含 `active_flag` / `Error 3105`） | MyBatis-Plus 尝试往 `STORED` 生成列写入值                                                            | **后端**：在 `Booking`、`Waitlist`、`KnowledgeChunk` 实体的 `activeFlag` 上加 `FieldStrategy.NEVER`                       |
| 初始演示账号 `13800000001` 登录报“手机号或密码错误”                 | `DataInitializer` 未执行或未把 `'BCRYPT_INIT_ClassFit@123'` 加密回写                                  | **后端**：检查启动日志确认 `DataInitializer` 已对初始账号执行 `BCryptPasswordEncoder.encode("ClassFit@123")`                      |
| 知识库页面报字段 `undefined` 或筛选无效                         | 前端或后端误用了旧版 `status` 字段而非新库 `publishStatus` + `indexStatus`                                  | **双端核对**：统一对齐《API接口文档.md》4.13 节的 `publishStatus` 与 `indexStatus`                                               |
