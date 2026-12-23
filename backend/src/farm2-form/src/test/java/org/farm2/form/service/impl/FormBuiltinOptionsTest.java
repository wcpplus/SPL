package org.farm2.form.service.impl;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** FormBuiltinOptions：性别两项 / 学历七项的 code 合法性与翻译。 */
class FormBuiltinOptionsTest {

    @Test
    void genderOptionsAreMaleFemale() {
        assertEquals(2, FormBuiltinOptions.getOptions(FormFieldType.GENDER).size());
        assertEquals(Set.of("MALE", "FEMALE"), FormBuiltinOptions.validCodes(FormFieldType.GENDER));
        assertTrue(FormBuiltinOptions.isValidCode(FormFieldType.GENDER, "MALE"));
        assertFalse(FormBuiltinOptions.isValidCode(FormFieldType.GENDER, "1"));
        assertEquals("男", FormBuiltinOptions.labelOf(FormFieldType.GENDER, "MALE"));
    }

    @Test
    void educationOptionsAreSevenCodes() {
        assertEquals(7, FormBuiltinOptions.getOptions(FormFieldType.EDUCATION).size());
        assertTrue(FormBuiltinOptions.isValidCode(FormFieldType.EDUCATION, "BACHELOR"));
        assertFalse(FormBuiltinOptions.isValidCode(FormFieldType.EDUCATION, "本科"));
        assertEquals("大学本科", FormBuiltinOptions.labelOf(FormFieldType.EDUCATION, "BACHELOR"));
        //未知 code 回退原值（容错口径）
        assertEquals("XXX", FormBuiltinOptions.labelOf(FormFieldType.EDUCATION, "XXX"));
    }

    @Test
    void nonBuiltinTypeReturnsEmpty() {
        assertTrue(FormBuiltinOptions.getOptions(FormFieldType.TEXT).isEmpty());
        assertFalse(FormBuiltinOptions.supports(FormFieldType.TEXT));
        assertFalse(FormBuiltinOptions.isValidCode(FormFieldType.TEXT, "MALE"));
        assertFalse(FormBuiltinOptions.isValidCode(FormFieldType.GENDER, null));
    }
}
