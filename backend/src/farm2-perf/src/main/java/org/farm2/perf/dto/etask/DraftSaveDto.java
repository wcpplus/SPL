package org.farm2.perf.dto.etask;

import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 票行写入入参（POST /api/perfetask/draft 与 /submit 共用，F3-1 M3c-3/M3c-4）。
 * 全量覆盖语义：items 为该任务当前全部指标行，dynRows 为动态指标行当前态；
 * 服务端按业务键 diff，库里缺失的草稿行物理删。提交口在同一写入后追加四校验与状态翻转。
 *
 * <p>新建动态行一次提交（F3-2b）：dynRows 新行（id 空）带客户端 rowKey，
 * items 对应票行动态行 dynId 留空、带同一 rowKey，服务端同事务注册行并把票值挂到新 ID，
 * 无需先存草稿取票再提交。
 *
 * @author farm2-perf
 */
@Data
public class DraftSaveDto {

    /** 评价任务 ID */
    private String etaskId;
    /**
     * 客户端持有的版本 token（F3-2a M3，D-42）：取票/上次保存响应的 etag。
     * 服务端在行锁内重取当前 etag 比对，不一致抛"内容已在他处修改，请重新取票"；
     * null 仅在服务端也无票行（首次保存）时接受。
     */
    private String etag;
    /** 指标票行（静态+动态值） */
    private List<ItemInput> items;
    /** 动态指标行当前态（含新增无 id 行、被删除行靠全量 diff 识别） */
    private List<DynRowInput> dynRows;

    @Data
    public static class ItemInput {
        private String gitemId;
        private String indkey;
        private List<RowInput> rows;
    }

    @Data
    public static class RowInput {
        /** NONE=静态行；已存动态行=perf_dynitem.ID；新建动态行留空，凭 rowKey 关联同请求新建的注册表行 */
        private String dynId;
        /**
         * 客户端临时行键：新建动态行时必填，与 DynRowInput.rowKey 配对，
         * 服务端在同事务内把它解析成新生成的 perf_dynitem.ID（一次提交含新行场景）。
         * 静态行/已存动态行可空。
         */
        private String rowKey;
        /** valuekey→值（数字/选项/文本/日期/附件 ID 清单） */
        private Map<String, Object> values;
        /**
         * 预算的 1 基展示行号（P5 校准链路按 dynitem SORTCODE 给出，与界面行序同源）。
         * null=校验器按入参次序自行计数（实时评价整票提交的既有行为）。
         */
        private Integer rowNo;
    }

    @Data
    public static class DynRowInput {
        /** 空=新增行 */
        private String id;
        /** 客户端临时行键：新增行必填且本请求内唯一，供票值行 RowInput.rowKey 关联 */
        private String rowKey;
        private String indkey;
        private String valuesjson;
        private Integer sortcode;
    }
}
