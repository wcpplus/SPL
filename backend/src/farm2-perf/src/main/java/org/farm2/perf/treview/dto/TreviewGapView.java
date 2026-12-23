package org.farm2.perf.treview.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 盘点缺口/缺数清单（只读）：人员级问题行 + 轴配置级漏绑提醒。
 * 统计均按“人数”去重，一人同时有多种问题只计一次；rows 仅含有问题的人。
 *
 * @author farm2-perf
 */
@Data
public class TreviewGapView {
    /** 项目成员总数 */
    private int total;
    /** 至少存在一种缺口/缺数问题的人数 */
    private int gapCount;
    /** 尚未进入正式格的人数（含待选行、待选列、待选区、未生成格位） */
    private int unplacedCount;
    /** 至少一轴无考核数据的人数 */
    private int noDataCount;
    /** 至少一轴依法不定档的人数 */
    private int exemptCount;
    /** 至少一轴有等次但未绑到轴档的人数 */
    private int unboundCount;
    /** 轴配置级提醒（即使暂时不影响成员也展示） */
    private List<String> configWarnings = new ArrayList<>();
    /** 人员级问题清单 */
    private List<GapRow> rows = new ArrayList<>();

    @Data
    public static class GapRow {
        private String memberkey;
        private String name;
        private String orgname;
        private String postname;
        private String curx;
        private String cury;
        /** 白话问题说明，一人可有多条 */
        private List<String> issues = new ArrayList<>();
    }
}
