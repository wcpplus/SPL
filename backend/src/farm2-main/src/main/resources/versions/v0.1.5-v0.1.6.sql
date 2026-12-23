-- v0.1.5 → v0.1.6：点评面谈单方化（P6-8）
-- 背景：
--   R4F 版点评面谈要求点评人与被点评人双方分别填写、分别确认，第二方确认后才自动完成。
--   实际使用中员工不确认会把点评面谈长期挂起，上级需要反复催办。拍板改为：点评人单方填写
--   绩效点评并确认提交即完成；被点评人不填、不确认、不产生待办，仅保留只读查看
--   （上级提交后才可见点评正文，未提交显示占位）。
-- 口径：
--   1. 删除员工侧 5 个结构列：反馈正文、确认标志、确认版本、内容指纹、确认时刻。
--   2. 点评人侧 RATER* 四列成为唯一一套确认指纹；完成判定收敛为 RATERSIGN='1' 单签。
--   3. R4F 上线时已确认无历史业务数据，员工侧列内仅有测试内容，随 DROP 直接清掉，
--      不做数据迁移。
-- DDL 幂等：MySQL 无 DROP COLUMN IF EXISTS，用 information_schema 判存在（同既有 versions 惯例）。
-- 注意：info.properties 的版本号由用户维护；本脚本只登记升级版本。

-- ---------- 1. perf_interview 删除员工侧 5 列（逐列判存在，重复执行安全） ----------
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_interview' AND COLUMN_NAME = 'RATEECONTENT');
SET @sql := IF(@col > 0, 'ALTER TABLE `perf_interview` DROP COLUMN `RATEECONTENT`', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_interview' AND COLUMN_NAME = 'RATEESIGN');
SET @sql := IF(@col > 0, 'ALTER TABLE `perf_interview` DROP COLUMN `RATEESIGN`', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_interview' AND COLUMN_NAME = 'RATEEREV');
SET @sql := IF(@col > 0, 'ALTER TABLE `perf_interview` DROP COLUMN `RATEEREV`', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_interview' AND COLUMN_NAME = 'RATEEHASH');
SET @sql := IF(@col > 0, 'ALTER TABLE `perf_interview` DROP COLUMN `RATEEHASH`', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_interview' AND COLUMN_NAME = 'RATEETIME');
SET @sql := IF(@col > 0, 'ALTER TABLE `perf_interview` DROP COLUMN `RATEETIME`', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------- 2. 表与保留列注释收口为单方口径（列定义原样复述，仅改 COMMENT） ----------
ALTER TABLE `perf_interview` COMMENT '点评面谈记录（P6-8 单方版：每 sheet 至多一条，点评人填写确认即完成，员工只读查看）';

ALTER TABLE `perf_interview`
  MODIFY COLUMN `RATERCONTENT` mediumtext COMMENT '点评人富文本正文（后端白名单消毒）',
  MODIFY COLUMN `CONTENTREV` int(11) NOT NULL DEFAULT 0 COMMENT '页面并发版本，点评人保存正文或显式重开递增',
  MODIFY COLUMN `RATERSIGN` varchar(1) NOT NULL DEFAULT '0' COMMENT '点评人确认标志（单方定稿，仅专用 sign 写）',
  MODIFY COLUMN `FINISHTIME` varchar(14) DEFAULT NULL COMMENT '点评人确认提交后写入；正常 sheet 同事务 7→8，特殊处理保持 9；重开清 NULL';

-- ---------- 3. 菜单 136 改名：绩效面谈 → 点评面谈（P6-8 提法统一；137 子权限名“参与办理”不含面谈，不动） ----------
-- 带 NAME='绩效面谈' 条件做幂等：重跑时已是新名则 0 行影响，不覆盖人工后续调整。
UPDATE `farm2_auth_actions`
SET NAME = '点评面谈',
    NOTE = 'P6-8 点评面谈统一参与入口；无管理员全量视角，136/137均须记录身份，点评人办理、被点评人只读'
WHERE ID = 'pf000000000000000000000000000136' AND NAME = '绩效面谈';

-- ---------- 4. 版本登记（重复执行安全：版本已登记时跳过） ----------
INSERT INTO `alone_app_version` (version, update_time, update_user)
SELECT 'v0.1.6', now(), 'USERNAME'
WHERE NOT EXISTS (SELECT 1 FROM `alone_app_version` WHERE version='v0.1.6');
