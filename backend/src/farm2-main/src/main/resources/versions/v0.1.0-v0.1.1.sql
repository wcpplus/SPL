-- v0.1.0 → v0.1.1：P6-3 分析三视图第 1 刀——独立“查看报表”权限
-- 不新增菜单、不修改业务表；权限点挂在既有 028“考核周期”下。
-- 开工前已查空：开发库当前最大点码 146，ID=pf...147 与 ACTIONS=perfAnalysis.view 均未占用。
-- 幂等：ID 与 ACTIONS 双 NOT EXISTS；不默认授予 ROLE-EMP，由用户在权限管理中自行授权。
-- 注意：info.properties 的版本号由用户维护；本文件只登记升级版本。

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000147', '20261129000000', '20261129000000', 'sysadmin', 'sysadmin',
       '1', '查看已发布周期的绩效分析报表；周期查询权限不自动放开，本权限独立授权', '查看报表', 25,
       'pf000000000000000000000000000028',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000028') p),
              'pf000000000000000000000000000147'),
       '2', 'perfAnalysis.view', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (
  SELECT 1 FROM `farm2_auth_actions`
  WHERE ID = 'pf000000000000000000000000000147' OR ACTIONS = 'perfAnalysis.view'
);

INSERT INTO `alone_app_version` VALUES ('v0.1.1', now(), 'USERNAME');
