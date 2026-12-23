package org.farm2.skc.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 知识分类批量建树节点（开放 API / 自动建目录使用）。
 * <p>
 * 这是一个纯传输/命令对象，不对应数据库表：{@link #name} 为节点名称，{@link #children} 为其子节点，
 * 递归描述一棵待创建的分类树。树的挂载父节点由 Service 方法的 baseParentId 参数指定，不在本对象中。
 *
 * @author cbtg
 */
@Data
public class SkcTypeTreeNode {
    /**
     * 分类名称（必填）。同一父节点下按名称幂等判重。
     */
    private String name;

    /**
     * 备注（可空）。
     */
    private String note;

    /**
     * 状态：1=启用，0=禁用；为空时由 Service 按默认（启用）处理。
     */
    private String state;

    /**
     * 排序码（可空）。为空时由 Service 自动追加到同级末尾。
     */
    private Integer sortcode;

    /**
     * 子节点列表；为空表示叶子节点。
     */
    private List<SkcTypeTreeNode> children = new ArrayList<>();
}
