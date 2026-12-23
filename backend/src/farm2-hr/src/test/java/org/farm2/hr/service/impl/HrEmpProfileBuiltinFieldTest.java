package org.farm2.hr.service.impl;

import org.farm2.form.domain.FormField;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * HrEmpProfileServiceImpl 档案语义字段标量校验（normalizeAndValidate）：
 * 17 身份证（GB 11643）、18 性别 / 19 学历（内禀固定选项 code）。
 * 三个分支均不触库，无需 mock 依赖。
 */
@ExtendWith(MockitoExtension.class)
class HrEmpProfileBuiltinFieldTest {

    private final HrEmpProfileServiceImpl service = new HrEmpProfileServiceImpl();

    private FormField field(String type) {
        FormField f = new FormField();
        f.setFieldkey("k");
        f.setName("字段");
        f.setFieldtype(type);
        f.setIsrequired("0");
        return f;
    }

    @SuppressWarnings("unchecked")
    private List<String> normalize(FormField field, Object raw) {
        return (List<String>) ReflectionTestUtils.invokeMethod(service, "normalizeAndValidate", field, raw);
    }

    // ---------------- 身份证（17） ----------------

    @Test
    void validIdCardAcceptedTrimmedAndUpper() {
        //trim 后末位小写 x 归一为大写 X 存储
        assertEquals(List.of("11010519491231002X"), normalize(field("17"), " 11010519491231002x "));
    }

    @Test
    void wrongCheckDigitRejected() {
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> normalize(field("17"), "110105194912310021"));
        assertTrue(ex.getMessage().contains("身份证号不合法"));
    }

    @Test
    void old15DigitIdRejected() {
        assertThrows(RuntimeException.class, () -> normalize(field("17"), "110105491231002"));
    }

    @Test
    void blankIdCardSkippedWhenOptional() {
        assertTrue(normalize(field("17"), "  ").isEmpty());
    }

    // ---------------- 性别（18）/学历（19）/籍贯（21） ----------------

    @Test
    void validBuiltinCodesAccepted() {
        assertEquals(List.of("MALE"), normalize(field("18"), "MALE"));
        assertEquals(List.of("BACHELOR"), normalize(field("19"), " BACHELOR "));
        assertEquals(List.of("44"), normalize(field("21"), " 44 "));
    }

    @Test
    void nonStandardValuesRejected() {
        //自由文本（旧学历数据/中文"男"）不允许直接写入语义字段
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> normalize(field("18"), "男"));
        assertTrue(ex.getMessage().contains("选项不合法"));
        assertThrows(RuntimeException.class, () -> normalize(field("19"), "大学本科"));
        //籍贯同理：中文名/非清单码拒收（Excel 导入名称反查走 resolveCode，不走本通道）
        assertThrows(RuntimeException.class, () -> normalize(field("21"), "广东省"));
        assertThrows(RuntimeException.class, () -> normalize(field("21"), "99"));
    }

    @Test
    void blankBuiltinOptionSkippedWhenOptional() {
        assertTrue(normalize(field("19"), "").isEmpty());
    }
}
