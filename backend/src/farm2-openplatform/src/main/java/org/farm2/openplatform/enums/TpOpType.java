package org.farm2.openplatform.enums;

/**
 * 数据变更语义
 *
 * @author farm2-openplatform
 */
public enum TpOpType {
    /**
     * 新增或更新（幂等 upsert）
     */
    UPSERT("新增或更新"),
    /**
     * 删除（调用方软删：STATE=0）
     */
    DELETE("删除"),
    ;
    private final String title;

    TpOpType(String title) {
        this.title = title;
    }

    public String getTitle() {
        return title;
    }
}
