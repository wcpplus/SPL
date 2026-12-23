package org.farm2.service.agent;

import org.farm2.hr.dto.RosterProfileFieldsDto;
import org.farm2.hr.dto.profile.ProfileFieldViewDto;
import org.farm2.hr.dto.profile.ProfileValueNodeDto;
import org.farm2.hr.service.impl.HrEmpBirthdaySource;
import org.farm2.service.agent.HrAgentPermissionService.AgentHrScope;
import org.farm2.tools.db.DataResult;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * M2 明细工具纯函数单测：脱敏/截断/值归一化三路/类型分派断言/视野过滤渲染。
 * SQL 与视野链路（resolveScope→dao）留联调验收。
 */
class HrDetailToolsTest {

    private static final int SENTINEL = HrAgentPermissionService.GRADE_NUM_UNKNOWN;
    private static final AgentHrScope PORTAL = new AgentHrScope(true, false, "hr1", null, SENTINEL);
    private static final AgentHrScope DUTY = new AgentHrScope(false, true, "boss", "T001", 5);

    // ============================== 脱敏 ==============================

    @Test
    void 身份证打码前3后4() {
        assertEquals("110***********1234", HrAgentMasking.maskIdCard("110101199001011234"));
        assertEquals("110***1234", HrAgentMasking.maskIdCard("1101011234")); // 10 位：星号=原长-7
        assertEquals("*******", HrAgentMasking.maskIdCard("1234567"));        // 不足 8 位全打码
        assertNull(HrAgentMasking.maskIdCard(null));
    }

    // ============================== 合同 ==============================

    @Test
    void 合同天数窗口钳制() {
        assertEquals(30, HrContractExpiringTool.clampDays(null));
        assertEquals(30, HrContractExpiringTool.clampDays("abc"));
        assertEquals(1, HrContractExpiringTool.clampDays("0"));
        assertEquals(45, HrContractExpiringTool.clampDays("45"));
        assertEquals(90, HrContractExpiringTool.clampDays("999"));
    }

    @Test
    void 合同渲染过滤计数与被挡提示() {
        List<Map<String, Object>> candidates = List.of(
                contractRow("u1", "张三", "HT001", daysLater(10)),
                contractRow("u2", "李四", "HT002", daysLater(20)),
                contractRow("u3", "王五", "HT003", daysLater(30)));
        // 视野只放行 u1/u3，u2 被挡
        String text = HrContractExpiringTool.render(candidates, Set.of("u1", "u3"), 1, DUTY, 30,
                LocalDate.now());
        assertTrue(text.contains("2 名员工"), text);
        assertTrue(text.contains("张三"));
        assertTrue(text.contains("王五"));
        assertTrue(!text.contains("李四"), "视野外人员不出现");
        assertTrue(text.contains("另有 1 人超出您的可见范围"));
        assertTrue(text.contains("剩 10 天"));
    }

    @Test
    void 合同PORTAL_HR视野无被挡提示() {
        List<Map<String, Object>> candidates = List.of(
                contractRow("u1", "张三", "HT001", daysLater(10)));
        String text = HrContractExpiringTool.render(candidates, Set.of("u1"), 0, PORTAL, 30,
                LocalDate.now());
        assertTrue(!text.contains("超出"), "PORTAL_HR 不显示被挡提示");
        assertTrue(text.contains("视野：全公司"));
    }

    private static Map<String, Object> contractRow(String userkey, String name, String ctno, String ctend) {
        Map<String, Object> row = new HashMap<>();
        row.put("USERKEY", userkey);
        row.put("EMPNAME", name);
        row.put("CTNO", ctno);
        row.put("CTEND", ctend);
        return row;
    }

    private static String daysLater(int days) {
        return HrAgentToolSupport.yyyyMmDd(LocalDate.now().plusDays(days));
    }

    // ============================== 生日 ==============================

    @Test
    void 生日收集窗口过滤排序与非法跳过() {
        LocalDate today = LocalDate.now();
        Map<String, String> valueByUser = new java.util.LinkedHashMap<>();
        valueByUser.put("u1", "1990" + mmdd(today.plusDays(3)));   // 3 天后
        valueByUser.put("u2", "1990" + mmdd(today.plusDays(1)));   // 1 天后（应排前）
        valueByUser.put("u3", "1990" + mmdd(today.plusDays(40)));  // 窗口外
        valueByUser.put("u4", "19901301");                          // 非法生日串
        valueByUser.put("u5", "1990" + mmdd(today.plusDays(2)));   // 视野外
        HrEmpBirthdaySource.Source source = new HrEmpBirthdaySource.Source("bd", false);

        List<HrBirthdayUpcomingTool.Entry> entries = HrBirthdayUpcomingTool.collectUpcoming(
                valueByUser, source, Set.of("u1", "u2", "u3", "u4"), today, 30);

        assertEquals(2, entries.size());
        assertEquals("u2", entries.get(0).userkey(), "按剩余天数升序");
        assertEquals("u1", entries.get(1).userkey());
        assertEquals(3, entries.get(1).days());
    }

    @Test
    void 生日只输出月日() {
        assertEquals("2月9日", HrBirthdayUpcomingTool.toMonthDay("19900209"));
        assertEquals("12月31日", HrBirthdayUpcomingTool.toMonthDay("20001231"));
    }

    private static String mmdd(LocalDate date) {
        return date.format(java.time.format.DateTimeFormatter.ofPattern("MMdd"));
    }

    // ============================== 花名册 ==============================

    @Test
    void 花名册状态码归一() {
        assertEquals("0,1,2", HrRosterQueryTool.normalizeStatus(null));
        assertEquals("0,1,2", HrRosterQueryTool.normalizeStatus("  "));
        assertEquals("1,3", HrRosterQueryTool.normalizeStatus("1,x,3"));
        assertEquals("0,1,2", HrRosterQueryTool.normalizeStatus("x,9"), "全非法回落默认");
        assertEquals("2", HrRosterQueryTool.normalizeStatus("2"));
    }

    @Test
    void 花名册渲染带视野内总数() {
        Map<String, Object> row = new HashMap<>();
        row.put("NAME", "张三");
        row.put("ORGNAME", "研发部");
        row.put("POSITIONNAME", "工程师");
        row.put("STATUSCODE", "1");
        row.put("ENTRYDATE", "20260101");
        DataResult result = new DataResult(List.of(row), 36); // 总数 36，本页 1 行

        // 审查 L2：被挡提示改覆盖面中性表述（与查询条件无关的 universe 候选不说"未列出"）
        String text = HrRosterQueryTool.render(result, 10, 17, DUTY, null, null, 0, null);

        assertTrue(text.contains("视野内共 36 人"), text);
        assertTrue(text.contains("仅列前 1 人"));
        assertTrue(text.contains("张三（研发部，工程师，试用，2026-01-01 入职）"));
        assertTrue(text.contains("您的可见范围共覆盖全公司 10/17 人"), text);
        assertTrue(!text.contains("超出您的可见范围"), "花名册不再使用 universe 口径被挡提示");
    }

    @Test
    void 花名册岗位过滤口径标注() {
        // 岗位查人（position 参数）：口径行须标注模糊匹配与命中岗位数，防把"匹配2个岗位"误读为精确单岗
        DataResult result = new DataResult(List.of(), 0);
        String text = HrRosterQueryTool.render(result, 8, 17, DUTY, null, "软件研发工程师", 2, null);
        assertTrue(text.contains("（岗位名包含「软件研发工程师」，匹配 2 个岗位）"), text);
        String single = HrRosterQueryTool.render(result, 8, 17, DUTY, null, "董事长", 1, null);
        assertTrue(single.contains("（岗位名包含「董事长」）"), single);
        assertTrue(!single.contains("匹配"), "单岗位命中不标注匹配数");
    }

    @Test
    void 花名册机构过滤口径标注() {
        // org 参数（M2.1 补）：口径行须标注机构名与"含下级"子树语义，防误读为仅本机构
        DataResult result = new DataResult(List.of(), 10);
        String text = HrRosterQueryTool.render(result, 10, 17, DUTY, null, null, 0, "WCP项目组");
        assertTrue(text.contains("（机构「WCP项目组」含下级）"), text);
        String noOrg = HrRosterQueryTool.render(result, 10, 17, DUTY, null, null, 0, null);
        assertTrue(!noOrg.contains("（机构「"), "无机构过滤不标注（视野口径自带\"所在机构\"字样，须精确匹配标注形态）");
    }

    // ============================== 档案详情 ==============================

    @Test
    void fields参数解析() {
        assertNull(HrEmpProfileGetTool.parseFieldsFilter(null));
        assertNull(HrEmpProfileGetTool.parseFieldsFilter(" , ,"));
        assertEquals(Set.of("学历", "籍贯"), HrEmpProfileGetTool.parseFieldsFilter("学历, 籍贯"));
    }

    @Test
    void 档案值翻译与打码() {
        // 枚举单选：code → label
        ProfileFieldViewDto edu = field("f_edu", "19", "MASTER");
        assertEquals("硕士研究生", HrEmpProfileGetTool.valueDisplay(edu, Map.of("MASTER", "硕士研究生")));
        // 选项多选：逗号串逐段翻译
        ProfileFieldViewDto multi = field("f_multi", "12", "A,B");
        assertEquals("甲、乙", HrEmpProfileGetTool.valueDisplay(multi, Map.of("A", "甲", "B", "乙")));
        // 身份证：先翻译表为空 → 原值 → 打码
        ProfileFieldViewDto idcard = field("f_id", "17", "110101199001011234");
        assertEquals("110***********1234", HrEmpProfileGetTool.valueDisplay(idcard, null));
        // 生日：完整 8 位收成 M月d日（与打码身份证同屏防爆破，联调实证补充）
        ProfileFieldViewDto birthday = field("f_b", "20", "19851020");
        assertEquals("10月20日", HrEmpProfileGetTool.valueDisplay(birthday, null));
        // 生日脏值（非 8 位数字）原样放行不炸
        ProfileFieldViewDto dirtyBd = field("f_b2", "20", "约10月");
        assertEquals("约10月", HrEmpProfileGetTool.valueDisplay(dirtyBd, null));
        // 未命中翻译表落原值
        ProfileFieldViewDto raw = field("f_x", "5", "KEYID9");
        assertEquals("KEYID9", HrEmpProfileGetTool.valueDisplay(raw, Map.of("K1", "甲")));
        // 空值
        ProfileFieldViewDto empty = field("f_e", "1", null);
        assertEquals("", HrEmpProfileGetTool.valueDisplay(empty, null));
    }

    private static ProfileFieldViewDto field(String fieldkey, String fieldtype, String value) {
        ProfileFieldViewDto field = new ProfileFieldViewDto();
        field.setFieldkey(fieldkey);
        field.setName(fieldkey);
        field.setFieldtype(fieldtype);
        if (value != null) {
            ProfileValueNodeDto node = new ProfileValueNodeDto();
            node.setSeq(1);
            node.setValue(value);
            field.setValues(List.of(node));
        }
        return field;
    }

    // ============================== 档案查询（类型分派与归一化） ==============================

    @Test
    void 字段定位按名称或标识() {
        RosterProfileFieldsDto dto = fieldsDto(
                item("f_edu", "学历", "19", List.of(), List.of()),
                item("f_city", "籍贯", "21", List.of(), List.of()));
        assertEquals("f_edu", HrEmpProfileQueryTool.findField(dto, "学历").getFieldkey());
        assertEquals("f_city", HrEmpProfileQueryTool.findField(dto, "F_CITY").getFieldkey());
        assertNull(HrEmpProfileQueryTool.findField(dto, "年龄"));
        assertNull(HrEmpProfileQueryTool.findField(null, "学历"));
    }

    @Test
    void 字段定位模糊兜底唯一命中放行() {
        // 联调实踩：模型把类型名"学历"当字段名传（字段真名"最高学历"）——名称包含唯一命中放行
        RosterProfileFieldsDto dto = fieldsDto(
                item("f_edu", "最高学历", "19", List.of(), List.of()),
                item("f_city", "籍贯", "21", List.of(), List.of()));
        assertEquals("f_edu", HrEmpProfileQueryTool.findField(dto, "学历").getFieldkey());
    }

    @Test
    void 字段定位模糊多候选歧义不放行() {
        // "学历"同时被"最高学历/第一学历"包含：精确匹配短路不到（无"学历"字段），模糊多候选→不放行
        RosterProfileFieldsDto dto = fieldsDto(
                item("f_edu1", "最高学历", "19", List.of(), List.of()),
                item("f_edu2", "第一学历", "19", List.of(), List.of()));
        assertNull(HrEmpProfileQueryTool.findField(dto, "学历"));
        assertEquals(2, HrEmpProfileQueryTool.findFieldCandidates(dto, "学历").size());
        // 精确匹配优先于模糊：存在"学历"字段时即使另有"最高学历"也短路命中
        RosterProfileFieldsDto dto2 = fieldsDto(
                item("f_edu", "学历", "19", List.of(), List.of()),
                item("f_edu1", "最高学历", "19", List.of(), List.of()));
        assertEquals("f_edu", HrEmpProfileQueryTool.findField(dto2, "学历").getFieldkey());
    }

    @Test
    void 枚举值归一化三路() {
        // 内禀/选项：label 与 code 双通
        RosterProfileFieldsDto.Item opt = item("f_edu", "学历", "19",
                List.of(option("MASTER", "硕士研究生"), option("BACHELOR", "大学本科")), List.of());
        assertEquals("MASTER", HrEmpProfileQueryTool.normalizeEnumValue(opt, "硕士研究生"));
        assertEquals("BACHELOR", HrEmpProfileQueryTool.normalizeEnumValue(opt, "BACHELOR"));
        assertNull(HrEmpProfileQueryTool.normalizeEnumValue(opt, "博士"));
        // 字典：name 与 keyid 双通
        RosterProfileFieldsDto.Item dic = item("f_d", "部门", "5",
                List.of(), List.of(dic("K1", "研发"), dic("K2", "市场")));
        assertEquals("K2", HrEmpProfileQueryTool.normalizeEnumValue(dic, "市场"));
        assertEquals("K1", HrEmpProfileQueryTool.normalizeEnumValue(dic, "K1"));
        assertNull(HrEmpProfileQueryTool.normalizeEnumValue(dic, "财务"));
    }

    @Test
    void 生日字段对非HR禁止精确与区间查询() {
        // 审查 M2：fieldtype=20 的等值/区间是打码身份证的爆破预言机，非 PORTAL_HR 一律拒绝
        org.farm2.hr.dao.HrEmpProfileValueDao valueDao =
                org.mockito.Mockito.mock(org.farm2.hr.dao.HrEmpProfileValueDao.class);
        HrAgentPermissionService permissionService =
                org.mockito.Mockito.mock(HrAgentPermissionService.class);
        org.mockito.Mockito.when(permissionService.resolveScopeCached(org.mockito.ArgumentMatchers.any()))
                .thenReturn(DUTY);
        RosterProfileFieldsDto dto = fieldsDto(
                item("f006", "生日", "20", List.of(), List.of()));
        HrEmpProfileQueryTool tool = new HrEmpProfileQueryTool(
                new org.farm2.hr.service.HrEmpRosterServiceInter() {
                    @Override
                    public org.farm2.tools.db.DataResult searchRoster(
                            org.farm2.tools.db.DataQuery query, List<String> profileFields) {
                        throw new UnsupportedOperationException();
                    }

                    @Override
                    public org.farm2.tools.db.DataResult searchRoster(
                            org.farm2.tools.db.DataQuery query, List<String> profileFields,
                            java.util.Collection<String> limitUserkeys) {
                        throw new UnsupportedOperationException();
                    }

                    @Override
                    public RosterProfileFieldsDto getProfileFields() {
                        return dto;
                    }

                    @Override
                    public List<org.farm2.hr.dto.HrProfileDistItemDto> distByBuiltinField(
                            String fieldtype, java.util.Collection<String> activeUserkeys) {
                        throw new UnsupportedOperationException();
                    }
                }, valueDao, null, permissionService);
        org.farm2.aiflow.app.agent.tool.AiAgentToolContext ctx =
                new org.farm2.aiflow.app.agent.tool.AiAgentToolContext(null, null);

        String eq = tool.execute("{\"field\":\"生日\",\"value\":\"19851020\"}", ctx);
        assertTrue(eq.contains("不支持"), eq);
        String range = tool.execute("{\"field\":\"生日\",\"value\":\"19850101\",\"value_to\":\"19901231\"}", ctx);
        assertTrue(range.contains("不支持"), range);
        // 拒绝发生在任何 dao 查询之前
        org.mockito.Mockito.verifyNoInteractions(valueDao);
    }

    @Test
    void 日期归一化() {
        assertEquals("20260228", HrEmpProfileQueryTool.normalizeDate("2026-02-28"));
        assertEquals("20260228", HrEmpProfileQueryTool.normalizeDate("20260228"));
        assertEquals("20260228", HrEmpProfileQueryTool.normalizeDate("2026/02/28"));
        assertNull(HrEmpProfileQueryTool.normalizeDate("2026/2/28"), "非零填充月日凑不满 8 位，拒绝");
        assertNull(HrEmpProfileQueryTool.normalizeDate("2026-2"));
        assertNull(HrEmpProfileQueryTool.normalizeDate(null));
    }

    // ============================== 支撑件 ==============================

    @Test
    void 视野说明与被挡提示() {
        assertEquals("全公司", HrAgentToolSupport.scopeLabel(PORTAL));
        assertEquals("您所在机构及下级、职等不高于您的人员", HrAgentToolSupport.scopeLabel(DUTY));
        assertEquals("仅您本人",
                HrAgentToolSupport.scopeLabel(new AgentHrScope(false, false, "u", null, SENTINEL)));
        assertEquals("", HrAgentToolSupport.suppressedNote(PORTAL, 5));
        assertEquals("", HrAgentToolSupport.suppressedNote(DUTY, 0));
        assertEquals("另有 3 人超出您的可见范围未列出。", HrAgentToolSupport.suppressedNote(DUTY, 3));
    }

    @Test
    void 日期列格式化() {
        assertEquals("2026-10-16", HrAgentToolSupport.isoDate("20261016"));
        assertEquals("abc", HrAgentToolSupport.isoDate("abc"));
        assertNull(HrAgentToolSupport.isoDate(null));
    }

    // ============================== 字段发现 ==============================

    @Test
    void 字段清单渲染选项与字典对照() {
        RosterProfileFieldsDto dto = fieldsDto(
                item("f_edu", "学历", "19",
                        List.of(option("MASTER", "硕士研究生")), List.of()),
                item("f_d", "民族", "5", List.of(), List.of(dic("K1", "汉族"))));
        dto.setVersion("3");

        // execute 走 rosterService 接口，用匿名假件直供 dto 驱动渲染路径
        String text = renderFieldsList(dto);
        assertTrue(text.contains("版本 3"));
        assertTrue(text.contains("学历（标识 f_edu，类型 学历）"), text);
        assertTrue(text.contains("硕士研究生=MASTER"));
        assertTrue(text.contains("汉族"));
    }

    /** 复刻工具渲染（工具 execute 依赖 rosterService 接口，此处直调渲染路径核心） */
    private static String renderFieldsList(RosterProfileFieldsDto dto) {
        HrProfileFieldsListTool tool = new HrProfileFieldsListTool(
                new org.farm2.hr.service.HrEmpRosterServiceInter() {
                    @Override
                    public org.farm2.tools.db.DataResult searchRoster(
                            org.farm2.tools.db.DataQuery query, List<String> profileFields) {
                        throw new UnsupportedOperationException();
                    }

                    @Override
                    public org.farm2.tools.db.DataResult searchRoster(
                            org.farm2.tools.db.DataQuery query, List<String> profileFields,
                            java.util.Collection<String> limitUserkeys) {
                        throw new UnsupportedOperationException();
                    }

                    @Override
                    public RosterProfileFieldsDto getProfileFields() {
                        return dto;
                    }

                    @Override
                    public List<org.farm2.hr.dto.HrProfileDistItemDto> distByBuiltinField(
                            String fieldtype, java.util.Collection<String> activeUserkeys) {
                        throw new UnsupportedOperationException();
                    }
                });
        return tool.execute("{}", null);
    }

    // ============================== DTO 构造件 ==============================

    private static RosterProfileFieldsDto fieldsDto(RosterProfileFieldsDto.Item... items) {
        RosterProfileFieldsDto dto = new RosterProfileFieldsDto();
        dto.setFields(new java.util.ArrayList<>(List.of(items)));
        return dto;
    }

    private static RosterProfileFieldsDto.Item item(String fieldkey, String name, String fieldtype,
                                                    List<RosterProfileFieldsDto.Option> options,
                                                    List<RosterProfileFieldsDto.DicItem> dicItems) {
        RosterProfileFieldsDto.Item item = new RosterProfileFieldsDto.Item();
        item.setFieldkey(fieldkey);
        item.setName(name);
        item.setFieldtype(fieldtype);
        item.setOptions(options);
        item.setDicItems(dicItems);
        return item;
    }

    private static RosterProfileFieldsDto.Option option(String value, String label) {
        RosterProfileFieldsDto.Option o = new RosterProfileFieldsDto.Option();
        o.setValue(value);
        o.setLabel(label);
        return o;
    }

    private static RosterProfileFieldsDto.DicItem dic(String keyid, String name) {
        RosterProfileFieldsDto.DicItem d = new RosterProfileFieldsDto.DicItem();
        d.setKeyid(keyid);
        d.setName(name);
        return d;
    }
}
