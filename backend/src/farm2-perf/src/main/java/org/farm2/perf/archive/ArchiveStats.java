package org.farm2.perf.archive;

import java.util.Map;

/** 归档前计算的周期级和人员级轻量统计。 */
public record ArchiveStats(Map<String, Object> cycleSummary,
                           Map<String, Map<String, Object>> personSummaries) {
}
