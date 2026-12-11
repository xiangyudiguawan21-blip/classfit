# ClassFit Web 管理后台

Web Batch 0 包含管理员登录（ADM-P001）与概览看板（ADM-P002）。接口按已发布提交 `cf522e2` 的 API 文档第 4.1、4.11 节实现。

## 本机开发

需要 Node.js 20.19+（20.x）或 22.12+。在本文件所在目录运行以下 PowerShell 命令。

```powershell
npm ci
if (!(Test-Path .env.local)) { Copy-Item .env.example .env.local }
npm run dev
```

打开 [http://localhost:5173](http://localhost:5173)。`.env.local` 默认使用以下配置，可在联调时把目标改为后端电脑地址。修改配置后重启 Vite。

```dotenv
VITE_API_TARGET=http://127.0.0.1:8080
VITE_USE_MOCK=false
```

浏览器请求 `/dev-api/admin/…`，开发代理剥离 `/dev-api` 后转发到 `/admin/…`。`.env.local` 由仓库忽略。

使用本机已初始化的真实后端时，登录手机号为 `13800000001`，密码使用[项目进度中的联调初始密码](../STATUS.md)。

## Mock 验收

在 `.env.local` 设置 `VITE_USE_MOCK=true` 后重启 Vite。登录和看板均标记「Mock 模式」。管理员示例账号为 `18800000001`，模拟无权限账号为 `18800000002`，Mock 密码为 `MockFit123`。今天提供示例总览，选择其他日期显示零值。排行固定展示近 30 天的示例数据，刷新页面会通过 Mock 接口重新校验会话，重启 Mock 服务会使已有 Mock 会话失效。

## 页面与接口

| 页面 | 接口 |
| --- | --- |
| ADM-P001 管理登录 | `POST /admin/login`、`GET /admin/info`、`POST /admin/logout` |
| ADM-P002 概览看板 | `GET /admin/dashboard/summary?date=YYYY-MM-DD`、`GET /admin/dashboard/top-courses?days=30&limit=10&sortBy=booking` |

总览按上海时区下的场次开课日期查询，排行周期独立。管理员资料和功能权限取自 `GET /admin/info`。拼团区显示总览返回的进行中数量。课程审核与独立上架列入 Web Batch 1。

## 检查与构建

```powershell
npm run typecheck
npm run build
git diff --check
```

生产文件生成在 `dist/`。配置静态服务器将前端路由回退到 `index.html`，并在同一站点转发 `/admin/*` 到后端。生产构建请求 `/admin/*`，Mock 仅在 Vite 开发服务中可用。

## Web Batch 1 验收

| 页面 | 浏览器入口 | 接口 |
| --- | --- | --- |
| ADM-P006 课程审核 | `/courses/audit` | `GET /admin/course/audit/page`、`PUT /admin/course/audit` |
| ADM-P005 课程管理 | `/courses` | `GET /admin/course/page`、`PUT /admin/course/status` |

从本说明所在目录运行 `npm run dev -- --port 5181`。真实模式使用 `.env.local` 中的 `VITE_USE_MOCK=false`。管理员、教练及会员账号见[联调初始账号](../STATUS.md)。需要离线验收时启用 Mock，可在独立 PowerShell 会话执行以下命令，端口 5182 与真实模式分开。

```powershell
$env:VITE_USE_MOCK = 'true'
npm run dev -- --port 5182
```

### 逐步验收

1. 用教练账号进入小程序「课程」，保存草稿并提交审核。也可使用已提审的本机专用记录 `2131328167147008002`（名称 `Web Batch 1 待验课程 1211-180007`，无排课）。后续步骤使用同一课程 ID。
2. 用会员账号进入小程序「课程库」，按测试课程名称搜索，预期无匹配。用管理员打开课程审核，默认「待审核」，搜索该名称核对 ID、审核状态、上架状态与当前版本。
3. 在审核弹窗选择「驳回」，仅输入空白时应提示填写原因。填写原因后确认。切换「已驳回」并查询，核对原因。教练重新打开课程详情，查看原因，修改并保存后再次提审。
4. 在审核页切回「待审核」，通过同一门课程。在课程管理查询该课程，应显示「已通过」「未上架」。会员课程库仍无匹配。
5. 在课程管理确认「上架」。用会员账号重新查询课程库，确认同一课程出现。
6. 在课程管理确认「下架」，核对受影响场次数及刷新后的「未上架」状态。用会员账号重新查询课程库，确认该课程消失。无排课的验收课程预期返回 0 个受影响场次。
7. Mock 模式可使用课程「体能进阶」测试审核，再用「体能基础」验证有受影响场次的下架提示。查询不存在的课程测试空态。通过浏览器网络故障模拟可复验失败与重试。

### 本机契约核对

- 以主工作区 `docs/API接口文档.md` §4.3、§4.15 为准，并核对本机 Java 控制器、服务、分页 SQL 和响应。课程管理分页实际多返回整型 `version`。审核分页返回 `version` 并在审核提交时回传。课程管理及审核行的 `id`、`coachId` 均为字符串。画板的课程编号栏使用真实 `id`。课程名称搜索对应 `keyword`。
- 审核分页省略 `auditStatus` 时实测只返回待审核。审核筛选覆盖草稿、待审核、已通过、已驳回。审核通过响应为 `auditStatus=2`、`status=0`、`publishTime=null`。独立上架发送 `{ id, status }`，下架可附 `reason`。状态接口响应字段为 `id`、`status`、`affectedSchedules`，页面显示服务端返回的受影响数量。
- 课程下架服务会取消未开售场次，课程库排除下架课程。文档描述的「已开售场次停止新增预约」未从本机预约路径确认，当前提示展示已核对的影响。真实联调使用无排课课程，非零 `affectedSchedules` 由 Mock 覆盖。
- 额外发现小程序撤回按钮当前未提交请求体，IDEA 后端要求 `{ version }`，本机实测返回请求参数格式错误。为制造真实 `1208`，联调通过小程序请求层按控制器要求带版本撤回，再用原课程页面逻辑修改和提审。撤回按钮留在小程序批次处理。
