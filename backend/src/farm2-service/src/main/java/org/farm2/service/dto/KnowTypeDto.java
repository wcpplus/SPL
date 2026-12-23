package org.farm2.service.dto;

import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 封装知识分类信息
 */
@Data
public class KnowTypeDto {
    private String typeId;
    private String parentId;
    private String name;
    private int sort;
    private int knowNum;//当前分类下知识（受 farm2.config.business.type.num 影响，模式1时含子分类总数）
    private int directKnowNum;//本分类直接知识数（不含子分类，数据库口径，不受展示模式参数影响，供前端区分索引同步空态）
    private boolean isMoreKnow;//是否子分类有更多知识
    private List<Map<String, Object>> knows;//分类下知识
}
