package org.farm2.service.agent;

import org.farm2.base.domain.FarmUserContext;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * CurrentUserInfoTool 纯函数单测：渲染分支（领导有无/主岗有无/台账缺失）与无登录态拒绝。
 * roster/mains/manager 三条 SQL 链路留联调验收。
 */
class CurrentUserInfoToolTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 17);

    // ============================== 无登录态 ==============================

    @Test
    void 无登录态拒绝() {
        CurrentUserInfoTool tool = new CurrentUserInfoTool(null, null, null);
        assertEquals(HrAgentToolSupport.NEED_LOGIN, tool.execute("{}", null));
    }

    // ============================== 渲染分支 ==============================

    @Test
    void 完整渲染含身份机构岗位职务入职与领导() {
        String text = CurrentUserInfoTool.render(user("wolf", "王狼"),
                row("王狼", "研发部", "20240301", "2"),
                main("Java工程师", "技术序列", "技术总监"),
                "boss",
                row("李总", "研发部", "20200101", "2"),
                main("研发部长", "管理序列", "研发总监"), TODAY);
        assertTrue(text.contains("当前登录用户：王狼（登录名 wolf）"), text);
        assertTrue(text.contains("所在机构：研发部"), text);
        assertTrue(text.contains("主岗岗位：Java工程师（技术序列）"), text);
        assertTrue(text.contains("职务：技术总监"), text);
        assertTrue(text.contains("入职日期：2024-03-01"), text);
        assertTrue(text.contains("任职状态：正式"), text);
        assertTrue(text.contains("直接领导：李总（研发部，研发部长，研发总监）"), text);
        assertTrue(text.contains("今天日期：2026-10-17"), text);
        assertTrue(text.contains("请以 \"王狼\" 为基准调用其他工具"), text);
    }

    @Test
    void 无汇报关系如实说未维护() {
        String text = CurrentUserInfoTool.render(user("guest", "小客"),
                row("小客", "综合部", "20250101", "1"), main("专员", "职能序列", null),
                null, null, null, TODAY);
        assertTrue(text.contains("直接领导：未维护（当前无有效汇报关系）"), text);
        assertTrue(text.contains("职务：无"), text);
        assertTrue(text.contains("任职状态：试用"), text);
    }

    @Test
    void 汇报关系NONE视同未维护() {
        String text = CurrentUserInfoTool.render(user("guest", "小客"),
                row("小客", "综合部", "20250101", "1"), main("专员", null, null),
                "NONE", null, null, TODAY);
        assertTrue(text.contains("直接领导：未维护"), text);
    }

    @Test
    void 领导账号不在台账如实提示() {
        String text = CurrentUserInfoTool.render(user("wolf", "王狼"),
                row("王狼", "研发部", "20240301", "2"), main("Java工程师", null, null),
                "ghost", null, null, TODAY);
        assertTrue(text.contains("直接领导：登录名 ghost（该账号不在员工台账或已删除）"), text);
    }

    @Test
    void 无主岗无花名册行回落登录用户姓名() {
        String text = CurrentUserInfoTool.render(user("sysadmin", "系统管理员"),
                null, null, null, null, null, TODAY);
        assertTrue(text.contains("当前登录用户：系统管理员（登录名 sysadmin）"), text);
        assertTrue(text.contains("所在机构：未分配机构"), text);
        assertTrue(text.contains("主岗岗位：未配主岗"), text);
        assertTrue(text.contains("入职日期：未维护"), text);
        assertFalse(text.contains("null"), "不得出现 null 字面量");
    }

    @Test
    void 领导姓名缺失回落登录名() {
        // 审查 F4：managerRow 的 NAME 为 null 时不得输出字面量 "null"
        Map<String, Object> managerRow = row(null, "研发部", null, "2");
        String text = CurrentUserInfoTool.render(user("wolf", "王狼"),
                row("王狼", "研发部", "20240301", "2"), null,
                "boss", managerRow, null, TODAY);
        assertTrue(text.contains("直接领导：boss（研发部）"), text);
        assertFalse(text.contains("null"), "不得出现 null 字面量");
    }

    @Test
    void 花名册姓名缺失回落用户姓名() {
        Map<String, Object> selfRow = row(null, "研发部", null, null);
        String text = CurrentUserInfoTool.render(user("wolf", "王狼"),
                selfRow, null, null, null, null, TODAY);
        assertTrue(text.contains("当前登录用户：王狼"), text);
        assertTrue(text.contains("任职状态：未入职"), text);
    }

    // ============================== 装配 ==============================

    private static FarmUserContext user(String loginname, String name) {
        FarmUserContext user = new FarmUserContext();
        user.setLoginname(loginname);
        user.setName(name);
        return user;
    }

    private static Map<String, Object> row(String name, String org, String entry, String status) {
        Map<String, Object> row = new HashMap<>();
        row.put("NAME", name);
        row.put("ORGNAME", org);
        row.put("ENTRYDATE", entry);
        row.put("STATUSCODE", status);
        return row;
    }

    private static Map<String, Object> main(String position, String series, String duty) {
        Map<String, Object> main = new HashMap<>();
        main.put("POSITIONNAME", position);
        main.put("SERIESNAME", series);
        main.put("DUTYNAME", duty);
        return main;
    }
}
