package org.farm2.service.dto;

import lombok.Data;

import java.util.List;

/**
 * /api/wtag/categoryTags 接口请求体
 * <p>
 * 用于知识创建/编辑时的标签选择弹窗，按 Tab（标签分级）拉取分组数据，
 * 并可选叠加"业务模型 / 知识分类"两层过滤（仅在"全部"tab 生效）。
 */
@Data
public class CategoryTagsQueryDto {
    /**
     * 标签名模糊过滤（在类别下的标签集合中过滤），可空
     */
    private String key;

    /**
     * 标签分级枚举名 DOMAIN/ENTITY/SCENE/MANAGE；空表示"全部"tab，返回所有 taglevel 非空的类别
     */
    private String taglevel;

    /**
     * 业务模型 APPMODEL key 列表；仅在 taglevel 为空("全部"tab)时生效，
     * 用于把类别集合限制到与调用方业务相关的范围（LIKE 匹配）
     */
    private List<String> appmodels;

    /**
     * 当前知识所属分类 id 列表（SkcType.id）；仅在 taglevel 为空("全部"tab)时生效，
     * 用于把每个类别下的标签进一步过滤为"同时挂在这些分类上的标签"（交集），
     * 过滤后为空的类别不返回。
     */
    private List<String> typeids;
}
