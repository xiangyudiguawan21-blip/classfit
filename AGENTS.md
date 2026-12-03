# AGENTS.md — ClassFit 前端项目 Codex 持久开发规范

> 本文件供 Codex 在 `D:\Projects\classfit` 仓库内自动加载并长期遵守。任何新会话都必须严格遵循以下契约与红线。

---

## 一、项目结构与唯一事实源

- **代码目录**：
  - `miniprogram/`：微信小程序端（**会员端 `role=0` + 教练工作台 `role=1` 共用同一小程序**，按登录用户角色分流入口）。
  - `admin-web/`（若同仓维护 Web 管理后台）：Vue 3 + TypeScript + Vite + Pinia + Element Plus（管理员 `role=2`）。
- **唯一权威契约文档**（位于 `D:\StudyMaterial\软件工程\健身管理\前后端开发基线\`，如已复制到本仓 `docs/` 则以本仓最新同步版为准）：
  1. `API接口文档.md`（122 个接口：小程序端 76 个 + 管理端 46 个，唯一接口路径、入参、响应、错误码与枚举标准）。
  2. `AI协同前后端开发指南与注意事项.md`（双机协同与业务红线）。
- **严禁读取旧档**：禁止参考任何 `v2.0` 历史文档或旧 SQL，避免字段漂移。

---

## 二、不可违背的前端编码与联调红线

1. **两台电脑跨机联调 + 离线 Mock（严禁写死 `localhost`）**：
   - 后端运行在队友的另一台电脑上，**严禁在业务代码里写死 `http://localhost:8080`**。
   - `miniprogram/` 必须通过 `miniprogram/config/env.js` 统一管理 `BASE_URL`（如 `http://<后端IP>:8080`，**无 `/api` 前缀**）、`WS_URL`（`ws://<后端IP>:8080/ws/chat`）与 `USE_MOCK` 开关；后端未开机时支持 Mock 独立开发，联调时仅改 `env.js` 即可直连。
   - 若维护 `admin-web/`，Vite 代理目标从 `.env.local`（加入 `.gitignore`）的 `VITE_API_TARGET` 读取，代理 `/dev-api` 时必须 `rewrite: p => p.replace(/^\/dev-api/, '')`。
2. **HTTP 200 + 业务码 `code` 拦截**：
   - 后端所有业务成功与业务异常均返回 **HTTP 200** + `{"code": 0或四位错误码, "msg": "...", "data": ...}`。
   - 请求封装必须按 `res.data.code === 0` 判成功；`code === 1001` 触发重登/静默刷新 Token；`code === 1002` 提示无权限并拦截；严禁仅按 HTTP 401 判过期，严禁用 `msg` 文本写 `if/else`。
3. **19 位雪花 ID 全局字符串化**：
   - 所有 `id`、`userId`、`scheduleId`、`bookingId`、`cardId`、`userCouponId`、`groupBuyId`、`waitlistId` 等一律按 `string` 存储、传参与 `===` 比较，严禁调用 `Number(id)` 或 `parseInt(id)`。
4. **强制幂等键 `Idempotency-Key`**：
   - 调用以下接口时 Header 必须带 `Idempotency-Key: <uuid-v4>`：`POST /booking`、`POST /payment/mock-pay`、`POST /coupon/receive`、`POST /waitlist/{id}/confirm`、`POST /group-buy`、`POST /group-buy/{id}/join`、`POST /admin/booking/{id}/refund`、`POST /plan`（传入 `draftId` 确认 AI 草稿时）。
   - 同一次用户提交因超时重试必须复用同一个 UUID；重新发起新操作时再生成新 UUID。
5. **已与后端对齐的最新接口口径（防止旧记忆误写）**：
   - 课程管理 `4.3.1 / 4.3.2 / 4.3.3` **无 `price` 字段**（价格统一在排课场次 `course_schedule.price`）。
   - 场馆状态 `4.2.4` 无乐观锁 `version`、不返回 `1208`。
   - `POST /booking` 的 `source` 传字符串 `"miniapp" | "web" | "agent"`（传 `"agent"` 时必传 `agentSessionId`）。
   - 列表筛选框为空时**不要传空字符串 `""`**，直接省略该 query 参数。
6. **核心业务交互约束（D1–D9）**：
   - **倒计时以服务端为准**：定期调 `GET /common/time` 校准偏移；普通待支付倒计时以服务端返回 `expireTime` 为准；**拼团详情页必须独立展示活动截止 `expireTime` 与个人支付截止 `payExpireTime` 两个倒计时**，严禁合并。
   - **教练核销与 24h 补核销（D8）**：常规窗口 `[startTime-30m, startTime+30m]`（`checkinType=1`），补核销窗口 `(startTime+30m, startTime+30m+24h]`（`checkinType=2`，弹窗强制填写非空 `reason`）；预约详情需回显 `checkinType / checkinReason / checkinBy / cancelRuleSnapshot / liabilityType`。
   - **AI 助手与训练计划草稿（D9）**：小程序优先对接 `WS /ws/chat`（或 `enableChunked` 流式解析 `POST /chat`），处理 `tool_call / tool_result / answer / plan / done / error` 六类事件；收到 `event: plan` 渲染 30 分钟草稿卡片（含 `draftId`、`expireAt`、`items`），点击「确认采用」调 `POST /plan` 传 `{ draftId }` 落库，点击「暂不采用」仅关闭卡片；放弃计划 `DELETE /plan/{id}` 不取消已有预约。

---

## 三、开发节奏与每批次自检要求

- 严格按 `STATUS.md` 中的 **Batch 0 → Batch 1 → Batch 2 → Batch 3** 分批开发，不要一次跨越多个 Batch 盲写。
- 每个 Batch 完成后必须：
  1. 执行静态检查/编译构建（确保无语法、类型、路径引用错误）；
  2. 更新 `STATUS.md` 对应勾选状态；
  3. 简要列出本批次新增/修改的页面与已对接的接口清单，等待开发者确认后再进入下一批次。

---

## 四、Git 分支开发、自检合并与双端推送规范

1. **禁止直接在 `main` 上写代码（分支开发）**：
   - 开始每个 Batch 或独立功能前，先从最新 `main` 切出前端开发分支（如 `feat/mp-batch0`、`feat/mp-batch1`、`feat/mp-booking`），所有开发与小步提交均在该分支进行。
2. **分支内小步提交（自动执行）**：
   - 每完成一个独立功能点（如请求封装、登录页、单个业务模块）并确认无语法/编译错误后，立即在当前开发分支执行 `git status`（确认无 `.env.local`、`node_modules/`、`dist/` 或密钥）→ `git add` → `git commit -m "<type>(miniprogram): <简明中文说明>"`（`type` 取 `feat` / `fix` / `chore` / `refactor` / `docs`）。
3. **合并到 `main` 前强制自检（全过才允许合并）**：
   - 合并前必须在当前分支完成以下自检：
     1. 编译/静态检查零报错（无语法、类型、路径引用错误）；
     2. 核对 `API接口文档.md`，确认路由无 `/api` 前缀、雪花 ID 全为 `string`、强制幂等键与最新口径（课程无 `price` 等）均无偏差；
     3. 拉取最新 `main`（`git fetch origin`），确保无未处理冲突；若遇冲突必须先汇报开发者确认，禁止私自 `--ours`/`--theirs` 整文件覆盖。
   - **全部自检通过后**，再切回 `main` 合并分支（`git checkout main && git merge --no-ff <分支名>`），严禁把未通过自检的半成品合入 `main`。
4. **双仓库同步推送策略**：
   - 本仓库同时绑定 `origin`（Gitee）和 `github`（GitHub）。合并到 `main` 并经开发者确认（或已授权自动推送）后，依次推送两个远端，严禁强推 `main`：
     - `git push origin main`
     - `git push github main`
5. **目录隔离**：前端开发仅修改 `miniprogram/`（及前端配置、`STATUS.md`），严禁改动后端队友的目录。



