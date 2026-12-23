package org.farm2.perf.dto.appeal;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 处理人任务分页结果（端点 11 tasks）。
 *
 * <p>标准分页四字段与 DataResult 同构（前端分页条直接消费）；服务端按当前登录人属主硬过滤，
 * 行视图为 {@link HandlerTaskView} 白名单。与受理总台 {@link ReceiptPageResult} 的区别：
 * 无 handlerCount/zeroHandler（本端点只返回"我的任务"，不存在零处理人场景）。
 *
 * @author farm2-perf
 */
@Data
public class HandlerTaskPageResult {

    /** 当页行 */
    private List<HandlerTaskView> rows = new ArrayList<>();
    /** 总条数 */
    private int totalSize;
    /** 总页数 */
    private int totalPage;
    /** 当前页（从 1 起） */
    private int page;
    /** 每页条数 */
    private int pageSize;
}
