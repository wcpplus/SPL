package org.farm2.perf.dto.publicity;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 发布闸只读视图（R3d 刀3，详设 §6.4/§10.1 GET /api/perfcycle/{id}/publish-gate）。
 *
 * <p>R3d 覆盖前三道：①公示展示期限、②申诉受理期限、③未办结申诉明细；
 * R4a 补第④道结果完整性与补发标志。白名单 DTO，字段集合有反射断言钉死，禁止内嵌实体。
 *
 * @author farm2-perf
 */
@Data
public class PerfPublishGateView {

    private String cycleId;
    /** 周期态（1~8），供 R4 发布页判断入口与只读态 */
    private String cstate;

    /** 公示截止时刻 yyyyMMddHHmmss（未进入公示为 null） */
    private String publishEnd;
    /** 申诉受理截止时刻 yyyyMMddHHmmss（未进入公示为 null） */
    private String appealEnd;

    /** ①公示展示是否已到期（now &gt; publishEnd） */
    private boolean publishExpired;
    /** ②申诉受理是否已到期（now &gt; appealEnd） */
    private boolean appealExpired;

    /** ③未办结申诉总数（ASTATE 1/2/3） */
    private int openAppealCount;
    /** 其中待受理（1）数 */
    private int pendingCount;
    /** 其中待处理（2）数 */
    private int assignedCount;
    /** 其中处理中（3）数 */
    private int handlingCount;
    /** ③申诉闸是否放行（未办结为 0） */
    private boolean appealGateOpen;

    /**
     * 前三道闸综合放行（双期限均到期且无未办结申诉）。
     * 注意：不含第④道结果完整性，发布服务须另校并锁内重查。
     */
    private boolean timeAndAppealReady;

    /** ④结果完整性是否通过（R4a：completenessErrors 为空即 true，落库 RESULTJSON 全量装配判定） */
    private boolean resultComplete;
    /** ④逐人点名错误明细（R4a：空集合=全场完整；发布按钮据此置灰并展示谁卡住，不抛异常） */
    private List<String> completenessErrors = new ArrayList<>();
    /**
     * 四道闸综合放行（R4a）：前三闸 {@link #timeAndAppealReady} 且第④闸 {@link #resultComplete}。
     * 前端据此一个布尔决定发布按钮是否可点；服务端发布时仍在周期锁内重查，不信视图旧值。
     */
    private boolean readyToPublish;
    /**
     * 补发标志（R4a 审查 M4）：同项目存在考核期间更晚（ENDDATE 更大，同期比 ID）的已发布周期时为 true。
     * 后端算好，前端不自行查历史；为 true 时发布确认框须警告"本次为补发，不改变更晚周期已产生的结果事件"。
     * 发布前预判只读 ENDDATE/ID（此刻本周期 PUBLISHTIME 尚为空，不能用三元组排序键）。
     */
    private boolean laterPublished;

    /** 未办结申诉等待明细（按提交时间升序，回答"还在等什么"） */
    private List<OpenAppealItem> items = new ArrayList<>();

    /** 单条未办结申诉等待项。 */
    @Data
    public static class OpenAppealItem {
        /** 工单 ID */
        private String appealId;
        /** 被考核人姓名 */
        private String objname;
        /** 工单状态码 1/2/3 */
        private String astate;
        /** 状态中文名（待受理/待处理/处理中） */
        private String astateName;
        /** 提交时刻 yyyyMMddHHmmss（停留时长起算） */
        private String ctime;
        /** 停留时长白话文本（N天N小时/N小时N分/N分钟） */
        private String stayText;
    }
}
