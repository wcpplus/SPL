package org.farm2.flow.enums;

/**
 * 流程版本状态（内部常量）
 *
 * @author SPL
 */
public class FlowVersionState {
    /** 草稿 */
    public static final String DRAFT = "0";
    /** 当前发布 */
    public static final String PUBLISHED = "1";
    /** 历史版本 */
    public static final String HISTORY = "9";
    /** 试运行快照（设计器测试用，独立于草稿/发布/历史，正式版本查询不含） */
    public static final String TEST = "T";
}
