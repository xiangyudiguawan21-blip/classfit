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
