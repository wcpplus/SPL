package org.farm2.perf.dto.rrun;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 结果执行记录分页结果（GET /api/perfrrule/runs）。
 * 标准分页四字段与 DataResult 同构，前端 Data_page 可直接消费。
 *
 * @author farm2-perf
 */
@Data
public class PerfRuleRunPage {
    /** 当页行（白名单视图） */
    private List<PerfRuleRunView> rows = new ArrayList<>();
    private int totalSize;
    private int totalPage;
    /** 当前页（从 1 起） */
    private int page;
    private int pageSize;
}
