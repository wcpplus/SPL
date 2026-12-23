-- v0.0.8 → v0.0.9：第二期绩效 P5-R4 正式发布地基 + 指标 AI 配置退场 + 账户管理菜单改名
-- （两表 DDL + 六点码 + 菜单种子，含 R4e 强制发布权限；2026-11-26 追加 AI 配置删列与菜单显示名优化）
-- 依据：docs/第二期_绩效/批次记录/P5-详设.md §9.7/§9.8（表结构权威来源）、
--       P5-R4发布结果规则面谈施工方案.md §二/§五（切片编排，D-R4-1~D-R4-6 已拍板）。
-- 内容：
--   1. 新建 perf_rrun 结果规则执行记录（R4b 求值写入、R4c 派发生命周期，本刀只建表）；
--   2. 新建 perf_interview 绩效面谈记录（R4F 双方确认后自动完成，可重开；不建独立改进流程）；
--   3. 六点码：125 正式发布（028 子按钮）、138 强制发布（028 子按钮，独立授权）、
--      134 结果执行记录查询（028 下独立菜单）、135 结果事件手工重试（134 子按钮）、
--      136 面谈管理、137 我的面谈（均为绩效管理根下独立菜单，137 唯一授 ROLE-EMP）；
--   4. 移除指标定义与挂接项目的 AI 辅助配置字段（未上线期拍板直改，运行期从未消费这些配置）。
--   5. “用户管理”菜单显示名改“账户管理”，与 HR“员工管理”区分；不改 ID、路由、权限及授权关系。
-- 权限种子三坑：ACTIONS 列名（非 AUTHKEY）/开工前查库实证 125 与 134~137 全空（最大占用 133）/
--              TREECODE 动态拼父行不写死祖先链。
-- 通配收口：125 种为具体点码后，菜单 028 的 perfCycle* 通配授权对它失效，非超管角色须显式勾选。
-- 幂等：建表 IF NOT EXISTS、点码 NOT EXISTS 可重复执行；末尾版本记录由 runner 防重（version 主键），
--       手工整文件重跑报 alone_app_version 主键冲突属预期。

-- ============================================================
-- 一、perf_rrun 结果规则执行记录（详设 §9.7）
-- 一条 = 一条结果规则对一张考核表命中后的事件派发台账；EXECKEY 唯一键兜底重复发布不重复建行。
-- ============================================================
CREATE TABLE IF NOT EXISTS `perf_rrun` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL DEFAULT '1',
  `NOTE` varchar(512) DEFAULT NULL,
  `RULEID` varchar(32) NOT NULL COMMENT '快照规则 ID（CONFJSON.rrules）',
  `CYCLEID` varchar(32) NOT NULL COMMENT '周期',
  `SHEETID` varchar(32) NOT NULL COMMENT '考核表',
  `EXECKEY` varchar(128) NOT NULL COMMENT '幂等键=RULEID:CYCLEID:SHEETID（最长 98 字符，128 够用）',
  `ACTIONTYPE` varchar(32) NOT NULL COMMENT '目标事件身份（对象.动作）',
  `RSTATE` varchar(1) NOT NULL DEFAULT '0' COMMENT '0待发射/1发射中/2已发射/3待人工核对',
  `ATTEMPTS` int(11) NOT NULL DEFAULT 0 COMMENT '派发次数',
  `MATCHJSON` mediumtext COMMENT '命中证据：连续证据窗口/累计计数/历史摘要，不复制全量历史',
  `PARASJSON` text COMMENT '实际事件参数快照（静态+运行期合并过滤后）',
  `CLAIMTIME` varchar(14) DEFAULT NULL COMMENT '认领（0→1）时刻',
  `EMITTIME` varchar(14) DEFAULT NULL COMMENT '成功发射（→2）时刻',
  `LASTERROR` varchar(1024) DEFAULT NULL COMMENT '最近异常摘要（截断 1024）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_rrun_exec` (`EXECKEY`),
  KEY `idx_perf_rrun_cycle_state` (`CYCLEID`,`RSTATE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- ============================================================
-- 二、perf_interview 绩效面谈记录（每 sheet 至多一条，双方确认后自动完成，含 SSTATE=9 特殊处理表）
-- ============================================================
CREATE TABLE IF NOT EXISTS `perf_interview` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL DEFAULT '1',
  `NOTE` varchar(512) DEFAULT NULL,
  `CYCLEID` varchar(32) NOT NULL COMMENT '周期',
  `SHEETID` varchar(32) NOT NULL COMMENT '考核表（每表至多一条）',
  `INTVDATE` varchar(8) DEFAULT NULL COMMENT '面谈日期 yyyyMMdd',
  `INTERVIEWERKEY` varchar(32) DEFAULT NULL COMMENT '面谈人（考核者）登录名',
  `INTERVIEWERNAME` varchar(64) DEFAULT NULL COMMENT '面谈人姓名快照',
  `RATERCONTENT` mediumtext COMMENT 'R4F 面谈人富文本正文（后端白名单消毒）',
  `RATEECONTENT` mediumtext COMMENT 'R4F 被面谈人富文本反馈（双方不可互写）',
  `CONTENTREV` int(11) NOT NULL DEFAULT 0 COMMENT '页面并发版本，保存正文或显式重开递增',
  `RATEESIGN` varchar(1) NOT NULL DEFAULT '0' COMMENT '本人确认标志，仅专用 sign 写',
  `RATERSIGN` varchar(1) NOT NULL DEFAULT '0' COMMENT '面谈人确认标志，仅专用 sign 写',
  `RATEEREV` int(11) DEFAULT NULL COMMENT '本人确认时的 CONTENTREV',
  `RATERREV` int(11) DEFAULT NULL COMMENT '面谈人确认时的 CONTENTREV',
  `RATEEHASH` varchar(64) DEFAULT NULL COMMENT '本人确认内容的 SHA-256',
  `RATERHASH` varchar(64) DEFAULT NULL COMMENT '面谈人确认内容的 SHA-256',
  `RATEETIME` varchar(14) DEFAULT NULL COMMENT '本人确认时刻',
  `RATERTIME` varchar(14) DEFAULT NULL COMMENT '面谈人确认时刻',
  `FINISHTIME` varchar(14) DEFAULT NULL COMMENT '双方有效确认齐全后自动完成；正常 sheet 同事务 7→8，特殊处理保持 9；重开清 NULL',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_interview_sheet` (`SHEETID`),
  KEY `idx_perf_interview_cycle_finish` (`CYCLEID`,`FINISHTIME`),
  KEY `idx_perf_interview_interviewer` (`INTERVIEWERKEY`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- ============================================================
-- 三、六点码与菜单种子（2026-11-25；全部 NOT EXISTS 幂等，TREECODE 动态拼父行）
-- ============================================================

-- 125 正式发布：028 子按钮（TYPE=2）。种为具体点码后 028 的 perfCycle* 通配对它收口，须显式授权。
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000125', '20261125000000', '20261125000000', 'sysadmin', 'sysadmin',
       '1', 'P5-R4a 正式发布（四闸锁内重查，周期 6→7 结果定格；不授 ROLE-EMP）', '正式发布', 23,
       'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000125'),
       '2', 'perfCycle.publish', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000125');

-- 138 强制发布：028 子按钮（TYPE=2）。独立权限；只越过双期限，原因必填并写 FORCE_PUBLISH 审计。
-- 不授 ROLE-EMP；普通发布 125 与自动扫描器仍要求双期限到期。
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000138', '20261125000000', '20261125000000', 'sysadmin', 'sysadmin',
       '1', 'P5-R4e 强制发布（只越过公示/申诉双期限；零未办结与结果完整仍硬拦截；原因必填）', '强制发布', 24,
       'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000138'),
       '2', 'perfCycle.forcePublish', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000138');

-- 134 结果执行记录查询：028 下独立菜单（TYPE=1，MENUKEY 与前端路由同构 /system/perfrrun）
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000134', '20261125000000', '20261125000000', 'sysadmin', 'sysadmin',
       '1', 'P5-R4 结果规则执行记录查询（命中/派发台账，跨周期筛选；不授 ROLE-EMP）', '结果执行', 24,
       'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000134'),
       '1', 'perfRrule.runQuery', 'FRAME', '/system/perfrrun', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000134');

-- 135 结果事件手工重试：134 子按钮（TYPE=2；仅 RSTATE=3 待人工记录可重试，同 EXECKEY 幂等）
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000135', '20261125000000', '20261125000000', 'sysadmin', 'sysadmin',
       '1', 'P5-R4c 结果事件手工重试（仅待人工记录，三段事务；不授 ROLE-EMP）', '结果事件重试', 1,
       'pf000000000000000000000000000134',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000134') p),
              'pf000000000000000000000000000135'),
       '2', 'perfRrule.runRetry', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000135');

-- 136 绩效面谈：统一参与父菜单（双方填写确认，不提供管理员全量正文视角）
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000136', '20261125000000', '20261125000000', 'sysadmin', 'sysadmin',
       '1', 'R4F 绩效面谈统一参与入口；无管理员全量视角，136/137均须记录双方身份', '绩效面谈', 11,
       'pf000000000000000000000000000001',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000001') p),
              'pf000000000000000000000000000136'),
       '1', 'perfInterview.manage', 'FRAME', '/system/perfinterview', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000136');

-- 137 参与办理：绩效面谈子权限；默认授ROLE-EMP，仅双方身份可读/写。
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000137', '20261125000000', '20261125000000', 'sysadmin', 'sysadmin',
       '1', 'R4F 绩效面谈参与办理（双方身份硬条；默认授ROLE-EMP）', '参与办理', 1,
       'pf000000000000000000000000000136',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000136') p),
              'pf000000000000000000000000000137'),
       '2', 'perfInterview.mine', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000137');

-- R4F 已执行库归一：统一父菜单＋137子参与权限；角色授权ID不变。
UPDATE `farm2_auth_actions` SET NAME='绩效面谈',NOTE='R4F 仅双方参与，无管理员全量正文视角',
  PARENTID='pf000000000000000000000000000001',TYPE='1',MENUKEY='/system/perfinterview',SORTCODE=11
WHERE ID='pf000000000000000000000000000136';
UPDATE `farm2_auth_actions` SET TREECODE=CONCAT(
  (SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions` WHERE ID='pf000000000000000000000000000001') p),
  'pf000000000000000000000000000136')
WHERE ID='pf000000000000000000000000000136';
UPDATE `farm2_auth_actions` SET NAME='参与办理',PARENTID='pf000000000000000000000000000136',
  TREECODE=CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions` WHERE ID='pf000000000000000000000000000136') p),
  'pf000000000000000000000000000137'),TYPE='2',MENUKEY='',SORTCODE=1
WHERE ID='pf000000000000000000000000000137';

-- ROLE-EMP 授权 137（其余五点码管理员档不授；按 ACTIONSID+ROLEID 幂等）
INSERT INTO `farm2_auth_roleaction` (`ID`, `ACTIONSID`, `ROLEID`)
SELECT 'pfra0000000000000000000000000137',
       'pf000000000000000000000000000137',
       (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP')
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_roleaction` ra
                  WHERE ra.ACTIONSID = 'pf000000000000000000000000000137'
                    AND ra.ROLEID = (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP'));

-- ============================================================
-- R4F：项目自动安排＋双方富文本＋参与索引；用户确认无旧面谈数据，直接清旧自由字段。
-- 各DDL用元数据判断存在性，重复执行不会重复加列/索引或重复删列。
-- ============================================================
SET @R4F_PROJECT_COLS := (SELECT GROUP_CONCAT(CONCAT(
  'ADD COLUMN `',REQUIRED_COLS.COLUMN_NAME,'` ',REQUIRED_COLS.COLUMN_TYPE,
  IF(REQUIRED_COLS.IS_NULLABLE='NO',' NOT NULL',' NULL'),
  IF(REQUIRED_COLS.COLUMN_DEFAULT IS NULL,'',CONCAT(' DEFAULT ',QUOTE(REQUIRED_COLS.COLUMN_DEFAULT))),
  IF(REQUIRED_COLS.COLUMN_COMMENT='','',CONCAT(' COMMENT ',QUOTE(REQUIRED_COLS.COLUMN_COMMENT)))
) ORDER BY REQUIRED_COLS.ORDINAL_POSITION) FROM (
  SELECT 'INTERVIEWMODE' AS COLUMN_NAME,'varchar(1)' AS COLUMN_TYPE,'NO' AS IS_NULLABLE,'0' AS COLUMN_DEFAULT,
    'R4F 自动安排：0不安排/1直接上级/2指定人员' AS COLUMN_COMMENT,1 AS ORDINAL_POSITION
  UNION ALL SELECT 'INTERVIEWKEY','varchar(32)','YES',NULL,'统一指定面谈人登录名',2
  UNION ALL SELECT 'INTERVIEWNAME','varchar(64)','YES',NULL,'统一指定面谈人姓名快照',3
) REQUIRED_COLS WHERE NOT EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='perf_project' AND COLUMN_NAME=REQUIRED_COLS.COLUMN_NAME));
SET @R4F_SQL := IF(@R4F_PROJECT_COLS IS NULL,'SELECT 1',CONCAT('ALTER TABLE `perf_project` ',@R4F_PROJECT_COLS));
PREPARE R4F_STMT FROM @R4F_SQL; EXECUTE R4F_STMT; DEALLOCATE PREPARE R4F_STMT;

SET @R4F_INTERVIEW_COLS := (SELECT GROUP_CONCAT(CONCAT('ADD COLUMN `',REQUIRED_COLS.COLUMN_NAME,'` mediumtext NULL')
  ORDER BY REQUIRED_COLS.ORDINAL_POSITION) FROM (
  SELECT 'RATERCONTENT' AS COLUMN_NAME,1 AS ORDINAL_POSITION
  UNION ALL SELECT 'RATEECONTENT',2
) REQUIRED_COLS WHERE NOT EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='perf_interview' AND COLUMN_NAME=REQUIRED_COLS.COLUMN_NAME));
SET @R4F_SQL := IF(@R4F_INTERVIEW_COLS IS NULL,'SELECT 1',CONCAT('ALTER TABLE `perf_interview` ',@R4F_INTERVIEW_COLS));
PREPARE R4F_STMT FROM @R4F_SQL; EXECUTE R4F_STMT; DEALLOCATE PREPARE R4F_STMT;

SET @R4F_INDEX := (SELECT COUNT(1) FROM INFORMATION_SCHEMA.STATISTICS
WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='perf_interview' AND INDEX_NAME='idx_perf_interview_interviewer');
SET @R4F_SQL := IF(@R4F_INDEX=0,'ALTER TABLE `perf_interview` ADD KEY `idx_perf_interview_interviewer` (`INTERVIEWERKEY`)','SELECT 1');
PREPARE R4F_STMT FROM @R4F_SQL; EXECUTE R4F_STMT; DEALLOCATE PREPARE R4F_STMT;

SET @R4F_DROP_COLS := (SELECT GROUP_CONCAT(CONCAT('DROP COLUMN `',COLUMN_NAME,'`') ORDER BY ORDINAL_POSITION)
FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='perf_interview'
AND COLUMN_NAME IN ('HIGHLIGHTS','SHORTCOMINGS','SHORTPLAN','LONGPLAN','NEXTGOALS','SUPPORTNEEDS'));
SET @R4F_SQL := IF(@R4F_DROP_COLS IS NULL,'SELECT 1',CONCAT('ALTER TABLE `perf_interview` ',@R4F_DROP_COLS));
PREPARE R4F_STMT FROM @R4F_SQL; EXECUTE R4F_STMT; DEALLOCATE PREPARE R4F_STMT;

-- R4F 二次简化：双方确认即自动完成，移除改进跟踪/验收字段；管理端只保留重开与删除。
-- 已执行库按元数据幂等收编：先替换依赖 PSTATE 的旧索引，再删旧列。
SET @R4F_SIMPLE_INDEX := (SELECT COUNT(1) FROM INFORMATION_SCHEMA.STATISTICS
WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='perf_interview' AND INDEX_NAME='idx_perf_interview_cycle_finish');
SET @R4F_SQL := IF(@R4F_SIMPLE_INDEX=0,
  'ALTER TABLE `perf_interview` ADD KEY `idx_perf_interview_cycle_finish` (`CYCLEID`,`FINISHTIME`)','SELECT 1');
PREPARE R4F_STMT FROM @R4F_SQL; EXECUTE R4F_STMT; DEALLOCATE PREPARE R4F_STMT;

SET @R4F_SIMPLE_INDEX := (SELECT COUNT(1) FROM INFORMATION_SCHEMA.STATISTICS
WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='perf_interview' AND INDEX_NAME='idx_perf_interview_cycle_state');
SET @R4F_SQL := IF(@R4F_SIMPLE_INDEX>0,
  'ALTER TABLE `perf_interview` DROP INDEX `idx_perf_interview_cycle_state`','SELECT 1');
PREPARE R4F_STMT FROM @R4F_SQL; EXECUTE R4F_STMT; DEALLOCATE PREPARE R4F_STMT;

SET @R4F_SIMPLE_DROP_COLS := (SELECT GROUP_CONCAT(CONCAT('DROP COLUMN `',COLUMN_NAME,'`') ORDER BY ORDINAL_POSITION)
FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='perf_interview'
AND COLUMN_NAME IN ('IMPROVEITEMS','IMPROVESUPPORT','DEADLINE','PSTATE',
  'ACCEPTRESULT','ACCEPTTIME','ACCEPTKEY','ACCEPTNAME'));
SET @R4F_SQL := IF(@R4F_SIMPLE_DROP_COLS IS NULL,'SELECT 1',
  CONCAT('ALTER TABLE `perf_interview` ',@R4F_SIMPLE_DROP_COLS));
PREPARE R4F_STMT FROM @R4F_SQL; EXECUTE R4F_STMT; DEALLOCATE PREPARE R4F_STMT;

-- ============================================================
-- 四、指标 AI 配置退场（2026-11-26）
-- 删除 perf_indicator 四列与 perf_gitem 两列；仅移除已废止的配置存储，不改评分、公式或运行数据。
-- 各列按 INFORMATION_SCHEMA 判断存在性，重复执行不会重复删列。
-- ============================================================
SET @PERF_AI_DROP_INDICATOR_COLS := (SELECT GROUP_CONCAT(CONCAT('DROP COLUMN `',COLUMN_NAME,'`')
  ORDER BY ORDINAL_POSITION) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='perf_indicator'
    AND COLUMN_NAME IN ('AIENABLE','AICLIENT','AISYSPROMPT','AIPROMPT'));
SET @PERF_AI_SQL := IF(@PERF_AI_DROP_INDICATOR_COLS IS NULL,'SELECT 1',
  CONCAT('ALTER TABLE `perf_indicator` ',@PERF_AI_DROP_INDICATOR_COLS));
PREPARE PERF_AI_STMT FROM @PERF_AI_SQL; EXECUTE PERF_AI_STMT; DEALLOCATE PREPARE PERF_AI_STMT;

SET @PERF_AI_DROP_GITEM_COLS := (SELECT GROUP_CONCAT(CONCAT('DROP COLUMN `',COLUMN_NAME,'`')
  ORDER BY ORDINAL_POSITION) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='perf_gitem'
    AND COLUMN_NAME IN ('AIENABLE','AIJSON'));
SET @PERF_AI_SQL := IF(@PERF_AI_DROP_GITEM_COLS IS NULL,'SELECT 1',
  CONCAT('ALTER TABLE `perf_gitem` ',@PERF_AI_DROP_GITEM_COLS));
PREPARE PERF_AI_STMT FROM @PERF_AI_SQL; EXECUTE PERF_AI_STMT; DEALLOCATE PREPARE PERF_AI_STMT;

-- ============================================================
-- 五、用户管理菜单改名“账户管理”（2026-11-26）
-- 仅改显示名，与 HR“员工管理”区分；ID/MENUKEY/ACTIONS/角色授权关系全部不变。
-- ============================================================
UPDATE `farm2_auth_actions` SET `NAME` = '账户管理'
WHERE ID = 'debf90dec7a542ca8e500f43fca67a8e' AND `NAME` = '用户管理';

INSERT INTO `alone_app_version` VALUES ('v0.0.9', now(), 'USERNAME');
