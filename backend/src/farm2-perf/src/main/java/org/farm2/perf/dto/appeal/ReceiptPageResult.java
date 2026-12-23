package org.farm2.perf.dto.appeal;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 受理总台分页结果（端点 6 receipts）。
 *
 * <p>标准分页四字段与 DataResult 同构（前端 Data_page 可直接消费），
 * 另带实时处理人统计：handlerCount=当前启用且持 perfAppeal.handle 的候选人数，
 * zeroHandler=是否为 0（总台顶部红色横幅，空列表也必须返回故独立于 rows 承载）。
 *
 * @author farm2-perf
 */
@Data
public class ReceiptPageResult {

    /** 当页行 */
    private List<ReceiptView> rows = new ArrayList<>();
    /** 总条数 */
    private int totalSize;
    /** 总页数 */
    private int totalPage;
    /** 当前页（从 1 起） */
    private int page;
    /** 每页条数 */
    private int pageSize;
    /** 启用持权处理人总数（实时统计不缓存） */
    private int handlerCount;
    /** 零处理人标志（handlerCount=0），总台软告警横幅用 */
    private boolean zeroHandler;
}
