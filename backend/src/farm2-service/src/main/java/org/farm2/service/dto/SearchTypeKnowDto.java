package org.farm2.service.dto;

import lombok.Data;

@Data
public class SearchTypeKnowDto {
    private String typeid;
    private int pagesize;
    private int page;
    private String sortModel;
    /**
     * 标签过滤：可选。传入标签 key 后，仅返回分类下挂有该标签的知识。
     * 为空表示不按标签过滤。过滤范围是分类下全部知识，与分页无关。
     */
    private String tagkey;

    public int getPagesize() {
        if (pagesize == 0) {
            return 1;
        }
        return pagesize;
    }
}
