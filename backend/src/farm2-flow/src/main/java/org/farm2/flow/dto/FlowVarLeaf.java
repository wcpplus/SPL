package org.farm2.flow.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 流程变量树叶节点视图（发布校验 source↔target 类型兼容口径）。
 *
 * @author SPL
 */
@Data
@AllArgsConstructor
public class FlowVarLeaf {
    /** 变量 key */
    private String key;
    /** 变量类型 S/N/B/U/P/A（A=明细结构） */
    private String vtype;
    /** 是否多值叶子（来源字段为字典多选6/附件7/选项多选12） */
    private boolean multi;
    /** 多值叶子的来源字段类型码（6/7/12；非多值为 null） */
    private String multiType;
}
