package org.farm2.perf.dto.cycle;

import lombok.Data;
import java.util.ArrayList;
import java.util.List;

/** 评价收口前的硬护栏明细。 */
@Data
public class PerfCalibrationGuardView {
    private String cycleId;
    private String cstate;
    private boolean allowed;
    /**
     * 拍板方案 A：票已交齐（无待评真人任务），仅剩未关窗口及其连带的考核表未推进时为 true。
     * 前端可放开收口按钮——enter 事务内会先自动补关窗口、推进考核表，再复校全部护栏；
     * 有待评任务/活跃台账/重算/缺采等其他硬阻断时保持 false，补关后考核表仍未到态也会拒绝。
     */
    private boolean autoClosable;
    private int openWindowCount;
    private int pendingTaskCount;
    private int activeFailCount;
    private int unfinishedRecalcCount;
    private int invalidSheetCount;
    private int blockedExtractCount;
    private int blockedExternalCount;
    private List<String> blockedExtractDetails = new ArrayList<>();
    private List<String> blockedExternalDetails = new ArrayList<>();
    private List<String> blockers = new ArrayList<>();
}
