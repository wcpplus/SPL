package org.farm2.perf.analysis.utils;

import org.farm2.perf.analysis.dto.PerfAnalysisQueryRows;
import org.farm2.perf.engine.model.grade.GradeEnvelope;
import org.farm2.perf.engine.model.grade.GradeSegmentOrg;

/** 用冻结分段配置和考核时点机构/岗位快照翻译段名，不读取当前机构或岗位名称。 */
public final class PerfAnalysisSegmentNames {
    private PerfAnalysisSegmentNames() {
    }

    public static String resolve(GradeEnvelope envelope, PerfAnalysisQueryRows.PersonRow person) {
        String key = person.getSegmentKey();
        if (key == null || key.isBlank()) {
            return null;
        }
        String scope = envelope.getDistScope();
        if ("ALL".equals(key) || "1".equals(scope)) {
            return "全体";
        }
        if ("2".equals(scope)) {
            return orgName(envelope, person, key);
        }
        if ("3".equals(scope)) {
            return key.equals(person.getPostId()) ? person.getPostName() : null;
        }
        if ("4".equals(scope)) {
            int split = key.indexOf('|');
            if (split <= 0 || split != key.lastIndexOf('|') || split == key.length() - 1) {
                return null;
            }
            String orgName = orgName(envelope, person, key.substring(0, split));
            String postName = key.substring(split + 1).equals(person.getPostId())
                    ? person.getPostName() : null;
            return orgName == null || postName == null ? null : orgName + " · " + postName;
        }
        return null;
    }

    private static String orgName(GradeEnvelope envelope,
                                  PerfAnalysisQueryRows.PersonRow person,
                                  String segmentOrgId) {
        if (envelope.getSegmentOrgs() != null) {
            for (GradeSegmentOrg segment : envelope.getSegmentOrgs()) {
                if (segmentOrgId.equals(segment.getId())) {
                    return segment.getName();
                }
            }
        }
        return segmentOrgId.equals(person.getOrgId()) ? person.getOrgName() : null;
    }
}
