-- ============================================================================
-- 约课健身 ClassFit 全新单库初始化脚本（classfit_init.sql）
-- 数据库版本要求：MySQL 8.0+（InnoDB / utf8mb4 / CHECK 约束与 STORED 生成列生效）
-- 包含内容：1. 建库语句  2. 全部 30 张表结构定义  3. 开箱即用演示与默认规则数据
-- 同源契约：与同目录《数据库表结构设计文档.md》《API 接口文档.md》100% 自动同源生成
-- ============================================================================

SET NAMES utf8mb4;

CREATE DATABASE IF NOT EXISTS classfit
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_general_ci;

USE classfit;

-- [01/30] user
CREATE TABLE `user` (
  id              BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  openid          VARCHAR(64)     NULL COMMENT '微信openid（小程序唯一标识）',
  unionid         VARCHAR(64)     NULL COMMENT '微信unionid',
  phone           VARCHAR(20)     NULL COMMENT '手机号（登录账号，唯一）',
  password        VARCHAR(100)    NOT NULL DEFAULT '' COMMENT '密码（BCrypt密文；纯微信登录可为空串）',
  nickname        VARCHAR(64)     NOT NULL DEFAULT '' COMMENT '昵称',
  avatar_url      VARCHAR(512)    NOT NULL DEFAULT '' COMMENT '头像地址',
  real_name       VARCHAR(50)     NOT NULL DEFAULT '' COMMENT '真实姓名',
  gender          TINYINT         NOT NULL DEFAULT 0 COMMENT '性别：0未知 1男 2女',
  role            TINYINT         NOT NULL DEFAULT 0 COMMENT '角色：0会员 1教练 2管理员',
  status          TINYINT         NOT NULL DEFAULT 1 COMMENT '账号状态：0禁用 1正常',
  freeze_until    DATETIME        NULL COMMENT '冻结截止时间（爽约惩罚，NULL表示未冻结）',
  credit_score    INT             NOT NULL DEFAULT 100 COMMENT '信用分（爽约扣分）',
  points          INT             NOT NULL DEFAULT 0 COMMENT '积分余额（冗余，流水见points_record）',
  last_login_time DATETIME        NULL COMMENT '最近登录时间',
  last_login_ip   VARCHAR(64)     NOT NULL DEFAULT '' COMMENT '最近登录IP',
  remark          VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '备注',
  ext_json        JSON            NULL COMMENT '扩展字段（预留）',
  deleted         TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_phone (phone),
  UNIQUE KEY uk_openid (openid),
  KEY idx_role_status (role, status),
  KEY idx_create_time (create_time),
  CONSTRAINT chk_user_credit_score CHECK (credit_score >= 0),
  CONSTRAINT chk_user_points CHECK (points >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='用户账号表';

-- [02/30] coach
CREATE TABLE coach (
  id           BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  user_id      BIGINT UNSIGNED NOT NULL COMMENT '关联账号ID（逻辑关联user.id）',
  real_name    VARCHAR(50)     NOT NULL DEFAULT '' COMMENT '教练姓名',
  avatar_url   VARCHAR(512)    NOT NULL DEFAULT '' COMMENT '头像地址',
  gender       TINYINT         NOT NULL DEFAULT 0 COMMENT '性别：0未知 1男 2女',
  intro        VARCHAR(500)    NOT NULL DEFAULT '' COMMENT '教练简介',
  specialties  VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '擅长领域（逗号分隔，如：搏击,力量）',
  years        INT             NOT NULL DEFAULT 0 COMMENT '从业年限',
  rating       DECIMAL(3,2)    NOT NULL DEFAULT 5.00 COMMENT '评分（评价聚合，0.00~5.00）',
  review_count INT             NOT NULL DEFAULT 0 COMMENT '评价数（评价聚合）',
  status       TINYINT         NOT NULL DEFAULT 1 COMMENT '状态：0停用 1在岗',
  sort         INT             NOT NULL DEFAULT 0 COMMENT '排序（越小越靠前）',
  remark       VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '备注',
  deleted      TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_user_id (user_id),
  KEY idx_status_sort (status, sort),
  KEY idx_create_time (create_time),
  CONSTRAINT chk_coach_rating CHECK (rating >= 0.00 AND rating <= 5.00),
  CONSTRAINT chk_coach_years CHECK (years >= 0),
  CONSTRAINT chk_coach_review_count CHECK (review_count >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='教练资料表';

-- [03/30] venue
CREATE TABLE venue (
  id             BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  name           VARCHAR(100)    NOT NULL DEFAULT '' COMMENT '场馆名称',
  city           VARCHAR(50)     NOT NULL DEFAULT '' COMMENT '城市',
  district       VARCHAR(50)     NOT NULL DEFAULT '' COMMENT '区县',
  address        VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '详细地址',
  longitude      DECIMAL(10,6)   NULL COMMENT '经度（-180.000000~180.000000）',
  latitude       DECIMAL(10,6)   NULL COMMENT '纬度（-90.000000~90.000000）',
  phone          VARCHAR(20)     NOT NULL DEFAULT '' COMMENT '联系电话',
  business_hours VARCHAR(100)    NOT NULL DEFAULT '' COMMENT '营业时间（如09:00-22:00）',
  cover_url      VARCHAR(512)    NOT NULL DEFAULT '' COMMENT '门店封面图',
  description    VARCHAR(1000)   NOT NULL DEFAULT '' COMMENT '场馆介绍',
  status         TINYINT         NOT NULL DEFAULT 1 COMMENT '状态：0停业 1营业',
  sort           INT             NOT NULL DEFAULT 0 COMMENT '排序（越小越靠前）',
  deleted        TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  KEY idx_city_status (city, status),
  KEY idx_status_sort (status, sort),
  CONSTRAINT chk_venue_longitude CHECK (longitude IS NULL OR (longitude >= -180.000000 AND longitude <= 180.000000)),
  CONSTRAINT chk_venue_latitude CHECK (latitude IS NULL OR (latitude >= -90.000000 AND latitude <= 90.000000))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='场馆表';

-- [04/30] course
CREATE TABLE course (
  id               BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  name             VARCHAR(100)    NOT NULL DEFAULT '' COMMENT '课程名称',
  type             TINYINT         NOT NULL DEFAULT 1 COMMENT '课程类型：1瑜伽 2搏击 3舞蹈 4力量 5单车 6普拉提 7其他',
  difficulty       TINYINT         NOT NULL DEFAULT 1 COMMENT '难度：1入门 2进阶 3高级',
  duration_minutes INT             NOT NULL DEFAULT 45 COMMENT '单节时长（分钟）',
  calories         INT             NOT NULL DEFAULT 0 COMMENT '单节约消耗热量（千卡，展示用）',
  cover_url        VARCHAR(512)    NOT NULL DEFAULT '' COMMENT '课程封面图',
  description      TEXT            NULL COMMENT '课程介绍（富文本/长文本）',
  avg_rating       DECIMAL(3,2)    NOT NULL DEFAULT 5.00 COMMENT '平均评分（评价聚合，0.00~5.00）',
  review_count     INT             NOT NULL DEFAULT 0 COMMENT '评价数（评价聚合）',
  status           TINYINT         NOT NULL DEFAULT 1 COMMENT '状态：0下架 1上架',
  sort             INT             NOT NULL DEFAULT 0 COMMENT '排序（越小越靠前）',
  coach_id         BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '所属教练ID（逻辑关联coach.id；0表示平台/管理员创建）',
  audit_status     TINYINT         NOT NULL DEFAULT 2 COMMENT '审核状态：0草稿 1待审核 2已通过 3已驳回',
  submit_time      DATETIME        NULL COMMENT '提交审核时间（未提交为NULL）',
  audit_time       DATETIME        NULL COMMENT '审核完成时间',
  audit_by         BIGINT UNSIGNED NULL COMMENT '审核人ID（逻辑关联user.id）',
  audit_remark     VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '审核意见/驳回原因（驳回时必填）',
  publish_time     DATETIME        NULL COMMENT '首次发布时间（审核通过上架时写入）',
  version          INT             NOT NULL DEFAULT 0 COMMENT '乐观锁版本号（编辑/提交/审核）',
  deleted          TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  KEY idx_type_status (type, status),
  KEY idx_status_sort (status, sort),
  KEY idx_coach_audit (coach_id, audit_status),
  KEY idx_audit_status (audit_status, status),
  CONSTRAINT chk_course_type CHECK (type BETWEEN 1 AND 7),
  CONSTRAINT chk_course_difficulty CHECK (difficulty BETWEEN 1 AND 3),
  CONSTRAINT chk_course_duration CHECK (duration_minutes BETWEEN 1 AND 600),
  CONSTRAINT chk_course_calories CHECK (calories >= 0),
  CONSTRAINT chk_course_avg_rating CHECK (avg_rating >= 0.00 AND avg_rating <= 5.00),
  CONSTRAINT chk_course_review_count CHECK (review_count >= 0),
  CONSTRAINT chk_course_audit_status CHECK (audit_status BETWEEN 0 AND 3),
  CONSTRAINT chk_course_version CHECK (version >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='课程模板表';

-- [05/30] course_audit_log
CREATE TABLE course_audit_log (
  id            BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  course_id     BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '课程ID（逻辑关联course.id）',
  coach_id      BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '课程所属教练ID（逻辑关联coach.id）',
  action        TINYINT         NOT NULL DEFAULT 1 COMMENT '动作：1提交 2通过 3驳回 4撤回',
  from_status   TINYINT         NOT NULL DEFAULT 0 COMMENT '变更前审核状态：0草稿 1待审核 2已通过 3已驳回',
  to_status     TINYINT         NOT NULL DEFAULT 0 COMMENT '变更后审核状态：0草稿 1待审核 2已通过 3已驳回',
  remark        VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '审核意见/驳回原因（驳回时必填）',
  operator_id   BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '操作人ID（逻辑关联user.id）',
  operator_role TINYINT         NOT NULL DEFAULT 2 COMMENT '操作人角色：0会员 1教练 2管理员',
  create_time   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (id),
  KEY idx_course_time (course_id, create_time),
  KEY idx_coach_time (coach_id, create_time),
  CONSTRAINT chk_course_audit_action CHECK (action BETWEEN 1 AND 4)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='课程审核日志表';

-- [06/30] course_schedule
CREATE TABLE course_schedule (
  id             BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  venue_id       BIGINT UNSIGNED NOT NULL COMMENT '场馆ID（逻辑关联venue.id）',
  course_id      BIGINT UNSIGNED NOT NULL COMMENT '课程ID（逻辑关联course.id）',
  coach_id       BIGINT UNSIGNED NOT NULL COMMENT '教练ID（逻辑关联coach.id）',
  start_time     DATETIME        NOT NULL COMMENT '开课时间',
  end_time       DATETIME        NOT NULL COMMENT '下课时间',
  sale_time      DATETIME        NOT NULL COMMENT '开售时间（到点方可预约）',
  capacity       INT             NOT NULL DEFAULT 20 COMMENT '容量（可约人数上限）',
  booked_count   INT             NOT NULL DEFAULT 0 COMMENT '已约人数（数据库侧冗余，对账用）',
  waitlist_count INT             NOT NULL DEFAULT 0 COMMENT '候补人数（数据库侧冗余）',
  price          DECIMAL(10,2)   NOT NULL DEFAULT 0.00 COMMENT '单节价格（按次）',
  status         TINYINT         NOT NULL DEFAULT 0 COMMENT '场次状态：0未开售 1可约 2已约满 3已结束 4已取消',
  version        INT             NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  remark         VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '备注',
  deleted        TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  KEY idx_venue_start (venue_id, start_time),
  KEY idx_course_start (course_id, start_time),
  KEY idx_coach_start (coach_id, start_time),
  KEY idx_sale_status (sale_time, status),
  KEY idx_status_start (status, start_time),
  CONSTRAINT chk_schedule_time CHECK (end_time > start_time),
  CONSTRAINT chk_schedule_sale_time CHECK (sale_time <= start_time),
  CONSTRAINT chk_schedule_capacity CHECK (capacity > 0),
  CONSTRAINT chk_schedule_booked_count CHECK (booked_count >= 0 AND booked_count <= capacity),
  CONSTRAINT chk_schedule_waitlist_count CHECK (waitlist_count >= 0),
  CONSTRAINT chk_schedule_price CHECK (price >= 0.00)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='课表场次表';

-- [07/30] booking
CREATE TABLE booking (
  id                   BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  order_no             VARCHAR(32)     NOT NULL COMMENT '预约单号（业务唯一）',
  user_id              BIGINT UNSIGNED NOT NULL COMMENT '预约人ID（逻辑关联user.id）',
  schedule_id          BIGINT UNSIGNED NOT NULL COMMENT '场次ID（逻辑关联course_schedule.id）',
  venue_id             BIGINT UNSIGNED NOT NULL COMMENT '场馆ID（冗余，逻辑关联venue.id）',
  course_id            BIGINT UNSIGNED NOT NULL COMMENT '课程ID（冗余，逻辑关联course.id）',
  coach_id             BIGINT UNSIGNED NOT NULL COMMENT '教练ID（冗余，逻辑关联coach.id）',
  card_id              BIGINT UNSIGNED NULL COMMENT '使用的会员卡ID（逻辑关联membership_card.id，按次购买为空）',
  user_coupon_id       BIGINT UNSIGNED NULL COMMENT '使用的用户券ID（逻辑关联user_coupon.id，未用券为空）',
  status               TINYINT         NOT NULL DEFAULT 0 COMMENT '预约状态：0待支付 1已确认 2已取消 3已完成 4已爽约 5退款中 6已退款',
  total_amount         DECIMAL(10,2)   NOT NULL DEFAULT 0.00 COMMENT '应付总额（场次价格，元）',
  discount_amount      DECIMAL(10,2)   NOT NULL DEFAULT 0.00 COMMENT '优惠金额（券抵扣，元）',
  pay_amount           DECIMAL(10,2)   NOT NULL DEFAULT 0.00 COMMENT '实付金额（total_amount-discount_amount）',
  points_earned        INT             NOT NULL DEFAULT 0 COMMENT '本单获得积分（完成后发放）',
  cancel_time          DATETIME        NULL COMMENT '取消时间',
  cancel_source        TINYINT         NULL COMMENT '取消来源：1用户 2系统 3管理员',
  cancel_penalty       DECIMAL(10,2)   NOT NULL DEFAULT 0.00 COMMENT '取消违约金（按锁定快照阶梯计算）',
  cancel_reason        VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '取消原因',
  cancel_rule_snapshot JSON            NULL COMMENT '下单时锁定的取消规则版本快照JSON',
  liability_type       TINYINT         NOT NULL DEFAULT 0 COMMENT '取消责任类型：0用户常规取消 1教练取消免责 2课程下架免责 3不可抗力免责',
  checkin_code         VARCHAR(32)     NULL COMMENT '核销码（教练端扫码/输码核销，唯一）',
  checkin_time         DATETIME        NULL COMMENT '核销时间',
  checkin_type         TINYINT         NULL COMMENT '核销类型：1常规核销 2异常补核销（未核销为NULL）',
  checkin_reason       VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '补核销原因（checkin_type=2时必填）',
  checkin_by           BIGINT UNSIGNED NULL COMMENT '实际核销教练user_id（逻辑关联user.id）',
  source               TINYINT         NOT NULL DEFAULT 1 COMMENT '下单来源：1小程序 2Web 3Agent',
  agent_session_id     VARCHAR(64)     NULL COMMENT 'AI会话ID（用于工具调用追溯）',
  active_flag          TINYINT         GENERATED ALWAYS AS (CASE WHEN deleted = 0 AND status IN (0,1,3,4,5) THEN 1 ELSE NULL END) STORED COMMENT '有效预约标记（STORED生成列：有效1/取消或已退NULL）',
  remark               VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '备注',
  deleted              TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time          DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time          DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_order_no (order_no),
  UNIQUE KEY uk_user_schedule (user_id, schedule_id, active_flag),
  UNIQUE KEY uk_checkin_code (checkin_code),
  KEY idx_schedule_status (schedule_id, status),
  KEY idx_user_status (user_id, status),
  KEY idx_checkin_by (checkin_by, checkin_time),
  KEY idx_create_time (create_time),
  CONSTRAINT chk_booking_status CHECK (status BETWEEN 0 AND 6),
  CONSTRAINT chk_booking_amount CHECK (total_amount >= 0.00 AND discount_amount >= 0.00 AND pay_amount >= 0.00),
  CONSTRAINT chk_booking_cancel CHECK (cancel_penalty >= 0.00),
  CONSTRAINT chk_booking_cancel_source CHECK (cancel_source IS NULL OR cancel_source IN (1,2,3)),
  CONSTRAINT chk_booking_checkin_type CHECK (checkin_type IS NULL OR checkin_type IN (1,2)),
  CONSTRAINT chk_booking_liability CHECK (liability_type BETWEEN 0 AND 3),
  CONSTRAINT chk_booking_points CHECK (points_earned >= 0),
  CONSTRAINT chk_booking_source CHECK (source IN (1,2,3))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='预约单表';

-- [08/30] waitlist
CREATE TABLE waitlist (
  id                  BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  user_id             BIGINT UNSIGNED NOT NULL COMMENT '候补人ID（逻辑关联user.id）',
  schedule_id         BIGINT UNSIGNED NOT NULL COMMENT '场次ID（逻辑关联course_schedule.id）',
  position            INT             NOT NULL DEFAULT 0 COMMENT '入队序号（1为队首，展示用）',
  status              TINYINT         NOT NULL DEFAULT 0 COMMENT '候补状态：0候补中 1已递补 2已取消 3已过期',
  notified_at         DATETIME        NULL COMMENT '递补通知时间',
  expire_at           DATETIME        NULL COMMENT '递补确认截止时间：MIN(notified_at+10m, schedule.start_time)',
  converted_booking_id BIGINT UNSIGNED NULL COMMENT '递补确认后生成的预约单ID（逻辑关联booking.id）',
  cancel_time         DATETIME        NULL COMMENT '取消候补时间',
  active_flag         TINYINT         GENERATED ALWAYS AS (CASE WHEN deleted = 0 AND status IN (0,1) AND converted_booking_id IS NULL THEN 1 ELSE NULL END) STORED COMMENT '有效候补标记（STORED生成列：候补或保留未转正1/其它NULL）',
  remark              VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '备注',
  deleted             TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time         DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（入队时间，队列排序依据）',
  update_time         DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_user_schedule (user_id, schedule_id, active_flag),
  KEY idx_schedule_status (schedule_id, status),
  KEY idx_status_expire (status, expire_at),
  KEY idx_user_time (user_id, create_time),
  CONSTRAINT chk_waitlist_status CHECK (status BETWEEN 0 AND 3),
  CONSTRAINT chk_waitlist_position CHECK (position >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='候补表';

-- [09/30] membership_card
CREATE TABLE membership_card (
  id           BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  card_no      VARCHAR(32)     NOT NULL COMMENT '会员卡号（业务唯一）',
  user_id      BIGINT UNSIGNED NOT NULL COMMENT '持卡人ID（逻辑关联user.id）',
  name         VARCHAR(50)     NOT NULL DEFAULT '' COMMENT '卡名称（如10次搏击卡）',
  type         TINYINT         NOT NULL DEFAULT 1 COMMENT '卡类型：1次卡 2月卡 3年卡',
  total_credits INT            NOT NULL DEFAULT 0 COMMENT '总次数（0表示不限次）',
  used_credits INT             NOT NULL DEFAULT 0 COMMENT '已用次数',
  price        DECIMAL(10,2)   NOT NULL DEFAULT 0.00 COMMENT '购买价格（元）',
  valid_from   DATETIME        NULL COMMENT '生效时间（支付成功回填）',
  valid_until  DATETIME        NULL COMMENT '失效时间（月/年卡必填）',
  status       TINYINT         NOT NULL DEFAULT 0 COMMENT '卡状态：0未生效 1可用 2已用完 3已过期 4已退款',
  version      INT             NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  remark       VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '备注',
  deleted      TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_card_no (card_no),
  KEY idx_user_status (user_id, status),
  KEY idx_valid_until (valid_until),
  CONSTRAINT chk_card_type CHECK (type BETWEEN 1 AND 3),
  CONSTRAINT chk_card_status CHECK (status BETWEEN 0 AND 4),
  CONSTRAINT chk_card_total_credits CHECK (total_credits >= 0),
  CONSTRAINT chk_card_used_credits CHECK (used_credits >= 0 AND used_credits <= total_credits),
  CONSTRAINT chk_card_price CHECK (price >= 0.00)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='会员卡表';

-- [10/30] cancel_rule
CREATE TABLE cancel_rule (
  id            BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  name          VARCHAR(50)     NOT NULL DEFAULT '' COMMENT '规则名称（如开课前24小时以上免费取消）',
  hours_before  INT             NOT NULL DEFAULT 0 COMMENT '距开课小时数下限（规则生效门槛）',
  fee_ratio     DECIMAL(3,2)    NOT NULL DEFAULT 0.00 COMMENT '违约金比例（0.30表示扣总额30%）',
  deduct_credits TINYINT        NOT NULL DEFAULT 0 COMMENT '是否扣卡次：0否 1是',
  sort          INT             NOT NULL DEFAULT 0 COMMENT '排序（展示顺序）',
  enabled       TINYINT         NOT NULL DEFAULT 1 COMMENT '是否启用：0停用 1启用',
  remark        VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '备注',
  deleted       TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  KEY idx_enabled_hours (enabled, hours_before),
  CONSTRAINT chk_cancel_rule_hours CHECK (hours_before >= 0),
  CONSTRAINT chk_cancel_rule_ratio CHECK (fee_ratio >= 0.00 AND fee_ratio <= 1.00),
  CONSTRAINT chk_cancel_rule_deduct CHECK (deduct_credits IN (0,1)),
  CONSTRAINT chk_cancel_rule_enabled CHECK (enabled IN (0,1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='取消规则表';

-- [11/30] deduction_record
CREATE TABLE deduction_record (
  id              BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  user_id         BIGINT UNSIGNED NOT NULL COMMENT '用户ID（逻辑关联user.id）',
  card_id         BIGINT UNSIGNED NULL COMMENT '会员卡ID（逻辑关联membership_card.id，按次购为NULL）',
  booking_id      BIGINT UNSIGNED NULL COMMENT '预约单ID（逻辑关联booking.id）',
  type            TINYINT         NOT NULL DEFAULT 1 COMMENT '流水类型：1扣次 2退次 3扣费 4退款 5冻结惩罚 6购卡入账',
  amount          DECIMAL(10,2)   NOT NULL DEFAULT 0.00 COMMENT '金额变动绝对值（元）',
  credits         INT             NOT NULL DEFAULT 0 COMMENT '卡次变动绝对值',
  balance_credits INT             NOT NULL DEFAULT 0 COMMENT '变动后卡次余额（不限次卡为0）',
  remark          VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '备注（如取消预约扣次）',
  deleted         TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  KEY idx_user_time (user_id, create_time),
  KEY idx_card (card_id),
  KEY idx_booking (booking_id),
  CONSTRAINT chk_deduction_type CHECK (type BETWEEN 1 AND 6),
  CONSTRAINT chk_deduction_amount CHECK (amount >= 0.00),
  CONSTRAINT chk_deduction_credits CHECK (credits >= 0),
  CONSTRAINT chk_deduction_balance CHECK (balance_credits >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='扣费流水表';

-- [12/30] payment_order
CREATE TABLE payment_order (
  id             BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  order_no       VARCHAR(32)     NOT NULL COMMENT '支付单号（业务唯一）',
  user_id        BIGINT UNSIGNED NOT NULL COMMENT '付款用户ID（逻辑关联user.id）',
  biz_type       TINYINT         NOT NULL DEFAULT 1 COMMENT '业务类型：1购卡 2约课补差 3拼团',
  biz_id         BIGINT UNSIGNED NOT NULL COMMENT '业务对象ID（按biz_type关联卡/预约/拼团）',
  amount         DECIMAL(10,2)   NOT NULL DEFAULT 0.00 COMMENT '应付金额（元）',
  channel        TINYINT         NOT NULL DEFAULT 1 COMMENT '支付渠道：1模拟支付 2微信支付（预留）',
  status         TINYINT         NOT NULL DEFAULT 0 COMMENT '支付状态：0待支付 1已支付 2已关闭 3已退款',
  transaction_no VARCHAR(64)     NOT NULL DEFAULT '' COMMENT '支付流水号（模拟支付生成，真实渠道预留）',
  pay_time       DATETIME        NULL COMMENT '支付成功时间',
  close_time     DATETIME        NULL COMMENT '关闭时间',
  refund_amount  DECIMAL(10,2)   NOT NULL DEFAULT 0.00 COMMENT '已退款金额（元）',
  remark         VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '备注',
  deleted        TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_order_no (order_no),
  KEY idx_user_status (user_id, status),
  KEY idx_biz (biz_type, biz_id),
  KEY idx_pay_time (pay_time),
  CONSTRAINT chk_payment_biz_type CHECK (biz_type BETWEEN 1 AND 3),
  CONSTRAINT chk_payment_channel CHECK (channel IN (1,2)),
  CONSTRAINT chk_payment_status CHECK (status BETWEEN 0 AND 3),
  CONSTRAINT chk_payment_amount CHECK (amount >= 0.00),
  CONSTRAINT chk_payment_refund CHECK (refund_amount >= 0.00 AND refund_amount <= amount)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='支付单表';

-- [13/30] refund_record
CREATE TABLE refund_record (
  id               BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  refund_no        VARCHAR(32)     NOT NULL COMMENT '退款单号（业务唯一）',
  payment_order_id BIGINT UNSIGNED NOT NULL COMMENT '支付单ID（逻辑关联payment_order.id）',
  booking_id       BIGINT UNSIGNED NULL COMMENT '预约单ID（逻辑关联booking.id，非约课退款为NULL）',
  card_id          BIGINT UNSIGNED NULL COMMENT '会员卡ID（逻辑关联membership_card.id，非购卡退款为NULL）',
  user_id          BIGINT UNSIGNED NOT NULL COMMENT '退款用户ID（逻辑关联user.id）',
  amount           DECIMAL(10,2)   NOT NULL DEFAULT 0.00 COMMENT '退款金额（元）',
  reason           VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '退款原因',
  status           TINYINT         NOT NULL DEFAULT 0 COMMENT '退款状态：0处理中 1成功 2失败',
  channel          TINYINT         NOT NULL DEFAULT 1 COMMENT '退款渠道：1模拟退款 2微信退款（预留）',
  refund_time      DATETIME        NULL COMMENT '退款完成时间',
  fail_reason      VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '失败原因',
  operator_id      BIGINT UNSIGNED NULL COMMENT '操作人ID（管理员强制退款时记录，逻辑关联user.id）',
  remark           VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '备注',
  deleted          TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_refund_no (refund_no),
  KEY idx_order (payment_order_id),
  KEY idx_booking (booking_id),
  KEY idx_user_status (user_id, status),
  KEY idx_create_time (create_time),
  CONSTRAINT chk_refund_status CHECK (status BETWEEN 0 AND 2),
  CONSTRAINT chk_refund_channel CHECK (channel IN (1,2)),
  CONSTRAINT chk_refund_amount CHECK (amount >= 0.00)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='退款单表';

-- [14/30] coupon
CREATE TABLE coupon (
  id               BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  name             VARCHAR(50)     NOT NULL DEFAULT '' COMMENT '券名称（如满99减20）',
  type             TINYINT         NOT NULL DEFAULT 1 COMMENT '券类型：1满减 2折扣 3次卡立减',
  threshold_amount DECIMAL(10,2)   NOT NULL DEFAULT 0.00 COMMENT '使用门槛金额（0表示无门槛）',
  discount_amount  DECIMAL(10,2)   NOT NULL DEFAULT 0.00 COMMENT '立减金额（type1/3使用）',
  discount_ratio   DECIMAL(3,2)    NOT NULL DEFAULT 1.00 COMMENT '折扣比例（type2使用，0.90=9折）',
  total_num        INT             NOT NULL DEFAULT 0 COMMENT '发行总量（0表示不限量）',
  issued_num       INT             NOT NULL DEFAULT 0 COMMENT '已领取数量（数据库侧冗余）',
  used_num         INT             NOT NULL DEFAULT 0 COMMENT '已使用数量（数据库侧冗余）',
  per_user_limit   INT             NOT NULL DEFAULT 1 COMMENT '每人限领数量',
  valid_days       INT             NOT NULL DEFAULT 0 COMMENT '领取后有效天数（0表示用end_time作为统一过期时间）',
  start_time       DATETIME        NULL COMMENT '可领取开始时间（NULL表示不限）',
  end_time         DATETIME        NULL COMMENT '可领取结束时间/统一过期时间（NULL表示不限）',
  status           TINYINT         NOT NULL DEFAULT 1 COMMENT '发放状态：0停止发放 1发放中',
  version          INT             NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  description      VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '使用说明',
  deleted          TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  KEY idx_status_time (status, start_time, end_time),
  CONSTRAINT chk_coupon_type CHECK (type BETWEEN 1 AND 3),
  CONSTRAINT chk_coupon_threshold CHECK (threshold_amount >= 0.00),
  CONSTRAINT chk_coupon_discount_amount CHECK (discount_amount >= 0.00),
  CONSTRAINT chk_coupon_discount_ratio CHECK (discount_ratio >= 0.00 AND discount_ratio <= 1.00),
  CONSTRAINT chk_coupon_total_num CHECK (total_num >= 0),
  CONSTRAINT chk_coupon_issued CHECK (total_num = 0 OR issued_num <= total_num),
  CONSTRAINT chk_coupon_used CHECK (issued_num = 0 OR used_num <= issued_num),
  CONSTRAINT chk_coupon_per_user_limit CHECK (per_user_limit >= 1),
  CONSTRAINT chk_coupon_valid_days CHECK (valid_days >= 0),
  CONSTRAINT chk_coupon_status CHECK (status IN (0,1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='优惠券模板表';

-- [15/30] user_coupon
CREATE TABLE user_coupon (
  id              BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  user_id         BIGINT UNSIGNED NOT NULL COMMENT '用户ID（逻辑关联user.id）',
  coupon_id       BIGINT UNSIGNED NOT NULL COMMENT '券模板ID（逻辑关联coupon.id）',
  status          TINYINT         NOT NULL DEFAULT 0 COMMENT '用户券状态：0未使用 1已使用 2已过期',
  source          TINYINT         NOT NULL DEFAULT 1 COMMENT '获取来源：1主动领取 2积分兑换 3系统发放',
  used_booking_id BIGINT UNSIGNED NULL COMMENT '核销的预约单ID（逻辑关联booking.id）',
  received_at     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '领取时间',
  used_at         DATETIME        NULL COMMENT '使用时间',
  expired_at      DATETIME        NOT NULL COMMENT '过期时间（领取时计算固化）',
  remark          VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '备注',
  deleted         TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  KEY idx_user_status (user_id, status),
  KEY idx_coupon_status (coupon_id, status),
  KEY idx_expired (expired_at),
  KEY idx_used_booking (used_booking_id),
  CONSTRAINT chk_user_coupon_status CHECK (status IN (0,1,2)),
  CONSTRAINT chk_user_coupon_source CHECK (source IN (1,2,3))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='用户券表';

-- [16/30] points_record
CREATE TABLE points_record (
  id            BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  user_id       BIGINT UNSIGNED NOT NULL COMMENT '用户ID（逻辑关联user.id）',
  type          TINYINT         NOT NULL DEFAULT 1 COMMENT '流水类型：1约课获得 2签到获得 3兑换消耗 4过期扣减 5管理员调整 6退款回退',
  change_points INT             NOT NULL DEFAULT 0 COMMENT '积分变动值（正增负减，不能为0）',
  balance       INT             NOT NULL DEFAULT 0 COMMENT '变动后积分余额',
  biz_type      VARCHAR(32)     NOT NULL DEFAULT '' COMMENT '关联业务类型（booking/exchange/sign_in/admin/refund等）',
  biz_id        BIGINT UNSIGNED NULL COMMENT '关联业务ID',
  sign_date     DATE            NULL COMMENT '签到日期（仅签到流水填写，用于每日签到唯一约束）',
  remark        VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '备注',
  deleted       TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_user_sign_date (user_id, sign_date),
  KEY idx_user_time (user_id, create_time),
  KEY idx_biz (biz_type, biz_id),
  CONSTRAINT chk_points_type CHECK (type BETWEEN 1 AND 6),
  CONSTRAINT chk_points_change CHECK (change_points <> 0),
  CONSTRAINT chk_points_balance CHECK (balance >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='积分流水表';

-- [17/30] points_goods
CREATE TABLE points_goods (
  id            BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  name          VARCHAR(100)    NOT NULL DEFAULT '' COMMENT '商品名称',
  cover_url     VARCHAR(512)    NOT NULL DEFAULT '' COMMENT '商品封面图',
  cost_points   INT             NOT NULL DEFAULT 0 COMMENT '所需积分',
  coupon_id     BIGINT UNSIGNED NULL COMMENT '兑换后发放的券模板ID（逻辑关联coupon.id）',
  stock         INT             NOT NULL DEFAULT 0 COMMENT '总库存',
  exchanged_num INT             NOT NULL DEFAULT 0 COMMENT '已兑换数量',
  description   VARCHAR(500)    NOT NULL DEFAULT '' COMMENT '商品说明',
  status        TINYINT         NOT NULL DEFAULT 1 COMMENT '状态：0下架 1上架',
  sort          INT             NOT NULL DEFAULT 0 COMMENT '排序（越小越靠前）',
  deleted       TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  KEY idx_status_sort (status, sort),
  CONSTRAINT chk_points_goods_cost CHECK (cost_points > 0),
  CONSTRAINT chk_points_goods_stock CHECK (stock >= 0),
  CONSTRAINT chk_points_goods_exchanged CHECK (exchanged_num >= 0 AND exchanged_num <= stock),
  CONSTRAINT chk_points_goods_status CHECK (status IN (0,1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='积分商品表';

-- [18/30] points_exchange
CREATE TABLE points_exchange (
  id             BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  exchange_no    VARCHAR(32)     NOT NULL COMMENT '兑换单号（业务唯一）',
  user_id        BIGINT UNSIGNED NOT NULL COMMENT '用户ID（逻辑关联user.id）',
  goods_id       BIGINT UNSIGNED NOT NULL COMMENT '积分商品ID（逻辑关联points_goods.id）',
  cost_points    INT             NOT NULL DEFAULT 0 COMMENT '消耗积分',
  user_coupon_id BIGINT UNSIGNED NULL COMMENT '发放的用户券ID（逻辑关联user_coupon.id）',
  status         TINYINT         NOT NULL DEFAULT 0 COMMENT '兑换状态：0处理中 1成功 2失败',
  remark         VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '备注',
  deleted        TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_exchange_no (exchange_no),
  KEY idx_user_time (user_id, create_time),
  KEY idx_goods (goods_id),
  CONSTRAINT chk_exchange_cost CHECK (cost_points >= 0),
  CONSTRAINT chk_exchange_status CHECK (status BETWEEN 0 AND 2)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='积分兑换记录表';

-- [19/30] review
CREATE TABLE review (
  id           BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  user_id      BIGINT UNSIGNED NOT NULL COMMENT '评价人ID（逻辑关联user.id）',
  booking_id   BIGINT UNSIGNED NOT NULL COMMENT '预约单ID（逻辑关联booking.id，一单一评）',
  schedule_id  BIGINT UNSIGNED NOT NULL COMMENT '场次ID（冗余，逻辑关联course_schedule.id）',
  course_id    BIGINT UNSIGNED NOT NULL COMMENT '课程ID（冗余，逻辑关联course.id）',
  coach_id     BIGINT UNSIGNED NOT NULL COMMENT '教练ID（冗余，逻辑关联coach.id）',
  rating       TINYINT         NOT NULL DEFAULT 5 COMMENT '评分：1~5星',
  content      VARCHAR(500)    NOT NULL DEFAULT '' COMMENT '评价文字',
  tags         VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '评价标签（逗号分隔，如氛围好,强度大）',
  anonymous    TINYINT         NOT NULL DEFAULT 0 COMMENT '是否匿名：0否 1是',
  status       TINYINT         NOT NULL DEFAULT 0 COMMENT '评价状态：0待审核 1已发布 2已隐藏',
  audit_remark VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '审核备注（隐藏原因）',
  publish_time DATETIME        NULL COMMENT '发布时间（置1时回填）',
  deleted      TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_booking (booking_id),
  KEY idx_course_status (course_id, status),
  KEY idx_coach_status (coach_id, status),
  KEY idx_user_time (user_id, create_time),
  CONSTRAINT chk_review_rating CHECK (rating BETWEEN 1 AND 5),
  CONSTRAINT chk_review_status CHECK (status IN (0,1,2)),
  CONSTRAINT chk_review_anonymous CHECK (anonymous IN (0,1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='评价表';

-- [20/30] notification
CREATE TABLE notification (
  id          BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  user_id     BIGINT UNSIGNED NOT NULL COMMENT '接收人ID（逻辑关联user.id）',
  type        TINYINT         NOT NULL DEFAULT 4 COMMENT '消息类型：1开课提醒 2候补递补 3取消结果 4系统通知 5预约成功 6退款结果',
  title       VARCHAR(100)    NOT NULL DEFAULT '' COMMENT '消息标题',
  content     VARCHAR(500)    NOT NULL DEFAULT '' COMMENT '消息内容',
  biz_type    VARCHAR(32)     NOT NULL DEFAULT '' COMMENT '关联业务类型（booking/waitlist/payment/refund/system等）',
  biz_id      BIGINT UNSIGNED NULL COMMENT '关联业务ID',
  is_read     TINYINT         NOT NULL DEFAULT 0 COMMENT '是否已读：0未读 1已读',
  read_time   DATETIME        NULL COMMENT '阅读时间',
  deleted     TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  KEY idx_user_read (user_id, is_read),
  KEY idx_user_time (user_id, create_time),
  KEY idx_biz (biz_type, biz_id),
  CONSTRAINT chk_notification_type CHECK (type BETWEEN 1 AND 6),
  CONSTRAINT chk_notification_read CHECK (is_read IN (0,1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='通知表';

-- [21/30] user_subscribe
CREATE TABLE user_subscribe (
  id             BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  user_id        BIGINT UNSIGNED NOT NULL COMMENT '用户ID（逻辑关联user.id）',
  template_id    VARCHAR(64)     NOT NULL DEFAULT '' COMMENT '微信订阅消息模板ID',
  template_name  VARCHAR(64)     NOT NULL DEFAULT '' COMMENT '模板名称（如开课提醒）',
  status         TINYINT         NOT NULL DEFAULT 1 COMMENT '授权状态：0拒绝/已消费 1同意（可发送）',
  subscribe_time DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '授权时间',
  remark         VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '备注（记录消费情况）',
  deleted        TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  KEY idx_user_template_status (user_id, template_id, status, subscribe_time),
  KEY idx_create_time (create_time),
  CONSTRAINT chk_subscribe_status CHECK (status IN (0,1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='订阅授权表';

-- [22/30] training_plan
CREATE TABLE training_plan (
  id         BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  user_id    BIGINT UNSIGNED NOT NULL COMMENT '用户ID（逻辑关联user.id）',
  name       VARCHAR(100)    NOT NULL DEFAULT '' COMMENT '计划名称（如一周增肌计划）',
  goal       VARCHAR(20)     NOT NULL DEFAULT '' COMMENT '训练目标（减脂/增肌/塑形/体能）',
  weeks      INT             NOT NULL DEFAULT 1 COMMENT '计划周期（周）',
  start_date DATE            NULL COMMENT '开始日期',
  end_date   DATE            NULL COMMENT '结束日期',
  status     TINYINT         NOT NULL DEFAULT 0 COMMENT '计划状态：0草稿 1执行中 2已完成 3已放弃',
  source     TINYINT         NOT NULL DEFAULT 1 COMMENT '来源：1Agent生成 2手动创建',
  session_id VARCHAR(64)     NOT NULL DEFAULT '' COMMENT '生成该计划的AI会话ID（逻辑关联Redis会话）',
  remark     VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '备注',
  deleted    TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  KEY idx_user_status (user_id, status),
  KEY idx_user_time (user_id, create_time),
  CONSTRAINT chk_plan_weeks CHECK (weeks BETWEEN 1 AND 52),
  CONSTRAINT chk_plan_status CHECK (status BETWEEN 0 AND 3),
  CONSTRAINT chk_plan_source CHECK (source IN (1,2))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='训练计划表';

-- [23/30] training_plan_item
CREATE TABLE training_plan_item (
  id               BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  plan_id          BIGINT UNSIGNED NOT NULL COMMENT '计划ID（逻辑关联training_plan.id）',
  day_index        INT             NOT NULL DEFAULT 1 COMMENT '第几天（从1开始）',
  plan_date        DATE            NULL COMMENT '计划日期（Agent生成时按开始日期计算）',
  course_type      TINYINT         NULL COMMENT '推荐课型：1瑜伽 2搏击 3舞蹈 4力量 5单车 6普拉提 7其他',
  intensity        TINYINT         NOT NULL DEFAULT 1 COMMENT '强度：1低 2中 3高',
  duration_minutes INT             NOT NULL DEFAULT 0 COMMENT '建议时长（分钟）',
  note             VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '说明（如练后拉伸10分钟）',
  status           TINYINT         NOT NULL DEFAULT 0 COMMENT '明细状态：0待执行 1已约课 2已完成 3已跳过',
  schedule_id      BIGINT UNSIGNED NULL COMMENT '关联场次ID（逻辑关联course_schedule.id）',
  booking_id       BIGINT UNSIGNED NULL COMMENT '关联预约单ID（逻辑关联booking.id）',
  deleted          TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  KEY idx_plan_day (plan_id, day_index),
  KEY idx_schedule (schedule_id),
  KEY idx_booking (booking_id),
  CONSTRAINT chk_plan_item_day CHECK (day_index BETWEEN 1 AND 366),
  CONSTRAINT chk_plan_item_type CHECK (course_type IS NULL OR course_type BETWEEN 1 AND 7),
  CONSTRAINT chk_plan_item_intensity CHECK (intensity BETWEEN 1 AND 3),
  CONSTRAINT chk_plan_item_duration CHECK (duration_minutes >= 0),
  CONSTRAINT chk_plan_item_status CHECK (status BETWEEN 0 AND 3)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='计划明细表';

-- [24/30] group_buy
CREATE TABLE group_buy (
  id           BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  group_no     VARCHAR(32)     NOT NULL COMMENT '拼团单号（业务唯一）',
  schedule_id  BIGINT UNSIGNED NOT NULL COMMENT '场次ID（逻辑关联course_schedule.id）',
  creator_id   BIGINT UNSIGNED NOT NULL COMMENT '团长用户ID（逻辑关联user.id）',
  origin_price DECIMAL(10,2)   NOT NULL DEFAULT 0.00 COMMENT '原价（元/人）',
  group_price  DECIMAL(10,2)   NOT NULL DEFAULT 0.00 COMMENT '拼团价（元/人）',
  min_members  INT             NOT NULL DEFAULT 2 COMMENT '成团人数（含团长）',
  joined_count INT             NOT NULL DEFAULT 1 COMMENT '已参团人数（含团长）',
  status       TINYINT         NOT NULL DEFAULT 0 COMMENT '拼团状态：0拼团中 1已成团 2失败已退款',
  expire_time  DATETIME        NOT NULL COMMENT '截止时间（超时自动失败）',
  finish_time  DATETIME        NULL COMMENT '成团/失败处理完成时间',
  remark       VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '备注',
  deleted      TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_group_no (group_no),
  KEY idx_schedule_status (schedule_id, status),
  KEY idx_status_expire (status, expire_time),
  KEY idx_creator (creator_id),
  CONSTRAINT chk_group_buy_members CHECK (min_members >= 2),
  CONSTRAINT chk_group_buy_joined CHECK (joined_count >= 0 AND joined_count <= min_members),
  CONSTRAINT chk_group_buy_price CHECK (origin_price >= 0.00 AND group_price >= 0.00 AND group_price <= origin_price),
  CONSTRAINT chk_group_buy_status CHECK (status BETWEEN 0 AND 2)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='拼团表';

-- [25/30] group_buy_member
CREATE TABLE group_buy_member (
  id               BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  group_id         BIGINT UNSIGNED NOT NULL COMMENT '拼团ID（逻辑关联group_buy.id）',
  user_id          BIGINT UNSIGNED NOT NULL COMMENT '参团用户ID（逻辑关联user.id）',
  payment_order_id BIGINT UNSIGNED NULL COMMENT '成员个人支付单ID（逻辑关联payment_order.id，biz_type=3）',
  booking_id       BIGINT UNSIGNED NULL COMMENT '成团后生成的预约单ID（逻辑关联booking.id）',
  status           TINYINT         NOT NULL DEFAULT 0 COMMENT '成员状态：0待成团 1已成团 2已退出 3已退款',
  joined_at        DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '参团时间',
  pay_expire_time  DATETIME        NULL COMMENT '成员个人支付截止时间：MIN(joined_at+15m, group.expire_time, start_time)',
  quit_time        DATETIME        NULL COMMENT '退出时间',
  deleted          TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_group_user (group_id, user_id),
  KEY idx_payment_order (payment_order_id),
  KEY idx_status_pay_expire (status, pay_expire_time),
  KEY idx_user_status (user_id, status),
  KEY idx_booking (booking_id),
  CONSTRAINT chk_group_member_status CHECK (status BETWEEN 0 AND 3)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='拼团成员表';

-- [26/30] risk_log
CREATE TABLE risk_log (
  id            BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  user_id       BIGINT UNSIGNED NULL COMMENT '用户ID（未登录请求为空，逻辑关联user.id）',
  device_id     VARCHAR(64)     NOT NULL DEFAULT '' COMMENT '设备指纹（请求头X-Device-Id）',
  ip            VARCHAR(45)     NOT NULL DEFAULT '' COMMENT '客户端IP（兼容IPv6）',
  action        VARCHAR(30)     NOT NULL DEFAULT '' COMMENT '触发动作（booking/coupon/group_buy/login等）',
  hit_rule      VARCHAR(50)     NOT NULL DEFAULT '' COMMENT '命中规则编码/名称（如device_booking_10_60）',
  level         TINYINT         NOT NULL DEFAULT 1 COMMENT '风险级别：1观察 2限流 3拉黑',
  request_path  VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '请求路径',
  handle_result TINYINT         NOT NULL DEFAULT 1 COMMENT '处置结果：1放行 2限流 3拉黑',
  deleted       TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  KEY idx_user_time (user_id, create_time),
  KEY idx_device_time (device_id, create_time),
  KEY idx_ip_time (ip, create_time),
  KEY idx_level_time (level, create_time),
  CONSTRAINT chk_risk_level CHECK (level IN (1,2,3)),
  CONSTRAINT chk_risk_handle_result CHECK (handle_result IN (1,2,3))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='风控日志表';

-- [27/30] knowledge_doc
CREATE TABLE knowledge_doc (
  id                BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  title             VARCHAR(200)    NOT NULL DEFAULT '' COMMENT '文档标题',
  category          VARCHAR(50)     NOT NULL DEFAULT '' COMMENT '分类（训练/营养/恢复/损伤预防等）',
  summary           VARCHAR(500)    NOT NULL DEFAULT '' COMMENT '摘要',
  content           LONGTEXT        NULL COMMENT '原始正文（长文本）',
  source            VARCHAR(200)    NOT NULL DEFAULT '' COMMENT '来源（公开资料出处）',
  tags              VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '标签（逗号分隔）',
  chunk_count       INT             NOT NULL DEFAULT 0 COMMENT '切片数量（冗余）',
  publish_status    TINYINT         NOT NULL DEFAULT 0 COMMENT '发布状态：0未发布/下架 1已发布',
  index_status      TINYINT         NOT NULL DEFAULT 0 COMMENT '索引状态：0待索引 1索引中 2已索引 3索引失败',
  index_fail_reason VARCHAR(500)    NOT NULL DEFAULT '' COMMENT '索引失败原因（index_status=3时记录）',
  publish_time      DATETIME        NULL COMMENT '发布时间（publish_status=1时回填）',
  create_by         BIGINT UNSIGNED NULL COMMENT '创建人（管理员ID，逻辑关联user.id）',
  update_by         BIGINT UNSIGNED NULL COMMENT '更新人（管理员ID，逻辑关联user.id）',
  deleted           TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  KEY idx_pub_index_time (publish_status, index_status, publish_time),
  KEY idx_category (category),
  KEY idx_create_time (create_time),
  CONSTRAINT chk_knowledge_doc_chunk CHECK (chunk_count >= 0),
  CONSTRAINT chk_knowledge_doc_publish CHECK (publish_status IN (0,1)),
  CONSTRAINT chk_knowledge_doc_index CHECK (index_status BETWEEN 0 AND 3)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='知识库文档表';

-- [28/30] knowledge_chunk
CREATE TABLE knowledge_chunk (
  id              BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  doc_id          BIGINT UNSIGNED NOT NULL COMMENT '文档ID（逻辑关联knowledge_doc.id）',
  chunk_index     INT             NOT NULL DEFAULT 0 COMMENT '切片序号（从0开始）',
  content         LONGTEXT        NOT NULL COMMENT '切片正文',
  content_hash    CHAR(64)        NOT NULL DEFAULT '' COMMENT '内容SHA-256（用于去重与增量重建）',
  token_count     INT             NOT NULL DEFAULT 0 COMMENT '切片token数（估算）',
  vector_key      VARCHAR(128)    NOT NULL DEFAULT '' COMMENT '向量存储Key（Redis）',
  embedding_model VARCHAR(64)     NOT NULL DEFAULT '' COMMENT '向量化模型标识（如bge-m3）',
  active_flag     TINYINT         GENERATED ALWAYS AS (CASE WHEN deleted = 0 THEN 1 ELSE NULL END) STORED COMMENT '有效切片标记（生成列：有效1/已删NULL）',
  deleted         TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_doc_chunk (doc_id, chunk_index, active_flag),
  KEY idx_doc (doc_id),
  KEY idx_vector_key (vector_key),
  CONSTRAINT chk_knowledge_chunk_index CHECK (chunk_index >= 0),
  CONSTRAINT chk_knowledge_chunk_token CHECK (token_count >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='知识库切片表';

-- [29/30] mq_outbox
CREATE TABLE mq_outbox (
  id              BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  event_id        VARCHAR(64)     NOT NULL COMMENT '事件ID（UUID，消费端幂等键）',
  topic           VARCHAR(64)     NOT NULL DEFAULT '' COMMENT '消息主题（如booking.created）',
  event_type      VARCHAR(64)     NOT NULL DEFAULT '' COMMENT '事件类型（与topic对应，便于路由）',
  biz_type        VARCHAR(32)     NOT NULL DEFAULT '' COMMENT '关联业务类型（booking/payment/refund/review等）',
  biz_id          BIGINT UNSIGNED NULL COMMENT '关联业务ID',
  payload         JSON            NULL COMMENT '事件载荷（JSON）',
  status          TINYINT         NOT NULL DEFAULT 0 COMMENT '发送状态：0待发送 1已发送 2失败',
  retry_count     INT             NOT NULL DEFAULT 0 COMMENT '重试次数',
  next_retry_time DATETIME        NULL COMMENT '下次重试时间（退避计算）',
  sent_time       DATETIME        NULL COMMENT '发送成功时间',
  error_msg       VARCHAR(500)    NOT NULL DEFAULT '' COMMENT '最近一次失败原因',
  deleted         TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_event_id (event_id),
  KEY idx_status_retry (status, next_retry_time),
  KEY idx_create_time (create_time),
  KEY idx_biz (biz_type, biz_id),
  CONSTRAINT chk_outbox_status CHECK (status IN (0,1,2)),
  CONSTRAINT chk_outbox_retry CHECK (retry_count >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='消息发件箱表';

-- [30/30] operation_log
CREATE TABLE operation_log (
  id             BIGINT UNSIGNED NOT NULL COMMENT '主键ID（雪花算法生成）',
  operator_id    BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '操作人ID（逻辑关联user.id，系统任务为0）',
  operator_role  TINYINT         NOT NULL DEFAULT 0 COMMENT '操作人角色：0会员 1教练 2管理员',
  operator_name  VARCHAR(50)     NOT NULL DEFAULT '' COMMENT '操作人昵称快照',
  action         VARCHAR(50)     NOT NULL DEFAULT '' COMMENT '动作编码（CREATE/UPDATE/DELETE/BOOKING/CANCEL/REFUND/LOGIN等）',
  target_type    VARCHAR(50)     NOT NULL DEFAULT '' COMMENT '对象类型（venue/course/schedule/booking/refund/user等）',
  target_id      BIGINT UNSIGNED NULL COMMENT '对象ID',
  detail         VARCHAR(1000)   NOT NULL DEFAULT '' COMMENT '操作详情（固定格式文案）',
  ip             VARCHAR(45)     NOT NULL DEFAULT '' COMMENT '客户端IP',
  user_agent     VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '客户端UA',
  request_path   VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '请求路径',
  request_method VARCHAR(10)     NOT NULL DEFAULT '' COMMENT '请求方法（GET/POST/PUT/DELETE）',
  result_code    INT             NOT NULL DEFAULT 0 COMMENT '接口结果码（0成功，其余见错误码表）',
  deleted        TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删 1已删',
  create_time    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（只追加表，写入后不再更新）',
  PRIMARY KEY (id),
  KEY idx_operator_time (operator_id, create_time),
  KEY idx_target (target_type, target_id),
  KEY idx_action_time (action, create_time),
  KEY idx_create_time (create_time),
  CONSTRAINT chk_operation_role CHECK (operator_role BETWEEN 0 AND 2),
  CONSTRAINT chk_operation_result CHECK (result_code >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='操作日志表';

-- ============================================================================
-- 初始化基础配置与联调种子数据
-- ============================================================================
-- 1) 初始账号：管理员(role=2)、在岗教练(role=1)、普通会员(role=0)
INSERT INTO `user`
  (id, phone, password, nickname, real_name, gender, role, status, credit_score, points)
VALUES
  (1001, '13800000001', 'BCRYPT_INIT_ClassFit@123', '平台管理员', '张店长', 1, 2, 1, 100, 0),
  (1002, '13800000002', 'BCRYPT_INIT_ClassFit@123', '教练Leo',   '李教练', 1, 1, 1, 100, 0),
  (1003, '13800000003', 'BCRYPT_INIT_ClassFit@123', '会员练练',   '王小明', 2, 0, 1, 100, 300);

-- 2) 教练履职档案（关联 user_id = 1002）
INSERT INTO coach
  (id, user_id, real_name, gender, intro, specialties, years, rating, review_count, status, sort)
VALUES
  (4001, 1002, '李教练', 1, 'ACE 认证团课教练，擅长燃脂搏击与功能性力量训练', '搏击,力量,体能', 5, 5.00, 0, 1, 1);

-- 3) 营业场馆
INSERT INTO venue
  (id, name, city, district, address, longitude, latitude, phone, business_hours, status, sort)
VALUES
  (2001, 'ClassFit 滨江旗舰店', '广州', '海珠区', '阅江中路 688 号 3 层', 113.361200, 23.106500, '020-80000001', '09:00-22:30', 1, 1),
  (2002, 'ClassFit 天河环贸店', '广州', '天河区', '天河北路 233 号 5 层', 113.331500, 23.142800, '020-80000002', '09:30-22:00', 1, 2);

-- 4) 课程模板（均已审核通过 audit_status=2 且已上架 status=1）
INSERT INTO course
  (id, name, type, difficulty, duration_minutes, calories, description, avg_rating, review_count, status, sort, coach_id, audit_status, audit_by, audit_time, publish_time, version)
VALUES
  (3001, '燃脂搏击', 2, 2, 45, 450, '融合拳击组合与 HIIT 间歇的高燃脂团课，适合减脂心肺强化。', 5.00, 0, 1, 1, 4001, 2, 1001, '2026-12-01 10:00:00', '2026-12-01 10:05:00', 1),
  (3002, '正位流瑜伽', 1, 1, 60, 200, '以呼吸串联流动体式，改善核心控制与肩背柔韧，零基础友好。', 5.00, 0, 1, 2, 0,    2, 1001, '2026-12-01 10:00:00', '2026-12-01 10:05:00', 1),
  (3003, '杠铃力量塑形', 4, 2, 50, 320, '多关节复合自由重量训练，提升基础代谢与全身肌肉线条。', 5.00, 0, 1, 3, 4001, 2, 1001, '2026-12-01 10:00:00', '2026-12-01 10:05:00', 1);

-- 5) 排课场次（覆盖：可约、已约满可候补、未开售三类典型联调态）
INSERT INTO course_schedule
  (id, venue_id, course_id, coach_id, start_time, end_time, sale_time,
   capacity, booked_count, waitlist_count, price, status, version, remark)
VALUES
  (5001, 2001, 3001, 4001, DATE_ADD(CURDATE(), INTERVAL '2 19:30' DAY_MINUTE), DATE_ADD(CURDATE(), INTERVAL '2 20:15' DAY_MINUTE), DATE_SUB(NOW(), INTERVAL 1 DAY), 20, 4,  0, 49.00, 1, 0, '联调：开放可约场次'),
  (5002, 2001, 3002, 4001, DATE_ADD(CURDATE(), INTERVAL '3 10:00' DAY_MINUTE), DATE_ADD(CURDATE(), INTERVAL '3 11:00' DAY_MINUTE), DATE_SUB(NOW(), INTERVAL 1 DAY), 12, 12, 0, 59.00, 2, 0, '联调：满额可加入候补场次'),
  (5003, 2002, 3003, 4001, DATE_ADD(CURDATE(), INTERVAL '5 19:00' DAY_MINUTE), DATE_ADD(CURDATE(), INTERVAL '5 19:50' DAY_MINUTE), DATE_ADD(NOW(), INTERVAL 2 DAY), 16, 0,  0, 69.00, 0, 0, '联调：未到开售时间场次');

-- 6) 阶梯取消规则（严格对齐 D4/D5 最终参数：≥24h 0%、12~24h 30%、<12h 50%；收费档次卡保留原扣1次不额外扣次）
INSERT INTO cancel_rule
  (id, name, hours_before, fee_ratio, deduct_credits, sort, enabled, remark)
VALUES
  (6001, '开课前24小时及以上免费取消', 24, 0.00, 0, 1, 1, '免费档：全额退现金；次卡返还原扣整次'),
  (6002, '开课前12至24小时取消',       12, 0.30, 0, 2, 1, '收费档：扣30%违约金；次卡保留原扣1次不额外扣次'),
  (6003, '开课前不足12小时取消',        0, 0.50, 0, 3, 1, '收费档兜底：扣50%违约金；次卡保留原扣1次不额外扣次');

-- 7) 优惠券模板
INSERT INTO coupon
  (id, name, type, threshold_amount, discount_amount, discount_ratio,
   total_num, issued_num, used_num, per_user_limit, valid_days, start_time, end_time, status, description)
VALUES
  (7001, '满45减15约课券', 1, 45.00, 15.00, 1.00, 1000, 0, 0, 2, 14, DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_ADD(NOW(), INTERVAL 90 DAY), 1, '全场团课满 45 元立减 15 元'),
  (7002, '9折团课体验券',  2, 0.00,  0.00,  0.90, 500,  0, 0, 2, 14, DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_ADD(NOW(), INTERVAL 90 DAY), 1, '约课实付金额享 9 折优惠'),
  (7003, '次卡立减30元券', 3, 0.00,  30.00, 1.00, 200,  0, 0, 1, 30, DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_ADD(NOW(), INTERVAL 90 DAY), 1, '购买次卡专享立减 30 元');

-- 8) 积分商城商品
INSERT INTO points_goods
  (id, name, cost_points, coupon_id, stock, exchanged_num, description, status, sort)
VALUES
  (8001, '200积分兑9折团课券',   200, 7002, 100, 0, '兑换后自动发放一张 9 折团课体验券', 1, 1),
  (8002, '300积分兑满45减15券', 300, 7001,  50, 0, '高频约课会员专享满减券',          1, 2);

-- 9) 演示会员卡（会员 1003 持有可用 10 次卡）
INSERT INTO membership_card
  (id, card_no, user_id, name, type, total_credits, used_credits, price,
   valid_from, valid_until, status, version, remark)
VALUES
  (1101, 'C20261202000001', 1003, '10次通用团课卡', 1, 10, 0, 299.00,
   NOW(), DATE_ADD(NOW(), INTERVAL 180 DAY), 1, 0, '联调演示次卡');

-- 10) RAG 知识库文档与切片（publish_status=1 且 index_status=2 已索引可检索）
INSERT INTO knowledge_doc
  (id, title, category, summary, content, source, tags, chunk_count, publish_status, index_status, index_fail_reason, publish_time, create_by)
VALUES
  (9001, '力量与搏击训练后科学拉伸指南', '恢复',
   '训练后静态拉伸有助于缓解肌肉紧张与改善关节活动度，但不能替代课前动态热身。',
   '高强度搏击或力量训练后肌肉处于短缩紧张状态，建议进行 5~10 分钟静态拉伸。每个动作缓慢进入拉伸感位置并保持 20~30 秒，切忌弹震式强压；若出现关节锐痛应立即停止。课前应采用动态热身而非长时间静态拉伸。',
   '运动科学公开科普改编', '拉伸,恢复,搏击,力量', 2, 1, 2, '', NOW(), 1001);

INSERT INTO knowledge_chunk
  (id, doc_id, chunk_index, content, content_hash, token_count, vector_key, embedding_model)
VALUES
  (9101, 9001, 0,
   '高强度搏击或力量训练后肌肉处于短缩紧张状态，建议进行 5~10 分钟静态拉伸。',
   'a1b2c3d4e5f60718293a4b5c6d7e8f90112233445566778899aabbccddeeff00', 38,
   'kb:vec:9101', 'bge-m3'),
  (9102, 9001, 1,
   '每个动作缓慢进入拉伸感位置并保持 20~30 秒，切忌弹震式强压；若出现关节锐痛应立即停止。',
   'ffeeddccbbaa99887766554433221100ffeeddccbbaa99887766554433221100', 42,
   'kb:vec:9102', 'bge-m3');

-- 11) 课程审核日志样例
INSERT INTO course_audit_log
  (id, course_id, coach_id, action, from_status, to_status, remark, operator_id, operator_role)
VALUES
  (12001, 3001, 4001, 2, 1, 2, '课程大纲完整，审核通过允许上架', 1001, 2);
