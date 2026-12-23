package org.farm2.perf.dto.cycle;

import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 校准预览/提交共用草稿。只允许按服务端下发的真实行 ID 修改人工输入。 */
@Data
public class PerfCalibrationRequest {
    private String sheetId;
    private Integer resultRev;
    /** 正式提交必填；预览可空 */
    private String reason;
    /** 不传表示不修改；非负、最多四位小数 */
    private BigDecimal coef;
    private List<ValueChange> scoreChanges = new ArrayList<>();
    private List<ValueChange> sharedChanges = new ArrayList<>();
    private DynOps dynOps = new DynOps();
    /** 被修改/删除的 score、shared、dynitem 行 ID → 客户端持有 ETIME */
    private Map<String, String> expectedInputTimes = new LinkedHashMap<>();

    @Data
    public static class ValueChange {
        private String id;
        private Map<String, Object> values = new LinkedHashMap<>();
    }

    @Data
    public static class DynOps {
        private List<DynAdd> added = new ArrayList<>();
        private List<DynUpdate> updated = new ArrayList<>();
        private List<String> deletedIds = new ArrayList<>();
    }

    @Data
    public static class DynAdd {
        private String rowKey;
        private String groupId;
        private String indkey;
        /** dynitem 行自定义值 */
        private Map<String, Object> values = new LinkedHashMap<>();
        private Integer sortcode;
        /**
         * 申诉历史恢复专用：按历史真实 DYNID 重建被删行（详设 §7 第 7 条，恢复保持行身份）。
         * 非空时 prepare/Writer 用该 ID 落 dynitem 与关联票，不分配新 ID；正常新增恒为 null。
         */
        private String restoreDynId;
        /** 只给这些明确指定的评价任务创建评分行；templateId 继承对应任务通道身份，不再默认复制到全组。 */
        private List<ChannelValue> channelValues = new ArrayList<>();
        /** 普通评价组新增行的共填当前值 */
        private Map<String, Object> sharedValue = new LinkedHashMap<>();
    }

    @Data
    public static class ChannelValue {
        private String templateId;
        private Map<String, Object> values = new LinkedHashMap<>();
    }

    @Data
    public static class DynUpdate {
        private String dynId;
        private Map<String, Object> values = new LinkedHashMap<>();
        private Integer sortcode;
    }
}
