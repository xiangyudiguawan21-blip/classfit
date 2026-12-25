-- 管理端风控日志上线前执行。归档保留原始记录及其主键、字段和时间。
USE classfit;

ALTER TABLE risk_log ADD KEY idx_risk_log_create_time_id (create_time, id);
CREATE TABLE IF NOT EXISTS risk_log_archive LIKE risk_log;
