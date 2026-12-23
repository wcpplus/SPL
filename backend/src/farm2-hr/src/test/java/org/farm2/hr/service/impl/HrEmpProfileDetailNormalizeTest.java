package org.farm2.hr.service.impl;

import org.farm2.auth.domain.DicEntity;
import org.farm2.auth.domain.DicType;
import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.auth.service.DicTypeServiceInter;
import org.farm2.form.domain.FormField;
import org.farm2.form.domain.FormGroup;
import org.farm2.tools.db.DataQuery;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/**
 * 员工档案明细组归一校验单测（normalizeDetailGroup，v0.14.1 补强）：
 * 全空行剔除先于必填、日期/时间真实日历、字典/选项合法项（列级缓存）、文本长度/正则、
 * 静态文本列跳过、多值保持数组形态、全部空行=清空（null）、UTF-8 字节上限。
 *
 * @author SPL
 */
@ExtendWith(MockitoExtension.class)
class HrEmpProfileDetailNormalizeTest {

    @Mock private DicEntityServiceInter dicEntityServiceImpl;
    @Mock private DicTypeServiceInter dicTypeServiceImpl;

    private HrEmpProfileServiceImpl service;

    private FormGroup group;
    private List<FormField> fields;

    @BeforeEach
    void setUp() {
        //只挂字典相关依赖，其余依赖在 normalize 路径不接触
        service = new HrEmpProfileServiceImpl();
        ReflectionTestUtils.setField(service, "dicEntityServiceImpl", dicEntityServiceImpl);
        ReflectionTestUtils.setField(service, "dicTypeServiceImpl", dicTypeServiceImpl);

        group = new FormGroup();
        group.setId("g9");
        group.setName("教育经历");
        group.setGtype("2");
        group.setGroupkey("edu_history");

        fields = new ArrayList<>();
        fields.add(field("school", "学校", "1", "0", null, null));
        fields.add(field("gradDate", "毕业日期", "4", "1", null, null));
        fields.add(field("degree", "学历", "11", "0", null, "[{\"label\":\"本科\",\"value\":\"BK\"}]"));
        fields.add(field("majors", "专业方向", "12", "0", null, "[{\"label\":\"计算机\",\"value\":\"CS\"},{\"label\":\"数学\",\"value\":\"MA\"}]"));
        FormField dicCol = field("certType", "证照类型", "5", "0", "dic_cert", null);
        fields.add(dicCol);
        fields.add(field("score", "成绩", "3", "0", null, null));
        fields.add(field("tip", "提示", "8", "0", null, null));
    }

    private FormField field(String key, String name, String type, String required,
                            String dicid, String options) {
        FormField f = new FormField();
        f.setId("f_" + key);
        f.setFieldkey(key);
        f.setName(name);
        f.setFieldtype(type);
        f.setIsrequired(required);
        f.setDicid(dicid);
        f.setOptions(options);
        f.setGroupid("g9");
        return f;
    }

    private void mockDic(String dicid, String... keyids) {
        DicEntity entity = new DicEntity();
        entity.setId("ent_" + dicid);
        lenient().when(dicEntityServiceImpl.getDicEntityByKeyId(dicid)).thenReturn(entity);
        List<DicType> types = new ArrayList<>();
        for (String keyid : keyids) {
            DicType t = new DicType();
            t.setKeyid(keyid);
            types.add(t);
        }
        lenient().when(dicTypeServiceImpl.getDicTypes(any(DataQuery.class))).thenReturn(types);
    }

    /** 基础合法行：学校+毕业日期（毕业日期必填，其余用例在此行上叠加目标列） */
    private Map<String, Object> baseRow() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("school", "X大学");
        row.put("gradDate", "20250601");
        return row;
    }

    private String normalize(Object raw) {
        return ReflectionTestUtils.invokeMethod(service, "normalizeDetailGroup", group, fields, raw);
    }

    @Test
    void 全空行剔除且先于必填校验() {
        Map<String, Object> realRow = new LinkedHashMap<>();
        realRow.put("school", "北京大学");
        realRow.put("gradDate", "20250601");
        Map<String, Object> emptyRow = new LinkedHashMap<>();
        //毕业日期必填，但该行整行为空：应被剔除而非报必填
        String json = normalize(List.of(realRow, emptyRow));
        assertTrue(json.contains("北京大学"));
        assertTrue(!json.contains("gradDate") || json.contains("20250601"));
        org.junit.jupiter.api.Assertions.assertEquals(1, countRows(json));
    }

    @Test
    void 全部行全空返回null_等价清空明细组() {
        Map<String, Object> empty1 = new LinkedHashMap<>();
        Map<String, Object> empty2 = new LinkedHashMap<>();
        assertNull(normalize(List.of(empty1, empty2)));
    }

    @Test
    void 坏日期被拒且提示带行号列名() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("school", "X大学");
        row.put("gradDate", "20251301");//13 月不存在
        RuntimeException ex = assertThrows(RuntimeException.class, () -> normalize(List.of(row)));
        assertTrue(ex.getMessage().contains("第 1 行") && ex.getMessage().contains("毕业日期"));
    }

    @Test
    void 非法字典项被拒_合法项通过() {
        mockDic("dic_cert", "ID", "PASSPORT");
        Map<String, Object> bad = baseRow();
        bad.put("certType", "XXX");
        assertThrows(RuntimeException.class, () -> normalize(List.of(bad)));

        Map<String, Object> good = baseRow();
        good.put("certType", "ID");
        String json = normalize(List.of(good));
        assertTrue(json.contains("\"ID\""));
    }

    @Test
    void 非法内置选项被拒_多选保持数组形态() {
        Map<String, Object> bad = baseRow();
        bad.put("degree", "PHD");//不在选项内
        assertThrows(RuntimeException.class, () -> normalize(List.of(bad)));

        Map<String, Object> good = baseRow();
        good.put("majors", List.of("CS", "MA"));//选项多选：数组原样入库
        String json = normalize(List.of(good));
        assertTrue(json.contains("[\"CS\",\"MA\"]"), json);
    }

    @Test
    void 文本长度校验生效() {
        FormField school = fields.get(0);
        school.setValidlen(5);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("school", "这是一个特别长的学校名称超出限制");
        RuntimeException ex = assertThrows(RuntimeException.class, () -> normalize(List.of(row)));
        assertTrue(ex.getMessage().contains("最大长度"));
    }

    @Test
    void 静态文本列跳过_不校验不入库() {
        Map<String, Object> row = baseRow();
        row.put("tip", "任意内容都不校验");
        String json = normalize(List.of(row));
        assertTrue(!json.contains("tip"), json);
    }

    @Test
    void 数字保持原类型可解析即过_坏数字被拒() {
        Map<String, Object> good = baseRow();
        good.put("score", 95);
        String json = normalize(List.of(good));
        assertTrue(json.contains("95"), json);

        Map<String, Object> bad = baseRow();
        bad.put("score", "abc");
        assertThrows(RuntimeException.class, () -> normalize(List.of(bad)));
    }

    @Test
    void 超长内容按UTF8字节拦截_长中文不再受2048限制() {
        //单行约 3000 中文字符（UTF-8 约 9000 字节）：远超旧 2048 字符上限，但低于 60000 字节，应放行
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 3000; i++) {
            sb.append("经历描述内容");
        }
        Map<String, Object> row = baseRow();
        row.put("school", sb.toString());
        String json = normalize(List.of(row));
        assertTrue(json.length() > 2048);

        //30 行 × 2500 中文字符 ≈ 225000 字节：应被字节上限拦截
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            StringBuilder big = new StringBuilder();
            for (int j = 0; j < 2500; j++) {
                big.append("超长内容");
            }
            Map<String, Object> r = baseRow();
            r.put("school", big.toString());
            rows.add(r);
        }
        RuntimeException ex = assertThrows(RuntimeException.class, () -> normalize(rows));
        assertTrue(ex.getMessage().contains("内容过长"));
    }

    @Test
    void 非数组与非List入参拒绝() {
        assertThrows(RuntimeException.class, () -> normalize("not-a-list"));
        assertNull(normalize(null));
        assertNull(normalize(List.of()));
    }

    @Test
    void 明细身份证号校验位与大小写归一() {
        fields.add(field("idcard", "身份证号", "17", "0", null, null));
        Map<String, Object> row = baseRow();
        row.put("idcard", " 11010519491231002x ");//合法小写 x，trim 后末位归一为大写 X
        String json = normalize(List.of(row));
        assertTrue(json.contains("11010519491231002X"));
        assertTrue(!json.contains("11010519491231002x"));

        Map<String, Object> bad = baseRow();
        bad.put("idcard", "110105194912310021");//校验位错
        RuntimeException ex = assertThrows(RuntimeException.class, () -> normalize(List.of(bad)));
        assertTrue(ex.getMessage().contains("身份证号不合法"));
    }

    @Test
    void 明细性别学历内禀选项校验与trim归一() {
        fields.add(field("gender", "性别", "18", "0", null, null));
        fields.add(field("edu", "学历", "19", "0", null, null));
        Map<String, Object> row = baseRow();
        row.put("gender", "FEMALE");
        row.put("edu", " MASTER ");//带空格：校验通过且入库 trim 为 MASTER
        String json = normalize(List.of(row));
        assertTrue(json.contains("FEMALE") && json.contains("\"MASTER\""));

        Map<String, Object> bad = baseRow();
        bad.put("gender", "女");//须填 code
        RuntimeException ex = assertThrows(RuntimeException.class, () -> normalize(List.of(bad)));
        assertTrue(ex.getMessage().contains("选项不合法"));
    }

    private int countRows(String json) {
        int count = 0;
        boolean in = false;
        for (char c : json.toCharArray()) {
            if (c == '{') {
                in = true;
            } else if (c == '}' && in) {
                count++;
                in = false;
            }
        }
        return count;
    }
}
