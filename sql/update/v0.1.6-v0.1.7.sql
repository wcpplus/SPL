-- v0.1.6 → v0.1.7：P8-2 阶段进入事件与通知人数留痕
-- 背景：
--   绩效消息模式重构（P8 系列）。事件可携带接收人名单（P8-1 已交付，名单不入库），
--   本批在事件日志主表增加"计划通知人数"列，只存人数不存具体人，事件详情可查覆盖规模。
-- 口径：
--   1. 列名 RECEIVERCOUNT 无下划线——SuperDao 反射仅 toUpperCase() 不插下划线
--      （FarmBeanUtils.copyProperties），Java 字段 receiverCount 直接映射该列；
--      farm2_auth_eventlog 既有列（ACTIONTYPE/USERKEY/OUSERKEY 等）同为无下划线风格。
--   2. 无名单事件该列为 NULL；实际送达可能因跳过本人/5 秒去重更少，以用户消息表为准。
-- DDL 幂等：information_schema 判存 + PREPARE 家范式（versions 流水线按分号切句，禁用存储过程/DELIMITER）。
-- 注意：info.properties 的版本号由用户维护；本脚本只登记升级版本，版本号待用户最终拍板。

-- ---------- 1. farm2_auth_eventlog 加 RECEIVERCOUNT 列（判存，重复执行安全） ----------
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'farm2_auth_eventlog'
               AND COLUMN_NAME = 'RECEIVERCOUNT');
SET @sql := IF(@col = 0,
  'ALTER TABLE `farm2_auth_eventlog` ADD COLUMN `RECEIVERCOUNT` int DEFAULT NULL COMMENT ''计划通知人数（事件携带名单 size，不含具体人；无名单为 NULL）''',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------- 2. 版本登记（重复执行安全：版本已登记时跳过；版本号待用户拍板后定稿） ----------
INSERT INTO `alone_app_version` (version, update_time, update_user)
SELECT 'v0.1.7', now(), 'USERNAME'
WHERE NOT EXISTS (SELECT 1 FROM `alone_app_version` WHERE version='v0.1.7');
