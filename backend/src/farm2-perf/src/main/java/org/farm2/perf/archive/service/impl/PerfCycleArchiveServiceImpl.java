package org.farm2.perf.archive.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.archive.ArchiveAttachmentBundle;
import org.farm2.perf.archive.ArchivePackagePaths;
import org.farm2.perf.archive.ArchivePackageVerifier;
import org.farm2.perf.archive.ArchivePackageWriter;
import org.farm2.perf.archive.ArchiveQuery;
import org.farm2.perf.archive.ArchiveStats;
import org.farm2.perf.archive.PerfArchiveAttachmentService;
import org.farm2.perf.archive.PerfArchiveCatalog;
import org.farm2.perf.archive.PerfArchiveDirectoryResolver;
import org.farm2.perf.archive.PerfArchiveJdbcStore;
import org.farm2.perf.archive.PerfArchiveStatsService;
import org.farm2.perf.archive.dto.ArchivePreview;
import org.farm2.perf.archive.dto.ArchiveResult;
import org.farm2.perf.archive.dto.ArchiveTablePreview;
import org.farm2.perf.archive.model.ArchiveEntry;
import org.farm2.perf.archive.model.ArchiveManifest;
import org.farm2.perf.archive.model.ArchiveVerificationResult;
import org.farm2.perf.archive.service.PerfCycleArchiveService;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.utils.PerfSha256Utils;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 周期归档编排：文件先完成并复读校验，在线清理和归档标记后执行。 */
@Service
@Slf4j
public class PerfCycleArchiveServiceImpl implements PerfCycleArchiveService {
    private final PerfCycleDao cycleDao;
    private final PerfProjectDao projectDao;
    private final PerfArchiveDirectoryResolver directoryResolver;
    private final PerfArchiveJdbcStore store;
    private final PerfArchiveAttachmentService attachmentService;
    private final PerfArchiveStatsService statsService;
    private final ArchivePackageVerifier verifier;
    private final PerfAuditServiceInter auditService;

    public PerfCycleArchiveServiceImpl(PerfCycleDao cycleDao, PerfProjectDao projectDao,
                                       PerfArchiveDirectoryResolver directoryResolver,
                                       PerfArchiveJdbcStore store,
                                       PerfArchiveAttachmentService attachmentService,
                                       PerfArchiveStatsService statsService,
                                       ArchivePackageVerifier verifier,
                                       PerfAuditServiceInter auditService) {
        this.cycleDao = cycleDao;
        this.projectDao = projectDao;
        this.directoryResolver = directoryResolver;
        this.store = store;
        this.attachmentService = attachmentService;
        this.statsService = statsService;
        this.verifier = verifier;
        this.auditService = auditService;
    }

    @Override
    public ArchivePreview preview(String cycleId) {
        PerfCycle cycle = requireEligible(cycleDao.findById(cycleId));
        java.nio.file.Path archiveRoot = directoryResolver.requireRoot();
        directoryResolver.requireUsableSpace(archiveRoot, 0);
        ArchivePreview view = new ArchivePreview();
        view.setCycleId(cycle.getId());
        view.setCycleName(cycle.getName());
        view.setProjectId(cycle.getProjectid());
        PerfProject project = projectDao.findById(cycle.getProjectid());
        view.setProjectName(project == null ? cycle.getProjectid() : project.getName());
        view.setArchiveRev(PerfArchiveCatalog.FORMAT_VERSION);

        long exportRows = 0;
        long cleanRows = 0;
        for (ArchiveQuery query : PerfArchiveCatalog.queries(cycleId)) {
            long count = store.count(query);
            exportRows += count;
            if (query.cleanOnline()) {
                cleanRows += count;
            }
            view.getTables().add(new ArchiveTablePreview(query.tableName(), count,
                    query.cleanOnline() ? "CLEAN" : "KEEP"));
        }
        view.setTotalExportRows(exportRows);
        view.setTotalCleanRows(cleanRows);
        view.setUnfinishedInterviewCount(count(cycleId,
                "SELECT ID FROM PERF_INTERVIEW WHERE CYCLEID=? AND FINISHTIME IS NULL"));
        ArchiveAttachmentBundle attachments = attachmentService.load(cycleId);
        view.setAttachmentCount(attachments.fileCount());
        view.setAttachmentRegistrationCount(attachments.registrations().size());
        view.setAttachmentBytes(attachments.totalBytes());
        view.setBlockers(findBlockers(cycleId));
        view.setCanArchive(view.getBlockers().isEmpty());
        directoryResolver.requireUsableSpace(archiveRoot, attachments.totalBytes());
        return view;
    }

    @Override
    @Transactional
    public ArchiveResult archive(String cycleId) {
        PerfCycle cycle = requireEligible(cycleDao.lockById(cycleId));
        List<String> blockers = findBlockers(cycleId);
        if (!blockers.isEmpty()) {
            throw new IllegalStateException(String.join("；", blockers));
        }
        ArchivePackagePaths paths = directoryResolver.createPaths(cycleId);
        ArchiveAttachmentBundle attachments = attachmentService.load(cycleId);
        directoryResolver.requireUsableSpace(paths.root(), attachments.totalBytes());
        ArchiveStats stats = statsService.build(cycleId);
        String now = FarmTimeTool.getTimeDate14();
        String operator = currentOperator();
        String packId = FarmUUID.getUUID32();
        ArchiveManifest manifest = manifest(cycle, now, operator, packId);
        try {
            try (ArchivePackageWriter writer = new ArchivePackageWriter(paths.temporaryFile(), manifest)) {
                for (ArchiveQuery query : PerfArchiveCatalog.queries(cycleId)) {
                    store.export(query, writer);
                }
                writeStats(writer, stats);
                attachmentService.export(attachments, writer);
                writer.finish();
            }
            ArchiveVerificationResult verified = verifier.verify(paths.temporaryFile());
            if (!cycleId.equals(verified.manifest().getCycleId())
                    || !packId.equals(verified.manifest().getArchivePackId())) {
                throw new IllegalStateException("归档包复读后周期或包标识不一致");
            }
            directoryResolver.publish(paths.temporaryFile(), paths.finalFile());
            if (!Files.isRegularFile(paths.finalFile())) {
                throw new IllegalStateException("归档包正式落盘失败");
            }
            //文件生成期间若出现新的在途派发，宁可数据库回滚，也不能把外部副作用卷入归档。
            List<String> finalBlockers = findBlockers(cycleId);
            if (!finalBlockers.isEmpty()) {
                throw new IllegalStateException(String.join("；", finalBlockers));
            }

            long exportRows = exportRows(manifest);
            long cleanRows = cleanRows(cycleId, manifest);
            Map<String, Object> cycleSummary = new LinkedHashMap<>(stats.cycleSummary());
            cycleSummary.put("archivePackId", packId);
            cycleSummary.put("archiveTime", now);
            cycleSummary.put("archiveUserKey", operator);
            cycleSummary.put("exportRows", exportRows);
            cycleSummary.put("cleanRows", cleanRows);
            cycleSummary.put("attachmentCount", attachments.fileCount());
            cycleSummary.put("attachmentRegistrationCount", attachments.registrations().size());
            cycleSummary.put("attachmentBytes", attachments.totalBytes());
            cycleSummary.put("unfinishedInterviewCount", count(cycleId,
                    "SELECT ID FROM PERF_INTERVIEW WHERE CYCLEID=? AND FINISHTIME IS NULL"));

            for (Map.Entry<String, Map<String, Object>> person : stats.personSummaries().entrySet()) {
                store.updateSheetArchiveStat(cycleId, person.getKey(),
                        PerfSha256Utils.canonicalJson(person.getValue()));
            }
            store.clearVersionSnapshotReferences(cycleId);
            attachmentService.cancelRegistrations(attachments);
            store.deleteArchivedRows(cycleId, manifest);
            store.markArchived(cycleId, now, operator, PerfArchiveCatalog.FORMAT_VERSION,
                    packId, paths.finalFile().toAbsolutePath().normalize().toString(),
                    verified.packageHash(), PerfSha256Utils.canonicalJson(cycleSummary));

            Map<String, Object> auditAfter = new LinkedHashMap<>();
            auditAfter.put("archivePackId", packId);
            auditAfter.put("packageHash", verified.packageHash());
            auditAfter.put("exportRows", exportRows);
            auditAfter.put("cleanRows", cleanRows);
            auditAfter.put("attachmentCount", attachments.fileCount());
            auditAfter.put("archiveRev", PerfArchiveCatalog.FORMAT_VERSION);
            auditService.append("CYCLE", cycleId, "ARCHIVE", Map.of(), auditAfter,
                    "完整离盘校验通过后清理在线过程数据");
            return new ArchiveResult(cycleId, packId, now, verified.packageHash(), exportRows, cleanRows,
                    attachments.fileCount(), attachments.totalBytes());
        } catch (Exception e) {
            cleanupTemporary(paths.temporaryFile());
            //文件系统/驱动原始消息可能含服务器绝对路径，只写服务端日志，前端固定文案。
            log.error("周期归档失败 cycleId={} packId={} finalFile={}", cycleId, packId, paths.finalFile(), e);
            throw new IllegalStateException("归档失败，在线数据未变更，请检查归档目录、可用空间和文件完整性后重试；"
                    + "详细信息见服务端日志");
        }
    }

    private ArchiveManifest manifest(PerfCycle cycle, String now, String operator, String packId) {
        ArchiveManifest manifest = new ArchiveManifest();
        manifest.setFormatVersion(PerfArchiveCatalog.FORMAT_VERSION);
        manifest.setArchivePackId(packId);
        manifest.setCycleId(cycle.getId());
        manifest.setCycleName(cycle.getName());
        manifest.setCreatedAt(now);
        manifest.setCreatedBy(operator);
        return manifest;
    }

    private void writeStats(ArchivePackageWriter writer, ArchiveStats stats) throws IOException {
        try (ArchivePackageWriter.EntryWriter entry = writer.openJsonLines("context/statistics.jsonl")) {
            entry.columns(List.of("cycleSummary", "personSummaries")).columnTypes(
                    Map.of("cycleSummary", "TEXT", "personSummaries", "TEXT"),
                    Map.of("cycleSummary", java.sql.Types.LONGVARCHAR,
                            "personSummaries", java.sql.Types.LONGVARCHAR));
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("cycleSummary", stats.cycleSummary());
            row.put("personSummaries", stats.personSummaries());
            entry.writeRow(row);
        }
    }

    private PerfCycle requireEligible(PerfCycle cycle) {
        if (cycle == null) {
            throw new IllegalStateException("考核周期不存在");
        }
        if ("1".equals(cycle.getArchstate())) {
            throw new IllegalStateException("周期已归档，不能重复执行");
        }
        if (!"1".equals(cycle.getState()) || !"7".equals(cycle.getCstate())) {
            throw new IllegalStateException("只有已发布且未归档的周期才能归档");
        }
        return cycle;
    }

    private List<String> findBlockers(String cycleId) {
        List<String> blockers = new ArrayList<>();
        long dispatching = count(cycleId,
                "SELECT ID FROM PERF_RRUN WHERE CYCLEID=? AND RSTATE IN ('0','1')");
        if (dispatching > 0) {
            blockers.add("仍有 " + dispatching + " 条结果事件正在等待派发或派发中");
        }
        long recalc = count(cycleId,
                "SELECT ID FROM PERF_RECALC_RETRY WHERE CYCLEID=? AND RSTATUS IN ('1','2')");
        if (recalc > 0) {
            blockers.add("仍有 " + recalc + " 条重算或待人工记录未收口");
        }
        return blockers;
    }

    private long count(String cycleId, String selectSql) {
        return store.count(new ArchiveQuery("CUSTOM", "unused", selectSql, null,
                List.of(cycleId), false));
    }

    private long exportRows(ArchiveManifest manifest) {
        return manifest.getEntries().stream()
                .filter(entry -> entry.getName().startsWith("tables/") || entry.getName().startsWith("audit/"))
                .mapToLong(ArchiveEntry::getRowCount).sum();
    }

    private long cleanRows(String cycleId, ArchiveManifest manifest) {
        Map<String, Long> rows = new LinkedHashMap<>();
        for (ArchiveEntry entry : manifest.getEntries()) {
            if (entry.getRowCount() != null) {
                rows.put(entry.getName(), entry.getRowCount());
            }
        }
        return PerfArchiveCatalog.queries(cycleId).stream().filter(ArchiveQuery::cleanOnline)
                .mapToLong(query -> rows.getOrDefault(query.entryName(), 0L)).sum();
    }

    private String currentOperator() {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        return user == null || user.getLoginname() == null || user.getLoginname().isBlank()
                ? "SYSTEM" : user.getLoginname();
    }

    private void cleanupTemporary(java.nio.file.Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException cleanupError) {
            log.warn("清理归档临时文件失败：{}", path, cleanupError);
        }
    }
}
