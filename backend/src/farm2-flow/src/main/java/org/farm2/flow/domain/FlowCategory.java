package org.farm2.flow.domain;

import lombok.Data;

/**
 * 流程分类（树形）
 * 对应表 flow_category。
 *
 * @author SPL
 */
@Data
public class FlowCategory {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    private String name;
    /** 父分类 ID，顶级填 NONE */
    private String parentid;
    /** 树路径码（祖先ID链拼接） */
    private String treecode;
    private Integer sortcode;
}
