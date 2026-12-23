package org.farm2.perf.treview.service;

import org.farm2.perf.treview.domain.CycleOptionRow;
import org.farm2.perf.treview.domain.PerfTreview;
import org.farm2.perf.treview.dto.TreviewCopyDto;
import org.farm2.perf.treview.dto.TreviewGapView;
import org.farm2.perf.treview.dto.TreviewMatrixView;
import org.farm2.perf.treview.dto.TreviewSaveDto;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 人才盘点项目服务（建档/配置/生成矩阵/矩阵视图/复制/作废）。
 *
 * @author farm2-perf
 */
public interface PerfTreviewServiceInter {

    /** 项目分页（默认 CTIME DESC；服务端强制本人创建或 142 管理范围，非管理员不见作废项目） */
    DataResult search(DataQuery query);

    /** 项目详情（含轴配置 JSON 原文） */
    PerfTreview detail(String id);

    /** 建档（草稿态），返回新项目 ID */
    String add(TreviewSaveDto dto, String login);

    /** 编辑信息/轴配置（态0全改、态1仅绑定与档名；带项目级乐观锁） */
    void edit(TreviewSaveDto dto, String login);

    /** 作废（0/1/2 → 9，留痕 VOID） */
    void voidProject(String id, String login);

    /** 已发布定档周期下拉（CSTATE=7 且 NOGRADE=0） */
    List<CycleOptionRow> cycleOptions();

    /** 周期等次字典全集（轴选周期快捷生成的数据源，GRADEJSON.grades 按 sort 保序） */
    List<org.farm2.perf.treview.utils.AxisConfig.GradeOption> cycleGrades(String cycleId);

    /** 周期选择弹窗后台分页（关键字/项目/分类子树过滤），返回 {data,totalSize,totalPage,page,pageSize} */
    java.util.Map<String, Object> cyclePage(org.farm2.perf.treview.dto.CyclePageDto dto);

    /** 生成矩阵（草稿 0→盘点中 1，锁轴结构；自动落格 + 待归置三件套） */
    void generate(String id, String login);

    /** 矩阵全量视图（项目+两轴配置+成员格位行+实时 HR 信息） */
    TreviewMatrixView matrix(String id);

    /** 缺口/缺数清单（复用矩阵同一数据口径，纯计算不分页） */
    TreviewGapView gaps(String id);

    /** 项目复制（含规则与全部在名单成员，不带格位/标签/留痕），返回新项目 ID */
    String copy(TreviewCopyDto dto, String login);

    /** 定稿（盘点中 1→已定稿 2，整体只读，FINALIZE 留痕） */
    void finalizeProject(String id, String login);

    /** 定稿退回（已定稿 2→盘点中 1，不解锁名单，REOPEN 留痕） */
    void reopenProject(String id, String login);

    /** 批量物理删除作废项目（仅 TSTATE=9；级联清名单/格位/标签/留痕） */
    void batchPurge(java.util.List<String> ids, String login);
}
