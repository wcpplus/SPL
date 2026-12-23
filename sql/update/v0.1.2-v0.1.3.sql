-- v0.1.2 → v0.1.3：门户绩效视图（P6-4 第三刀）应用组菜单门控 PORTAL_PERF
-- 依据：docs/第二期_绩效/批次记录/P6-4-绩效工作台详设.md §5.3。
-- 背景：
--   绩效视图（/api/portal/perf/**）用应用组菜单 PORTAL_PERF 门控（@farmAction.has）。
--   前端 containAppMenu 判菜单树存在 MENUKEY=PORTAL_PERF 节点；后端 has() 判用户授权
--   节点 ACTIONS 列拆出的 key——两者只在该菜单节点 ACTIONS 含 PORTAL_PERF 时同源。
--   PORTAL_HR 早期手工建菜单时 ACTIONS 为空，导致非 sysadmin 授权后仍 403
--   （见 docs/sql/migration/v0.18.0_to_v0.19.0_portal_hr_menu_action.sql），
--   本次直接按"菜单节点与门控 key 同源"播种，不再留空 ACTIONS。
-- 内容：
--   插入 APP 域一级菜单节点（TYPE=1/DOMAIN=APP/PARENTID=APP），MENUKEY 与 ACTIONS
--   均为 PORTAL_PERF；APP 一级节点 TREECODE=自身 ID（与 ActionsServiceImpl.initTreeCode 同规则）。
--   固定种子 ID=MD5('PORTAL_PERF')，可复算；NOT EXISTS 三重闸保证可重复执行。
-- 注意：
--   1. 本脚本只保证门控 key 存在；给哪些角色挂这个菜单由管理员在菜单配置里授权。
--   2. info.properties 的版本号由用户维护；本脚本只登记升级版本。

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'ce7407d5d602356a54471ba0493b1edc', '20261201000000', '20261201000000', 'sysadmin', 'sysadmin',
       '1', '门户绩效视图门控：MENUKEY 与 ACTIONS 同源 PORTAL_PERF，授权后可见绩效视图且 /api/portal/perf/** 放行',
       '绩效视图', 10, 'APP', 'ce7407d5d602356a54471ba0493b1edc',
       '1', 'PORTAL_PERF', 'APP', 'PORTAL_PERF', NULL
FROM DUAL
WHERE NOT EXISTS (
  SELECT 1 FROM `farm2_auth_actions`
  WHERE ID = 'ce7407d5d602356a54471ba0493b1edc'
     OR MENUKEY = 'PORTAL_PERF'
     OR ACTIONS = 'PORTAL_PERF'
);

-- 重复执行安全：版本已登记时跳过
INSERT INTO `alone_app_version` (version, update_time, update_user)
SELECT 'v0.1.3', now(), 'USERNAME'
WHERE NOT EXISTS (SELECT 1 FROM `alone_app_version` WHERE version='v0.1.3');
