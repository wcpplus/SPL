package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.springframework.stereotype.Component;

/**
 * 周期结构快照（CONFJSON）解析单点；P5 结果入口另强制 version=4。
 *
 * <p>F1/F2a/F2b 三个服务各自持有一份私有 parse 副本，F2a-3 台账处置是第四个消费方，
 * 抽组件止涨；旧副本的收口合并列为后续小重构（机械替换，零行为变化）。
 *
 * @author farm2-perf
 */
@Component
public class ConfSnapshotParser {

    /** CONFJSON → 快照（结构损坏给结构化文案；P5 结果入口强制 v4） */
    public ConfSnapshot parse(PerfCycle cycle) {
        if (cycle.getConfjson() == null || cycle.getConfjson().isBlank()) {
            throw new RuntimeException("周期结构快照（CONFJSON）缺失，数据异常请联系管理员");
        }
        try {
            ConfSnapshot snapshot = JSON.parseObject(cycle.getConfjson(), ConfSnapshot.class);
            if (snapshot == null) {
                throw new RuntimeException("null snapshot");
            }
            normalizeProjectDefaults(snapshot);
            return snapshot;
        } catch (RuntimeException e) {
            throw new RuntimeException("周期结构快照（CONFJSON）解析失败，数据异常请联系管理员", e);
        }
    }

    /**
     * F1b 两确认开关的老快照兜底（单点归一，消费处直接拆箱，禁止各处自行判空）：
     * 历史 CONFJSON 没有这两个键时，fastjson2 反序列化得 null——
     * needConfirm 缺省 false（老项目本就没开确认）、needMgrConfirm 缺省 true（双签是确认环节的老语义）。
     * 不升快照 version：全仓无 getVersion 分支，新增键对旧消费方透明。
     */
    private void normalizeProjectDefaults(ConfSnapshot snapshot) {
        ConfSnapshot.Project project = snapshot.getProject();
        if (project == null) {
            return;
        }
        if (project.getNeedConfirm() == null) {
            project.setNeedConfirm(Boolean.FALSE);
        }
        if (project.getNeedMgrConfirm() == null) {
            project.setNeedMgrConfirm(Boolean.TRUE);
        }
        if (project.getInterviewMode() == null || project.getInterviewMode().isBlank()) {
            project.setInterviewMode("0");
        }
    }
}
