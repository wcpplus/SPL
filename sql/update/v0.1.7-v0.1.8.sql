-- v0.1.7 → v0.1.8：池数据来源补 4=手工录入（测试造数通道）
-- 背景：
--   池数据查询窗口新增单行手工录入（PerfDataManualController，POST /api/perfdataregister/values/manual），
--   与 HTTP/Excel/事件三入口走同一套接收中枢校验，来源固定 SOURCE=4、批次号 MANUAL- 前缀。
-- 口径：
--   1. 纯注释维护，无结构变更：SOURCE 本就是无约束 varchar(2)，"4" 直接可存，不加 CHECK、不改类型/长度/非空。
--   2. 列定义原样复述（varchar(2) NOT NULL），仅更新 COMMENT，MODIFY 天然幂等可重复执行。
--   3. 复用点码 111 perfDataRegister.add，不涉及菜单/权限种子变更。
-- 注意：info.properties 的版本号由用户维护；本脚本只登记升级版本，版本号待用户最终拍板。

-- ---------- 1. perf_data_value.SOURCE 注释补手工录入 ----------
ALTER TABLE `perf_data_value`
  MODIFY COLUMN `SOURCE` varchar(2) NOT NULL COMMENT '来源：1HTTP、2EXCEL、3EVENT、4手工录入（测试造数）';

-- ---------- 2. perf_data_batch.SOURCE 注释补手工录入 ----------
ALTER TABLE `perf_data_batch`
  MODIFY COLUMN `SOURCE` varchar(2) NOT NULL COMMENT '来源：1HTTP、2EXCEL、3EVENT、4手工录入（测试造数）';

-- ---------- 3. 版本登记（重复执行安全：版本已登记时跳过；版本号待用户拍板后定稿） ----------
INSERT INTO `alone_app_version` (version, update_time, update_user)
SELECT 'v0.1.8', now(), 'USERNAME'
WHERE NOT EXISTS (SELECT 1 FROM `alone_app_version` WHERE version='v0.1.8');
