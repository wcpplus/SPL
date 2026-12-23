package org.farm2.flow.engine;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.Set;

/**
 * 明细变量的结构元数据（env 组装时把行数组 JSON 包装为 list/count/sum 结构用）。
 * 由调用方按发布表单树（GTYPE=2 的组、组内 fieldtype=3 的数字列）算出。
 *
 * @author SPL
 */
@Data
@AllArgsConstructor
public class DetailSpec {
    /** 明细上下文变量键（formkey.groupkey，如 FLOW_EXPENSE.items） */
    private String vkey;
    /** 行内数字列的裸 fieldkey 集合（sum 派生口径）；无数字列给空集 */
    private Set<String> numericFieldkeys;
}
