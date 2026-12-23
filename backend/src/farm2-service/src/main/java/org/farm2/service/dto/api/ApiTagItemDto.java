package org.farm2.service.dto.api;

import lombok.Data;

/**
 * 接口：标签列表项
 * <p>
 * 一个标签可能挂在多个类别下 —— 本接口采用"扁平返回 + 类别信息内嵌"策略：
 * 同一 tagkey 若归属 N 个类别，返回 N 条记录（每条 categoryId/categoryName/taglevel 不同）。
 * 调用方按 tagkey 去重即可。
 *
 * @author cbtg
 */
@Data
public class ApiTagItemDto {
    /**
     * 标签唯一键（<b>外部系统调 /api/v1/know/upload 时 tagKeys 传的就是这个</b>）
     */
    private String tagkey;

    /**
     * 标签显示名称
     */
    private String name;

    /**
     * 排序码
     */
    private Integer sortcode;

    /**
     * 标签状态：1=启用，0=禁用
     */
    private String state;

    /**
     * 备注
     */
    private String note;

    /**
     * 所属类别 id；标签未挂任何类别时为 null
     */
    private String categoryId;

    /**
     * 所属类别名称；标签未挂任何类别时为 null
     */
    private String categoryName;

    /**
     * 标签等级：DOMAIN/ENTITY/SCENE/MANAGE；类别未定义分级或标签未挂类别时为 null
     */
    private String taglevel;
}
