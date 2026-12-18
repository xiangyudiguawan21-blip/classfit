# D-5 部署后隔离演练

三项均需部署验收环境，脚本未连接本机 classfit 库。使用 Python 3.10+ 和 MySQL 8/9 客户端。使用本机私有 MySQL login-path 配置连接，会员 Token 由运行环境注入 CLASSFIT_D5_TOKENS（JSON 字符串数组），严禁将其提交、写进命令历史或结果文件。

- 预建专用库 classfit_d5_trial 及真实测试后端。创建全新可约场次、容量 5、无预约/候补/拼团、开课至少一小时后，准备至少 50 个独立正常会员 Token。每人仅一次请求，结果必须为 5 个 code=0 和其余 code=1201，数据库 booked_count 和有效预约数均为 5。若并发返回 1208 等代码，严格判失败并保留结果。
- 限流场次使用另外一节可约场次，一个从未在近期下单的测试会员。脚本在自然分钟边界两侧发送 10+1 次约课请求，检验真实滑动窗口、健康接口与 61 秒后恢复。目前后端源码采用自然分钟计数，预期严格滑动测试可能失败，需按实测记录。
- 灾备使用两个不同 server_uuid 的专用 MySQL 实例。源库须为合成数据验收库且启用 binlog，目标实例需无同名库，演练期间停止其他写入。脚本保留备份、增量 SQL、result.json 和目标库用于复核，只有成功恢复独立检查点及表数量一致才通过。若 binlog 轮转则本次失败，重新安排。RPO 表示截至演练检查点的标记数据损失，RTO 为创建目标库、全量+增量恢复并校验的实测耗时，不外推生产 SLA。

PowerShell 示例（先自行配置真实部署验收地址与 login-path，命令里的值均为占位）：

```powershell
python load.py race --base https://d5.example.invalid --schedule-id 2133593655138955266 --database classfit_d5_trial --db-host test-db --db-port 3306 --login-path d5-source --output race.json --confirm-isolated
python load.py rate --base https://d5.example.invalid --schedule-id 2133593655138955267 --database classfit_d5_trial --db-host test-db --db-port 3306 --login-path d5-source --output rate.json --confirm-isolated
python restore.py --source-host test-db --source-port 3306 --source-login-path d5-source --target-host restore-db --target-port 3307 --target-login-path d5-target --database classfit_d5_trial --output-dir restore-evidence --confirm-isolated
```

输出 JSON 不含 Token 或密码，失败保留非零退出码。仅在隔离环境运行。备份文件内含合成数据，应私有保存，不能提交至仓库。
