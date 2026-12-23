-- v0.0.9 → v0.1.0：考核项目发布状态（草稿/已发布两态，仅已发布可启动周期）
-- 依据：docs/第二期_绩效/批次记录/考核项目发布状态施工方案.md（PUB-1~PUB-10 拍板口径）。
-- 内容：
--   1. perf_project 加 PUBSTATE 列（0 草稿/1 已发布，默认 0）；存量项目一次性刷 1（PUB-3）；
--   2. 权限点 139 考核项目发布撤回（perfProject.publish，026 子按钮 TYPE=2，SORTCODE=32）。
-- 权限种子三坑：ACTIONS 列名（非 AUTHKEY）/开工前查库实证最大占用 138、139 空号/
--              TREECODE 动态拼父行不写死祖先链。
-- 通配收口：139 种为具体点码后，菜单 026 的 perfProject* 通配对它失效，非超管角色须显式勾选
--          （与 v0.0.9 的 125 perfCycle.publish 同机制，超管 type=3 天然全通不受影响）。
-- 幂等：加列与存量刷新同挂"列不存在"条件闸，重跑两个分支均退化为 SELECT 1，
--       不会把升级后手工撤回的项目重新刷回已发布；点码 NOT EXISTS 可重复执行；
--       末尾版本记录由 runner 防重（version 主键），手工整文件重跑报 alone_app_version 主键冲突属预期。

-- ============================================================
-- 一、perf_project 加发布状态列 + 存量刷已发布（PUB-1/PUB-3）
-- ============================================================
SET @PERF_PUBSTATE_COL := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='perf_project' AND COLUMN_NAME='PUBSTATE');

-- 列不存在才加（AFTER STATE，与通用状态列相邻）
SET @PERF_PUBSTATE_DDL := IF(@PERF_PUBSTATE_COL=0,
  'ALTER TABLE `perf_project` ADD COLUMN `PUBSTATE` varchar(2) NOT NULL DEFAULT ''0'' COMMENT ''发布状态：0草稿、1已发布；仅已发布可启动周期，方案配置保存后自动回0'' AFTER `STATE`',
  'SELECT 1');
PREPARE PERF_PUBSTATE_DDL_STMT FROM @PERF_PUBSTATE_DDL;
EXECUTE PERF_PUBSTATE_DDL_STMT;
DEALLOCATE PREPARE PERF_PUBSTATE_DDL_STMT;

-- 存量刷已发布只允许在"首次加列"时发生：同挂列不存在条件闸，
-- 重跑时列已在，退化为 SELECT 1，避免回啃升级后的手工撤回状态
SET @PERF_PUBSTATE_SEED := IF(@PERF_PUBSTATE_COL=0,
  'UPDATE `perf_project` SET `PUBSTATE` = ''1'' WHERE `STATE` <> ''9''',
  'SELECT 1');
PREPARE PERF_PUBSTATE_SEED_STMT FROM @PERF_PUBSTATE_SEED;
EXECUTE PERF_PUBSTATE_SEED_STMT;
DEALLOCATE PREPARE PERF_PUBSTATE_SEED_STMT;

-- ============================================================
-- 二、权限点 139 考核项目发布撤回（026 考核项目菜单子按钮，NOT EXISTS 幂等）
-- ============================================================
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000139', '20261126000000', '20261126000000', 'sysadmin', 'sysadmin',
       '1', '考核项目发布/撤回（发布=强制校验通过；撤回仅拦新周期，不影响在跑周期）', '考核项目发布撤回', 32,
       'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000139'),
       '2', 'perfProject.publish', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000139');

INSERT INTO `alone_app_version` VALUES ('v0.1.0', now(), 'USERNAME');
