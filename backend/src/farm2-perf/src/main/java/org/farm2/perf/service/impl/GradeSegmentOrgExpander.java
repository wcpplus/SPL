package org.farm2.perf.service.impl;

import org.farm2.luser.dao.LocalOrgDao;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.perf.engine.model.grade.GradeEnvelope;
import org.farm2.perf.engine.model.grade.GradeSegmentOrg;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 等次分段机构的权威化与子树展开。试算和周期启动共用，确保实时试算与冻结快照口径一致。
 */
final class GradeSegmentOrgExpander {

    private GradeSegmentOrgExpander() {
    }

    static void expand(GradeEnvelope envelope, LocalOrgDao localOrgDao) {
        if (!"2".equals(envelope.getDistScope()) && !"4".equals(envelope.getDistScope())) {
            return;
        }
        List<GradeSegmentOrg> segments = envelope.getSegmentOrgs();
        if (segments == null || segments.isEmpty()) {
            throw new RuntimeException("按机构/机构×岗位分布时必须选择分段机构");
        }
        List<String> codes = new ArrayList<>();
        for (GradeSegmentOrg segment : segments) {
            LocalOrg org = localOrgDao.findById(segment.getId());
            if (org == null || "9".equals(org.getState())) {
                throw new RuntimeException("分段机构不存在或已停用：" + segment.getName());
            }
            segment.setName(org.getName());
            segment.setTreecode(org.getTreecode());
            for (String previous : codes) {
                if (org.getTreecode().startsWith(previous) || previous.startsWith(org.getTreecode())) {
                    throw new RuntimeException("分段机构不能存在包含关系，请去掉上级或下级机构："
                            + org.getName());
                }
            }
            codes.add(org.getTreecode());
        }
        for (GradeSegmentOrg segment : segments) {
            Set<String> memberIds = new LinkedHashSet<>();
            for (LocalOrg sub : localOrgDao.findSubNodes(segment.getId())) {
                memberIds.add(sub.getId());
            }
            segment.setMemberOrgIds(memberIds);
        }
    }
}
