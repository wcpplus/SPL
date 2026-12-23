package org.farm2.service.agent;

import org.farm2.hr.dto.HrLifeTrendPointDto;
import org.farm2.hr.dto.HrProfileDistItemDto;
import org.farm2.hr.dto.HrSeriesStructureItemDto;
import org.farm2.luser.domain.LocalOrg;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * M2 聚合工具纯函数单测：生命周期分布（复刻 buildSummary 数学）/月变更/序列/档案分布/机构树。
 * SQL 层对账（与门户数字一致）留联调验收。
 */
class HrAggregateToolsTest {

    private static final LocalDate DAY = LocalDate.of(2026, 10, 16);

    // ============================== 生命周期分布 ==============================

    @Test
    void 生命周期分布复刻门户数学() {
        // 全集 8 人：试用2/正式3/离职1/退休1/未入职1（其中 admin 账号 1 个不计未入职）
        Map<String, String> codes = Map.of(
                "p1", "1", "p2", "1",
                "r1", "2", "r2", "2", "r3", "2",
                "l1", "3", "t1", "4");
        Set<String> universe = Set.of("p1", "p2", "r1", "r2", "r3", "l1", "t1", "new1", "admin");
        Set<String> admins = Set.of("admin");
        // 本月离职事件：l1（状态3，计）+ r3（状态2 正式，不计——事件人须 ∩ 快照3/4）
        Set<String> leaveMonthKeys = Set.of("l1", "r3");

        int[] d = HrLifecycleDistributionTool.compute(universe, codes, admins, leaveMonthKeys);

        assertEquals(1, d[0], "未入职=new1（admin 排除）");
        assertEquals(2, d[1], "试用");
        assertEquals(3, d[2], "正式");
        assertEquals(1, d[3], "当月离职退休=事件人 ∩ 快照{3,4}（r3 不计）");
        assertEquals(2, d[4], "离职员工库=l1+t1");
    }

    @Test
    void 生命周期分布渲染带全部数字与口径() {
        String text = HrLifecycleDistributionTool.render(new int[]{1, 2, 3, 1, 2}, DAY);
        assertTrue(text.contains("2026-10-16"));
        assertTrue(text.contains("未入职 1 人"));
        assertTrue(text.contains("试用 2 人"));
        assertTrue(text.contains("正式 3 人"));
        assertTrue(text.contains("当月离职/退休 1 人"));
        assertTrue(text.contains("离职员工库累计 2 人"));
        assertTrue(text.contains("口径"));
    }

    // ============================== 月变更 ==============================

    @Test
    void 月变更渲染带本月四类与趋势() {
        HrLifeTrendPointDto p1 = trend("2026-09", 4, 1);
        HrLifeTrendPointDto p2 = trend("2026-10", 5, 2);

        String text = HrMonthlyChangesTool.render(5, 2, 2, 3, List.of(p1, p2), DAY);

        assertTrue(text.contains("2026-10"));
        assertTrue(text.contains("入职 5 人"));
        assertTrue(text.contains("转正 2 人"));
        assertTrue(text.contains("调岗 3 人"));
        assertTrue(text.contains("离职 2 人"));
        assertTrue(text.contains("2026-09 入职 4 人/离职 1 人"));
        assertTrue(text.contains("2026-10 入职 5 人/离职 2 人"));
    }

    @Test
    void 月变更空趋势不渲染趋势段() {
        String text = HrMonthlyChangesTool.render(1, 0, 0, 0, List.of(), DAY);
        assertTrue(text.contains("入职 1 人"));
        assertTrue(!text.contains("趋势"));
    }

    private static HrLifeTrendPointDto trend(String month, int entry, int leave) {
        HrLifeTrendPointDto p = new HrLifeTrendPointDto();
        p.setMonth(month);
        p.setEntry(entry);
        p.setLeave(leave);
        return p;
    }

    // ============================== 序列结构 ==============================

    @Test
    void 序列结构渲染合计与空态() {
        HrSeriesStructureItemDto s1 = series("管理序列", 3);
        HrSeriesStructureItemDto s2 = series("技术序列", 9);
        String text = HrSeriesStructureTool.render(List.of(s1, s2), DAY);
        assertTrue(text.contains("管理序列 3 人"));
        assertTrue(text.contains("技术序列 9 人"));
        assertTrue(text.contains("合计 12 人"));

        String empty = HrSeriesStructureTool.render(List.of(), DAY);
        assertTrue(empty.contains("无序列分布数据"));
    }

    private static HrSeriesStructureItemDto series(String name, int count) {
        HrSeriesStructureItemDto item = new HrSeriesStructureItemDto();
        item.setSeriesname(name);
        item.setCount(count);
        return item;
    }

    // ============================== 档案分布 ==============================

    @Test
    void 档案分布渲染选项与未填桶() {
        HrProfileDistItemDto i1 = dist("硕士", 4);
        HrProfileDistItemDto i2 = dist("本科", 10);
        HrProfileDistItemDto i3 = dist("未填", 3);
        String text = HrProfileDistributionTool.render("学历", List.of(i1, i2, i3), 17, DAY);
        assertTrue(text.contains("学历"));
        assertTrue(text.contains("硕士 4 人"));
        assertTrue(text.contains("本科 10 人"));
        assertTrue(text.contains("未填 3 人"));
        assertTrue(text.contains("17 人"));
    }

    @Test
    void 档案分布维度缺失或不支持给重试指引() {
        // 非法维度在进入任何服务调用前返回指引（构造传 null 也不炸）
        HrProfileDistributionTool tool = new HrProfileDistributionTool(null, null);
        String missing = tool.execute("{}", null);
        assertTrue(missing.contains("gender"));
        assertTrue(missing.contains("education"));
        assertTrue(missing.contains("native_place"));
        String bad = tool.execute("{\"dimension\":\"age\"}", null);
        assertTrue(bad.contains("age"));
        assertTrue(bad.contains("不支持"));
    }

    private static HrProfileDistItemDto dist(String label, int count) {
        HrProfileDistItemDto item = new HrProfileDistItemDto();
        item.setLabel(label);
        item.setCount(count);
        return item;
    }

    // ============================== 机构树 ==============================

    private static LocalOrg org(String id, String name, String parentid, String treecode) {
        LocalOrg org = new LocalOrg();
        org.setId(id);
        org.setName(name);
        org.setParentid(parentid);
        org.setTreecode(treecode);
        return org;
    }

    private static Map<String, Object> mainRow(String userkey, String orgid) {
        Map<String, Object> row = new HashMap<>();
        row.put("USERKEY", userkey);
        row.put("ORGID", orgid);
        return row;
    }

    @Test
    void 机构匹配先精确后包含() {
        List<LocalOrg> orgs = List.of(
                org("1", "研发部", "NONE", "T001"),
                org("2", "研发一部", "1", "T001.01"),
                org("3", "测试部", "1", "T001.02"));
        // 精确命中优先（"研发部"精确只 1 个，不含"研发一部"）
        List<LocalOrg> exact = OrgTreeQueryTool.findMatches(orgs, "研发部");
        assertEquals(1, exact.size());
        assertEquals("研发部", exact.get(0).getName());
        // 无精确走包含
        List<LocalOrg> like = OrgTreeQueryTool.findMatches(orgs, "研发");
        assertEquals(2, like.size());
        assertTrue(OrgTreeQueryTool.findMatches(orgs, "不存在").isEmpty());
    }

    @Test
    void 顶级机构含悬空父() {
        List<LocalOrg> orgs = List.of(
                org("1", "总公司", "NONE", "T001"),
                org("2", "研发部", "1", "T001.01"),
                org("3", "孤儿机构", "ghost", "T009"));
        List<LocalOrg> roots = OrgTreeQueryTool.rootsOf(orgs);
        assertEquals(2, roots.size(), "NONE 父 + 父机构不存在（悬空）都算顶级");
        assertTrue(roots.stream().anyMatch(o -> "孤儿机构".equals(o.getName())));
    }

    @Test
    void 子树人数按TREECODE前缀汇总() {
        List<LocalOrg> orgs = List.of(
                org("1", "总公司", "NONE", "T001"),
                org("2", "研发部", "1", "T001.01"),
                org("3", "研发一部", "2", "T001.01.01"),
                org("4", "市场部", "1", "T001.02"));
        Map<String, Integer> direct = OrgTreeQueryTool.countByOrg(List.of(
                mainRow("u1", "2"), mainRow("u2", "2"),
                mainRow("u3", "3"),
                mainRow("u4", "4"),
                mainRow("u5", "ghost"))); // 机构行已删的用户不计入任何机构

        assertEquals(1, OrgTreeQueryTool.subtreeCount(orgs.get(3), orgs, direct), "市场部 1 人");
        assertEquals(3, OrgTreeQueryTool.subtreeCount(orgs.get(1), orgs, direct), "研发部含一部 2+1");
        assertEquals(4, OrgTreeQueryTool.subtreeCount(orgs.get(0), orgs, direct), "总公司全树 4 人");
    }

    @Test
    void 直接下级按父ID圈定() {
        List<LocalOrg> orgs = List.of(
                org("1", "总公司", "NONE", "T001"),
                org("2", "研发部", "1", "T001.01"),
                org("3", "市场部", "1", "T001.02"),
                org("4", "研发一部", "2", "T001.01.01"));
        List<LocalOrg> children = OrgTreeQueryTool.childrenOf(orgs, "1");
        assertEquals(2, children.size());
        assertTrue(children.stream().noneMatch(o -> "研发一部".equals(o.getName())), "孙机构不算直接下级");
    }
}
