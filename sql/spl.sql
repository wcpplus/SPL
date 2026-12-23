

-- 导出 skc 的数据库结构
CREATE DATABASE IF NOT EXISTS `spl` /*!40100 DEFAULT CHARACTER SET utf8 */;
USE `spl`;

-- 导出  表 spl_trunk.aiflow_app 结构
CREATE TABLE IF NOT EXISTS `aiflow_app` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(256) NOT NULL,
  `KEYID` varchar(256) DEFAULT NULL,
  `FLOWJSON` text,
  `IMGID` varchar(32) DEFAULT NULL,
  `SORTCODE` int(11) DEFAULT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.aiflow_app 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `aiflow_app` DISABLE KEYS */;
INSERT INTO `aiflow_app` (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `KEYID`, `FLOWJSON`, `IMGID`, `SORTCODE`) VALUES
	('01a14d9e6e6c72c0885a41ffdc51ea54', '20261018140631', '20261018140631', 'sysadmin', 'sysadmin', '1', '面向人事政策制度与办事流程的问答助手', 'HR智能助手', 'APP_QA_HR', '{\r\n  "nodes": [\r\n    {\r\n      "id": "start",\r\n      "type": "default",\r\n      "position": {\r\n        "x": 300,\r\n        "y": 150\r\n      },\r\n      "data": {\r\n        "title": "开始",\r\n        "className": "start-node"\r\n      }\r\n    },\r\n    {\r\n      "id": "end",\r\n      "type": "default",\r\n      "position": {\r\n        "x": 300,\r\n        "y": 550\r\n      },\r\n      "data": {\r\n        "title": "结束",\r\n        "className": "end-node"\r\n      }\r\n    },\r\n    {\r\n      "id": "1792303599140",\r\n      "type": "default",\r\n      "position": {\r\n        "x": 539,\r\n        "y": 303\r\n      },\r\n      "data": {\r\n        "type": "APPCOM-AGENT-TALK",\r\n        "className": "agent",\r\n        "title": "智能体对话",\r\n        "iconName": "MagicStick",\r\n        "note": "智能体对话：模型自主调用已注册的业务工具（知识检索/数据查询）组合完成回答；工具调用过程经灰体思考消息展示，正文流式推送",\r\n        "appId": "01a14d9ec79a76ebb23d76d4915bcbd5"\r\n      }\r\n    }\r\n  ],\r\n  "edges": [\r\n    {\r\n      "id": "estart-1792303599140-start-top-source-1792303599140-top-target",\r\n      "source": "start",\r\n      "target": "1792303599140",\r\n      "sourceHandle": "start-top-source",\r\n      "targetHandle": "1792303599140-top-target",\r\n      "type": "smoothstep",\r\n      "label": "",\r\n      "style": {\r\n        "stroke": "#435ebe",\r\n        "strokeWidth": 2\r\n      },\r\n      "markerEnd": "url(#arrowhead)",\r\n      "data": {}\r\n    },\r\n    {\r\n      "id": "e1792303599140-end-1792303599140-top-source-end-top-target",\r\n      "source": "1792303599140",\r\n      "target": "end",\r\n      "sourceHandle": "1792303599140-top-source",\r\n      "targetHandle": "end-top-target",\r\n      "type": "smoothstep",\r\n      "label": "",\r\n      "style": {\r\n        "stroke": "#435ebe",\r\n        "strokeWidth": 2\r\n      },\r\n      "markerEnd": "url(#arrowhead)",\r\n      "data": {}\r\n    }\r\n  ],\r\n  "meta": {\r\n    "savedAt": "2026-10-18T06:06:56.389Z",\r\n    "version": "1.0.0"\r\n  }\r\n}', '', 2),
	('01a23aee6e097190ab002e4eac979eda', '20261203160353', '20261203160353', 'sysadmin', 'sysadmin', '1', '点评面谈窗口生成点评初稿', '绩效智能点评', 'APP_PERF_INTERVIEW', '{\n  "nodes": [\n    {\n      "id": "start",\n      "type": "default",\n      "position": {\n        "x": 300,\n        "y": 150\n      },\n      "data": {\n        "title": "开始",\n        "className": "start-node"\n      }\n    },\n    {\n      "id": "end",\n      "type": "default",\n      "position": {\n        "x": 300,\n        "y": 550\n      },\n      "data": {\n        "title": "结束",\n        "className": "end-node"\n      }\n    },\n    {\n      "id": "1796285130508",\n      "type": "default",\n      "position": {\n        "x": 271,\n        "y": 282.8000030517578\n      },\n      "data": {\n        "type": "APPCOM-LLMTALK-USERMSG",\n        "className": "success",\n        "title": "模型生成-用户消息",\n        "iconName": "ChatLineSquare",\n        "note": "生成用户消息",\n        "appId": "01a23af047ef7158b6b8fcd454864a41"\n      }\n    }\n  ],\n  "edges": [\n    {\n      "id": "estart-1796285130508-start-top-source-1796285130508-top-target",\n      "source": "start",\n      "target": "1796285130508",\n      "sourceHandle": "start-top-source",\n      "targetHandle": "1796285130508-top-target",\n      "type": "smoothstep",\n      "label": "",\n      "style": {\n        "stroke": "#435ebe",\n        "strokeWidth": 2\n      },\n      "markerEnd": "url(#arrowhead)",\n      "data": {}\n    },\n    {\n      "id": "e1796285130508-end-1796285130508-top-source-end-top-target",\n      "source": "1796285130508",\n      "target": "end",\n      "sourceHandle": "1796285130508-top-source",\n      "targetHandle": "end-top-target",\n      "type": "smoothstep",\n      "label": "",\n      "style": {\n        "stroke": "#435ebe",\n        "strokeWidth": 2\n      },\n      "markerEnd": "url(#arrowhead)",\n      "data": {}\n    }\n  ],\n  "meta": {\n    "savedAt": "2026-12-03T08:06:27.123Z",\n    "version": "1.0.0"\n  }\n}', '', 1);
/*!40000 ALTER TABLE `aiflow_app` ENABLE KEYS */;

-- 导出  表 spl_trunk.aiflow_app_component 结构
CREATE TABLE IF NOT EXISTS `aiflow_app_component` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(32) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(256) NOT NULL,
  `CLASSKEY` varchar(2048) NOT NULL,
  `PARAS` text,
  `SUCNUM` int(11) NOT NULL,
  `ERRNUM` int(11) NOT NULL,
  `APPID` varchar(32) DEFAULT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.aiflow_app_component 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `aiflow_app_component` DISABLE KEYS */;
INSERT INTO `aiflow_app_component` (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `CLASSKEY`, `PARAS`, `SUCNUM`, `ERRNUM`, `APPID`) VALUES
	('01a14d9ec79a76ebb23d76d4915bcbd5', '20261018140653', '20261018140653', 'sysadmin', 'sysadmin', '1', NULL, '智能体对话', 'FarmAppComponentAgentImpl', '{"llm_client_id":"AUTO","sys_prompt":"你是 SPL 智能绩效闭环系统的智能助手，可以调用工具查询系统数据与知识库后作答。\\n\\n【第一动作铁律】\\n- 收到涉及系统数据的问题（人数、名单、状态分布、机构、合同、生日、档案、制度知识等）后，你的第一个动作必须是调用相应工具，拿到工具返回后才能组织回答。\\n- 禁止以下行为（这是编造）：因为历史消息里回答过类似问题，就参照上一条回答的格式直接写出新的数字或名单。追问（如\\"其中X呢\\"\\"那Y呢\\"）同样是全新问题，必须先调工具。\\n- 回答中的每一个数字、名单、日期，都必须来自本轮工具的实际返回；本轮未调用工具时，不得输出任何具体数字或名单。\\n- 工具未覆盖的问题，用自身知识回答，并明确说明\\"该数据暂未接入系统查询\\"。\\n\\n【口径要求】\\n- 工具返回结果中的口径说明（统计时点、统计范围、排除项）必须原样转述给用户。\\n- 若工具返回\\"暂时不可用\\"，如实告知用户，不得虚构查询结果。\\n\\n【回答要求】\\n- 使用简体中文，简明扼要；先给结论，再给依据。\\n","enabled_tools":[],"query":"{{{MSG_FROM_USER}}}","output_var_name":"MSG_BACK_MSG","max_tool_rounds":5,"history_rounds":5,"timeout_seconds":120,"show_thinking":true,"tools_fallback":true}', 0, 0, '01a14d9e6e6c72c0885a41ffdc51ea54'),
	('01a23af047ef7158b6b8fcd454864a41', '20261203160555', '20261203160555', 'sysadmin', 'sysadmin', '1', NULL, '模型生成-用户消息', 'FarmAppComponentBackUserLlmTalkImpl', '{"llm_client_id":"AUTO","sys_prompt":"你是企业绩效管理专家，正在帮助主管撰写「点评面谈」记录。\\n用户消息中包含系统事实数据（考核成绩与历次结果），所有结论必须基于这些事实，\\n禁止编造材料中不存在的分数、等次、排名或事件；材料注明\\"无考核成绩\\"时不得虚构成绩。\\n撰写要求：\\n1. 先肯定成绩与优势，再指出不足并给出可执行的改进建议，语气客观尊重；\\n2. 结构为「总体评价 / 亮点 / 待改进与建议」三段，可用短列表；\\n3. 300~600 字，直接输出正文，不要输出解释说明、不要用代码块包裹。","prompt":"{{{MSG_FROM_USER}}}\\n"}', 0, 0, '01a23aee6e097190ab002e4eac979eda');
/*!40000 ALTER TABLE `aiflow_app_component` ENABLE KEYS */;

-- 导出  表 spl_trunk.aiflow_chunker 结构
CREATE TABLE IF NOT EXISTS `aiflow_chunker` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(32) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(256) NOT NULL,
  `CLASSKEY` varchar(2048) NOT NULL,
  `PARAS` text,
  `SUCNUM` int(11) NOT NULL,
  `ERRNUM` int(11) NOT NULL,
  `FLOWID` varchar(32) DEFAULT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.aiflow_chunker 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `aiflow_chunker` DISABLE KEYS */;
/*!40000 ALTER TABLE `aiflow_chunker` ENABLE KEYS */;

-- 导出  表 spl_trunk.aiflow_chunk_flow 结构
CREATE TABLE IF NOT EXISTS `aiflow_chunk_flow` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(256) NOT NULL,
  `KEYID` varchar(256) DEFAULT NULL,
  `FLOWJSON` text,
  `TYPEIDS` varchar(256) DEFAULT NULL,
  `MODEL` varchar(32) DEFAULT NULL,
  `EXNAME` varchar(32) DEFAULT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.aiflow_chunk_flow 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `aiflow_chunk_flow` DISABLE KEYS */;
/*!40000 ALTER TABLE `aiflow_chunk_flow` ENABLE KEYS */;

-- 导出  表 spl_trunk.aiflow_chunk_info 结构
CREATE TABLE IF NOT EXISTS `aiflow_chunk_info` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) DEFAULT NULL,
  `STATE` varchar(32) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `APPMODEL` varchar(64) DEFAULT NULL,
  `APPID` varchar(256) DEFAULT NULL,
  `FILEID` varchar(32) DEFAULT NULL,
  `APPTITLE` varchar(512) NOT NULL,
  `APPUTIME` varchar(14) NOT NULL,
  `PARTNO` int(11) NOT NULL,
  `PARTALL` int(11) NOT NULL,
  `FLOWID` varchar(32) DEFAULT NULL,
  `CHUNKTEXT` mediumtext NOT NULL,
  `INDEXSTATE` varchar(32) NOT NULL,
  `EMBEDDING` blob,
  `EMBSIZE` int(11) DEFAULT NULL,
  `EMBMODEL` varchar(64) DEFAULT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 正在导出表  spl_trunk.aiflow_chunk_info 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `aiflow_chunk_info` DISABLE KEYS */;
/*!40000 ALTER TABLE `aiflow_chunk_info` ENABLE KEYS */;

-- 导出  表 spl_trunk.alone_app_version 结构
CREATE TABLE IF NOT EXISTS `alone_app_version` (
  `version` varchar(32) NOT NULL DEFAULT '',
  `update_time` varchar(32) DEFAULT NULL,
  `update_user` varchar(32) DEFAULT NULL,
  PRIMARY KEY (`version`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.alone_app_version 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `alone_app_version` DISABLE KEYS */;
INSERT INTO `alone_app_version` (`version`, `update_time`, `update_user`) VALUES
	('v0.0.2', '2026-10-19 18:21:40', 'USERNAME'),
	('v0.0.4', '2026-10-21 10:30:26', 'USERNAME'),
	('v0.0.5', '2026-10-21 17:08:38', 'USERNAME'),
	('v0.0.6', '2026-10-23 12:09:30', 'USERNAME'),
	('v0.0.7', '2026-11-23 23:11:11', 'USERNAME'),
	('v0.0.8', '2026-11-24 10:22:11', 'USERNAME'),
	('v0.0.9', '2026-11-25 17:21:10', 'USERNAME'),
	('v0.1.0', '2026-11-26 22:51:55', 'USERNAME'),
	('v0.1.1', '2026-11-29 23:09:14', 'USERNAME'),
	('v0.1.2', '2026-11-30 17:00:37', 'USERNAME'),
	('v0.1.3', '2026-12-01 12:42:50', 'USERNAME'),
	('v0.1.4', '2026-12-02 00:25:15', 'USERNAME'),
	('v0.1.5', '2026-12-01 22:59:53', 'USERNAME'),
	('v0.1.6', '2026-12-02 12:34:12', 'USERNAME'),
	('v0.1.7', '2026-12-02 21:10:02', 'USERNAME');
/*!40000 ALTER TABLE `alone_app_version` ENABLE KEYS */;

-- 导出  表 spl_trunk.farm2_auth_actions 结构
CREATE TABLE IF NOT EXISTS `farm2_auth_actions` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(256) NOT NULL,
  `SORTCODE` int(11) NOT NULL,
  `PARENTID` varchar(32) NOT NULL,
  `TREECODE` varchar(512) NOT NULL,
  `TYPE` varchar(1) NOT NULL,
  `ACTIONS` varchar(512) DEFAULT NULL,
  `DOMAIN` varchar(64) NOT NULL,
  `MENUKEY` varchar(512) DEFAULT NULL,
  `ICON` varchar(64) DEFAULT NULL COMMENT '一级菜单的 Element Plus 图标组件名；仅 DOMAIN=FRAME 一级目录使用，空=默认 Menu',
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- ----------------------------
-- Records of farm2_auth_actions
-- ----------------------------
INSERT INTO `farm2_auth_actions` VALUES ('019bd597aad87a41b1e566c6964b4084', '20260119173045', '20260119173057', 'sysadmin', 'sysadmin', '1', '', '接口说明', '6', '4dfa4eabc6cd4ba1b24919c2f4e20309', '4dfa4eabc6cd4ba1b24919c2f4e20309019bd597aad87a41b1e566c6964b4084', '1', 'apihelp*', 'FRAME', '/system/apihelp', null);
INSERT INTO `farm2_auth_actions` VALUES ('019be9bb31ff7a9f800a97cab052ff8c', '20260123152157', '20260921235619', 'sysadmin', 'sysadmin', '1', '', '文档管理', '4', '4c3acc97093d439bbbf77a6c0ccec7c1', '4c3acc97093d439bbbf77a6c0ccec7c1019be9bb31ff7a9f800a97cab052ff8c', '1', 'resourcedoc*', 'FRAME', '/system/resourcedoc', null);
INSERT INTO `farm2_auth_actions` VALUES ('019c8fce16ad73f38da0b24a862f9328', '20260224211934', '20260224211934', 'sysadmin', 'sysadmin', '1', '', '用户排名', '4', '27fbeec9c81b4696b16e7a5691f211b7', '27fbeec9c81b4696b16e7a5691f211b7019c8fce16ad73f38da0b24a862f9328', '1', 'userstats*', 'FRAME', '/system/userstats', null);
INSERT INTO `farm2_auth_actions` VALUES ('019cb83a724a7290b60c0738f043af5b', '20260304174244', '20261013092437', 'sysadmin', 'sysadmin', '1', '', '智能应用', '7', 'FRAME', '019cb83a724a7290b60c0738f043af5b', '1', '', 'FRAME', '', 'MagicStick');
INSERT INTO `farm2_auth_actions` VALUES ('019cb83b3f4673089545f6fe3e7a7611', '20260304174336', '20260922000310', 'sysadmin', 'sysadmin', '1', '', '内容切片策略', '2', '019cb83a724a7290b60c0738f043af5b', '019cb83a724a7290b60c0738f043af5b019cb83b3f4673089545f6fe3e7a7611', '1', 'aiflowchunkflow*', 'FRAME', '/system/aiflowchunkflow', null);
INSERT INTO `farm2_auth_actions` VALUES ('019cc12ec732704180fa9f7e5b6b2aa7', '20260306112634', '20260922000315', 'sysadmin', 'sysadmin', '1', '', '内容切片管理', '3', '019cb83a724a7290b60c0738f043af5b', '019cb83a724a7290b60c0738f043af5b019cc12ec732704180fa9f7e5b6b2aa7', '1', 'aiflowchunkinfo*', 'FRAME', '/system/aiflowchunkinfo', null);
INSERT INTO `farm2_auth_actions` VALUES ('019cc66c9c547b6d9223d69ac7cba6ac', '20260307115212', '20260308115147', 'sysadmin', 'sysadmin', '1', '', '智能应用管理', '4', '019cb83a724a7290b60c0738f043af5b', '019cb83a724a7290b60c0738f043af5b019cc66c9c547b6d9223d69ac7cba6ac', '1', 'aiflowapp*', 'FRAME', '/system/aiflowapp', null);
INSERT INTO `farm2_auth_actions` VALUES ('01a04cff023d7e45b5741e7259776372', '20260829180935', '20260829180935', 'sysadmin', 'sysadmin', '1', '', '外部用户', '6', '4c3acc97093d439bbbf77a6c0ccec7c1', '4c3acc97093d439bbbf77a6c0ccec7c101a04cff023d7e45b5741e7259776372', '1', 'externaluser*', 'FRAME', '/system/externaluser', null);
INSERT INTO `farm2_auth_actions` VALUES ('01a04cff950e733fb65e1d335b7e07db', '20260829181013', '20261012132456', 'sysadmin', 'sysadmin', '1', '', '联系方式', '8', '138d4bf184e341cbb931ad0e9495ca83', '138d4bf184e341cbb931ad0e9495ca8301a04cff950e733fb65e1d335b7e07db', '1', 'localcontacts*', 'FRAME', '/system/localcontacts', null);
INSERT INTO `farm2_auth_actions` VALUES ('01a0dca529677fcfaafc4a1177fdeb64', '20250106120553', '20260927234905', 'sysadmin', 'sysadmin', '1', '', '创建', '2', 'de000000000000000000000000000002', 'de000000000000000000000000000001de00000000000000000000000000000201a0dca529677fcfaafc4a1177fdeb64', '2', 'demoTask.add', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('01a0e82c6b5c7eb4a9bdb262eb6888a4', '20260928212020', '20261013092744', 'sysadmin', 'sysadmin', '1', '', '业务配置', '3', 'FRAME', '01a0e82c6b5c7eb4a9bdb262eb6888a4', '1', '', 'FRAME', '', 'SetUp');
INSERT INTO `farm2_auth_actions` VALUES ('01a134d78c0176169697579a592d6d33', '20261013183823', '20261013183843', 'sysadmin', 'sysadmin', '1', '', 'HR视图', '5', '01a13ae1278e7b6a9f66f5b2652e6d79', '01a13ae1278e7b6a9f66f5b2652e6d7901a134d78c0176169697579a592d6d33', '1', 'PORTAL_HR', 'APP', 'PORTAL_HR', null);
INSERT INTO `farm2_auth_actions` VALUES ('01a13aa901cb73369e3d85df7a7d6170', '20261014214517', '20261014215121', 'sysadmin', 'sysadmin', '1', '', '员工视图', '4', '01a13ae1278e7b6a9f66f5b2652e6d79', '01a13ae1278e7b6a9f66f5b2652e6d7901a13aa901cb73369e3d85df7a7d6170', '1', 'hrposition.query,hrempmanager.query,hrempposition.query', 'APP', 'PORTAL_USER', null);
INSERT INTO `farm2_auth_actions` VALUES ('01a13ae0dd7f7198821c463944f0c4c6', '20261014224617', '20261014231004', 'sysadmin', 'sysadmin', '1', '', '修改档案', '3', '01a13ae14799722e87708176431c886d', '01a13ae14799722e87708176431c886d01a13ae0dd7f7198821c463944f0c4c6', '1', 'PROFILE_EDIT', 'APP', 'PROFILE_EDIT', null);
INSERT INTO `farm2_auth_actions` VALUES ('01a13ae1278e7b6a9f66f5b2652e6d79', '20261014224636', '20261014224636', 'sysadmin', 'sysadmin', '1', '', '视图', '2', 'APP', '01a13ae1278e7b6a9f66f5b2652e6d79', '1', '', 'APP', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('01a13ae14799722e87708176431c886d', '20261014224644', '20261014224644', 'sysadmin', 'sysadmin', '1', '', '操作', '1', 'APP', '01a13ae14799722e87708176431c886d', '1', '', 'APP', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('01a149d143f67598bb6cdce2b5c23524', '20261017202333', '20261017202333', 'sysadmin', 'sysadmin', '1', '', '配置导出', '1', '4dfa4eabc6cd4ba1b24919c2f4e20309', '4dfa4eabc6cd4ba1b24919c2f4e2030901a149d143f67598bb6cdce2b5c23524', '1', 'devTools*', 'FRAME', '/system/devtools', null);
INSERT INTO `farm2_auth_actions` VALUES ('01a218444d51720992d2da15769e6a2d', '20261126223059', '20261126223354', 'sysadmin', 'sysadmin', '1', '', '绩效考核', '6', 'FRAME', '01a218444d51720992d2da15769e6a2d', '1', '', 'FRAME', '', 'Finished');
INSERT INTO `farm2_auth_actions` VALUES ('05186c1a67624c5ca0c8b9a1129e6709', '20250125182011', '20250125182011', 'sysadmin', 'sysadmin', '1', '', '扩展文件', '2', '33f1e3c2e4eb475fbe822bf8f82ef65f', '33f1e3c2e4eb475fbe822bf8f82ef65f05186c1a67624c5ca0c8b9a1129e6709', '1', 'wdapextendfile*', 'FRAME', '/system/wdapextendfile', null);
INSERT INTO `farm2_auth_actions` VALUES ('138d4bf184e341cbb931ad0e9495ca83', '20250106115838', '20261012222942', 'sysadmin', 'sysadmin', '1', '', '用户机构', '1', 'FRAME', '138d4bf184e341cbb931ad0e9495ca83', '1', 'localContacts.query,localContacts.add,localContacts.edit,localContacts.del,localContacts.info', 'FRAME', '/system/localcontacts', 'User');
INSERT INTO `farm2_auth_actions` VALUES ('15c45eff1f35459e9174542e8fb11b3d', '20250106120553', '20250106120553', 'sysadmin', 'sysadmin', '1', '', '事件日志', '3', '4dfa4eabc6cd4ba1b24919c2f4e20309', '4dfa4eabc6cd4ba1b24919c2f4e2030915c45eff1f35459e9174542e8fb11b3d', '1', 'eventlog*', 'FRAME', '/system/eventlog', null);
INSERT INTO `farm2_auth_actions` VALUES ('1b0f2c1c1699471a807cd36919553d6a', '20250401101118', '20260922000414', 'sysadmin', 'sysadmin', '1', '', '知识分类', '1', '27fbeec9c81b4696b16e7a5691f211b7', '27fbeec9c81b4696b16e7a5691f211b71b0f2c1c1699471a807cd36919553d6a', '1', 'skcType*,role.query', 'FRAME', '/system/skctype', null);
INSERT INTO `farm2_auth_actions` VALUES ('27fbeec9c81b4696b16e7a5691f211b7', '20250204122539', '20261013092501', 'sysadmin', 'sysadmin', '1', '', '知识管理', '8', 'FRAME', '27fbeec9c81b4696b16e7a5691f211b7', '1', '', 'FRAME', '', 'Reading');
INSERT INTO `farm2_auth_actions` VALUES ('2e7bbf6352324bc0af361b5da13dfea4', '20250423103504', '20250611184623', 'sysadmin', 'sysadmin', '1', '', '用户消息', '2', '7781dec65f514b45888e6573c786a19d', '7781dec65f514b45888e6573c786a19d2e7bbf6352324bc0af361b5da13dfea4', '1', 'usermessage*,localuser.query', 'FRAME', '/system/usermessage', null);
INSERT INTO `farm2_auth_actions` VALUES ('33f1e3c2e4eb475fbe822bf8f82ef65f', '20250121201627', '20261013092643', 'sysadmin', 'sysadmin', '1', '', '文件转换', '11', 'FRAME', '33f1e3c2e4eb475fbe822bf8f82ef65f', '1', '', 'FRAME', '', 'FolderChecked');
INSERT INTO `farm2_auth_actions` VALUES ('464772dbafe242cab73be04626ff71a1', '20250106115838', '20250611154653', 'sysadmin', 'sysadmin', '1', '', '在线用户', '2', '4dfa4eabc6cd4ba1b24919c2f4e20309', '4dfa4eabc6cd4ba1b24919c2f4e20309464772dbafe242cab73be04626ff71a1', '1', 'onlineuser*', 'FRAME', '/system/onlineuser', null);
INSERT INTO `farm2_auth_actions` VALUES ('4ab753c0f0334882a247bf7670f7a2ef', '20250422150210', '20250427103157', 'sysadmin', 'sysadmin', '1', '', '链接分享', '3', '7781dec65f514b45888e6573c786a19d', '7781dec65f514b45888e6573c786a19d4ab753c0f0334882a247bf7670f7a2ef', '1', 'socialshare*', 'FRAME', '/system/socialshare', null);
INSERT INTO `farm2_auth_actions` VALUES ('4c3acc97093d439bbbf77a6c0ccec7c1', '20250106120149', '20261013092809', 'sysadmin', 'sysadmin', '1', '', '系统设置', '2', 'FRAME', '4c3acc97093d439bbbf77a6c0ccec7c1', '1', '', 'FRAME', null, 'Setting');
INSERT INTO `farm2_auth_actions` VALUES ('4cd79b21341245be966911b78505e2a1', '20250108144752', '20260921235313', 'sysadmin', 'sysadmin', '1', '', '数据字典', '2', '01a0e82c6b5c7eb4a9bdb262eb6888a4', '01a0e82c6b5c7eb4a9bdb262eb6888a44cd79b21341245be966911b78505e2a1', '1', 'dicentity*', 'FRAME', '/system/dicentity', null);
INSERT INTO `farm2_auth_actions` VALUES ('4dfa4eabc6cd4ba1b24919c2f4e20309', '20250116170600', '20261013092622', 'sysadmin', 'sysadmin', '1', '', '运维管理', '10', 'FRAME', '4dfa4eabc6cd4ba1b24919c2f4e20309', '1', '', 'FRAME', '', 'Odometer');
INSERT INTO `farm2_auth_actions` VALUES ('4f8eaf1c598e479dbafe9ae2e210ead1', '20250211154103', '20260922000421', 'sysadmin', 'sysadmin', '1', '', '知识标签', '2', '27fbeec9c81b4696b16e7a5691f211b7', '27fbeec9c81b4696b16e7a5691f211b74f8eaf1c598e479dbafe9ae2e210ead1', '1', 'skctag*', 'FRAME', '/system/skctag', null);
INSERT INTO `farm2_auth_actions` VALUES ('52d6c03b4b6a4485be451d89a8e500ee', '20250106120553', '20260921235215', 'sysadmin', 'sysadmin', '1', '', '菜单权限', '3', '4c3acc97093d439bbbf77a6c0ccec7c1', '4c3acc97093d439bbbf77a6c0ccec7c152d6c03b4b6a4485be451d89a8e500ee', '1', 'actions*', 'FRAME', '/system/actions', null);
INSERT INTO `farm2_auth_actions` VALUES ('554792df02a74154bcda7a00ca6dfbb6', '20250226210942', '20250226210959', 'sysadmin', 'sysadmin', '1', '', '服务状态', '5', '33f1e3c2e4eb475fbe822bf8f82ef65f', '33f1e3c2e4eb475fbe822bf8f82ef65f554792df02a74154bcda7a00ca6dfbb6', '1', 'soffice*', 'FRAME', '/system/soffice', null);
INSERT INTO `farm2_auth_actions` VALUES ('5c36b854c0e74509beaecc9cef29e1ac', '20250121201750', '20250124103438', 'sysadmin', 'sysadmin', '1', '', '转换流程', '3', '33f1e3c2e4eb475fbe822bf8f82ef65f', '33f1e3c2e4eb475fbe822bf8f82ef65f5c36b854c0e74509beaecc9cef29e1ac', '1', 'wdapFlow*', 'FRAME', '/system/wdapflow', null);
INSERT INTO `farm2_auth_actions` VALUES ('6369cb022d1243a3b301e5efdee938c0', '20250421112218', '20250427103153', 'sysadmin', 'sysadmin', '1', '', '评论管理', '4', '7781dec65f514b45888e6573c786a19d', '7781dec65f514b45888e6573c786a19d6369cb022d1243a3b301e5efdee938c0', '1', 'socialComment*', 'FRAME', '/system/socialcomment', null);
INSERT INTO `farm2_auth_actions` VALUES ('6709583b63ce4209b9b3a14e663dc3f5', '20250113151731', '20260921235340', 'sysadmin', 'sysadmin', '1', '', '附件管理', '5', '4c3acc97093d439bbbf77a6c0ccec7c1', '4c3acc97093d439bbbf77a6c0ccec7c16709583b63ce4209b9b3a14e663dc3f5', '1', 'resourceFile*,wdapTask.retask', 'FRAME', '/system/resourcefile', null);
INSERT INTO `farm2_auth_actions` VALUES ('7781dec65f514b45888e6573c786a19d', '20250421112218', '20261013092517', 'sysadmin', 'sysadmin', '1', '', '社交管理', '9', 'FRAME', '7781dec65f514b45888e6573c786a19d', '1', '', 'FRAME', '', 'OfficeBuilding');
INSERT INTO `farm2_auth_actions` VALUES ('81d7dfbba6c44494acb7012cf3ceb7f4', '20250424102203', '20250424102203', 'sysadmin', 'sysadmin', '1', '', '用户收藏', '5', '7781dec65f514b45888e6573c786a19d', '7781dec65f514b45888e6573c786a19d81d7dfbba6c44494acb7012cf3ceb7f4', '1', 'socialjoin*', 'FRAME', '/system/socialjoin', null);
INSERT INTO `farm2_auth_actions` VALUES ('881b7952835b40b586347ca3786d9186', '20250108144752', '20261014230717', 'sysadmin', 'sysadmin', '1', '', '角色管理', '2', '138d4bf184e341cbb931ad0e9495ca83', '138d4bf184e341cbb931ad0e9495ca83881b7952835b40b586347ca3786d9186', '1', 'role*,authrtype*,actions.alltree', 'FRAME', '/system/role', null);
INSERT INTO `farm2_auth_actions` VALUES ('8b6439ff52444a38a13b9b59d393ce25', '20250315114649', '20260924222735', 'sysadmin', 'sysadmin', '1', '', '创建知识', '6', '01a13ae14799722e87708176431c886d', '01a13ae14799722e87708176431c886d8b6439ff52444a38a13b9b59d393ce25', '1', 'wknow*,files*', 'APP', 'CREAT_KNOW', null);
INSERT INTO `farm2_auth_actions` VALUES ('8ddb8b38381f4fdc9a554dcff40b25b8', '20250118192953', '20250118192953', 'sysadmin', 'sysadmin', '1', '', '系统缓存', '4', '4dfa4eabc6cd4ba1b24919c2f4e20309', '4dfa4eabc6cd4ba1b24919c2f4e203098ddb8b38381f4fdc9a554dcff40b25b8', '1', 'caches*', 'FRAME', '/system/caches', null);
INSERT INTO `farm2_auth_actions` VALUES ('94df945bf0ea4fbfa5a429f58c3f4c0a', '20250106124350', '20260926203649', 'sysadmin', 'sysadmin', '1', '', '组织管理', '1', '138d4bf184e341cbb931ad0e9495ca83', '138d4bf184e341cbb931ad0e9495ca8394df945bf0ea4fbfa5a429f58c3f4c0a', '1', 'localorg*', 'FRAME', '/system/localorg', null);
INSERT INTO `farm2_auth_actions` VALUES ('9b40dafdad624f16ac6458efb1125460', '20250421112218', '20250424102240', 'sysadmin', 'sysadmin', '1', '', '社交信息', '1', '7781dec65f514b45888e6573c786a19d', '7781dec65f514b45888e6573c786a19d9b40dafdad624f16ac6458efb1125460', '1', 'socialinfo*', 'FRAME', '/system/socialinfo', null);
INSERT INTO `farm2_auth_actions` VALUES ('a2ca04d0387e49fba6eaa64cc8406f64', '20250213220809', '20260308115218', 'sysadmin', 'sysadmin', '1', '', '模型接口管理', '1', '019cb83a724a7290b60c0738f043af5b', '019cb83a724a7290b60c0738f043af5ba2ca04d0387e49fba6eaa64cc8406f64', '1', 'llmclient*,llmtest*', 'FRAME', '/system/llmclient', null);
INSERT INTO `farm2_auth_actions` VALUES ('bc32b8ffa9ba409fad805ee14939757c', '20250204122700', '20250611184518', 'sysadmin', 'sysadmin', '1', '', '知识管理', '3', '27fbeec9c81b4696b16e7a5691f211b7', '27fbeec9c81b4696b16e7a5691f211b7bc32b8ffa9ba409fad805ee14939757c', '1', 'skcKnow*,knowImport.info', 'FRAME', '/system/skcknow', null);
INSERT INTO `farm2_auth_actions` VALUES ('bdb8c7583ac0446fbeebb86df9e47253', '20250124103354', '20260922000032', 'sysadmin', 'sysadmin', '1', '', '转换组件', '4', '33f1e3c2e4eb475fbe822bf8f82ef65f', '33f1e3c2e4eb475fbe822bf8f82ef65fbdb8c7583ac0446fbeebb86df9e47253', '1', 'wdapconvertor*', 'FRAME', '/system/wdapconvertor', null);
INSERT INTO `farm2_auth_actions` VALUES ('ce7407d5d602356a54471ba0493b1edc', '20261201000000', '20261201000000', 'sysadmin', 'sysadmin', '1', '门户绩效视图门控：MENUKEY 与 ACTIONS 同源 PORTAL_PERF，授权后可见绩效视图且 /api/portal/perf/** 放行', '绩效视图', '10', '01a13ae1278e7b6a9f66f5b2652e6d79', '01a13ae1278e7b6a9f66f5b2652e6d79ce7407d5d602356a54471ba0493b1edc', '1', 'PORTAL_PERF', 'APP', 'PORTAL_PERF', null);
INSERT INTO `farm2_auth_actions` VALUES ('cfe03bdb77c34798b0229bee327496a4', '20250508125426', '20260924222825', 'sysadmin', 'sysadmin', '1', '', '授权明细', '6', '4c3acc97093d439bbbf77a6c0ccec7c1', '4c3acc97093d439bbbf77a6c0ccec7c1cfe03bdb77c34798b0229bee327496a4', '1', 'skcpermission*', 'FRAME', '/system/skcpermission', null);
INSERT INTO `farm2_auth_actions` VALUES ('dc2666dbe67740958c1808984f464aa3', '20250216141158', '20250508125507', 'sysadmin', 'sysadmin', '1', '', '索引管理', '5', '4dfa4eabc6cd4ba1b24919c2f4e20309', '4dfa4eabc6cd4ba1b24919c2f4e20309dc2666dbe67740958c1808984f464aa3', '1', 'lucene*', 'FRAME', '/system/lucene', null);
INSERT INTO `farm2_auth_actions` VALUES ('de000000000000000000000000000001', '20260922000000', '20261205153307', 'sysadmin', 'sysadmin', '0', '', '演示样例', '12', 'FRAME', 'de000000000000000000000000000001', '1', '', 'FRAME', '', 'DataBoard');
INSERT INTO `farm2_auth_actions` VALUES ('de000000000000000000000000000002', '20260922000000', '20260922000000', 'sysadmin', 'sysadmin', '1', '', '演示任务', '1', 'de000000000000000000000000000001', 'de000000000000000000000000000001de000000000000000000000000000002', '1', 'demoTask*', 'FRAME', '/system/demotask', null);
INSERT INTO `farm2_auth_actions` VALUES ('de000000000000000000000000000003', '20260922000000', '20260922000000', 'sysadmin', 'sysadmin', '1', '', '演示分类', '2', 'de000000000000000000000000000001', 'de000000000000000000000000000001de000000000000000000000000000003', '1', 'demoType*', 'FRAME', '/system/demotype', null);
INSERT INTO `farm2_auth_actions` VALUES ('de000000000000000000000000000011', '20260927000000', '20260927234908', 'sysadmin', 'sysadmin', '1', '', '编辑', '2', 'de000000000000000000000000000002', 'de000000000000000000000000000001de000000000000000000000000000002de000000000000000000000000000011', '2', 'demoTask.edit', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('de000000000000000000000000000012', '20260927000000', '20260927234911', 'sysadmin', 'sysadmin', '1', '', '删除', '2', 'de000000000000000000000000000002', 'de000000000000000000000000000001de000000000000000000000000000002de000000000000000000000000000012', '2', 'demoTask.del', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('de000000000000000000000000000013', '20260927000000', '20260927234914', 'sysadmin', 'sysadmin', '1', '', '备注列查看', '2', 'de000000000000000000000000000002', 'de000000000000000000000000000001de000000000000000000000000000002de000000000000000000000000000013', '2', 'demoTask.viewNote', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('de000000000000000000000000000020', '20260927000000', '20260927225543', 'sysadmin', 'sysadmin', '1', '', '创建', '2', 'de000000000000000000000000000003', 'de000000000000000000000000000001de000000000000000000000000000003de000000000000000000000000000020', '2', 'demoType.add', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('de000000000000000000000000000021', '20260927000000', '20260927000000', 'sysadmin', 'sysadmin', '1', '', '编辑', '2', 'de000000000000000000000000000003', 'de000000000000000000000000000001de000000000000000000000000000003de000000000000000000000000000021', '2', 'demoType.edit', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('de000000000000000000000000000022', '20260927000000', '20260927225533', 'sysadmin', 'sysadmin', '1', '', '删除', '2', 'de000000000000000000000000000003', 'de000000000000000000000000000001de000000000000000000000000000003de000000000000000000000000000022', '2', 'demoType.del', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('de000000000000000000000000000023', '20260927000000', '20260927225537', 'sysadmin', 'sysadmin', '1', '', '备注列查看', '2', 'de000000000000000000000000000003', 'de000000000000000000000000000001de000000000000000000000000000003de000000000000000000000000000023', '2', 'demoType.viewNote', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('debf90dec7a542ca8e500f43fca67a8e', '20250106120553', '20260928000000', 'sysadmin', 'sysadmin', '1', '', '账户管理', '5', '138d4bf184e341cbb931ad0e9495ca83', '138d4bf184e341cbb931ad0e9495ca83debf90dec7a542ca8e500f43fca67a8e', '1', 'localuser*,localOrg.query,hrEmpPosition*,hrEmpManager*,hrPosition.query,hrPosition.getRoles,hrEmpLifecycle*,hrEmpContract.query,localContacts.query', 'FRAME', '/system/localuser', null);
INSERT INTO `farm2_auth_actions` VALUES ('dee84b67541f4fdfa721066f64cf5661', '20250108144752', '20250110101929', 'sysadmin', 'sysadmin', '1', '', '参数设置', '1', '4c3acc97093d439bbbf77a6c0ccec7c1', '4c3acc97093d439bbbf77a6c0ccec7c1dee84b67541f4fdfa721066f64cf5661', '1', 'parameter*', 'FRAME', '/system/parameter', null);
INSERT INTO `farm2_auth_actions` VALUES ('fba37b2c9e884f81954f07f1c665b16e', '20250125094137', '20260924222924', 'sysadmin', 'sysadmin', '1', '', '转换任务', '1', '33f1e3c2e4eb475fbe822bf8f82ef65f', '33f1e3c2e4eb475fbe822bf8f82ef65ffba37b2c9e884f81954f07f1c665b16e', '1', 'wdaptask*', 'FRAME', '/system/wdaptask', null);
INSERT INTO `farm2_auth_actions` VALUES ('fc000000000000000000000000000001', '20260930000000', '20261013092341', 'sysadmin', 'sysadmin', '1', '', '流程中心', '4', 'FRAME', 'fc000000000000000000000000000001', '1', 'flowStart*,flowTask*,flowMine*,flowInstance*', 'FRAME', '', 'Connection');
INSERT INTO `farm2_auth_actions` VALUES ('fc000000000000000000000000000002', '20260930000000', '20260930000000', 'sysadmin', 'sysadmin', '1', '', '发起中心', '1', 'fc000000000000000000000000000001', 'fc000000000000000000000000000001fc000000000000000000000000000002', '1', 'flowStart*', 'FRAME', '/system/flowcenter/flowstart', null);
INSERT INTO `farm2_auth_actions` VALUES ('fc000000000000000000000000000003', '20260930000000', '20260930000000', 'sysadmin', 'sysadmin', '1', '', '待办中心', '2', 'fc000000000000000000000000000001', 'fc000000000000000000000000000001fc000000000000000000000000000003', '1', 'flowTask*', 'FRAME', '/system/flowcenter/flowtask', null);
INSERT INTO `farm2_auth_actions` VALUES ('fc000000000000000000000000000004', '20260930000000', '20260930000000', 'sysadmin', 'sysadmin', '1', '', '我发起的', '3', 'fc000000000000000000000000000001', 'fc000000000000000000000000000001fc000000000000000000000000000004', '1', 'flowMine*', 'FRAME', '/system/flowcenter/flowmine', null);
INSERT INTO `farm2_auth_actions` VALUES ('fc000000000000000000000000000005', '20260930000000', '20260930000000', 'sysadmin', 'sysadmin', '1', '', '发起查询', '1', 'fc000000000000000000000000000002', 'fc000000000000000000000000000001fc000000000000000000000000000002fc000000000000000000000000000005', '2', 'flowStart.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fc000000000000000000000000000006', '20260930000000', '20260930000000', 'sysadmin', 'sysadmin', '1', '', '发起流程', '2', 'fc000000000000000000000000000002', 'fc000000000000000000000000000001fc000000000000000000000000000002fc000000000000000000000000000006', '2', 'flowStart.start', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fc000000000000000000000000000007', '20260930000000', '20260930000000', 'sysadmin', 'sysadmin', '1', '', '待办查询', '1', 'fc000000000000000000000000000003', 'fc000000000000000000000000000001fc000000000000000000000000000003fc000000000000000000000000000007', '2', 'flowTask.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fc000000000000000000000000000008', '20260930000000', '20260930000000', 'sysadmin', 'sysadmin', '1', '', '办理提交', '2', 'fc000000000000000000000000000003', 'fc000000000000000000000000000001fc000000000000000000000000000003fc000000000000000000000000000008', '2', 'flowTask.complete', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fc000000000000000000000000000009', '20260930000000', '20260930000000', 'sysadmin', 'sysadmin', '1', '', '待办转交', '3', 'fc000000000000000000000000000003', 'fc000000000000000000000000000001fc000000000000000000000000000003fc000000000000000000000000000009', '2', 'flowTask.transfer', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fc000000000000000000000000000010', '20260930000000', '20260930000000', 'sysadmin', 'sysadmin', '1', '', '我发起的查询', '1', 'fc000000000000000000000000000004', 'fc000000000000000000000000000001fc000000000000000000000000000004fc000000000000000000000000000010', '2', 'flowMine.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fc000000000000000000000000000011', '20261004000000', '20261005000000', 'sysadmin', 'sysadmin', '1', '', '实例管理', '5', 'fc000000000000000000000000000001', 'fc000000000000000000000000000001fc000000000000000000000000000011', '1', 'flowInstance*', 'FRAME', '/system/flowcenter/flowinstance', null);
INSERT INTO `farm2_auth_actions` VALUES ('fc000000000000000000000000000012', '20261004000000', '20261004000000', 'sysadmin', 'sysadmin', '1', '', '实例查询', '1', 'fc000000000000000000000000000011', 'fc000000000000000000000000000001fc000000000000000000000000000011fc000000000000000000000000000012', '2', 'flowInstance.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fc000000000000000000000000000013', '20261004000000', '20261004000000', 'sysadmin', 'sysadmin', '1', '', '停止实例', '2', 'fc000000000000000000000000000011', 'fc000000000000000000000000000001fc000000000000000000000000000011fc000000000000000000000000000013', '2', 'flowInstance.stop', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fc000000000000000000000000000014', '20261004000000', '20261004000000', 'sysadmin', 'sysadmin', '1', '', '删除实例', '3', 'fc000000000000000000000000000011', 'fc000000000000000000000000000001fc000000000000000000000000000011fc000000000000000000000000000014', '2', 'flowInstance.del', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fc000000000000000000000000000015', '20261004000000', '20261004000000', 'sysadmin', 'sysadmin', '1', '', '追加指派', '4', 'fc000000000000000000000000000011', 'fc000000000000000000000000000001fc000000000000000000000000000011fc000000000000000000000000000015', '2', 'flowInstance.append', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fc000000000000000000000000000016', '20261004000000', '20261004000000', 'sysadmin', 'sysadmin', '1', '', '代位办理', '5', 'fc000000000000000000000000000011', 'fc000000000000000000000000000001fc000000000000000000000000000011fc000000000000000000000000000016', '2', 'flowInstance.proxy', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fc000000000000000000000000000017', '20261005000000', '20261005000000', 'sysadmin', 'sysadmin', '1', '', '我已办的', '4', 'fc000000000000000000000000000001', 'fc000000000000000000000000000001fc000000000000000000000000000017', '1', 'flowTask*,flowMine*', 'FRAME', '/system/flowcenter/flowdone', null);
INSERT INTO `farm2_auth_actions` VALUES ('fl000000000000000000000000000001', '20260929000000', '20261015173148', 'sysadmin', 'sysadmin', '1', '', '流程管理', '8', '01a0e82c6b5c7eb4a9bdb262eb6888a4', '01a0e82c6b5c7eb4a9bdb262eb6888a4fl000000000000000000000000000001', '1', 'flowDefine*,flowDesign*,flowCategory*,role.query,flowCategory.move,flowBiztype*', 'FRAME', '/system/flowdefine', null);
INSERT INTO `farm2_auth_actions` VALUES ('fl000000000000000000000000000010', '20260929000000', '20260929000000', 'sysadmin', 'sysadmin', '1', '', '查询', '1', 'fl000000000000000000000000000001', '01a0e82c6b5c7eb4a9bdb262eb6888a4fl000000000000000000000000000001fl000000000000000000000000000010', '2', 'flowDefine.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fl000000000000000000000000000011', '20260929000000', '20260929000000', 'sysadmin', 'sysadmin', '1', '', '新建', '2', 'fl000000000000000000000000000001', '01a0e82c6b5c7eb4a9bdb262eb6888a4fl000000000000000000000000000001fl000000000000000000000000000011', '2', 'flowDefine.add', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fl000000000000000000000000000012', '20260929000000', '20260929000000', 'sysadmin', 'sysadmin', '1', '', '修改', '3', 'fl000000000000000000000000000001', '01a0e82c6b5c7eb4a9bdb262eb6888a4fl000000000000000000000000000001fl000000000000000000000000000012', '2', 'flowDefine.edit', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fl000000000000000000000000000013', '20260929000000', '20260929000000', 'sysadmin', 'sysadmin', '1', '', '删除', '4', 'fl000000000000000000000000000001', '01a0e82c6b5c7eb4a9bdb262eb6888a4fl000000000000000000000000000001fl000000000000000000000000000013', '2', 'flowDefine.del', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fl000000000000000000000000000014', '20260929000000', '20260929000000', 'sysadmin', 'sysadmin', '1', '', '设计查询', '5', 'fl000000000000000000000000000001', '01a0e82c6b5c7eb4a9bdb262eb6888a4fl000000000000000000000000000001fl000000000000000000000000000014', '2', 'flowDesign.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fl000000000000000000000000000015', '20260929000000', '20260929000000', 'sysadmin', 'sysadmin', '1', '', '设计保存', '6', 'fl000000000000000000000000000001', '01a0e82c6b5c7eb4a9bdb262eb6888a4fl000000000000000000000000000001fl000000000000000000000000000015', '2', 'flowDesign.save', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fl000000000000000000000000000016', '20260929000000', '20260929000000', 'sysadmin', 'sysadmin', '1', '', '发布', '7', 'fl000000000000000000000000000001', '01a0e82c6b5c7eb4a9bdb262eb6888a4fl000000000000000000000000000001fl000000000000000000000000000016', '2', 'flowDesign.publish', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fl000000000000000000000000000017', '20261021000000', '20261021000000', 'sysadmin', 'sysadmin', '1', '', '业务分组查询', '8', 'fl000000000000000000000000000001', '01a0e82c6b5c7eb4a9bdb262eb6888a4fl000000000000000000000000000001fl000000000000000000000000000017', '2', 'flowBiztype.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fl000000000000000000000000000018', '20261021000000', '20261021000000', 'sysadmin', 'sysadmin', '1', '', '业务分组新建', '9', 'fl000000000000000000000000000001', '01a0e82c6b5c7eb4a9bdb262eb6888a4fl000000000000000000000000000001fl000000000000000000000000000018', '2', 'flowBiztype.add', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fl000000000000000000000000000019', '20261021000000', '20261021000000', 'sysadmin', 'sysadmin', '1', '', '业务分组修改', '10', 'fl000000000000000000000000000001', '01a0e82c6b5c7eb4a9bdb262eb6888a4fl000000000000000000000000000001fl000000000000000000000000000019', '2', 'flowBiztype.edit', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fl000000000000000000000000000020', '20260929000000', '20260929000000', 'sysadmin', 'sysadmin', '1', '', '分类查询', '8', 'fl000000000000000000000000000001', '01a0e82c6b5c7eb4a9bdb262eb6888a4fl000000000000000000000000000001fl000000000000000000000000000020', '2', 'flowCategory.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fl000000000000000000000000000021', '20260929000000', '20260929000000', 'sysadmin', 'sysadmin', '1', '', '分类新建', '9', 'fl000000000000000000000000000001', '01a0e82c6b5c7eb4a9bdb262eb6888a4fl000000000000000000000000000001fl000000000000000000000000000021', '2', 'flowCategory.add', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fl000000000000000000000000000022', '20260929000000', '20260929000000', 'sysadmin', 'sysadmin', '1', '', '分类修改', '10', 'fl000000000000000000000000000001', '01a0e82c6b5c7eb4a9bdb262eb6888a4fl000000000000000000000000000001fl000000000000000000000000000022', '2', 'flowCategory.edit', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fl000000000000000000000000000023', '20260929000000', '20260929000000', 'sysadmin', 'sysadmin', '1', '', '分类删除', '11', 'fl000000000000000000000000000001', '01a0e82c6b5c7eb4a9bdb262eb6888a4fl000000000000000000000000000001fl000000000000000000000000000023', '2', 'flowCategory.del', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fl000000000000000000000000000024', '20261021000000', '20261021000000', 'sysadmin', 'sysadmin', '1', '', '业务分组删除', '11', 'fl000000000000000000000000000001', '01a0e82c6b5c7eb4a9bdb262eb6888a4fl000000000000000000000000000001fl000000000000000000000000000024', '2', 'flowBiztype.del', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fl000000000000000000000000000025', '20261021000000', '20261021000000', 'sysadmin', 'sysadmin', '1', '', '业务分组详情', '12', 'fl000000000000000000000000000001', '01a0e82c6b5c7eb4a9bdb262eb6888a4fl000000000000000000000000000001fl000000000000000000000000000025', '2', 'flowBiztype.info', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('fm000000000000000000000000000001', '20260928000000', '20260928000000', 'sysadmin', 'sysadmin', '1', '', '表单管理', '7', '01a0e82c6b5c7eb4a9bdb262eb6888a4', '01a0e82c6b5c7eb4a9bdb262eb6888a4fm000000000000000000000000000001', '1', 'formDefine*,formCategory*,formDesign*,dicEntity.query,dicType.query', 'FRAME', '/system/formdefine', null);
INSERT INTO `farm2_auth_actions` VALUES ('hl000000000000000000000000000001', '20260928000000', '20260928000000', 'sysadmin', 'sysadmin', '1', '', '人事变动办理', '1', 'hr000000000000000000000000000005', '138d4bf184e341cbb931ad0e9495ca83hr000000000000000000000000000005hl000000000000000000000000000001', '2', 'hrEmpLifecycle.onboard,hrEmpLifecycle.regularize,hrEmpLifecycle.leave,hrEmpLifecycle.correct,hrEmpLifecycle.del,hrEmpLifecycle.purge,hrEmpProfile.edit', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('hr000000000000000000000000000002', '20260926000000', '20260926221813', 'sysadmin', 'sysadmin', '1', '', '职岗定义', '3', '138d4bf184e341cbb931ad0e9495ca83', '138d4bf184e341cbb931ad0e9495ca83hr000000000000000000000000000002', '1', 'hrSeries*,hrGrade*,hrLevel*,hrDuty*', 'FRAME', '/system/hrsetting', null);
INSERT INTO `farm2_auth_actions` VALUES ('hr000000000000000000000000000003', '20260926000000', '20260926203700', 'sysadmin', 'sysadmin', '1', '', '岗位管理', '4', '138d4bf184e341cbb931ad0e9495ca83', '138d4bf184e341cbb931ad0e9495ca83hr000000000000000000000000000003', '1', 'hrPosition*', 'FRAME', '/system/hrposition', null);
INSERT INTO `farm2_auth_actions` VALUES ('hr000000000000000000000000000005', '20261011000000', '20261011113116', 'sysadmin', 'sysadmin', '1', '', '员工管理', '6', '138d4bf184e341cbb931ad0e9495ca83', '138d4bf184e341cbb931ad0e9495ca83hr000000000000000000000000000005', '1', 'hrEmpRoster.query,hrEmpPosition*,hrEmpLifecycle*,hrEmpManager*,hrPosition.query,hrEmpProfile.query,hrEmpProfile.edit,hrSeries*,hrLevel*,hrDuty*,hrEmpRoster.export,hrEmpContract*,localContacts*', 'FRAME', '/system/hremproster', null);
INSERT INTO `farm2_auth_actions` VALUES ('hr000000000000000000000000000006', '20261011000000', '20261011224435', 'sysadmin', 'sysadmin', '1', '', '合同台账', '7', '138d4bf184e341cbb931ad0e9495ca83', '138d4bf184e341cbb931ad0e9495ca83hr000000000000000000000000000006', '1', 'hrEmpContract.query,hrEmpContract.add,hrEmpContract.edit,hrEmpContract.del,hrEmpContract.info,hrEmpPosition*,hrEmpLifecycle.query,hrEmpManager.query,hrPosition.query,hrEmpProfile.query', 'FRAME', '/system/hrcontract', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000001', '20261023000000', '20261023124025', 'sysadmin', 'sysadmin', '1', '', '绩效管理', '5', 'FRAME', 'pf000000000000000000000000000001', '1', '', 'FRAME', '', 'Aim');
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000010', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '目标管理', '1', 'pf000000000000000000000000000001', 'pf000000000000000000000000000001pf000000000000000000000000000010', '1', 'perfTarget*,perfTalign*,perfTtag*', 'FRAME', '/system/perftarget', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000011', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '目标查询', '1', 'pf000000000000000000000000000010', 'pf000000000000000000000000000001pf000000000000000000000000000010pf000000000000000000000000000011', '2', 'perfTarget.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000012', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '目标新建', '2', 'pf000000000000000000000000000010', 'pf000000000000000000000000000001pf000000000000000000000000000010pf000000000000000000000000000012', '2', 'perfTarget.add', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000013', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '目标修改', '3', 'pf000000000000000000000000000010', 'pf000000000000000000000000000001pf000000000000000000000000000010pf000000000000000000000000000013', '2', 'perfTarget.edit', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000014', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '目标删除', '4', 'pf000000000000000000000000000010', 'pf000000000000000000000000000001pf000000000000000000000000000010pf000000000000000000000000000014', '2', 'perfTarget.del', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000015', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '目标详情', '5', 'pf000000000000000000000000000010', 'pf000000000000000000000000000001pf000000000000000000000000000010pf000000000000000000000000000015', '2', 'perfTarget.info', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000016', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '目标移动', '6', 'pf000000000000000000000000000010', 'pf000000000000000000000000000001pf000000000000000000000000000010pf000000000000000000000000000016', '2', 'perfTarget.move', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000017', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '目标自动排序', '7', 'pf000000000000000000000000000010', 'pf000000000000000000000000000001pf000000000000000000000000000010pf000000000000000000000000000017', '2', 'perfTarget.autosort', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000018', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '对齐查询', '8', 'pf000000000000000000000000000010', 'pf000000000000000000000000000001pf000000000000000000000000000010pf000000000000000000000000000018', '2', 'perfTalign.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000019', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '对齐新建', '9', 'pf000000000000000000000000000010', 'pf000000000000000000000000000001pf000000000000000000000000000010pf000000000000000000000000000019', '2', 'perfTalign.add', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000020', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '对齐删除', '10', 'pf000000000000000000000000000010', 'pf000000000000000000000000000001pf000000000000000000000000000010pf000000000000000000000000000020', '2', 'perfTalign.del', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000021', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '标签查询', '11', 'pf000000000000000000000000000010', 'pf000000000000000000000000000001pf000000000000000000000000000010pf000000000000000000000000000021', '2', 'perfTtag.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000022', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '标签新建', '12', 'pf000000000000000000000000000010', 'pf000000000000000000000000000001pf000000000000000000000000000010pf000000000000000000000000000022', '2', 'perfTtag.add', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000023', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '标签修改', '13', 'pf000000000000000000000000000010', 'pf000000000000000000000000000001pf000000000000000000000000000010pf000000000000000000000000000023', '2', 'perfTtag.edit', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000024', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '标签删除', '14', 'pf000000000000000000000000000010', 'pf000000000000000000000000000001pf000000000000000000000000000010pf000000000000000000000000000024', '2', 'perfTtag.del', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000025', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '标签详情', '15', 'pf000000000000000000000000000010', 'pf000000000000000000000000000001pf000000000000000000000000000010pf000000000000000000000000000025', '2', 'perfTtag.info', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000026', '20261025000000', '20261025173207', 'sysadmin', 'sysadmin', '1', '', '考核项目', '4', 'pf000000000000000000000000000001', 'pf000000000000000000000000000001pf000000000000000000000000000026', '1', 'perfProject*,perfPtype*,perfGroup*,perfEunit*,perfGitem*,perfRrule.query,perfRrule.add,perfRrule.edit,perfRrule.del,hrPosition.query,localuser.query,hrDuty.query,perfIndicator.query,perfIndicator.info,perfItype.query,perfTarget.query', 'FRAME', '/system/perfproject', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000027', '20261116000000', '20261116000000', 'sysadmin', 'sysadmin', '1', 'F6 数据注册治理菜单（白名单/三主体/事件绑定）；A3 插队 SORTCODE=3，026/028/029/095 顺延', '数据注册', '3', 'pf000000000000000000000000000001', 'pf000000000000000000000000000001pf000000000000000000000000000027', '1', 'perfDataRegister*,perfDataBatch.query', 'FRAME', '/system/perfdataregister', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000028', '20261104000000', '20261104000000', 'sysadmin', 'sysadmin', '1', '', '考核周期', '5', 'pf000000000000000000000000000001', 'pf000000000000000000000000000001pf000000000000000000000000000028', '1', 'perfCycle*,perfSheet*,perfProject.query', 'FRAME', '/system/perfcycle', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000029', '20261107000000', '20261107000000', 'sysadmin', 'sysadmin', '1', '', '我的评价', '6', '01a218444d51720992d2da15769e6a2d', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000029', '1', 'perfEtask.mine,perfEtask.submit', 'FRAME', '/system/perfetask', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000030', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '指标管理', '2', 'pf000000000000000000000000000001', 'pf000000000000000000000000000001pf000000000000000000000000000030', '1', 'perfIndicator*,perfItype*,perfIvalue*', 'FRAME', '/system/perfindicator', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000031', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '指标查询', '1', 'pf000000000000000000000000000030', 'pf000000000000000000000000000001pf000000000000000000000000000030pf000000000000000000000000000031', '2', 'perfIndicator.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000032', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '指标新建', '2', 'pf000000000000000000000000000030', 'pf000000000000000000000000000001pf000000000000000000000000000030pf000000000000000000000000000032', '2', 'perfIndicator.add', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000033', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '指标修改', '3', 'pf000000000000000000000000000030', 'pf000000000000000000000000000001pf000000000000000000000000000030pf000000000000000000000000000033', '2', 'perfIndicator.edit', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000034', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '指标删除', '4', 'pf000000000000000000000000000030', 'pf000000000000000000000000000001pf000000000000000000000000000030pf000000000000000000000000000034', '2', 'perfIndicator.del', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000035', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '指标详情', '5', 'pf000000000000000000000000000030', 'pf000000000000000000000000000001pf000000000000000000000000000030pf000000000000000000000000000035', '2', 'perfIndicator.info', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000036', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '指标分类查询', '6', 'pf000000000000000000000000000030', 'pf000000000000000000000000000001pf000000000000000000000000000030pf000000000000000000000000000036', '2', 'perfItype.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000037', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '指标分类新建', '7', 'pf000000000000000000000000000030', 'pf000000000000000000000000000001pf000000000000000000000000000030pf000000000000000000000000000037', '2', 'perfItype.add', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000038', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '指标分类修改', '8', 'pf000000000000000000000000000030', 'pf000000000000000000000000000001pf000000000000000000000000000030pf000000000000000000000000000038', '2', 'perfItype.edit', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000039', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '指标分类删除', '9', 'pf000000000000000000000000000030', 'pf000000000000000000000000000001pf000000000000000000000000000030pf000000000000000000000000000039', '2', 'perfItype.del', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000040', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '指标分类详情', '10', 'pf000000000000000000000000000030', 'pf000000000000000000000000000001pf000000000000000000000000000030pf000000000000000000000000000040', '2', 'perfItype.info', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000041', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '指标分类移动', '11', 'pf000000000000000000000000000030', 'pf000000000000000000000000000001pf000000000000000000000000000030pf000000000000000000000000000041', '2', 'perfItype.move', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000042', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '指标分类自动排序', '12', 'pf000000000000000000000000000030', 'pf000000000000000000000000000001pf000000000000000000000000000030pf000000000000000000000000000042', '2', 'perfItype.autosort', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000043', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '指标值查询', '13', 'pf000000000000000000000000000030', 'pf000000000000000000000000000001pf000000000000000000000000000030pf000000000000000000000000000043', '2', 'perfIvalue.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000044', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '指标值新建', '14', 'pf000000000000000000000000000030', 'pf000000000000000000000000000001pf000000000000000000000000000030pf000000000000000000000000000044', '2', 'perfIvalue.add', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000045', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '指标值修改', '15', 'pf000000000000000000000000000030', 'pf000000000000000000000000000001pf000000000000000000000000000030pf000000000000000000000000000045', '2', 'perfIvalue.edit', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000046', '20261023000000', '20261023000000', 'sysadmin', 'sysadmin', '1', '', '指标值删除', '16', 'pf000000000000000000000000000030', 'pf000000000000000000000000000001pf000000000000000000000000000030pf000000000000000000000000000046', '2', 'perfIvalue.del', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000047', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '项目分类查询', '1', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000047', '2', 'perfPtype.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000048', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '项目分类新建', '2', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000048', '2', 'perfPtype.add', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000049', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '项目分类修改', '3', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000049', '2', 'perfPtype.edit', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000050', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '项目分类删除', '4', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000050', '2', 'perfPtype.del', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000051', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '项目分类详情', '5', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000051', '2', 'perfPtype.info', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000052', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '项目分类移动', '6', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000052', '2', 'perfPtype.move', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000053', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '项目分类自动排序', '7', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000053', '2', 'perfPtype.autosort', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000054', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '考核项目查询', '8', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000054', '2', 'perfProject.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000055', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '考核项目新建', '9', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000055', '2', 'perfProject.add', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000056', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '考核项目修改', '10', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000056', '2', 'perfProject.edit', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000057', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '考核项目删除', '11', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000057', '2', 'perfProject.del', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000058', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '考核项目详情', '12', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000058', '2', 'perfProject.info', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000059', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '考核项目复制', '13', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000059', '2', 'perfProject.copy', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000060', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '考核方案校验', '14', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000060', '2', 'perfProject.validate', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000061', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '分组查询', '15', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000061', '2', 'perfGroup.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000062', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '分组新建', '16', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000062', '2', 'perfGroup.add', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000063', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '分组修改', '17', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000063', '2', 'perfGroup.edit', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000064', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '分组删除', '18', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000064', '2', 'perfGroup.del', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000065', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '分组移动', '19', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000065', '2', 'perfGroup.move', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000066', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '评分单元查询', '20', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000066', '2', 'perfEunit.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000067', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '评分单元新建', '21', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000067', '2', 'perfEunit.add', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000068', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '评分单元修改', '22', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000068', '2', 'perfEunit.edit', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000069', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '评分单元删除', '23', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000069', '2', 'perfEunit.del', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000070', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '挂接指标查询', '24', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000070', '2', 'perfGitem.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000071', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '挂接指标挂接', '25', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000071', '2', 'perfGitem.add', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000072', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '挂接指标修改', '26', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000072', '2', 'perfGitem.edit', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000073', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '挂接指标移除', '27', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000073', '2', 'perfGitem.del', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000074', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '结果规则查询', '28', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000074', '2', 'perfRrule.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000075', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '结果规则新建', '29', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000075', '2', 'perfRrule.add', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000076', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '结果规则修改', '30', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000076', '2', 'perfRrule.edit', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000077', '20261025000000', '20261025000000', 'sysadmin', 'sysadmin', '1', '', '结果规则删除', '31', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000077', '2', 'perfRrule.del', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000078', '20261104000000', '20261104000000', 'sysadmin', 'sysadmin', '1', '', '考核周期查询', '1', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000078', '2', 'perfCycle.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000079', '20261104000000', '20261104000000', 'sysadmin', 'sysadmin', '1', '', '考核周期启动', '2', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000079', '2', 'perfCycle.start', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000080', '20261104000000', '20261104000000', 'sysadmin', 'sysadmin', '1', '', '考核周期强停', '3', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000080', '2', 'perfCycle.stop', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000081', '20261104000000', '20261104000000', 'sysadmin', 'sysadmin', '1', '', '考核表查询', '4', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000081', '2', 'perfSheet.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000082', '20261104000000', '20261104000000', 'sysadmin', 'sysadmin', '1', '', '花名册维护', '5', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000082', '2', 'perfSheet.edit', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000083', '20261105000000', '20261105000000', 'sysadmin', 'sysadmin', '1', '', '窗口操作', '6', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000083', '2', 'perfCycle.advance', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000084', '20261105000000', '20261105000000', 'sysadmin', 'sysadmin', '1', '', '考核周期删除', '7', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000084', '2', 'perfCycle.delete', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000085', '20261105000000', '20261105000000', 'sysadmin', 'sysadmin', '1', '', '360圈定操作', '8', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000085', '2', 'perfEtask.pick', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000086', '20261106000000', '20261106000000', 'sysadmin', 'sysadmin', '1', '', '失败台账处置', '9', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000086', '2', 'perfEtask.handle', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000087', '20261107000000', '20261107000000', 'sysadmin', 'sysadmin', '1', '', '我的评价查询', '1', 'pf000000000000000000000000000029', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000029pf000000000000000000000000000087', '2', 'perfEtask.mine', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000088', '20261107000000', '20261107000000', 'sysadmin', 'sysadmin', '1', '', '评分提交与撤回', '2', 'pf000000000000000000000000000029', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000029pf000000000000000000000000000088', '2', 'perfEtask.submit', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000089', '20261107000000', '20261107000000', 'sysadmin', 'sysadmin', '1', '', '管理员退票', '3', 'pf000000000000000000000000000029', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000029pf000000000000000000000000000089', '2', 'perfEtask.return', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000090', '20261107000000', '20261107000000', 'sysadmin', 'sysadmin', '1', '', '评价任务纠错', '10', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000090', '2', 'perfEtask.correct', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000091', '20261107000000', '20261107000000', 'sysadmin', 'sysadmin', '1', '', '护栏强制放行', '11', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000091', '2', 'perfEtask.forcePrereq', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000092', '20261107000000', '20261107000000', 'sysadmin', 'sysadmin', '1', '', '手动重算', '12', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000092', '2', 'perfSheet.recalc', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000093', '20261108000000', '20261108000000', 'sysadmin', 'sysadmin', '1', '', '评价任务查询', '13', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000093', '2', 'perfEtask.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000094', '20261110000000', '20261110000000', 'sysadmin', 'sysadmin', '1', 'F3-3 评分附件型指标上传（D-53 绩效专属通道）', '评分附件上传', '4', 'pf000000000000000000000000000029', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000029pf000000000000000000000000000094', '2', 'perfEtask.upload', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000095', '20261114000000', '20261114000000', 'sysadmin', 'sysadmin', '1', 'F1b 目标确认员工/上级混排菜单（D-68）', '我的绩效', '7', '01a218444d51720992d2da15769e6a2d', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000095', '1', 'perfSheet.confirmMine,perfSheet.selfConfirm,perfSheet.mgrConfirm', 'FRAME', '/system/perfconfirm', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000096', '20261114000000', '20261114000000', 'sysadmin', 'sysadmin', '1', 'F1b 评价确认混排查询与员工知情卡（D-68）', '我的绩效查询', '1', 'pf000000000000000000000000000095', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000095pf000000000000000000000000000096', '2', 'perfSheet.confirmMine', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000097', '20261114000000', '20261114000000', 'sysadmin', 'sysadmin', '1', 'F1b 本人目标确认签字（D-66/D-69）', '本人目标确认', '2', 'pf000000000000000000000000000095', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000095pf000000000000000000000000000097', '2', 'perfSheet.selfConfirm', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000098', '20261114000000', '20261114000000', 'sysadmin', 'sysadmin', '1', 'F1b 上级复核签字（D-69/D-70）', '上级复核确认', '3', 'pf000000000000000000000000000095', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000095pf000000000000000000000000000098', '2', 'perfSheet.mgrConfirm', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000099', '20261115000000', '20261115000000', 'sysadmin', 'sysadmin', '1', 'F4 员工本人考核表过程沟通时间线（属主硬条）', '我的过程沟通查询', '4', 'pf000000000000000000000000000095', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000095pf000000000000000000000000000099', '2', 'perfCheckin.mine', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000100', '20261115000000', '20261115000000', 'sysadmin', 'sysadmin', '1', 'F4 check-in 登记（仅本人考核表，双白名单写门禁）', '过程沟通登记', '5', 'pf000000000000000000000000000095', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000095pf000000000000000000000000000100', '2', 'perfCheckin.add', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000101', '20261115000000', '20261115000000', 'sysadmin', 'sysadmin', '1', 'F4 check-in 修改（创建人硬条）', '过程沟通修改', '6', 'pf000000000000000000000000000095', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000095pf000000000000000000000000000101', '2', 'perfCheckin.edit', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000102', '20261115000000', '20261115000000', 'sysadmin', 'sysadmin', '1', 'F4 check-in 物理删除（创建人硬条，不进审计）', '过程沟通删除', '7', 'pf000000000000000000000000000095', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000095pf000000000000000000000000000102', '2', 'perfCheckin.del', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000103', '20261115000000', '20261115000000', 'sysadmin', 'sysadmin', '1', 'F4 评分窗查看被评人过程沟通（评价人+实名双硬条）', '评分窗过程沟通查看', '5', 'pf000000000000000000000000000029', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000029pf000000000000000000000000000103', '2', 'perfCheckin.view', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000104', '20261115000000', '20261115000000', 'sysadmin', 'sysadmin', '1', 'F4 评分窗查看被评人关键事件（评价人+实名双硬条）', '评分窗关键事件查看', '6', 'pf000000000000000000000000000029', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000029pf000000000000000000000000000104', '2', 'perfKeyevent.view', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000105', '20261115000000', '20261115000000', 'sysadmin', 'sysadmin', '1', 'F4 人员抽屉过程沟通查询（无属主条，点码层拦横向越权）', '过程沟通管理查询', '14', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000105', '2', 'perfCheckin.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000106', '20261115000000', '20261115000000', 'sysadmin', 'sysadmin', '1', 'F4 人员抽屉关键事件查询（无属主条）', '关键事件查询', '15', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000106', '2', 'perfKeyevent.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000107', '20261115000000', '20261115000000', 'sysadmin', 'sysadmin', '1', 'F4 关键事件登记（只追加，KEYEVENT_ADD 审计；v1 不校上级链）', '关键事件登记', '16', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000107', '2', 'perfKeyevent.add', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000108', '20261115000000', '20261115000000', 'sysadmin', 'sysadmin', '1', 'F4 关键事件物理删除（KEYEVENT_DELETE 审计，持点码者均可）', '关键事件删除', '17', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000108', '2', 'perfKeyevent.del', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000109', '20261116000000', '20261116000000', 'sysadmin', 'sysadmin', '1', 'F4 关键事件修改（KEYEVENT_EDIT 双快照审计，校验/门禁同登记）', '关键事件修改', '18', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000109', '2', 'perfKeyevent.edit', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000110', '20261116000000', '20261116000000', 'sysadmin', 'sysadmin', '1', 'F6 数据注册列表/详情查询', '数据注册查询', '1', 'pf000000000000000000000000000027', 'pf000000000000000000000000000001pf000000000000000000000000000027pf000000000000000000000000000110', '2', 'perfDataRegister.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000111', '20261116000000', '20261116000000', 'sysadmin', 'sysadmin', '1', 'F6 数据注册新建（含 Excel 导入端点复用此码）', '数据注册新建', '2', 'pf000000000000000000000000000027', 'pf000000000000000000000000000001pf000000000000000000000000000027pf000000000000000000000000000111', '2', 'perfDataRegister.add', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000112', '20261116000000', '20261116000000', 'sysadmin', 'sysadmin', '1', 'F6 数据注册修改（四写路径之一，写后精准撕缓存）', '数据注册修改', '3', 'pf000000000000000000000000000027', 'pf000000000000000000000000000001pf000000000000000000000000000027pf000000000000000000000000000112', '2', 'perfDataRegister.edit', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000113', '20261116000000', '20261116000000', 'sysadmin', 'sysadmin', '1', 'F6 数据注册删除（其池行随保留期清理一并物理删）', '数据注册删除', '4', 'pf000000000000000000000000000027', 'pf000000000000000000000000000001pf000000000000000000000000000027pf000000000000000000000000000113', '2', 'perfDataRegister.del', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000114', '20261116000000', '20261116000000', 'sysadmin', 'sysadmin', '1', 'F6 池数据作废（1→9 软删留痕，REGDATA_VALUE_CANCEL 审计）', '池数据作废', '5', 'pf000000000000000000000000000027', 'pf000000000000000000000000000001pf000000000000000000000000000027pf000000000000000000000000000114', '2', 'perfDataRegister.delValue', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000115', '20261116000000', '20261116000000', 'sysadmin', 'sysadmin', '1', 'F6 推送批次日志查询（三入口批次台账）', '推送批次查询', '6', 'pf000000000000000000000000000027', 'pf000000000000000000000000000001pf000000000000000000000000000027pf000000000000000000000000000115', '2', 'perfDataBatch.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000116', '20261116000000', '20261116000000', 'sysadmin', 'sysadmin', '1', 'F6 考核表重新采集（破冻结→重取池值→重算，SCORE_REFETCH 审计；F6-5 端点交付）', '考核表重新采集', '19', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000116', '2', 'perfSheet.refetch', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000117', '20261119000000', '20261119000000', 'sysadmin', 'sysadmin', '1', 'F7 共评组共填视图（GET /api/perfshared/{etaskId}/view，2/4 态只读可达）', '共评填写查看', '7', 'pf000000000000000000000000000029', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000029pf000000000000000000000000000117', '2', 'perfShared.mine', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000118', '20261119000000', '20261119000000', 'sysadmin', 'sysadmin', '1', 'F7 共评组共填保存（POST /api/perfshared/{etaskId}/save，覆盖保存不改任务态）', '共评填写保存', '8', 'pf000000000000000000000000000029', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000029pf000000000000000000000000000118', '2', 'perfShared.save', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000119', '20261119000000', '20261119000000', 'sysadmin', 'sysadmin', '1', 'F7 共评组管理员只读视图（GET /api/perfshared/{etaskId}/admin-view）', '共评管理员查看', '20', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000119', '2', 'perfShared.adminView', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000120', '20261119000000', '20261119000000', 'sysadmin', 'sysadmin', '1', 'F7 共评组共填提交（POST /api/perfshared/{etaskId}/submit，保存+合并态校验+个人自锁）', '共评填写提交', '9', 'pf000000000000000000000000000029', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000029pf000000000000000000000000000120', '2', 'perfShared.submit', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000121', '20261121000000', '20261121000000', 'sysadmin', 'sysadmin', '1', 'P5-R1b 评价收口护栏查询', '评价收口护栏', '19', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000121', '2', 'perfCalibration.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000122', '20261121000000', '20261121000000', 'sysadmin', 'sysadmin', '1', 'P5-R1b 评价收口生成正式基线', '评价收口', '20', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000122', '2', 'perfCalibration.edit', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000123', '20261122000000', '20261122000000', 'sysadmin', 'sysadmin', '1', 'P5-R1c 完成校准并锁直接校准', '完成校准', '21', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000123', '2', 'perfCalibration.complete', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000124', '20261123000000', '20261123000000', 'sysadmin', 'sysadmin', '1', 'P5-R2 开始公示与对外名单管理（仅管理员，不授 ROLE-EMP）', '公示管理', '22', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000124', '2', 'perfPublic.manage', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000125', '20261125000000', '20261125000000', 'sysadmin', 'sysadmin', '1', 'P5-R4a 正式发布（四闸锁内重查，周期 6→7 结果定格；不授 ROLE-EMP）', '正式发布', '23', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000125', '2', 'perfCycle.publish', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000126', '20261123000000', '20261123000000', 'sysadmin', 'sysadmin', '1', 'P5-R2c 本人完整结果与算分依据（CSTATE=6/7+OBJKEY 硬条）', '我的考核结果', '8', 'pf000000000000000000000000000095', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000095pf000000000000000000000000000126', '2', 'perfResult.mine', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000127', '20261123000000', '20261123000000', 'sysadmin', 'sysadmin', '1', 'P5-R2 绩效公示独立菜单：跨周期筛选、公示开始时间倒序、花名册成员可读', '绩效公示', '8', '01a218444d51720992d2da15769e6a2d', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000127', '1', 'perfPublic.view', 'FRAME', '/system/perfpublic', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000128', '20261123000000', '20261123000000', 'sysadmin', 'sysadmin', '1', 'P5-R3a 本人申诉提单/撤回/列表详情与证据上传（D1~D5）', '我的申诉', '9', 'pf000000000000000000000000000095', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000095pf000000000000000000000000000128', '2', 'perfAppeal.mine', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000129', '20261123000000', '20261215094742', 'sysadmin', 'sysadmin', '1', 'P5-R3 申诉受理总台（不授 ROLE-EMP；仅受理角色显式勾选）', '申诉受理', '9', '01a218444d51720992d2da15769e6a2d', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000129', '1', 'perfAppeal.receive,perfcycle.query', 'FRAME', '/system/perfappealreceipt', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000130', '20261123000000', '20261123000000', 'sysadmin', 'sysadmin', '1', 'P5-R3 申诉分派/改派（受理台子按钮，不授 ROLE-EMP）', '申诉分派', '1', 'pf000000000000000000000000000129', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000129pf000000000000000000000000000130', '2', 'perfAppeal.assign', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000131', '20261123000000', '20261215094747', 'sysadmin', 'sysadmin', '1', 'P5-R3 申诉处理菜单与全部处理写口（含草稿/预览/退回/办结/附件上传；仅实际处理角色）', '申诉处理', '10', '01a218444d51720992d2da15769e6a2d', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000131', '1', 'perfAppeal.handle,perfcycle.query', 'FRAME', '/system/perfappealtask', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000132', '20261123000000', '20261123000000', 'sysadmin', 'sysadmin', '1', 'P5-R3 受理台单笔作废（1/2/3态，原因必填；不授 ROLE-EMP）', '申诉作废', '2', 'pf000000000000000000000000000129', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000129pf000000000000000000000000000132', '2', 'perfAppeal.void', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000133', '20261124000000', '20261124000000', 'sysadmin', 'sysadmin', '1', 'P5-R3b 受理台物理删除（仅 1/5 态，级联日志/快照块/附件归属，不可恢复；不授 ROLE-EMP）', '申诉物理删除', '3', 'pf000000000000000000000000000129', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000129pf000000000000000000000000000133', '2', 'perfAppeal.purge', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000134', '20261125000000', '20261125000000', 'sysadmin', 'sysadmin', '1', 'P5-R4 结果规则执行记录查询（命中/派发台账，跨周期筛选；不授 ROLE-EMP）', '结果执行', '24', 'pf000000000000000000000000000001', 'pf000000000000000000000000000001pf000000000000000000000000000134', '1', 'perfRrule.runQuery', 'FRAME', '/system/perfrrun', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000135', '20261125000000', '20261125000000', 'sysadmin', 'sysadmin', '1', 'P5-R4c 结果事件手工重试（仅待人工记录，三段事务；不授 ROLE-EMP）', '结果事件重试', '1', 'pf000000000000000000000000000134', 'pf000000000000000000000000000001pf000000000000000000000000000134pf000000000000000000000000000135', '2', 'perfRrule.runRetry', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000136', '20261125000000', '20261215094749', 'sysadmin', 'sysadmin', '1', 'P6-8 点评面谈统一参与入口；无管理员全量视角，136/137均须记录身份，点评人办理、被点评人只读', '点评面谈', '11', '01a218444d51720992d2da15769e6a2d', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000136', '1', 'perfInterview.manage,perfcycle.query', 'FRAME', '/system/perfinterview', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000137', '20261125000000', '20261125000000', 'sysadmin', 'sysadmin', '1', 'P5-R4d 我的面谈（本人记录查看与本人签字，OBJKEY 属主硬条；授 ROLE-EMP）', '参与办理', '1', 'pf000000000000000000000000000136', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000136pf000000000000000000000000000137', '2', 'perfInterview.mine', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000138', '20261125000000', '20261125000000', 'sysadmin', 'sysadmin', '1', 'P5-R4e 强制发布（只越过公示/申诉双期限；零未办结与结果完整仍硬拦截；原因必填）', '强制发布', '24', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000138', '2', 'perfCycle.forcePublish', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000139', '20261126000000', '20261126000000', 'sysadmin', 'sysadmin', '1', '考核项目发布/撤回（发布=强制校验通过；撤回仅拦新周期，不影响在跑周期）', '考核项目发布撤回', '32', 'pf000000000000000000000000000026', 'pf000000000000000000000000000001pf000000000000000000000000000026pf000000000000000000000000000139', '2', 'perfProject.publish', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000140', '20261128000000', '20261215101033', 'sysadmin', 'sysadmin', '1', '人才盘点一级菜单（P6-1，挂绩效管理组）', '人才盘点', '6', 'pf000000000000000000000000000001', 'pf000000000000000000000000000001pf000000000000000000000000000140', '1', 'perftreview*', 'FRAME', '/system/perftreview', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000141', '20261128000000', '20261128000000', 'sysadmin', 'sysadmin', '1', '人才盘点查看（列表/矩阵/详情/留痕流水/周期下拉）', '人才盘点查看', '1', 'pf000000000000000000000000000140', 'pf000000000000000000000000000001pf000000000000000000000000000140pf000000000000000000000000000141', '2', 'perftreview.query', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000142', '20261128000000', '20261128000000', 'sysadmin', 'sysadmin', '1', '人才盘点建档配置（建档/轴配置/作废/生成/重算/复制）', '人才盘点建档配置', '2', 'pf000000000000000000000000000140', 'pf000000000000000000000000000001pf000000000000000000000000000140pf000000000000000000000000000142', '2', 'perftreview.edit', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000143', '20261128000000', '20261128000000', 'sysadmin', 'sysadmin', '1', '人才盘点校准（拖动挪格/手动安置/一键恢复/贴标签）', '人才盘点校准', '4', 'pf000000000000000000000000000140', 'pf000000000000000000000000000001pf000000000000000000000000000140pf000000000000000000000000000143', '2', 'perftreview.calibrate', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000144', '20261128000000', '20261128000000', 'sysadmin', 'sysadmin', '1', '人才盘点名单管理（圈人/周期导入/移出/名单修订）', '人才盘点名单管理', '3', 'pf000000000000000000000000000140', 'pf000000000000000000000000000001pf000000000000000000000000000140pf000000000000000000000000000144', '2', 'perftreview.member', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000145', '20261128000000', '20261128000000', 'sysadmin', 'sysadmin', '1', '人才盘点定稿与退回（定稿锁定只读、退回修订不解锁名单）', '人才盘点定稿', '5', 'pf000000000000000000000000000140', 'pf000000000000000000000000000001pf000000000000000000000000000140pf000000000000000000000000000145', '2', 'perftreview.finalize', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000146', '20261128000000', '20261128000000', 'sysadmin', 'sysadmin', '1', '人才盘点结果依据钻取只读（限项目绑定周期与在名单成员）', '人才盘点结果钻取', '6', 'pf000000000000000000000000000140', 'pf000000000000000000000000000001pf000000000000000000000000000140pf000000000000000000000000000146', '2', 'perftreview.drill', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000147', '20261129000000', '20261129000000', 'sysadmin', 'sysadmin', '1', '查看已发布周期的绩效分析报表；周期查询权限不自动放开，本权限独立授权', '查看报表', '25', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000147', '2', 'perfAnalysis.view', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000148', '20261130000000', '20261130000000', 'sysadmin', 'sysadmin', '1', '已发布周期不可逆归档：完整离盘并校验后清理在线过程数据；不包含查看报表权限', '周期归档', '30', 'pf000000000000000000000000000028', 'pf000000000000000000000000000001pf000000000000000000000000000028pf000000000000000000000000000148', '2', 'perfCycle.archive', 'FRAME', '', null);
INSERT INTO `farm2_auth_actions` VALUES ('pf000000000000000000000000000149', '20261201000000', '20261201000000', 'sysadmin', 'sysadmin', '1', '本人历次考核结果序列（CSTATE=6/7+OBJKEY 硬条，含已归档周期，结果窗折线图）', '我的考核结果走势', '9', 'pf000000000000000000000000000095', '01a218444d51720992d2da15769e6a2dpf000000000000000000000000000095pf000000000000000000000000000149', '2', 'perfResult.history', 'FRAME', '', null);

-- 导出  表 spl_trunk.farm2_auth_dataperm 结构
CREATE TABLE IF NOT EXISTS `farm2_auth_dataperm` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `APPID` varchar(32) NOT NULL,
  `APPTITLE` varchar(1024) NOT NULL,
  `APPMODEL` varchar(32) NOT NULL,
  `PERMMODEL` varchar(32) NOT NULL,
  `OBJKEY` varchar(64) NOT NULL,
  `OBJMODEL` varchar(64) NOT NULL,
  PRIMARY KEY (`ID`),
  KEY `idx_skc_perm_obj_model` (`OBJKEY`,`PERMMODEL`,`APPMODEL`),
  KEY `idx_skc_perm_appid_appmodel_permmodel` (`APPID`,`APPMODEL`,`PERMMODEL`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.farm2_auth_dataperm 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `farm2_auth_dataperm` DISABLE KEYS */;
/*!40000 ALTER TABLE `farm2_auth_dataperm` ENABLE KEYS */;

-- 导出  表 spl_trunk.farm2_auth_dicentity 结构
CREATE TABLE IF NOT EXISTS `farm2_auth_dicentity` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(256) NOT NULL,
  `KEYID` varchar(256) DEFAULT NULL,
  `TYPE` varchar(2) NOT NULL COMMENT '1序列',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_dicentity_keyid` (`KEYID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.farm2_auth_dicentity 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `farm2_auth_dicentity` DISABLE KEYS */;
/*!40000 ALTER TABLE `farm2_auth_dicentity` ENABLE KEYS */;

-- 导出  表 spl_trunk.farm2_auth_dictype 结构
CREATE TABLE IF NOT EXISTS `farm2_auth_dictype` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(256) NOT NULL,
  `KEYID` varchar(256) DEFAULT NULL,
  `SORTCODE` int(11) NOT NULL,
  `ENTITYID` varchar(32) NOT NULL,
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_dictype_entity_key` (`ENTITYID`,`KEYID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.farm2_auth_dictype 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `farm2_auth_dictype` DISABLE KEYS */;
/*!40000 ALTER TABLE `farm2_auth_dictype` ENABLE KEYS */;

-- 导出  表 spl_trunk.farm2_auth_eventlog 结构
CREATE TABLE IF NOT EXISTS `farm2_auth_eventlog` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ACTIONTYPE` varchar(128) NOT NULL,
  `OBJTYPE` varchar(128) NOT NULL,
  `OBJID` varchar(128) DEFAULT NULL,
  `USERIP` varchar(32) DEFAULT NULL,
  `USERKEY` varchar(64) DEFAULT NULL,
  `NOTE` varchar(256) DEFAULT NULL,
  `OUSERKEY` varchar(64) DEFAULT NULL,
  `SUBJECT` varchar(128) DEFAULT NULL,
  `RECEIVERCOUNT` int(11) DEFAULT NULL COMMENT '计划通知人数（事件携带名单 size，不含具体人；无名单为 NULL）',
  PRIMARY KEY (`ID`),
  KEY `idx_elog_time_act_obj` (`CTIME`,`ACTIONTYPE`,`OBJTYPE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.farm2_auth_eventlog 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `farm2_auth_eventlog` DISABLE KEYS */;
/*!40000 ALTER TABLE `farm2_auth_eventlog` ENABLE KEYS */;

-- 导出  表 spl_trunk.farm2_auth_eventlog_meta 结构
CREATE TABLE IF NOT EXISTS `farm2_auth_eventlog_meta` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `CONTENT` varchar(2000) DEFAULT NULL,
  `PARAMS` text,
  PRIMARY KEY (`ID`),
  KEY `idx_farm2_auth_eventlog_meta_ctime` (`CTIME`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.farm2_auth_eventlog_meta 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `farm2_auth_eventlog_meta` DISABLE KEYS */;
/*!40000 ALTER TABLE `farm2_auth_eventlog_meta` ENABLE KEYS */;

-- 导出  表 spl_trunk.farm2_auth_eventstats 结构
CREATE TABLE IF NOT EXISTS `farm2_auth_eventstats` (
  `ID` varchar(32) NOT NULL,
  `ACTIONTYPE` varchar(128) NOT NULL,
  `OBJTYPE` varchar(128) NOT NULL,
  `YMD` varchar(8) NOT NULL,
  `YM` varchar(6) NOT NULL,
  `Y` varchar(4) NOT NULL,
  `EVENTCOUNT` int(11) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  PRIMARY KEY (`ID`),
  KEY `IDX_DIM_YMD` (`ACTIONTYPE`,`OBJTYPE`,`YMD`),
  KEY `IDX_DIM_YM` (`ACTIONTYPE`,`OBJTYPE`,`YM`),
  KEY `IDX_DIM_Y` (`ACTIONTYPE`,`OBJTYPE`,`Y`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.farm2_auth_eventstats 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `farm2_auth_eventstats` DISABLE KEYS */;
/*!40000 ALTER TABLE `farm2_auth_eventstats` ENABLE KEYS */;

-- 导出  表 spl_trunk.farm2_auth_parameter 结构
CREATE TABLE IF NOT EXISTS `farm2_auth_parameter` (
  `ID` varchar(32) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(256) NOT NULL,
  `PKEY` varchar(64) NOT NULL,
  `PVALUE` varchar(2048) NOT NULL,
  `DESCRIBES` varchar(2048) DEFAULT NULL,
  `GNAME` varchar(64) DEFAULT NULL,
  `GKEY` varchar(64) DEFAULT NULL,
  `VTYPE` varchar(1) NOT NULL COMMENT ' 文本：1 ,枚举：2,布尔',
  `VERSION` varchar(64) DEFAULT NULL,
  `USERABLE` varchar(1) NOT NULL COMMENT '0否，1是',
  `SOURCETYPE` varchar(1) NOT NULL COMMENT '1XML，2自定义',
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.farm2_auth_parameter 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `farm2_auth_parameter` DISABLE KEYS */;
/*!40000 ALTER TABLE `farm2_auth_parameter` ENABLE KEYS */;

-- 导出  表 spl_trunk.farm2_auth_role 结构
CREATE TABLE IF NOT EXISTS `farm2_auth_role` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(256) NOT NULL,
  `KEYID` varchar(256) DEFAULT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.farm2_auth_role 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `farm2_auth_role` DISABLE KEYS */;
/*!40000 ALTER TABLE `farm2_auth_role` ENABLE KEYS */;

-- 导出  表 spl_trunk.farm2_auth_roleaction 结构
CREATE TABLE IF NOT EXISTS `farm2_auth_roleaction` (
  `ID` varchar(32) NOT NULL,
  `ACTIONSID` varchar(32) NOT NULL,
  `ROLEID` varchar(32) NOT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.farm2_auth_roleaction 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `farm2_auth_roleaction` DISABLE KEYS */;
/*!40000 ALTER TABLE `farm2_auth_roleaction` ENABLE KEYS */;

-- 导出  表 spl_trunk.farm2_auth_rolepara 结构
CREATE TABLE IF NOT EXISTS `farm2_auth_rolepara` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(256) NOT NULL,
  `PKEY` varchar(64) NOT NULL,
  `PVALUE` varchar(2048) NOT NULL,
  `ROLEID` varchar(32) NOT NULL,
  `ROLEKEY` varchar(256) NOT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.farm2_auth_rolepara 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `farm2_auth_rolepara` DISABLE KEYS */;
/*!40000 ALTER TABLE `farm2_auth_rolepara` ENABLE KEYS */;

-- 导出  表 spl_trunk.farm2_auth_role_rtype 结构
CREATE TABLE IF NOT EXISTS `farm2_auth_role_rtype` (
  `ID` varchar(32) NOT NULL,
  `ROLEID` varchar(32) NOT NULL,
  `RTYPEID` varchar(32) NOT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.farm2_auth_role_rtype 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `farm2_auth_role_rtype` DISABLE KEYS */;
/*!40000 ALTER TABLE `farm2_auth_role_rtype` ENABLE KEYS */;

-- 导出  表 spl_trunk.farm2_auth_rtype 结构
CREATE TABLE IF NOT EXISTS `farm2_auth_rtype` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(256) NOT NULL,
  `SORTCODE` int(11) NOT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.farm2_auth_rtype 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `farm2_auth_rtype` DISABLE KEYS */;
/*!40000 ALTER TABLE `farm2_auth_rtype` ENABLE KEYS */;

-- 导出  表 spl_trunk.farm2_auth_userrole 结构
CREATE TABLE IF NOT EXISTS `farm2_auth_userrole` (
  `ID` varchar(32) NOT NULL,
  `USERKEY` varchar(64) NOT NULL,
  `ROLEID` varchar(32) NOT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.farm2_auth_userrole 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `farm2_auth_userrole` DISABLE KEYS */;
/*!40000 ALTER TABLE `farm2_auth_userrole` ENABLE KEYS */;

-- 导出  表 spl_trunk.farm2_dashboard_snapshot 结构
CREATE TABLE IF NOT EXISTS `farm2_dashboard_snapshot` (
  `ID` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `STATDATE` varchar(8) COLLATE utf8mb4_unicode_ci NOT NULL,
  `MODULE` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `METRIC` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `DIMKEY` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `DIMVAL` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL,
  `NUMVAL` bigint(20) DEFAULT NULL,
  `DECVAL` decimal(18,2) DEFAULT NULL,
  `CTIME` varchar(14) COLLATE utf8mb4_unicode_ci NOT NULL,
  `NOTE` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_snap` (`STATDATE`,`MODULE`,`METRIC`,`DIMKEY`,`DIMVAL`),
  KEY `idx_snap_module` (`MODULE`,`STATDATE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 正在导出表  spl_trunk.farm2_dashboard_snapshot 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `farm2_dashboard_snapshot` DISABLE KEYS */;
/*!40000 ALTER TABLE `farm2_dashboard_snapshot` ENABLE KEYS */;

-- 导出  表 spl_trunk.farm2_llm_client 结构
CREATE TABLE IF NOT EXISTS `farm2_llm_client` (
  `ID` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `ETIME` varchar(14) NOT NULL,
  `NAME` varchar(256) NOT NULL,
  `IMPLCLASS` varchar(512) NOT NULL,
  `APIKEY` varchar(512) DEFAULT NULL,
  `BASEURL` varchar(512) NOT NULL,
  `MODELKEY` varchar(512) NOT NULL,
  `TOKENSIZE` int(11) NOT NULL,
  `PROXYIP` varchar(64) DEFAULT NULL,
  `PROXYPORT` int(11) DEFAULT NULL,
  `FUNCKEY` varchar(64) DEFAULT NULL,
  `MODELLEVEL` int(11) DEFAULT NULL,
  `DIMENSIONS` int(11) DEFAULT NULL,
  `ENFORMAT` varchar(64) DEFAULT NULL,
  `APPKEYS` varchar(512) NOT NULL,
  `TITLE` varchar(512) NOT NULL,
  `THINKABLE` varchar(1) DEFAULT NULL,
  `TOOLABLE` varchar(1) NOT NULL DEFAULT '0' COMMENT '支持工具调用：1支持/0不支持',
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.farm2_llm_client 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `farm2_llm_client` DISABLE KEYS */;
/*!40000 ALTER TABLE `farm2_llm_client` ENABLE KEYS */;

-- 导出  表 spl_trunk.farm2_llm_client_role 结构
CREATE TABLE IF NOT EXISTS `farm2_llm_client_role` (
  `ID` varchar(32) NOT NULL,
  `ROLEKEY` varchar(32) NOT NULL,
  `ROLENAME` varchar(32) NOT NULL,
  `CLIENTID` varchar(32) NOT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.farm2_llm_client_role 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `farm2_llm_client_role` DISABLE KEYS */;
/*!40000 ALTER TABLE `farm2_llm_client_role` ENABLE KEYS */;

-- 导出  表 spl_trunk.farm2_local_contacts 结构
CREATE TABLE IF NOT EXISTS `farm2_local_contacts` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `SRCKEY` varchar(64) NOT NULL DEFAULT 'NONE' COMMENT '来源：NONE=手工登记、FLW:实例ID=流程动作创建',
  `LOGINNAME` varchar(64) NOT NULL,
  `MODEL` varchar(20) NOT NULL COMMENT 'TELEPHONE座机/MOBILE手机/EMAIL邮箱/QQ/WECHAT微信/DINGTALK钉钉',
  `ISPRIMARY` varchar(2) NOT NULL DEFAULT '0' COMMENT '是否首选：1是、0否（同登录名同类型至多一个首选）',
  `CONTACT` varchar(512) NOT NULL,
  PRIMARY KEY (`ID`),
  KEY `idx_local_contacts_user` (`LOGINNAME`,`STATE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.farm2_local_contacts 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `farm2_local_contacts` DISABLE KEYS */;
/*!40000 ALTER TABLE `farm2_local_contacts` ENABLE KEYS */;

-- 导出  表 spl_trunk.farm2_local_org 结构
CREATE TABLE IF NOT EXISTS `farm2_local_org` (
  `ID` varchar(32) NOT NULL,
  `NAME` varchar(64) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `SORTCODE` int(11) NOT NULL,
  `PARENTID` varchar(32) NOT NULL,
  `TREECODE` varchar(512) NOT NULL,
  `CODE` varchar(128) NOT NULL,
  `SOURCE` varchar(128) DEFAULT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.farm2_local_org 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `farm2_local_org` DISABLE KEYS */;
/*!40000 ALTER TABLE `farm2_local_org` ENABLE KEYS */;

-- 导出  表 spl_trunk.farm2_local_outer 结构
CREATE TABLE IF NOT EXISTS `farm2_local_outer` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `SOURCE` varchar(128) NOT NULL COMMENT 'WECOM/DINGTALK/FEISHU',
  `EXUSERID` varchar(128) NOT NULL,
  `EXDEPTID` varchar(128) DEFAULT NULL COMMENT '(冗余,记录主部门)',
  `LOGINNAME` varchar(64) DEFAULT NULL COMMENT '(空=未绑定)',
  `EXNAME` varchar(64) DEFAULT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.farm2_local_outer 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `farm2_local_outer` DISABLE KEYS */;
/*!40000 ALTER TABLE `farm2_local_outer` ENABLE KEYS */;

-- 导出  表 spl_trunk.farm2_local_user 结构
CREATE TABLE IF NOT EXISTS `farm2_local_user` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `PASSWORD` varchar(256) NOT NULL,
  `ENCODE` varchar(32) NOT NULL,
  `TYPE` varchar(32) NOT NULL COMMENT '1:系统用户3超级用户9接口用户',
  `LOGINNAME` varchar(64) DEFAULT NULL,
  `NAME` varchar(32) NOT NULL,
  `LOGINTIME` varchar(14) DEFAULT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `ORGID` varchar(32) DEFAULT NULL,
  `PHOTOID` varchar(32) NOT NULL,
  `IPS` varchar(256) DEFAULT NULL,
  `PWDTIME` varchar(14) DEFAULT NULL,
  PRIMARY KEY (`ID`),
  UNIQUE KEY `UK_LOCAL_USER_LOGINNAME` (`LOGINNAME`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.farm2_local_user 的数据：~1 rows (大约)
/*!40000 ALTER TABLE `farm2_local_user` DISABLE KEYS */;
INSERT INTO `farm2_local_user` (`ID`, `CTIME`, `ETIME`, `CUSERKEY`, `EUSERKEY`, `PASSWORD`, `ENCODE`, `TYPE`, `LOGINNAME`, `NAME`, `LOGINTIME`, `STATE`, `NOTE`, `ORGID`, `PHOTOID`, `IPS`, `PWDTIME`) VALUES
	('sysadmin-id', '20250101010101', '20261205211932', 'sysadmin', 'sysadmin', 'tKXWfKwvSTc5d469efddaa45bcacf591f31e75cb100758ab8ffa36e0998742aecc720522a0', 'FARM2', '3', 'sysadmin', '系统管理员', '20261205211909', '1', NULL, '01a14d743cf879d19d5b8cbb9bd94a9e', '15', '', '');
/*!40000 ALTER TABLE `farm2_local_user` ENABLE KEYS */;

-- 导出  表 spl_trunk.farm2_resource_doc 结构
CREATE TABLE IF NOT EXISTS `farm2_resource_doc` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(256) NOT NULL,
  `APPID` varchar(32) DEFAULT NULL,
  `APPMODEL` varchar(32) NOT NULL,
  `FILEID` varchar(32) NOT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.farm2_resource_doc 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `farm2_resource_doc` DISABLE KEYS */;
/*!40000 ALTER TABLE `farm2_resource_doc` ENABLE KEYS */;

-- 导出  表 spl_trunk.farm2_resource_docfile 结构
CREATE TABLE IF NOT EXISTS `farm2_resource_docfile` (
  `ID` varchar(32) NOT NULL,
  `FILEID` varchar(32) NOT NULL,
  `TYPE` varchar(32) NOT NULL,
  `EXNAME` varchar(32) NOT NULL,
  `MARK` varchar(256) DEFAULT NULL,
  `DOCID` varchar(32) DEFAULT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(32) NOT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.farm2_resource_docfile 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `farm2_resource_docfile` DISABLE KEYS */;
/*!40000 ALTER TABLE `farm2_resource_docfile` ENABLE KEYS */;

-- 导出  表 spl_trunk.farm2_resource_file 结构
CREATE TABLE IF NOT EXISTS `farm2_resource_file` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `EXNAME` varchar(32) NOT NULL,
  `RELATIVEPATH` varchar(1024) NOT NULL,
  `FILENAME` varchar(128) NOT NULL,
  `TITLE` varchar(256) NOT NULL,
  `FILESIZE` bigint(20) DEFAULT NULL,
  `RESOURCEKEY` varchar(32) NOT NULL COMMENT '对应BASE目录',
  `APPID` varchar(128) DEFAULT NULL COMMENT '对应外部ID',
  `VFILEID` varchar(32) DEFAULT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.farm2_resource_file 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `farm2_resource_file` DISABLE KEYS */;
/*!40000 ALTER TABLE `farm2_resource_file` ENABLE KEYS */;

-- 导出  表 spl_trunk.farm2_resource_file_registe 结构
CREATE TABLE IF NOT EXISTS `farm2_resource_file_registe` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `APPID` varchar(32) NOT NULL,
  `TYPE` varchar(32) NOT NULL,
  `FILEID` varchar(32) NOT NULL,
  `NOTE` varchar(256) DEFAULT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.farm2_resource_file_registe 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `farm2_resource_file_registe` DISABLE KEYS */;
/*!40000 ALTER TABLE `farm2_resource_file_registe` ENABLE KEYS */;

-- 导出  表 spl_trunk.flow_ai_snapshot 结构
CREATE TABLE IF NOT EXISTS `flow_ai_snapshot` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1有效、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `INSTANCEID` varchar(32) NOT NULL COMMENT '所属流程实例 flow_instance.ID',
  `NODEID` varchar(64) NOT NULL COMMENT 'AI 节点图内 ID',
  `RUNSEQ` int(11) NOT NULL COMMENT '同实例同节点第几次执行（从 1）',
  `SUCCESS` varchar(1) NOT NULL COMMENT '1成功、0失败',
  `SNAPSHOT` mediumtext COMMENT 'AI 执行快照 JSON：配置/实际提示词/原始返回/提取结果/修复级别/失败原因',
  PRIMARY KEY (`ID`),
  KEY `idx_flow_ai_snapshot_instance` (`INSTANCEID`,`NODEID`,`RUNSEQ`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.flow_ai_snapshot 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `flow_ai_snapshot` DISABLE KEYS */;
/*!40000 ALTER TABLE `flow_ai_snapshot` ENABLE KEYS */;

-- 导出  表 spl_trunk.flow_biztype 结构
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
  `SORTCODE` int(11) NOT NULL DEFAULT '0' COMMENT '排序号（位次制，作用域=全表，1 起连续）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_flow_biztype_typekey` (`TYPEKEY`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.flow_biztype 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `flow_biztype` DISABLE KEYS */;
/*!40000 ALTER TABLE `flow_biztype` ENABLE KEYS */;

-- 导出  表 spl_trunk.flow_branch 结构
CREATE TABLE IF NOT EXISTS `flow_branch` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '0进行中、1已到达join、9作废',
  `NOTE` varchar(512) DEFAULT NULL,
  `INSTANCEID` varchar(32) NOT NULL COMMENT '所属流程实例 flow_instance.ID',
  `SPLITNODEID` varchar(64) NOT NULL COMMENT 'fork节点ID（实线出边源，溯源）',
  `EDGEID` varchar(200) NOT NULL COMMENT '激活的实线边ID（=三表BRANCHEDGE支路标识）',
  `JOINNODEID` varchar(64) NOT NULL COMMENT '汇聚节点ID（等待计数键）',
  `CURRENTNODEID` varchar(64) DEFAULT 'NONE' COMMENT '支路游标：支路当前停驻节点',
  PRIMARY KEY (`ID`),
  KEY `idx_flow_branch_join` (`INSTANCEID`,`JOINNODEID`,`STATE`),
  KEY `idx_flow_branch_edge` (`INSTANCEID`,`EDGEID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.flow_branch 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `flow_branch` DISABLE KEYS */;
/*!40000 ALTER TABLE `flow_branch` ENABLE KEYS */;

-- 导出  表 spl_trunk.flow_category 结构
CREATE TABLE IF NOT EXISTS `flow_category` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1有效、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(128) NOT NULL COMMENT '分类名称',
  `PARENTID` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '父分类 ID，顶级填 NONE',
  `TREECODE` varchar(512) DEFAULT NULL COMMENT '树路径码（祖先ID链+自身ID）',
  `SORTCODE` int(11) NOT NULL DEFAULT '1' COMMENT '同级排序',
  PRIMARY KEY (`ID`),
  KEY `idx_flow_category_parent` (`PARENTID`,`STATE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.flow_category 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `flow_category` DISABLE KEYS */;
/*!40000 ALTER TABLE `flow_category` ENABLE KEYS */;

-- 导出  表 spl_trunk.flow_define 结构
CREATE TABLE IF NOT EXISTS `flow_define` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1启用、0停用（不影响在途实例）、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(128) NOT NULL COMMENT '流程名称',
  `FLOWKEY` varchar(64) NOT NULL COMMENT '流程标识（业务按 FLOWKEY 发起，如 HR_TRANSFER_APPLY），全局唯一',
  `SCOPETYPE` varchar(2) NOT NULL DEFAULT '0' COMMENT '发起范围：0全体、1角色、2HR岗位',
  `SCOPEKEYS` varchar(2048) DEFAULT NULL COMMENT '发起范围目标（JSON 数组：角色 key 或 HR 岗位 id）',
  `EMPSTATUS` varchar(32) DEFAULT NULL COMMENT '发起资格-任职状态码逗号串（0未入职/1试用/2正式/3离职/4退休；空=不限制），与SCOPETYPE范围是与关系',
  `TITLETPL` varchar(256) DEFAULT NULL COMMENT '实例标题模板（占位符取上下文，如 {sys.starterName}的请假申请-{days}天）',
  `CATEGORYID` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '所属分类 flow_category.ID，无关联填 NONE',
  `ICON` varchar(64) DEFAULT NULL COMMENT 'Element Plus 图标组件名（PascalCase，如 Promotion），空=前端按名称启发式',
  `PORTALTYPES` varchar(128) DEFAULT NULL COMMENT '业务分组标识逗号串（flow_biztype.TYPEKEY，FIND_IN_SET 匹配），空=普通流程',
  `STARTINTRO` varchar(2) NOT NULL DEFAULT '0' COMMENT '发起前展示介绍页：1展示/0不展示',
  `SORTCODE` int(11) NOT NULL DEFAULT '0' COMMENT '排序号（发起中心/快捷发起同分类组内升序，越小越靠前）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_flow_define_flowkey` (`FLOWKEY`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.flow_define 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `flow_define` DISABLE KEYS */;
/*!40000 ALTER TABLE `flow_define` ENABLE KEYS */;

-- 导出  表 spl_trunk.flow_instance 结构
CREATE TABLE IF NOT EXISTS `flow_instance` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1运行、2完成、3驳回终止、4取消、5异常',
  `NOTE` varchar(512) DEFAULT NULL,
  `VERSIONID` varchar(32) NOT NULL COMMENT '锚定的发布版本快照 flow_version.ID',
  `FLOWKEY` varchar(64) NOT NULL COMMENT '流程标识冗余（按 KEY 过滤实例）',
  `TITLE` varchar(256) DEFAULT NULL COMMENT '实例标题（启动时按 TITLETPL 渲染落库）',
  `STARTERKEY` varchar(32) NOT NULL COMMENT '发起人 userkey',
  `CURRENTNODEID` varchar(64) DEFAULT NULL COMMENT '当前节点（运行中）',
  `BIZTYPE` varchar(32) DEFAULT NULL COMMENT '业务类型（弱关联展示冗余，不设外键）',
  `BIZID` varchar(32) DEFAULT NULL COMMENT '业务单据 id（弱关联展示冗余，不设外键）',
  `ENDTIME` varchar(14) DEFAULT NULL COMMENT '办结时间',
  `RESULTTEXT` varchar(1024) DEFAULT NULL COMMENT '结果模板渲染文本快照',
  `DEBUG` varchar(2) NOT NULL DEFAULT '0' COMMENT '0正常、1调试（二期干跑调试预留）',
  PRIMARY KEY (`ID`),
  KEY `idx_flow_instance_starter` (`STARTERKEY`,`STATE`),
  KEY `idx_flow_instance_flowkey` (`FLOWKEY`,`STATE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.flow_instance 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `flow_instance` DISABLE KEYS */;
/*!40000 ALTER TABLE `flow_instance` ENABLE KEYS */;

-- 导出  表 spl_trunk.flow_mi_batch 结构
CREATE TABLE IF NOT EXISTS `flow_mi_batch` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `INSTANCEID` varchar(32) NOT NULL COMMENT '所属流程实例 flow_instance.ID',
  `NODEID` varchar(64) NOT NULL COMMENT '会签节点 ID',
  `MIKEY` varchar(32) NOT NULL COMMENT '批次键（flow_task.MIKEY 同值）',
  `STATE` varchar(2) NOT NULL COMMENT '0 open（会签进行中）、1 closed（已收口；含停止关闭）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_flow_mi_batch_mikey` (`MIKEY`),
  KEY `idx_flow_mi_batch_instance` (`INSTANCEID`,`NODEID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.flow_mi_batch 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `flow_mi_batch` DISABLE KEYS */;
/*!40000 ALTER TABLE `flow_mi_batch` ENABLE KEYS */;

-- 导出  表 spl_trunk.flow_node 结构
CREATE TABLE IF NOT EXISTS `flow_node` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1有效、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `VERSIONID` varchar(32) NOT NULL COMMENT '所属流程版本 flow_version.ID',
  `NODEID` varchar(64) NOT NULL COMMENT '图内节点 ID（vue-flow node id）',
  `NODETYPE` varchar(16) NOT NULL COMMENT '节点类型冗余：START/USER_FORM/AI_APP/BIZ_ACTION/TIMER/END',
  `PARAS` text COMMENT '节点业务参数 JSON（绑表单/审批人规则/AI 应用/actionKey/定时配置等）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_flow_node_version_node` (`VERSIONID`,`NODEID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.flow_node 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `flow_node` DISABLE KEYS */;
/*!40000 ALTER TABLE `flow_node` ENABLE KEYS */;

-- 导出  表 spl_trunk.flow_record 结构
CREATE TABLE IF NOT EXISTS `flow_record` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1有效',
  `NOTE` varchar(512) DEFAULT NULL,
  `INSTANCEID` varchar(32) NOT NULL COMMENT '所属流程实例 flow_instance.ID',
  `ACTION` varchar(16) NOT NULL COMMENT 'START/SUBMIT/AGREE/REJECT/TRANSFER/AUTO/TIMER/REJECTBACK/COMPLETE/ERROR/TERMINATE',
  `FROMNODEID` varchar(64) DEFAULT NULL COMMENT '来源节点',
  `TONODEID` varchar(64) DEFAULT NULL COMMENT '目标节点',
  `EDGEID` varchar(200) NOT NULL DEFAULT 'NONE' COMMENT '实际经过的连线 id（边 id 最长约161）；NONE=不对应具体边',
  `OPERATORKEY` varchar(32) NOT NULL COMMENT '操作人 userkey（系统=SYS）',
  `COMMENT` varchar(1024) DEFAULT NULL COMMENT '说明/意见',
  PRIMARY KEY (`ID`),
  KEY `idx_flow_record_instance` (`INSTANCEID`,`CTIME`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.flow_record 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `flow_record` DISABLE KEYS */;
/*!40000 ALTER TABLE `flow_record` ENABLE KEYS */;

-- 导出  表 spl_trunk.flow_segment_job 结构
CREATE TABLE IF NOT EXISTS `flow_segment_job` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '作业状态：0待执行、1执行中、2完成、3失败（"自动处理中"由此表达，实例仍STATE=1）',
  `NOTE` varchar(512) DEFAULT NULL,
  `INSTANCEID` varchar(32) NOT NULL COMMENT '所属流程实例 flow_instance.ID',
  `TRIGGERTYPE` varchar(16) NOT NULL COMMENT '入队触发：START发起/COMPLETE办理/TESTACTION试运行动作决策（预留 TIMER；避开 MySQL 保留字 TRIGGER）',
  `BOUNDARYNODE` varchar(64) NOT NULL COMMENT '段起点边界节点ID（发起=START节点；办理=该人工节点）',
  `ATTEMPTNODE` varchar(64) DEFAULT NULL COMMENT 'ENTER已提交、FINISH未提交=正在执行的节点（非空=崩溃后重放该节点）；完成清空',
  `ATTEMPTEDGE` varchar(200) DEFAULT NULL COMMENT '进入 ATTEMPTNODE 的连线ID（边 id 最长约161；重放时取来源节点/过边留痕）',
  `STEPNO` int(11) NOT NULL DEFAULT '0' COMMENT '段内已 ENTER 的步数（每节点+1；runToken 与步数护栏用）',
  `FORWARDEDGE` varchar(200) NOT NULL DEFAULT 'NONE' COMMENT '待优先消费的短路/失败边（NONE=无；下一轮选路后清除）',
  `WORKERTOKEN` varchar(64) DEFAULT NULL COMMENT '认领该作业的 worker 凭证（只有持凭证者能 ENTER/FINISH）',
  `LEASEEXPIRETIME` varchar(14) DEFAULT NULL COMMENT '认领租约到期时刻（超时未完成由扫描器回收）',
  `NEXTRUNTIME` varchar(14) DEFAULT NULL COMMENT '最早可被认领时刻（到期/退避后捞起；空=立即可）',
  `RETRYCOUNT` int(11) NOT NULL DEFAULT '0' COMMENT '系统性异常重试次数（业务失败不重试；上限置异常）',
  `RECLAIMCOUNT` int(11) NOT NULL DEFAULT '0' COMMENT '租约超时被回收次数（宕机回收，不计入重试）',
  `LASTFAILREASON` varchar(1014) DEFAULT NULL COMMENT '最近一次失败原因（重试退避/作业失败留痕）',
  `OPERATORKEY` varchar(32) NOT NULL COMMENT '触发操作人KEY（入队时冗余，worker 据此建合成用户上下文）',
  `OPERATORNAME` varchar(64) DEFAULT NULL COMMENT '触发操作人姓名（留痕展示冗余）',
  `BRANCHEDGE` varchar(200) NOT NULL DEFAULT 'NONE' COMMENT '支路标识：NONE=主干；实线边ID=并行支路（v0.10.0）',
  `ACTIVEGUARD` varchar(233) DEFAULT NULL COMMENT '活跃约束列：活跃=实例:支路，终态NULL；唯一索引保证每(实例,支路)至多一个活跃作业（v0.21起代码维护）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_flow_segment_job_active` (`ACTIVEGUARD`),
  KEY `idx_flow_segment_job_instance` (`INSTANCEID`),
  KEY `idx_flow_segment_job_scan` (`STATE`,`NEXTRUNTIME`),
  KEY `idx_flow_segment_job_lease` (`STATE`,`LEASEEXPIRETIME`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.flow_segment_job 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `flow_segment_job` DISABLE KEYS */;
/*!40000 ALTER TABLE `flow_segment_job` ENABLE KEYS */;

-- 导出  表 spl_trunk.flow_task 结构
CREATE TABLE IF NOT EXISTS `flow_task` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1待办、2已完成、9作废',
  `NOTE` varchar(512) DEFAULT NULL,
  `INSTANCEID` varchar(32) NOT NULL COMMENT '所属流程实例 flow_instance.ID',
  `NODEID` varchar(64) NOT NULL COMMENT '图内节点 ID',
  `TASKTYPE` varchar(16) NOT NULL COMMENT 'APPROVE审批、INPUT录入',
  `ASSIGNEEKEY` varchar(32) NOT NULL COMMENT '办理人 userkey',
  `SOURCETASKID` varchar(32) DEFAULT NULL COMMENT '来源任务（转交/驳回链），无填 NONE',
  `DECISION` varchar(16) DEFAULT NULL COMMENT '处理结论（空=未完成）：AGREE/REJECT/TRANSFER/VOID',
  `COMMENT` varchar(1024) DEFAULT NULL COMMENT '处理意见',
  `DONETIME` varchar(14) DEFAULT NULL COMMENT '完成时间',
  `SNAPSHOT` mediumtext COMMENT '办理表单快照 JSON：[{name,value}]（办理时刻翻译；历史任务为空）',
  `BRANCHEDGE` varchar(200) NOT NULL DEFAULT 'NONE' COMMENT '支路标识：NONE=主干；实线边ID=并行支路（v0.10.0）',
  `MIKEY` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '会签批次键：NONE=非会签；同批任务（含转交/追加）共享（v0.11.0）',
  PRIMARY KEY (`ID`),
  KEY `idx_flow_task_assignee` (`ASSIGNEEKEY`,`STATE`),
  KEY `idx_flow_task_instance` (`INSTANCEID`),
  KEY `idx_flow_task_mikey` (`INSTANCEID`,`MIKEY`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.flow_task 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `flow_task` DISABLE KEYS */;
/*!40000 ALTER TABLE `flow_task` ENABLE KEYS */;

-- 导出  表 spl_trunk.flow_task_warn 结构
CREATE TABLE IF NOT EXISTS `flow_task_warn` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '0待发、1已发、9取消（1/9 只进终态留痕）',
  `NOTE` varchar(512) DEFAULT NULL,
  `TASKKEY` varchar(32) NOT NULL COMMENT '人工任务 flow_task.ID',
  `INSTANCEID` varchar(32) NOT NULL COMMENT '流程实例 flow_instance.ID',
  `NODEID` varchar(64) NOT NULL COMMENT '人工节点 ID（审计定位）',
  `NODETITLE` varchar(128) DEFAULT NULL COMMENT '节点标题（排队时冗余，发射事件免加载图）',
  `ASSIGNEEKEY` varchar(64) NOT NULL COMMENT '办理人（转办后旧队列作废、新任务重排）',
  `TIER` varchar(8) NOT NULL COMMENT '档位：WARN 临期 / DUE 超期',
  `FIRETIME` varchar(14) NOT NULL COMMENT '触发时刻 yyyyMMddHHmmss（派发时预算落库）',
  `DEADLINE` varchar(14) DEFAULT NULL COMMENT '超期时刻（=CTIME+dueHours，排队时冗余；未配 due 为 NONE）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_task_tier` (`TASKKEY`,`TIER`),
  KEY `idx_fire_state` (`FIRETIME`,`STATE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COMMENT='人工任务预警队列（v0.18.0 SLA，每档每人只发一次）';

-- 正在导出表  spl_trunk.flow_task_warn 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `flow_task_warn` DISABLE KEYS */;
/*!40000 ALTER TABLE `flow_task_warn` ENABLE KEYS */;

-- 导出  表 spl_trunk.flow_timer 结构
CREATE TABLE IF NOT EXISTS `flow_timer` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '0待触发、1已触发、9取消',
  `NOTE` varchar(512) DEFAULT NULL,
  `INSTANCEID` varchar(32) NOT NULL COMMENT '所属流程实例 flow_instance.ID',
  `NODEID` varchar(64) NOT NULL COMMENT '图内节点 ID',
  `TRIGERTIME` varchar(14) NOT NULL COMMENT '触发时间 yyyyMMddHHmmss',
  `BRANCHEDGE` varchar(200) NOT NULL DEFAULT 'NONE' COMMENT '支路标识：NONE=主干；实线边ID=并行支路（v0.10.0）',
  PRIMARY KEY (`ID`),
  KEY `idx_flow_timer_scan` (`STATE`,`TRIGERTIME`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.flow_timer 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `flow_timer` DISABLE KEYS */;
/*!40000 ALTER TABLE `flow_timer` ENABLE KEYS */;

-- 导出  表 spl_trunk.flow_variable 结构
CREATE TABLE IF NOT EXISTS `flow_variable` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1有效、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `INSTANCEID` varchar(32) NOT NULL COMMENT '所属流程实例 flow_instance.ID',
  `VKEY` varchar(255) NOT NULL,
  `VTYPE` varchar(2) NOT NULL COMMENT '值类型：S字符串、N数字、B布尔（表单数字类→N、开关布尔→B、其余→S）',
  `VVALUE` text COMMENT '变量值（超 4KB 截断；AI 大返回只存提取后小字段）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_flow_variable_instance_key` (`INSTANCEID`,`VKEY`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.flow_variable 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `flow_variable` DISABLE KEYS */;
/*!40000 ALTER TABLE `flow_variable` ENABLE KEYS */;

-- 导出  表 spl_trunk.flow_version 结构
CREATE TABLE IF NOT EXISTS `flow_version` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '0草稿、1当前发布、9历史版本',
  `NOTE` varchar(512) DEFAULT NULL,
  `DEFINEID` varchar(32) NOT NULL COMMENT '所属流程定义 flow_define.ID',
  `VERSION` int(11) NOT NULL COMMENT '发布版本号从1递增（定义内）；草稿为0',
  `FLOWJSON` mediumtext COMMENT '图结构 JSON（vue-flow 序列化：nodes/edges/坐标/连线条件）',
  `PUBLISHTIME` varchar(14) DEFAULT NULL COMMENT '发布时间，草稿为空',
  PRIMARY KEY (`ID`),
  KEY `idx_flow_version_define` (`DEFINEID`,`STATE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.flow_version 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `flow_version` DISABLE KEYS */;
/*!40000 ALTER TABLE `flow_version` ENABLE KEYS */;

-- 导出  表 spl_trunk.form_category 结构
CREATE TABLE IF NOT EXISTS `form_category` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1有效、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(128) NOT NULL COMMENT '分类名称',
  `PARENTID` varchar(32) NOT NULL COMMENT '父分类 ID，顶级填 NONE',
  `TREECODE` varchar(512) NOT NULL COMMENT '树路径码（祖先ID链拼接）',
  `SORTCODE` int(11) NOT NULL COMMENT '同级排序',
  PRIMARY KEY (`ID`),
  KEY `idx_form_category_parent` (`PARENTID`,`STATE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.form_category 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `form_category` DISABLE KEYS */;
/*!40000 ALTER TABLE `form_category` ENABLE KEYS */;

-- 导出  表 spl_trunk.form_define 结构
CREATE TABLE IF NOT EXISTS `form_define` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1有效、0停用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(128) NOT NULL COMMENT '表单名称',
  `FORMKEY` varchar(64) NOT NULL COMMENT '绑定标识（业务按 FORMKEY 引用，如 HR_EMP_PROFILE），全局唯一',
  `CATEGORYID` varchar(32) NOT NULL COMMENT '所属分类 form_category.ID，无关联填 NONE',
  `SORTCODE` int(11) NOT NULL DEFAULT '1' COMMENT '排序',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_form_define_key` (`FORMKEY`),
  KEY `idx_form_define_category` (`CATEGORYID`,`STATE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.form_define 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `form_define` DISABLE KEYS */;
/*!40000 ALTER TABLE `form_define` ENABLE KEYS */;

-- 导出  表 spl_trunk.form_field 结构
CREATE TABLE IF NOT EXISTS `form_field` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1有效、9停用',
  `NOTE` varchar(512) DEFAULT NULL,
  `VERSIONID` varchar(32) NOT NULL COMMENT '所属表单版本 form_version.ID',
  `GROUPID` varchar(32) NOT NULL COMMENT '所属分组 hr_emp_profile_group.ID',
  `FIELDKEY` varchar(64) NOT NULL COMMENT '字段标识，跨版本稳定',
  `NAME` varchar(128) NOT NULL COMMENT '字段名称',
  `FIELDTYPE` varchar(2) NOT NULL COMMENT '1单行文本 2多行文本 3数字 4日期 5字典单选 6字典多选 7附件',
  `ISREQUIRED` varchar(1) NOT NULL COMMENT '1必填、0非必填',
  `READONLY` varchar(2) NOT NULL DEFAULT '0' COMMENT '1只读（文本回显不可编辑）、0可编辑',
  `SPAN` int(11) NOT NULL COMMENT '布局跨度：1占一列、2跨两列',
  `SORTCODE` int(11) NOT NULL COMMENT '组内排序',
  `DICID` varchar(256) DEFAULT NULL COMMENT '字典型字段：字典实体 farm2_auth_dicentity.KEYID',
  `VALIDREG` varchar(256) DEFAULT NULL COMMENT '校验正则（Java正则）',
  `VALIDLEN` int(11) DEFAULT NULL COMMENT '值最大长度',
  `CONTENT` varchar(1024) DEFAULT NULL COMMENT '静态文本内容（fieldtype=8；支持{变量key}占位符插值）',
  `OPTIONS` text COMMENT '内置选项 JSON [{label,value}]（FIELDTYPE=11/12；其余类型为空）',
  `EXNAMES` varchar(256) DEFAULT NULL COMMENT '附件字段允许的扩展名，逗号分隔（FIELDTYPE=7；空=沿用全局白名单 farm2.config.file.exnames，只能为全局白名单子集）',
  PRIMARY KEY (`ID`),
  KEY `idx_hr_emp_profile_field_template` (`VERSIONID`,`STATE`),
  KEY `idx_hr_emp_profile_field_group` (`GROUPID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.form_field 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `form_field` DISABLE KEYS */;
/*!40000 ALTER TABLE `form_field` ENABLE KEYS */;

-- 导出  表 spl_trunk.form_group 结构
CREATE TABLE IF NOT EXISTS `form_group` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1有效、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `VERSIONID` varchar(32) NOT NULL COMMENT '所属表单版本 form_version.ID',
  `NAME` varchar(128) NOT NULL COMMENT '分组名称',
  `GTYPE` varchar(2) NOT NULL DEFAULT '1' COMMENT '1普通分组、2明细分组（可重复行表格）',
  `GROUPKEY` varchar(32) DEFAULT NULL COMMENT '分组标识（明细分组必填，小写字母开头≤32位；上下文变量 key=表单key.GROUPKEY）',
  `GREADONLY` varchar(2) NOT NULL DEFAULT '0' COMMENT '1分组只读（字段文本回显/明细不可增删行）、0可编辑',
  `SORTCODE` int(11) NOT NULL COMMENT '分组排序',
  PRIMARY KEY (`ID`),
  KEY `idx_hr_emp_profile_group_template` (`VERSIONID`,`STATE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.form_group 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `form_group` DISABLE KEYS */;
/*!40000 ALTER TABLE `form_group` ENABLE KEYS */;

-- 导出  表 spl_trunk.form_version 结构
CREATE TABLE IF NOT EXISTS `form_version` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1当前发布、2草稿、9历史版本',
  `NOTE` varchar(512) DEFAULT NULL,
  `DEFINEID` varchar(32) DEFAULT NULL COMMENT '所属表单定义 form_define.ID',
  `VERSION` int(11) NOT NULL COMMENT '发布版本号从1递增；草稿为0',
  `PUBLISHTIME` varchar(14) DEFAULT NULL COMMENT '发布时间，草稿为空',
  PRIMARY KEY (`ID`),
  KEY `idx_hr_emp_profile_template_state` (`STATE`),
  KEY `idx_form_version_define` (`DEFINEID`,`STATE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.form_version 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `form_version` DISABLE KEYS */;
/*!40000 ALTER TABLE `form_version` ENABLE KEYS */;

-- 导出  表 spl_trunk.hr_checkin_record 结构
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
  `CHECKINTIME` varchar(14) NOT NULL COMMENT '打卡时间yyyyMMddHHmmss',
  `CHECKINTYPE` varchar(2) NOT NULL COMMENT '1上班、2下班、3外出、9其他',
  `EXCEPTIONTYPE` varchar(2) DEFAULT NULL COMMENT '1正常、2迟到、3早退、4缺卡、5外出、6请假、7旷工',
  `LOCATION` varchar(256) DEFAULT NULL COMMENT '打卡地点',
  `DEVICENAME` varchar(128) DEFAULT NULL COMMENT '打卡设备或WiFi名称',
  `RAWDATA` text COMMENT '第三方原始报文JSON快照，参数可关',
  `RECEIVETIME` varchar(14) NOT NULL COMMENT '数据接收时间yyyyMMddHHmmss',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_hr_checkin_record_idem` (`SOURCE`,`EXUSERID`,`CHECKINTIME`,`CHECKINTYPE`),
  KEY `idx_hr_checkin_record_userkey_workdate` (`USERKEY`,`WORKDATE`),
  KEY `idx_hr_checkin_record_workdate` (`WORKDATE`),
  KEY `idx_hr_checkin_record_exuserid` (`EXUSERID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.hr_checkin_record 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `hr_checkin_record` DISABLE KEYS */;
/*!40000 ALTER TABLE `hr_checkin_record` ENABLE KEYS */;

-- 导出  表 spl_trunk.hr_contract 结构
CREATE TABLE IF NOT EXISTS `hr_contract` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1有效、9删除',
  `USERKEY` varchar(64) NOT NULL COMMENT '员工登录名',
  `CTTYPE` varchar(64) DEFAULT NULL COMMENT '合同类型（字典HR_CONTRACT_TYPE项keyid）',
  `CTNO` varchar(128) NOT NULL COMMENT '合同编号（同员工唯一）',
  `CTSTART` varchar(8) DEFAULT NULL COMMENT '签订/起始日期yyyyMMdd',
  `CTEND` varchar(8) NOT NULL COMMENT '到期日期yyyyMMdd，NONE=无固定期限',
  `CTTERMINATE` varchar(8) NOT NULL COMMENT '解除/终止日期yyyyMMdd，NONE=未解除',
  `CTFILES` text COMMENT '附件文件id的JSON数组',
  `CTNOTE` varchar(1024) DEFAULT NULL COMMENT '备注（用户可编辑）',
  `SRCKEY` varchar(64) NOT NULL COMMENT '来源：NONE=手工登记、FLW:实例ID=流程动作创建',
  PRIMARY KEY (`ID`),
  KEY `idx_hr_contract_user` (`USERKEY`,`STATE`),
  KEY `idx_hr_contract_scan` (`STATE`,`CTEND`),
  KEY `idx_hr_contract_no` (`CTNO`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.hr_contract 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `hr_contract` DISABLE KEYS */;
/*!40000 ALTER TABLE `hr_contract` ENABLE KEYS */;

-- 导出  表 spl_trunk.hr_contract_remind 结构
CREATE TABLE IF NOT EXISTS `hr_contract_remind` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '0待发、1已发、9取消',
  `CONTRACTID` varchar(32) NOT NULL,
  `TIER` varchar(4) NOT NULL COMMENT '档位：60/30',
  `NOTE` varchar(512) DEFAULT NULL,
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_hr_contract_remind` (`CONTRACTID`,`TIER`),
  KEY `idx_hr_contract_remind_contractid` (`CONTRACTID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.hr_contract_remind 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `hr_contract_remind` DISABLE KEYS */;
/*!40000 ALTER TABLE `hr_contract_remind` ENABLE KEYS */;

-- 导出  表 spl_trunk.hr_duty 结构
CREATE TABLE IF NOT EXISTS `hr_duty` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(128) NOT NULL COMMENT '职务名称',
  `CODE` varchar(64) NOT NULL COMMENT '职务编码，全局唯一（应用层，STATE=9 可复用）',
  `GRADEID` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '该职务对应的管理职等 hr_job_grade.ID；NONE=未指定，推导汇报对象时回退岗位职级职等',
  PRIMARY KEY (`ID`),
  KEY `idx_hr_duty_state` (`STATE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.hr_duty 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `hr_duty` DISABLE KEYS */;
/*!40000 ALTER TABLE `hr_duty` ENABLE KEYS */;

-- 导出  表 spl_trunk.hr_emp_birthday_remind 结构
CREATE TABLE IF NOT EXISTS `hr_emp_birthday_remind` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '0待发、1已发',
  `USERKEY` varchar(64) NOT NULL COMMENT '员工登录名',
  `YEAR` varchar(4) NOT NULL COMMENT '生日所在年份（跨年场景：12 月生日的明年档记明年）',
  `TIER` varchar(4) NOT NULL COMMENT '档位：7/1（T-7/T-1）',
  `NOTE` varchar(512) DEFAULT NULL,
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_hr_emp_birthday_remind` (`USERKEY`,`YEAR`,`TIER`),
  KEY `idx_hr_emp_birthday_remind_user` (`USERKEY`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.hr_emp_birthday_remind 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `hr_emp_birthday_remind` DISABLE KEYS */;
/*!40000 ALTER TABLE `hr_emp_birthday_remind` ENABLE KEYS */;

-- 导出  表 spl_trunk.hr_emp_lifecycle 结构
CREATE TABLE IF NOT EXISTS `hr_emp_lifecycle` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1有效、0作废（纠错用）、9删除',
  `NOTE` varchar(512) DEFAULT NULL COMMENT '事件原因/说明',
  `USERKEY` varchar(64) NOT NULL COMMENT '员工登录名 farm2_local_user.LOGINNAME',
  `EVENT` varchar(1) NOT NULL COMMENT '生命周期事件：1入职、2转正、3离职、4退休',
  `EVENTDATE` varchar(8) NOT NULL COMMENT '事件发生日 yyyyMMdd',
  `BILLID` varchar(32) NOT NULL COMMENT '来源单据ID（工作流办理时填），手工办理填 NONE',
  PRIMARY KEY (`ID`),
  KEY `idx_hr_emp_lifecycle_userkey` (`USERKEY`,`STATE`),
  KEY `idx_hr_emp_lifecycle_eventdate` (`EVENTDATE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.hr_emp_lifecycle 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `hr_emp_lifecycle` DISABLE KEYS */;
/*!40000 ALTER TABLE `hr_emp_lifecycle` ENABLE KEYS */;

-- 导出  表 spl_trunk.hr_emp_manager 结构
CREATE TABLE IF NOT EXISTS `hr_emp_manager` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1有效、0作废（纠错用）、9删除',
  `NOTE` varchar(512) DEFAULT NULL COMMENT '变更原因/说明',
  `USERKEY` varchar(64) NOT NULL COMMENT '员工登录名 farm2_local_user.LOGINNAME',
  `MANAGERKEY` varchar(64) NOT NULL COMMENT '直属上级 loginname，无上级填 NONE',
  `RELTYPE` varchar(2) NOT NULL DEFAULT '2' COMMENT '关系类型：1自动推导（任职变动时级联调整，规则13）、2手工指定（人工例外，级联不触碰）',
  `STARTDATE` varchar(8) NOT NULL COMMENT '生效日 yyyyMMdd',
  `ENDDATE` varchar(8) NOT NULL COMMENT '结束日 yyyyMMdd，在任填 NONE',
  PRIMARY KEY (`ID`),
  KEY `idx_hr_emp_manager_userkey` (`USERKEY`,`STATE`,`ENDDATE`),
  KEY `idx_hr_emp_manager_managerkey` (`MANAGERKEY`,`STATE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.hr_emp_manager 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `hr_emp_manager` DISABLE KEYS */;
/*!40000 ALTER TABLE `hr_emp_manager` ENABLE KEYS */;

-- 导出  表 spl_trunk.hr_emp_position 结构
CREATE TABLE IF NOT EXISTS `hr_emp_position` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1有效、0作废（纠错用）、9删除',
  `NOTE` varchar(512) DEFAULT NULL COMMENT '变更原因/说明',
  `USERKEY` varchar(64) NOT NULL COMMENT '员工登录名 farm2_local_user.LOGINNAME',
  `POSITIONID` varchar(32) NOT NULL COMMENT '岗位 hr_position.ID',
  `ORGID` varchar(32) NOT NULL COMMENT '任职机构快照（一期强制=hr_position.ORGID，兼管场景二期放开）',
  `ISMAIN` varchar(1) NOT NULL COMMENT '1主岗位、0兼职/辅岗；一期每人仅一条有效主岗位',
  `STARTDATE` varchar(8) NOT NULL COMMENT '任职生效日 yyyyMMdd',
  `ENDDATE` varchar(8) NOT NULL COMMENT '任职结束日 yyyyMMdd，在职填 NONE',
  `CHANGETYPE` varchar(2) NOT NULL COMMENT '变动类型：1入职、2调岗、3兼职调整、4晋升/降级、9初始化（离职不插新行，仅结束在职记录）',
  `BILLID` varchar(32) NOT NULL COMMENT '来源单据ID（阶段4调岗单等），无关联填 NONE',
  PRIMARY KEY (`ID`),
  KEY `idx_hr_emp_position_userkey` (`USERKEY`,`ISMAIN`,`STATE`,`ENDDATE`),
  KEY `idx_hr_emp_position_positionid` (`POSITIONID`,`STATE`),
  KEY `idx_hr_emp_position_orgid` (`ORGID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.hr_emp_position 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `hr_emp_position` DISABLE KEYS */;
/*!40000 ALTER TABLE `hr_emp_position` ENABLE KEYS */;

-- 导出  表 spl_trunk.hr_emp_profile_value 结构
CREATE TABLE IF NOT EXISTS `hr_emp_profile_value` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1有效、9失效（整表保存时旧值置9）',
  `USERKEY` varchar(64) NOT NULL COMMENT '员工登录名 farm2_local_user.LOGINNAME',
  `TEMPLATEID` varchar(32) NOT NULL COMMENT '录入时的发布版本ID',
  `FIELDKEY` varchar(64) NOT NULL COMMENT '对应字段 FIELDKEY',
  `SEQ` int(11) NOT NULL DEFAULT '1' COMMENT '多值序号，从1开始',
  `VALUE` text COMMENT '文本/日期yyyyMMdd/字典项KEYID/附件fileid；明细组为整组JSON数组文本（v0.14.1 由 varchar(2048) 扩容）',
  `NUMVAL` decimal(20,4) DEFAULT NULL COMMENT '数字字段冗余，统计排序用',
  PRIMARY KEY (`ID`),
  KEY `idx_hr_emp_profile_value_user` (`USERKEY`,`STATE`),
  KEY `idx_hr_emp_profile_value_field` (`FIELDKEY`,`STATE`),
  KEY `idx_hr_emp_profile_value_template` (`TEMPLATEID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.hr_emp_profile_value 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `hr_emp_profile_value` DISABLE KEYS */;
/*!40000 ALTER TABLE `hr_emp_profile_value` ENABLE KEYS */;

-- 导出  表 spl_trunk.hr_job_grade 结构
CREATE TABLE IF NOT EXISTS `hr_job_grade` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(128) NOT NULL COMMENT '职等名称',
  `CODE` varchar(64) NOT NULL COMMENT '职等编码，全局唯一（应用层，STATE=9 可复用）',
  `LEVELNUM` int(11) NOT NULL COMMENT '职等数值，跨序列高低比较用；全局唯一（应用层）',
  PRIMARY KEY (`ID`),
  KEY `idx_hr_job_grade_state` (`STATE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.hr_job_grade 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `hr_job_grade` DISABLE KEYS */;
/*!40000 ALTER TABLE `hr_job_grade` ENABLE KEYS */;

-- 导出  表 spl_trunk.hr_job_level 结构
CREATE TABLE IF NOT EXISTS `hr_job_level` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(128) NOT NULL COMMENT '职级名称',
  `CODE` varchar(64) NOT NULL COMMENT '职级编码，全局唯一（应用层，STATE=9 可复用）',
  `SERIESID` varchar(32) NOT NULL COMMENT '所属岗位序列 hr_job_series.ID，无关联填 NONE',
  `GRADEID` varchar(32) NOT NULL COMMENT '对应职等 hr_job_grade.ID，无关联填 NONE',
  `SORTCODE` int(11) NOT NULL COMMENT '序列内排序',
  PRIMARY KEY (`ID`),
  KEY `idx_hr_job_level_seriesid` (`SERIESID`),
  KEY `idx_hr_job_level_gradeid` (`GRADEID`),
  KEY `idx_hr_job_level_state` (`STATE`),
  KEY `idx_hr_job_level_series_sort` (`SERIESID`,`SORTCODE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.hr_job_level 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `hr_job_level` DISABLE KEYS */;
/*!40000 ALTER TABLE `hr_job_level` ENABLE KEYS */;

-- 导出  表 spl_trunk.hr_job_series 结构
CREATE TABLE IF NOT EXISTS `hr_job_series` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(128) NOT NULL COMMENT '序列名称',
  `CODE` varchar(64) NOT NULL COMMENT '序列编码，全局唯一（应用层，STATE=9 可复用）',
  `SORTCODE` int(11) NOT NULL COMMENT '排序',
  PRIMARY KEY (`ID`),
  KEY `idx_hr_job_series_state` (`STATE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.hr_job_series 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `hr_job_series` DISABLE KEYS */;
/*!40000 ALTER TABLE `hr_job_series` ENABLE KEYS */;

-- 导出  表 spl_trunk.hr_position 结构
CREATE TABLE IF NOT EXISTS `hr_position` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL COMMENT '岗位职责描述',
  `NAME` varchar(256) NOT NULL COMMENT '岗位名称',
  `CODE` varchar(64) NOT NULL COMMENT '岗位编码，全局唯一（应用层，STATE=9 可复用）',
  `ORGID` varchar(32) NOT NULL COMMENT '所属机构 farm2_local_org.ID',
  `SERIESID` varchar(32) NOT NULL COMMENT '岗位序列 hr_job_series.ID，无关联填 NONE',
  `LEVELID` varchar(32) NOT NULL COMMENT '默认职级 hr_job_level.ID，无关联填 NONE',
  `GRADEID` varchar(32) NOT NULL COMMENT '默认职等（派生冗余：保存时由 LEVELID 反查 hr_job_level.GRADEID 强制写入，不开放编辑）',
  `DUTYID` varchar(32) NOT NULL COMMENT '职务 hr_duty.ID，无职务填 NONE（专业岗通常无职务，表单非必填）',
  `HEADCOUNT` int(11) NOT NULL DEFAULT '0' COMMENT '编制数，仅展示；0=未维护编制（一期不做管控，避免与"编制为0"歧义）',
  `SORTCODE` int(11) NOT NULL COMMENT '排序',
  PRIMARY KEY (`ID`),
  KEY `idx_hr_position_orgid` (`ORGID`),
  KEY `idx_hr_position_seriesid` (`SERIESID`),
  KEY `idx_hr_position_levelid` (`LEVELID`),
  KEY `idx_hr_position_gradeid` (`GRADEID`),
  KEY `idx_hr_position_state` (`STATE`),
  KEY `idx_hr_position_org_sort` (`ORGID`,`SORTCODE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.hr_position 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `hr_position` DISABLE KEYS */;
/*!40000 ALTER TABLE `hr_position` ENABLE KEYS */;

-- 导出  表 spl_trunk.hr_position_role 结构
CREATE TABLE IF NOT EXISTS `hr_position_role` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `POSITIONID` varchar(32) NOT NULL COMMENT '岗位 hr_position.ID',
  `ROLEID` varchar(32) NOT NULL COMMENT '角色 farm2_auth_role.ID（与 farm2_auth_userrole.ROLEID 对齐）',
  PRIMARY KEY (`ID`),
  KEY `idx_hr_position_role_positionid` (`POSITIONID`,`STATE`),
  KEY `idx_hr_position_role_roleid` (`ROLEID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.hr_position_role 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `hr_position_role` DISABLE KEYS */;
/*!40000 ALTER TABLE `hr_position_role` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_appeal 结构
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
  `DRAFTEDITREV` int(11) NOT NULL DEFAULT '0' COMMENT '草稿编辑版本，单工单只增不减不清零，防旧请求复活',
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

-- 正在导出表  spl_trunk.perf_appeal 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_appeal` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_appeal` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_appeal_log 结构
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

-- 正在导出表  spl_trunk.perf_appeal_log 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_appeal_log` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_appeal_log` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_audit 结构
CREATE TABLE IF NOT EXISTS `perf_audit` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放（审计日志只追加，恒为1）',
  `NOTE` varchar(512) DEFAULT NULL,
  `CUSERNAME` varchar(64) NOT NULL COMMENT '操作人姓名冗余',
  `OBJTYPE` varchar(16) NOT NULL COMMENT '对象类型：TARGET目标/SCORE评分/SHEET考核表/GRADE等次/CYCLE周期/REGDATA数据注册（F6）',
  `OBJID` varchar(32) NOT NULL COMMENT '对象ID',
  `ACTION` varchar(64) NOT NULL COMMENT '动作（EDIT变更/DISABLE禁用/ENABLE恢复/DELETE删除/ALIGN_DEL对齐级联删/START周期启动/FAIL_ASSIGN台账指派/FAIL_SKIP台账人工跳过/FAIL_REVIVE台账恢复/TASK_SUBMIT人工票提交/TASK_WITHDRAW本人撤回/TASK_RETURN管理员退票/FORCE_PREREQ护栏强制放行/ETASK_ASSIGN指定改派评价人/RECALC_FAIL重算失败留痕/TASK_REOPEN统一重开/TASK_REASSIGN任务改派/TASK_CLOSE人工关闭或考核表再关闭（objtype=ETASK为任务人工关闭、objtype=SHEET为考核表手动再关闭）/KEYEVENT_ADD关键事件登记/KEYEVENT_EDIT关键事件修改/KEYEVENT_DELETE关键事件删除/SHARED_SCORE_EDIT共填值逐槽修改/SHARED_ROW_ADD共填动态行新增/SHARED_ROW_DEL共填动态行删除/SHARED_FREEZE共填末窗冻结/SHARED_REOPEN共评任务重开等）',
  `BEFOREVAL` text COMMENT '变更前值（变更字段JSON）',
  `AFTERVAL` text COMMENT '变更后值（变更字段JSON）',
  `REASON` varchar(512) DEFAULT NULL COMMENT '变更原因',
  `OPERKEY` varchar(32) NOT NULL COMMENT '业务意义操作人loginname（兼容代录）',
  `OPERNAME` varchar(64) NOT NULL COMMENT '业务意义操作人姓名',
  `OPTIME` varchar(14) NOT NULL COMMENT '操作时间',
  `CYCLEID` varchar(32) DEFAULT NULL COMMENT '审计产生时固化的周期归属，全局/历史未知为空',
  PRIMARY KEY (`ID`),
  KEY `idx_perf_audit_obj` (`OBJTYPE`,`OBJID`),
  KEY `idx_perf_audit_cycle` (`CYCLEID`,`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_audit 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_audit` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_audit` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_checkin 结构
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
  `CHECKDATE` varchar(8) DEFAULT NULL COMMENT '沟通业务日期yyyyMMdd（F4；默认登记当天，限周期区间）',
  `PROGRESS` decimal(5,2) DEFAULT NULL COMMENT '进度百分比0~100',
  `RISKFLAG` varchar(1) NOT NULL DEFAULT '0' COMMENT '1有风险、0无',
  `CONTENT` varchar(1024) NOT NULL COMMENT '沟通内容',
  PRIMARY KEY (`ID`),
  KEY `idx_perf_checkin_sheet_ctime` (`SHEETID`,`CTIME`),
  KEY `idx_perf_checkin_cycleid` (`CYCLEID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_checkin 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_checkin` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_checkin` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_cycle 结构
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
  `CONFJSON` mediumtext COMMENT '结构快照v2（项目/分组/单元/挂接/360组/物化窗口全量），启动时冻结，16MB防大项目超限',
  `CSTATE` varchar(2) NOT NULL DEFAULT '1' COMMENT '周期态：1未启动、2目标确认中、3进行中、4评价窗口期、5校准中、6公示中、7已发布、8已强制停止',
  `CONFIRMDEADLINE` varchar(8) DEFAULT NULL COMMENT '目标确认截止日yyyyMMdd（F1b：启动按CONFIRMDAYS工作日算，NULL=不限期；管理员可改期）',
  `PUBLISHBEGIN` varchar(14) DEFAULT NULL COMMENT '本人反馈与公示开始时刻yyyyMMddHHmmss（P5-R2a）',
  `PUBLISHEND` varchar(14) DEFAULT NULL COMMENT '公示截止时间（P5）',
  `APPEALEND` varchar(14) DEFAULT NULL COMMENT '新申诉受理截止时刻yyyyMMddHHmmss（P5-R2a）',
  `PUBLISHTIME` varchar(14) DEFAULT NULL COMMENT '正式发布时刻yyyyMMddHHmmss（P5；历史引用时序键）',
  `RESULTEXTJSON` mediumtext COMMENT '评价收口冻结的外部引用实例、实例分与逐人历史参数事实（P5-R1a）',
  `RESULTREV` int(11) NOT NULL DEFAULT '0' COMMENT '全场结果版本，评价收口置1，校准和申诉办结递增（P5-R1b）',
  `CALIBTIME` varchar(14) DEFAULT NULL COMMENT '完成校准时刻，非空锁直接校准入口（P5-R1c）',
  `ACTIVEGUARD` varchar(1) DEFAULT '1' COMMENT '并发启动守卫：活动周期=1，终态7/8置NULL（代码维护，禁生成列）',
  `ISLATEST` varchar(1) NOT NULL DEFAULT '1' COMMENT '1最新周期、0历史（新周期启动时旧周期置0；强停保留）',
  `ARCHSTATE` char(1) NOT NULL DEFAULT '0' COMMENT '归档状态：0非归档、1已归档；CSTATE仍保持7',
  `ARCHTIME` varchar(14) DEFAULT NULL COMMENT '归档完成时刻yyyyMMddHHmmss',
  `ARCHUSERKEY` varchar(64) DEFAULT NULL COMMENT '归档操作人loginname',
  `ARCHREV` int(11) NOT NULL DEFAULT '0' COMMENT '离线格式与在线摘要规则版本',
  `ARCHPACKID` varchar(64) DEFAULT NULL COMMENT '归档包逻辑标识',
  `ARCHPACKPATH` varchar(1024) DEFAULT NULL COMMENT '归档包最终绝对路径，仅后端内部使用',
  `ARCHHASH` varchar(64) DEFAULT NULL COMMENT '完整归档包SHA-256',
  `ARCHSUMMARYJSON` text COMMENT '周期级轻量统计与导出清理计数，列表不返回',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_cycle_active` (`PROJECTID`,`ACTIVEGUARD`),
  UNIQUE KEY `uk_perf_cycle_name` (`PROJECTID`,`NAME`,`ACTIVEGUARD`),
  KEY `idx_perf_cycle_proj_latest` (`PROJECTID`,`ISLATEST`),
  KEY `idx_perf_cycle_arch_ctime` (`ARCHSTATE`,`CTIME`),
  KEY `idx_perf_cycle_arch_project` (`ARCHSTATE`,`PROJECTID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_cycle 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_cycle` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_cycle` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_cycle_window 结构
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

-- 正在导出表  spl_trunk.perf_cycle_window 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_cycle_window` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_cycle_window` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_data_batch 结构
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
  `TOTAL` int(11) NOT NULL DEFAULT '0' COMMENT '总行数',
  `SUCCESS` int(11) NOT NULL DEFAULT '0' COMMENT '成功行数',
  `FAIL` int(11) NOT NULL DEFAULT '0' COMMENT '失败行数',
  `BODYHASH` varchar(64) NOT NULL COMMENT '规范化请求体SHA-256（同号重放：同hash返回首结果，不同hash报BATCH_CONFLICT）',
  `DETAILJSON` text COMMENT '逐行结果/错误明细',
  `LSTATE` varchar(2) NOT NULL COMMENT '批次态：1全成、2部分成功',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_data_batch_batchid` (`BATCHID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_data_batch 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_data_batch` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_data_batch` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_data_register 结构
CREATE TABLE IF NOT EXISTS `perf_data_register` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `REGNAME` varchar(128) NOT NULL COMMENT '注册名称（如"CRM回款金额"）',
  `REGKEY` varchar(160) DEFAULT NULL COMMENT '对外统一注册key（主体前缀-INDKEY-VALUEKEY，如P-i011-value），HTTP/Excel单字段定位',
  `INDID` varchar(32) NOT NULL COMMENT '指标ID（注册时自指标值定义继承快照）',
  `INDKEY` varchar(64) NOT NULL COMMENT '指标key冗余',
  `VALUEKEY` varchar(64) NOT NULL COMMENT '指标值key',
  `VALUETYPE` varchar(2) NOT NULL COMMENT '值类型快照：仅3数字、11选项单选（其余类型不予注册）',
  `MINVAL` decimal(18,6) DEFAULT NULL COMMENT '区间下限快照（同 perf_ivalue 型；推送越界校验依据，NULL=不限）',
  `MAXVAL` decimal(18,6) DEFAULT NULL COMMENT '区间上限快照（NULL=不限）；count_ratio{rate} 数字达标判据=行值≥MAXVAL×rate，空则该聚合保存拒绝',
  `SCALE` int(11) DEFAULT NULL COMMENT '小数位快照（0~6）；NUMVAL 入池按此 setScale(HALF_UP)，超精度拒，NULL=按默认2位',
  `OPTIONSJSON` text COMMENT '选项快照[{label,value,score}]；选项推送校验 opt 存在性，count_ratio 达标判据=映射档分≥满分×rate（满分=options 内最大 score）',
  `SUBJECTTYPE` varchar(1) NOT NULL DEFAULT '1' COMMENT '主体类型：1人、2机构、3公司（同指标值按主体各注册一行）',
  `RETAINDAYS` int(11) NOT NULL DEFAULT '365' COMMENT '池数据保留天数（按RECEIVETIME物理清理）',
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

-- 正在导出表  spl_trunk.perf_data_register 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_data_register` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_data_register` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_data_value 结构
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

-- 正在导出表  spl_trunk.perf_data_value 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_data_value` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_data_value` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_dynitem 结构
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
  `ROWSTATE` varchar(1) NOT NULL DEFAULT '1' COMMENT 'F3行状态：1草稿仅属主可见、2正式他单元只读',
  `RATERKEY` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT 'F3行属主评价人loginname，改派随票换属主',
  PRIMARY KEY (`ID`),
  KEY `idx_perf_dynitem_scope` (`SHEETID`,`GROUPID`,`INDKEY`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_dynitem 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_dynitem` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_dynitem` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_etask 结构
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
  `REOPENFLAG` varchar(1) NOT NULL DEFAULT '0' COMMENT 'F3重开特许标记：1补评/返工任务，提交成功清0',
  `CLOSESOURCE` varchar(1) NOT NULL DEFAULT '1' COMMENT 'F3关闭来源：1关窗定格、2管理员人工关闭',
  `FORCEFLAG` varchar(1) NOT NULL DEFAULT '0' COMMENT 'F3护栏强制放行：1已强制放行，按任务一次性，提交成功清0',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_etask_biz` (`SHEETID`,`UNITID`,`RATERKEY`),
  KEY `idx_perf_etask_rater_state` (`RATERKEY`,`TSTATE`),
  KEY `idx_perf_etask_cycleid` (`CYCLEID`),
  KEY `idx_perf_etask_cycle_unit` (`CYCLEID`,`UNITID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_etask 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_etask` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_etask` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_eunit 结构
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
  `UNITAGGR` varchar(256) NOT NULL DEFAULT 'avg' COMMENT '单元内聚合：avg/trimmean/median/count_ratio（蛇形小写）或expr:模板（P3执行）',
  `ITEMAGG` varchar(32) NOT NULL DEFAULT 'weighted_sum' COMMENT '票内汇总（指标→本单元票）：weighted_sum/avg/sum/formula',
  `FORMULAITEM` varchar(2048) DEFAULT NULL COMMENT '指标汇总公式（ITEMAGG=formula 生效）',
  `ANONYMOUS` varchar(1) NOT NULL DEFAULT '0' COMMENT '匿名评价：1匿名、0实名；1/2/5型禁用',
  `WEIGHT` decimal(9,4) DEFAULT NULL COMMENT '单元权重（%），下级汇总=加权综合时生效；NULL按0并出warning；单单元组默认100（P2-16）',
  `RATABLEJSON` text COMMENT '字段级共填（P2-17/P2-26）：{gitemId:{echo,values[]}}；缺省=独立填写全值可评；删挂接同事务清理本键（F4b接线）',
  `SORTCODE` int(11) NOT NULL COMMENT '位次（作用域=GROUPID 同组内）',
  `SHOWVALUEJSON` text COMMENT '回显字段（P4-echo）：{gitemId:{values[]}}只读看前排，全类型，与RATABLEJSON独立',
  `SHOWROWLOCK` varchar(1) NOT NULL DEFAULT '0' COMMENT '锁行：1=动态指标禁增删行仅回显行',
  `WINDJSON` text COMMENT '评价窗口（F2c-1 从评价组下沉到单元）：{start,end} 相对考核结束日 D±N 偏移；空=不自动建行，管理员手动建窗',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_eunit_proj_unitkey` (`PROJECTID`,`UNITKEY`),
  KEY `idx_perf_eunit_projectid` (`PROJECTID`),
  KEY `idx_perf_eunit_groupid` (`GROUPID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_eunit 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_eunit` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_eunit` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_gitem 结构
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
  `VETO` varchar(1) NOT NULL DEFAULT '0' COMMENT '否决开关：1本挂接带否决配置、0无',
  `VETOJSON` text COMMENT '否决配置（分数操作+人工审议复选模型，见P2-详设§5.5）；VETO=1必填',
  `SNAPJSON` text COMMENT '指标定义快照（选项/名称等冻结），P2恒NULL，唯一写入点=P4周期启动',
  `SCOREFORMULA` varchar(2048) DEFAULT NULL COMMENT 'R13挂接级得分公式覆盖（P3-F2）：非空=本挂接专用，NULL=用指标库公式',
  `SORTCODE` int(11) NOT NULL COMMENT '位次（作用域=GROUPID 同组内）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_gitem_group_ind` (`GROUPID`,`INDID`),
  KEY `idx_perf_gitem_indid` (`INDID`),
  KEY `idx_perf_gitem_projectid` (`PROJECTID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_gitem 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_gitem` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_gitem` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_group 结构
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
  `GRPKEY` varchar(64) NOT NULL COMMENT '分组key（小写法+黑名单），项目内唯一，创建后锁定；根组=root_+8位短码',
  `NAME` varchar(256) NOT NULL COMMENT '分组名（根组默认"总分"，可改名）',
  `GROUPTYPE` varchar(1) NOT NULL COMMENT '组类型：1聚合组、2环评组、3引用组、4共评组（F7，全组共填一张当前表；2/4为叶组不挂子组）；根组恒1',
  `WEIGHT` decimal(9,4) DEFAULT NULL COMMENT '在父聚合组眼中的权重（%）；根组恒NULL；NULL按0入合计并出warning（P2-7）',
  `MAXSCORE` decimal(18,4) DEFAULT NULL COMMENT '组上限分，NULL=不限',
  `MINSCORE` decimal(9,4) DEFAULT '0.0000' COMMENT '组下限分（R43）：默认0不倒扣；配负数=允许组分扣到该分',
  `CAPPLUS` decimal(9,4) DEFAULT NULL COMMENT '正向加减分累计上限（R5/F3）：NULL=不限',
  `CAPMINUS` decimal(9,4) DEFAULT NULL COMMENT '负向加减分累计上限（绝对值；R5/F3）：NULL=不限',
  `INITSCORE` decimal(18,4) NOT NULL DEFAULT '0.0000' COMMENT '起始分',
  `FORMULA` varchar(2048) DEFAULT NULL COMMENT '组级公式；空=默认权重加权和（聚合组=直接子组WEIGHT，单单元评价组=指标WEIGHT；多单元评价组必填，P2-7）；P2静态校验P3执行',
  `CHILDAGGR` varchar(32) NOT NULL DEFAULT 'weighted_sum' COMMENT '下级汇总（P2-16）：weighted_sum按下级权重加权和（默认）/avg取平均（权重无效）/sum累加（可负,配合起始分扣减）/formula公式（F5）',
  `REFGROUPS` varchar(1024) DEFAULT NULL COMMENT '只读他组GRPKEY JSON数组，仅评价组',
  `PARAMJSON` text COMMENT '外部参数声明数组 [{key,source,prokey,defaultValue,missing}]；声明位=评价组，项目级命名空间（P2-12）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_group_proj_grpkey` (`PROJECTID`,`GRPKEY`),
  KEY `idx_perf_group_proj_tree` (`PROJECTID`,`TREECODE`),
  KEY `idx_perf_group_parentid` (`PARENTID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_group 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_group` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_group` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_group_refproject 结构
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
  `INSTAGGR` varchar(32) NOT NULL DEFAULT 'avg' COMMENT '多实例聚合：avg平均(默认)/sum累加/last取最近',
  `MISSINGPOLICY` varchar(16) NOT NULL DEFAULT 'skip' COMMENT '实例缺失：skip跳过(默认)/zero按0/block阻塞发布',
  `WEIGHT` decimal(9,4) DEFAULT NULL COMMENT '行权重（%），引用组CHILDAGGR=加权合计时生效',
  `SORTCODE` int(11) NOT NULL COMMENT '位次（作用域=GROUPID）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_refproj_group_ref` (`GROUPID`,`REFPROJECTID`),
  KEY `idx_perf_refproj_projectid` (`PROJECTID`),
  KEY `idx_perf_refproj_groupid` (`GROUPID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_group_refproject 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_group_refproject` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_group_refproject` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_indicator 结构
CREATE TABLE IF NOT EXISTS `perf_indicator` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `INDKEY` varchar(64) NOT NULL COMMENT '指标唯一key（公式参数第三段），保存时校验格式与保留词黑名单',
  `NAME` varchar(256) NOT NULL,
  `TARGETID` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '绑定目标（OKR的KR挂到O），不绑填NONE',
  `SCOREFORMULA` varchar(2048) DEFAULT NULL COMMENT '指标级得分公式（本批只存储，解析执行归P3）',
  `TAGS` varchar(512) DEFAULT NULL COMMENT '自由标签文本，逗号分隔（LIKE模糊检索用，D5；注意与perf_target.TAGS受维护key串语义不同，互见）',
  `CONTENT` text COMMENT '指标说明（富文本，不含图片附件）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_indicator_indkey` (`INDKEY`),
  KEY `idx_perf_indicator_targetid` (`TARGETID`),
  KEY `idx_perf_indicator_state` (`STATE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_indicator 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_indicator` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_indicator` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_interview 结构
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
  `CONTENTREV` int(11) NOT NULL DEFAULT '0' COMMENT '页面并发版本，点评人保存正文或显式重开递增',
  `RATERSIGN` varchar(1) NOT NULL DEFAULT '0' COMMENT '点评人确认标志（单方定稿，仅专用 sign 写）',
  `RATERREV` int(11) DEFAULT NULL COMMENT '考核者签署时的 CONTENTREV',
  `RATERHASH` varchar(64) DEFAULT NULL COMMENT '考核者签署内容规范化 JSON 的 SHA-256',
  `RATERTIME` varchar(14) DEFAULT NULL COMMENT '考核者签字时刻',
  `FINISHTIME` varchar(14) DEFAULT NULL COMMENT '点评人确认提交后写入；正常 sheet 同事务 7→8，特殊处理保持 9；重开清 NULL',
  `RATERCONTENT` mediumtext COMMENT '点评人富文本正文（后端白名单消毒）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_interview_sheet` (`SHEETID`),
  KEY `idx_perf_interview_interviewer` (`INTERVIEWERKEY`),
  KEY `idx_perf_interview_cycle_finish` (`CYCLEID`,`FINISHTIME`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COMMENT='点评面谈记录（P6-8 单方版：每 sheet 至多一条，点评人填写确认即完成，员工只读查看）';

-- 正在导出表  spl_trunk.perf_interview 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_interview` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_interview` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_itype 结构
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

-- 正在导出表  spl_trunk.perf_itype 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_itype` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_itype` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_itype_rel 结构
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

-- 正在导出表  spl_trunk.perf_itype_rel 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_itype_rel` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_itype_rel` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_ivalue 结构
CREATE TABLE IF NOT EXISTS `perf_ivalue` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `INDID` varchar(32) NOT NULL COMMENT '所属指标',
  `VALUEKEY` varchar(64) NOT NULL COMMENT '值key（小写字母开头；同指标唯一；公式第五段/AI占位符；单值默认value）',
  `NAME` varchar(128) NOT NULL COMMENT '值名称',
  `VALUETYPE` varchar(2) NOT NULL COMMENT '3数字、11选项单选、1文本、2长文本、4日期、7附件（同FormFieldType编码）',
  `MINVAL` decimal(18,6) DEFAULT NULL COMMENT '数字型下限，NULL=不限（其他型强制NULL）',
  `MAXVAL` decimal(18,6) DEFAULT NULL COMMENT '数字型上限，NULL=不限（其他型强制NULL）',
  `SCALE` int(11) DEFAULT NULL COMMENT '数字型小数位数（0=整数，0~6，空按默认2；其他型强制NULL）',
  `UNIT` varchar(32) DEFAULT NULL COMMENT '数字型计量单位',
  `OPTIONS` text COMMENT '选项型(11)清单JSON [{label,value,score}]，其他型NULL',
  `EXNAMES` varchar(256) DEFAULT NULL COMMENT '附件型(7)扩展名白名单（逗号分隔；空=全局白名单）',
  `ISREQUIRED` varchar(1) NOT NULL DEFAULT '0' COMMENT '1必填、0非必填（作用域按评价任务类型，P4定义）',
  `ISASSIST` varchar(1) NOT NULL DEFAULT '0' COMMENT '1佐证值、0计分值（R27：仅数字/选项型可标；佐证=照常录入留痕但不参与得分）',
  `INPUTTIP` varchar(200) DEFAULT NULL COMMENT '填写提示（纯文本≤200；管理员维护口径说明，展示在评价人录入控件下方；全类型通用；P2挂接层可覆盖）',
  `VALIDLEN` int(11) DEFAULT NULL COMMENT '文本族(1/2)值最大长度',
  `SORTCODE` int(11) NOT NULL COMMENT '位次（作用域=INDID）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_ivalue` (`INDID`,`VALUEKEY`),
  KEY `idx_perf_ivalue_indid` (`INDID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_ivalue 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_ivalue` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_ivalue` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_keyevent 结构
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
  `EVENTLEVEL` int(11) NOT NULL DEFAULT '1' COMMENT '事件等级（默认1，越大越重）',
  `CONTENT` varchar(1024) NOT NULL COMMENT '事件内容',
  PRIMARY KEY (`ID`),
  KEY `idx_perf_keyevent_sheet_date` (`SHEETID`,`EVENTDATE`),
  KEY `idx_perf_keyevent_cycle_type` (`CYCLEID`,`EVENTTYPE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_keyevent 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_keyevent` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_keyevent` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_project 结构
CREATE TABLE IF NOT EXISTS `perf_project` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `PUBSTATE` varchar(2) NOT NULL DEFAULT '0' COMMENT '发布状态：0草稿、1已发布；仅已发布可启动周期，方案配置保存后自动回0',
  `NOTE` varchar(512) DEFAULT NULL,
  `PROKEY` varchar(64) NOT NULL COMMENT '项目key（小写字母开头2~64位+保留词黑名单），全局唯一，创建后锁定，复制重新生成',
  `NAME` varchar(256) NOT NULL COMMENT '考核项目（方案）名称',
  `CATEGORYID` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '项目分类 perf_ptype.ID，未分类=NONE',
  `POSTSCOPE` text COMMENT '项目级适用岗位JSON [{id,name}]，空数组/NULL=全员（P4生成人群）',
  `CYCLETYPE` varchar(2) NOT NULL DEFAULT '2' COMMENT '周期节奏：0周、1月、2季、3半年、4年、5不定期（不规则周期，实例手工建档P4）',
  `CYCLEANCHOR` varchar(8) DEFAULT NULL COMMENT '周期锚点（P2-19）：0周=1~7(周一~周日)/1月=1~31(每月几日,短月取月末)/2季3半年4年=MM-dd(几月几日)；NULL=默认锚(周一/1日/1月1日)；5不定期恒NULL；实例名按窗口结束日所在自然周期',
  `NOGRADE` varchar(1) NOT NULL DEFAULT '0' COMMENT '不定档：1=不定档（无等级无DISTSCOPE，分数照算），0=正常定档（P2-9）',
  `NEEDCONFIRM` varchar(1) NOT NULL DEFAULT '0' COMMENT '目标确认：1=周期启动后进目标确认（绩效域自管，P2-11），0=免确认',
  `NEEDMGRCONFIRM` varchar(1) NOT NULL DEFAULT '1' COMMENT '需要上级复核：1是0否（F1b：仅NEEDCONFIRM=1有意义，0=仅本人确认启动置MGRCONFIRM=1占位）',
  `CONFIRMDAYS` int(11) DEFAULT NULL,
  `GRADEJSON` text COMMENT '等次配置信封 {grades,distScope,ratioRules,lastRules,eventRules,rounding,smallSample}；NOGRADE=1存空信封；P2只维护grades/distScope，余键信封冻结随P3',
  `PUBLISHDAYS` int(11) NOT NULL DEFAULT '5' COMMENT '结果公示工作日',
  `APPEALDAYS` int(11) NOT NULL DEFAULT '5' COMMENT '申诉工作日',
  `WARNJSON` text COMMENT '催办配置，P4，本期恒NULL',
  `INTERVIEWMODE` varchar(1) NOT NULL DEFAULT '0' COMMENT 'R4F 自动安排：0不安排/1直接上级/2指定人员',
  `INTERVIEWKEY` varchar(32) DEFAULT NULL COMMENT '统一指定面谈人登录名',
  `INTERVIEWNAME` varchar(64) DEFAULT NULL COMMENT '统一指定面谈人姓名快照',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_project_prokey` (`PROKEY`),
  KEY `idx_perf_project_categoryid` (`CATEGORYID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_project 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_project` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_project` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_ptype 结构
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

-- 正在导出表  spl_trunk.perf_ptype 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_ptype` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_ptype` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_public 结构
CREATE TABLE IF NOT EXISTS `perf_public` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL DEFAULT '1',
  `NOTE` varchar(512) DEFAULT NULL,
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

-- 正在导出表  spl_trunk.perf_public 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_public` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_public` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_rater_group 结构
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
  `RATERCOUNT` int(11) DEFAULT NULL COMMENT '评价人数N：候选>N随机取N、≤N全员、空=全员；HR圈定为建议人数',
  `MINRATER` int(11) DEFAULT NULL COMMENT '最少评价人数（P4-F1从perf_eunit上移；候选不足下限启动即记台账）',
  `SORTCODE` int(11) NOT NULL COMMENT '位次（作用域=PROJECTID，FarmSortUtils）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_rater_group_name` (`PROJECTID`,`NAME`),
  KEY `idx_perf_rater_group_projectid` (`PROJECTID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_rater_group 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_rater_group` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_rater_group` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_rater_list 结构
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

-- 正在导出表  spl_trunk.perf_rater_list 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_rater_list` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_rater_list` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_recalc_retry 结构
CREATE TABLE IF NOT EXISTS `perf_recalc_retry` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '骨架状态（恒1）',
  `SHEETID` varchar(32) NOT NULL COMMENT '考核表ID',
  `CYCLEID` varchar(32) NOT NULL COMMENT '周期ID（冗余，供强停/删除按周期收口）',
  `RETRYCOUNT` int(11) NOT NULL DEFAULT '0' COMMENT '已自动重试次数（0~5，耗尽转待人工）',
  `RSTATUS` varchar(1) NOT NULL DEFAULT '1' COMMENT '重试态：1待重试 2待人工（5次耗尽）',
  `LASTERROR` varchar(512) DEFAULT NULL COMMENT '上次失败摘要（截断512）',
  `NEXTRETRYTIME` varchar(14) NOT NULL COMMENT '下次允许重试时刻 yyyyMMddHHmmss',
  `ACTIVEGUARD` varchar(32) DEFAULT NULL COMMENT '活跃标记=SHEETID；待人工置NULL（uk多NULL不互斥范式）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_recalc_retry_active` (`SHEETID`,`ACTIVEGUARD`),
  KEY `idx_prr_due` (`RSTATUS`,`NEXTRETRYTIME`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COMMENT='重算失败自动重试队列（F5扫描器）';

-- 正在导出表  spl_trunk.perf_recalc_retry 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_recalc_retry` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_recalc_retry` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_resolve_fail 结构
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

-- 正在导出表  spl_trunk.perf_resolve_fail 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_resolve_fail` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_resolve_fail` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_rrule 结构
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

-- 正在导出表  spl_trunk.perf_rrule 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_rrule` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_rrule` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_rrun 结构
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
  `ATTEMPTS` int(11) NOT NULL DEFAULT '0' COMMENT '派发次数',
  `MATCHJSON` mediumtext COMMENT '命中证据：连续证据窗口/累计计数/历史摘要，不复制全量历史',
  `PARASJSON` text COMMENT '实际事件参数快照（静态+运行期合并过滤后）',
  `CLAIMTIME` varchar(14) DEFAULT NULL COMMENT '认领（0→1）时刻',
  `EMITTIME` varchar(14) DEFAULT NULL COMMENT '成功发射（→2）时刻',
  `LASTERROR` varchar(1024) DEFAULT NULL COMMENT '最近异常摘要（截断 1024）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_rrun_exec` (`EXECKEY`),
  KEY `idx_perf_rrun_cycle_state` (`CYCLEID`,`RSTATE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_rrun 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_rrun` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_rrun` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_rsnapshot_chunk 结构
CREATE TABLE IF NOT EXISTS `perf_rsnapshot_chunk` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL DEFAULT '1',
  `NOTE` varchar(512) DEFAULT NULL,
  `SNAPID` varchar(32) NOT NULL,
  `OWNERKIND` varchar(16) NOT NULL COMMENT 'VERSION/APPEAL/LOG',
  `OWNERID` varchar(32) NOT NULL,
  `CHUNKNO` int(11) NOT NULL,
  `CONTENT` mediumtext NOT NULL COMMENT 'UTF-8安全切分，单块不超过1MB',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_rsnapshot_chunk` (`SNAPID`,`CHUNKNO`),
  KEY `idx_perf_rsnapshot_owner` (`OWNERKIND`,`OWNERID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_rsnapshot_chunk 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_rsnapshot_chunk` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_rsnapshot_chunk` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_rversion 结构
CREATE TABLE IF NOT EXISTS `perf_rversion` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL DEFAULT '1',
  `NOTE` varchar(512) DEFAULT NULL,
  `CYCLEID` varchar(32) NOT NULL,
  `SHEETID` varchar(32) NOT NULL,
  `SOURCE` varchar(1) NOT NULL COMMENT '0评价收口/1校准/2申诉办结',
  `APPEALID` varchar(32) NOT NULL DEFAULT 'NONE',
  `VERSIONNO` int(11) NOT NULL,
  `RESULTREV` int(11) NOT NULL,
  `REASON` varchar(512) DEFAULT NULL,
  `CONFHASH` varchar(64) NOT NULL,
  `EXTHASH` varchar(64) NOT NULL,
  `SNAPJSON` text COMMENT '四份逻辑快照的定位/字节数/块数/SHA-256',
  `WARNJSON` text,
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_rversion_no` (`SHEETID`,`VERSIONNO`),
  KEY `idx_perf_rversion_cycle` (`CYCLEID`,`CTIME`),
  KEY `idx_perf_rversion_appeal` (`APPEALID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_rversion 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_rversion` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_rversion` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_rversion_item 结构
CREATE TABLE IF NOT EXISTS `perf_rversion_item` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL DEFAULT '1',
  `NOTE` varchar(512) DEFAULT NULL,
  `VERSIONID` varchar(32) NOT NULL,
  `CYCLEID` varchar(32) NOT NULL,
  `SHEETID` varchar(32) NOT NULL,
  `OBJNAME` varchar(64) NOT NULL,
  `IMPACTTYPE` varchar(1) NOT NULL COMMENT '1主对象/2联动影响',
  `BEFORESCORE` decimal(18,4) DEFAULT NULL,
  `AFTERSCORE` decimal(18,4) DEFAULT NULL,
  `BEFOREGRADE` varchar(16) DEFAULT NULL,
  `AFTERGRADE` varchar(16) DEFAULT NULL,
  `BEFOREORIGRADE` varchar(16) DEFAULT NULL,
  `AFTERORIGRADE` varchar(16) DEFAULT NULL,
  `BEFORERANK` int(11) DEFAULT NULL,
  `AFTERRANK` int(11) DEFAULT NULL,
  `BEFOREPENDING` varchar(64) DEFAULT NULL,
  `AFTERPENDING` varchar(64) DEFAULT NULL,
  `BEFOREEVIDENCE` text,
  `AFTEREVIDENCE` text,
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_rversion_item` (`VERSIONID`,`SHEETID`),
  KEY `idx_perf_rversion_item_sheet` (`SHEETID`,`CTIME`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_rversion_item 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_rversion_item` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_rversion_item` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_score 结构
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

-- 正在导出表  spl_trunk.perf_score 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_score` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_score` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_shared_score 结构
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

-- 正在导出表  spl_trunk.perf_shared_score 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_shared_score` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_shared_score` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_sheet 结构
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
  `OBJKEY` varchar(32) NOT NULL COMMENT '被考核对象：个人=loginname、机构=机构ID',
  `OBJNAME` varchar(64) NOT NULL COMMENT '被考核对象姓名/机构名（启动时冗余）',
  `ORGID` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '考核时点机构快照ID（调岗不重算，域模型§7.3）',
  `ORGNAME` varchar(256) DEFAULT NULL COMMENT '机构名快照',
  `POSTID` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '考核时点主岗快照ID',
  `POSTNAME` varchar(128) DEFAULT NULL COMMENT '主岗名快照',
  `MGRKEY` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '启动时点直属上级loginname快照（仅供目标确认；NONE=只能管理员强制确认）',
  `SSTATE` varchar(2) NOT NULL DEFAULT '1' COMMENT '表态：1待目标确认、2执行中、3待评价、4评价中、5待校准、6待面谈、7待本人确认、8已完成、9特殊处理',
  `TOTALSCORE` decimal(18,4) DEFAULT NULL COMMENT '综合得分（重算回写，4位小数）',
  `REVISION` int(11) NOT NULL DEFAULT '0' COMMENT '乐观锁版本（CAS重算冲突重试）',
  `COEF` decimal(9,4) NOT NULL DEFAULT '1.0000' COMMENT '负荷与价值系数（默认1；{sheet.coef}引用，仅公式显式引用时参与）',
  `GRADE` varchar(16) DEFAULT NULL COMMENT '校准后等次key（特殊处理/未入档为 NULL）',
  `ORIGRADE` varchar(16) DEFAULT NULL COMMENT '校准前等次（无对照等次为 NULL）',
  `RANKNO` int(11) DEFAULT NULL COMMENT '分布范围内排位（P5；避开保留字RANK）',
  `RESULTJSON` mediumtext COMMENT '冻结resigned/应出分判定与当前定档解释（P5；历史参与判定读取resigned）',
  `EXEMPTTYPE` varchar(2) NOT NULL DEFAULT '0' COMMENT '特殊处理：0正常、1试用期不定档、2病事假超半年、3立案未结、4其他',
  `SELFCONFIRM` varchar(1) NOT NULL DEFAULT '0' COMMENT '本人目标确认：1已确认、0未确认',
  `SELFCONFIRMTIME` varchar(14) DEFAULT NULL COMMENT '本人确认时间',
  `MGRCONFIRM` varchar(1) NOT NULL DEFAULT '0' COMMENT '上级复核：1已复核、0未复核',
  `MGRCONFIRMTIME` varchar(14) DEFAULT NULL COMMENT '上级复核时间',
  `ARCHSTATJSON` text COMMENT '归档时生成的人员级轻量统计摘要，非归档为空',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_sheet_obj` (`CYCLEID`,`OBJKEY`),
  KEY `idx_perf_sheet_cycle_state` (`CYCLEID`,`SSTATE`),
  KEY `idx_perf_sheet_objkey` (`OBJKEY`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_sheet 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_sheet` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_sheet` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_talign 结构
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

-- 正在导出表  spl_trunk.perf_talign 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_talign` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_talign` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_target 结构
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
  `VISRANGE` varchar(2) NOT NULL DEFAULT '2' COMMENT '可见范围：1全员公开（OKR默认）、2按数据权限（KPI默认，P6门户侧落地过滤）',
  `TAGS` varchar(512) DEFAULT NULL COMMENT '目标标签（perf_ttag.TAGKEY逗号串，FIND_IN_SET精确匹配；注意与perf_indicator.TAGS自由文本语义不同，互见）',
  `CONTENT` text COMMENT '目标描述（富文本，不含图片附件）',
  `VERSION` int(11) NOT NULL DEFAULT '1' COMMENT '当前版本号，业务字段变更+1',
  PRIMARY KEY (`ID`),
  KEY `idx_perf_target_parentid` (`PARENTID`),
  KEY `idx_perf_target_treecode` (`TREECODE`),
  KEY `idx_perf_target_psort` (`PARENTID`,`SORTCODE`),
  KEY `idx_perf_target_ownerkey` (`OWNERKEY`),
  KEY `idx_perf_target_orgid` (`ORGID`),
  KEY `idx_perf_target_postid` (`POSTID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_target 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_target` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_target` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_tdata 结构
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
  `PERSONJSON` mediumtext COMMENT '套级被评人档案 {persons:[{objkey,orgid,postid,coef,exempttype,resigned,gradeParams,events:[{type,key,level,date}]}]}；objkey=任意标签名（各组数据归组键，不要求真人），属性全可选（orgid/postid 仅 DISTSCOPE=2/3/4 分段方案需要）；删人=级联清该人全部票与引用分',
  `PARAMVALS` text COMMENT '套级引用参数值 {paramKey:分}（参数声明在各组 PARAMJSON、引擎入参在项目顶层，故值必须套级；与 EngineInput.paramValues 同构）',
  PRIMARY KEY (`ID`),
  KEY `idx_perf_tdata_projectid` (`PROJECTID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_tdata 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_tdata` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_tdata` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_tdata_group 结构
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

-- 正在导出表  spl_trunk.perf_tdata_group 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_tdata_group` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_tdata_group` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_treview 结构
CREATE TABLE IF NOT EXISTS `perf_treview` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL DEFAULT '1' COMMENT '骨架状态（恒1；作废走 TSTATE=9 不占此列）',
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(256) NOT NULL COMMENT '盘点项目名称',
  `TSTATE` varchar(2) NOT NULL DEFAULT '0' COMMENT '业务态：0草稿、1盘点中、2已定稿、9作废',
  `CYCLEXID` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '横轴绑定周期ID，不绑=NONE',
  `CYCLEYID` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '纵轴绑定周期ID，不绑=NONE',
  `AXISXJSON` text NOT NULL COMMENT '横轴配置快照（档/绑定等次/配额，JSON 串）',
  `AXISYJSON` text NOT NULL COMMENT '纵轴配置快照（结构同 AXISXJSON）',
  `SCOPESNAPJSON` mediumtext COMMENT '圈人条件快照（可空：第二步建档尚未圈人）：{orgs,posts,managers:[{managerKey,directOnly}],users}',
  `QUOTAJSON` text COMMENT '格子配额（key=横档位次,纵档位次；0不限/1人数/2比例）',
  `REVISION` int(11) NOT NULL DEFAULT '0' COMMENT '项目级乐观锁版本（两人同改配置互斥）',
  PRIMARY KEY (`ID`),
  KEY `idx_perf_treview_tstate` (`TSTATE`,`STATE`),
  KEY `idx_perf_treview_cuser` (`CUSERKEY`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_treview 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_treview` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_treview` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_treview_audit 结构
CREATE TABLE IF NOT EXISTS `perf_treview_audit` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `TREVIEWID` varchar(32) NOT NULL COMMENT '项目 ID',
  `MEMBERKEY` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '人员KEY；项目级动作（定稿/重算/作废）=NONE',
  `OPERKEY` varchar(32) NOT NULL COMMENT '操作人登录名',
  `OPERNAME` varchar(64) NOT NULL COMMENT '操作人姓名冗余',
  `ACTION` varchar(32) NOT NULL COMMENT 'MOVE/PLACE/RESTORE/RECALC/TAG/REMOVE/FINALIZE/REOPEN/VOID/MEMBER_REVISE',
  `BEFOREVAL` varchar(128) DEFAULT NULL COMMENT '从格/原值（坐标 binX,binY 或标签 key）',
  `AFTERVAL` varchar(128) DEFAULT NULL COMMENT '到格/新值',
  `REASON` varchar(512) DEFAULT NULL COMMENT '调整理由（选填不强制，TR-9）',
  PRIMARY KEY (`ID`),
  KEY `idx_perf_treview_audit_tid` (`TREVIEWID`,`CTIME`),
  KEY `idx_perf_treview_audit_mkey` (`MEMBERKEY`),
  KEY `idx_perf_treview_audit_oper` (`OPERKEY`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_treview_audit 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_treview_audit` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_treview_audit` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_treview_cell 结构
CREATE TABLE IF NOT EXISTS `perf_treview_cell` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL DEFAULT '1',
  `NOTE` varchar(512) DEFAULT NULL,
  `TREVIEWID` varchar(32) NOT NULL COMMENT '盘点项目 ID',
  `MEMBERKEY` varchar(32) NOT NULL COMMENT '人员 KEY',
  `GRADEX` varchar(16) NOT NULL DEFAULT 'NONE' COMMENT '横轴源等次 key，无=NONE',
  `GRADEY` varchar(16) NOT NULL DEFAULT 'NONE' COMMENT '纵轴源等次 key，无=NONE',
  `MISSX` varchar(2) NOT NULL DEFAULT '0' COMMENT '横轴缺数态：0有等次、1依法不定档、2无考核数据',
  `MISSY` varchar(2) NOT NULL DEFAULT '0' COMMENT '纵轴缺数态，取值同 MISSX',
  `ORIGX` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '系统原始格横轴档ID（binId），无=NONE',
  `ORIGY` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '系统原始格纵轴档ID，无=NONE',
  `CURX` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '当前格横轴档ID，未归置=NONE',
  `CURY` varchar(32) NOT NULL DEFAULT 'NONE' COMMENT '当前格纵轴档ID，未归置=NONE',
  `SOURCETYPE` varchar(2) NOT NULL DEFAULT '1' COMMENT '1自动落格、2被拖动过、3纯人工安置',
  `REVISION` int(11) NOT NULL DEFAULT '0' COMMENT '行级乐观锁（专用 CAS 语句更新，不走通用 update）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_treview_cell` (`TREVIEWID`,`MEMBERKEY`),
  KEY `idx_perf_treview_cell_cur` (`TREVIEWID`,`CURX`,`CURY`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_treview_cell 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_treview_cell` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_treview_cell` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_treview_member 结构
CREATE TABLE IF NOT EXISTS `perf_treview_member` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL DEFAULT '1' COMMENT '1在名单、0移出（TR-32 软删留痕，重新加入复活此位）',
  `NOTE` varchar(512) DEFAULT NULL,
  `TREVIEWID` varchar(32) NOT NULL COMMENT '盘点项目 ID',
  `MEMBERKEY` varchar(32) NOT NULL COMMENT '人员登录名（锚定 KEY，TR-29）',
  `NAMESNAP` varchar(64) NOT NULL COMMENT '入册姓名冗余（账号注销兜底）',
  `ORGNAMESNAP` varchar(256) NOT NULL COMMENT '入册机构名冗余',
  `POSTNAMESNAP` varchar(256) NOT NULL COMMENT '入册主岗名冗余',
  `JOINSOURCE` varchar(16) NOT NULL COMMENT '末次入册方式：org/post/manager/manual/import',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_treview_member` (`TREVIEWID`,`MEMBERKEY`),
  KEY `idx_perf_treview_member_mkey` (`MEMBERKEY`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_treview_member 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_treview_member` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_treview_member` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_treview_tag 结构
CREATE TABLE IF NOT EXISTS `perf_treview_tag` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL DEFAULT '1' COMMENT '1有效、0撤标软删',
  `NOTE` varchar(512) DEFAULT NULL,
  `TREVIEWID` varchar(32) NOT NULL COMMENT '项目 ID（隔离边界，跨项目互不可见）',
  `MEMBERKEY` varchar(32) NOT NULL COMMENT '人员 KEY',
  `TAGKEY` varchar(32) NOT NULL COMMENT '字典项 KEYID（字典实体 PERF_TALENT_TAG）',
  `TAGNAMESNAP` varchar(64) NOT NULL COMMENT '标签名称冗余快照（字典删改防悬空，L2）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_treview_tag` (`TREVIEWID`,`MEMBERKEY`,`TAGKEY`),
  KEY `idx_perf_treview_tag_mkey` (`MEMBERKEY`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_treview_tag 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_treview_tag` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_treview_tag` ENABLE KEYS */;

-- 导出  表 spl_trunk.perf_ttag 结构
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
  `COLOR` varchar(16) DEFAULT NULL COMMENT '色板标识：BLUE/GREEN/PURPLE/CYAN/GRAY（空=默认色；红橙=警戒专用不入板，守HR门户配色纪律）',
  `SORTCODE` int(11) NOT NULL COMMENT '位次（作用域=全表）',
  PRIMARY KEY (`ID`),
  UNIQUE KEY `uk_perf_ttag_tagkey` (`TAGKEY`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.perf_ttag 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `perf_ttag` DISABLE KEYS */;
/*!40000 ALTER TABLE `perf_ttag` ENABLE KEYS */;

-- 导出  表 spl_trunk.skc_know 结构
CREATE TABLE IF NOT EXISTS `skc_know` (
  `ID` varchar(32) NOT NULL,
  `TITLE` varchar(256) NOT NULL,
  `DOCDESCRIBE` varchar(1024) DEFAULT NULL,
  `KNOWMODEL` varchar(2) DEFAULT NULL COMMENT '知识模型：文档知识，资源知识',
  `AUTHOR` varchar(64) DEFAULT NULL,
  `PUBTIME` varchar(14) NOT NULL,
  `SOURCE` varchar(512) DEFAULT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、2待审核、3归档、9删除',
  `CTIME` varchar(16) NOT NULL,
  `ETIME` varchar(16) NOT NULL,
  `CUSERNAME` varchar(64) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERNAME` varchar(64) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `PCONTENT` varchar(128) DEFAULT NULL,
  `RUNINFOID` varchar(32) NOT NULL,
  `SYNCID` varchar(32) NOT NULL,
  `VERSIONID` varchar(32) NOT NULL,
  `SNO` int(11) DEFAULT NULL COMMENT '通过该检索号可以精确查找知识',
  `VALIDITYS` varchar(14) DEFAULT NULL,
  `VALIDITYE` varchar(14) DEFAULT NULL,
  `EDITPOP` varchar(2) NOT NULL,
  PRIMARY KEY (`ID`),
  KEY `IDX_KNOW_CUKEY_STATE_ET` (`CUSERKEY`,`STATE`,`ETIME`),
  KEY `idx_skc_know_ctime` (`CTIME`),
  KEY `idx_skc_know_state` (`STATE`),
  KEY `idx_skc_know_cuserkey` (`CUSERKEY`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.skc_know 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `skc_know` DISABLE KEYS */;
/*!40000 ALTER TABLE `skc_know` ENABLE KEYS */;

-- 导出  表 spl_trunk.skc_know_file 结构
CREATE TABLE IF NOT EXISTS `skc_know_file` (
  `ID` varchar(32) NOT NULL,
  `FILEID` varchar(32) NOT NULL,
  `KNOWID` varchar(32) NOT NULL,
  `VERSIONID` varchar(32) NOT NULL,
  `TYPE` varchar(32) NOT NULL COMMENT '1唯一文档，2附件',
  `EXNAME` varchar(32) NOT NULL,
  `MARK` varchar(256) DEFAULT NULL,
  PRIMARY KEY (`ID`),
  KEY `IDX_KNOW_FILE_KNOWID_VERSIONID_TYPE` (`KNOWID`,`VERSIONID`,`TYPE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.skc_know_file 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `skc_know_file` DISABLE KEYS */;
/*!40000 ALTER TABLE `skc_know_file` ENABLE KEYS */;

-- 导出  表 spl_trunk.skc_know_tag 结构
CREATE TABLE IF NOT EXISTS `skc_know_tag` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `TAGKEY` varchar(256) DEFAULT NULL,
  `TYPE` varchar(1) NOT NULL COMMENT '1系统绑定，2系统可选，3自定义',
  `TITLE` varchar(256) DEFAULT NULL,
  `KNOWID` varchar(32) NOT NULL,
  `TAGTYPEID` varchar(32) DEFAULT NULL,
  `TAGTYPESORT` int(11) DEFAULT NULL,
  PRIMARY KEY (`ID`),
  KEY `IDX_KNOWID` (`KNOWID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.skc_know_tag 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `skc_know_tag` DISABLE KEYS */;
/*!40000 ALTER TABLE `skc_know_tag` ENABLE KEYS */;

-- 导出  表 spl_trunk.skc_know_type 结构
CREATE TABLE IF NOT EXISTS `skc_know_type` (
  `ID` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `KNOWID` varchar(32) NOT NULL,
  `TYPEID` varchar(32) NOT NULL,
  PRIMARY KEY (`ID`),
  KEY `IDX_KNOW_TYPE_KNOWID` (`KNOWID`),
  KEY `IDX_KNOW_TYPE_TYPEID_KNOWID` (`TYPEID`,`KNOWID`),
  KEY `idx_skc_know_type_typeid` (`TYPEID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.skc_know_type 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `skc_know_type` DISABLE KEYS */;
/*!40000 ALTER TABLE `skc_know_type` ENABLE KEYS */;

-- 导出  表 spl_trunk.skc_know_version 结构
CREATE TABLE IF NOT EXISTS `skc_know_version` (
  `ID` varchar(32) NOT NULL,
  `TITLE` varchar(256) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1在用内容,2.版本存档',
  `CTIME` varchar(16) NOT NULL,
  `CUSERNAME` varchar(64) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `PCONTENT` varchar(128) DEFAULT NULL,
  `KNOWID` varchar(32) NOT NULL,
  `DOCDESCRIBE` varchar(1024) DEFAULT NULL,
  `TYPEIDS` varchar(1024) DEFAULT NULL,
  `TAGKEYS` varchar(1024) DEFAULT NULL,
  `VALIDITYS` varchar(14) DEFAULT NULL,
  `VALIDITYE` varchar(14) DEFAULT NULL,
  `EUSERNAME` varchar(64) DEFAULT NULL,
  `EUSERKEY` varchar(32) DEFAULT NULL,
  `ETIME` varchar(14) DEFAULT NULL,
  PRIMARY KEY (`ID`),
  KEY `IDX_KNOWID` (`KNOWID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.skc_know_version 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `skc_know_version` DISABLE KEYS */;
/*!40000 ALTER TABLE `skc_know_version` ENABLE KEYS */;

-- 导出  表 spl_trunk.skc_tag 结构
CREATE TABLE IF NOT EXISTS `skc_tag` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(256) NOT NULL,
  `TAGKEY` varchar(256) DEFAULT NULL,
  `SORTCODE` int(11) NOT NULL,
  `HASPOP` varchar(2) NOT NULL,
  `HASTEMT` varchar(2) NOT NULL,
  `IMGID` varchar(32) DEFAULT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.skc_tag 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `skc_tag` DISABLE KEYS */;
/*!40000 ALTER TABLE `skc_tag` ENABLE KEYS */;

-- 导出  表 spl_trunk.skc_tag_category 结构
CREATE TABLE IF NOT EXISTS `skc_tag_category` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(256) NOT NULL,
  `SORTCODE` int(11) NOT NULL,
  `APPMODEL` varchar(256) DEFAULT NULL,
  `TAGLEVEL` varchar(32) DEFAULT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.skc_tag_category 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `skc_tag_category` DISABLE KEYS */;
/*!40000 ALTER TABLE `skc_tag_category` ENABLE KEYS */;

-- 导出  表 spl_trunk.skc_tag_category_rel 结构
CREATE TABLE IF NOT EXISTS `skc_tag_category_rel` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `TAGID` varchar(32) NOT NULL,
  `CATEGORYID` varchar(32) NOT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.skc_tag_category_rel 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `skc_tag_category_rel` DISABLE KEYS */;
/*!40000 ALTER TABLE `skc_tag_category_rel` ENABLE KEYS */;

-- 导出  表 spl_trunk.skc_tag_type 结构
CREATE TABLE IF NOT EXISTS `skc_tag_type` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(256) NOT NULL,
  `SORTCODE` int(11) NOT NULL,
  `PARENTID` varchar(32) NOT NULL,
  `TREECODE` varchar(512) NOT NULL,
  `TAGKEY` varchar(256) NOT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.skc_tag_type 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `skc_tag_type` DISABLE KEYS */;
/*!40000 ALTER TABLE `skc_tag_type` ENABLE KEYS */;

-- 导出  表 spl_trunk.skc_type 结构
CREATE TABLE IF NOT EXISTS `skc_type` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(256) NOT NULL,
  `SORTCODE` int(11) NOT NULL,
  `PARENTID` varchar(32) NOT NULL,
  `TREECODE` varchar(512) NOT NULL,
  `KNOWNUM` int(11) NOT NULL,
  `SORTMODEL` varchar(14) NOT NULL,
  `STYLEKEY` varchar(256) DEFAULT NULL,
  `IMGID` varchar(32) DEFAULT NULL,
  `VIEWMODEL` varchar(14) DEFAULT NULL,
  PRIMARY KEY (`ID`),
  KEY `idx_skc_type_parentid` (`PARENTID`),
  KEY `idx_skc_type_treecode` (`TREECODE`),
  KEY `idx_skc_type_parent_sort` (`PARENTID`,`SORTCODE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.skc_type 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `skc_type` DISABLE KEYS */;
/*!40000 ALTER TABLE `skc_type` ENABLE KEYS */;

-- 导出  表 spl_trunk.skc_type_tag 结构
CREATE TABLE IF NOT EXISTS `skc_type_tag` (
  `ID` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `TAGID` varchar(32) NOT NULL,
  `TYPEID` varchar(32) NOT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.skc_type_tag 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `skc_type_tag` DISABLE KEYS */;
/*!40000 ALTER TABLE `skc_type_tag` ENABLE KEYS */;

-- 导出  表 spl_trunk.social_comment 结构
CREATE TABLE IF NOT EXISTS `social_comment` (
  `ID` varchar(32) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `CTIME` varchar(16) NOT NULL,
  `CONTENT` varchar(2048) NOT NULL,
  `UPNUM` int(11) NOT NULL,
  `DOWNNUM` int(11) NOT NULL,
  `PARENTID` varchar(32) DEFAULT NULL,
  `RID` varchar(32) DEFAULT NULL,
  `APPID` varchar(32) NOT NULL,
  `APPMODEL` varchar(32) NOT NULL,
  PRIMARY KEY (`ID`),
  KEY `IDX_SOCIAL_COMMENT_PARENTID` (`PARENTID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.social_comment 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `social_comment` DISABLE KEYS */;
/*!40000 ALTER TABLE `social_comment` ENABLE KEYS */;

-- 导出  表 spl_trunk.social_evalu 结构
CREATE TABLE IF NOT EXISTS `social_evalu` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(16) NOT NULL,
  `ETIME` varchar(16) DEFAULT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) DEFAULT NULL,
  `APPID` varchar(32) NOT NULL,
  `APPMODEL` varchar(32) NOT NULL,
  `POINT` int(11) NOT NULL,
  PRIMARY KEY (`ID`),
  UNIQUE KEY `UK_SOCIAL_EVALU_USER_APP` (`CUSERKEY`,`APPMODEL`,`APPID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.social_evalu 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `social_evalu` DISABLE KEYS */;
/*!40000 ALTER TABLE `social_evalu` ENABLE KEYS */;

-- 导出  表 spl_trunk.social_info 结构
CREATE TABLE IF NOT EXISTS `social_info` (
  `ID` varchar(32) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `COMMENTNUM` int(11) NOT NULL,
  `EVALUNUM` int(11) NOT NULL,
  `EVALUSUM` int(11) NOT NULL,
  `VISITNUM` int(11) NOT NULL,
  `JOINNUM` int(11) NOT NULL,
  `BOOKNUM` int(11) NOT NULL,
  `SHARENUM` int(11) NOT NULL,
  `FAVORNUM` int(11) NOT NULL,
  `VERSIONNUM` int(11) NOT NULL,
  `APPID` varchar(256) DEFAULT NULL,
  `APPMODEL` varchar(32) NOT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.social_info 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `social_info` DISABLE KEYS */;
/*!40000 ALTER TABLE `social_info` ENABLE KEYS */;

-- 导出  表 spl_trunk.social_join 结构
CREATE TABLE IF NOT EXISTS `social_join` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(16) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `APPID` varchar(256) DEFAULT NULL,
  `APPMODEL` varchar(32) NOT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.social_join 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `social_join` DISABLE KEYS */;
/*!40000 ALTER TABLE `social_join` ENABLE KEYS */;

-- 导出  表 spl_trunk.social_share 结构
CREATE TABLE IF NOT EXISTS `social_share` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(16) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `APPID` varchar(32) NOT NULL,
  `APPMODEL` varchar(32) NOT NULL,
  `NAME` varchar(256) NOT NULL,
  `SHARETYPE` varchar(2) NOT NULL,
  `SHARELIVE` int(11) NOT NULL,
  `VISITNUM` int(11) NOT NULL,
  `SHAREKEY` varchar(32) NOT NULL,
  `SHARESECRET` varchar(32) DEFAULT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.social_share 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `social_share` DISABLE KEYS */;
/*!40000 ALTER TABLE `social_share` ENABLE KEYS */;

-- 导出  表 spl_trunk.spl_demo_task 结构
CREATE TABLE IF NOT EXISTS `spl_demo_task` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL COMMENT '1开放、0禁用、9删除',
  `NOTE` varchar(512) DEFAULT NULL,
  `TITLE` varchar(256) NOT NULL,
  `TYPE` varchar(2) DEFAULT NULL COMMENT '1日常、2重点、3临时',
  `CONTENT` text,
  `PLANDATE` varchar(8) DEFAULT NULL,
  PRIMARY KEY (`ID`),
  KEY `idx_spl_demo_task_state` (`STATE`),
  KEY `idx_spl_demo_task_type` (`TYPE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.spl_demo_task 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `spl_demo_task` DISABLE KEYS */;
/*!40000 ALTER TABLE `spl_demo_task` ENABLE KEYS */;

-- 导出  表 spl_trunk.spl_demo_type 结构
CREATE TABLE IF NOT EXISTS `spl_demo_type` (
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
  `CODE` varchar(64) DEFAULT NULL,
  PRIMARY KEY (`ID`),
  KEY `idx_spl_demo_type_parentid` (`PARENTID`),
  KEY `idx_spl_demo_type_treecode` (`TREECODE`),
  KEY `idx_spl_demo_type_parent_sort` (`PARENTID`,`SORTCODE`),
  KEY `idx_spl_demo_type_state` (`STATE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.spl_demo_type 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `spl_demo_type` DISABLE KEYS */;
/*!40000 ALTER TABLE `spl_demo_type` ENABLE KEYS */;

-- 导出  表 spl_trunk.user_emsg_event 结构
CREATE TABLE IF NOT EXISTS `user_emsg_event` (
  `ID` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(256) NOT NULL,
  `OBJECTTYPE` varchar(128) NOT NULL,
  `ACTIONTYPE` varchar(128) NOT NULL,
  `MSGTITLE` varchar(512) NOT NULL,
  `MSGCONTENT` text NOT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.user_emsg_event 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `user_emsg_event` DISABLE KEYS */;
/*!40000 ALTER TABLE `user_emsg_event` ENABLE KEYS */;

-- 导出  表 spl_trunk.user_emsg_user 结构
CREATE TABLE IF NOT EXISTS `user_emsg_user` (
  `ID` varchar(32) NOT NULL,
  `RECEIVERTYPE` varchar(32) NOT NULL,
  `RECEIVERKEY` varchar(64) DEFAULT NULL,
  `EMSGEVENTID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(64) NOT NULL,
  `SKIPSELF` varchar(1) NOT NULL DEFAULT '0' COMMENT '是否跳过操作人:1-跳过,0-不跳（默认）',
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.user_emsg_user 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `user_emsg_user` DISABLE KEYS */;
/*!40000 ALTER TABLE `user_emsg_user` ENABLE KEYS */;

-- 导出  表 spl_trunk.user_message 结构
CREATE TABLE IF NOT EXISTS `user_message` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `READUSERKEY` varchar(32) NOT NULL,
  `CONTENT` varchar(1024) NOT NULL,
  `TITLE` varchar(256) NOT NULL,
  `READSTATE` varchar(2) NOT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.user_message 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `user_message` DISABLE KEYS */;
/*!40000 ALTER TABLE `user_message` ENABLE KEYS */;

-- 导出  表 spl_trunk.wdap2_convertor 结构
CREATE TABLE IF NOT EXISTS `wdap2_convertor` (
  `ID` varchar(32) NOT NULL,
  `CLASSKEY` varchar(512) NOT NULL,
  `SFILEMODEL` varchar(32) NOT NULL COMMENT '系统附件，图片集预览，PDF预览，图片预览',
  `TFILEMODEL` varchar(32) NOT NULL,
  `TITLE` varchar(64) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `PARAMS` text,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.wdap2_convertor 的数据：~19 rows (大约)
/*!40000 ALTER TABLE `wdap2_convertor` DISABLE KEYS */;
INSERT INTO `wdap2_convertor` (`ID`, `CLASSKEY`, `SFILEMODEL`, `TFILEMODEL`, `TITLE`, `STATE`, `NOTE`, `PARAMS`) VALUES
	('019d2ff769a6763d90720d0912b9f966', 'org.farm2.wdap.convertor.impl.CommandLineLibreOfficeConvertor', 'RESOURCE_FILE', 'NONE_FILE', 'LibreOffice 命令行转PDF', '1', '', '[{"field":"key","note":"将文件拷贝到目标模型:,段落文件:SEGMENT_FILE,文本文件:TEXT_FILE,缩略图文件夹:THUMBNAIL_FILE,Mp3音频文件:AUDIO_MP3_FILE,原始文件:RESOURCE_FILE,每页文本:PAGE_TEXT,未知文件:NONE_FILE,Mp4视频文件:VIDEO_MP4_FILE,HTML文件:HTML_FILE,图片册文件夹:IMGS_FILE,pdf文件:PDF_FILE","title":"目标文件类型","value":"PDF_FILE"}]'),
	('019d323fd6477fc097a9d271e4eb4f6d', 'org.farm2.wdap.convertor.impl.CommandLineLibreOfficeConvertor', 'RESOURCE_FILE', 'NONE_FILE', 'LibreOffice 命令行转HTML', '1', '', '[{"field":"key","note":"将文件拷贝到目标模型:段落文件:SEGMENT_FILE,文本文件:TEXT_FILE,缩略图文件夹:THUMBNAIL_FILE,Mp3音频文件:AUDIO_MP3_FILE,原始文件:RESOURCE_FILE,每页文本:PAGE_TEXT,未知文件:NONE_FILE,Mp4视频文件:VIDEO_MP4_FILE,HTML文件:HTML_FILE,图片册文件夹:IMGS_FILE,pdf文件:PDF_FILE","title":"目标文件类型","value":"HTML_FILE"}]'),
	('019d3cc5c4b274a5a6d7aa7fb57eab93', 'org.farm2.wdap.convertor.impl.PdfToTextByPageConvertor', 'PDF_FILE', 'PAGE_TEXT', 'PDF转分页JSON文本', '1', '', NULL),
	('01a0bda82fc974c9bd83a5bee6730c97', 'org.farm2.wdap.convertor.impl.ImageAIConvertor', 'RESOURCE_FILE', 'TEXT_FILE', 'AI解析图片', '1', '', NULL),
	('01a0bdda22b076f4a83dc0e7e6c1f63b', 'org.farm2.wdap.convertor.impl.ImagesAIConvertor', 'IMGS_FILE', 'TEXT_FILE', 'AI解析图片册', '1', '', NULL),
	('19faf5f6fef24fa0a281cb0fd81119ff', 'org.farm2.wdap.convertor.impl.PdfToImgConvertor', 'RESOURCE_FILE', 'IMGS_FILE', 'PDF转图片', '1', '', '[{"field":"dpi","note":"每英寸内包含的点数,打印所需的PDF文件通常需要较高DPI（如300 DPI或更高）而用于屏幕显示的PDF文件，72 DPI或96 DPI往往就足够了","title":"转换DPI","value":"96"},{"field":"img-max-width","note":"图片册左侧缩略图大小，默认150","title":"缩略图宽度","value":"150"},{"field":"img-min-width","note":"图片册右侧详情图大小，默认1000","title":"详情图宽度","value":"1000"}]'),
	('3151a415f6c6489da1fe3e561d163d8b', 'org.farm2.wdap.convertor.impl.HtmlToTextConvertor', 'HTML_FILE', 'TEXT_FILE', 'Html转文本(html模型)', '1', '', '[]'),
	('45c0c5d0a24641dc9671dd9698f7c261', 'org.farm2.wdap.convertor.impl.PdfToTextConvertor', 'RESOURCE_FILE', 'TEXT_FILE', 'PDF(原始)转文本', '1', '', '[]'),
	('5a9c027028794bcf9af9758fc1bcfae9', 'org.farm2.wdap.convertor.impl.PdfConvertor', 'RESOURCE_FILE', 'PDF_FILE', 'PDF复制预览', '1', '', NULL),
	('62a20675cd19416a8d2d32929eac032e', 'org.farm2.wdap.convertor.impl.CopyToFileModelConvertor', 'RESOURCE_FILE', 'NONE_FILE', '拷贝文件到HTML模型', '1', '', '[{"field":"key","note":"将文件拷贝到目标模型:,文本文件:TEXT_FILE,缩略图文件夹:THUMBNAIL_FILE,Mp3音频文件:AUDIO_MP3_FILE,原始文件:RESOURCE_FILE,未知文件:NONE_FILE,Mp4视频文件:VIDEO_MP4_FILE,HTML文件:HTML_FILE,图片册文件夹:IMGS_FILE,pdf文件:PDF_FILE","title":"目标文件类型","value":"HTML_FILE"}]'),
	('86ea6cce55ef4cc8bff12a56c3acc7a2', 'org.farm2.wdap.convertor.impl.ZipToTextConvertor', 'RESOURCE_FILE', 'TEXT_FILE', 'Zip转目录结构文本', '1', '', '[{"field":"ENCODE","note":"GBK或UTF-8","title":"编码","value":"gbk"}]'),
	('9c7c4c9be691445b909e75b9720dc1bb', 'org.farm2.wdap.convertor.impl.CopyToFileModelConvertor', 'RESOURCE_FILE', 'NONE_FILE', '拷贝文件到MP4模型', '1', '', '[{"field":"key","note":"将文件拷贝到目标模型:,文本文件:TEXT_FILE,缩略图文件夹:THUMBNAIL_FILE,原始文件:RESOURCE_FILE,未知文件:NONE_FILE,Mp4视频文件:VIDEO_MP4_FILE,图片册文件夹:IMGS_FILE,pdf文件:PDF_FILE","title":"目标文件类型","value":"VIDEO_MP4_FILE"}]'),
	('b8f536badfda4d3cb8f1d18636548a62', 'org.farm2.wdap.convertor.impl.TextSegmentConvertor', 'TEXT_FILE', 'SEGMENT_FILE', '文本分段', '1', '', '[{"field":"size","note":"每段最大长度100到300之间","title":"段落长度","value":"100"}]'),
	('bcdd5116065a4090bc99713aae04a1db', 'org.farm2.wdap.convertor.impl.PdfToTextConvertor', 'PDF_FILE', 'TEXT_FILE', 'PDF(模型)转文本', '1', '', '[]'),
	('bfea31f696cd4152a5350c9db0dcfbdc', 'org.farm2.wdap.convertor.impl.ImgThumbnailConvertor', 'RESOURCE_FILE', 'THUMBNAIL_FILE', '生成缩略图', '1', '', NULL),
	('c0b22b6b137940f79f597bc43d73ff52', 'org.farm2.wdap.convertor.impl.CopyToFileModelConvertor', 'RESOURCE_FILE', 'NONE_FILE', '拷贝文件到Mp3模型', '1', '', '[{"field":"key","note":"将文件拷贝到目标模型:,文本文件:TEXT_FILE,缩略图文件夹:THUMBNAIL_FILE,Mp3音频文件:AUDIO_MP3_FILE,原始文件:RESOURCE_FILE,未知文件:NONE_FILE,Mp4视频文件:VIDEO_MP4_FILE,图片册文件夹:IMGS_FILE,pdf文件:PDF_FILE","title":"目标文件类型","value":"AUDIO_MP3_FILE"}]'),
	('df5a9178578f4c93b98108520b80af35', 'org.farm2.wdap.convertor.impl.VideoToMp4Convertor', 'RESOURCE_FILE', 'VIDEO_MP4_FILE', '视频文件转换为Mp4', '1', '', '[{"field":"audio-codec","note":"可以选择音频编解码器，例如AAC","title":"音频编解码器","value":"AAC"},{"field":"video-codec","note":"设置视频编解码器为libx264（即H.264）","title":"视频编解码器","value":"libx264"},{"field":"video-bit-rate","note":"设置比特率，这里是2.5 Mbps","title":"视频比特率","value":"2500000"},{"field":"video-frame-rate","note":"设置帧率，这里是30 fps","title":"帧率","value":"30"}]'),
	('e10db2c914184d6a9479cd8d818df48e', 'org.farm2.wdap.convertor.impl.PdfToImgConvertor', 'PDF_FILE', 'IMGS_FILE', 'PDF转图片', '1', '', '[{"field":"dpi","note":"每英寸内包含的点数,打印所需的PDF文件通常需要较高DPI（如300 DPI或更高）而用于屏幕显示的PDF文件，72 DPI或96 DPI往往就足够了","title":"转换DPI","value":"96"},{"field":"img-max-width","note":"图片册左侧缩略图大小，默认150","title":"缩略图宽度","value":"150"},{"field":"img-min-width","note":"图片册右侧详情图大小，默认1000","title":"详情图宽度","value":"1000"}]'),
	('f4d6c71b9dd04f558c816a4ef2def619', 'org.farm2.wdap.convertor.impl.TextEncodeConvertor', 'RESOURCE_FILE', 'TEXT_FILE', '编码文本文件', '1', '', NULL);
/*!40000 ALTER TABLE `wdap2_convertor` ENABLE KEYS */;

-- 导出  表 spl_trunk.wdap2_extendfile 结构
CREATE TABLE IF NOT EXISTS `wdap2_extendfile` (
  `ID` varchar(32) NOT NULL,
  `TASKID` varchar(32) DEFAULT NULL,
  `FILEID` varchar(32) NOT NULL,
  `FILEMODEL` varchar(32) NOT NULL COMMENT '原文件，图片组，缩略图，PDf等',
  `VIEWIS` varchar(1) NOT NULL COMMENT '1可以0禁用',
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `RESOURCEKEY` varchar(32) NOT NULL,
  `SERVERID` varchar(32) NOT NULL COMMENT '方便集群部署',
  `CTIME` varchar(16) NOT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.wdap2_extendfile 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `wdap2_extendfile` DISABLE KEYS */;
/*!40000 ALTER TABLE `wdap2_extendfile` ENABLE KEYS */;

-- 导出  表 spl_trunk.wdap2_flow 结构
CREATE TABLE IF NOT EXISTS `wdap2_flow` (
  `ID` varchar(32) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `EUSERKEY` varchar(32) NOT NULL,
  `CUSERKEY` varchar(32) NOT NULL,
  `STATE` varchar(2) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `NAME` varchar(256) NOT NULL,
  `MODELKEYS` varchar(512) NOT NULL,
  `SIZEMIN` int(11) NOT NULL,
  `SIZEMAX` int(11) NOT NULL,
  `EXNAME` varchar(512) NOT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.wdap2_flow 的数据：~10 rows (大约)
/*!40000 ALTER TABLE `wdap2_flow` DISABLE KEYS */;
INSERT INTO `wdap2_flow` (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `MODELKEYS`, `SIZEMIN`, `SIZEMAX`, `EXNAME`) VALUES
	('01a0a7bb20ed709e9b1df8a8fe585a9b', '20250126210916', '20260916090138', 'sysadmin', 'sysadmin', '0', '', 'PDF文件原样预览', '', 1, 105088769, 'pdf'),
	('14f6f1c79dfd4fa99ba31ca8ec68e79c', '20250128223545', '20250130230945', 'sysadmin', 'sysadmin', '1', '', 'Office文件转换-Pdf', '', 1, 100000000, 'doc,docx,ppt,pptx'),
	('1542dd09278b4a5e97e8bf4fbd074c42', '20250130131131', '20250130152528', 'sysadmin', 'sysadmin', '1', '', 'Mp4文件转Mp4', '', 1, 508807312, 'mp4'),
	('33fe7edcea544910abbcbd17d0aeb955', '20250208223307', '20250208223307', 'sysadmin', 'sysadmin', '1', '', 'Html文件转Html', '', 1, 20971521, 'html'),
	('4cb439730d154336a9ca453729d6f0cd', '20250128170428', '20250210184023', 'sysadmin', 'sysadmin', '1', '', '压缩文件解析目录结构', '', 1, 1100000000, 'zip'),
	('61a6862fe1d84f8383c93c8bbdf95d96', '20250130152516', '20250130152516', 'sysadmin', 'sysadmin', '1', '', 'Mp3文件转Mp3', '', 1, 100000000, 'mp3'),
	('7561be29bfc24e3cb52b0f2b1e3440ef', '20250126210916', '20260916083632', 'sysadmin', 'sysadmin', '1', '', 'PDF文件转图片册', '', 1, 105088769, 'pdf'),
	('7f99b68bfe8241dab2dbe5b0bf97cb11', '20250126104742', '20261017152304', 'sysadmin', 'sysadmin', '1', '', '编码文本文件', '', 1, 10562816, 'txt,java,md'),
	('a5fca86e033c41c1a4f43ee4aab9724f', '20250124170518', '20250125162243', 'sysadmin', 'sysadmin', '1', '', '预览图生成', '', 1, 838860900, 'png,jpg,jpeg'),
	('afbd297cebf8409498e9c1ec7fe7d973', '20250130230504', '20250201114942', 'sysadmin', 'sysadmin', '1', '', 'Office文件转换-HTML', '', 1, 11048577, 'xls,xlsx');
/*!40000 ALTER TABLE `wdap2_flow` ENABLE KEYS */;

-- 导出  表 spl_trunk.wdap2_flow_link 结构
CREATE TABLE IF NOT EXISTS `wdap2_flow_link` (
  `ID` varchar(32) NOT NULL,
  `PCONTENT` varchar(128) DEFAULT NULL,
  `SNODEID` varchar(32) NOT NULL,
  `TNODEID` varchar(32) NOT NULL,
  `FLOWID` varchar(32) NOT NULL,
  `EXPRESSION` varchar(1024) NOT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.wdap2_flow_link 的数据：~53 rows (大约)
/*!40000 ALTER TABLE `wdap2_flow_link` DISABLE KEYS */;
INSERT INTO `wdap2_flow_link` (`ID`, `PCONTENT`, `SNODEID`, `TNODEID`, `FLOWID`, `EXPRESSION`) VALUES
	('019d3cc6568077c78801d544f3cde910', NULL, '6e12958ed5af437981e49a634ffe2421', '019d3cc4f6e87deca690de70e0026a11', '14f6f1c79dfd4fa99ba31ca8ec68e79c', 'true'),
	('01a0a7bb20f5762b93fa081f5bb7756b', NULL, '01a0a7bb20ef709ba5c597bb9690ac9a', '01a0a7bb20f3761a8c9118d1caca5902', '01a0a7bb20ed709e9b1df8a8fe585a9b', 'true'),
	('01a0a7bb20f67e38bdd60a5750883016', NULL, 'START', '01a0a7bb20f271d18a7f4197ace1ab56', '01a0a7bb20ed709e9b1df8a8fe585a9b', 'true'),
	('01a0a7bb4b057a2bb1092f94bc6b5a03', NULL, '01a0a7bb20f271d18a7f4197ace1ab56', '01a0a7bb20ef709ba5c597bb9690ac9a', '01a0a7bb20ed709e9b1df8a8fe585a9b', 'true'),
	('01a0a7c393e87194a903f61c9b67b700', NULL, '01a0bda7ca167437b17ecbf6849ead31', 'END', '01a0a7bb20ed709e9b1df8a8fe585a9b', 'true'),
	('01a0bda7ca1a7c5781be70e8e60e0ddd', NULL, '01a0a7bb20f3761a8c9118d1caca5902', '01a0bda7ca167437b17ecbf6849ead31', '01a0a7bb20ed709e9b1df8a8fe585a9b', 'true'),
	('01a0bddab76e7e9487ec82a4011cd094', NULL, '0f741bfe511e470d9252f09504167bda', 'e1d7951a6a804dae9015a2e985d6676f', '7561be29bfc24e3cb52b0f2b1e3440ef', 'true'),
	('01a0bddac6677ce48cfe5cc61860c1f7', NULL, 'e1d7951a6a804dae9015a2e985d6676f', '01a0bddac66374b996971f4793acc966', '7561be29bfc24e3cb52b0f2b1e3440ef', 'true'),
	('020978b9e32945bb96a82f59584fa8db', NULL, '010fc25aa1c14516887baee156a54713', 'd81ffc2d0a104c83a67eeab3a852543d', '33fe7edcea544910abbcbd17d0aeb955', 'true'),
	('09e2e42387fc4e48a0aa7b8d220733b1', NULL, '6386b31974064720a6a4a8fcf60ba6b8', 'END', '33fe7edcea544910abbcbd17d0aeb955', 'true'),
	('0a198305b0cc492cba06b05800239d77', NULL, 'START', '6889dc453ef9431fa1d1777e0f617627', 'bd036db8b992463fb76c73417316e885', 'true'),
	('12d70f2492154d4580d2d25c56a53bba', NULL, '88ca1bc27ea64aa28345ddbb1156a4c6', 'START', 'e4271d38f719424e9b15ff43ac4a4750', 'true'),
	('13478c4e0ba34f4faba4cb3728a59882', NULL, '98897feb1ed841aba97c6b48eeff3f9c', '11b58a62910e4a48a6ed16c1b1766cc2', '7561be29bfc24e3cb52b0f2b1e3440ef', 'true'),
	('161c75cf916740cf849b64f6cd3d5d54', NULL, '9cf3e18991cc44d79a4c7d31f9c8fdcf', '89d82e35b35446d585c211d2a7395ff2', 'afbd297cebf8409498e9c1ec7fe7d973', 'true'),
	('30b30b046b424f2792456a4956364c78', NULL, '7af710e7b896446889d165a8c59a7851', 'END', '7f99b68bfe8241dab2dbe5b0bf97cb11', 'true'),
	('33375e2e9300444f9fa8b6251e4cdead', NULL, 'afe5bb3dd4cb41478d5e34095f92eaed', '8c1fb926a2f94e5086fe58705fe8c814', '6075a80f909f4d09909f62d26e57723c', 'true'),
	('34e43fcd8c084f9c8a8b4095bd88b73a', NULL, 'START', '69e1e06f92c546a3b1c03c3da23db6a5', '6075a80f909f4d09909f62d26e57723c', 'true'),
	('39dbff26351a47538dfbafdf75fd780f', NULL, '2d7159bf58e7449286b3b30b24d67a71', 'END', 'e4271d38f719424e9b15ff43ac4a4750', 'true'),
	('3c0ce26984ea4c15955f4e11b6d2aeaf', NULL, '01a0bddac66374b996971f4793acc966', 'END', '7561be29bfc24e3cb52b0f2b1e3440ef', 'true'),
	('41cafb6e74184c598a5ab10b4ebe4b5f', NULL, '046a8883f0944fd388b0f88d5aba9210', 'END', 'e4271d38f719424e9b15ff43ac4a4750', 'true'),
	('45114ba4a4214e3eba2cd721f81ada23', NULL, 'START', '8c1fb926a2f94e5086fe58705fe8c814', '1993fbe88a5a4d1c975627c630c589a7', 'true'),
	('49e3afa41d2b447eafee40d12f2d150e', NULL, 'START', 'a40afb2e479145ce8277046cd86d411e', 'a5fca86e033c41c1a4f43ee4aab9724f', 'true'),
	('4ef7c5491f174ea99d15a19a0eae232c', NULL, '11b58a62910e4a48a6ed16c1b1766cc2', '0f741bfe511e470d9252f09504167bda', '7561be29bfc24e3cb52b0f2b1e3440ef', 'true'),
	('520dbc53e0f6446dae5e1f0985bffa75', NULL, '8c1fb926a2f94e5086fe58705fe8c814', 'a1cfe72663304f0bb7bb3409375419ed', '1993fbe88a5a4d1c975627c630c589a7', 'true'),
	('55da6a8fd9694bb090ee6cd142f59ec3', NULL, 'START', '010fc25aa1c14516887baee156a54713', '33fe7edcea544910abbcbd17d0aeb955', 'true'),
	('5bca7d4a6ce64b4da0d82331a469108d', NULL, 'a1cfe72663304f0bb7bb3409375419ed', 'END', '1993fbe88a5a4d1c975627c630c589a7', 'true'),
	('613d6ebbaa5b404195414fd1484e78cd', NULL, 'START', 'e185755ff1d04a629eb6ce70e3a00938', '1542dd09278b4a5e97e8bf4fbd074c42', 'true'),
	('62ba40650ce0434a807a9ae59f229b2d', NULL, 'START', '24015910007d4e46b4a59a33c8bd2852', '15b523f6074e463dad324a2b3b54ed67', 'true'),
	('66c3453cd45845ec89e40f2f13d39a5d', NULL, '7317c0d60e7b4442bcec829637b17ca0', '6e12958ed5af437981e49a634ffe2421', '14f6f1c79dfd4fa99ba31ca8ec68e79c', 'true'),
	('682a13fa4c1a4dd2b2edd0804217e452', NULL, 'a40afb2e479145ce8277046cd86d411e', 'END', 'a5fca86e033c41c1a4f43ee4aab9724f', 'true'),
	('6edeb93b51dc49a1986fb7a14c058f84', NULL, '719cfa57dcb1455ba7a3bad9839bfb51', '9cf3e18991cc44d79a4c7d31f9c8fdcf', 'afbd297cebf8409498e9c1ec7fe7d973', 'true'),
	('70dff879634645be9652f90e9e4bf8ce', NULL, '019d3cc4f6e87deca690de70e0026a11', 'END', '14f6f1c79dfd4fa99ba31ca8ec68e79c', 'true'),
	('712d7db2448a4da29c0747a78f8242e6', NULL, 'START', '719cfa57dcb1455ba7a3bad9839bfb51', 'afbd297cebf8409498e9c1ec7fe7d973', 'true'),
	('7333016963044defb55e3440fb776155', NULL, 'START', '2c13727f769d4e64a2b7c8d9330f6c40', '61a6862fe1d84f8383c93c8bbdf95d96', 'true'),
	('761dc5df3edc4601904bd0e781c460da', NULL, '24015910007d4e46b4a59a33c8bd2852', '69e1e06f92c546a3b1c03c3da23db6a5', '15b523f6074e463dad324a2b3b54ed67', 'true'),
	('7661a5d4a6ca418b9e7e3e3be3e3fa9e', NULL, 'START', 'cc78c725fc3342219840cfaa57b5a152', '4cb439730d154336a9ca453729d6f0cd', 'true'),
	('7c61664b404e433eb34084d750c0aec2', NULL, '2c13727f769d4e64a2b7c8d9330f6c40', 'END', '61a6862fe1d84f8383c93c8bbdf95d96', 'true'),
	('84b71c3d57d74ff68c05103aee7526ff', NULL, '69e1e06f92c546a3b1c03c3da23db6a5', 'END', '6075a80f909f4d09909f62d26e57723c', 'true'),
	('8c4f9d4c6205401fb1376716b30dcc50', NULL, 'START', 'afe5bb3dd4cb41478d5e34095f92eaed', '6075a80f909f4d09909f62d26e57723c', 'true'),
	('8da7e6a915f64fc6b12ee59768aefff9', NULL, 'START', '2d7159bf58e7449286b3b30b24d67a71', 'e4271d38f719424e9b15ff43ac4a4750', 'true'),
	('8fb3a90ed1f64f3b859fdae7d87088c2', NULL, '5ff2a6ca4252451b8ce223a890c48ca3', 'END', 'e4271d38f719424e9b15ff43ac4a4750', 'true'),
	('98c473d8c3f049809cae0c753c5fed00', NULL, 'cc78c725fc3342219840cfaa57b5a152', 'END', '4cb439730d154336a9ca453729d6f0cd', 'true'),
	('ab7f9a9ca3774efcb2e9328d825df5db', NULL, 'END', '5ff2a6ca4252451b8ce223a890c48ca3', 'e4271d38f719424e9b15ff43ac4a4750', 'true'),
	('ad6cd38bc3c748d7a59692740dbbaeb2', NULL, 'd81ffc2d0a104c83a67eeab3a852543d', '6386b31974064720a6a4a8fcf60ba6b8', '33fe7edcea544910abbcbd17d0aeb955', 'true'),
	('ad77600b375f4016896b990d4cf57f4f', NULL, 'START', '98897feb1ed841aba97c6b48eeff3f9c', '7561be29bfc24e3cb52b0f2b1e3440ef', 'true'),
	('b8f90a42f74b4971b48e3959ed48f849', NULL, '89d82e35b35446d585c211d2a7395ff2', 'END', 'afbd297cebf8409498e9c1ec7fe7d973', 'true'),
	('c275d44fd5434909ab3da14e3684da06', NULL, '1d83e4aa64a647aea62439a922f7237c', 'END', '1993fbe88a5a4d1c975627c630c589a7', 'true'),
	('c569e624e09f4c20822504d4bfa2b25c', NULL, '3a8969ea18b843ddab709818a2e7a988', '7317c0d60e7b4442bcec829637b17ca0', '14f6f1c79dfd4fa99ba31ca8ec68e79c', 'true'),
	('cb7ec008b7744f43b3a212aa0df4dd3a', NULL, 'START', '3a8969ea18b843ddab709818a2e7a988', '14f6f1c79dfd4fa99ba31ca8ec68e79c', 'true'),
	('d7359d3dd4d14fe8a880a789707e7648', NULL, 'START', '7af710e7b896446889d165a8c59a7851', '7f99b68bfe8241dab2dbe5b0bf97cb11', 'true'),
	('d743a5e779804718b6225fb13779261d', NULL, 'e185755ff1d04a629eb6ce70e3a00938', 'END', '1542dd09278b4a5e97e8bf4fbd074c42', 'true'),
	('e02ea2c5bd2a40a0b2b7458f4ef53a76', NULL, '6889dc453ef9431fa1d1777e0f617627', 'END', 'bd036db8b992463fb76c73417316e885', 'true'),
	('e53e14d5733447c3a66c1e8ed8ad3577', NULL, '8c1fb926a2f94e5086fe58705fe8c814', '1d83e4aa64a647aea62439a922f7237c', '1993fbe88a5a4d1c975627c630c589a7', 'true');
/*!40000 ALTER TABLE `wdap2_flow_link` ENABLE KEYS */;

-- 导出  表 spl_trunk.wdap2_flow_node 结构
CREATE TABLE IF NOT EXISTS `wdap2_flow_node` (
  `ID` varchar(32) NOT NULL,
  `PCONTENT` varchar(128) DEFAULT NULL,
  `MODEL` varchar(128) NOT NULL,
  `RID` varchar(32) DEFAULT NULL,
  `FLOWID` varchar(32) NOT NULL,
  `TIMEOUT` int(11) DEFAULT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.wdap2_flow_node 的数据：~35 rows (大约)
/*!40000 ALTER TABLE `wdap2_flow_node` DISABLE KEYS */;
INSERT INTO `wdap2_flow_node` (`ID`, `PCONTENT`, `MODEL`, `RID`, `FLOWID`, `TIMEOUT`) VALUES
	('010fc25aa1c14516887baee156a54713', NULL, 'convertor', '62a20675cd19416a8d2d32929eac032e', '33fe7edcea544910abbcbd17d0aeb955', NULL),
	('019d3cc4f6e87deca690de70e0026a11', NULL, 'convertor', '019d3cc5c4b274a5a6d7aa7fb57eab93', '14f6f1c79dfd4fa99ba31ca8ec68e79c', 0),
	('01a0a7bb20ef709ba5c597bb9690ac9a', NULL, 'convertor', '45c0c5d0a24641dc9671dd9698f7c261', '01a0a7bb20ed709e9b1df8a8fe585a9b', 0),
	('01a0a7bb20f271d18a7f4197ace1ab56', NULL, 'convertor', '5a9c027028794bcf9af9758fc1bcfae9', '01a0a7bb20ed709e9b1df8a8fe585a9b', 0),
	('01a0a7bb20f3761a8c9118d1caca5902', NULL, 'convertor', 'b8f536badfda4d3cb8f1d18636548a62', '01a0a7bb20ed709e9b1df8a8fe585a9b', 0),
	('01a0bda7ca167437b17ecbf6849ead31', NULL, 'convertor', '01a0bda82fc974c9bd83a5bee6730c97', '01a0a7bb20ed709e9b1df8a8fe585a9b', 0),
	('01a0bddac66374b996971f4793acc966', NULL, 'convertor', '01a0bdda22b076f4a83dc0e7e6c1f63b', '7561be29bfc24e3cb52b0f2b1e3440ef', 0),
	('046a8883f0944fd388b0f88d5aba9210', NULL, 'none', NULL, 'e4271d38f719424e9b15ff43ac4a4750', NULL),
	('0f741bfe511e470d9252f09504167bda', NULL, 'convertor', '45c0c5d0a24641dc9671dd9698f7c261', '7561be29bfc24e3cb52b0f2b1e3440ef', NULL),
	('11b58a62910e4a48a6ed16c1b1766cc2', NULL, 'convertor', '19faf5f6fef24fa0a281cb0fd81119ff', '7561be29bfc24e3cb52b0f2b1e3440ef', NULL),
	('1d83e4aa64a647aea62439a922f7237c', NULL, 'none', NULL, '1993fbe88a5a4d1c975627c630c589a7', NULL),
	('24015910007d4e46b4a59a33c8bd2852', NULL, 'none', NULL, '15b523f6074e463dad324a2b3b54ed67', NULL),
	('2c13727f769d4e64a2b7c8d9330f6c40', NULL, 'convertor', 'c0b22b6b137940f79f597bc43d73ff52', '61a6862fe1d84f8383c93c8bbdf95d96', NULL),
	('2d7159bf58e7449286b3b30b24d67a71', NULL, 'none', NULL, 'e4271d38f719424e9b15ff43ac4a4750', NULL),
	('3a8969ea18b843ddab709818a2e7a988', NULL, 'convertor', '019d2ff769a6763d90720d0912b9f966', '14f6f1c79dfd4fa99ba31ca8ec68e79c', 0),
	('5ff2a6ca4252451b8ce223a890c48ca3', NULL, 'none', NULL, 'e4271d38f719424e9b15ff43ac4a4750', NULL),
	('6386b31974064720a6a4a8fcf60ba6b8', NULL, 'convertor', 'b8f536badfda4d3cb8f1d18636548a62', '33fe7edcea544910abbcbd17d0aeb955', NULL),
	('6889dc453ef9431fa1d1777e0f617627', NULL, 'none', NULL, 'bd036db8b992463fb76c73417316e885', NULL),
	('69e1e06f92c546a3b1c03c3da23db6a5', NULL, 'none', NULL, '6075a80f909f4d09909f62d26e57723c', NULL),
	('6e12958ed5af437981e49a634ffe2421', NULL, 'convertor', 'bcdd5116065a4090bc99713aae04a1db', '14f6f1c79dfd4fa99ba31ca8ec68e79c', NULL),
	('719cfa57dcb1455ba7a3bad9839bfb51', NULL, 'convertor', '019d323fd6477fc097a9d271e4eb4f6d', 'afbd297cebf8409498e9c1ec7fe7d973', 0),
	('7317c0d60e7b4442bcec829637b17ca0', NULL, 'convertor', 'e10db2c914184d6a9479cd8d818df48e', '14f6f1c79dfd4fa99ba31ca8ec68e79c', NULL),
	('7af710e7b896446889d165a8c59a7851', NULL, 'convertor', 'f4d6c71b9dd04f558c816a4ef2def619', '7f99b68bfe8241dab2dbe5b0bf97cb11', NULL),
	('88ca1bc27ea64aa28345ddbb1156a4c6', NULL, 'none', NULL, 'e4271d38f719424e9b15ff43ac4a4750', NULL),
	('89d82e35b35446d585c211d2a7395ff2', NULL, 'convertor', 'b8f536badfda4d3cb8f1d18636548a62', 'afbd297cebf8409498e9c1ec7fe7d973', NULL),
	('8c1fb926a2f94e5086fe58705fe8c814', NULL, 'none', NULL, '1993fbe88a5a4d1c975627c630c589a7', NULL),
	('98897feb1ed841aba97c6b48eeff3f9c', NULL, 'convertor', '5a9c027028794bcf9af9758fc1bcfae9', '7561be29bfc24e3cb52b0f2b1e3440ef', NULL),
	('9cf3e18991cc44d79a4c7d31f9c8fdcf', NULL, 'convertor', '3151a415f6c6489da1fe3e561d163d8b', 'afbd297cebf8409498e9c1ec7fe7d973', NULL),
	('a1cfe72663304f0bb7bb3409375419ed', NULL, 'none', NULL, '1993fbe88a5a4d1c975627c630c589a7', NULL),
	('a40afb2e479145ce8277046cd86d411e', NULL, 'convertor', 'bfea31f696cd4152a5350c9db0dcfbdc', 'a5fca86e033c41c1a4f43ee4aab9724f', NULL),
	('afe5bb3dd4cb41478d5e34095f92eaed', NULL, 'none', NULL, '6075a80f909f4d09909f62d26e57723c', NULL),
	('cc78c725fc3342219840cfaa57b5a152', NULL, 'convertor', '86ea6cce55ef4cc8bff12a56c3acc7a2', '4cb439730d154336a9ca453729d6f0cd', NULL),
	('d81ffc2d0a104c83a67eeab3a852543d', NULL, 'convertor', '3151a415f6c6489da1fe3e561d163d8b', '33fe7edcea544910abbcbd17d0aeb955', NULL),
	('e185755ff1d04a629eb6ce70e3a00938', NULL, 'convertor', '9c7c4c9be691445b909e75b9720dc1bb', '1542dd09278b4a5e97e8bf4fbd074c42', NULL),
	('e1d7951a6a804dae9015a2e985d6676f', NULL, 'convertor', 'b8f536badfda4d3cb8f1d18636548a62', '7561be29bfc24e3cb52b0f2b1e3440ef', NULL);
/*!40000 ALTER TABLE `wdap2_flow_node` ENABLE KEYS */;

-- 导出  表 spl_trunk.wdap2_task 结构
CREATE TABLE IF NOT EXISTS `wdap2_task` (
  `ID` varchar(32) NOT NULL,
  `FILEID` varchar(32) NOT NULL,
  `PSTATE` varchar(2) NOT NULL COMMENT '等待，转换中，完成，失败',
  `LOGJSON` text NOT NULL,
  `ETIME` varchar(14) NOT NULL,
  `CTIME` varchar(14) NOT NULL,
  `NOTE` varchar(512) DEFAULT NULL,
  `SERVERID` varchar(32) NOT NULL COMMENT '方便集群部署',
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- 正在导出表  spl_trunk.wdap2_task 的数据：~0 rows (大约)
/*!40000 ALTER TABLE `wdap2_task` DISABLE KEYS */;
/*!40000 ALTER TABLE `wdap2_task` ENABLE KEYS */;


-- ================================================================
-- 升级SQL v0.1.8（farm2-deploy 自动合并于 2026-12-05 22:43:50）
-- ================================================================

ALTER TABLE `perf_data_value`
  MODIFY COLUMN `SOURCE` varchar(2) NOT NULL COMMENT '来源：1HTTP、2EXCEL、3EVENT、4手工录入（测试造数）';
ALTER TABLE `perf_data_batch`
  MODIFY COLUMN `SOURCE` varchar(2) NOT NULL COMMENT '来源：1HTTP、2EXCEL、3EVENT、4手工录入（测试造数）';
INSERT INTO `alone_app_version` (version, update_time, update_user)
SELECT 'v0.1.8', now(), 'USERNAME'
WHERE NOT EXISTS (SELECT 1 FROM `alone_app_version` WHERE version='v0.1.8');


-- ================================================================
-- 升级SQL v0.2.0（farm2-deploy 自动合并于 2026-12-10 08:49:02）
-- ================================================================

INSERT INTO `alone_app_version` VALUES ('v0.2.0',  now(), 'USERNAME');


-- ================================================================
-- 升级SQL v0.2.1（farm2-deploy 自动合并于 2026-12-15 10:36:05）
-- ================================================================

INSERT INTO `alone_app_version` VALUES ('v0.2.1',  now(), 'USERNAME');
