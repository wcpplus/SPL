package org.farm2.form.face;

/**
 * 表单被业务引用的明细（face 层 DTO；消费方列表展示/删除保护提示用）
 *
 * @author SPL
 */
public class FormRefInfo {
    /** 引用来源（模块/业务名，如"流程"） */
    private String source;
    /** 引用明细（如"请假流程（v1·当前发布）"） */
    private String detail;

    public FormRefInfo() {
    }

    public FormRefInfo(String source, String detail) {
        this.source = source;
        this.detail = detail;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getDetail() {
        return detail;
    }

    public void setDetail(String detail) {
        this.detail = detail;
    }
}
