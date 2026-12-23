-- v0.1.3 → v0.1.4：本人考核结果窗新增"历次考核结果"折线图，配套历史序列接口权限点
-- 依据：结果窗重设计（GET /api/perfresult/history，点码 149）。
-- 背景：
--   原结果窗只有文字概览＋算分树，员工看不到自己跨周期的成绩走势。新接口返回本人
--   全部已公示/已发布周期（含已归档，两张主档在线保留）的落库成绩序列，供折线图渲染。
--   接口无参，登录名只从安全上下文取；SQL 内置 CSTATE=6/7＋OBJKEY 本人＋总分非空三闸。
-- 内容：
--   1. 权限点 149 挂"我的绩效"菜单（095）下，与 126（我的考核结果）同父，TYPE=2 按钮点。
--   2. 授予默认员工角色 ROLE-EMP（与 126 同口径，按 ACTIONSID+ROLEID 幂等）。
-- 注意：
--   1. 开工前复核 ID=pf...149、pfra...149 与 ACTIONS=perfResult.history 均未占用。
--   2. info.properties 的版本号由用户维护；本脚本只登记升级版本。

-- 149 本人历次考核结果序列（/api/perfresult/history；授默认员工角色）
INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000149', '20261201000000', '20261201000000', 'sysadmin', 'sysadmin',
       '1', '本人历次考核结果序列（CSTATE=6/7+OBJKEY 硬条，含已归档周期，结果窗折线图）', '我的考核结果走势', 9,
       'pf000000000000000000000000000095',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000095') p),
              'pf000000000000000000000000000149'),
       '2', 'perfResult.history', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (
  SELECT 1 FROM `farm2_auth_actions`
  WHERE ID = 'pf000000000000000000000000000149' OR ACTIONS = 'perfResult.history'
);

-- ROLE-EMP 授权 149（按 ACTIONSID+ROLEID 幂等）
INSERT INTO `farm2_auth_roleaction` (`ID`, `ACTIONSID`, `ROLEID`)
SELECT 'pfra0000000000000000000000000149',
       'pf000000000000000000000000000149',
       (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP')
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_roleaction` ra
                  WHERE ra.ACTIONSID = 'pf000000000000000000000000000149'
                    AND ra.ROLEID = (SELECT `ID` FROM `farm2_auth_role` WHERE `KEYID` = 'ROLE-EMP'));

-- 重复执行安全：版本已登记时跳过
INSERT INTO `alone_app_version` (version, update_time, update_user)
SELECT 'v0.1.4', now(), 'USERNAME'
WHERE NOT EXISTS (SELECT 1 FROM `alone_app_version` WHERE version='v0.1.4');
