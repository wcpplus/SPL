package org.farm2.perf.treview.service;

import org.farm2.perf.treview.domain.PerfTreviewAudit;
import org.farm2.perf.treview.domain.PerfTreviewCell;
import org.farm2.perf.treview.dto.TreviewCellKeyDto;
import org.farm2.perf.treview.dto.TreviewMoveDto;
import org.farm2.perf.treview.dto.TreviewRecalcDto;

import java.util.List;

/**
 * 盘点校准服务（第二刀）：拖动挪格/手动安置/一键恢复/重新落格 + 留痕查询。
 *
 * @author farm2-perf
 */
public interface PerfTreviewCellServiceInter {

    /** 挪格/安置（行级 CAS + MOVE/PLACE 留痕），返回更新后格位（含新 REVISION） */
    PerfTreviewCell move(TreviewMoveDto dto, String login);

    /** 一键恢复自动定位（CUR 拨回 ORIG，RESTORE 留痕） */
    PerfTreviewCell restore(TreviewCellKeyDto dto, String login);

    /** 重新落格（keep 保留人工 / force 全部重算，RECALC 留痕，整笔 CAS 冲突回滚） */
    void recalc(TreviewRecalcDto dto, String login);

    /** 全场调整流水（时间倒序，可另按人/操作人筛由服务层扩展） */
    List<PerfTreviewAudit> listAudit(String treviewId);

    /** 个人移动轨迹（详情窗，时间正序） */
    List<PerfTreviewAudit> personAudit(String treviewId, String memberKey);
}
