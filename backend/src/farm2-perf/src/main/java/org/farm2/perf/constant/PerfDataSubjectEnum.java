package org.farm2.perf.constant;

import java.util.Arrays;

/**
 * 数据池三主体（注册行 SUBJECTTYPE 与池行 SUBJECTTYPE 同源编码）。
 *
 * <p>公司级没有具体主体键，{@code SUBJECTKEY} 统一取哨兵
 * {@link PerfDataConstants#COMPANY_SUBJECTKEY}（NONE）。
 *
 * @author farm2-perf
 */
public enum PerfDataSubjectEnum {

    /** 人：SUBJECTKEY=loginname */
    PERSON("1", "人"),
    /** 机构：SUBJECTKEY=机构 ID，取数时支持机构树上溯 */
    ORG("2", "机构"),
    /** 公司：SUBJECTKEY 恒 NONE */
    COMPANY("3", "公司");

    private final String code;
    private final String label;

    PerfDataSubjectEnum(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public static boolean isValidCode(String code) {
        if (code == null) {
            return false;
        }
        return Arrays.stream(values()).anyMatch(e -> e.code.equals(code));
    }

    /** 非法 code 抛 IllegalArgumentException（保存路径白名单校验用） */
    public static PerfDataSubjectEnum of(String code) {
        return Arrays.stream(values())
                .filter(e -> e.code.equals(code))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("主体类型非法（仅 1人/2机构/3公司）:" + code));
    }
}
