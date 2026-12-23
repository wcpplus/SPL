package org.farm2.form.service.impl;

import java.text.SimpleDateFormat;
import java.util.regex.Pattern;

/**
 * 居民身份证号（fieldtype=17）校验规则：GB 11643-1999。
 *
 * <p>只认 18 位二代证：前 17 位数字 + 末位数字/X；第 7-14 位为真实日历出生日期；
 * 末位按 ISO 7064 MOD 11-2 加权校验。不支持 15 位旧号。
 *
 * @author SPL
 */
public final class FormIdCardRule {

    private static final Pattern PATTERN = Pattern.compile("^\\d{17}[\\dXx]$");
    /** 前 17 位加权因子 */
    private static final int[] WEIGHTS = {7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2};
    /** 加权和 mod 11 → 校验码 */
    private static final char[] CHECK_CODES = {'1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2'};

    private FormIdCardRule() {
    }

    /** 合法身份证号：格式 + 出生日期真实日历 + 校验位（入参须已 trim） */
    public static boolean isValid(String value) {
        if (value == null || !PATTERN.matcher(value).matches()) {
            return false;
        }
        //出生日期：8 位、年份 1900~当前年（SimpleDateFormat 对 0001-0099 也放行，需显式收口，
        //并与前端 Date 算法口径一致）、真实日历日（拒绝 20260231 等）
        String birth = value.substring(6, 14);
        int year = Integer.parseInt(birth.substring(0, 4));
        if (year < 1900 || year > java.time.Year.now().getValue()) {
            return false;
        }
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd");
            sdf.setLenient(false);
            sdf.parse(birth);
        } catch (Exception e) {
            return false;
        }
        int sum = 0;
        for (int i = 0; i < 17; i++) {
            sum += (value.charAt(i) - '0') * WEIGHTS[i];
        }
        char expected = CHECK_CODES[sum % 11];
        char actual = Character.toUpperCase(value.charAt(17));
        return expected == actual;
    }
}
