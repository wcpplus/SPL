package org.farm2.perf.archive;

import org.farm2.perf.dao.PerfAppealMapper;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfInterviewMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfAppeal;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfInterview;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSheet;
import org.springframework.stereotype.Component;

/** 在审计产生时固化周期归属；对象以后物理删除也不影响归档回溯。 */
@Component
public class PerfAuditCycleResolver {
    private final PerfSheetMapper sheetMapper;
    private final PerfEtaskMapper etaskMapper;
    private final PerfScoreMapper scoreMapper;
    private final PerfAppealMapper appealMapper;
    private final PerfInterviewMapper interviewMapper;

    public PerfAuditCycleResolver(PerfSheetMapper sheetMapper, PerfEtaskMapper etaskMapper,
                                  PerfScoreMapper scoreMapper, PerfAppealMapper appealMapper,
                                  PerfInterviewMapper interviewMapper) {
        this.sheetMapper = sheetMapper;
        this.etaskMapper = etaskMapper;
        this.scoreMapper = scoreMapper;
        this.appealMapper = appealMapper;
        this.interviewMapper = interviewMapper;
    }

    /** 全局目标、数据注册等无周期归属返回 null；无法识别的历史对象同样不猜测。 */
    public String resolve(String objType, String objId) {
        if (objType == null || objId == null || objId.isBlank()) {
            return null;
        }
        return switch (objType) {
            case "CYCLE" -> objId;
            case "SHEET", "PUBLIC" -> sheetCycle(objId);
            case "ETASK" -> etaskCycle(objId);
            case "SCORE" -> scoreCycle(objId);
            case "APPEAL" -> appealCycle(objId);
            case "INTERVIEW" -> interviewCycle(objId);
            default -> null;
        };
    }

    private String sheetCycle(String id) {
        PerfSheet row = sheetMapper.findById("PERF_SHEET", id);
        return row == null ? null : row.getCycleid();
    }

    private String etaskCycle(String id) {
        PerfEtask row = etaskMapper.findById("PERF_ETASK", id);
        return row == null ? null : row.getCycleid();
    }

    private String scoreCycle(String id) {
        //共评模块部分 SCORE 审计直接以 sheetId 为对象，优先兼容该既有口径。
        String sheetCycle = sheetCycle(id);
        if (sheetCycle != null) {
            return sheetCycle;
        }
        PerfScore row = scoreMapper.findById("PERF_SCORE", id);
        return row == null ? null : row.getCycleid();
    }

    private String appealCycle(String id) {
        PerfAppeal row = appealMapper.findById("PERF_APPEAL", id);
        return row == null ? null : row.getCycleid();
    }

    private String interviewCycle(String id) {
        PerfInterview row = interviewMapper.findById("PERF_INTERVIEW", id);
        return row == null ? null : row.getCycleid();
    }
}
