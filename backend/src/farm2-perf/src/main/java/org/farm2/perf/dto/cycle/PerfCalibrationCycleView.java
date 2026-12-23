package org.farm2.perf.dto.cycle;

import lombok.Data;
import org.farm2.perf.dto.PerfGradeItem;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 周期考核结果工作台列表（R2c 起合并公示名单管理：同一接口同时承载结果校准视图
 * 与对外公示勾选/筛选/期限信息）。
 */
@Data
public class PerfCalibrationCycleView {
    private String cycleId;
    private String cstate;
    private Integer resultRev;
    private String calibtime;
    private boolean completed;

    /*--------------------------------- 公示合并区（R2c） ---------------------------------*/

    /** 当前是否受理名单增删（5 恒可预选；6 且 now≤PUBLISHEND 可改；截止后与 7 只读） */
    private boolean editable;
    /** 实际开始时刻（6/7 有值，5/4 为 null） */
    private String publishBegin;
    /** 实际公示截止（6/7 有值） */
    private String publishEnd;
    /** 实际申诉受理截止（6/7 有值） */
    private String appealEnd;
    /** 预演公示截止（仅 5；快照缺天数时 null） */
    private String projectedPublishEnd;
    /** 预演申诉受理截止（仅 5） */
    private String projectedAppealEnd;
    /** 不定档项目=true：不开放等次筛选，等次列统一“不定档” */
    private boolean noGrade;
    /** 等次筛选选项（冻结档字典；不定档项目为空表） */
    private List<PerfGradeItem> gradeOptions = new ArrayList<>();
    /** 当前名单总人数（不受筛选影响，供底部计数） */
    private int publicityTotal;

    private List<Row> rows = new ArrayList<>();

    @Data
    public static class Row {
        private String sheetId;
        private String objkey;
        private String objname;
        private String orgname;
        private String sstate;
        private String exempttype;
        private BigDecimal coef;
        private BigDecimal totalscore;
        private String origrade;
        private String grade;
        /** 等次展示名（不定档项目恒为“不定档”，未知 key 回落原值，无档 null） */
        private String gradeName;
        private Integer rankno;
        private Integer rosterSize;
        private boolean computable;
        private boolean notEntered;
        private String pendingReason;
        private String versionId;
        private Integer versionNo;
        private boolean linkedVersion;
        /** 当前锚点版本是否为申诉办结（SOURCE=2），管理端公示/工作台打"已调整"标识；公开名单六字段不含此列 */
        private boolean appealAdjusted;
        private String sourceObjname;
        private String lastReason;
        private String lastTime;
        private String lastUser;
        private Map<String, Object> evidence;
        /** 是否已在对外公示名单（独立于筛选，全量保存不丢勾选） */
        private boolean selected;
        /** R4F：NONE无/MISSING缺失/ASSIGNED已指定/FINISHED已完成；正文不在结果行返回 */
        private String interviewId;
        private String interviewStatus;
        private String interviewerName;
    }
}
