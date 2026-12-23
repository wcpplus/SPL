package org.farm2.perf.dto;

import lombok.Data;

import java.util.List;

/**
 * F7-S3 共评组共填保存/提交请求体（POST /api/perfshared/{etaskId}/save|submit）。
 *
 * <p>etaskId 只以路径为准，包体不重复携带（服务端按路径任务定位组/sheet/通道）。
 * 静态指标 rows 恒一行 dynId=NONE；动态指标多行，行身份用 rowKey 与 dynOps 关联。
 * 动态行增删走显式 dynOps，不采用"缺席即删除"的全量 dynRows——后续单元只填值、无权删行。
 *
 * @author farm2-perf
 */
@Data
public class SharedSaveDto {

    /** 本通道提交的指标项（仅本通道宇宙内的槽位会落库，越权槽服务端剔除） */
    private List<Item> items;

    /**
     * 动态行显式操作（仅 SORTCODE 第一位单元可提交非空 dynOps，其余单元硬拒）。
     * 只有 added/deletedIds 两个动作：共评动态行注册表不存业务值，无"更新"语义，
     * 行上的值随 items 落 perf_shared_score。
     */
    private DynOps dynOps;

    /** 指标项：gitemId/indkey 双带，rows 为该行集合 */
    @Data
    public static class Item {
        private String gitemId;
        private String indkey;
        private List<Row> rows;
    }

    /** 一行值：dynId 静态=NONE，动态=行 ID；rowKey=前端行内临时键，关联 dynOps.added；values=valuekey→原始值 */
    @Data
    public static class Row {
        private String dynId;
        private String rowKey;
        private java.util.Map<String, Object> values;
    }

    /** 动态行操作集合：added 新行 rowKey（须被 items 中恰好一个动态指标行引用）、deletedIds 待删 dynId */
    @Data
    public static class DynOps {
        private List<String> added;
        private List<String> deletedIds;
    }
}
