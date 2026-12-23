package org.farm2.perf.archive;

import org.farm2.files.dao.ResourceFileRegisteDao;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.domain.ResourceFileRegiste;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.files.utils.Farm2RegisteTypeEnum;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.db.commons.WhereInRule;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 周期附件完整离盘与归属注销；业务代码不直接删除文件。 */
@Component
public class PerfArchiveAttachmentService {
    private static final List<String> REGISTRATION_COLUMNS = List.of("ID", "CTIME", "TYPE", "APPID", "FILEID", "NOTE");
    private static final List<String> RESOURCE_COLUMNS = List.of("ID", "CTIME", "CUSERKEY", "STATE", "NOTE",
            "EXNAME", "RELATIVEPATH", "FILENAME", "TITLE", "FILESIZE", "RESOURCEKEY", "APPID", "VFILEID");

    private final PerfArchiveJdbcStore store;
    private final ResourceFileRegisteDao registeDao;
    private final ResourceFileServiceInter fileService;

    public PerfArchiveAttachmentService(PerfArchiveJdbcStore store, ResourceFileRegisteDao registeDao,
                                        ResourceFileServiceInter fileService) {
        this.store = store;
        this.registeDao = registeDao;
        this.fileService = fileService;
    }

    public ArchiveAttachmentBundle load(String cycleId) {
        List<ResourceFileRegiste> registrations = new ArrayList<>();
        collect(registrations, Farm2RegisteTypeEnum.PERF_SCORE, store.listDirectIds("PERF_SCORE", cycleId));
        collect(registrations, Farm2RegisteTypeEnum.PERF_SHARED_SCORE,
                store.listDirectIds("PERF_SHARED_SCORE", cycleId));
        collect(registrations, Farm2RegisteTypeEnum.PERF_APPEAL, store.listDirectIds("PERF_APPEAL", cycleId));
        registrations.sort(Comparator.comparing(ResourceFileRegiste::getType)
                .thenComparing(ResourceFileRegiste::getAppid).thenComparing(ResourceFileRegiste::getFileid));

        Set<String> fileIds = new LinkedHashSet<>();
        for (ResourceFileRegiste registration : registrations) {
            fileIds.add(registration.getFileid());
        }
        List<ResourceFile> resources = new ArrayList<>();
        Map<String, File> files = new LinkedHashMap<>();
        long bytes = 0;
        for (String fileId : fileIds.stream().sorted().toList()) {
            ResourceFile resource = fileService.getResourceFileById(fileId, false);
            if (resource == null || "9".equals(resource.getState())) {
                throw new IllegalStateException("归档附件记录不存在或已删除：" + fileId);
            }
            File file = fileService.getFile(resource);
            if (file == null || !file.isFile() || !Files.isReadable(file.toPath())) {
                throw new IllegalStateException("归档附件本体缺失或不可读：" + fileId);
            }
            if (resource.getFilesize() != null && resource.getFilesize() != file.length()) {
                throw new IllegalStateException("归档附件大小与登记不一致：" + fileId);
            }
            resources.add(resource);
            files.put(fileId, file);
            bytes += file.length();
        }
        return new ArchiveAttachmentBundle(registrations, resources, files, bytes);
    }

    /** 元数据和文件本体全部写入同一个包；附件文件也进入 manifest 的完整性校验。 */
    public void export(ArchiveAttachmentBundle bundle, ArchivePackageWriter writer) throws IOException {
        try (ArchivePackageWriter.EntryWriter entry = writer.openJsonLines("attachments/registrations.jsonl")) {
            entry.columns(REGISTRATION_COLUMNS).columnTypes(
                    typeMap(REGISTRATION_COLUMNS, "VARCHAR"),
                    jdbcTypeMap(REGISTRATION_COLUMNS, java.sql.Types.VARCHAR));
            for (ResourceFileRegiste row : bundle.registrations()) {
                Map<String, Object> values = new LinkedHashMap<>();
                values.put("ID", row.getId());
                values.put("CTIME", row.getCtime());
                values.put("TYPE", row.getType());
                values.put("APPID", row.getAppid());
                values.put("FILEID", row.getFileid());
                values.put("NOTE", row.getNote());
                entry.writeRow(values);
            }
        }
        try (ArchivePackageWriter.EntryWriter entry = writer.openJsonLines("attachments/files.jsonl")) {
            Map<String, String> databaseTypes = typeMap(RESOURCE_COLUMNS, "VARCHAR");
            databaseTypes.put("FILESIZE", "BIGINT");
            Map<String, Integer> jdbcTypes = jdbcTypeMap(RESOURCE_COLUMNS, java.sql.Types.VARCHAR);
            jdbcTypes.put("FILESIZE", java.sql.Types.BIGINT);
            entry.columns(RESOURCE_COLUMNS).columnTypes(databaseTypes, jdbcTypes);
            for (ResourceFile row : bundle.resources()) {
                Map<String, Object> values = new LinkedHashMap<>();
                values.put("ID", row.getId());
                values.put("CTIME", row.getCtime());
                values.put("CUSERKEY", row.getCuserkey());
                values.put("STATE", row.getState());
                values.put("NOTE", row.getNote());
                values.put("EXNAME", row.getExname());
                values.put("RELATIVEPATH", row.getRelativepath());
                values.put("FILENAME", row.getFilename());
                values.put("TITLE", row.getTitle());
                values.put("FILESIZE", row.getFilesize());
                values.put("RESOURCEKEY", row.getResourcekey());
                values.put("APPID", row.getAppid());
                values.put("VFILEID", row.getVfileid());
                entry.writeRow(values);
            }
        }
        for (ResourceFile resource : bundle.resources()) {
            try (var input = Files.newInputStream(bundle.files().get(resource.getId()).toPath())) {
                writer.writeBytes("attachments/files/" + resource.getId(), input);
            }
        }
    }

    /** 仅在归档包独立校验通过、正式落盘后调用；逐归属注销并保留 files 引用计数语义。 */
    private Map<String, String> typeMap(List<String> columns, String databaseType) {
        Map<String, String> result = new LinkedHashMap<>();
        for (String column : columns) {
            result.put(column, databaseType);
        }
        return result;
    }

    private Map<String, Integer> jdbcTypeMap(List<String> columns, int jdbcType) {
        Map<String, Integer> result = new LinkedHashMap<>();
        for (String column : columns) {
            result.put(column, jdbcType);
        }
        return result;
    }

    public void cancelRegistrations(ArchiveAttachmentBundle bundle) {
        for (ResourceFileRegiste registration : bundle.registrations()) {
            fileService.cancel(registration.getFileid(), Farm2RegisteTypeEnum.valueOf(registration.getType()),
                    registration.getAppid());
        }
    }

    private void collect(List<ResourceFileRegiste> target, Farm2RegisteTypeEnum type, List<String> appIds) {
        if (appIds.isEmpty()) {
            return;
        }
        for (int from = 0; from < appIds.size(); from += 500) {
            List<String> batch = appIds.subList(from, Math.min(from + 500, appIds.size()));
            target.addAll(registeDao.find(DBRuleList.getInstance()
                    .add(new DBRule("TYPE", type.name(), "="))
                    .add(new WhereInRule("APPID", new LinkedHashSet<>(batch))).toList()));
        }
    }
}
