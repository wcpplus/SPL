package org.farm2.perf.dto.cycle;

import lombok.Data;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.engine.model.Scheme;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 单张考核表校准编辑视图；评分行不返回匿名评价人的真实身份。 */
@Data
public class PerfCalibrationSheetView {
    private String cycleId;
    private String cstate;
    private Integer resultRev;
    private String calibtime;
    private boolean completed;
    private PerfSheet sheet;
    private Scheme scheme;
    private Map<String, Object> input = new LinkedHashMap<>();
    private PerfSheetResultSnapshot result;
    private List<ScoreRow> scoreRows = new ArrayList<>();
    private List<SharedRow> sharedRows = new ArrayList<>();
    private List<DynRow> dynRows = new ArrayList<>();
    /**
     * 共评组填写通道（4 型组每个评价人单元一条，按活表位次排序）。
     * 工作台按通道分卡对齐评价期共填窗：字段可写/只读展示/不渲染三态完全照此配置，不做兜底。
     */
    private List<SharedChannel> sharedChannels = new ArrayList<>();
    private List<PerfCalibrationVersionEntry> versions = new ArrayList<>();
    private Map<String, Object> fileMetas = new LinkedHashMap<>();

    @Data
    public static class ScoreRow {
        private String id;
        private String groupId;
        private String unitId;
        private String unitName;
        /** 服务端分配的不透明通道键；匿名单元不含真实评价人登录名 */
        private String channelKey;
        private String raterKey;
        private String indkey;
        private String dynId;
        private String etime;
        private boolean readOnly;
        private Map<String, Object> values = new LinkedHashMap<>();
    }

    @Data
    public static class SharedRow {
        private String id;
        private String groupId;
        private String indkey;
        private String dynId;
        private String etime;
        private String modjson;
        private boolean readOnly;
        private Map<String, Object> values = new LinkedHashMap<>();
    }

    @Data
    public static class DynRow {
        private String id;
        private String groupId;
        private String indkey;
        private String etime;
        private Integer sortcode;
        private String rowstate;
        private String rowKind;
        private Map<String, Object> values = new LinkedHashMap<>();
    }

    /**
     * 共评组单个填写通道（=一个评价人单元），与评价期 SharedViewDto 的宇宙/展示槽同尺。
     */
    @Data
    public static class SharedChannel {
        private String groupId;
        private String groupName;
        private String unitId;
        private String unitName;
        /** 组内第一通道：动态行增删权属其所有（对齐评价期 canManageDyn，活表 SORTCODE 首行）。 */
        private boolean firstChannel;
        /**
         * 可写宇宙 gitemId→可写 valuekey 集：
         * 整体 null=通道未配 RATABLEJSON 全可评；内层缺 gitemId 键=该挂接全可评；空集=该挂接只读。
         */
        private Map<String, Set<String>> universe;
        /** 只读展示槽 gitemId→展示 valuekey 集（SHOWVALUEJSON 解析）；无配置为 null。 */
        private Map<String, Set<String>> showValues;
    }
}
