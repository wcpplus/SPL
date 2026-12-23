package org.farm2.hr.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 汇报链走查视图（只读能力，供绩效 3/4 型评价人解析等“沿上级链找人”场景）。
 * chain=自直属上级起逐级向上的登录名有序序列（不含本人）；reason=链终止原因码。
 *
 * @author farm2-hr
 */
@Data
public class UpChainView {
    /** 起点无有效汇报线（无有效行，或有效行上级为 NONE 哨兵） */
    public static final String REASON_NO_MANAGER = "1";
    /** 正常到顶：中游有效汇报线的上级为 NONE 哨兵 */
    public static final String REASON_TOP = "2";
    /** 汇报链断裂：中游人员查不到有效汇报线（STATE=1 + ENDDATE=NONE） */
    public static final String REASON_BROKEN = "3";
    /** 检测到汇报环：沿链回到了本人或已出现过的节点 */
    public static final String REASON_RING = "4";
    /** 触达深度上限（脏数据保护，chain 返回截断前的部分） */
    public static final String REASON_MAX_DEPTH = "5";

    /** 链上登录名，自直属上级起逐级向上，不含本人 */
    private List<String> chain = new ArrayList<>();

    /** 终止原因码（见本类 REASON_* 常量） */
    private String reason;
}
