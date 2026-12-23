package org.farm2.service.agent;

import org.farm2.service.agent.HrAgentPermissionService.AgentHrScope;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * HrContractQueryTool 纯函数单测：渲染分支（生效中剩 N 天/已到期/已解除/无固定期限/无记录）。
 * 人员解析/视野链路（登录名→A.NAME→filterVisibleUserkeys）与 SQL 留联调验收。
 */
class HrContractQueryToolTest {

    private static final int SENTINEL = HrAgentPermissionService.GRADE_NUM_UNKNOWN;
    private static final AgentHrScope PORTAL = new AgentHrScope(true, false, "hr1", null, SENTINEL);
    private static final AgentHrScope DUTY = new AgentHrScope(false, true, "boss", "T001", 5);
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 17);

    @Test
    void 无合同记录() {
        String text = HrContractQueryTool.render("研主管", List.of(), PORTAL, TODAY);
        assertTrue(text.contains("员工「研主管」没有劳动合同记录"), text);
        assertTrue(text.contains("视野：全公司"), text);
    }

    @Test
    void 生效中合同含剩余天数() {
        String text = HrContractQueryTool.render("研主管",
                List.of(row("HT001", "20240101", "20261031", "NONE")), DUTY, TODAY);
        assertTrue(text.contains("共 1 份劳动合同"), text);
        assertTrue(text.contains("合同号 HT001，2024-01-01 签订，2026-10-31 到期（剩 14 天）"), text);
        assertTrue(text.contains("视野：您所在机构及下级"), text);
    }

    @Test
    void 已到期合同如实标注() {
        String text = HrContractQueryTool.render("研主管",
                List.of(row("HT001", "20230101", "20261001", "NONE")), PORTAL, TODAY);
        assertTrue(text.contains("2026-10-01 到期（已到期）"), text);
    }

    @Test
    void 已解除优先于到期日展示() {
        String text = HrContractQueryTool.render("研主管",
                List.of(row("HT001", "20230101", "20261031", "20250801")), PORTAL, TODAY);
        assertTrue(text.contains("已于 2025-08-01 解除"), text);
        assertTrue(!text.contains("剩"), "已解除不再算剩余天数");
    }

    @Test
    void 无固定期限不算剩余天数() {
        String text = HrContractQueryTool.render("研主管",
                List.of(row("HT002", "20240101", "NONE", "NONE")), PORTAL, TODAY);
        assertTrue(text.contains("无固定期限"), text);
        assertTrue(!text.contains("剩 "), text);
    }

    @Test
    void 多份合同全列出() {
        String text = HrContractQueryTool.render("研主管", List.of(
                row("HT002", "20240101", "NONE", "NONE"),
                row("HT001", "20210101", "20231231", "20240101")), PORTAL, TODAY);
        assertTrue(text.contains("共 2 份劳动合同（按签订日倒序）"), text);
        assertTrue(text.contains("HT002") && text.contains("HT001"), text);
    }

    @Test
    void 无登录态拒绝() {
        // 真 permissionService（字段不注入）：currentUser=null → resolveScope fail-closed 返回无登录态 scope
        HrContractQueryTool tool = new HrContractQueryTool(null, null, new HrAgentPermissionService());
        String text = tool.execute("{\"person\":\"研主管\"}",
                new org.farm2.aiflow.app.agent.tool.AiAgentToolContext(null, null));
        assertEquals(HrAgentToolSupport.NEED_LOGIN, text);
    }

    private static Map<String, Object> row(String ctno, String ctstart, String ctend, String ctterminate) {
        Map<String, Object> row = new HashMap<>();
        row.put("CTNO", ctno);
        row.put("CTSTART", ctstart);
        row.put("CTEND", ctend);
        row.put("CTTERMINATE", ctterminate);
        return row;
    }
}
