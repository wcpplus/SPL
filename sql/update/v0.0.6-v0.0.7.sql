-- v0.0.6 → v0.0.7：第二期绩效 P5-R3a 申诉地基（表与权限种子）
-- 依据：docs/第二期_绩效/批次记录/P5-详设.md §9.3/§9.4/§20.1~20.4（v0.21 R3 补记，D1~D11 拍板）
--       docs/第二期_绩效/批次记录/P5-R3申诉施工方案.md §三 R3a 范围。
-- 内容：
--   1. perf_appeal 申诉工单表（§9.3 全列 + §20.3 增量三列 CANCELSOURCE/NOTIFYJSON/EVIDENCEJSON，
--      五索引；uk_perf_appeal_work(SHEETID,WORKGUARD) 借 MySQL 唯一索引多 NULL 共存语义，
--      实现同考核表多条 1 态排队、同时仅一条 WORKGUARD='1' 进 2/3 修改通道）；
--   2. perf_appeal_log 申诉处理日志表（§9.4，ACTION 十值含 R3 新增 WITHDRAW/VOID，只追加）；
--   3. 点码 128~132 播种（125 留 R4 不占；开工前已查库实证 125/128~132 全空）：
--      128 perfAppeal.mine 我的申诉（挂菜单 095 子按钮，授 ROLE-EMP）；
--      129 perfAppeal.receive 申诉受理（独立一级菜单，挂 001，SORTCODE=9）；
--      130 perfAppeal.assign 申诉分派（129 子按钮）；
--      131 perfAppeal.handle 申诉处理（独立一级菜单，挂 001，SORTCODE=10）；
--      132 perfAppeal.void 申诉作废（129 子按钮）；
--      两个一级菜单页面分别在 R3b/R3c 交付，本刀只种菜单与权限。
-- DDL/种子块均幂等可重复执行（IF NOT EXISTS / NOT EXISTS）；
-- 末尾版本记录由 runner 防重（version 主键），手工整文件重跑会在 INSERT 报主键冲突，属预期。

-- ---------- 1. perf_appeal 申诉工单 ----------
CREATE TABLE IF NOT EXISTS `perf_appeal` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL DEFAULT '1' COMMENT '骨架状态（恒1；工单取消走 ASTATE=5，不逻辑删）',
  `NOTE` varchar(512) DEFAULT NULL,
  `CYCLEID` varchar(32) NOT NULL COMMENT '周期',
  `SHEETID` varchar(32) NOT NULL COMMENT '考核表',
  `OBJKEY` varchar(32) NOT NULL COMMENT '被考核人 loginname，仅服务端鉴权，不进本人 DTO',
  `OBJNAME` varchar(64) NOT NULL COMMENT '被考核人姓名冗余',
  `REASON` text NOT NULL COMMENT '申诉理由（服务端封顶 4000 字，removeEmoji）',
  `SOURCE` varchar(1) NOT NULL DEFAULT '1' COMMENT '1本人提交/2受理台代登记',
  `CONTACTWAY` varchar(16) NOT NULL DEFAULT 'SELF' COMMENT 'SELF本人/PHONE电话/OFFLINE线下/EMAIL邮件/OTHER其他',
  `PROXYREASON` varchar(512) DEFAULT NULL COMMENT '代登记原因；SOURCE=2 必填',
  `ASTATE` varchar(2) NOT NULL DEFAULT '1' COMMENT '1待受理/2待处理/3处理中/4已办结/5已终止',
  `RESOLVERKEY` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '当前处理人 loginname',
  `RESOLVERNAME` varchar(64) DEFAULT NULL COMMENT '处理人姓名冗余',
  `DEADLINE` varchar(14) NOT NULL COMMENT '受理截止时刻快照（复制 cycle.APPEALEND）',
  `DRAFTMETAJSON` text COMMENT '当前逻辑草稿的快照定位/UTF-8字节数/块数/SHA-256/schemaVersion；大内容存 perf_rsnapshot_chunk',
  `DRAFTREV` int(11) DEFAULT NULL COMMENT '草稿基于的全场 RESULTREV；每次保存锁内重盖续命',
  `DRAFTEDITREV` int(11) NOT NULL DEFAULT 0 COMMENT '草稿编辑版本，单工单只增不减不清零，防旧请求复活',
  `DRAFTTIME` varchar(14) DEFAULT NULL COMMENT '最后草稿时间',
  `RESULT` text COMMENT '办结处理意见（服务端封顶 4000 字，removeEmoji）',
  `FINISHTIME` varchar(14) DEFAULT NULL COMMENT '正常办结时间；终止保持 NULL',
  `CANCELTIME` varchar(14) DEFAULT NULL COMMENT '终止时间（撤回/作废/强停三渠道共用）',
  `CANCELREASON` varchar(512) DEFAULT NULL COMMENT '终止原因（三渠道共用，512 字）',
  `CANCELSOURCE` varchar(16) DEFAULT NULL COMMENT '终止来源：SELF本人撤回/DESK受理台作废/STOP周期强停；非终态 NULL',
  `VERSIONID` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '唯一办结版本 perf_rversion.ID；终止保持 NONE',
  `WORKGUARD` varchar(1) DEFAULT NULL COMMENT '2/3态为1其余NULL；同 sheet 修改通道守卫，uk 多 NULL 共存保排队',
  `NOTIFYJSON` text COMMENT '线下告知情况数组（方式/时间/经办人）；代登记未补录时总台提示',
  `EVIDENCEJSON` text COMMENT '证据附件注册清单锚点（fileId 数组与元信息）；物理归属走 files 的 PERF_APPEAL 类型',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_appeal_work` (`SHEETID`,`WORKGUARD`),
  KEY `idx_perf_appeal_cycle_state` (`CYCLEID`,`ASTATE`),
  KEY `idx_perf_appeal_resolver` (`RESOLVERKEY`,`ASTATE`),
  KEY `idx_perf_appeal_sheet` (`SHEETID`,`CTIME`),
  KEY `idx_perf_appeal_obj` (`OBJKEY`,`CTIME`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- ---------- 2. perf_appeal_log 申诉处理日志（只追加，不物理改历史） ----------
CREATE TABLE IF NOT EXISTS `perf_appeal_log` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL DEFAULT '1' COMMENT '骨架状态（日志只追加，恒1）',
  `NOTE` varchar(512) DEFAULT NULL,
  `APPEALID` varchar(32) NOT NULL COMMENT '申诉单 ID',
  `ACTION` varchar(32) NOT NULL COMMENT 'CREATE/ASSIGN/REASSIGN/SAVE_DRAFT/RESTORE/RETURN/FINISH/CANCEL/WITHDRAW/VOID',
  `FROMKEY` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '动作前处理人 loginname',
  `TOKEY` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '动作后处理人 loginname',
  `REASON` varchar(512) DEFAULT NULL COMMENT '退回/作废/撤回等原因（512 字）',
  `CONTENT` text COMMENT '处理意见或白话摘要（匿名脱敏后口径）',
  `DETAILJSON` mediumtext COMMENT '退回草稿、恢复来源等结构化内容；大草稿只存快照定位，内容进 perf_rsnapshot_chunk',
  KEY `idx_perf_appeal_log_aid` (`APPEALID`,`CTIME`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- ============================================================
-- 3. 点码 128~132 与菜单种子（2026-11-23；幂等可重复执行）
-- 权限种子三坑：ACTIONS 列名（非 AUTHKEY）/ID 段已查空/TREECODE 动态拼父行不写死祖先链。
-- 125 预留给 R4 正式发布，本段不得占用；两个一级菜单挂 001 绩效管理，页面随 R3b/R3c 交付。
-- ============================================================

-- 128 我的申诉：挂菜单 095 我的绩效（按钮点码；授 ROLE-EMP，见文末授权块）
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000128', '20261123000000', '20261123000000', 'sysadmin', 'sysadmin',
       '1', 'P5-R3a 本人申诉提单/撤回/列表详情与证据上传（D1~D5）', '我的申诉', 9,
       'pf000000000000000000000000000095',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000095') p),
              'pf000000000000000000000000000128'),
       '2', 'perfAppeal.mine', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000128');

-- 129 申诉受理：独立一级菜单（总台：待受理/全部、代登记、分派监督；页面 R3b 交付）
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000129', '20261123000000', '20261123000000', 'sysadmin', 'sysadmin',
       '1', 'P5-R3 申诉受理总台（不授 ROLE-EMP；仅受理角色显式勾选）', '申诉受理', 9,
       'pf000000000000000000000000000001',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000001') p),
              'pf000000000000000000000000000129'),
       '1', 'perfAppeal.receive', 'FRAME', '/system/perfappealreceipt', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000129');

-- 130 申诉分派：129 子按钮（分派/改派）
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000130', '20261123000000', '20261123000000', 'sysadmin', 'sysadmin',
       '1', 'P5-R3 申诉分派/改派（受理台子按钮，不授 ROLE-EMP）', '申诉分派', 1,
       'pf000000000000000000000000000129',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000129') p),
              'pf000000000000000000000000000130'),
       '2', 'perfAppeal.assign', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000130');

-- 131 申诉处理：独立一级菜单（只显分给当前人的任务；页面 R3c 交付；附件上传端点复用本点码）
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000131', '20261123000000', '20261123000000', 'sysadmin', 'sysadmin',
       '1', 'P5-R3 申诉处理菜单与全部处理写口（含草稿/预览/退回/办结/附件上传；仅实际处理角色）',
       '申诉处理', 10,
       'pf000000000000000000000000000001',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000001') p),
              'pf000000000000000000000000000131'),
       '1', 'perfAppeal.handle', 'FRAME', '/system/perfappealtask', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000131');

-- 132 申诉作废：129 子按钮（三态可作、原因必填）
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000132', '20261123000000', '20261123000000', 'sysadmin', 'sysadmin',
       '1', 'P5-R3 受理台单笔作废（1/2/3态，原因必填；不授 ROLE-EMP）', '申诉作废', 2,
       'pf000000000000000000000000000129',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000129') p),
              'pf000000000000000000000000000132'),
       '2', 'perfAppeal.void', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000132');

-- ---------- 4. ROLE-EMP 仅授 128（D10：员工只拿本人申诉点码；129~132 不授） ----------
INSERT INTO `farm2_auth_roleaction` (`ID`, `ACTIONSID`, `ROLEID`)
SELECT 'pfra0000000000000000000000000128',
       'pf000000000000000000000000000128',
       (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP')
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_roleaction` ra
                  WHERE ra.ACTIONSID = 'pf000000000000000000000000000128'
                    AND ra.ROLEID = (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP'));

INSERT INTO `alone_app_version` VALUES ('v0.0.7',  now(), 'USERNAME');
