-- v0.1.1 → v0.1.2：考核周期归档（数据库瘦身＋磁盘完整留档）
-- 依据：docs/第二期_绩效/批次记录/考核周期归档详设.md v2.1。
-- 内容：perf_cycle 归档索引与周期摘要、perf_sheet 人员摘要、归档权限 148。
-- 注意：info.properties 的版本号由用户维护；本脚本只登记升级版本。
-- 本脚本只加在线统计/索引字段，不导出或删除任何业务数据。
-- 所有加列和索引均带 information_schema 条件闸，可重复执行。

-- ============================================================
-- 一、perf_cycle：独立归档标记与归档包索引
-- ============================================================
SET @C := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='perf_cycle' AND COLUMN_NAME='ARCHSTATE');
SET @S := IF(@C=0,
  'ALTER TABLE `perf_cycle` ADD COLUMN `ARCHSTATE` char(1) NOT NULL DEFAULT ''0'' COMMENT ''归档状态：0非归档、1已归档；CSTATE仍保持7'' AFTER `ISLATEST`',
  'SELECT 1');
PREPARE ST FROM @S; EXECUTE ST; DEALLOCATE PREPARE ST;

SET @C := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='perf_cycle' AND COLUMN_NAME='ARCHTIME');
SET @S := IF(@C=0,
  'ALTER TABLE `perf_cycle` ADD COLUMN `ARCHTIME` varchar(14) NULL COMMENT ''归档完成时刻yyyyMMddHHmmss'' AFTER `ARCHSTATE`',
  'SELECT 1');
PREPARE ST FROM @S; EXECUTE ST; DEALLOCATE PREPARE ST;

SET @C := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='perf_cycle' AND COLUMN_NAME='ARCHUSERKEY');
SET @S := IF(@C=0,
  'ALTER TABLE `perf_cycle` ADD COLUMN `ARCHUSERKEY` varchar(64) NULL COMMENT ''归档操作人loginname'' AFTER `ARCHTIME`',
  'SELECT 1');
PREPARE ST FROM @S; EXECUTE ST; DEALLOCATE PREPARE ST;

SET @C := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='perf_cycle' AND COLUMN_NAME='ARCHREV');
SET @S := IF(@C=0,
  'ALTER TABLE `perf_cycle` ADD COLUMN `ARCHREV` int NOT NULL DEFAULT 0 COMMENT ''离线格式与在线摘要规则版本'' AFTER `ARCHUSERKEY`',
  'SELECT 1');
PREPARE ST FROM @S; EXECUTE ST; DEALLOCATE PREPARE ST;

SET @C := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='perf_cycle' AND COLUMN_NAME='ARCHPACKID');
SET @S := IF(@C=0,
  'ALTER TABLE `perf_cycle` ADD COLUMN `ARCHPACKID` varchar(64) NULL COMMENT ''归档包逻辑标识'' AFTER `ARCHREV`',
  'SELECT 1');
PREPARE ST FROM @S; EXECUTE ST; DEALLOCATE PREPARE ST;

SET @C := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='perf_cycle' AND COLUMN_NAME='ARCHPACKPATH');
SET @S := IF(@C=0,
  'ALTER TABLE `perf_cycle` ADD COLUMN `ARCHPACKPATH` varchar(1024) NULL COMMENT ''归档包最终绝对路径，仅后端内部使用'' AFTER `ARCHPACKID`',
  'SELECT 1');
PREPARE ST FROM @S; EXECUTE ST; DEALLOCATE PREPARE ST;

SET @C := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='perf_cycle' AND COLUMN_NAME='ARCHHASH');
SET @S := IF(@C=0,
  'ALTER TABLE `perf_cycle` ADD COLUMN `ARCHHASH` varchar(64) NULL COMMENT ''完整归档包SHA-256'' AFTER `ARCHPACKPATH`',
  'SELECT 1');
PREPARE ST FROM @S; EXECUTE ST; DEALLOCATE PREPARE ST;

SET @C := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='perf_cycle' AND COLUMN_NAME='ARCHSUMMARYJSON');
SET @S := IF(@C=0,
  'ALTER TABLE `perf_cycle` ADD COLUMN `ARCHSUMMARYJSON` text NULL COMMENT ''周期级轻量统计与导出清理计数，列表不返回'' AFTER `ARCHHASH`',
  'SELECT 1');
PREPARE ST FROM @S; EXECUTE ST; DEALLOCATE PREPARE ST;

-- ============================================================
-- 二、perf_sheet：人员级轻量过程统计摘要
-- ============================================================
SET @C := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='perf_sheet' AND COLUMN_NAME='ARCHSTATJSON');
SET @S := IF(@C=0,
  'ALTER TABLE `perf_sheet` ADD COLUMN `ARCHSTATJSON` text NULL COMMENT ''归档时生成的人员级轻量统计摘要，非归档为空'' AFTER `MGRCONFIRMTIME`',
  'SELECT 1');
PREPARE ST FROM @S; EXECUTE ST; DEALLOCATE PREPARE ST;

-- ============================================================
-- 三、审计在产生时固化周期归属，解决已删除对象归档漏账
-- ============================================================
SET @C := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='perf_audit' AND COLUMN_NAME='CYCLEID');
SET @S := IF(@C=0,
  'ALTER TABLE `perf_audit` ADD COLUMN `CYCLEID` varchar(32) NULL COMMENT ''审计产生时固化的周期归属，全局/历史未知为空'' AFTER `OPTIME`',
  'SELECT 1');
PREPARE ST FROM @S; EXECUTE ST; DEALLOCATE PREPARE ST;

SET @C := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='perf_audit' AND INDEX_NAME='idx_perf_audit_cycle');
SET @S := IF(@C=0,
  'ALTER TABLE `perf_audit` ADD INDEX `idx_perf_audit_cycle` (`CYCLEID`,`ID`)',
  'SELECT 1');
PREPARE ST FROM @S; EXECUTE ST; DEALLOCATE PREPARE ST;

-- ============================================================
-- 四、列表分档与项目树计数索引
-- ============================================================
SET @C := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='perf_cycle' AND INDEX_NAME='idx_perf_cycle_arch_ctime');
SET @S := IF(@C=0,
  'ALTER TABLE `perf_cycle` ADD INDEX `idx_perf_cycle_arch_ctime` (`ARCHSTATE`,`CTIME`)',
  'SELECT 1');
PREPARE ST FROM @S; EXECUTE ST; DEALLOCATE PREPARE ST;

SET @C := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='perf_cycle' AND INDEX_NAME='idx_perf_cycle_arch_project');
SET @S := IF(@C=0,
  'ALTER TABLE `perf_cycle` ADD INDEX `idx_perf_cycle_arch_project` (`ARCHSTATE`,`PROJECTID`)',
  'SELECT 1');
PREPARE ST FROM @S; EXECUTE ST; DEALLOCATE PREPARE ST;

-- ============================================================
-- 五、权限点 148：归档操作（028 子按钮，不默认授予员工）
-- 开工前复核 ID=pf...148 与 ACTIONS=perfCycle.archive 均未占用。
-- ============================================================
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000148', '20261130000000', '20261130000000', 'sysadmin', 'sysadmin',
       '1', '已发布周期不可逆归档：完整离盘并校验后清理在线过程数据；不包含查看报表权限', '周期归档', 30,
       'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000148'),
       '2', 'perfCycle.archive', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (
  SELECT 1 FROM `farm2_auth_actions`
  WHERE ID = 'pf000000000000000000000000000148' OR ACTIONS = 'perfCycle.archive'
);

-- 重复执行安全：版本已登记时跳过，DDL 各段本身均带 information_schema 条件闸
INSERT INTO `alone_app_version` (version, update_time, update_user)
SELECT 'v0.1.2', now(), 'USERNAME'
WHERE NOT EXISTS (SELECT 1 FROM `alone_app_version` WHERE version='v0.1.2');
