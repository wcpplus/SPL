-- v0.0.3 → v0.0.4：flow_define 加排序号（位次制：同分类内 1 起连续位次，发起中心/快捷发起组内展示顺序）
-- DDL/初始化块幂等可重复执行（MySQL 无 ADD COLUMN IF NOT EXISTS，用 information_schema 判存在）；
-- 末尾版本记录由 runner 防重（version 主键），手工整文件重跑会在 INSERT 报主键冲突，属预期
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'flow_define' AND COLUMN_NAME = 'SORTCODE');
SET @sql := IF(@col = 0,
  'ALTER TABLE `flow_define` ADD COLUMN `SORTCODE` int(11) NOT NULL DEFAULT 0 COMMENT ''排序号（发起中心/快捷发起同分类组内升序，越小越靠前）'' AFTER `STARTINTRO`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 存量初始化：存在 SORTCODE=0（刚加列未初始化）时，全表按 分类+创建时间 重排为 1..n 连续位次（位次制，见数据库设计规范）。
-- 守卫=存在 0 才执行：升级后代码写入均 ≥1（0 不会再现），故已初始化的库重跑本脚本恒走 SELECT 1 不动数据。
SET @zeros := (SELECT COUNT(*) FROM `flow_define` WHERE SORTCODE = 0);
SET @sql := IF(@zeros > 0,
  'UPDATE `flow_define` f
   JOIN (SELECT ID, (@rn := IF(@cat = CATEGORYID, @rn + 1, 1)) AS rn, (@cat := CATEGORYID) AS c
         FROM (SELECT ID, CATEGORYID FROM `flow_define` ORDER BY CATEGORYID, CTIME, ID LIMIT 999999999) s,
              (SELECT @rn := 0, @cat := NULL) v) t ON f.ID = t.ID
   SET f.SORTCODE = t.rn',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

INSERT INTO `alone_app_version` VALUES ('v0.0.4',  now(), 'USERNAME');
