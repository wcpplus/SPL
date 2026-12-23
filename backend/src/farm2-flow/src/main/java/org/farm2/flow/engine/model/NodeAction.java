package org.farm2.flow.engine.model;

import lombok.Data;

/**
 * 人工节点办理按钮（PARAS.actions 元素）。
 *
 * @author SPL
 */
@Data
public class NodeAction {
    /** 按钮文字 */
    private String label;
    /** 按钮值（点击后写入决策变量 node.<节点ID>.result；会签下不得为 TRANSFER/VOID/NONE） */
    private String value;
    /** 会签投票归类：approve 同意类 / reject 否决类；空=非会签节点不归类 */
    private String vote;
}
