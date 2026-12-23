package org.farm2.perf.treview.service;

import org.farm2.perf.treview.domain.PerfTreviewTag;
import org.farm2.perf.treview.dto.TreviewTagOptionView;
import org.farm2.perf.treview.dto.TreviewTagSaveDto;

import java.util.List;

/**
 * 人才标签服务：项目隔离、全量保存、软撤标与唯一键内复活。
 *
 * @author farm2-perf
 */
public interface PerfTreviewTagServiceInter {
    /** 启用人才标签字典全集；父字典不存在或停用时明确报错 */
    List<TreviewTagOptionView> options();

    /** 项目当前有效贴标结果 */
    List<PerfTreviewTag> list(String treviewId);

    /** 全量保存某成员标签；仅盘点中可写，返回保存后的有效集合 */
    List<PerfTreviewTag> save(TreviewTagSaveDto dto, String login);
}
