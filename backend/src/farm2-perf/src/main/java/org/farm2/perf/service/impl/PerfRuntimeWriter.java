package org.farm2.perf.service.impl;

import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.utils.FarmEmojiUtils;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfRaterListMapper;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfRaterList;
import org.farm2.perf.domain.PerfResolveFail;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.tools.db.commons.FarmUUID;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 运行时行落库器（F1-5 抽出）：考核表/360 名单/不足下限台账三组固定列批量 INSERT，
 * 启动（PerfCycleServiceImpl.start）与花名册补建（PerfSheetServiceImpl.createSheets）
 * 共用同一入口，杜绝两处列清单漂移。
 *
 * <p>约定与 F1-4 一致：500/批；调用方负责预生成 ID/initInsertBean/emoji（此处统一做）；
 * 空集合禁止调 batchInsert（foreach 渲染非法 SQL），本组件统一空集跳过。
 *
 * @author farm2-perf
 */
@Component
public class PerfRuntimeWriter {

    private static final int BATCH = 500;

    private final PerfSheetMapper perfSheetMapper;
    private final PerfRaterListMapper perfRaterListMapper;
    private final PerfResolveFailMapper perfResolveFailMapper;
    private final PerfEtaskMapper perfEtaskMapper;

    public PerfRuntimeWriter(PerfSheetMapper perfSheetMapper,
                             PerfRaterListMapper perfRaterListMapper,
                             PerfResolveFailMapper perfResolveFailMapper,
                             PerfEtaskMapper perfEtaskMapper) {
        this.perfSheetMapper = perfSheetMapper;
        this.perfRaterListMapper = perfRaterListMapper;
        this.perfResolveFailMapper = perfResolveFailMapper;
        this.perfEtaskMapper = perfEtaskMapper;
    }

    /** 考核表批量物化（启动全量/补建增量）；list 必须非空 */
    public void insertSheets(List<PerfSheet> sheets, FarmUserContext currentUser) {
        List<PerfSheet> buffer = new ArrayList<>();
        for (PerfSheet sheet : sheets) {
            if (sheet.getId() == null) {
                FarmDbFields.initInsertBean(sheet, currentUser);
                sheet.setId(FarmUUID.getUUID32());
                FarmEmojiUtils.emojiHandle(sheet);
            }
            buffer.add(sheet);
            if (buffer.size() == BATCH) {
                perfSheetMapper.batchInsert(buffer);
                buffer.clear();
            }
        }
        if (!buffer.isEmpty()) {
            perfSheetMapper.batchInsert(buffer);
        }
    }

    /**
     * 仅本人确认模式占位（F1b D-70 语句6）：把本批新表 MGRCONFIRM 置 1/时间 NULL（语义"无需复核"）。
     * 启动全量与花名册补建两条造表路径在 insertSheets 同事务调用，事务内他会话不可见、无 0 值窗口；
     * 空集合跳过，500/批与 batchInsert 同尺。
     */
    public void markNoMgrConfirm(String cycleId, List<String> sheetIds, String now) {
        if (sheetIds == null || sheetIds.isEmpty()) {
            return;
        }
        List<String> buffer = new ArrayList<>();
        for (String sheetId : sheetIds) {
            buffer.add(sheetId);
            if (buffer.size() == BATCH) {
                perfSheetMapper.markNoMgrConfirm(cycleId, buffer, now);
                buffer.clear();
            }
        }
        if (!buffer.isEmpty()) {
            perfSheetMapper.markNoMgrConfirm(cycleId, buffer, now);
        }
    }

    /** 360 名单行批量落库（空集合法=常态，直接跳过） */
    public void insertRaterRows(String cycleId, List<PerfCyclePlanner.RaterRow> rows,
                                FarmUserContext currentUser) {
        if (rows.isEmpty()) {
            return;
        }
        List<PerfRaterList> buffer = new ArrayList<>();
        for (PerfCyclePlanner.RaterRow r : rows) {
            PerfRaterList entity = new PerfRaterList();
            FarmDbFields.initInsertBean(entity, currentUser);
            entity.setId(FarmUUID.getUUID32());
            entity.setCycleid(cycleId);
            entity.setSheetid(r.sheetId);
            entity.setRatergroupid(r.raterGroupId);
            entity.setCandidatekey(r.candidateKey);
            entity.setCandname(r.candName == null ? r.candidateKey : r.candName);
            entity.setLstate(r.lstate);
            entity.setReason(r.reason);
            entity.setAuditkey("NONE");
            FarmEmojiUtils.emojiHandle(entity);
            buffer.add(entity);
            if (buffer.size() == BATCH) {
                perfRaterListMapper.batchInsert(buffer);
                buffer.clear();
            }
        }
        if (!buffer.isEmpty()) {
            perfRaterListMapper.batchInsert(buffer);
        }
    }

    /** 不足下限台账行批量落库（FAILTYPE=4；空集合法=常态，直接跳过） */
    public void insertFailRows(String cycleId, List<PerfCyclePlanner.FailRow> rows,
                               FarmUserContext currentUser) {
        if (rows.isEmpty()) {
            return;
        }
        List<PerfResolveFail> buffer = new ArrayList<>();
        for (PerfCyclePlanner.FailRow r : rows) {
            PerfResolveFail entity = new PerfResolveFail();
            FarmDbFields.initInsertBean(entity, currentUser);
            entity.setId(FarmUUID.getUUID32());
            entity.setCycleid(cycleId);
            entity.setSheetid(r.sheetId);
            entity.setGroupid(r.groupId);
            entity.setUnitid(r.unitId);
            entity.setEvaltype("6");
            entity.setFailtype("4");
            entity.setReason(r.reason);
            entity.setFailsafe(r.failsafe);
            entity.setFstate("1");
            FarmEmojiUtils.emojiHandle(entity);
            buffer.add(entity);
            if (buffer.size() == BATCH) {
                perfResolveFailMapper.batchInsert(buffer);
                buffer.clear();
            }
        }
        if (!buffer.isEmpty()) {
            perfResolveFailMapper.batchInsert(buffer);
        }
    }

    /**
     * 开窗评价任务批量物化（F2a-2；空集合法=纯提取组，直接跳过）。
     * 实体由开窗服务预填 TSTATE/ANONYMOUS/RATERKEY（跳过占位为 NONE），此处统一 ID/骨架/emoji/分批。
     */
    public void insertEtasks(List<PerfEtask> tasks, FarmUserContext currentUser) {
        if (tasks == null || tasks.isEmpty()) {
            return;
        }
        List<PerfEtask> buffer = new ArrayList<>();
        for (PerfEtask task : tasks) {
            if (task.getId() == null) {
                FarmDbFields.initInsertBean(task, currentUser);
                task.setId(FarmUUID.getUUID32());
                FarmEmojiUtils.emojiHandle(task);
            }
            buffer.add(task);
            if (buffer.size() == BATCH) {
                perfEtaskMapper.batchInsert(buffer);
                buffer.clear();
            }
        }
        if (!buffer.isEmpty()) {
            perfEtaskMapper.batchInsert(buffer);
        }
    }

    /**
     * 通用解析失败台账批量落库（F2a-2 开窗处置；空集跳过）。
     * 与 {@link #insertFailRows} 的 6 型专用入口区别：EVALTYPE/FAILTYPE/FSTATE/HANDLERKEY
     * 全部由调用方按七型解析结果填充（自动跳过 FSTATE=3+HANDLERKEY=SYSTEM，转人工 FSTATE=1）。
     */
    public void insertResolveFails(List<PerfResolveFail> rows, FarmUserContext currentUser) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        List<PerfResolveFail> buffer = new ArrayList<>();
        for (PerfResolveFail row : rows) {
            if (row.getId() == null) {
                FarmDbFields.initInsertBean(row, currentUser);
                row.setId(FarmUUID.getUUID32());
                FarmEmojiUtils.emojiHandle(row);
            }
            buffer.add(row);
            if (buffer.size() == BATCH) {
                perfResolveFailMapper.batchInsertWithHandler(buffer);
                buffer.clear();
            }
        }
        if (!buffer.isEmpty()) {
            perfResolveFailMapper.batchInsertWithHandler(buffer);
        }
    }
}
