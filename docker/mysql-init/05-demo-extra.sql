-- ============================================================================
-- ClassFit Docker 演示增强种子脚本（05-demo-extra.sql）
-- 全部排课与权益时间均基于 CURDATE()/NOW() 动态计算，首次启动自动注入，永不过期
-- 幂等写入（INSERT IGNORE），不改动 01-classfit_init.sql 原有基础 ID
-- ============================================================================

SET NAMES utf8mb4;
USE classfit;

-- 1) 补充会员 B（用于双人拼团与候补顺延演示）与第二位教练账号
INSERT IGNORE INTO `user`
  (id, phone, password, nickname, real_name, gender, role, status, credit_score, points)
VALUES
  (1004, '13800000004', 'BCRYPT_INIT_ClassFit@123', '会员小晴', '陈晴', 2, 0, 1, 100, 260),
  (1005, '13800000005', 'BCRYPT_INIT_ClassFit@123', '教练Mia',  '林教练', 2, 1, 1, 100, 0);

INSERT IGNORE INTO coach
  (id, user_id, real_name, gender, intro, specialties, years, rating, review_count, status, sort)
VALUES
  (4002, 1005, '林教练', 2, '全美瑜伽联盟 RYT-500 认证导师，专注普拉提核心与肩颈理疗', '瑜伽,普拉提,拉伸', 6, 4.95, 12, 1, 2);

-- 2) 补充已审核上架的精品课程，让课程库画面更饱满
INSERT IGNORE INTO course
  (id, name, type, difficulty, duration_minutes, calories, description, avg_rating, review_count, status, sort, coach_id, audit_status, audit_by, audit_time, publish_time, version)
VALUES
  (3004, '核心普拉提塑形', 1, 1, 50, 240, '深层腹横肌与骨盆稳定训练，改善体态并强化脊柱支撑。', 4.90, 8, 1, 4, 4002, 2, 1001, NOW(), NOW(), 1),
  (3005, 'HIIT 高效燃脂体能', 3, 3, 45, 520, '短间歇爆发循环训练，快速拉升心肺耐力与后燃效应。', 4.95, 11, 1, 5, 4001, 2, 1001, NOW(), NOW(), 1);

-- 3) 补充覆盖当天及未来 4 天的动态排课（含今日可约/核销场次、多场馆可选场次）
INSERT IGNORE INTO course_schedule
  (id, venue_id, course_id, coach_id, start_time, end_time, sale_time,
   capacity, booked_count, waitlist_count, price, status, version, remark)
VALUES
  (5004, 2001, 3004, 4002, DATE_ADD(CURDATE(), INTERVAL '0 20:00' DAY_MINUTE), DATE_ADD(CURDATE(), INTERVAL '0 20:50' DAY_MINUTE), DATE_SUB(NOW(), INTERVAL 2 DAY), 15, 3, 0, 45.00, 1, 0, '演示：今日晚间普拉提可约场次'),
  (5005, 2002, 3005, 4001, DATE_ADD(CURDATE(), INTERVAL '1 19:00' DAY_MINUTE), DATE_ADD(CURDATE(), INTERVAL '1 19:45' DAY_MINUTE), DATE_SUB(NOW(), INTERVAL 1 DAY), 16, 5, 0, 55.00, 1, 0, '演示：明日天河环贸店燃脂体能'),
  (5006, 2001, 3001, 4001, DATE_ADD(CURDATE(), INTERVAL '1 20:30' DAY_MINUTE), DATE_ADD(CURDATE(), INTERVAL '1 21:15' DAY_MINUTE), DATE_SUB(NOW(), INTERVAL 1 DAY), 12, 2, 0, 39.00, 1, 0, '演示：明日滨江旗舰店拼团/约课推荐场次'),
  (5007, 2002, 3002, 4002, DATE_ADD(CURDATE(), INTERVAL '4 10:30' DAY_MINUTE), DATE_ADD(CURDATE(), INTERVAL '4 11:30' DAY_MINUTE), DATE_SUB(NOW(), INTERVAL 1 DAY), 14, 1, 0, 52.00, 1, 0, '演示：本周日正位流瑜伽');

-- 4) 为会员 B（1004）补充一张可用次卡，方便双人拼团/约课切换演示
INSERT IGNORE INTO membership_card
  (id, card_no, user_id, name, type, total_credits, used_credits, price,
   valid_from, valid_until, status, version, remark)
VALUES
  (1102, 'C20261202000002', 1004, '5次精品团课体验卡', 1, 5, 0, 169.00,
   NOW(), DATE_ADD(NOW(), INTERVAL 180 DAY), 1, 0, '演示会员B次卡');
