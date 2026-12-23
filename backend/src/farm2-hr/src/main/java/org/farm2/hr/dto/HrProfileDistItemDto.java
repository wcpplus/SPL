package org.farm2.hr.dto;

/**
 * 档案内禀选项维度统计项（性别/学历分布）：code + 中文展示名 + 在职人数。
 * 未填值（字段未采集）归为一项 code="" label="未填"。
 *
 * @author SPL
 */
public class HrProfileDistItemDto {

    /** 选项 code（未填桶为空串） */
    private String code;
    /** 展示名（未填桶为"未填"；未知 code 回退原值） */
    private String label;
    private int count;

    public HrProfileDistItemDto() {
    }

    public HrProfileDistItemDto(String code, String label, int count) {
        this.code = code;
        this.label = label;
        this.count = count;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public int getCount() {
        return count;
    }

    public void setCount(int count) {
        this.count = count;
    }
}
