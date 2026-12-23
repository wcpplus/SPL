package org.farm2.perf.treview.dto;

import lombok.Data;
import org.farm2.perf.treview.domain.PerfTreview;
import org.farm2.perf.treview.utils.AxisConfig;

import java.util.ArrayList;
import java.util.List;

/**
 * 矩阵全量视图（端点 GET /matrix/{id}，单次拉取前端分组/筛选，E8）。
 *
 * @author farm2-perf
 */
@Data
public class TreviewMatrixView {
    /** 项目主表（小写字段） */
    private PerfTreview treview;
    /** 横轴配置（解析后） */
    private AxisConfig axisX;
    /** 纵轴配置（解析后） */
    private AxisConfig axisY;
    /** 成员格位行（含实时 HR 信息与双轨兜底标记） */
    private List<MemberRow> members = new ArrayList<>();
    /** 成员总数 */
    private int total;
    /** 已归置人数（双坐标均非 NONE） */
    private int placed;

    /**
     * 单个成员的矩阵行：人员实时信息 + 格位两本账合并平铺。
     */
    @Data
    public static class MemberRow {
        private String memberkey;
        /** 展示姓名（实时 HR 优先，账号注销回退成员快照） */
        private String name;
        private String orgname;
        private String postname;
        /** HR 在职状态码：0未入职/1试用/2正式/3离职/4退休；查不到为 null */
        private String empstatus;
        /** 账号已注销（实时查无此人，回退成员表冗余快照） */
        private boolean accountCanceled;
        // ---- 格位两本账（perf_treview_cell 平铺） ----
        private String gradex;
        private String gradey;
        private String missx;
        private String missy;
        private String origx;
        private String origy;
        private String curx;
        private String cury;
        private String sourcetype;
        private Integer revision;
    }
}
