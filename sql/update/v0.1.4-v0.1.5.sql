-- v0.1.4 → v0.1.5：流程发起资格新增"任职状态"维度（flow_define.EMPSTATUS）
-- 背景：
--   原有发起范围只能按角色/HR 岗位控制谁能发起，无法表达"转正流程仅试用期员工可发起"这类
--   按任职状态区分的诉求。新增列存放允许发起的任职状态码集合（逗号分隔），与原发起范围是
--   "与"关系：两道资格都通过才能发起。
-- 口径：
--   1. 状态码与 HrEmpStatusClassifier 单点一致：0未入职/1试用/2正式/3离职/4退休。
--   2. 空值/空串=不限制（兼容全部存量流程，无需刷数据）；状态由 HR 侧生命周期台账实时推导，
--      无 HR 档案账号（如管理员）按 0未入职 处理。
--   3. 该配置与 SCOPETYPE/SCOPEKEYS 同属定义级字段，不随流程版本冻结，改后实时生效。
-- DDL 幂等：MySQL 无 ADD COLUMN IF NOT EXISTS，用 information_schema 判存在（同 v0.0.3-v0.0.4 惯例）。
-- 注意：info.properties 的版本号由用户维护；本脚本只登记升级版本。

-- ---------- 1. flow_define 增列 EMPSTATUS ----------
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'flow_define' AND COLUMN_NAME = 'EMPSTATUS');
SET @sql := IF(@col = 0,
  'ALTER TABLE `flow_define` ADD COLUMN `EMPSTATUS` varchar(32) DEFAULT NULL COMMENT ''发起资格-任职状态码逗号串（0未入职/1试用/2正式/3离职/4退休；空=不限制），与SCOPETYPE范围是与关系'' AFTER `SCOPEKEYS`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------- 2. 版本登记（重复执行安全：版本已登记时跳过） ----------
INSERT INTO `alone_app_version` (version, update_time, update_user)
SELECT 'v0.1.5', now(), 'USERNAME'
WHERE NOT EXISTS (SELECT 1 FROM `alone_app_version` WHERE version='v0.1.5');
