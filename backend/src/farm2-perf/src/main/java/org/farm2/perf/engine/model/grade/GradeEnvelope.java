package org.farm2.perf.engine.model.grade;

import lombok.Data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * GRADEJSON 信封的强类型形态（F4 引擎入参；由 service 层 GradeTreeParser 从 JSON 解析，
 * 引擎包保持零 JSON 依赖）。
 * <ul>
 *   <li>grades：档字典（保序=sort 顺序）；</li>
 *   <li>distScope：1 全体/2 机构/3 岗位/4 机构×岗位（每分段独立冻结 R0、独立跑树）；</li>
 *   <li>roots：根层规则数组（UI 通常单根；多根时前根不入档者流入后根，顺序兜底）。</li>
 * </ul>
 * 名额取整 quotaRounding（R43 真机拍板可配）：HALF_UP 四舍五入（默认，10 号口径）/
 * CEILING 向上取整（不足 1 按 1，部分地方评优细则）/FLOOR 向下取整（严格不超比例，"以内"口径）；
 * smallSample 已随 R42 移除（人数少上会由条件分支 {roster_size}&lt;=N 表达）。
 *
 * @author farm2-perf
 */
@Data
public class GradeEnvelope {
    /** key → 档定义（插入序=sort 序） */
    private Map<String, GradeDef> grades = new LinkedHashMap<>();
    private String distScope;
    private List<GradeNode> roots;
    /** 比例名额取整模式（null 按 HALF_UP）：HALF_UP/CEILING/FLOOR */
    private String quotaRounding = "HALF_UP";
    /** 分段机构（仅 distScope=2/4：显式多选、互不为祖先；service 层展开 memberOrgIds） */
    private List<GradeSegmentOrg> segmentOrgs = new ArrayList<>();
}
