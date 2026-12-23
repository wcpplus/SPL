-- v0.0.4 → v0.0.5：流程业务分组动态化（flow_biztype 取代写死枚举 FlowPortalTypeEnum）
-- 内容：
--   1. 新建 flow_biztype（流程「业务类型」portalTypes 的动态来源：名称/标识/图标/级别/描述/排序/启停）；
--   2. 种子三行系统保留分组（onboard 入职/regular 转正/leave 离职，key 与旧枚举一致 →
--      存量 flow_define.PORTALTYPES 零迁移；ISSYS=1 禁删、可禁用）；
--   3. flow_define.PORTALTYPES 列注释改动态口径；
--   4. 菜单权限种子：流程管理（fl...001）AUTHKEY 通配补 flowBiztype* + 4 个按钮级权限点。
-- DDL/种子/权限块均幂等可重复执行（IF NOT EXISTS / NOT EXISTS / 条件 UPDATE）；
-- 末尾版本记录由 runner 防重（version 主键），手工整文件重跑会在 INSERT 报主键冲突，属预期。
-- ※ 启动期另有空表自愈兜底（FlowBiztypeSeedInitializer：表空自动补种三行），与本脚本双保险。

-- ---------- 1. flow_biztype 表 ----------
CREATE TABLE IF NOT EXISTS `flow_biztype` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1启用、0禁用（禁用=关闭新入口：不可新打标/不可直启/驾驶舱不出组；存量标签保留显示）',
  `NOTE` varchar(512) DEFAULT NULL COMMENT '描述（门户待办分组卡片副标题等展示用）',
  `NAME` varchar(128) NOT NULL COMMENT '分组名称',
  `TYPEKEY` varchar(32) NOT NULL COMMENT '分组标识（小写字母开头的字母/数字/下划线 2~32 位），全局唯一，创建后不可改',
  `ICON` varchar(64) DEFAULT NULL COMMENT 'Element Plus 图标组件名（PascalCase）；空=门户用兜底图标',
  `PLEVEL` varchar(16) NOT NULL DEFAULT 'NORMAL' COMMENT '级别：URGENT紧急/IMPORTANT重要/NORMAL普通（门户待办组徽标）',
  `ISSYS` varchar(2) NOT NULL DEFAULT '0' COMMENT '1系统保留（种子，禁删）、0自建（有流程引用时禁删）',
  `SORTCODE` int(11) NOT NULL DEFAULT 0 COMMENT '排序号（位次制，作用域=全表，1 起连续）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_flow_biztype_typekey` (`TYPEKEY`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- ---------- 2. 系统保留种子（key 与旧枚举一致，存量 PORTALTYPES 零迁移） ----------
INSERT INTO `flow_biztype`
  (`ID`, `CTIME`, `ETIME`, `CUSERKEY`, `EUSERKEY`, `STATE`, `NOTE`, `NAME`, `TYPEKEY`, `ICON`, `PLEVEL`, `ISSYS`, `SORTCODE`)
SELECT 'fb0000000000000000000000000000b1', DATE_FORMAT(NOW(),'%Y%m%d%H%i%s'), DATE_FORMAT(NOW(),'%Y%m%d%H%i%s'),
       'sysadmin', 'sysadmin', '1', '新员工入职流程待审批', '入职审批', 'onboard', 'DocumentChecked', 'URGENT', '1', 1
FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM `flow_biztype` WHERE TYPEKEY = 'onboard');

INSERT INTO `flow_biztype`
  (`ID`, `CTIME`, `ETIME`, `CUSERKEY`, `EUSERKEY`, `STATE`, `NOTE`, `NAME`, `TYPEKEY`, `ICON`, `PLEVEL`, `ISSYS`, `SORTCODE`)
SELECT 'fb0000000000000000000000000000b2', DATE_FORMAT(NOW(),'%Y%m%d%H%i%s'), DATE_FORMAT(NOW(),'%Y%m%d%H%i%s'),
       'sysadmin', 'sysadmin', '1', '员工转正审批待处理', '转正审批', 'regular', 'Medal', 'IMPORTANT', '1', 2
FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM `flow_biztype` WHERE TYPEKEY = 'regular');

INSERT INTO `flow_biztype`
  (`ID`, `CTIME`, `ETIME`, `CUSERKEY`, `EUSERKEY`, `STATE`, `NOTE`, `NAME`, `TYPEKEY`, `ICON`, `PLEVEL`, `ISSYS`, `SORTCODE`)
SELECT 'fb0000000000000000000000000000b3', DATE_FORMAT(NOW(),'%Y%m%d%H%i%s'), DATE_FORMAT(NOW(),'%Y%m%d%H%i%s'),
       'sysadmin', 'sysadmin', '1', '员工离职流程待处理', '离职办理', 'leave', 'SwitchButton', 'NORMAL', '1', 3
FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM `flow_biztype` WHERE TYPEKEY = 'leave');

-- ---------- 3. PORTALTYPES 列注释改动态口径（重复执行无害） ----------
ALTER TABLE `flow_define` MODIFY COLUMN `PORTALTYPES` varchar(128) DEFAULT NULL
  COMMENT '业务分组标识逗号串（flow_biztype.TYPEKEY，FIND_IN_SET 匹配），空=普通流程';

-- ---------- 4. 菜单权限种子：流程管理（fl...001）ACTIONS 通配补 flowBiztype* + 4 个按钮级权限点 ----------
-- 通配用 CONCAT 追加（各环境既有通配清单可能已含后续版本追加项，不整体覆盖）；
-- TREECODE 动态取父行拼接（流程管理菜单的父级在部分环境已被调整过，不写死祖先链）
UPDATE `farm2_auth_actions`
SET ACTIONS = CONCAT(ACTIONS, ',flowBiztype*')
WHERE ID = 'fl000000000000000000000000000001' AND ACTIONS NOT LIKE '%flowBiztype%';

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'fl000000000000000000000000000017', '20261021000000', '20261021000000', 'sysadmin', 'sysadmin',
       '1', '', '业务分组查询', 8, 'fl000000000000000000000000000001',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'fl000000000000000000000000000001') p),
              'fl000000000000000000000000000017'),
       '2', 'flowBiztype.query', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'fl000000000000000000000000000017');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'fl000000000000000000000000000018', '20261021000000', '20261021000000', 'sysadmin', 'sysadmin',
       '1', '', '业务分组新建', 9, 'fl000000000000000000000000000001',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'fl000000000000000000000000000001') p),
              'fl000000000000000000000000000018'),
       '2', 'flowBiztype.add', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'fl000000000000000000000000000018');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'fl000000000000000000000000000019', '20261021000000', '20261021000000', 'sysadmin', 'sysadmin',
       '1', '', '业务分组修改', 10, 'fl000000000000000000000000000001',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'fl000000000000000000000000000001') p),
              'fl000000000000000000000000000019'),
       '2', 'flowBiztype.edit', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'fl000000000000000000000000000019');

-- ※ ID 用 024：020~023 已被后续版本的分类权限点（flowCategory.*）占用
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'fl000000000000000000000000000024', '20261021000000', '20261021000000', 'sysadmin', 'sysadmin',
       '1', '', '业务分组删除', 11, 'fl000000000000000000000000000001',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'fl000000000000000000000000000001') p),
              'fl000000000000000000000000000024'),
       '2', 'flowBiztype.del', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'fl000000000000000000000000000024');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'fl000000000000000000000000000025', '20261021000000', '20261021000000', 'sysadmin', 'sysadmin',
       '1', '', '业务分组详情', 12, 'fl000000000000000000000000000001',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'fl000000000000000000000000000001') p),
              'fl000000000000000000000000000025'),
       '2', 'flowBiztype.info', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'fl000000000000000000000000000025');

INSERT INTO `alone_app_version` VALUES ('v0.0.5',  now(), 'USERNAME');
