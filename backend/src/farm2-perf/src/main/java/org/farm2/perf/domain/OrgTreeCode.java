package org.farm2.perf.domain;

import lombok.Data;

/**
 * 机构树码投影（范围解析：机构 ID→TREECODE，子树前缀匹配用）。
 *
 * @author farm2-perf
 */
@Data
public class OrgTreeCode {
    /** 机构 ID */
    private String id;
    /** 树路径码（父码+自身码；LIKE CONCAT(treecode,'%') 命中自身与全部下级） */
    private String treecode;
}
