-- ============================================================
-- v2.0-r3 支付截止时间固化落库（Batch 1 契约澄清）
-- 执行前确认：MySQL 8.0、库名 classfit
-- 变更内容：
--   1. booking 新增 pay_expire_time：下单事务内固化
--      MIN(booking.create_time + 15min, 下单当时的 schedule.start_time)
--   2. 超时关单任务扫描索引 idx_status_pay_expire(status, pay_expire_time)
-- ============================================================

USE classfit;

ALTER TABLE booking
  ADD COLUMN pay_expire_time DATETIME NULL COMMENT '待支付截止时间（下单事务固化：MIN(create_time+15min,start_time)；改期只收紧不延长）' AFTER points_earned,
  ADD KEY idx_status_pay_expire (status, pay_expire_time);
