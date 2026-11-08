# ClassFit 一仓多目录 Git 协作规范

> 适用：前后端同仓库（monorepo）开发。后端负责 `backend/`，前端负责 `miniprogram/` 与 `web-admin/`，文档负责 `docs/`、`实验4附件/`。约定目标：**同一 `main`、互不干扰、契约先行、随时可演示**。

---

## 1. 仓库目录与归属

```
classfit/
├── backend/          # 后端（郑荣锋）：Spring Boot、SQL、接口实现
├── miniprogram/      # 前端（黄泽欣）：会员端 + 教练端小程序
├── web-admin/        # 前端（黄泽欣）：Vue 管理后台
├── docs/             # 双方共同维护：需求、数据库、接口、UML、实验文档
├── 实验4附件/         # 需求规格说明书、UML 图集等交付物
└── README.md
```

规则：

- 各自只改自己负责的目录；跨目录改动（如接口/表结构）**先改文档，再改代码**。
- 公共文件（`README.md`、`docs/`）改动需在 PR 描述中说明，另一方确认。

---

## 2. 分支模型

| 分支                  | 用途         | 规则                                            |
| ------------------- | ---------- | --------------------------------------------- |
| `main`              | 可运行、可演示的主干 | 保护分支，禁止直接 push                                |
| `feature/<模块>-<内容>` | 新功能        | 从最新 `main` 拉出，如 `feature/booking-concurrency` |
| `fix/<模块>-<内容>`     | Bug 修复     | 如 `fix/checkin-1002`                          |
| `docs/<内容>`         | 纯文档修改      | 如 `docs/course-audit-sync`                    |
| `release/<版本>`      | 演示/交付冻结    | 从 `main` 拉出，仅修 Bug，不再加功能                      |

> 两人项目不设长期 `develop` 分支，避免分支过重；`main` 即集成主干。

---

## 3. 首次配置

```bash
git config --global user.name  "你的姓名"
git config --global user.email "你的邮箱"
git clone <仓库地址> classfit
cd classfit
```

Windows 换行建议（二选一，团队统一即可）：

```bash
# 推荐：提交统一 LF，检出按系统
git config --global core.autocrlf true
```

---

## 4. 日常开发流程

```bash
# 1. 每天先同步主干
git checkout main
git pull origin main

# 2. 新建自己的分支
git checkout -b feature/medicine-crud

# 3. 开发并小步提交
git add backend/src/...
git commit -m "feat(backend): 新增药品分页查询接口"

# 4. 推送并开 PR
git push -u origin feature/medicine-crud
# 在 Gitee/GitHub 发起 Pull Request → main

# 5. 评审通过后合并（Squash Merge），删除远端分支
```

要求：

- **每天至少提交一次**，不要攒到最后一天大合并。
- 一个 PR 只做一件事；PR 描述写清：改了什么、影响哪些接口/表、如何自测。
- 合并前必须自身可运行、关键接口/页面自测通过。

---

## 5. 提交信息规范

格式：`type(scope): 简述`

| type       | 含义       |
| ---------- | -------- |
| `feat`     | 新功能      |
| `fix`      | 修复 Bug   |
| `docs`     | 文档       |
| `refactor` | 重构（不改行为） |
| `test`     | 测试       |
| `chore`    | 构建/配置/依赖 |

`scope` 取值：`backend` / `miniprogram` / `web-admin` / `docs` / `db`。

示例：

```
feat(backend): 新增课程审核通过/驳回接口
feat(miniprogram): 教练端课程草稿编辑页
fix(web-admin): 修复评价审核分页参数错误
docs(db): 同步 course_audit_log 表结构
```

---

## 6. Pull Request 与合并

1. PR 目标分支固定 `main`；
2. 看：接口是否按契约、是否越权改动他人目录、是否提交敏感配置；
3. 合并方式统一 **Squash Merge**：一个 PR 压成一个提交，保持主干线性；
4. 合并后删除功能分支；
5. 合并冲突由**后合并方**解决，解决后本地重新构建/自测再推送。

保护 `main` 建议开启：禁止直接 push、禁止强制推送、合并前必须通过 PR。

---

## 7. 前后端并行约定（关键）

- **契约先行**：接口/表结构变更先改《API 接口文档》《数据库表结构设计文档》，升级版本号，再动代码。
- **接口未就绪先 Mock**：前端按接口文档 Mock 开发；后端接口完成后切真实地址，不改页面逻辑。
- **不跨目录改代码**：后端不提交 `miniprogram/`、`web-admin/`；前端不提交 `backend/`。
- **接口变更通知**：变更当天在群里同步，并在 PR 描述中注明影响页面/接口。
- **联调节奏**：每周固定联调时间；联调问题先给请求参数与响应原文，再定位端。

---

## 8. 冲突处理

```bash
git checkout main
git pull origin main
git checkout feature/xxx
git rebase main          # 或 git merge main
# 解决冲突后
git add <冲突文件>
git rebase --continue    # merge 则 git commit
git push --force-with-lease
```

原则：

- 只解决自己分支的冲突，不替对方改业务代码；
- 冲突涉及接口/表结构时，先对齐文档再合并；
- 禁止对 `main` 使用 `git push --force`。

---

## 9. 版本与发布

```bash
# 演示/交付节点打标签
git checkout main
git pull
git tag -a v1.0.0 -m "课程演示版 v1.0.0"
git push origin v1.0.0
```

- 标签格式：`v<主>.<次>.<修订>`，如 `v1.0.0`、`v1.1.0`；
- 交付前从 `main` 拉 `release/<版本>` 做最后修复，验收后合回 `main` 并打标签。

---

## 10. `.gitignore` 建议

```gitignore
# 后端
backend/target/
*.class
*.log

# 前端
node_modules/
dist/
miniprogram/.eslintcache

# 微信开发者工具
miniprogram/project.private.config.json

# 敏感配置（示例，按实际文件名）
backend/src/main/resources/application-dev.yml
*.local.yml

# IDE / 系统
.idea/
*.iml
.vscode/
.DS_Store
Thumbs.db
```

> 密钥、AppID、数据库密码、LLM API Key **一律不入库**；提交前用 `git status` 检查。

---

## 11. 常用命令速查

```bash
git status                     # 看改动
git diff                       # 看未暂存差异
git log --oneline --graph      # 看分支历史
git branch -a                  # 看本地/远端分支
git stash / git stash pop      # 临时保存改动
git fetch --prune              # 清理已删除的远端分支
git checkout -- <file>         # 撤销工作区改动
git reset --soft HEAD~1        # 撤销最近一次提交（保留改动）
```

---

## 12. 禁止事项

- ❌ 直接向 `main` push、对 `main` 强推；
- ❌ 提交 `target/`、`node_modules/`、密钥与本地配置；
- ❌ 一个 PR 混入多个无关功能；
- ❌ 口头改接口而不更新文档；
- ❌ 跨目录修改对方代码后不说明；
- ❌ 合并前不拉最新 `main`，导致大面积冲突。

---

> 一句话流程：**拉 main → 开 feature 分支 → 小步提交 → 推送开 PR → 对方 Review → Squash 合并 → 删分支**。契约先行、目录隔离、每天同步。


