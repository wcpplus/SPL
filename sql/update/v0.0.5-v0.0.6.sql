-- v0.0.5 → v0.0.6：第二期绩效 P1（farm2-perf 模块骨架，目标与指标域 8 表）+ P2-F1（考核项目定义层 6 表）
-- 内容：
--   1. 绩效域 P1 八张表：perf_ttag 目标标签 / perf_target 战略目标(四级树) / perf_talign 目标对齐 /
--      perf_itype 指标分类树 / perf_itype_rel 指标×分类多对多 / perf_indicator 指标库 /
--      perf_ivalue 指标值（R23 同构平权，废弃 perf_ifield；含 R24 SCALE 精度、R26 INPUTTIP）/
--      perf_audit 统一审计日志（提前自 P4，目标变更留痕依赖）；
--      设计依据：docs/第二期_绩效/批次记录/P1-详设.md（R1~R27）。
--   2. P2-F1 六张表（2026-10-25 追加，依据 P2-详设.md v0.3）：perf_ptype 项目分类树 /
--      perf_project 考核项目 / perf_group 项目内分组树 / perf_eunit 评分单元 /
--      perf_gitem 挂接指标 / perf_rrule 结果运用规则；表一次建齐，代码随 F1~F7 切片交付。
--   3. 菜单权限种子：新顶级组「绩效管理」（pf...001，SORTCODE 动态 max+1）+
--      目标管理（pf...010）/指标管理（pf...030，2026-10-24 由"指标库"改名）/
--      考核项目（pf...026，P2-F1；菜单名四字式对齐目标/指标管理）三菜单
--      + P1 的 31 个按钮级权限点（目标管理下 15 + 指标管理下 16）
--      + P2-F1 的 31 个按钮级权限点（pf...047~077；078 起归 P4）。
--   4. P3 增列：perf_gitem.SCOREFORMULA（R13/F2 挂接级公式覆盖）+ 测试数据两表（F6a）+
--      perf_group.CAPPLUS/CAPMINUS（R5/F3 加减分双线封顶）+ perf_project.CONFIRMDAYS（R40 目标确认期限）。
--   5. P4-F0 票内汇总下沉（见文件中部迁移块）：perf_eunit 加 ITEMAGG/FORMULAITEM，
--      perf_group 删两列；perf_gitem 删 VALUEMODE；perf_eunit 加 RATABLEJSON/SHOWVALUEJSON/SHOWROWLOCK。
--   6. P4-F1 运行时 14 表（2026-11-04，依据 P4-详设.md v0.3 §三）：
--      perf_cycle 考核周期 / perf_sheet 考核表 / perf_etask 评价任务 / perf_score 评分明细 /
--      perf_dynitem 动态指标行 / perf_checkin 过程沟通 / perf_keyevent 关键事件 /
--      perf_resolve_fail 解析失败台账 / perf_rater_group 360评价人组 / perf_rater_list 周期候选名单 /
--      perf_cycle_window 窗口运行态 / perf_data_register 数据注册 / perf_data_value 数据池值 /
--      perf_data_batch 推送批次；
--      菜单 pf...028 考核周期 + 5 个按钮点码 pf...078~082（perfCycle.query/start/stop、perfSheet.query/edit）。
--      027 数据注册（F6）/029 我的评价（F3）继续预留。
-- DDL/种子块均幂等可重复执行（IF NOT EXISTS / NOT EXISTS）；
-- 末尾版本记录由 runner 防重（version 主键），手工整文件重跑会在 INSERT 报主键冲突，属预期。

-- ---------- 1. 绩效域 8 表 ----------
CREATE TABLE IF NOT EXISTS `perf_ttag` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `TAGKEY` varchar(64) NOT NULL COMMENT '标签key（小写字母开头，字母/数字/下划线2~64位），全局唯一，创建后不可改',
  `NAME` varchar(128) NOT NULL COMMENT '标签名',
  `COLOR` varchar(16) DEFAULT NULL COMMENT '色板标识：BLUE/GREEN/PURPLE/CYAN/YELLOW/ORANGE/RED/GRAY（空=默认色；对齐系统主题色，标识语义红橙黄入板系用户拍板2026-10-23）',
  `SORTCODE` int(11) NOT NULL COMMENT '位次（作用域=全表）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_ttag_tagkey` (`TAGKEY`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

CREATE TABLE IF NOT EXISTS `perf_target` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `PARENTID` varchar(32) NOT NULL,
  `TREECODE` varchar(512) NOT NULL,
  `SORTCODE` int(11) NOT NULL,
  `NAME` varchar(256) NOT NULL,
  `TGTLEVEL` varchar(2) NOT NULL COMMENT '层级：1企业、2部门、3岗位、4个人（可跳层挂载，D1）',
  `ORGID` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '部门级目标绑定机构，其他层级填NONE',
  `POSTID` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '岗位级目标绑定HR岗位，其他层级填NONE',
  `OWNERKEY` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '个人级目标绑定人（loginname），其他层级填NONE',
  `CYCLETYPE` varchar(2) NOT NULL DEFAULT '2' COMMENT '建议考核节奏：1月、2季、3半年、4年、5不限，仅作默认提示',
  `BEGINDATE` varchar(8) DEFAULT NULL COMMENT '目标有效期起',
  `ENDDATE` varchar(8) DEFAULT NULL COMMENT '目标有效期止',
  `VISRANGE` varchar(2) NOT NULL DEFAULT '2' COMMENT '可见范围：1全员公开、2按数据权限（P6门户侧落地过滤）',
  `TAGS` varchar(512) DEFAULT NULL COMMENT '目标标签（perf_ttag.TAGKEY逗号串，FIND_IN_SET精确匹配；注意与perf_indicator.TAGS自由文本语义不同，互见）',
  `CONTENT` text COMMENT '目标描述（富文本，不含图片附件）',
  `VERSION` int(11) NOT NULL DEFAULT 1 COMMENT '当前版本号，业务字段变更+1',
  PRIMARY KEY (`ID`),
  KEY `idx_perf_target_parentid` (`PARENTID`),
  KEY `idx_perf_target_treecode` (`TREECODE`),
  KEY `idx_perf_target_psort` (`PARENTID`,`SORTCODE`),
  KEY `idx_perf_target_ownerkey` (`OWNERKEY`),
  KEY `idx_perf_target_orgid` (`ORGID`),
  KEY `idx_perf_target_postid` (`POSTID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

CREATE TABLE IF NOT EXISTS `perf_talign` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `SRCID` varchar(32) NOT NULL COMMENT '源目标ID（对齐方）',
  `DSTID` varchar(32) NOT NULL COMMENT '被对齐目标ID',
  `ALIGNTYPE` varchar(2) NOT NULL COMMENT '1纵向承接（跨树补充）、2横向协同（联合署名）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_talign` (`SRCID`,`DSTID`,`ALIGNTYPE`),
  KEY `idx_perf_talign_dstid` (`DSTID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

CREATE TABLE IF NOT EXISTS `perf_itype` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `PARENTID` varchar(32) NOT NULL,
  `TREECODE` varchar(512) NOT NULL,
  `SORTCODE` int(11) NOT NULL,
  `NAME` varchar(256) NOT NULL,
  PRIMARY KEY (`ID`),
  KEY `idx_perf_itype_parentid` (`PARENTID`),
  KEY `idx_perf_itype_treecode` (`TREECODE`),
  KEY `idx_perf_itype_psort` (`PARENTID`,`SORTCODE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

CREATE TABLE IF NOT EXISTS `perf_itype_rel` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `INDID` varchar(32) NOT NULL COMMENT '指标ID',
  `TYPEID` varchar(32) NOT NULL COMMENT '指标分类ID',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_itype_rel` (`INDID`,`TYPEID`),
  KEY `idx_perf_itype_rel_typeid` (`TYPEID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

CREATE TABLE IF NOT EXISTS `perf_indicator` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `INDKEY` varchar(64) NOT NULL COMMENT '指标唯一key（全局锚点：挂接/复用识别；R23起不再进公式，公式第四段固定INDKEY、第五段VALUEKEY），保存时校验格式与保留词黑名单',
  `NAME` varchar(256) NOT NULL,
  `TARGETID` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '绑定目标（OKR的KR挂到O），不绑填NONE',
  `SCOREFORMULA` varchar(2048) DEFAULT NULL COMMENT '指标级得分公式（R23平权模型/R27全小写：引用值坐标{grp.unit.item.indkey.valuekey}；空公式按值得分四态：单数字值=录入即得分/单枚举值=选中档分/多计分值必须配公式/纯佐证指标不计分；本批只存储，解析执行归P3）',
  `TAGS` varchar(512) DEFAULT NULL COMMENT '自由标签文本，逗号分隔（LIKE模糊检索用，D5；注意与perf_target.TAGS受维护key串语义不同，互见）',
  `CONTENT` text COMMENT '指标说明（富文本，不含图片附件）',
  `AIENABLE` varchar(2) NOT NULL DEFAULT '0' COMMENT 'AI辅助开关：1启用、0关闭（2026-10-24 R16拍板：属指标定义层默认口径，项目级覆盖归P2挂接层）',
  `AICLIENT` varchar(32) DEFAULT NULL COMMENT 'AI对话模型客户端ID（farm2_llm_client.ID），字面量AUTO=自动适配（按启用客户端MODELLEVEL优先级选举，同AI节点llm_client_id口径）；仅AIENABLE=1有效，关闭时配置保留',
  `AISYSPROMPT` text COMMENT 'AI辅助系统提示词（三花括号{{{KEY}}}变量，P7评价期替换执行，本批只存储）',
  `AIPROMPT` text COMMENT 'AI辅助用户提示词（三花括号{{{KEY}}}变量，P7评价期替换执行，本批只存储）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_indicator_indkey` (`INDKEY`),
  KEY `idx_perf_indicator_targetid` (`TARGETID`),
  KEY `idx_perf_indicator_state` (`STATE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- perf_ivalue 指标值（R23 平权重构：废弃 perf_ifield 附加字段模型，主值与附加值同构；
-- 值类型编码占用 farm2-form FormFieldType 同一空间，本批白名单 3数字/11选项单选/1文本/2长文本/4日期/7附件）
CREATE TABLE IF NOT EXISTS `perf_ivalue` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `INDID` varchar(32) NOT NULL COMMENT '所属指标',
  `VALUEKEY` varchar(64) NOT NULL COMMENT '值key（小写字母开头；同指标唯一；公式第五段/AI占位符；单值指标默认value）',
  `NAME` varchar(128) NOT NULL COMMENT '值名称（如"季度新签额""客户满意度档""完成证据"）',
  `VALUETYPE` varchar(2) NOT NULL COMMENT '3数字、11选项单选、1文本、2长文本、4日期、7附件（同FormFieldType编码；12多选/5字典等待后续批次放开，只改白名单不改表）',
  `MINVAL` decimal(18,6) DEFAULT NULL COMMENT '数字型下限，NULL=不限（其他型强制NULL）',
  `MAXVAL` decimal(18,6) DEFAULT NULL COMMENT '数字型上限，NULL=不限（其他型强制NULL）',
  `SCALE` int(11) DEFAULT NULL COMMENT '数字型小数位数（0=整数，0~6，空按默认2；录入/展示精度约束；其他型强制NULL）',
  `UNIT` varchar(32) DEFAULT NULL COMMENT '数字型计量单位（其他型强制NULL）',
  `OPTIONS` text COMMENT '选项型(11)清单JSON：[{label,value,score}]，value=opt_+短码自动锁定，score=默认档分可空decimal(18,4)；其他型强制NULL。P2挂接加载默认档分入MAPJSON可覆盖',
  `EXNAMES` varchar(256) DEFAULT NULL COMMENT '附件型(7)扩展名白名单（逗号分隔，命名同form_field.EXNAMES；空=走全局白名单farm2.config.file.exnames）；其他型强制NULL',
  `ISREQUIRED` varchar(1) NOT NULL DEFAULT '0' COMMENT '1必填、0非必填（评价录入校验；作用域按评价任务类型，P4定义：非本人填写的佐证值不强制）',
  `ISASSIST` varchar(1) NOT NULL DEFAULT '0' COMMENT '1佐证值、0计分值（R27：仅数字/选项型可标；佐证=照常录入留痕但不参与得分——不算多计分值、公式不得引用、残票判定与单值直取均排除；用于消除W1"未出现在得分公式"提醒的正当途径）',
  `INPUTTIP` varchar(200) DEFAULT NULL COMMENT '填写提示（纯文本≤200；管理员维护口径说明，展示在评价人录入控件下方；全类型通用；P2挂接层可覆盖）',
  `VALIDLEN` int(11) DEFAULT NULL COMMENT '文本族(1/2)值最大长度，NULL=不限制（其他型强制NULL）',
  `SORTCODE` int(11) NOT NULL COMMENT '位次（作用域=INDID 同指标内，随保存按数组顺序重排）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_ivalue` (`INDID`,`VALUEKEY`),
  KEY `idx_perf_ivalue_indid` (`INDID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

CREATE TABLE IF NOT EXISTS `perf_audit` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放（审计日志只追加，恒为1）',
  `NOTE` varchar(512) DEFAULT NULL,
  `CUSERNAME` varchar(64) NOT NULL COMMENT '操作人姓名冗余',
  `OBJTYPE` varchar(16) NOT NULL COMMENT '对象类型：TARGET目标/SCORE评分/SHEET考核表/GRADE等次/CYCLE周期',
  `OBJID` varchar(32) NOT NULL COMMENT '对象ID',
  `ACTION` varchar(64) NOT NULL COMMENT '动作（EDIT变更/DISABLE禁用/ENABLE恢复/DELETE删除/ALIGN_DEL对齐级联删/START周期启动等）',
  `BEFOREVAL` text COMMENT '变更前值（变更字段JSON）',
  `AFTERVAL` text COMMENT '变更后值（变更字段JSON）',
  `REASON` varchar(512) DEFAULT NULL COMMENT '变更原因',
  `OPERKEY` varchar(32) NOT NULL COMMENT '业务意义操作人loginname（兼容代录）',
  `OPERNAME` varchar(64) NOT NULL COMMENT '业务意义操作人姓名',
  `OPTIME` varchar(14) NOT NULL COMMENT '操作时间',
  PRIMARY KEY (`ID`),
  KEY `idx_perf_audit_obj` (`OBJTYPE`,`OBJID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- ---------- 1.1 已建库移除 perf_target.TGTFORM（R14 拍板：目标纯净管目标，形态标识改标签；新装本就不含此列；幂等） ----------
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_target' AND COLUMN_NAME = 'TGTFORM');
SET @sql := IF(@col > 0, 'ALTER TABLE `perf_target` DROP COLUMN `TGTFORM`', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------- 1.2 CYCLETYPE 枚举补 '5不限'：已建库列注释同步（重复执行无害；新装随建表即新注释） ----------
ALTER TABLE `perf_target` MODIFY COLUMN `CYCLETYPE` varchar(2) NOT NULL DEFAULT '2'
  COMMENT '建议考核节奏：1月、2季、3半年、4年、5不限，仅作默认提示';

-- ---------- 1.3 R23 指标值平权重构（v0.0.6 未发布无存量，已建库结构收敛；全部幂等） ----------
-- ① perf_indicator 删主值专属四列（值定义全部迁 perf_ivalue；新装本就不含）
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_indicator' AND COLUMN_NAME = 'VALUETYPE');
SET @sql := IF(@col > 0,
  'ALTER TABLE `perf_indicator` DROP COLUMN `VALUETYPE`, DROP COLUMN `MINVAL`, DROP COLUMN `MAXVAL`, DROP COLUMN `UNIT`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
-- ② 旧附加字段表废弃（结构重设计为 perf_ivalue，上方 CREATE 区已对已建库补建新表）
DROP TABLE IF EXISTS `perf_ifield`;
-- ②补 数字型值小数位数 SCALE（已建库补列；新装随建表即含；幂等）
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_ivalue' AND COLUMN_NAME = 'SCALE');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_ivalue` ADD COLUMN `SCALE` int(11) DEFAULT NULL COMMENT ''数字型小数位数（0=整数，0~6，空按默认2；其他型强制NULL）'' AFTER `MAXVAL`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
-- 区间列随 SCALE 放开到 6 位小数（重复执行无害；新装随建表即 decimal(18,6)）
ALTER TABLE `perf_ivalue` MODIFY COLUMN `MINVAL` decimal(18,6) DEFAULT NULL
  COMMENT '数字型下限，NULL=不限（其他型强制NULL）';
ALTER TABLE `perf_ivalue` MODIFY COLUMN `MAXVAL` decimal(18,6) DEFAULT NULL
  COMMENT '数字型上限，NULL=不限（其他型强制NULL）';
-- ③ 已种权限点改名（NOT EXISTS 种子对已执行库不再生效，用 UPDATE 收敛；新装直接是 perfIvalue.*）
UPDATE `farm2_auth_actions` SET ACTIONS = 'perfIvalue.query', NAME = '指标值查询'
  WHERE ID = 'pf000000000000000000000000000043' AND ACTIONS = 'perfIfield.query';
UPDATE `farm2_auth_actions` SET ACTIONS = 'perfIvalue.add', NAME = '指标值新建'
  WHERE ID = 'pf000000000000000000000000000044' AND ACTIONS = 'perfIfield.add';
UPDATE `farm2_auth_actions` SET ACTIONS = 'perfIvalue.edit', NAME = '指标值修改'
  WHERE ID = 'pf000000000000000000000000000045' AND ACTIONS = 'perfIfield.edit';
UPDATE `farm2_auth_actions` SET ACTIONS = 'perfIvalue.del', NAME = '指标值删除'
  WHERE ID = 'pf000000000000000000000000000046' AND ACTIONS = 'perfIfield.del';
UPDATE `farm2_auth_actions` SET ACTIONS = 'perfIndicator*,perfItype*,perfIvalue*'
  WHERE ID = 'pf000000000000000000000000000030' AND ACTIONS = 'perfIndicator*,perfItype*,perfIfield*';

-- ---------- 2. 菜单权限种子（pf 前缀，已查证零占用；TREECODE 动态拼父行不写死祖先链） ----------
-- 顶级组「绩效管理」：SORTCODE 动态 max+1（基线库「演示样例」为 99，开发库被调过序，不写死）
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000001', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '绩效管理',
       (SELECT IFNULL(MAX(SORTCODE),0)+1 FROM (SELECT SORTCODE FROM `farm2_auth_actions` WHERE PARENTID='FRAME') m),
       'FRAME', 'pf000000000000000000000000000001', '1', '', 'FRAME', '', 'Aim'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000001');

-- 目标管理菜单
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000010', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '目标管理', 1, 'pf000000000000000000000000000001',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000001') p),
              'pf000000000000000000000000000010'),
       '1', 'perfTarget*,perfTalign*,perfTtag*', 'FRAME', '/system/perftarget', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000010');

-- 指标管理菜单（2026-10-24 拍板由"指标库"改名，与"目标管理"对仗）
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000030', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '指标管理', 2, 'pf000000000000000000000000000001',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000001') p),
              'pf000000000000000000000000000030'),
       '1', 'perfIndicator*,perfItype*,perfIvalue*', 'FRAME', '/system/perfindicator', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000030');

-- 按钮级权限点（TYPE=2）：目标管理下 15 点（pf...011~025）、指标管理下 16 点（pf...031~046）
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000011', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '目标查询', 1, 'pf000000000000000000000000000010',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000010') p),
              'pf000000000000000000000000000011'),
       '2', 'perfTarget.query', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000011');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000012', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '目标新建', 2, 'pf000000000000000000000000000010',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000010') p),
              'pf000000000000000000000000000012'),
       '2', 'perfTarget.add', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000012');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000013', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '目标修改', 3, 'pf000000000000000000000000000010',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000010') p),
              'pf000000000000000000000000000013'),
       '2', 'perfTarget.edit', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000013');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000014', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '目标删除', 4, 'pf000000000000000000000000000010',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000010') p),
              'pf000000000000000000000000000014'),
       '2', 'perfTarget.del', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000014');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000015', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '目标详情', 5, 'pf000000000000000000000000000010',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000010') p),
              'pf000000000000000000000000000015'),
       '2', 'perfTarget.info', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000015');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000016', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '目标移动', 6, 'pf000000000000000000000000000010',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000010') p),
              'pf000000000000000000000000000016'),
       '2', 'perfTarget.move', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000016');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000017', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '目标自动排序', 7, 'pf000000000000000000000000000010',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000010') p),
              'pf000000000000000000000000000017'),
       '2', 'perfTarget.autosort', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000017');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000018', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '对齐查询', 8, 'pf000000000000000000000000000010',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000010') p),
              'pf000000000000000000000000000018'),
       '2', 'perfTalign.query', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000018');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000019', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '对齐新建', 9, 'pf000000000000000000000000000010',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000010') p),
              'pf000000000000000000000000000019'),
       '2', 'perfTalign.add', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000019');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000020', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '对齐删除', 10, 'pf000000000000000000000000000010',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000010') p),
              'pf000000000000000000000000000020'),
       '2', 'perfTalign.del', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000020');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000021', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '标签查询', 11, 'pf000000000000000000000000000010',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000010') p),
              'pf000000000000000000000000000021'),
       '2', 'perfTtag.query', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000021');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000022', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '标签新建', 12, 'pf000000000000000000000000000010',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000010') p),
              'pf000000000000000000000000000022'),
       '2', 'perfTtag.add', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000022');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000023', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '标签修改', 13, 'pf000000000000000000000000000010',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000010') p),
              'pf000000000000000000000000000023'),
       '2', 'perfTtag.edit', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000023');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000024', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '标签删除', 14, 'pf000000000000000000000000000010',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000010') p),
              'pf000000000000000000000000000024'),
       '2', 'perfTtag.del', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000024');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000025', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '标签详情', 15, 'pf000000000000000000000000000010',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000010') p),
              'pf000000000000000000000000000025'),
       '2', 'perfTtag.info', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000025');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000031', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '指标查询', 1, 'pf000000000000000000000000000030',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000030') p),
              'pf000000000000000000000000000031'),
       '2', 'perfIndicator.query', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000031');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000032', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '指标新建', 2, 'pf000000000000000000000000000030',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000030') p),
              'pf000000000000000000000000000032'),
       '2', 'perfIndicator.add', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000032');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000033', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '指标修改', 3, 'pf000000000000000000000000000030',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000030') p),
              'pf000000000000000000000000000033'),
       '2', 'perfIndicator.edit', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000033');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000034', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '指标删除', 4, 'pf000000000000000000000000000030',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000030') p),
              'pf000000000000000000000000000034'),
       '2', 'perfIndicator.del', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000034');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000035', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '指标详情', 5, 'pf000000000000000000000000000030',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000030') p),
              'pf000000000000000000000000000035'),
       '2', 'perfIndicator.info', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000035');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000036', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '指标分类查询', 6, 'pf000000000000000000000000000030',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000030') p),
              'pf000000000000000000000000000036'),
       '2', 'perfItype.query', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000036');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000037', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '指标分类新建', 7, 'pf000000000000000000000000000030',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000030') p),
              'pf000000000000000000000000000037'),
       '2', 'perfItype.add', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000037');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000038', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '指标分类修改', 8, 'pf000000000000000000000000000030',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000030') p),
              'pf000000000000000000000000000038'),
       '2', 'perfItype.edit', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000038');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000039', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '指标分类删除', 9, 'pf000000000000000000000000000030',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000030') p),
              'pf000000000000000000000000000039'),
       '2', 'perfItype.del', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000039');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000040', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '指标分类详情', 10, 'pf000000000000000000000000000030',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000030') p),
              'pf000000000000000000000000000040'),
       '2', 'perfItype.info', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000040');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000041', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '指标分类移动', 11, 'pf000000000000000000000000000030',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000030') p),
              'pf000000000000000000000000000041'),
       '2', 'perfItype.move', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000041');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000042', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '指标分类自动排序', 12, 'pf000000000000000000000000000030',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000030') p),
              'pf000000000000000000000000000042'),
       '2', 'perfItype.autosort', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000042');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000043', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '指标值查询', 13, 'pf000000000000000000000000000030',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000030') p),
              'pf000000000000000000000000000043'),
       '2', 'perfIvalue.query', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000043');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000044', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '指标值新建', 14, 'pf000000000000000000000000000030',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000030') p),
              'pf000000000000000000000000000044'),
       '2', 'perfIvalue.add', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000044');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000045', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '指标值修改', 15, 'pf000000000000000000000000000030',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000030') p),
              'pf000000000000000000000000000045'),
       '2', 'perfIvalue.edit', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000045');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000046', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin',
       '1', '', '指标值删除', 16, 'pf000000000000000000000000000030',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000030') p),
              'pf000000000000000000000000000046'),
       '2', 'perfIvalue.del', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000046');

-- 菜单改名收敛（2026-10-24 拍板）：种子已直接改名，本 UPDATE 收敛在改名前已执行过种子的开发/部署库（幂等）。
-- 注意：只改菜单显示名；perf_indicator 表的领域叫法"指标库"（指标资产库）保留不变。
UPDATE `farm2_auth_actions` SET NAME = '指标管理'
WHERE ID = 'pf000000000000000000000000000030' AND NAME = '指标库';

-- ============================================================
-- P2-F1 考核项目定义层（2026-10-25，依据 docs/第二期_绩效/批次记录/P2-详设.md v0.3）
-- 六表 DDL 一次建成 + 菜单 026 + 31 个权限点（047~077）；
-- 078 perfRrule.manageAll 已砍（P2-33 不种 ALL 全局层）；菜单 027 数据注册随 F6 追加（见文末 F6 块）。块均幂等。
-- ============================================================

-- ---------- P2-1 考核项目定义层 6 表 ----------
CREATE TABLE IF NOT EXISTS `perf_ptype` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(256) NOT NULL COMMENT '分类名称',
  `PARENTID` varchar(32) NOT NULL COMMENT '父分类ID，顶级填NONE',
  `TREECODE` varchar(512) NOT NULL COMMENT '树路径码（祖先ID链拼接，每节32位）',
  `SORTCODE` int(11) NOT NULL COMMENT '位次（同级从1连续编号）',
  PRIMARY KEY (`ID`),
  KEY `idx_perf_ptype_parentid` (`PARENTID`),
  KEY `idx_perf_ptype_treecode` (`TREECODE`),
  KEY `idx_perf_ptype_psort` (`PARENTID`,`SORTCODE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

CREATE TABLE IF NOT EXISTS `perf_project` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `PROKEY` varchar(64) NOT NULL COMMENT '项目key（小写字母开头2~64位+保留词黑名单），全局唯一，创建后锁定，复制重新生成',
  `NAME` varchar(256) NOT NULL COMMENT '考核项目（方案）名称',
  `CATEGORYID` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '项目分类 perf_ptype.ID，未分类=NONE',
  `POSTSCOPE` text COMMENT '项目级适用岗位JSON [{id,name}]，空数组/NULL=全员（P4生成人群）',
  `CYCLETYPE` varchar(2) NOT NULL DEFAULT '2' COMMENT '周期节奏：0周、1月、2季、3半年、4年、5不定期（不规则周期，实例手工建档P4）',
  `CYCLEANCHOR` varchar(8) DEFAULT NULL COMMENT '周期锚点（P2-19）：0周=1~7(周一~周日)/1月=1~31(每月几日,短月取月末)/2季3半年4年=MM-dd(几月几日)；NULL=默认锚(周一/1日/1月1日)；5不定期恒NULL；实例名按窗口结束日所在自然周期',
  `NOGRADE` varchar(1) NOT NULL DEFAULT '0' COMMENT '不定档：1=不定档（无等级无DISTSCOPE，分数照算），0=正常定档（P2-9）',
  `NEEDCONFIRM` varchar(1) NOT NULL DEFAULT '0' COMMENT '目标确认：1=周期启动后进目标确认（绩效域自管，P2-11），0=免确认',
  `NEEDMGRCONFIRM` varchar(1) NOT NULL DEFAULT '1' COMMENT '需要上级复核：1是0否（F1b 二级开关，仅 NEEDCONFIRM=1 有意义；0=仅本人确认，启动置 MGRCONFIRM=1 占位）',
  `GRADEJSON` text COMMENT '等次配置信封 {grades,distScope,ratioRules,lastRules,eventRules,rounding,smallSample}；NOGRADE=1存空信封；P2只维护grades/distScope，余键信封冻结随P3',
  `PUBLISHDAYS` int(11) NOT NULL DEFAULT 5 COMMENT '结果公示工作日',
  `APPEALDAYS` int(11) NOT NULL DEFAULT 5 COMMENT '申诉工作日',
  `WARNJSON` text COMMENT '催办配置，P4，本期恒NULL',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_project_prokey` (`PROKEY`),
  KEY `idx_perf_project_categoryid` (`CATEGORYID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

CREATE TABLE IF NOT EXISTS `perf_group` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `PROJECTID` varchar(32) NOT NULL COMMENT '所属项目（所有树查询/移动/排序必带此谓词，防跨项目重排）',
  `PARENTID` varchar(32) NOT NULL COMMENT '父组ID，根组填NONE',
  `TREECODE` varchar(512) NOT NULL COMMENT '树路径码（项目内祖先ID链）',
  `SORTCODE` int(11) NOT NULL COMMENT '位次（作用域=同父组）',
  `GRPKEY` varchar(64) NOT NULL COMMENT '分组标识（R28短码g###或手填小写词2~16位+黑名单），项目内唯一且与UNITKEY跨表互斥，创建后锁定；根组固定g001',
  `NAME` varchar(256) NOT NULL COMMENT '分组名（根组默认"总分"，可改名）',
  `GROUPTYPE` varchar(1) NOT NULL COMMENT '组类型：1聚合组、2环评组、3引用组、4共评组（F7，全组共填一张当前表；2/4为叶组不挂子组）；根组恒1',
  `WEIGHT` decimal(9,4) DEFAULT NULL COMMENT '在父聚合组眼中的权重（%）；根组恒NULL；NULL按0入合计并出warning（P2-7）',
  `MAXSCORE` decimal(18,4) DEFAULT NULL COMMENT '组上限分，NULL=不限',
  `INITSCORE` decimal(18,4) NOT NULL DEFAULT 0.0000 COMMENT '起始分',
  `FORMULA` varchar(2048) DEFAULT NULL COMMENT '单元/子组/引用汇总公式（CHILDAGGR=formula 时生效：评价组=单元汇总、聚合组=子组汇总、引用组=引用行汇总；P2静态校验P3执行，F5 编辑器）',
  `CHILDAGGR` varchar(32) NOT NULL DEFAULT 'weighted_sum' COMMENT '下级汇总（P2-16）：weighted_sum按下级权重加权和（默认）/avg取平均（权重无效）/sum累加（可负,配合起始分扣减）/formula公式（F5）',
  `REFGROUPS` varchar(1024) DEFAULT NULL COMMENT '只读他组GRPKEY JSON数组，仅评价组（F2c-2 评价窗口已下沉 perf_eunit.WINDJSON，本列删除）',
  `PARAMJSON` text COMMENT '外部参数声明数组 [{key,source,prokey,defaultValue,missing}]；声明位=评价组，项目级命名空间（P2-12）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_group_proj_grpkey` (`PROJECTID`,`GRPKEY`),
  KEY `idx_perf_group_proj_tree` (`PROJECTID`,`TREECODE`),
  KEY `idx_perf_group_parentid` (`PARENTID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

CREATE TABLE IF NOT EXISTS `perf_eunit` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `PROJECTID` varchar(32) NOT NULL COMMENT '所属项目（按GROUPID查组冗余回填；uk物理可建，/design按项目全量）',
  `GROUPID` varchar(32) NOT NULL COMMENT '所属评价组（单元只挂评价组）',
  `UNITKEY` varchar(64) NOT NULL COMMENT '评价人单元标识（R28短码u###或手填小写词2~16位+黑名单），项目内唯一；与GRPKEY跨表互斥',
  `NAME` varchar(128) NOT NULL COMMENT '单元名（如：自评、直属领导评）',
  `EVALTYPE` varchar(2) NOT NULL COMMENT '评价人解析型：1本人、2直属上级、3上级某岗位、4上级某职务、5指定人、6角色组、7外部问卷',
  `EVALREF` text COMMENT '评价人引用（按EVALTYPE七型结构，见P2-详设§5.2；1/2存"NONE"，7必含name）',
  `FAILSAFE` varchar(2) NOT NULL DEFAULT '2' COMMENT '解析失败降级：1跳过、2回退直属上级、3转人工；6/7型只许1/3',
  `SHOWUNITS` varchar(512) DEFAULT NULL COMMENT '只读回显（P2-13）：同评价组位次在本单元之前的单元UNITKEY JSON数组',
  `MINRATER` int(11) DEFAULT NULL COMMENT '最少评价人数（6型用），randomPick时≤MAXRATER',
  `MAXRATER` int(11) DEFAULT NULL COMMENT '最多评价人数（6型用）',
  `UNITAGGR` varchar(256) NOT NULL DEFAULT 'avg' COMMENT '票间聚合（P2-16路径A：多张票→单元分）：裸值avg/median或{fn:trimmean,n}/{fn:count_ratio,rate}，expr随F5',
  `ITEMAGG` varchar(32) NOT NULL DEFAULT 'weighted_sum' COMMENT '票内汇总（P4-F0 从组下沉：指标→本单元票）：weighted_sum按指标权重/avg取平均/sum累加/formula走FORMULAITEM',
  `FORMULAITEM` varchar(2048) DEFAULT NULL COMMENT '指标汇总公式（ITEMAGG=formula 生效）：多指标→一张票分；变量 {ind.指标key}/{param.key}/{sheet.coef}',
  `ANONYMOUS` varchar(1) NOT NULL DEFAULT '0' COMMENT '匿名评价：1匿名、0实名；1/2/5型禁用',
  `WEIGHT` decimal(9,4) DEFAULT NULL COMMENT '单元权重（%），下级汇总=加权综合时生效；NULL按0并出warning；单单元组默认100（P2-16）',
  `RATABLEJSON` text COMMENT '字段级共填（P2-17/P2-26）：{gitemId:{values[]}}=本单元填写宇宙；缺省=独立填写全值可评；删挂接同事务清理本键（F4b接线）',
  `SHOWVALUEJSON` text COMMENT '回显字段（P4-echo 2026-11-03）：{gitemId:{values[]}}=填表时只读看到前排单元的值（全类型）；与RATABLEJSON独立可重叠；SHOWUNITS为空时本键必空',
  `SHOWROWLOCK` varchar(1) NOT NULL DEFAULT '0' COMMENT '锁行（P4-echo）：1=动态指标禁增删行，仅在回显源行上操作；SHOWUNITS非空时才可置1',
  `WINDJSON` text COMMENT '评价窗口（F2c-1 从评价组下沉到单元）：{start,end} 相对考核结束日 D±N 偏移；空=不自动建行，管理员手动建窗',
  `SORTCODE` int(11) NOT NULL COMMENT '位次（作用域=GROUPID 同组内）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_eunit_proj_unitkey` (`PROJECTID`,`UNITKEY`),
  KEY `idx_perf_eunit_projectid` (`PROJECTID`),
  KEY `idx_perf_eunit_groupid` (`GROUPID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

CREATE TABLE IF NOT EXISTS `perf_gitem` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `PROJECTID` varchar(32) NOT NULL COMMENT '所属项目（按GROUPID查组冗余回填，P2-28；/design按项目全量、删项目级联、F6全项目扫描直查）',
  `GROUPID` varchar(32) NOT NULL COMMENT '所属评价组（挂接只挂评价组）；行ID稳定，P4 perf_score锚点',
  `INDID` varchar(32) NOT NULL COMMENT '指标ID（仅可挂STATE=1指标；指标删除反查此表）',
  `WEIGHT` decimal(9,4) DEFAULT NULL COMMENT '组内指标权重（%），NULL按0并出warning',
  `DYNAMICADD` varchar(1) NOT NULL DEFAULT '0' COMMENT '动态加行：1允许、0不允许',
  `AGGRFUNC` varchar(256) DEFAULT NULL COMMENT '动态行聚合：sum/avg/max/min（小写）；expr:模板随F5开放（本批拒收，P2-23）；DYNAMICADD=0强制空、=1必填',
  `TARGETJSON` text COMMENT '三级目标值 {valuekey:{base,target,stretch}}，仅数字型值，精度≤该值SCALE',
  `MAPJSON` text COMMENT '选项档分覆盖 {valuekey:{opt_value:{score,bars}}}，挂接时从指标OPTIONS拷贝，独立可覆盖（档分必填随F4b开放）',
  `VETO` varchar(1) NOT NULL DEFAULT '0' COMMENT '跨级加减分规则开关：1本挂接带规则、0无（2026-10-29由否决权泛化改名）',
  `VETOJSON` text COMMENT '跨级加减分规则（选项档/数值范围触发+祖先链作用域+正负值，见P2-详设§5.5）；VETO=1必填',
  `AIENABLE` varchar(1) NOT NULL DEFAULT '0' COMMENT '项目级AI覆盖开关：1覆盖启用、0跟随指标定义',
  `AIJSON` text COMMENT 'AI覆盖两词 {sysPrompt,userPrompt}；AIENABLE=1时两词必填',
  `SNAPJSON` text COMMENT '指标定义快照（选项/名称等冻结），P2恒NULL，唯一写入点=P4周期启动',
  `SCOREFORMULA` varchar(2048) DEFAULT NULL COMMENT 'R13挂接级得分公式覆盖（P3-F2）：非空=本挂接专用SCOREFORMULA，NULL=用指标库公式',
  `SORTCODE` int(11) NOT NULL COMMENT '位次（作用域=GROUPID 同组内）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_gitem_group_ind` (`GROUPID`,`INDID`),
  KEY `idx_perf_gitem_projectid` (`PROJECTID`),
  KEY `idx_perf_gitem_indid` (`INDID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

CREATE TABLE IF NOT EXISTS `perf_rrule` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `PROJECTID` varchar(32) NOT NULL COMMENT '所属项目ID（仅项目级；2026-10-30 P2-33 取消ALL全局层，无027菜单/无manageAll）',
  `GRADE` varchar(16) NOT NULL COMMENT '等次key（项目等级key或固定EXEMPT=不确定档次/豁免）',
  `TRIGGERTYPE` varchar(2) NOT NULL COMMENT '触发类型：1当次、2连续N次、3累计N次',
  `TRIGNUM` int(11) DEFAULT NULL COMMENT 'N值（TRIGGERTYPE=2/3必填≥1；1当次为NULL，NULL不参与uk由服务端兜底查重）',
  `ACTIONTYPE` varchar(32) NOT NULL COMMENT '动作=系统事件身份串 对象.动作（如SYSTEM.NOTIFY；F7由varchar(2)扩列；事件目录POST /eventlog/cascade任选，P5命中才发射）',
  `PARASJSON` text COMMENT '所选事件参数规格下的静态字面量键值JSON（全选填，文本≤512；无参数事件为NULL）',
  `SORTCODE` int(11) NOT NULL COMMENT '位次（作用域=PROJECTID，项目内排序）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_rrule_biz` (`PROJECTID`,`GRADE`,`TRIGGERTYPE`,`TRIGNUM`,`ACTIONTYPE`),
  KEY `idx_perf_rrule_projectid` (`PROJECTID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- ---------- P2-F3 已建库结构收敛（v0.0.6 未发布无存量；新装随建表即含，幂等） ----------
-- perf_eunit.WEIGHT 单元权重（P2-16：下级汇总=加权综合时生效，单单元组默认100）
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_eunit' AND COLUMN_NAME = 'WEIGHT');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_eunit` ADD COLUMN `WEIGHT` decimal(9,4) DEFAULT NULL COMMENT ''单元权重（%），下级汇总=加权综合时生效；NULL按0并出warning；单单元组默认100（P2-16）'' AFTER `ANONYMOUS`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
-- perf_group.CHILDAGGR 下级汇总方式（P2-16：weighted_sum/avg/formula，默认加权和）
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_group' AND COLUMN_NAME = 'CHILDAGGR');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_group` ADD COLUMN `CHILDAGGR` varchar(32) NOT NULL DEFAULT ''weighted_sum'' COMMENT ''下级汇总（P2-16）：weighted_sum按下级权重加权和（默认）/avg取平均（权重无效）/sum累加（可负,配合起始分扣减）/formula公式（F5）'' AFTER `FORMULA`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
-- perf_group.ITEMAGG/FORMULAITEM 已于 P4-F0 下沉到 perf_eunit（文件末尾迁移块处理；此处旧补列块删除）
-- perf_project.CYCLEANCHOR 周期锚点 + CYCLETYPE 枚举扩 0周/5不定期（P2-19，幂等补列+注释同步）
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_project' AND COLUMN_NAME = 'CYCLEANCHOR');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_project` ADD COLUMN `CYCLEANCHOR` varchar(8) DEFAULT NULL COMMENT ''周期锚点（P2-19）：0周=1~7(周一~周日)/1月=1~31(每月几日,短月取月末)/2季3半年4年=MM-dd(几月几日)；NULL=默认锚(周一/1日/1月1日)；5不定期恒NULL；实例名按窗口结束日所在自然周期'' AFTER `CYCLETYPE`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
ALTER TABLE `perf_project` MODIFY COLUMN `CYCLETYPE` varchar(2) NOT NULL DEFAULT '2'
  COMMENT '周期节奏：0周、1月、2季、3半年、4年、5不定期（不规则周期，实例手工建档P4）';

-- ---------- P2-F3.5 引用组引用项目表（GROUPTYPE=3 引用组的外部项目实例引用；P4 求值） ----------
CREATE TABLE IF NOT EXISTS `perf_group_refproject` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `PROJECTID` varchar(32) NOT NULL COMMENT '引用组所属项目（防跨项目）',
  `GROUPID` varchar(32) NOT NULL COMMENT '所属引用组（perf_group GROUPTYPE=3）',
  `REFPROJECTID` varchar(32) NOT NULL COMMENT '被引用项目ID（只引项目根组总分）',
  `INSTAGGR` varchar(32) NOT NULL DEFAULT 'avg' COMMENT '多实例聚合：avg平均(默认)/sum累加/last取最近/max取最大/min取最小；实例范围=本项目周期窗口内被引项目考核结束日落入窗口的已完成实例',
  `MISSINGPOLICY` varchar(16) NOT NULL DEFAULT 'skip' COMMENT '实例缺失：skip跳过(默认)/zero按0/block阻塞发布',
  `WEIGHT` decimal(9,4) DEFAULT NULL COMMENT '权重（%，本行汇入引用组的权重），引用组CHILDAGGR=加权合计时生效',
  `SORTCODE` int(11) NOT NULL COMMENT '位次（作用域=GROUPID）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_refproj_group_ref` (`GROUPID`,`REFPROJECTID`),
  KEY `idx_perf_refproj_projectid` (`PROJECTID`),
  KEY `idx_perf_refproj_groupid` (`GROUPID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- ---------- P2-2 菜单 026 考核项目（TREECODE 动态拼父行） ----------
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000026', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '考核项目', 3, 'pf000000000000000000000000000001',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000001') p),
              'pf000000000000000000000000000026'),
       '1',
       'perfProject*,perfPtype*,perfGroup*,perfEunit*,perfGitem*,perfRrule.query,perfRrule.add,perfRrule.edit,perfRrule.del,hrPosition.query,localuser.query,hrDuty.query,perfIndicator.query,perfIndicator.info,perfItype.query,perfTarget.query',
       'FRAME', '/system/perfproject', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000026');

-- ---------- P2-3 按钮级权限点 31 个（047~077；078 manageAll 不种——2026-10-30 P2-33 砍 ALL 全局层） ----------
-- 项目分类 047~053
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000047', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '项目分类查询', 1, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000047'),
       '2', 'perfPtype.query', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000047');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000048', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '项目分类新建', 2, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000048'),
       '2', 'perfPtype.add', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000048');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000049', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '项目分类修改', 3, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000049'),
       '2', 'perfPtype.edit', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000049');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000050', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '项目分类删除', 4, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000050'),
       '2', 'perfPtype.del', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000050');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000051', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '项目分类详情', 5, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000051'),
       '2', 'perfPtype.info', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000051');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000052', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '项目分类移动', 6, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000052'),
       '2', 'perfPtype.move', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000052');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000053', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '项目分类自动排序', 7, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000053'),
       '2', 'perfPtype.autosort', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000053');

-- 考核项目 054~060
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000054', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '考核项目查询', 8, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000054'),
       '2', 'perfProject.query', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000054');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000055', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '考核项目新建', 9, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000055'),
       '2', 'perfProject.add', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000055');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000056', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '考核项目修改', 10, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000056'),
       '2', 'perfProject.edit', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000056');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000057', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '考核项目删除', 11, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000057'),
       '2', 'perfProject.del', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000057');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000058', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '考核项目详情', 12, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000058'),
       '2', 'perfProject.info', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000058');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000059', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '考核项目复制', 13, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000059'),
       '2', 'perfProject.copy', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000059');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000060', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '考核方案校验', 14, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000060'),
       '2', 'perfProject.validate', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000060');

-- 分组 061~065
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000061', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '分组查询', 15, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000061'),
       '2', 'perfGroup.query', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000061');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000062', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '分组新建', 16, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000062'),
       '2', 'perfGroup.add', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000062');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000063', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '分组修改', 17, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000063'),
       '2', 'perfGroup.edit', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000063');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000064', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '分组删除', 18, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000064'),
       '2', 'perfGroup.del', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000064');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000065', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '分组移动', 19, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000065'),
       '2', 'perfGroup.move', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000065');

-- 评分单元 066~069
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000066', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '评分单元查询', 20, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000066'),
       '2', 'perfEunit.query', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000066');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000067', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '评分单元新建', 21, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000067'),
       '2', 'perfEunit.add', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000067');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000068', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '评分单元修改', 22, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000068'),
       '2', 'perfEunit.edit', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000068');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000069', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '评分单元删除', 23, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000069'),
       '2', 'perfEunit.del', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000069');

-- 挂接指标 070~073
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000070', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '挂接指标查询', 24, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000070'),
       '2', 'perfGitem.query', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000070');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000071', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '挂接指标挂接', 25, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000071'),
       '2', 'perfGitem.add', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000071');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000072', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '挂接指标修改', 26, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000072'),
       '2', 'perfGitem.edit', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000072');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000073', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '挂接指标移除', 27, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000073'),
       '2', 'perfGitem.del', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000073');

-- 结果运用规则 074~077（078 manageAll 不种——P2-33 砍 ALL；027 菜单不种，规则只活在项目抽屉第 3 页签）
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000074', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '结果规则查询', 28, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000074'),
       '2', 'perfRrule.query', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000074');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000075', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '结果规则新建', 29, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000075'),
       '2', 'perfRrule.add', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000075');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000076', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '结果规则修改', 30, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000076'),
       '2', 'perfRrule.edit', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000076');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000077', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin',
       '1', '', '结果规则删除', 31, 'pf000000000000000000000000000026',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000026') p),
              'pf000000000000000000000000000077'),
       '2', 'perfRrule.del', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000077');

-- 菜单改名收敛（2026-10-25 四字式对齐目标/指标管理）：种子已直接用新名，本 UPDATE 收敛在改名前已执行过种子的开发/部署库（幂等）。
UPDATE `farm2_auth_actions` SET NAME = '考核项目'
WHERE ID = 'pf000000000000000000000000000026' AND NAME = '考核项目管理';

-- ======================================================= 开放平台接入层（钉钉 / 企业微信）落地：考勤日记录表（天级口径）
--
-- 说明：
--   1. hr_checkin_record 由 farm2-openplatform 取数、farm2-hr 按天级口径聚合后
--      按幂等键 (SOURCE, EXUSERID, WORKDATE) upsert 写入（一人一天一条）；
--      多班次打卡在应用层合并为当日一行，避免多班次重复计数。
--   2. 用户匹配：USERKEY 为本地员工登录名，未匹配到员工填 'NONE'
--      （接入层不自动建 LOCAL_USER，绑定关系由管理员在外部账号页维护）。
--   3. RAWDATA 为第三方原始报文 JSON 快照，由参数 rawData.enable 控制是否写入。
--   4. 新库只需本 DDL；菜单与参数种子（及存量库升级）见
--      docs/sql/migration/v0.21.1_to_v0.21.2_attendance_day.sql。
-- ============================================================

-- ---------- 1. 考勤日记录表 ----------
CREATE TABLE IF NOT EXISTS `hr_checkin_record` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `SOURCE` varchar(16) NOT NULL COMMENT '来源渠道：WECOM、DINGTALK',
  `EXUSERID` varchar(64) NOT NULL COMMENT '第三方用户ID',
  `EXRECORDID` varchar(64) DEFAULT NULL COMMENT '第三方记录ID：钉钉record_id，企微为空，仅作追溯',
  `USERKEY` varchar(32) NOT NULL COMMENT '本地员工登录名，未匹配员工填NONE',
  `WORKDATE` varchar(8) NOT NULL COMMENT '打卡归属日期yyyyMMdd',
  `CHECKINTIME` varchar(14) DEFAULT NULL COMMENT '当天首次打卡时间yyyyMMddHHmmss',
  `DAYSTATUS` varchar(128) DEFAULT NULL COMMENT '当日状态标签串（迟到/早退/缺卡/旷工/请假/出差/加班/外出 去重合并，只标注不求和）',
  `PUNCHTIMES` varchar(256) DEFAULT NULL COMMENT '当天各次打卡时间合并串，如09:00,18:00',
  `PUNCHCOUNT` int DEFAULT NULL COMMENT '当天打卡次数',
  `CHECKINTYPE` varchar(2) DEFAULT NULL COMMENT '天级口径已废弃，置空',
  `EXCEPTIONTYPE` varchar(2) DEFAULT NULL COMMENT '已并入DAYSTATUS，置空',
  `LOCATION` varchar(256) DEFAULT NULL COMMENT '打卡地点',
  `DEVICENAME` varchar(128) DEFAULT NULL COMMENT '打卡设备或WiFi名称',
  `RAWDATA` text COMMENT '第三方原始报文JSON快照，参数可关',
  `RECEIVETIME` varchar(14) NOT NULL COMMENT '数据接收时间yyyyMMddHHmmss',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_hr_checkin_record_day` (`SOURCE`,`EXUSERID`,`WORKDATE`),
  KEY `idx_hr_checkin_record_userkey_workdate` (`USERKEY`,`WORKDATE`),
  KEY `idx_hr_checkin_record_workdate` (`WORKDATE`),
  KEY `idx_hr_checkin_record_exuserid` (`EXUSERID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;
-- ---------- P2-F4a 挂接指标：结构补列+口径收敛（块均幂等，详设 §十一 F4a 行/P2-28） ----------
-- perf_eunit.RATABLEJSON 字段级共填列（P2-17，F3 漏项；写入 UI 随 F4b，本批仅建列）
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_eunit' AND COLUMN_NAME = 'RATABLEJSON');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_eunit` ADD COLUMN `RATABLEJSON` text COMMENT ''字段级共填（P2-17/P2-26）：{gitemId:{echo,values[]}}；缺省=独立填写全值可评；删挂接同事务清理本键（F4b接线）'' AFTER `WEIGHT`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
-- perf_gitem.PROJECTID 冗余回填列（P2-28，三段式：先加可空列→存量按 GROUPID 查组回填→MODIFY 为 NOT NULL）
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_gitem' AND COLUMN_NAME = 'PROJECTID');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_gitem` ADD COLUMN `PROJECTID` varchar(32) DEFAULT NULL COMMENT ''所属项目（按GROUPID查组冗余回填，P2-28；/design按项目全量、删项目级联、F6全项目扫描直查）'' AFTER `NOTE`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
UPDATE `perf_gitem` g JOIN `perf_group` p ON g.GROUPID = p.ID
  SET g.PROJECTID = p.PROJECTID WHERE g.PROJECTID IS NULL;
ALTER TABLE `perf_gitem` MODIFY COLUMN `PROJECTID` varchar(32) NOT NULL
  COMMENT '所属项目（按GROUPID查组冗余回填，P2-28；/design按项目全量、删项目级联、F6全项目扫描直查）';
SET @idx := (SELECT COUNT(*) FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_gitem' AND INDEX_NAME = 'idx_perf_gitem_projectid');
SET @sql := IF(@idx = 0,
  'ALTER TABLE `perf_gitem` ADD KEY `idx_perf_gitem_projectid` (`PROJECTID`)',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
-- 菜单 026 授权串补指标域三点（F4 选择抽屉用；幂等，已含则跳过）
UPDATE `farm2_auth_actions`
  SET ACTIONS = CONCAT(ACTIONS, ',perfIndicator.query,perfIndicator.info,perfItype.query')
WHERE ID = 'pf000000000000000000000000000026' AND ACTIONS NOT LIKE '%perfIndicator.query%';
-- 菜单 026 授权串补目标只读点（F4a"设计器内创建指标"表单含绑定目标选择器，门控 perfTarget.query；幂等）
UPDATE `farm2_auth_actions`
  SET ACTIONS = CONCAT(ACTIONS, ',perfTarget.query')
WHERE ID = 'pf000000000000000000000000000026' AND ACTIONS NOT LIKE '%perfTarget.query%';
-- perf_gitem 注释口径同步（P2-23/25/27 拍板；对已建库的存量注释收敛，重复执行无害）
ALTER TABLE `perf_gitem` MODIFY COLUMN `AGGRFUNC` varchar(256) DEFAULT NULL
  COMMENT '动态行聚合：sum/avg/max/min（小写）；expr:模板随F5开放（本批拒收，P2-23）；DYNAMICADD=0强制空、=1必填';
ALTER TABLE `perf_gitem` MODIFY COLUMN `MAPJSON` text
  COMMENT '选项档分覆盖 {valuekey:{opt_value:{score,bars}}}，挂接时从指标OPTIONS拷贝，独立可覆盖（档分必填随F4b开放）';
-- VALUEMODE 列随 P4-F0 删除（值来源改由数据提取单元表达；文件末尾迁移块幂等删列）
-- perf_gitem.SCOPEJSON 废除（2026-10-28 拍板：纯展示提示无行为语义，填写人由评价人单元绑定；
-- v0.0.6 未发布直接摘列；已建过旧表的库幂等删列）
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_gitem' AND COLUMN_NAME = 'SCOPEJSON');
SET @sql := IF(@col > 0, 'ALTER TABLE `perf_gitem` DROP COLUMN `SCOPEJSON`', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------- P3-F2 perf_gitem.SCOREFORMULA 挂接级得分公式覆盖（R13） ----------
-- CREATE 已内联；已建过表的开发库幂等补列；NULL=用指标库公式，非空=本挂接专用。
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_gitem' AND COLUMN_NAME = 'SCOREFORMULA');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_gitem` ADD COLUMN `SCOREFORMULA` varchar(2048) DEFAULT NULL COMMENT ''R13挂接级得分公式覆盖（P3-F2）：非空=本挂接专用，NULL=用指标库公式'' AFTER `SNAPJSON`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------- P3-F6a 编辑现场测试体系两表（R14~R19，2026-10-31 详设 v0.4 §2.3） ----------
-- 测试数据与正式运行数据物理隔离：不进任何正式成绩表、不发事件；接口门控 perfProject.edit。
CREATE TABLE IF NOT EXISTS `perf_tdata` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `PROJECTID` varchar(32) NOT NULL COMMENT '所属项目（套作用域；删项目级联）',
  `SETNAME` varchar(128) NOT NULL COMMENT '套名（如：正常场景/缺值场景）',
  `SORTCODE` int(11) NOT NULL COMMENT '位次（作用域=PROJECTID 套排序）',
  `ISACTIVE` varchar(1) NOT NULL DEFAULT '0' COMMENT '当前启用套：1启用、0未启用（项目内至多一套启用，Service事务内先全置0再置1；不建库级唯一索引，flow_segment_job.ACTIVEGUARD 先例）',
  `PERSONJSON` mediumtext COMMENT '套级被评人档案 {persons:[{objkey,orgid,postid,coef,exempttype,resigned,events:[{type,key,level,date}]}]}；objkey=任意标签名（各组数据归组键，不要求真人），属性全可选（orgid/postid 仅 DISTSCOPE=2/3/4 分段方案需要）；删人=级联清该人全部票与引用分',
  `PARAMVALS` text COMMENT '套级引用参数值 {paramKey:分}（参数声明在各组 PARAMJSON、引擎入参在项目顶层，故值必须套级；与 EngineInput.paramValues 同构）',
  PRIMARY KEY (`ID`),
  KEY `idx_perf_tdata_projectid` (`PROJECTID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

CREATE TABLE IF NOT EXISTS `perf_tdata_group` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `TDATAID` varchar(32) NOT NULL COMMENT '所属测试数据套 perf_tdata.ID（删套级联）',
  `GROUPID` varchar(32) NOT NULL COMMENT '组ID（评价组/引用组；删组级联）',
  `PROJECTID` varchar(32) NOT NULL COMMENT '所属项目（冗余自套，删项目直查级联）',
  `DATAJSON` mediumtext COMMENT '组级测试数据（100人×50指标×7票≈数MB超text上限故mediumtext）。评价组={"skippedUnitIds":[],"tickets":[{objkey,groupId,unitId,raterKey,items:[{gitemId,indkey,rows:[{dynId,values}]}]}]}（形状=引擎RawTicket+objkey，多人存储视角）；引用组={"refScores":{objkey:{prokey:[分,…]}}}（按引用行prokey嵌套；数组序=实例时序，空数组=实例缺失模拟）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_tdata_group` (`TDATAID`,`GROUPID`),
  KEY `idx_perf_tdata_group_groupid` (`GROUPID`),
  KEY `idx_perf_tdata_group_projectid` (`PROJECTID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- ---------- P2-F7 perf_rrule.ACTIONTYPE 扩列（2026-10-30：动作改存系统事件身份串 对象.动作） ----------
-- CREATE 已内联 varchar(32)，裸 MODIFY 收敛早期按 varchar(2) 建表的开发库；重复执行无害。
ALTER TABLE `perf_rrule` MODIFY COLUMN `ACTIONTYPE` varchar(32) NOT NULL
  COMMENT '动作=系统事件身份串 对象.动作（如SYSTEM.NOTIFY；F7由varchar(2)扩列；事件目录POST /eventlog/cascade任选，P5命中才发射）';
ALTER TABLE `perf_rrule` MODIFY COLUMN `PROJECTID` varchar(32) NOT NULL
  COMMENT '所属项目ID（仅项目级；2026-10-30 P2-33 取消ALL全局层，无027菜单/无manageAll）';
ALTER TABLE `perf_rrule` MODIFY COLUMN `GRADE` varchar(16) NOT NULL
  COMMENT '等次key（项目等级key或固定EXEMPT=不确定档次/豁免）';
ALTER TABLE `perf_rrule` MODIFY COLUMN `PARASJSON` text
  COMMENT '所选事件参数规格下的静态字面量键值JSON（全选填，文本≤512；无参数事件为NULL）';
ALTER TABLE `perf_rrule` MODIFY COLUMN `SORTCODE` int(11) NOT NULL
  COMMENT '位次（作用域=PROJECTID，项目内排序）';

-- ---------- P3-F3 perf_group 加减分双线封顶两列（R5，2026-11-01；⑦VETO add 正/负独立累计钳制） ----------
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_group' AND COLUMN_NAME = 'CAPPLUS');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_group` ADD COLUMN `CAPPLUS` decimal(9,4) DEFAULT NULL COMMENT ''正向加减分累计上限（R5/F3）：NULL=不限'' AFTER `MAXSCORE`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_group' AND COLUMN_NAME = 'CAPMINUS');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_group` ADD COLUMN `CAPMINUS` decimal(9,4) DEFAULT NULL COMMENT ''负向加减分累计上限（绝对值；R5/F3）：NULL=不限'' AFTER `CAPPLUS`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------- P3-R43 perf_group 下限分列（2026-11-03：默认 0 不倒扣；配负数=开放扣分业务，组分可负到该分；与 MAXSCORE 组成允许区间） ----------
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_group' AND COLUMN_NAME = 'MINSCORE');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_group` ADD COLUMN `MINSCORE` decimal(9,4) NULL DEFAULT 0 COMMENT ''组下限分（R43）：默认0=最低0分不倒扣；配负数=允许组分扣到该分；与上限分组成允许区间'' AFTER `MAXSCORE`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------- P3-R40 perf_project 目标确认期限列（2026-11-01：配置随周期定义窗，起算=周期起始日/不定期=实例起始日） ----------
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_project' AND COLUMN_NAME = 'CONFIRMDAYS');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_project` ADD COLUMN `CONFIRMDAYS` int(11) DEFAULT NULL COMMENT ''目标确认期限（工作日，-365~365；负=周期开始前、0=起始日当天截止；NULL=不限期；NEEDCONFIRM=0 恒 NULL；P4 消费）'' AFTER `NEEDCONFIRM`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;


-- ---------- P4-F0 票内汇总下沉：perf_eunit 承接 ITEMAGG/FORMULAITEM，perf_group 删除两列（2026-11-03 拍板；v0.0.6 未发布直改） ----------
-- 1) perf_eunit 加 ITEMAGG（指标汇总到本单元票：weighted_sum/avg/sum/formula）
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_eunit' AND COLUMN_NAME = 'ITEMAGG');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_eunit` ADD COLUMN `ITEMAGG` varchar(32) NOT NULL DEFAULT ''weighted_sum'' COMMENT ''票内汇总（指标→本单元票）：weighted_sum按指标权重/avg取平均/sum累加/formula走FORMULAITEM'' AFTER `UNITAGGR`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 2) perf_eunit 加 FORMULAITEM（指标汇总公式，ITEMAGG=formula 生效）
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_eunit' AND COLUMN_NAME = 'FORMULAITEM');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_eunit` ADD COLUMN `FORMULAITEM` varchar(2048) DEFAULT NULL COMMENT ''指标汇总公式（ITEMAGG=formula 生效）：多指标→一张票分；变量 {ind.指标key}/{param.key}/{sheet.coef}'' AFTER `ITEMAGG`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 3) 开发库回填：perf_group 旧两列仍在时，按组旧值回填其下全部单元（一次性；新装库组列已删，整段跳过）
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_group' AND COLUMN_NAME = 'ITEMAGG');
SET @sql := IF(@col > 0,
  'UPDATE `perf_eunit` e JOIN `perf_group` g ON e.GROUPID = g.ID SET e.ITEMAGG = g.ITEMAGG WHERE g.ITEMAGG IS NOT NULL',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_group' AND COLUMN_NAME = 'FORMULAITEM');
SET @sql := IF(@col > 0,
  'UPDATE `perf_eunit` e JOIN `perf_group` g ON e.GROUPID = g.ID SET e.FORMULAITEM = g.FORMULAITEM WHERE g.FORMULAITEM IS NOT NULL',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 3.5) perf_gitem 删除 VALUEMODE（P4-F0：值来源改由数据提取单元表达，唯一事实源）
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_gitem' AND COLUMN_NAME = 'VALUEMODE');
SET @sql := IF(@col > 0, 'ALTER TABLE `perf_gitem` DROP COLUMN `VALUEMODE`', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 4) perf_group 删除 ITEMAGG / FORMULAITEM（幂等：列不存在则跳过）
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_group' AND COLUMN_NAME = 'ITEMAGG');
SET @sql := IF(@col > 0, 'ALTER TABLE `perf_group` DROP COLUMN `ITEMAGG`', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_group' AND COLUMN_NAME = 'FORMULAITEM');
SET @sql := IF(@col > 0, 'ALTER TABLE `perf_group` DROP COLUMN `FORMULAITEM`', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------- P4-echo 回显字段配置+锁行（2026-11-03 拍板；v0.0.6 未发布，开发库幂等补列） ----------
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_eunit' AND COLUMN_NAME = 'SHOWVALUEJSON');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_eunit` ADD COLUMN `SHOWVALUEJSON` text COMMENT ''回显字段（P4-echo）：{gitemId:{values[]}}只读看前排，全类型，与RATABLEJSON独立''',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_eunit' AND COLUMN_NAME = 'SHOWROWLOCK');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_eunit` ADD COLUMN `SHOWROWLOCK` varchar(1) NOT NULL DEFAULT ''0'' COMMENT ''锁行：1=动态指标禁增删行仅回显行''',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;


-- ============================================================================
-- P4-F1 运行时 14 表（2026-11-04，依据 docs/第二期_绩效/批次记录/P4-详设.md v0.3 §三）
-- ============================================================================

-- ---------- 1) perf_cycle 考核周期实例（P4-详设 §3.1） ----------
CREATE TABLE IF NOT EXISTS `perf_cycle` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '骨架状态（恒1；周期无删除，终态走CSTATE=7/8）',
  `NOTE` varchar(512) DEFAULT NULL,
  `PROJECTID` varchar(32) NOT NULL COMMENT '所属考核项目',
  `NAME` varchar(128) NOT NULL COMMENT '周期名（如2026-Q1；活动期同项目同名互斥，终态可共存）',
  `BEGINDATE` varchar(8) NOT NULL COMMENT '考核数据期间起（yyyyMMdd）',
  `ENDDATE` varchar(8) NOT NULL COMMENT '考核数据期间止（yyyyMMdd）',
  `CONFJSON` mediumtext COMMENT '结构快照v4（项目/分组/单元/挂接/360组/窗口/公示申诉天数/结果规则/机构分段成员），启动冻结',
  `CSTATE` varchar(2) NOT NULL DEFAULT '1' COMMENT '周期态：1未启动、2目标确认中、3进行中、4评价窗口期、5校准中、6公示中、7已发布、8已强制停止',
  `CONFIRMDEADLINE` varchar(8) DEFAULT NULL COMMENT '目标确认截止日 yyyyMMdd（F1b：启动按 CONFIRMDAYS 工作日推算落值，NULL=不限期；管理员可在确认窗口卡片改期，只改本周期不回写模板）',
  `PUBLISHEND` varchar(14) DEFAULT NULL COMMENT '公示截止时间（P5）',
  `ACTIVEGUARD` varchar(1) DEFAULT '1' COMMENT '并发启动守卫：活动周期=1，终态7/8置NULL（代码维护，禁生成列）',
  `ISLATEST` varchar(1) NOT NULL DEFAULT '1' COMMENT '1最新周期、0历史（新周期启动时旧周期置0；强停保留）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_cycle_active` (`PROJECTID`,`ACTIVEGUARD`),
  UNIQUE KEY `uk_perf_cycle_name` (`PROJECTID`,`NAME`,`ACTIVEGUARD`),
  KEY `idx_perf_cycle_proj_latest` (`PROJECTID`,`ISLATEST`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- ---------- 2) perf_sheet 考核表（每人/每机构一张；P4-详设 §3.2） ----------
CREATE TABLE IF NOT EXISTS `perf_sheet` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `CUSERNAME` varchar(64) NOT NULL COMMENT '创建人姓名冗余（数据量大免join）',
  `EUSERNAME` varchar(64) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '骨架状态（恒1；移除=物理删级联）',
  `NOTE` varchar(512) DEFAULT NULL COMMENT '本期备注（启动向导临时剔除/加人说明写此）',
  `CYCLEID` varchar(32) NOT NULL COMMENT '所属周期',
  `OBJKEY` varchar(32) NOT NULL COMMENT '被考核员工 loginname',
  `OBJNAME` varchar(64) NOT NULL COMMENT '被考核员工姓名（启动时冗余）',
  `ORGID` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '考核时点机构快照ID（调岗不重算，域模型§7.3）',
  `ORGNAME` varchar(256) DEFAULT NULL COMMENT '机构名快照',
  `POSTID` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '考核时点主岗快照ID',
  `POSTNAME` varchar(128) DEFAULT NULL COMMENT '主岗名快照',
  `MGRKEY` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '启动时点直属上级loginname快照（仅供目标确认；NONE=只能管理员强制确认）',
  `SSTATE` varchar(2) NOT NULL DEFAULT '1' COMMENT '表态：1待目标确认、2执行中、3待评价、4评价中、5待校准、6待面谈、7待本人确认、8已完成、9特殊处理',
  `TOTALSCORE` decimal(18,4) DEFAULT NULL COMMENT '综合得分（重算回写，4位小数）',
  `REVISION` int(11) NOT NULL DEFAULT 0 COMMENT '乐观锁版本（CAS重算冲突重试）',
  `COEF` decimal(9,4) NOT NULL DEFAULT 1.0000 COMMENT '负荷与价值系数（默认1；{sheet.coef}引用，仅公式显式引用时参与）',
  `GRADE` varchar(16) DEFAULT NULL COMMENT '校准后等次key（P5；锁定值，重算不覆盖；特殊处理/未入档为 NULL）',
  `ORIGRADE` varchar(16) DEFAULT NULL COMMENT '校准前等次（P5；无对照等次为 NULL）',
  `RANKNO` int(11) DEFAULT NULL COMMENT '分布范围内排位（P5；避开保留字RANK）',
  `EXEMPTTYPE` varchar(2) NOT NULL DEFAULT '0' COMMENT '特殊处理：0正常、1试用期不定档、2病事假超半年、3立案未结、4其他',
  `SELFCONFIRM` varchar(1) NOT NULL DEFAULT '0' COMMENT '本人目标确认：1已确认、0未确认',
  `SELFCONFIRMTIME` varchar(14) DEFAULT NULL COMMENT '本人确认时间',
  `MGRCONFIRM` varchar(1) NOT NULL DEFAULT '0' COMMENT '上级复核：1已复核、0未复核',
  `MGRCONFIRMTIME` varchar(14) DEFAULT NULL COMMENT '上级复核时间',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_sheet_obj` (`CYCLEID`,`OBJKEY`),
  KEY `idx_perf_sheet_cycle_state` (`CYCLEID`,`SSTATE`),
  KEY `idx_perf_sheet_objkey` (`OBJKEY`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- ---------- 3) perf_etask 评价任务（物化时点=开窗，7型不建行；P4-详设 §3.3） ----------
CREATE TABLE IF NOT EXISTS `perf_etask` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `CUSERNAME` varchar(64) NOT NULL,
  `EUSERNAME` varchar(64) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '骨架状态（恒1；任务关闭/豁免走TSTATE）',
  `NOTE` varchar(512) DEFAULT NULL,
  `CYCLEID` varchar(32) NOT NULL COMMENT '所属周期',
  `SHEETID` varchar(32) NOT NULL COMMENT '所属考核表',
  `GROUPID` varchar(32) NOT NULL COMMENT '评价分组（UNITID已定位组，此列冗余便于查询）',
  `UNITID` varchar(32) NOT NULL COMMENT '评分单元',
  `RATERKEY` varchar(32) NOT NULL COMMENT '评价人loginname（匿名单元真名仅存此表，查询面按ANONYMOUS脱敏）',
  `RATERNAME` varchar(64) NOT NULL COMMENT '评价人姓名冗余',
  `ANONYMOUS` varchar(1) NOT NULL DEFAULT '0' COMMENT '1匿名（查询面显"匿名评价人N"，真名仅库表可溯）、0实名',
  `TSTATE` varchar(2) NOT NULL DEFAULT '1' COMMENT '任务态：1待评价、2已提交、3已豁免（skipped供引擎重归一化）、4已关闭（关窗未交/撤任务）',
  `SUBMITTIME` varchar(14) DEFAULT NULL COMMENT '提交时间',
  `WARNED` varchar(1) NOT NULL DEFAULT '0' COMMENT '催办标记：1已发催办、0未发（催办一次）',
  `REOPENFLAG` varchar(1) NOT NULL DEFAULT '0' COMMENT 'F3重开特许标记：1补评/返工任务（关窗后凭此列+TSTATE=1获得交票资格），提交成功清0',
  `CLOSESOURCE` varchar(1) NOT NULL DEFAULT '1' COMMENT 'F3关闭来源：1关窗定格、2管理员人工关闭（reopenByIds 不恢复人工关闭行）',
  `FORCEFLAG` varchar(1) NOT NULL DEFAULT '0' COMMENT 'F3护栏强制放行：1管理员已强制放行填写顺序护栏，按任务一次性，提交成功清0',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_etask_biz` (`SHEETID`,`UNITID`,`RATERKEY`),
  KEY `idx_perf_etask_rater_state` (`RATERKEY`,`TSTATE`),
  KEY `idx_perf_etask_cycleid` (`CYCLEID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- ---------- 4) perf_score 评分明细（P4-详设 §3.4） ----------
CREATE TABLE IF NOT EXISTS `perf_score` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `CUSERNAME` varchar(64) NOT NULL,
  `EUSERNAME` varchar(64) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '骨架状态（恒1）',
  `NOTE` varchar(512) DEFAULT NULL,
  `CYCLEID` varchar(32) NOT NULL COMMENT '所属周期',
  `SHEETID` varchar(32) NOT NULL COMMENT '所属考核表',
  `GROUPID` varchar(32) NOT NULL COMMENT '评价分组',
  `UNITID` varchar(32) NOT NULL COMMENT '评分单元',
  `INDKEY` varchar(64) NOT NULL COMMENT '指标key（坐标段；挂接行ID稳定）',
  `RATERKEY` varchar(32) NOT NULL COMMENT '评价人loginname；系统票=NONE',
  `DYNID` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '动态行ID（perf_dynitem.ID），NONE=库内指标行',
  `SCORE` decimal(18,4) DEFAULT NULL COMMENT '该评价人对该指标的评分投影（引擎③回写；VALUESJSON是唯一录入事实源）',
  `VALUESJSON` text COMMENT '指标值录入（按VALUEKEY：佐证/多分值/附件ID清单）',
  `SUBMITTED` varchar(1) NOT NULL DEFAULT '0' COMMENT '1已提交锁定、0草稿；系统票插入即1',
  `SRCIDS` varchar(1024) DEFAULT NULL COMMENT '系统票来源数据池行ID（逗号拼接）；defval默认值票为空',
  `FROZEN` varchar(1) NOT NULL DEFAULT '0' COMMENT '1已定格（系统票关窗定格/人工票提交即锁）、0未定格（池行到达可刷新）',
  `FREEZETIME` varchar(14) DEFAULT NULL COMMENT '定格时间',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_score_biz` (`SHEETID`,`GROUPID`,`UNITID`,`INDKEY`,`DYNID`,`RATERKEY`),
  KEY `idx_perf_score_lookup` (`CYCLEID`,`INDKEY`,`DYNID`,`RATERKEY`),
  KEY `idx_perf_score_sheet_unit` (`SHEETID`,`UNITID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- ---------- 5) perf_dynitem 动态指标行（精简骨架；不存分，P4-详设 §3.5） ----------
CREATE TABLE IF NOT EXISTS `perf_dynitem` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '骨架状态（恒1）',
  `CYCLEID` varchar(32) NOT NULL COMMENT '所属周期',
  `SHEETID` varchar(32) NOT NULL COMMENT '所属考核表',
  `GROUPID` varchar(32) NOT NULL COMMENT '评价分组',
  `INDKEY` varchar(64) NOT NULL COMMENT '动态添加指标key（挂接DYNAMICADD=1）',
  `VALUESJSON` text COMMENT '行自定义字段值（列元定义=挂接指标perf_ivalue值定义快照）',
  `SORTCODE` int(11) NOT NULL COMMENT '位次（作用域=(SHEETID,GROUPID,INDKEY)，FarmSortUtils）',
  `ROWSTATE` varchar(1) NOT NULL DEFAULT '1' COMMENT 'F3行状态：1草稿（仅属主评价人取票可见）、2正式（提交转正式，他单元只读可见）',
  `RATERKEY` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT 'F3行属主评价人loginname（动态行仅本人单元可增删，改派时随票换属主）',
  PRIMARY KEY (`ID`),
  KEY `idx_perf_dynitem_scope` (`SHEETID`,`GROUPID`,`INDKEY`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- ---------- 6) perf_checkin 过程沟通（P4-详设 §3.6；F4 补 CHECKDATE 业务日期） ----------
CREATE TABLE IF NOT EXISTS `perf_checkin` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '骨架状态（恒1；本人可改删，物理删）',
  `CYCLEID` varchar(32) NOT NULL COMMENT '所属周期',
  `SHEETID` varchar(32) NOT NULL COMMENT '所属考核表',
  `TARGETID` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '关联目标ID（perf_target），NONE=仅挂考核表的总体进展',
  `CHECKDATE` varchar(8) DEFAULT NULL COMMENT '沟通业务日期yyyyMMdd（F4；默认登记当天，限周期区间；CTIME 仍为系统登记时刻）',
  `PROGRESS` decimal(5,2) DEFAULT NULL COMMENT '进度百分比0~100',
  `RISKFLAG` varchar(1) NOT NULL DEFAULT '0' COMMENT '1有风险、0无',
  `CONTENT` varchar(1024) NOT NULL COMMENT '沟通内容',
  PRIMARY KEY (`ID`),
  KEY `idx_perf_checkin_sheet_ctime` (`SHEETID`,`CTIME`),
  KEY `idx_perf_checkin_cycleid` (`CYCLEID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- ---------- 7) perf_keyevent 关键事件（平时功过账，只追加；P4-详设 §3.7） ----------
CREATE TABLE IF NOT EXISTS `perf_keyevent` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '骨架状态（恒1；只追加，删除需del点码+audit）',
  `CYCLEID` varchar(32) NOT NULL COMMENT '所属周期',
  `SHEETID` varchar(32) NOT NULL COMMENT '所属考核表',
  `EVENTDATE` varchar(8) NOT NULL COMMENT '事件发生日（yyyyMMdd）',
  `POLARITY` varchar(1) NOT NULL COMMENT '极性：1正向（功）、2负向（过）',
  `EVENTTYPE` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '事件类型码：大写^[A-Z][A-Z0-9_]{0,31}$（如PUNISH），has_event条件段；NONE=普通功过不进条件',
  `EVENTKEY` varchar(64) NOT NULL DEFAULT 'NONE' COMMENT '事件分类/外部台账关联key（NONE=无）',
  `EVENTLEVEL` int(11) NOT NULL DEFAULT 1 COMMENT '事件等级（默认1，越大越重）',
  `CONTENT` varchar(1024) NOT NULL COMMENT '事件内容',
  PRIMARY KEY (`ID`),
  KEY `idx_perf_keyevent_sheet_date` (`SHEETID`,`EVENTDATE`),
  KEY `idx_perf_keyevent_cycle_type` (`CYCLEID`,`EVENTTYPE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- ---------- 8) perf_resolve_fail 解析/取数异常处置台账（P4-详设 §3.8） ----------
CREATE TABLE IF NOT EXISTS `perf_resolve_fail` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '骨架状态（恒1；处置态走FSTATE）',
  `NOTE` varchar(512) DEFAULT NULL,
  `CYCLEID` varchar(32) NOT NULL COMMENT '所属周期',
  `SHEETID` varchar(32) NOT NULL COMMENT '所属考核表',
  `GROUPID` varchar(32) NOT NULL COMMENT '评价分组',
  `UNITID` varchar(32) NOT NULL COMMENT '评分单元',
  `EVALTYPE` varchar(2) NOT NULL COMMENT '单元评价人解析型：1本人~7数据提取',
  `FAILTYPE` varchar(2) NOT NULL COMMENT '失败类型：1无直属、2链断或环、3岗位职务空缺、4候选不足下限、5停用离职、6抽样不足、7数据缺失按配置跳过（系统自动FSTATE=3/HANDLERKEY=SYSTEM）、9其他',
  `REASON` varchar(512) DEFAULT NULL COMMENT '失败详情（结构化失败不500）',
  `FAILSAFE` varchar(2) DEFAULT NULL COMMENT '失败时单元降级配置快照：1跳过、2回退直属、3转人工',
  `FSTATE` varchar(2) NOT NULL DEFAULT '1' COMMENT '处置态：1待处理、2已指派、3已跳过、4已废弃',
  `ASSIGNKEY` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '指派评价人loginname（多人时首个+",N"或JSON，列表完整展示）',
  `ASSIGNNAME` varchar(64) DEFAULT NULL COMMENT '指派评价人姓名',
  `HANDLERKEY` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '处理人loginname（系统自动=SYSTEM）',
  `HANDLETIME` varchar(14) DEFAULT NULL COMMENT '处理时间',
  PRIMARY KEY (`ID`),
  KEY `idx_perf_resfail_cycle_fstate` (`CYCLEID`,`FSTATE`),
  KEY `idx_perf_resfail_sheet_unit` (`SHEETID`,`UNITID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- ---------- 9) perf_rater_group 360评价人组（项目级定义，P4-详设 §3.9） ----------
CREATE TABLE IF NOT EXISTS `perf_rater_group` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `PROJECTID` varchar(32) NOT NULL COMMENT '所属考核项目（组为项目级资源，6型单元按ID引用）',
  `NAME` varchar(128) NOT NULL COMMENT '组名（项目内唯一）',
  `SCOPEJSON` text NOT NULL COMMENT '候选范围 {posts:[],orgs:[],roles:[],users:[]}（岗位主兼岗/机构子树/角色/指定人并集去重，与POSTSCOPE同构）',
  `PICKMODE` varchar(1) NOT NULL DEFAULT '1' COMMENT '圈人模式：1直接发卷、2HR圈定',
  `RATERCOUNT` int(11) DEFAULT NULL COMMENT '评价人数N：直接发卷时候选>N确定性随机取N、候选≤N或为空全员；HR圈定时为建议人数（2026-11-04拍板：抽去RANDOMPICK开关，N非空即抽样）',
  `MINRATER` int(11) DEFAULT NULL COMMENT '最少有效票（算分闸：收到的有效票少于此数该单元挂起不出分；空=不限；候选不足启动即记台账）',
  `SORTCODE` int(11) NOT NULL COMMENT '位次（作用域=PROJECTID，FarmSortUtils）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_rater_group_name` (`PROJECTID`,`NAME`),
  KEY `idx_perf_rater_group_projectid` (`PROJECTID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- ---------- 10) perf_rater_list 360周期候选名单（启动冻结，P4-详设 §3.10） ----------
CREATE TABLE IF NOT EXISTS `perf_rater_list` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '骨架状态（恒1；回避/选中走LSTATE）',
  `CYCLEID` varchar(32) NOT NULL COMMENT '所属周期',
  `SHEETID` varchar(32) NOT NULL COMMENT '所属考核表（名单按被评人逐表冻结）',
  `RATERGROUPID` varchar(32) NOT NULL COMMENT '360评价人组ID',
  `CANDIDATEKEY` varchar(32) NOT NULL COMMENT '候选人loginname（排除本人/离职/停用后冻结）',
  `CANDNAME` varchar(64) NOT NULL COMMENT '候选人姓名冗余',
  `LSTATE` varchar(2) NOT NULL DEFAULT '1' COMMENT '名单态：1候选有效、2选中（随机中签/HR圈定）、3回避（开窗取人时排除）',
  `REASON` varchar(512) DEFAULT NULL COMMENT '回避原因（置3必填）',
  `AUDITKEY` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '圈定/回避操作人loginname',
  `AUDITTIME` varchar(14) DEFAULT NULL COMMENT '圈定/回避操作时间',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_rater_list_biz` (`SHEETID`,`RATERGROUPID`,`CANDIDATEKEY`),
  KEY `idx_perf_rater_list_cycle_lstate` (`CYCLEID`,`LSTATE`),
  KEY `idx_perf_rater_list_group_sheet` (`RATERGROUPID`,`SHEETID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- ---------- 11) perf_cycle_window 评价窗口运行态（v0.3新增；F2c-2 改每评价人单元一窗，P4-详设 §3.11/§19.2） ----------
CREATE TABLE IF NOT EXISTS `perf_cycle_window` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '骨架状态（恒1；窗口态走WSTATE）',
  `CYCLEID` varchar(32) NOT NULL COMMENT '所属周期',
  `UNITID` varchar(32) NOT NULL COMMENT '评价人单元ID（F2c-2起每单元一窗）',
  `GROUPID` varchar(32) NOT NULL COMMENT '所属评价分组ID（冗余列，供按组折叠展示与SQL过滤）',
  `WINBEGIN` varchar(14) NOT NULL COMMENT '窗起（配置=单元WINDJSON自然日偏移物化当天000000；手输=管理员指定）',
  `WINEND` varchar(14) NOT NULL COMMENT '窗止（当天235959）',
  `WSTATE` varchar(1) NOT NULL DEFAULT '1' COMMENT '窗口态：1待开、2已开、3已关（扫描器/手动/强停全部以此行为准）',
  `OPENTIME` varchar(14) DEFAULT NULL COMMENT '实际开窗时间',
  `CLOSETIME` varchar(14) DEFAULT NULL COMMENT '实际关窗时间',
  `OPENBY` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '开窗者：SCANNER或管理员loginname',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_cycle_window` (`CYCLEID`,`UNITID`),
  KEY `idx_pcw_group` (`CYCLEID`,`GROUPID`),
  KEY `idx_perf_window_due` (`WSTATE`,`WINBEGIN`,`WINEND`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- ---------- 12) perf_data_register 数据注册（白名单+治理，F6业务代码；P4-详设 §3.12） ----------
CREATE TABLE IF NOT EXISTS `perf_data_register` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `REGNAME` varchar(128) NOT NULL COMMENT '注册名称（如"CRM回款金额"）',
  `REGKEY` varchar(160) DEFAULT NULL COMMENT '对外统一注册key（主体前缀-INDKEY-VALUEKEY，如P-i011-value），唯一，HTTP/Excel单字段定位',
  `INDID` varchar(32) NOT NULL COMMENT '指标ID（注册时自指标值定义继承快照）',
  `INDKEY` varchar(64) NOT NULL COMMENT '指标key冗余',
  `VALUEKEY` varchar(64) NOT NULL COMMENT '指标值key',
  `VALUETYPE` varchar(2) NOT NULL COMMENT '值类型快照：仅3数字、11选项单选（其余类型不予注册）',
  `SUBJECTTYPE` varchar(1) NOT NULL DEFAULT '1' COMMENT '主体类型：1人、2机构、3公司（同指标值按主体各注册一行）',
  `RETAINDAYS` int(11) NOT NULL DEFAULT 365 COMMENT '池数据保留天数（按RECEIVETIME物理清理）',
  `PUSHWINDOWDAYS` int(11) DEFAULT NULL COMMENT '允许提前推送窗口天数（NULL=不限）',
  `ALLOWEDUSERS` varchar(1024) DEFAULT NULL COMMENT '允许的接口账号loginname JSON数组，空=任意',
  `EVENTKEY` varchar(64) DEFAULT NULL COMMENT '绑定事件身份（事件通配推送入口）',
  `VALUEPARAM` varchar(64) DEFAULT NULL COMMENT '事件参数→值字段名映射',
  `SUBJECTPARAM` varchar(64) DEFAULT NULL COMMENT '事件参数→主体字段名映射',
  `DATEPARAM` varchar(64) DEFAULT NULL COMMENT '事件参数→发生日期字段名映射',
  `SORTCODE` int(11) NOT NULL COMMENT '位次（作用域=全表，FarmSortUtils全局位次）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_pdr_biz` (`SUBJECTTYPE`,`INDID`,`VALUEKEY`),
  UNIQUE KEY `uk_perf_pdr_regkey` (`REGKEY`),
  KEY `idx_perf_pdr_eventkey` (`EVENTKEY`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- ---------- 13) perf_data_value 数据池值（多条；STATE 1有效/9作废软删；P4-详设 §3.12） ----------
CREATE TABLE IF NOT EXISTS `perf_data_value` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1有效、9作废（软删留痕，查询只认1，物理清理交保留期）',
  `REGISTERID` varchar(32) NOT NULL COMMENT '数据注册ID',
  `SUBJECTTYPE` varchar(1) NOT NULL COMMENT '主体类型：1人、2机构、3公司',
  `SUBJECTKEY` varchar(32) NOT NULL COMMENT '主体：loginname/机构ID/公司=NONE',
  `INDKEY` varchar(64) NOT NULL COMMENT '指标key冗余',
  `VALUEKEY` varchar(64) NOT NULL COMMENT '指标值key冗余',
  `OCCURDATE` varchar(8) NOT NULL COMMENT '业务发生日（yyyyMMdd；区间过滤/折叠排序用）',
  `RECEIVETIME` varchar(14) NOT NULL COMMENT '接收时间（保留期清理基准，迟到数据不被错杀）',
  `NUMVAL` decimal(18,6) DEFAULT NULL COMMENT '数字值（VALUETYPE=3）',
  `OPTVAL` varchar(64) DEFAULT NULL COMMENT '选项原始值（VALUETYPE=11）',
  `SOURCE` varchar(2) NOT NULL COMMENT '来源：1HTTP、2EXCEL、3EVENT',
  `BATCHID` varchar(64) NOT NULL COMMENT '推送批次号（幂等键段）',
  `LINENO` int(11) NOT NULL COMMENT '批次内行号（幂等键段；first/last排序段）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_pdv_idem` (`SOURCE`,`BATCHID`,`LINENO`),
  KEY `idx_perf_pdv_lookup` (`REGISTERID`,`SUBJECTKEY`,`OCCURDATE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- ---------- 14) perf_data_batch 数据推送批次（P4-详设 §3.12） ----------
CREATE TABLE IF NOT EXISTS `perf_data_batch` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '骨架状态（恒1；批次态走LSTATE）',
  `BATCHID` varchar(64) NOT NULL COMMENT '业务批次号（HTTP=调用方传/Excel=EXCEL-毫秒-短UUID/事件=身份主体日期拼装）',
  `SOURCE` varchar(2) NOT NULL COMMENT '来源：1HTTP、2EXCEL、3EVENT',
  `APICUSER` varchar(32) DEFAULT NULL COMMENT '推送接口账号loginname',
  `TOTAL` int(11) NOT NULL DEFAULT 0 COMMENT '总行数',
  `SUCCESS` int(11) NOT NULL DEFAULT 0 COMMENT '成功行数',
  `FAIL` int(11) NOT NULL DEFAULT 0 COMMENT '失败行数',
  `BODYHASH` varchar(64) NOT NULL COMMENT '规范化请求体SHA-256（同号重放：同hash返回首结果，不同hash报BATCH_CONFLICT）',
  `DETAILJSON` text COMMENT '逐行结果/错误明细',
  `LSTATE` varchar(2) NOT NULL COMMENT '批次态：1全成、2部分成功',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_data_batch_batchid` (`BATCHID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- ---------- P4-F1 菜单 028 考核周期（TREECODE 动态拼父行；027数据注册F6/029我的评价F3预留） ----------
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000028', '20261104000000', '20261104000000', 'sysadmin', 'sysadmin',
       '1', '', '考核周期', 4, 'pf000000000000000000000000000001',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000001') p),
              'pf000000000000000000000000000028'),
       '1',
       'perfCycle*,perfSheet*,perfProject.query',
       'FRAME', '/system/perfcycle', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000028');

-- P4-F1-4 审查 M5：028 授权串补跨模块选择器点码 perfProject.query（启动向导项目下拉/列表项目名回填；
-- 详设 §十一"028 授权串含跨模块选择器点码"。已按旧串建过菜单的库幂等补齐，重复执行无害）
UPDATE `farm2_auth_actions` SET ACTIONS = 'perfCycle*,perfSheet*,perfProject.query'
  WHERE ID = 'pf000000000000000000000000000028' AND ACTIONS = 'perfCycle*,perfSheet*';

-- ---------- P4-F1 按钮级权限点 078~082（考核周期菜单下） ----------
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000078', '20261104000000', '20261104000000', 'sysadmin', 'sysadmin',
       '1', '', '考核周期查询', 1, 'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000078'),
       '2', 'perfCycle.query', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000078');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000079', '20261104000000', '20261104000000', 'sysadmin', 'sysadmin',
       '1', '', '考核周期启动', 2, 'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000079'),
       '2', 'perfCycle.start', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000079');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000080', '20261104000000', '20261104000000', 'sysadmin', 'sysadmin',
       '1', '', '考核周期强停', 3, 'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000080'),
       '2', 'perfCycle.stop', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000080');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000081', '20261104000000', '20261104000000', 'sysadmin', 'sysadmin',
       '1', '', '考核表查询', 4, 'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000081'),
       '2', 'perfSheet.query', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000081');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000082', '20261104000000', '20261104000000', 'sysadmin', 'sysadmin',
       '1', '', '花名册维护', 5, 'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000082'),
       '2', 'perfSheet.edit', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000082');

-- ---------- P4-F1-5 按钮级权限点 083（手动建窗；F1b/F2a 的 /advance 开窗执行/强制确认沿用同点码；
-- 后续 F7 追加点码从 084 起。注意：key 一旦种为具体权限点，028 授权串 perfCycle* 通配不再放行
-- （FarmActionCheck 收窄规则），非超管角色需在角色授权里显式勾选 080~083 按钮节点） ----------
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000083', '20261105000000', '20261105000000', 'sysadmin', 'sysadmin',
       '1', '', '窗口操作', 6, 'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000083'),
       '2', 'perfCycle.advance', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000083');

-- ---------- R49 按钮级权限点 084（删除周期；仅未启动 1/已强停 8 可删，服务端硬门禁；
-- 种为具体点码后 028 的 perfCycle* 通配不收口，非超管角色须显式勾选；幂等） ----------
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000084', '20261105000000', '20261105000000', 'sysadmin', 'sysadmin',
       '1', '', '考核周期删除', 7, 'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000084'),
       '2', 'perfCycle.delete', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000084');

-- ---------- F2b 按钮级权限点 085（360 圈定工作台：圈入/取消/回避/模板；
-- 点码 perfEtask.pick 不被 028 的 perfCycle*/perfSheet* 通配收口，非超管角色须显式勾选；幂等） ----------
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000085', '20261105000000', '20261105000000', 'sysadmin', 'sysadmin',
       '1', '', '360圈定操作', 8, 'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000085'),
       '2', 'perfEtask.pick', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000085');

-- ---------- F2a-3 按钮级权限点 086（失败台账人工处置：指派/跳过/恢复；
-- 同样不被 028 的 perfCycle* 通配收口，非超管角色须显式勾选；幂等） ----------
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000086', '20261106000000', '20261106000000', 'sysadmin', 'sysadmin',
       '1', '', '失败台账处置', 9, 'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000086'),
       '2', 'perfEtask.handle', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000086');

-- ---------- F2a-3：perf_audit.ACTION 注释扩注 FAIL_ASSIGN/FAIL_SKIP/FAIL_REVIVE（重复执行无害） ----------
ALTER TABLE `perf_audit` MODIFY COLUMN `ACTION` varchar(64) NOT NULL
  COMMENT '动作（EDIT变更/DISABLE禁用/ENABLE恢复/DELETE删除/ALIGN_DEL对齐级联删/START周期启动/FAIL_ASSIGN台账指派/FAIL_SKIP台账人工跳过/FAIL_REVIVE台账恢复等）';

-- ---------- P4-F1-2b：360组人数模型收敛（2026-11-04拍板：删随机开关/中签人数/上限，收敛为评价人数N+最少有效票；幂等迁移） ----------
-- 新列 RATERCOUNT（已存在跳过：information_schema 守卫）
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_rater_group' AND COLUMN_NAME = 'RATERCOUNT');
SET @sql := IF(@col = 0, 'ALTER TABLE `perf_rater_group` ADD COLUMN `RATERCOUNT` int(11) DEFAULT NULL COMMENT ''评价人数N：候选>N随机取N、≤N全员、空=全员；HR圈定为建议人数'' AFTER `PICKMODE`', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
-- 删旧三列（幂等：列存在才 DROP）
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_rater_group' AND COLUMN_NAME = 'RANDOMPICK');
SET @sql := IF(@col > 0, 'ALTER TABLE `perf_rater_group` DROP COLUMN `RANDOMPICK`', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_rater_group' AND COLUMN_NAME = 'PICKCOUNT');
SET @sql := IF(@col > 0, 'ALTER TABLE `perf_rater_group` DROP COLUMN `PICKCOUNT`', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_rater_group' AND COLUMN_NAME = 'MAXRATER');
SET @sql := IF(@col > 0, 'ALTER TABLE `perf_rater_group` DROP COLUMN `MAXRATER`', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------- P4-F1-2：perf_eunit.MINRATER/MAXRATER 上移至 perf_rater_group（6型改引用360组；幂等删列） ----------
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_eunit' AND COLUMN_NAME = 'MINRATER');
SET @sql := IF(@col > 0, 'ALTER TABLE `perf_eunit` DROP COLUMN `MINRATER`', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_eunit' AND COLUMN_NAME = 'MAXRATER');
SET @sql := IF(@col > 0, 'ALTER TABLE `perf_eunit` DROP COLUMN `MAXRATER`', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------- P4-F1-4：perf_audit.ACTION 注释扩注 START 周期启动（重复执行无害；新装随建表即新注释） ----------
ALTER TABLE `perf_audit` MODIFY COLUMN `ACTION` varchar(64) NOT NULL
  COMMENT '动作（EDIT变更/DISABLE禁用/ENABLE恢复/DELETE删除/ALIGN_DEL对齐级联删/START周期启动等）';

-- ---------- 特殊处理原因字典化（2026-11-05拍板）：PERF_EXEMPT_TYPE 实体+3 项；
-- 「0 正常」为引擎语义锚点、「4 其他」为系统兜底项，均内置代码不入库；全部幂等。
-- 2026-12-05 加固（配合 PerfExemptDictRunner 启动自供给，双供给并存）：守卫由固定 ID 改按
-- KEYID（实体）/实体KEYID+项KEYID（字典项）判存在，字典项 ENTITYID 改子查询动态取值——
-- Runner 先以 UUID 建好实体后再补跑本 SQL，不再产生重复实体或 ENTITYID 挂空的孤儿字典项。 ----------
INSERT INTO `farm2_auth_dicentity`
SELECT 'pfde000000000000000000000000001', '20261105000000', '20261105000000', 'sysadmin', 'sysadmin',
       '1', '', '特殊处理原因', 'PERF_EXEMPT_TYPE', '1'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_dicentity` WHERE `KEYID` = 'PERF_EXEMPT_TYPE');

INSERT INTO `farm2_auth_dictype`
SELECT 'pfdt000000000000000000000000001', '20261105000000', '20261105000000', 'sysadmin', 'sysadmin',
       '1', '', '试用期不定档', '1', '1',
       (SELECT `ID` FROM `farm2_auth_dicentity` WHERE `KEYID` = 'PERF_EXEMPT_TYPE' LIMIT 1)
FROM DUAL
WHERE NOT EXISTS (
  SELECT 1 FROM `farm2_auth_dictype` t
  INNER JOIN `farm2_auth_dicentity` e ON t.`ENTITYID` = e.`ID`
  WHERE e.`KEYID` = 'PERF_EXEMPT_TYPE' AND t.`KEYID` = '1');

INSERT INTO `farm2_auth_dictype`
SELECT 'pfdt000000000000000000000000002', '20261105000000', '20261105000000', 'sysadmin', 'sysadmin',
       '1', '', '病事假超半年', '2', '2',
       (SELECT `ID` FROM `farm2_auth_dicentity` WHERE `KEYID` = 'PERF_EXEMPT_TYPE' LIMIT 1)
FROM DUAL
WHERE NOT EXISTS (
  SELECT 1 FROM `farm2_auth_dictype` t
  INNER JOIN `farm2_auth_dicentity` e ON t.`ENTITYID` = e.`ID`
  WHERE e.`KEYID` = 'PERF_EXEMPT_TYPE' AND t.`KEYID` = '2');

INSERT INTO `farm2_auth_dictype`
SELECT 'pfdt000000000000000000000000003', '20261105000000', '20261105000000', 'sysadmin', 'sysadmin',
       '1', '', '立案未结', '3', '3',
       (SELECT `ID` FROM `farm2_auth_dicentity` WHERE `KEYID` = 'PERF_EXEMPT_TYPE' LIMIT 1)
FROM DUAL
WHERE NOT EXISTS (
  SELECT 1 FROM `farm2_auth_dictype` t
  INNER JOIN `farm2_auth_dicentity` e ON t.`ENTITYID` = e.`ID`
  WHERE e.`KEYID` = 'PERF_EXEMPT_TYPE' AND t.`KEYID` = '3');

-- ============================================================
-- F3-1 里程碑 M1：人工票评分面 DDL 五列 + 菜单 029 + 点码 087~092 + ROLE-EMP 全员授权
-- 依据：P4-详设 §20.7 D-32/D-33/D-37/D-38、§20.8；全部幂等可重复执行
-- ============================================================

-- ---------- ① perf_etask 三机器列（基线 CREATE 已含，本段为已装库守卫升级） ----------
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_etask' AND COLUMN_NAME = 'REOPENFLAG');
SET @sql := IF(@col = 0, 'ALTER TABLE `perf_etask` ADD COLUMN `REOPENFLAG` varchar(1) NOT NULL DEFAULT ''0'' COMMENT ''F3重开特许标记：1补评/返工任务，提交成功清0'' AFTER `WARNED`', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_etask' AND COLUMN_NAME = 'CLOSESOURCE');
SET @sql := IF(@col = 0, 'ALTER TABLE `perf_etask` ADD COLUMN `CLOSESOURCE` varchar(1) NOT NULL DEFAULT ''1'' COMMENT ''F3关闭来源：1关窗定格、2管理员人工关闭'' AFTER `REOPENFLAG`', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_etask' AND COLUMN_NAME = 'FORCEFLAG');
SET @sql := IF(@col = 0, 'ALTER TABLE `perf_etask` ADD COLUMN `FORCEFLAG` varchar(1) NOT NULL DEFAULT ''0'' COMMENT ''F3护栏强制放行：1已强制放行，按任务一次性，提交成功清0'' AFTER `CLOSESOURCE`', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------- ② perf_dynitem 行状态/属主两列 ----------
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_dynitem' AND COLUMN_NAME = 'ROWSTATE');
SET @sql := IF(@col = 0, 'ALTER TABLE `perf_dynitem` ADD COLUMN `ROWSTATE` varchar(1) NOT NULL DEFAULT ''1'' COMMENT ''F3行状态：1草稿仅属主可见、2正式他单元只读'' AFTER `SORTCODE`', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_dynitem' AND COLUMN_NAME = 'RATERKEY');
SET @sql := IF(@col = 0, 'ALTER TABLE `perf_dynitem` ADD COLUMN `RATERKEY` varchar(32) NOT NULL DEFAULT ''NONE'' COMMENT ''F3行属主评价人loginname，改派随票换属主'' AFTER `ROWSTATE`', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------- ③ 菜单 029 我的评价（TREECODE 动态拼父行，同 028 范式） ----------
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000029', '20261107000000', '20261107000000', 'sysadmin', 'sysadmin',
       '1', '', '我的评价', 5, 'pf000000000000000000000000000001',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000001') p),
              'pf000000000000000000000000000029'),
       '1',
       'perfEtask.mine,perfEtask.submit',
       'FRAME', '/system/perfetask', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000029');

-- ---------- ④ 按钮点码 087/088/089 挂菜单 029（员工档+退票） ----------
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000087', '20261107000000', '20261107000000', 'sysadmin', 'sysadmin',
       '1', '', '我的评价查询', 1, 'pf000000000000000000000000000029',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000029') p),
              'pf000000000000000000000000000087'),
       '2', 'perfEtask.mine', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000087');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000088', '20261107000000', '20261107000000', 'sysadmin', 'sysadmin',
       '1', '', '评分提交与撤回', 2, 'pf000000000000000000000000000029',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000029') p),
              'pf000000000000000000000000000088'),
       '2', 'perfEtask.submit', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000088');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000089', '20261107000000', '20261107000000', 'sysadmin', 'sysadmin',
       '1', '', '管理员退票', 3, 'pf000000000000000000000000000029',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000029') p),
              'pf000000000000000000000000000089'),
       '2', 'perfEtask.return', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000089');

-- ---------- ⑤ 按钮点码 090/091/092/093 挂菜单 028（管理员档：纠错/强制放行/手动重算/任务查询） ----------
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000090', '20261107000000', '20261107000000', 'sysadmin', 'sysadmin',
       '1', '', '评价任务纠错', 10, 'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000090'),
       '2', 'perfEtask.correct', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000090');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000091', '20261107000000', '20261107000000', 'sysadmin', 'sysadmin',
       '1', '', '护栏强制放行', 11, 'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000091'),
       '2', 'perfEtask.forcePrereq', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000091');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000092', '20261107000000', '20261107000000', 'sysadmin', 'sysadmin',
       '1', '', '手动重算', 12, 'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000092'),
       '2', 'perfSheet.recalc', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000092');

-- D-41：093 管理员任务查询（093 全库空闲；不授 ROLE-EMP，087 全员持有不可复用，查全量=横向越权）
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000093', '20261108000000', '20261108000000', 'sysadmin', 'sysadmin',
       '1', '', '评价任务查询', 13, 'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000093'),
       '2', 'perfEtask.query', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000093');

-- ---------- ⑥ D-38：ROLE-EMP 默认角色行（farm2config.xml 虚拟合并的默认角色；versions 首次种角色） ----------
INSERT INTO `farm2_auth_role`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `KEYID`)
SELECT 'pfroleemp000000000000000000000001', '20261107000000', '20261107000000', 'sysadmin', 'sysadmin',
       '1', 'F3全员默认角色（farm2.config.permission.default.roles=ROLE-EMP）', '普通员工默认角色', 'ROLE-EMP'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP');

-- ---------- ⑦ ROLE-EMP 授权：029 菜单 + 087/088 员工点码（按 ACTIONSID+ROLEID 幂等） ----------
INSERT INTO `farm2_auth_roleaction` (`ID`, `ACTIONSID`, `ROLEID`)
SELECT 'pfra0000000000000000000000000029',
       'pf000000000000000000000000000029',
       (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP')
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_roleaction` ra
                  WHERE ra.ACTIONSID = 'pf000000000000000000000000000029'
                    AND ra.ROLEID = (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP'));

INSERT INTO `farm2_auth_roleaction` (`ID`, `ACTIONSID`, `ROLEID`)
SELECT 'pfra0000000000000000000000000087',
       'pf000000000000000000000000000087',
       (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP')
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_roleaction` ra
                  WHERE ra.ACTIONSID = 'pf000000000000000000000000000087'
                    AND ra.ROLEID = (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP'));

INSERT INTO `farm2_auth_roleaction` (`ID`, `ACTIONSID`, `ROLEID`)
SELECT 'pfra0000000000000000000000000088',
       'pf000000000000000000000000000088',
       (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP')
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_roleaction` ra
                  WHERE ra.ACTIONSID = 'pf000000000000000000000000000088'
                    AND ra.ROLEID = (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP'));

-- ---------- F3-3 D-53：094 绩效附件上传（挂菜单 029 我的评价，授 ROLE-EMP；员工绩效专属上传通道，
--              不开放全局 files.upload；权限种子三坑防护：NOT EXISTS 守卫/TREECODE 动态拼父行/ID 段 094 全库空闲） ----------
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000094', '20261110000000', '20261110000000', 'sysadmin', 'sysadmin',
       '1', 'F3-3 评分附件型指标上传（D-53 绩效专属通道）', '评分附件上传', 4, 'pf000000000000000000000000000029',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000029') p),
              'pf000000000000000000000000000094'),
       '2', 'perfEtask.upload', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000094');

INSERT INTO `farm2_auth_roleaction` (`ID`, `ACTIONSID`, `ROLEID`)
SELECT 'pfra0000000000000000000000000094',
       'pf000000000000000000000000000094',
       (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP')
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_roleaction` ra
                  WHERE ra.ACTIONSID = 'pf000000000000000000000000000094'
                    AND ra.ROLEID = (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP'));

-- ---------- ⑧ perf_audit.ACTION 注释扩注 F3 动作（重复执行无害） ----------
ALTER TABLE `perf_audit` MODIFY COLUMN `ACTION` varchar(64) NOT NULL
  COMMENT '动作（EDIT变更/DISABLE禁用/ENABLE恢复/DELETE删除/ALIGN_DEL对齐级联删/START周期启动/FAIL_ASSIGN台账指派/FAIL_SKIP台账人工跳过/FAIL_REVIVE台账恢复/TASK_SUBMIT人工票提交/TASK_WITHDRAW本人撤回/TASK_RETURN管理员退票/FORCE_PREREQ护栏强制放行/ETASK_ASSIGN指定改派评价人/RECALC_FAIL重算失败留痕等）';

-- ---------- ⑨ F3-4 管理员任务纠错：perf_audit.ACTION 注释第四次扩注（重复执行无害，零 DDL/零权限新种） ----------
ALTER TABLE `perf_audit` MODIFY COLUMN `ACTION` varchar(64) NOT NULL
  COMMENT '动作（EDIT变更/DISABLE禁用/ENABLE恢复/DELETE删除/ALIGN_DEL对齐级联删/START周期启动/FAIL_ASSIGN台账指派/FAIL_SKIP台账人工跳过/FAIL_REVIVE台账恢复/TASK_SUBMIT人工票提交/TASK_WITHDRAW本人撤回/TASK_RETURN管理员退票/FORCE_PREREQ护栏强制放行/ETASK_ASSIGN指定改派评价人/RECALC_FAIL重算失败留痕/TASK_REOPEN统一重开/TASK_REASSIGN任务改派/TASK_CLOSE人工关闭或考核表再关闭（objtype=ETASK为任务人工关闭、objtype=SHEET为考核表手动再关闭）等）';

-- ============================================================
-- F1b 目标确认 M1 地基（2026-11-14 拍板 D-66~D-74）：两列 + 菜单 095 + 点码 096~098 + ROLE-EMP 四授权
-- 编号 095~098 已全库（resources + docs/sql）grep 实证空闲；守卫 ALTER 仿本文件 RATERCOUNT 块幂等范式
-- ============================================================

-- ① perf_project 加 NEEDMGRCONFIRM（需要上级复核二级开关；默认 1 保双签老语义，空值归一在服务层）
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_project' AND COLUMN_NAME = 'NEEDMGRCONFIRM');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_project` ADD COLUMN `NEEDMGRCONFIRM` varchar(1) NOT NULL DEFAULT ''1'' COMMENT ''需要上级复核：1是0否（F1b：仅NEEDCONFIRM=1有意义，0=仅本人确认启动置MGRCONFIRM=1占位）'' AFTER `NEEDCONFIRM`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ② perf_cycle 加 CONFIRMDEADLINE（启动按工作日算，NULL=不限期；管理员可改期）
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_cycle' AND COLUMN_NAME = 'CONFIRMDEADLINE');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_cycle` ADD COLUMN `CONFIRMDEADLINE` varchar(8) NULL COMMENT ''目标确认截止日yyyyMMdd（F1b：启动按CONFIRMDAYS工作日算，NULL=不限期；管理员可改期）'' AFTER `CSTATE`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ③ 菜单 095 我的绩效（父 001 绩效管理，SORTCODE=6；与 029 我的评价平级，TREECODE 动态拼父行；F4 起显示名由"评价确认"改"我的绩效"）
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000095', '20261114000000', '20261114000000', 'sysadmin', 'sysadmin',
       '1', 'F1b 目标确认员工/上级混排菜单（D-68）；F4 承载过程沟通入口，显示名改"我的绩效"', '我的绩效', 6, 'pf000000000000000000000000000001',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000001') p),
              'pf000000000000000000000000000095'),
       '1',
       'perfSheet.confirmMine,perfSheet.selfConfirm,perfSheet.mgrConfirm',
       'FRAME', '/system/perfconfirm', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000095');

-- ④ 按钮点码 096/097/098 挂菜单 095（096 混排查询+员工知情卡，097 本人确认，098 上级复核）
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000096', '20261114000000', '20261114000000', 'sysadmin', 'sysadmin',
       '1', 'F1b 评价确认混排查询与员工知情卡（D-68）；F4 起菜单改名我的绩效', '我的绩效查询', 1, 'pf000000000000000000000000000095',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000095') p),
              'pf000000000000000000000000000096'),
       '2', 'perfSheet.confirmMine', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000096');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000097', '20261114000000', '20261114000000', 'sysadmin', 'sysadmin',
       '1', 'F1b 本人目标确认签字（D-66/D-69）', '本人目标确认', 2, 'pf000000000000000000000000000095',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000095') p),
              'pf000000000000000000000000000097'),
       '2', 'perfSheet.selfConfirm', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000097');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000098', '20261114000000', '20261114000000', 'sysadmin', 'sysadmin',
       '1', 'F1b 上级复核签字（D-69/D-70）', '上级复核确认', 3, 'pf000000000000000000000000000095',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000095') p),
              'pf000000000000000000000000000098'),
       '2', 'perfSheet.mgrConfirm', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000098');

-- ⑤ ROLE-EMP 授权：095 菜单 + 096/097/098 三点（按 ACTIONSID+ROLEID 幂等；管理写动作 083 不授 ROLE-EMP）
INSERT INTO `farm2_auth_roleaction` (`ID`, `ACTIONSID`, `ROLEID`)
SELECT 'pfra0000000000000000000000000095',
       'pf000000000000000000000000000095',
       (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP')
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_roleaction` ra
                  WHERE ra.ACTIONSID = 'pf000000000000000000000000000095'
                    AND ra.ROLEID = (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP'));

INSERT INTO `farm2_auth_roleaction` (`ID`, `ACTIONSID`, `ROLEID`)
SELECT 'pfra0000000000000000000000000096',
       'pf000000000000000000000000000096',
       (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP')
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_roleaction` ra
                  WHERE ra.ACTIONSID = 'pf000000000000000000000000000096'
                    AND ra.ROLEID = (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP'));

INSERT INTO `farm2_auth_roleaction` (`ID`, `ACTIONSID`, `ROLEID`)
SELECT 'pfra0000000000000000000000000097',
       'pf000000000000000000000000000097',
       (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP')
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_roleaction` ra
                  WHERE ra.ACTIONSID = 'pf000000000000000000000000000097'
                    AND ra.ROLEID = (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP'));

INSERT INTO `farm2_auth_roleaction` (`ID`, `ACTIONSID`, `ROLEID`)
SELECT 'pfra0000000000000000000000000098',
       'pf000000000000000000000000000098',
       (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP')
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_roleaction` ra
                  WHERE ra.ACTIONSID = 'pf000000000000000000000000000098'
                    AND ra.ROLEID = (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP'));

-- ---------- 13) perf_recalc_retry 重算失败自动重试队列（F5，P4-详设 §九/§20.4；D-82） ----------
-- 运维操作态非合规账（失败历史走 perf_audit RECALC_FAIL 永久轨）；活跃行 ACTIVEGUARD=SHEETID，
-- 待人工置 NULL（MySQL uk 多 NULL 不互斥，同表可再插新活跃行）；成功/强停/删除物理删行。
CREATE TABLE IF NOT EXISTS `perf_recalc_retry` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '骨架状态（恒1）',
  `SHEETID` varchar(32) NOT NULL COMMENT '考核表ID',
  `CYCLEID` varchar(32) NOT NULL COMMENT '周期ID（冗余，供强停/删除按周期收口）',
  `RETRYCOUNT` int(11) NOT NULL DEFAULT 0 COMMENT '已自动重试次数（0~5，耗尽转待人工）',
  `RSTATUS` varchar(1) NOT NULL DEFAULT '1' COMMENT '重试态：1待重试 2待人工（5次耗尽）',
  `LASTERROR` varchar(512) DEFAULT NULL COMMENT '上次失败摘要（截断512）',
  `NEXTRETRYTIME` varchar(14) NOT NULL COMMENT '下次允许重试时刻 yyyyMMddHHmmss',
  `ACTIVEGUARD` varchar(32) DEFAULT NULL COMMENT '活跃标记=SHEETID；待人工置NULL（uk多NULL不互斥范式）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_recalc_retry_active` (`SHEETID`,`ACTIVEGUARD`),
  KEY `idx_prr_due` (`RSTATUS`,`NEXTRETRYTIME`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COMMENT='重算失败自动重试队列（F5扫描器）';

-- ============================================================
-- F4 过程数据 M4：权限点 099~108（check-in 员工自助 4 点 + 评分窗只读 2 点 + 管理员 4 点）
-- 依据《F4过程数据施工方案.md》§4.4；编号 099~108 全库 grep 实证空闲（前序最大 098）。
-- 纪律同 F1b：NOT EXISTS 守卫、TREECODE 动态拼父行、SORTCODE 预钉死防撞号；字典由 Runner 供给不在此种。
-- ============================================================

-- ⓪ 菜单 095 显示名"评价确认"→"我的绩效"（页面同时承载目标确认与过程沟通；已装库幂等改名，新库 INSERT 即新名）
UPDATE `farm2_auth_actions` SET `NAME` = '我的绩效'
WHERE ID = 'pf000000000000000000000000000095' AND `NAME` = '评价确认';

-- F4 补列：perf_checkin.CHECKDATE 沟通业务日期（默认登记当天，可手选限周期区间；CTIME 保留为系统登记时刻）
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_checkin' AND COLUMN_NAME = 'CHECKDATE');
SET @sql := IF(@col = 0, 'ALTER TABLE `perf_checkin` ADD COLUMN `CHECKDATE` varchar(8) DEFAULT NULL COMMENT ''沟通业务日期yyyyMMdd（F4；默认登记当天，限周期区间）'' AFTER `TARGETID`', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
-- 096 按钮节点同步改名（授权树可见；幂等）
UPDATE `farm2_auth_actions` SET `NAME` = '我的绩效查询'
WHERE ID = 'pf000000000000000000000000000096' AND `NAME` = '评价确认查询';

-- ---------- ① 挂菜单 095 我的绩效：099~102 员工 check-in 自助（授 ROLE-EMP） ----------
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000099', '20261115000000', '20261115000000', 'sysadmin', 'sysadmin',
       '1', 'F4 员工本人考核表过程沟通时间线（属主硬条）', '我的过程沟通查询', 4, 'pf000000000000000000000000000095',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000095') p),
              'pf000000000000000000000000000099'),
       '2', 'perfCheckin.mine', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000099');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000100', '20261115000000', '20261115000000', 'sysadmin', 'sysadmin',
       '1', 'F4 check-in 登记（仅本人考核表，双白名单写门禁）', '过程沟通登记', 5, 'pf000000000000000000000000000095',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000095') p),
              'pf000000000000000000000000000100'),
       '2', 'perfCheckin.add', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000100');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000101', '20261115000000', '20261115000000', 'sysadmin', 'sysadmin',
       '1', 'F4 check-in 修改（创建人硬条）', '过程沟通修改', 6, 'pf000000000000000000000000000095',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000095') p),
              'pf000000000000000000000000000101'),
       '2', 'perfCheckin.edit', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000101');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000102', '20261115000000', '20261115000000', 'sysadmin', 'sysadmin',
       '1', 'F4 check-in 物理删除（创建人硬条，不进审计）', '过程沟通删除', 7, 'pf000000000000000000000000000095',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000095') p),
              'pf000000000000000000000000000102'),
       '2', 'perfCheckin.del', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000102');

-- ---------- ② 挂菜单 029 我的评价：103/104 评分窗两时间线只读（授 ROLE-EMP；匿名任务服务层硬拒） ----------
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000103', '20261115000000', '20261115000000', 'sysadmin', 'sysadmin',
       '1', 'F4 评分窗查看被评人过程沟通（评价人+实名双硬条）', '评分窗过程沟通查看', 5, 'pf000000000000000000000000000029',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000029') p),
              'pf000000000000000000000000000103'),
       '2', 'perfCheckin.view', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000103');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000104', '20261115000000', '20261115000000', 'sysadmin', 'sysadmin',
       '1', 'F4 评分窗查看被评人关键事件（评价人+实名双硬条）', '评分窗关键事件查看', 6, 'pf000000000000000000000000000029',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000029') p),
              'pf000000000000000000000000000104'),
       '2', 'perfKeyevent.view', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000104');

-- ---------- ③ 挂菜单 028 考核周期：105~108 管理员档（不授 ROLE-EMP，非超管须显式勾选；通配 perfCycle*/perfSheet* 不收口） ----------
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000105', '20261115000000', '20261115000000', 'sysadmin', 'sysadmin',
       '1', 'F4 人员抽屉过程沟通查询（无属主条，点码层拦横向越权）', '过程沟通管理查询', 14, 'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000105'),
       '2', 'perfCheckin.query', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000105');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000106', '20261115000000', '20261115000000', 'sysadmin', 'sysadmin',
       '1', 'F4 人员抽屉关键事件查询（无属主条）', '关键事件查询', 15, 'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000106'),
       '2', 'perfKeyevent.query', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000106');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000107', '20261115000000', '20261115000000', 'sysadmin', 'sysadmin',
       '1', 'F4 关键事件登记（只追加，KEYEVENT_ADD 审计；v1 不校上级链）', '关键事件登记', 16, 'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000107'),
       '2', 'perfKeyevent.add', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000107');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000108', '20261115000000', '20261115000000', 'sysadmin', 'sysadmin',
       '1', 'F4 关键事件物理删除（KEYEVENT_DELETE 审计，持点码者均可）', '关键事件删除', 17, 'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000108'),
       '2', 'perfKeyevent.del', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000108');

-- 109 关键事件修改（F4 追加：只追加纪律放开为可修改，但 KEYEVENT_EDIT 双快照审计；管理员档不授 ROLE-EMP）
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000109', '20261116000000', '20261116000000', 'sysadmin', 'sysadmin',
       '1', 'F4 关键事件修改（KEYEVENT_EDIT 双快照审计，校验/门禁同登记）', '关键事件修改', 18, 'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000109'),
       '2', 'perfKeyevent.edit', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000109');

-- ---------- ④ ROLE-EMP 授权 099~104 六节点（105~108 管理员档不授；按 ACTIONSID+ROLEID 幂等） ----------
INSERT INTO `farm2_auth_roleaction` (`ID`, `ACTIONSID`, `ROLEID`)
SELECT 'pfra0000000000000000000000000099',
       'pf000000000000000000000000000099',
       (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP')
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_roleaction` ra
                  WHERE ra.ACTIONSID = 'pf000000000000000000000000000099'
                    AND ra.ROLEID = (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP'));

INSERT INTO `farm2_auth_roleaction` (`ID`, `ACTIONSID`, `ROLEID`)
SELECT 'pfra0000000000000000000000000100',
       'pf000000000000000000000000000100',
       (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP')
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_roleaction` ra
                  WHERE ra.ACTIONSID = 'pf000000000000000000000000000100'
                    AND ra.ROLEID = (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP'));

INSERT INTO `farm2_auth_roleaction` (`ID`, `ACTIONSID`, `ROLEID`)
SELECT 'pfra0000000000000000000000000101',
       'pf000000000000000000000000000101',
       (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP')
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_roleaction` ra
                  WHERE ra.ACTIONSID = 'pf000000000000000000000000000101'
                    AND ra.ROLEID = (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP'));

INSERT INTO `farm2_auth_roleaction` (`ID`, `ACTIONSID`, `ROLEID`)
SELECT 'pfra0000000000000000000000000102',
       'pf000000000000000000000000000102',
       (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP')
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_roleaction` ra
                  WHERE ra.ACTIONSID = 'pf000000000000000000000000000102'
                    AND ra.ROLEID = (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP'));

INSERT INTO `farm2_auth_roleaction` (`ID`, `ACTIONSID`, `ROLEID`)
SELECT 'pfra0000000000000000000000000103',
       'pf000000000000000000000000000103',
       (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP')
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_roleaction` ra
                  WHERE ra.ACTIONSID = 'pf000000000000000000000000000103'
                    AND ra.ROLEID = (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP'));

INSERT INTO `farm2_auth_roleaction` (`ID`, `ACTIONSID`, `ROLEID`)
SELECT 'pfra0000000000000000000000000104',
       'pf000000000000000000000000000104',
       (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP')
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_roleaction` ra
                  WHERE ra.ACTIONSID = 'pf000000000000000000000000000104'
                    AND ra.ROLEID = (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP'));

-- ---------- ⑤ perf_audit.ACTION 注释第六次扩注（F4 关键事件三动作；重复执行无害，零 DDL 结构变更） ----------
ALTER TABLE `perf_audit` MODIFY COLUMN `ACTION` varchar(64) NOT NULL
  COMMENT '动作（EDIT变更/DISABLE禁用/ENABLE恢复/DELETE删除/ALIGN_DEL对齐级联删/START周期启动/FAIL_ASSIGN台账指派/FAIL_SKIP台账人工跳过/FAIL_REVIVE台账恢复/TASK_SUBMIT人工票提交/TASK_WITHDRAW本人撤回/TASK_RETURN管理员退票/FORCE_PREREQ护栏强制放行/ETASK_ASSIGN指定改派评价人/RECALC_FAIL重算失败留痕/TASK_REOPEN统一重开/TASK_REASSIGN任务改派/TASK_CLOSE人工关闭或考核表再关闭（objtype=ETASK为任务人工关闭、objtype=SHEET为考核表手动再关闭）/KEYEVENT_ADD关键事件登记/KEYEVENT_EDIT关键事件修改/KEYEVENT_DELETE关键事件删除等）';

-- ============================================================
-- F6 数据注册与数据池（2026-11-16，依据 docs/第二期_绩效/批次记录/F6数据注册施工方案.md v2 §4.1/§4.8/§4.10）
-- ① perf_data_register 守卫加四列（MINVAL/MAXVAL/SCALE/OPTIONSJSON，与 perf_ivalue 同型快照）；
-- ② 菜单 027 数据注册（A3 拍板插队 SORTCODE=3）+ 026/028/029/095 顺延 4/5/6/7 幂等 UPDATE；
-- ③ 点码 110~115 挂 027（注册治理六码）、116 挂 028（考核表重新采集）；管理员工具，不授 ROLE-EMP；
-- ④ perf_audit.OBJTYPE 注释全文件首例扩注（+REGDATA）、ACTION 注释第七次扩注（F6 五动作）。
-- 块均幂等可重复执行；跑完需清 USER_MENUS_FRAME 缓存或重新登录（否则 hasPerm 暂态失效）。
-- ============================================================

-- ---------- F6-① 注册表四列守卫 ALTER（新装随本语句即含；已装库逐列判存，幂等） ----------
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_data_register' AND COLUMN_NAME = 'MINVAL');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_data_register` ADD COLUMN `MINVAL` decimal(18,6) DEFAULT NULL COMMENT ''区间下限快照（同 perf_ivalue 型；推送越界校验依据，NULL=不限）'' AFTER `VALUETYPE`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_data_register' AND COLUMN_NAME = 'MAXVAL');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_data_register` ADD COLUMN `MAXVAL` decimal(18,6) DEFAULT NULL COMMENT ''区间上限快照（NULL=不限）；count_ratio{rate} 数字达标判据=行值≥MAXVAL×rate，空则该聚合保存拒绝'' AFTER `MINVAL`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_data_register' AND COLUMN_NAME = 'SCALE');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_data_register` ADD COLUMN `SCALE` int(11) DEFAULT NULL COMMENT ''小数位快照（0~6）；NUMVAL 入池按此 setScale(HALF_UP)，超精度拒，NULL=按默认2位'' AFTER `MAXVAL`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_data_register' AND COLUMN_NAME = 'OPTIONSJSON');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_data_register` ADD COLUMN `OPTIONSJSON` text COMMENT ''选项快照[{label,value,score}]；选项推送校验 opt 存在性，count_ratio 达标判据=映射档分≥满分×rate（满分=options 内最大 score）'' AFTER `SCALE`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------- F6-2 注册 key：守卫加 REGKEY 列 + 存量回填 + 唯一索引（幂等，新装随 CREATE 即含） ----------
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_data_register' AND COLUMN_NAME = 'REGKEY');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_data_register` ADD COLUMN `REGKEY` varchar(160) DEFAULT NULL COMMENT ''对外统一注册key（主体前缀-INDKEY-VALUEKEY，如P-i011-value），HTTP/Excel单字段定位'' AFTER `REGNAME`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 存量行按坐标回填（主体 1→P/2→O/3→C），只填空值，重复执行不覆盖
UPDATE `perf_data_register`
SET `REGKEY` = CONCAT(
  CASE `SUBJECTTYPE` WHEN '1' THEN 'P' WHEN '2' THEN 'O' WHEN '3' THEN 'C' ELSE 'P' END,
  '-', `INDKEY`, '-', `VALUEKEY`)
WHERE `REGKEY` IS NULL OR `REGKEY` = '';

-- 唯一索引守卫（REGKEY 已全部回填非空，可安全建唯一键）
SET @idx := (SELECT COUNT(*) FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_data_register' AND INDEX_NAME = 'uk_perf_pdr_regkey');
SET @sql := IF(@idx = 0,
  'ALTER TABLE `perf_data_register` ADD UNIQUE KEY `uk_perf_pdr_regkey` (`REGKEY`)',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------- F6-② A3 菜单位次插队：027 占 3，026/028/029/095 顺延 4/5/6/7（带旧值谓词，重复执行 0 行受影响） ----------
UPDATE `farm2_auth_actions` SET SORTCODE = 4
  WHERE ID = 'pf000000000000000000000000000026' AND SORTCODE = 3;
UPDATE `farm2_auth_actions` SET SORTCODE = 5
  WHERE ID = 'pf000000000000000000000000000028' AND SORTCODE = 4;
UPDATE `farm2_auth_actions` SET SORTCODE = 6
  WHERE ID = 'pf000000000000000000000000000029' AND SORTCODE = 5;
UPDATE `farm2_auth_actions` SET SORTCODE = 7
  WHERE ID = 'pf000000000000000000000000000095' AND SORTCODE = 6;

-- ---------- F6-③ 菜单 027 数据注册（TREECODE 动态拼父行；授权串=注册五码通配+批次查询） ----------
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000027', '20261116000000', '20261116000000', 'sysadmin', 'sysadmin',
       '1', 'F6 数据注册治理菜单（白名单/三主体/事件绑定）；A3 插队 SORTCODE=3，026/028/029/095 顺延', '数据注册', 3,
       'pf000000000000000000000000000001',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000001') p),
              'pf000000000000000000000000000027'),
       '1', 'perfDataRegister*,perfDataBatch.query', 'FRAME', '/system/perfdataregister', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000027');

-- ---------- F6-④ 点码 110~115 挂菜单 027（注册治理六码；管理员工具不授 ROLE-EMP，半权限管理员显式勾选） ----------
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000110', '20261116000000', '20261116000000', 'sysadmin', 'sysadmin',
       '1', 'F6 数据注册列表/详情查询', '数据注册查询', 1, 'pf000000000000000000000000000027',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000027') p),
              'pf000000000000000000000000000110'),
       '2', 'perfDataRegister.query', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000110');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000111', '20261116000000', '20261116000000', 'sysadmin', 'sysadmin',
       '1', 'F6 数据注册新建（含 Excel 导入端点复用此码）', '数据注册新建', 2, 'pf000000000000000000000000000027',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000027') p),
              'pf000000000000000000000000000111'),
       '2', 'perfDataRegister.add', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000111');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000112', '20261116000000', '20261116000000', 'sysadmin', 'sysadmin',
       '1', 'F6 数据注册修改（四写路径之一，写后精准撕缓存）', '数据注册修改', 3, 'pf000000000000000000000000000027',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000027') p),
              'pf000000000000000000000000000112'),
       '2', 'perfDataRegister.edit', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000112');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000113', '20261116000000', '20261116000000', 'sysadmin', 'sysadmin',
       '1', 'F6 数据注册删除（其池行随保留期清理一并物理删）', '数据注册删除', 4, 'pf000000000000000000000000000027',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000027') p),
              'pf000000000000000000000000000113'),
       '2', 'perfDataRegister.del', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000113');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000114', '20261116000000', '20261116000000', 'sysadmin', 'sysadmin',
       '1', 'F6 池数据作废（1→9 软删留痕，REGDATA_VALUE_CANCEL 审计）', '池数据作废', 5, 'pf000000000000000000000000000027',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000027') p),
              'pf000000000000000000000000000114'),
       '2', 'perfDataRegister.delValue', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000114');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000115', '20261116000000', '20261116000000', 'sysadmin', 'sysadmin',
       '1', 'F6 推送批次日志查询（三入口批次台账）', '推送批次查询', 6, 'pf000000000000000000000000000027',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000027') p),
              'pf000000000000000000000000000115'),
       '2', 'perfDataBatch.query', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000115');

-- ---------- F6-⑤ 点码 116 挂菜单 028 考核周期（与 092 手动重算同档管理动作；现 028 下最大位次 18，取 19） ----------
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000116', '20261116000000', '20261116000000', 'sysadmin', 'sysadmin',
       '1', 'F6 考核表重新采集（破冻结→重取池值→重算，SCORE_REFETCH 审计；F6-5 端点交付）', '考核表重新采集', 19,
       'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000116'),
       '2', 'perfSheet.refetch', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000116');

-- ---------- F6-⑥ perf_audit 注释双扩注（OBJTYPE 全文件首例 MODIFY，照 ACTION 同语法；重复执行无害） ----------
ALTER TABLE `perf_audit` MODIFY COLUMN `OBJTYPE` varchar(16) NOT NULL
  COMMENT '对象类型：TARGET目标/SCORE评分/SHEET考核表/GRADE等次/CYCLE周期/REGDATA数据注册（F6）';

-- ACTION 第七次扩注（F6 五动作：注册行三动作+池行作废+考核表重采）
ALTER TABLE `perf_audit` MODIFY COLUMN `ACTION` varchar(64) NOT NULL
  COMMENT '动作（EDIT变更/DISABLE禁用/ENABLE恢复/DELETE删除/ALIGN_DEL对齐级联删/START周期启动/FAIL_ASSIGN台账指派/FAIL_SKIP台账人工跳过/FAIL_REVIVE台账恢复/TASK_SUBMIT人工票提交/TASK_WITHDRAW本人撤回/TASK_RETURN管理员退票/FORCE_PREREQ护栏强制放行/ETASK_ASSIGN指定改派评价人/RECALC_FAIL重算失败留痕/TASK_REOPEN统一重开/TASK_REASSIGN任务改派/TASK_CLOSE人工关闭或考核表再关闭（objtype=ETASK为任务人工关闭、objtype=SHEET为考核表手动再关闭）/KEYEVENT_ADD关键事件登记/KEYEVENT_EDIT关键事件修改/KEYEVENT_DELETE关键事件删除/REGDATA_CREATE注册行新建/REGDATA_EDIT注册行修改/REGDATA_DELETE注册行删除/REGDATA_VALUE_CANCEL池数据作废/SCORE_REFETCH考核表重新采集等）';

-- ============================================================
-- F7-S1 共评组（GROUPTYPE=4）定义层：共填当前值新表 + 组类型注释四分类
-- ============================================================
-- 依据：docs/第二期_绩效/批次记录/F7普通评价组施工方案.md §4.1/§七（命名拍板：2 环评组 / 4 共评组）
-- 范围：S1 仅交付定义层（表结构 + 设计器配置/发布校验）；共填读写端点、点码 117~120、
--       SHARED_* 审计动作、ROLE-EMP 授权随 S3 运行时共填切片追加，本刀不写。

-- ---------- F7-S1① 共评组当前值表（业务键 SHEETID/GROUPID/INDKEY/DYNID，不含 UNITID/RATERKEY：全组共填一张当前表） ----------
CREATE TABLE IF NOT EXISTS `perf_shared_score` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `CUSERNAME` varchar(64) NOT NULL,
  `EUSERNAME` varchar(64) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '骨架状态（恒1）',
  `NOTE` varchar(512) DEFAULT NULL,
  `CYCLEID` varchar(32) NOT NULL,
  `SHEETID` varchar(32) NOT NULL,
  `GROUPID` varchar(32) NOT NULL COMMENT '所属共评组（perf_group GROUPTYPE=4）',
  `INDKEY` varchar(64) NOT NULL,
  `DYNID` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '动态行ID，静态指标恒NONE',
  `VALUESJSON` text COMMENT '按VALUEKEY存多通道合并后的当前值，唯一事实源',
  `MODJSON` text COMMENT '值槽级最后修改痕迹：{valuekey:{unitId,loginname,name,time}}',
  `FROZEN` varchar(1) NOT NULL DEFAULT '0' COMMENT '定格标记：1末窗/强停/手动关闭冻结，0在填',
  `FREEZETIME` varchar(14) DEFAULT NULL COMMENT '冻结时间（14位时间串）',
  `SRCTYPE` varchar(1) NOT NULL DEFAULT '1' COMMENT '来源：1人工（默认）；2系统提取（S4预留）',
  `SRCIDS` varchar(1024) DEFAULT NULL COMMENT '系统来源数据池行ID（S4预留）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_shared_biz` (`SHEETID`,`GROUPID`,`INDKEY`,`DYNID`),
  KEY `idx_perf_shared_cycle_group` (`CYCLEID`,`GROUPID`),
  KEY `idx_perf_shared_sheet_group` (`SHEETID`,`GROUPID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- ---------- F7-S1② perf_group.GROUPTYPE 注释四分类（已建库走 MODIFY 升级注释；新装库走建表注释，重复执行无害） ----------
ALTER TABLE `perf_group` MODIFY COLUMN `GROUPTYPE` varchar(1) NOT NULL
  COMMENT '组类型：1聚合组、2环评组、3引用组、4共评组（F7，全组共填一张当前表；2/4为叶组不挂子组）；根组恒1';

-- ============================================================
-- F7-S3 共评组运行时共填（2026-11-19，依据 F7 施工方案 §4.4/§4.6/§5.6/§七）
-- ① 点码 117~120：117 共填视图/118 共填保存/120 共填提交挂菜单 029「我的评价」并授 ROLE-EMP；
--    119 管理员只读视图挂菜单 028，不授员工；② perf_audit.ACTION 注释第八次扩注（5 个 SHARED_* 动作）。
-- 块均幂等可重复执行；跑完需清 USER_MENUS_FRAME 缓存或重新登录（否则 hasPerm 暂态失效）。
-- ============================================================

-- ---------- F7-S3①-1 点码 117 共填视图（挂 029，员工可授） ----------
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000117', '20261119000000', '20261119000000', 'sysadmin', 'sysadmin',
       '1', 'F7 共评组共填视图（GET /api/perfshared/{etaskId}/view，2/4 态只读可达）', '共评填写查看', 7,
       'pf000000000000000000000000000029',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000029') p),
              'pf000000000000000000000000000117'),
       '2', 'perfShared.mine', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000117');

-- ---------- F7-S3①-2 点码 118 共填保存（挂 029，员工可授） ----------
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000118', '20261119000000', '20261119000000', 'sysadmin', 'sysadmin',
       '1', 'F7 共评组共填保存（POST /api/perfshared/{etaskId}/save，覆盖保存不改任务态）', '共评填写保存', 8,
       'pf000000000000000000000000000029',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000029') p),
              'pf000000000000000000000000000118'),
       '2', 'perfShared.save', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000118');

-- ---------- F7-S3①-3 点码 119 管理员只读视图（挂 028，不授 ROLE-EMP） ----------
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000119', '20261119000000', '20261119000000', 'sysadmin', 'sysadmin',
       '1', 'F7 共评组管理员只读视图（GET /api/perfshared/{etaskId}/admin-view）', '共评管理员查看', 20,
       'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000119'),
       '2', 'perfShared.adminView', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000119');

-- ---------- F7-S3①-4 点码 120 共填提交（挂 029，员工可授） ----------
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000120', '20261119000000', '20261119000000', 'sysadmin', 'sysadmin',
       '1', 'F7 共评组共填提交（POST /api/perfshared/{etaskId}/submit，保存+合并态校验+个人自锁）', '共评填写提交', 9,
       'pf000000000000000000000000000029',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000029') p),
              'pf000000000000000000000000000120'),
       '2', 'perfShared.submit', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000120');

-- ---------- F7-S3② ROLE-EMP 授权 117/118/120（119 管理员档不授；按 ACTIONSID+ROLEID 幂等，三码各一条） ----------
INSERT INTO `farm2_auth_roleaction` (`ID`, `ACTIONSID`, `ROLEID`)
SELECT 'pfra0000000000000000000000000117',
       'pf000000000000000000000000000117',
       (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP')
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_roleaction` ra
                  WHERE ra.ACTIONSID = 'pf000000000000000000000000000117'
                    AND ra.ROLEID = (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP'));

INSERT INTO `farm2_auth_roleaction` (`ID`, `ACTIONSID`, `ROLEID`)
SELECT 'pfra0000000000000000000000000118',
       'pf000000000000000000000000000118',
       (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP')
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_roleaction` ra
                  WHERE ra.ACTIONSID = 'pf000000000000000000000000000118'
                    AND ra.ROLEID = (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP'));

INSERT INTO `farm2_auth_roleaction` (`ID`, `ACTIONSID`, `ROLEID`)
SELECT 'pfra0000000000000000000000000120',
       'pf000000000000000000000000000120',
       (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP')
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_roleaction` ra
                  WHERE ra.ACTIONSID = 'pf000000000000000000000000000120'
                    AND ra.ROLEID = (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP'));

-- ---------- F7-S3③ perf_audit.ACTION 注释第八次扩注（共填五动作；重复执行无害，零 DDL 结构变更） ----------
ALTER TABLE `perf_audit` MODIFY COLUMN `ACTION` varchar(64) NOT NULL
  COMMENT '动作（EDIT变更/DISABLE禁用/ENABLE恢复/DELETE删除/ALIGN_DEL对齐级联删/START周期启动/FAIL_ASSIGN台账指派/FAIL_SKIP台账人工跳过/FAIL_REVIVE台账恢复/TASK_SUBMIT人工票提交/TASK_WITHDRAW本人撤回/TASK_RETURN管理员退票/FORCE_PREREQ护栏强制放行/ETASK_ASSIGN指定改派评价人/RECALC_FAIL重算失败留痕/TASK_REOPEN统一重开/TASK_REASSIGN任务改派/TASK_CLOSE人工关闭或考核表再关闭（objtype=ETASK为任务人工关闭、objtype=SHEET为考核表手动再关闭）/KEYEVENT_ADD关键事件登记/KEYEVENT_EDIT关键事件修改/KEYEVENT_DELETE关键事件删除/SHARED_SCORE_EDIT共填值逐槽修改/SHARED_ROW_ADD共填动态行新增/SHARED_ROW_DEL共填动态行删除/SHARED_FREEZE共填末窗冻结/SHARED_REOPEN共评任务重开等）';

-- ---------- F7-S3 刀7c 真机并发双关死锁修复：perf_etask 补（周期,单元）复合索引 ----------
-- 背景：closeUnsubmittedByCycleUnit 按 CYCLEID+UNITID 批量更新（关窗未交任务 1→4），原表无 UNITID
-- 前导索引，优化器退化为全表扫描逐行加 X 锁；并发关不同单元窗口时两事务锁集合在 PERF_ETASK 与
-- PERF_CYCLE_WINDOW 间交叉成环，真机触发 1213 死锁。补索引后精确定位本单元行，锁环物理断开，
-- 同周期按单元的查询一并受益。幂等：information_schema 判存，可重复执行。
SET @idx := (SELECT COUNT(*) FROM information_schema.STATISTICS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_etask'
               AND INDEX_NAME = 'idx_perf_etask_cycle_unit');
SET @sql := IF(@idx = 0,
  'CREATE INDEX `idx_perf_etask_cycle_unit` ON `perf_etask` (`CYCLEID`, `UNITID`)',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------- 2026-11-20 绩效与工作流集成彻底移出第二期：删除两处无业务消费的占位列 ----------
-- 新装库的 CREATE TABLE 已不含这两列；已建库按 information_schema 判存幂等删列。
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_project' AND COLUMN_NAME = 'FLOWKEY');
SET @sql := IF(@col > 0, 'ALTER TABLE `perf_project` DROP COLUMN `FLOWKEY`', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_sheet' AND COLUMN_NAME = 'FLOWINSTID');
SET @sql := IF(@col > 0, 'ALTER TABLE `perf_sheet` DROP COLUMN `FLOWINSTID`', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------- 2026-11-21 机构考核彻底移出第二期：删除项目/考核表对象类型占位列 ----------
-- 个人考核表唯一键同步从（周期,表类型,员工）收敛为（周期,员工）。
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_project' AND COLUMN_NAME = 'OBJTYPE');
SET @sql := IF(@col > 0, 'ALTER TABLE `perf_project` DROP COLUMN `OBJTYPE`', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_sheet' AND COLUMN_NAME = 'SHEETTYPE');
SET @sql := IF(@col > 0,
  'ALTER TABLE `perf_sheet` DROP INDEX `uk_perf_sheet_obj`, DROP COLUMN `SHEETTYPE`, ADD UNIQUE KEY `uk_perf_sheet_obj` (`CYCLEID`,`OBJKEY`)',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ============================================================
-- P5-R1a 外部事实与历史时序地基（2026-11-21；开发库由用户择时执行，AI 不代跑）
-- 只加本切片直接消费的三列；CALIBTIME/RESULTREV/结果版本表等随 R1b 落地。
-- ============================================================
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_cycle' AND COLUMN_NAME = 'PUBLISHTIME');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_cycle` ADD COLUMN `PUBLISHTIME` varchar(14) DEFAULT NULL COMMENT ''正式发布时刻yyyyMMddHHmmss（P5；历史引用时序键）'' AFTER `PUBLISHEND`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_cycle' AND COLUMN_NAME = 'RESULTEXTJSON');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_cycle` ADD COLUMN `RESULTEXTJSON` mediumtext COMMENT ''评价收口冻结的外部引用实例、实例分与逐人历史参数事实（P5-R1a）'' AFTER `PUBLISHTIME`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_sheet' AND COLUMN_NAME = 'RESULTJSON');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_sheet` ADD COLUMN `RESULTJSON` mediumtext COMMENT ''冻结resigned/应出分判定与当前定档解释（P5；历史参与判定读取resigned）'' AFTER `RANKNO`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ============================================================
-- P5-R1b 评价收口与结果版本地基：全场结果版本 + 三表 + 0 名额证据
-- ============================================================
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_cycle' AND COLUMN_NAME = 'RESULTREV');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_cycle` ADD COLUMN `RESULTREV` int(11) NOT NULL DEFAULT 0 COMMENT ''全场结果版本，评价收口置1，校准和申诉办结递增（P5-R1b）'' AFTER `RESULTEXTJSON`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

CREATE TABLE IF NOT EXISTS `perf_rversion` (
  `ID` varchar(32) NOT NULL, `CTIME` varchar(14) NOT NULL, `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL, `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL DEFAULT '1', `NOTE` varchar(512) DEFAULT NULL,
  `CYCLEID` varchar(32) NOT NULL, `SHEETID` varchar(32) NOT NULL,
  `SOURCE` varchar(1) NOT NULL COMMENT '0评价收口/1校准/2申诉办结',
  `APPEALID` varchar(32) NOT NULL DEFAULT 'NONE', `VERSIONNO` int(11) NOT NULL,
  `RESULTREV` int(11) NOT NULL, `REASON` varchar(512) DEFAULT NULL,
  `CONFHASH` varchar(64) NOT NULL, `EXTHASH` varchar(64) NOT NULL,
  `SNAPJSON` text COMMENT '四份逻辑快照的定位/字节数/块数/SHA-256', `WARNJSON` text,
  PRIMARY KEY (`ID`), UNIQUE KEY `uk_perf_rversion_no` (`SHEETID`,`VERSIONNO`),
  KEY `idx_perf_rversion_cycle` (`CYCLEID`,`CTIME`), KEY `idx_perf_rversion_appeal` (`APPEALID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

CREATE TABLE IF NOT EXISTS `perf_rversion_item` (
  `ID` varchar(32) NOT NULL, `CTIME` varchar(14) NOT NULL, `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL, `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL DEFAULT '1', `NOTE` varchar(512) DEFAULT NULL,
  `VERSIONID` varchar(32) NOT NULL, `CYCLEID` varchar(32) NOT NULL, `SHEETID` varchar(32) NOT NULL,
  `OBJNAME` varchar(64) NOT NULL, `IMPACTTYPE` varchar(1) NOT NULL COMMENT '1主对象/2联动影响',
  `BEFORESCORE` decimal(18,4) DEFAULT NULL, `AFTERSCORE` decimal(18,4) DEFAULT NULL,
  `BEFOREGRADE` varchar(16) DEFAULT NULL, `AFTERGRADE` varchar(16) DEFAULT NULL,
  `BEFOREORIGRADE` varchar(16) DEFAULT NULL, `AFTERORIGRADE` varchar(16) DEFAULT NULL,
  `BEFORERANK` int(11) DEFAULT NULL, `AFTERRANK` int(11) DEFAULT NULL,
  `BEFOREPENDING` varchar(64) DEFAULT NULL, `AFTERPENDING` varchar(64) DEFAULT NULL,
  `BEFOREEVIDENCE` text, `AFTEREVIDENCE` text,
  PRIMARY KEY (`ID`), UNIQUE KEY `uk_perf_rversion_item` (`VERSIONID`,`SHEETID`),
  KEY `idx_perf_rversion_item_sheet` (`SHEETID`,`CTIME`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

CREATE TABLE IF NOT EXISTS `perf_rsnapshot_chunk` (
  `ID` varchar(32) NOT NULL, `CTIME` varchar(14) NOT NULL, `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL, `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL DEFAULT '1', `NOTE` varchar(512) DEFAULT NULL,
  `SNAPID` varchar(32) NOT NULL, `OWNERKIND` varchar(16) NOT NULL COMMENT 'VERSION/APPEAL/LOG',
  `OWNERID` varchar(32) NOT NULL, `CHUNKNO` int(11) NOT NULL,
  `CONTENT` mediumtext NOT NULL COMMENT 'UTF-8安全切分，单块不超过1MB',
  PRIMARY KEY (`ID`), UNIQUE KEY `uk_perf_rsnapshot_chunk` (`SNAPID`,`CHUNKNO`),
  KEY `idx_perf_rsnapshot_owner` (`OWNERKIND`,`OWNERID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- P5-R1b 点码 121/122：挂既有 028 周期管理，管理员使用，不授 ROLE-EMP。
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000121', '20261121000000', '20261121000000', 'sysadmin', 'sysadmin',
       '1', 'P5-R1b 评价收口护栏查询', '评价收口护栏', 19, 'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000121'),
       '2', 'perfCalibration.query', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000121');

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000122', '20261121000000', '20261121000000', 'sysadmin', 'sysadmin',
       '1', 'P5-R1b 评价收口生成正式基线', '评价收口', 20, 'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000122'),
       '2', 'perfCalibration.edit', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000122');

-- ============================================================
-- P5-R1c 校准完成锁与独立完成权限
-- ============================================================
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_cycle' AND COLUMN_NAME = 'CALIBTIME');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_cycle` ADD COLUMN `CALIBTIME` varchar(14) DEFAULT NULL COMMENT ''完成校准时刻，非空锁直接校准入口（P5-R1c）'' AFTER `RESULTREV`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000123', '20261122000000', '20261122000000', 'sysadmin', 'sysadmin',
       '1', 'P5-R1c 完成校准并锁直接校准', '完成校准', 21, 'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000123'),
       '2', 'perfCalibration.complete', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000123');

-- ============================================================
-- P5-R2a 公示双期限地基（2026-11-23；开发库由用户择时执行，AI 不代跑）
-- 周期补 PUBLISHBEGIN/APPEALEND 两列（PUBLISHEND 已存在不重复加）；
-- perf_public 本刀只建表，管理端名单读写与公开查询在 R2b 落地。
-- ============================================================
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_cycle' AND COLUMN_NAME = 'PUBLISHBEGIN');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_cycle` ADD COLUMN `PUBLISHBEGIN` varchar(14) DEFAULT NULL COMMENT ''本人反馈与公示开始时刻yyyyMMddHHmmss（P5-R2a）'' AFTER `CONFIRMDEADLINE`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'perf_cycle' AND COLUMN_NAME = 'APPEALEND');
SET @sql := IF(@col = 0,
  'ALTER TABLE `perf_cycle` ADD COLUMN `APPEALEND` varchar(14) DEFAULT NULL COMMENT ''新申诉受理截止时刻yyyyMMddHHmmss（P5-R2a）'' AFTER `PUBLISHEND`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------- perf_public 对外公示名单（P5-详设 §9.2；四字段公开 DTO 不含 OBJKEY） ----------
CREATE TABLE IF NOT EXISTS `perf_public` (
  `ID` varchar(32) NOT NULL, `CTIME` varchar(14) NOT NULL, `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL, `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL DEFAULT '1', `NOTE` varchar(512) DEFAULT NULL,
  `CYCLEID` varchar(32) NOT NULL COMMENT '周期',
  `SHEETID` varchar(32) NOT NULL COMMENT '考核表',
  `OBJKEY` varchar(32) NOT NULL COMMENT '被考核人，仅服务端鉴权，不进公开 DTO',
  `OBJNAME` varchar(64) NOT NULL COMMENT '姓名快照',
  `ORGID` varchar(32) NOT NULL COMMENT '机构快照 ID，无则 NONE',
  `ORGNAME` varchar(128) DEFAULT NULL COMMENT '公示机构名快照',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_public_sheet` (`CYCLEID`,`SHEETID`),
  KEY `idx_perf_public_cycle` (`CYCLEID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- ============================================================
-- P5-R2c 公示/本人结果点码与默认员工授权（2026-11-23；幂等可重复执行）
-- 124 公示管理挂 028（管理员档，不授 ROLE-EMP）；126 本人结果挂 095；127 改为独立「绩效公示」菜单挂 001；
-- 126/127 授 ROLE-EMP。125 预留给 R4 正式发布（perfCycle.publish），本段不得占用。
-- 权限种子三坑：NOT EXISTS/TREECODE 动态拼/ID 段查空。
-- ============================================================

-- 124 公示管理：开始公示、名单工作台/全量保存（管理端三端点共用一个动作键）
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000124', '20261123000000', '20261123000000', 'sysadmin', 'sysadmin',
       '1', 'P5-R2 开始公示与对外名单管理（仅管理员，不授 ROLE-EMP）', '公示管理', 22, 'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000124'),
       '2', 'perfPublic.manage', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000124');

-- 126 本人考核结果（/api/perfresult/mine；授默认员工角色）
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000126', '20261123000000', '20261123000000', 'sysadmin', 'sysadmin',
       '1', 'P5-R2c 本人完整结果与算分依据（CSTATE=6/7+OBJKEY 硬条）', '我的考核结果', 8, 'pf000000000000000000000000000095',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000095') p),
              'pf000000000000000000000000000126'),
       '2', 'perfResult.mine', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000126');

-- 127 独立「绩效公示」菜单（/system/perfpublic；跨周期查询，CSTATE=6/7+各周期花名册闸）
-- 复用原公示查看权限 ID 与 ROLE-EMP 授权，不新增权限点；已装库由下方 UPDATE 从 095 子按钮迁为一级菜单。
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000127', '20261123000000', '20261123000000', 'sysadmin', 'sysadmin',
       '1', 'P5-R2 绩效公示独立菜单：跨周期筛选、公示开始时间倒序、花名册成员可读', '绩效公示', 8,
       'pf000000000000000000000000000001',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000001') p),
              'pf000000000000000000000000000127'),
       '1', 'perfPublic.view', 'FRAME', '/system/perfpublic', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000127');

UPDATE `farm2_auth_actions`
SET `NOTE` = 'P5-R2 绩效公示独立菜单：跨周期筛选、公示开始时间倒序、花名册成员可读',
    `NAME` = '绩效公示', `SORTCODE` = 8,
    `PARENTID` = 'pf000000000000000000000000000001',
    `TREECODE` = CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                          WHERE ID = 'pf000000000000000000000000000001') p),
                       'pf000000000000000000000000000127'),
    `TYPE` = '1', `ACTIONS` = 'perfPublic.view', `DOMAIN` = 'FRAME',
    `MENUKEY` = '/system/perfpublic', `ICON` = NULL
WHERE ID = 'pf000000000000000000000000000127';

-- ROLE-EMP 授权 126/127（124 管理员档不授；按 ACTIONSID+ROLEID 幂等）
INSERT INTO `farm2_auth_roleaction` (`ID`, `ACTIONSID`, `ROLEID`)
SELECT 'pfra0000000000000000000000000126',
       'pf000000000000000000000000000126',
       (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP')
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_roleaction` ra
                  WHERE ra.ACTIONSID = 'pf000000000000000000000000000126'
                    AND ra.ROLEID = (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP'));

INSERT INTO `farm2_auth_roleaction` (`ID`, `ACTIONSID`, `ROLEID`)
SELECT 'pfra0000000000000000000000000127',
       'pf000000000000000000000000000127',
       (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP')
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_roleaction` ra
                  WHERE ra.ACTIONSID = 'pf000000000000000000000000000127'
                    AND ra.ROLEID = (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP'));

-- ============================================================
-- P5 缺陷修复：perf_sheet 等次列放宽为可空（2026-11-23；幂等可重复执行）
-- 特殊处理（EXEMPTTYPE≠0）/未入最终等次人员无等次，R1 起 writeBaselineResult 即按 NULL 写入，
-- 建表误带 NOT NULL DEFAULT 'NONE' 导致评价收口报 GRADE cannot be null；与 TOTALSCORE/RANKNO 可空口径对齐。
-- 注意：NONE 也是合法的自定义等次 key，禁止按列值全局清空。仅处理可确定为旧占位的行：
-- 尚未进入结果阶段的 SSTATE=1~4，或 EXEMPTTYPE≠0 的特殊处理表；5~7 正常表可能已有正式 NONE 等次，必须保留。
-- ============================================================
ALTER TABLE `perf_sheet` MODIFY COLUMN `GRADE` varchar(16) DEFAULT NULL
  COMMENT '校准后等次key（P5；锁定值，重算不覆盖；特殊处理/未入档为 NULL）';
ALTER TABLE `perf_sheet` MODIFY COLUMN `ORIGRADE` varchar(16) DEFAULT NULL
  COMMENT '校准前等次（P5；无对照等次为 NULL）';
UPDATE `perf_sheet` SET `GRADE` = NULL
  WHERE `GRADE` = 'NONE' AND (`SSTATE` IN ('1','2','3','4') OR COALESCE(`EXEMPTTYPE`,'0') <> '0');
UPDATE `perf_sheet` SET `ORIGRADE` = NULL
  WHERE `ORIGRADE` = 'NONE' AND (`SSTATE` IN ('1','2','3','4') OR COALESCE(`EXEMPTTYPE`,'0') <> '0');

INSERT INTO `alone_app_version` VALUES ('v0.0.6',  now(), 'USERNAME');
