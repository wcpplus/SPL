package org.farm2.service.agent;

/**
 * 智能体敏感字段脱敏（M2 拍板，单点落地——禁止各工具各写一份）。
 *
 * <p>打码范围=fieldtype 17（身份证号）中间打码 + contacts 联系方式不进返回集
 * （contacts 剔除在 hr_emp_profile_get 组装处，不在本类）；hr_emp_profile_get 是唯一
 * 返回敏感字段的工具（roster 五列/合同/生日均不含），打码只此一处调用。
 */
final class HrAgentMasking {

    private HrAgentMasking() {
    }

    /**
     * 身份证号中间打码：保留前 3 位 + 后 4 位（110***********1234），星号数=原长-7；
     * 不足 8 位的脏值全打码（不暴露任何片段）。
     */
    static String maskIdCard(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        if (value.length() < 8) {
            return "*".repeat(Math.max(value.length(), 1));
        }
        return value.substring(0, 3) + "*".repeat(value.length() - 7) + value.substring(value.length() - 4);
    }
}
