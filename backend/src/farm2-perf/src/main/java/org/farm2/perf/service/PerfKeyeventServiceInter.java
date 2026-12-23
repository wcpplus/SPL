package org.farm2.perf.service;

import org.farm2.perf.domain.PerfKeyevent;
import org.farm2.perf.dto.process.KeyeventSaveDto;

import java.util.List;

/**
 * 关键事件（keyevent，平时功过账）服务（F4，D-87 仅管理端登记、只追加）。
 *
 * <p>无属主条：持点码者可对任意考核表登记/删除，v1 不校上级链；view 读通道仍走
 * 评价人+匿名双硬条。删除留 KEYEVENT_DELETE 审计、登记留 KEYEVENT_ADD 审计。
 *
 * @author farm2-perf
 */
public interface PerfKeyeventServiceInter {

    /** 评价人在评分窗查被评人事件时间线（etask 属主+匿名拒绝双硬条） */
    List<PerfKeyevent> listForView(String etaskId, String loginname);

    /** 管理员按考核表查事件时间线（仅点码层拦，无属主条） */
    List<PerfKeyevent> listForAdmin(String sheetId);

    /** 登记一条关键事件（只追加），返回新记录 ID */
    String create(KeyeventSaveDto dto, String loginname);

    /**
     * 修改关键事件（F4 追加）：字段校验/门禁同登记，留 KEYEVENT_EDIT 双快照审计；
     * id/cycleid/sheetid/eventkey/创建人不动，仅改业务字段。
     */
    void update(String id, KeyeventSaveDto dto, String loginname);

    /** 物理删除关键事件并留删除审计（持 del 点码者均可，不设创建人条） */
    void delete(String id, String loginname);
}
