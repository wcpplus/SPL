package org.farm2.form.service.impl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * FormIdCardRule：18 位身份证格式 + 真实出生日期 + GB 11643 MOD-11 校验位。
 * 11010519491231002X 的校验位为加权和 167 mod 11 = 2 → 'X'。
 */
class FormIdCardRuleTest {

    @Test
    void validIdCardPasses() {
        //校验位 X（大写）
        assertTrue(FormIdCardRule.isValid("11010519491231002X"));
        //小写 x 归一
        assertTrue(FormIdCardRule.isValid("11010519491231002x"));
    }

    @Test
    void wrongCheckDigitRejected() {
        assertFalse(FormIdCardRule.isValid("110105194912310021"));
    }

    @Test
    void yearBefore1900Rejected() {
        //SimpleDateFormat 对 0001-0099 年也放行，须显式收口（与前端 Date 算法同口径）；
        //110105005001010012 的 MOD-11 校验位本身正确，仅因年份被拒
        assertFalse(FormIdCardRule.isValid("110105005001010012"));
    }

    @Test
    void impossibleBirthDateRejected() {
        //1949-02-31 不存在（格式与校验位之外，真实日历校验）
        assertFalse(FormIdCardRule.isValid("11010519490231002X"));
    }

    @Test
    void badFormatRejected() {
        assertFalse(FormIdCardRule.isValid("11010519491231002"));//17 位
        assertFalse(FormIdCardRule.isValid("110105491231002"));//15 位旧号不收
        assertFalse(FormIdCardRule.isValid("11010519491231002A"));//末位非数字/X
        assertFalse(FormIdCardRule.isValid(" 11010519491231002X "));//未 trim 的串不收（调用方负责 trim）
        assertFalse(FormIdCardRule.isValid(null));
        assertFalse(FormIdCardRule.isValid(""));
    }
}
