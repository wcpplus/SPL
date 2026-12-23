package org.farm2.perf.treview.service;

import org.farm2.perf.treview.dto.TreviewDrillSheetView;

/**
 * 人才盘点结果依据钻取：项目属主/名单/绑定轴/已发布周期四重白名单。
 *
 * @author farm2-perf
 */
public interface PerfTreviewDrillServiceInter {
    TreviewDrillSheetView sheet(String treviewId, String memberKey, String axis, String login);
}
