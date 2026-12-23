package org.farm2.perf.treview.dto;

import lombok.Data;

/**
 * 周期选择弹窗后台分页入参（P6-1）：关键字 / 单项目 / 项目分类子树 三维过滤 + 分页。
 *
 * @author farm2-perf
 */
@Data
public class CyclePageDto {
    private Integer page;
    private Integer pageSize;
    /** 关键字：周期名或所属项目名模糊 */
    private String keyword;
    /** 单项目过滤（左树点项目叶子） */
    private String projectId;
    /** 项目分类过滤（左树点分类，服务端解析子树项目 IN） */
    private String categoryId;
}
