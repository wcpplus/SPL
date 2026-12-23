package org.farm2.perf.dto.cycle;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 批量动作逐单元结果（F3-2b M4 优化轮：批量建窗/批量开窗）。
 * 逐单元独立事务，部分失败不连坐——成功的已提交，失败的带原因回传，由界面汇总展示。
 *
 * @param <T> 成功载荷类型（建窗为 Void，开窗为 PerfWindowOpenResult）
 */
@Data
public class PerfBatchResult<T> {
    /** 请求单元总数 */
    private int total;
    /** 成功数 */
    private int succeeded;
    /** 逐单元结果（保序，与请求 unitids 同序） */
    private List<Item<T>> items = new ArrayList<>();

    public void addSuccess(String unitId, String unitName, T data) {
        items.add(new Item<>(unitId, unitName, true, null, data));
        succeeded++;
    }

    public void addFailure(String unitId, String unitName, String error) {
        items.add(new Item<>(unitId, unitName, false, error, null));
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Item<T> {
        private String unitId;
        private String unitName;
        private boolean success;
        /** 失败原因（成功为 null） */
        private String error;
        /** 成功载荷（建窗为 null） */
        private T data;
    }
}
