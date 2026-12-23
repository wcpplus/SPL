-- v0.0.7 → v0.0.8：第二期绩效 P5-R3b 受理台补充点码（物理删除）
-- 依据：docs/第二期_绩效/批次记录/P5-详设.md §20.4（点码模型）、P5-R3申诉施工方案.md §四 R3b
--       2026-11-24 用户拍板：受理台「多选删除」两个都要——批量作废（复用 132，留痕）
--       ＋超管物理删除（不可恢复，本文件新增 133）。
-- 内容：
--   1. 点码 133 perfAppeal.purge 申诉物理删除，挂 129 申诉受理菜单子按钮（TYPE=2），
--      不授 ROLE-EMP；type=3 管理员隐式全通过，普通角色需显式勾选；
--   2. 无表结构变更（物理删级联走现有 perf_appeal/perf_appeal_log/perf_rsnapshot_chunk/files 归属）。
-- 权限种子三坑：ACTIONS 列名（非 AUTHKEY）/ID 段开工前查库实证 133 空闲/TREECODE 动态拼父行不写死祖先链。
-- 幂等：NOT EXISTS 可重复执行；末尾版本记录由 runner 防重（version 主键），手工整文件重跑报主键冲突属预期。

INSERT INTO `farm2_auth_actions`
  (`ID`, `CTIME`, `ETIME`, `EUSERKEY`, `CUSERKEY`, `STATE`, `NOTE`, `NAME`, `SORTCODE`,
   `PARENTID`, `TREECODE`, `TYPE`, `ACTIONS`, `DOMAIN`, `MENUKEY`, `ICON`)
SELECT 'pf000000000000000000000000000133', '20261124000000', '20261124000000', 'sysadmin', 'sysadmin',
       '1', 'P5-R3b 受理台物理删除（仅 1/5 态，级联日志/快照块/附件归属，不可恢复；不授 ROLE-EMP）',
       '申诉物理删除', 3,
       'pf000000000000000000000000000129',
       CONCAT((SELECT TREECODE FROM (SELECT TREECODE FROM `farm2_auth_actions`
                WHERE ID = 'pf000000000000000000000000000129') p),
              'pf000000000000000000000000000133'),
       '2', 'perfAppeal.purge', 'FRAME', '', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `farm2_auth_actions` WHERE ID = 'pf000000000000000000000000000133');

INSERT INTO `alone_app_version` VALUES ('v0.0.8', now(), 'USERNAME');
