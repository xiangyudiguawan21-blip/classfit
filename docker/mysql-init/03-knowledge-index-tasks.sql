-- 执行前确认不存在未删除的同名知识文档。旧索引及发布状态继续保留。
USE classfit;

ALTER TABLE knowledge_doc
  MODIFY COLUMN source VARCHAR(255) NOT NULL DEFAULT '' COMMENT '来源（公开资料出处）',
  ADD COLUMN publish_after_index TINYINT NOT NULL DEFAULT 0 COMMENT '首次索引成功后自动发布',
  ADD COLUMN index_task_id VARCHAR(36) NULL COMMENT '当前或最近一次索引任务ID',
  ADD COLUMN index_lease_token VARCHAR(36) NULL COMMENT '索引领取令牌',
  ADD COLUMN index_lease_until DATETIME NULL COMMENT '索引领取截止时间',
  ADD COLUMN active_title VARCHAR(200) GENERATED ALWAYS AS (CASE WHEN deleted = 0 THEN title END) STORED,
  ADD UNIQUE KEY uk_knowledge_active_title (active_title),
  ADD KEY idx_knowledge_task (deleted, index_status, index_lease_until, update_time);
