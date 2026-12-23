package org.farm2.perf.service;

import org.farm2.perf.dto.sheet.PerfSheetCoefDto;
import org.farm2.perf.dto.sheet.PerfSheetCreateDto;
import org.farm2.perf.dto.sheet.PerfSheetCreateResult;
import org.farm2.perf.dto.sheet.PerfSheetFlagDto;
import org.farm2.perf.dto.sheet.PerfSheetRemoveDto;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

/**
 * 考核表（花名册）服务（P4-F1-5，详设 §5.3）。
 *
 * @author farm2-perf
 */
public interface PerfSheetServiceInter {

    /** 花名册分页（query 已含 CYCLEID 作用域规则；默认 CTIME ASC=启动顺序） */
    public DataResult searchSheet(DataQuery query);

    /** 系数批量调整（逐行审计；重算接线归 F3） */
    public void editCoef(PerfSheetCoefDto dto);

    /** 特殊处理标记/取消（≠0→SSTATE=9；取消回流 1/2 随周期态，详设 §2.3 手工回流） */
    public void setExempt(PerfSheetFlagDto dto);

    /** 个人说明（≤512 字；noteMap 录入口，F1-4 挂账 F1-5 补） */
    public void setNote(PerfSheetFlagDto dto);

    /** 补建：画像现算快照 + 360 名单同步未关窗组（已关组跳过） + 默认 EXEMPTTYPE=1 */
    public PerfSheetCreateResult createSheets(PerfSheetCreateDto dto);

    /** 移除：仅 CSTATE≤3 且逐表零 score；级联物理删七表 + 审计 */
    public void removeSheets(PerfSheetRemoveDto dto);

    /**
     * F3-4 手动再关闭（POST /{id}/reclose，点码 090 perfEtask.correct）：
     * 先清同表重开特许标记残留（D-34），再以原子 NOT IN 子查询把考核表 4 评价中→5 待校准，
     * 仍有待评（TSTATE=1）任务时原子语句返 0，点名报错不推进。审计 TASK_CLOSE（objtype=SHEET）。
     */
    public void reclose(String sheetId, String editorLoginname);
}
