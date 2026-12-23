package org.farm2.perf.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.files.dao.ResourceFileRegisteDao;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.domain.ResourceFileRegiste;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.files.utils.Farm2RegisteTypeEnum;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSharedScore;
import org.farm2.perf.dto.etask.AttachmentView;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.WhereInRule;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 评分附件服务（F3-3，D-53~D-56）：绩效专属上传通道 + 评分票附件归属平衡。
 *
 * <p><b>上传</b>：POST /api/perfetask/attachment/upload 的服务实现，点码 perfEtask.upload（094）。
 * 全局白名单/大小走 files 模块 validateFileByUpload；指标级 exnames 白名单非空时二次校验
 * （纵深防御，上传口与保存口 TicketValueValidator 双闸）。上传只产生 STATE=0 临时文件，
 * 真正注册（submit）发生在评分票保存事务内。
 *
 * <p><b>平衡</b>：附件以文件 ID 数组存 VALUESJSON 中附件型（valuetype=7）值槽，
 * 注册锚 = 业务行 ID（appid=行 ID，同 HR_CONTRACT 行级附件范式）。
 * 环评票（PERF_SCORE）草稿写入是"物理删旧行→插新 UUID 行"模型，平衡口径=删前全量 cancel、
 * 写后全量 submit；共评行（PERF_SHARED_SCORE，F7-S3 刀4）行 ID 终身稳定，改走按槽差额平衡
 * （旧−新 cancel、新−旧 submit、交集零操作），删动态行整销 cancelByApp。
 * files 侧引用计数保证同一文件被多行持有时不误伤（A 行注销、B 行仍持有则文件保持持久）。
 * 业务代码只注销归属，永不直接物理删文件（定时任务清 STATE=0 临时文件）。
 *
 * @author farm2-perf
 */
@Slf4j
@Service
public class PerfAttachmentService {

    private final ResourceFileServiceInter resourceFileService;
    private final ResourceFileRegisteDao resourceFileRegisteDao;

    public PerfAttachmentService(ResourceFileServiceInter resourceFileService,
                                 ResourceFileRegisteDao resourceFileRegisteDao) {
        this.resourceFileService = resourceFileService;
        this.resourceFileRegisteDao = resourceFileRegisteDao;
    }

    /*--------------------------------- 上传（D-53 方案 A） ---------------------------------*/

    /**
     * 绩效专属上传：全局校验 → 指标白名单二次校验 → 落临时文件。
     *
     * @param file        上传文件（multipart 字段名 file）
     * @param exNamesCsv  当前附件指标的扩展名白名单（逗号分隔，可空；空=只走全局白名单）
     * @return 附件视图（id 随评分票 VALUESJSON 保存）
     */
    public AttachmentView upload(MultipartFile file, String exNamesCsv) {
        if (file == null || file.isEmpty()) {
            throw new RuntimeException("请上传文件");
        }
        //全局白名单/大小校验（throwExceptionAble=true：不合法直接抛结构化异常）
        resourceFileService.validateFileByUpload(file, true);
        Set<String> indicatorWhitelist = normalizeExnames(exNamesCsv);
        if (!indicatorWhitelist.isEmpty()) {
            String exname = stripDot(resourceFileService.getExname(file.getOriginalFilename()));
            if (!indicatorWhitelist.contains(exname)) {
                throw new RuntimeException("文件类型 ." + exname + " 不在本指标允许范围："
                        + String.join("、", indicatorWhitelist));
            }
        }
        ResourceFile saved = resourceFileService.saveFile(file.getOriginalFilename(), file);
        AttachmentView view = new AttachmentView();
        view.setId(saved.getId());
        view.setTitle(saved.getTitle());
        view.setFilename(saved.getFilename());
        view.setExname(saved.getExname());
        view.setFilesize(saved.getFilesize());
        return view;
    }

    /*--------------------------------- 附件值槽识别 ---------------------------------*/

    /**
     * 从周期快照收集全部附件型值槽 valuekey（valuetype=7）。
     * 平衡时只处理这些键，其余值槽即使形态像数组也不触达 files。
     */
    public Set<String> collectFileValueKeys(Scheme scheme) {
        Set<String> keys = new LinkedHashSet<>();
        if (scheme == null || scheme.getGitems() == null) {
            return keys;
        }
        for (Scheme.Gitem gitem : scheme.getGitems()) {
            if (gitem.getValues() == null) {
                continue;
            }
            for (Scheme.ValueDef def : gitem.getValues()) {
                if ("7".equals(def.getValuetype()) && def.getValuekey() != null) {
                    keys.add(def.getValuekey());
                }
            }
        }
        return keys;
    }

    /*--------------------------------- 保存口校验（D-55 fail-closed） ---------------------------------*/

    /**
     * 附件值校验：形态必须是文件 ID 数组（空数组合法=未填，必填由 validateRequired 负责）；
     * 每个 ID 真实存在且未逻辑删（STATE=0 临时态合法——本保存事务随后即注册归属）；
     * 指标白名单非空时后缀必须命中（与上传口同尺子的纵深防御，直调 API 绕过前端同样拦住）。
     *
     * @param val         票值 Map 中附件值槽的原始值（fastjson 解析后应为 JSONArray）
     * @param exnamesCsv  该值定义的扩展名白名单（逗号分隔，空=只验存在性）
     */
    public void validateFileValue(Object val, String exnamesCsv) {
        if (!(val instanceof Collection<?> coll)) {
            throw new RuntimeException("附件型指标的值必须是文件 ID 数组");
        }
        Set<String> whitelist = normalizeExnames(exnamesCsv);
        for (Object o : coll) {
            if (o == null || o.toString().isBlank()) {
                throw new RuntimeException("附件 ID 清单含空元素");
            }
            String fileId = o.toString();
            //强制读库不走缓存：定时清理 delResourceFile 物理删行时不驱逐 RESOURCE_FILE 缓存，
            //走缓存可能拿到已清理临时文件的"幽灵"对象而误放行（与 resolveRowMetas 同口径 isByCache=false）
            ResourceFile file = resourceFileService.getResourceFileById(fileId, false);
            if (file == null || "9".equals(file.getState())) {
                throw new RuntimeException("附件不存在或已删除：" + fileId);
            }
            if (!whitelist.isEmpty()) {
                String exname = stripDot(file.getExname());
                if (!whitelist.contains(exname)) {
                    throw new RuntimeException("附件 ." + exname + " 不在本指标允许范围："
                            + String.join("、", whitelist));
                }
            }
        }
    }

    /*--------------------------------- 取票回显（D-56 批量反解） ---------------------------------*/

    /**
     * 按评分行批量反解附件元数据：注册行一次 IN 查 + 文件强制读库（isByCache=false，零 N+1，
     * 不依赖 RESOURCE_FILE 缓存，规避定时清理物理删不驱逐缓存的幽灵窗口）。
     * 只回 STATE=1 持久文件（未注册的临时文件/已注销归属不出现在回显）。
     *
     * @return 评分行 ID → (valuekey → 元数据清单)，顺序跟随票值 JSON 数组的保存顺序；无附件行不出键
     */
    public Map<String, Map<String, List<AttachmentView>>> resolveRowMetas(
            List<PerfScore> rows, Set<String> fileValueKeys) {
        if (rows == null || rows.isEmpty()) {
            return new LinkedHashMap<>();
        }
        List<RowJson> rowJsons = new ArrayList<>();
        for (PerfScore r : rows) {
            rowJsons.add(new RowJson(r.getId(), r.getValuesjson()));
        }
        return resolveMetasCore(rowJsons, fileValueKeys, Farm2RegisteTypeEnum.PERF_SCORE);
    }

    /**
     * 共评行批量反解附件元数据（F7-S3 刀4）：与 {@link #resolveRowMetas} 同尺子，
     * 注册行 TYPE=PERF_SHARED_SCORE、APPID=共评行 ID；零 N+1，只回 STATE=1 持久文件。
     *
     * @return 共评行 ID → (valuekey → 元数据清单)，顺序跟随共评行 JSON 数组保存顺序；无附件行不出键
     */
    public Map<String, Map<String, List<AttachmentView>>> resolveSharedRowMetas(
            List<PerfSharedScore> rows, Set<String> fileValueKeys) {
        if (rows == null || rows.isEmpty()) {
            return new LinkedHashMap<>();
        }
        List<RowJson> rowJsons = new ArrayList<>();
        for (PerfSharedScore r : rows) {
            rowJsons.add(new RowJson(r.getId(), r.getValuesjson()));
        }
        return resolveMetasCore(rowJsons, fileValueKeys, Farm2RegisteTypeEnum.PERF_SHARED_SCORE);
    }

    /** 回显通用核：注册行一次 IN 查 + 文件强制读库（isByCache=false），按行 JSON 数组顺序装配 */
    private Map<String, Map<String, List<AttachmentView>>> resolveMetasCore(
            List<RowJson> rows, Set<String> fileValueKeys, Farm2RegisteTypeEnum registeType) {
        Map<String, Map<String, List<AttachmentView>>> out = new LinkedHashMap<>();
        if (fileValueKeys == null || fileValueKeys.isEmpty()) {
            return out;
        }
        Set<String> rowIds = new LinkedHashSet<>();
        for (RowJson r : rows) {
            //blank 行 ID 不进 IN 查（与下方输出循环同尺子，防 null 键串数据）
            if (StringUtils.isNotBlank(r.id())) {
                rowIds.add(r.id());
            }
        }
        if (rowIds.isEmpty()) {
            return out;
        }
        //注册行一次 IN 查（TYPE=业务行归属类型，APPID=业务行 ID），建立 行→持久文件 ID 集
        List<ResourceFileRegiste> registes = resourceFileRegisteDao.queryData(DataQuery.getInstance()
                        .addRule(new DBRule("TYPE", registeType.name(), "="))
                        .addRule(new WhereInRule("APPID", rowIds))
                        .setCount(false).setPageSizeAll())
                .getData(ResourceFileRegiste.class);
        Map<String, Set<String>> fileIdsByRow = new LinkedHashMap<>();
        Map<String, ResourceFile> fileCache = new LinkedHashMap<>();
        for (ResourceFileRegiste reg : registes) {
            //N2：同一文件被多行持有时只强制读库一次（回显票行集可能远大于单张票）；
            //fileCache 只缓存 STATE=1 有效文件，无效文件不入缓存故仍会按需重读（异常边角可接受）
            ResourceFile rf = fileCache.containsKey(reg.getFileid())
                    ? fileCache.get(reg.getFileid())
                    : resourceFileService.getResourceFileById(reg.getFileid(), false);
            if (rf == null || !"1".equals(rf.getState())) {
                continue;
            }
            fileCache.put(reg.getFileid(), rf);
            fileIdsByRow.computeIfAbsent(reg.getAppid(), k -> new LinkedHashSet<>()).add(reg.getFileid());
        }
        //按行 VALUESJSON 的值槽与数组顺序组装，保证前端展示顺序=保存顺序
        for (RowJson row : rows) {
            //显式入口防御：未入库的新建行无主键，不产出 null 键（注册数据本也不会含它，双保险）
            if (StringUtils.isBlank(row.id())) {
                continue;
            }
            Map<String, Object> values = PerfScoreValues.parse(row.valuesjson());
            Map<String, List<AttachmentView>> byKey = new LinkedHashMap<>();
            Set<String> registered = fileIdsByRow.getOrDefault(row.id(), Set.of());
            for (String vk : fileValueKeys) {
                Object val = values.get(vk);
                if (!(val instanceof Collection<?> coll)) {
                    continue;
                }
                List<AttachmentView> metas = new ArrayList<>();
                for (Object o : coll) {
                    if (o == null || o.toString().isBlank()) {
                        continue;
                    }
                    String fid = o.toString();
                    ResourceFile rf = fileCache.get(fid);
                    //未注册/已注销归属的 ID 不出现在回显（与注册表单 source of truth 对齐）
                    if (registered.contains(fid) && rf != null) {
                        metas.add(toView(rf));
                    }
                }
                if (!metas.isEmpty()) {
                    byKey.put(vk, metas);
                }
            }
            if (!byKey.isEmpty()) {
                out.put(row.id(), byKey);
            }
        }
        return out;
    }

    /** 回显/平衡通用的业务行 JSON 载体（环评 perf_score 与共评 perf_shared_score 同构） */
    private record RowJson(String id, String valuesjson) {
    }

    private AttachmentView toView(ResourceFile rf) {
        AttachmentView v = new AttachmentView();
        v.setId(rf.getId());
        v.setTitle(rf.getTitle());
        v.setFilename(rf.getFilename());
        v.setExname(rf.getExname());
        v.setFilesize(rf.getFilesize());
        return v;
    }

    /*--------------------------------- 归属平衡 ---------------------------------*/

    /**
     * 票行删除/覆盖前注销附件归属（逐文件走 files 引用计数，幂等安全）。
     * 无附件值槽或空行集时零调用，避免无意义交互。
     */
    public void cancelByRows(Collection<PerfScore> rows, Set<String> fileValueKeys) {
        balance(rows, fileValueKeys, false);
    }

    /**
     * 票行写入后注册附件归属（files 侧 submit 幂等：同 appid+fileid 先删旧注册行再插）。
     */
    public void submitByRows(Collection<PerfScore> rows, Set<String> fileValueKeys) {
        balance(rows, fileValueKeys, true);
    }

    private void balance(Collection<PerfScore> rows, Set<String> fileValueKeys, boolean submit) {
        if (rows == null || rows.isEmpty() || fileValueKeys == null || fileValueKeys.isEmpty()) {
            return;
        }
        for (PerfScore row : rows) {
            balanceOne(Farm2RegisteTypeEnum.PERF_SCORE, row.getId(),
                    extractFileIds(row, fileValueKeys), submit);
        }
    }

    /*----------------------- 共评行（perf_shared_score，F7-S3 刀4） -----------------------*/

    /**
     * 共评行写入后注册附件归属（锚=共评行真实 ID，行 ID 终身稳定）。
     * 入参去重后逐条 submit，files 侧本身幂等（同 appid+fileid 先删旧注册行再插）。
     */
    public void submitSharedRow(String rowId, Collection<String> fileIds) {
        balanceOne(Farm2RegisteTypeEnum.PERF_SHARED_SCORE, rowId, fileIds, true);
    }

    /**
     * 共评行覆盖/清槽前注销附件归属（逐文件走 files 引用计数，幂等安全）。
     */
    public void cancelSharedRow(String rowId, Collection<String> fileIds) {
        balanceOne(Farm2RegisteTypeEnum.PERF_SHARED_SCORE, rowId, fileIds, false);
    }

    /**
     * 共评行动态行整行删除前的整销：注销该行（appid）名下全部附件归属，
     * 不依赖 VALUESJSON 现存内容（与 N21 级联删除同语义，删周期/移表旁路也复用此口）。
     */
    public void cancelSharedRowAll(String rowId) {
        if (rowId == null || rowId.isBlank()) {
            return;
        }
        resourceFileService.cancelByApp(Farm2RegisteTypeEnum.PERF_SHARED_SCORE, rowId);
    }

    /** P5 稳定行 ID 的附件差额平衡：旧−新注销，新−旧注册，交集不动。 */
    public void rebalanceScoreRow(PerfScore before, PerfScore after, Set<String> fileValueKeys) {
        Set<String> oldIds = fileIds(before == null ? null : before.getValuesjson(), fileValueKeys);
        Set<String> newIds = fileIds(after == null ? null : after.getValuesjson(), fileValueKeys);
        Set<String> removed = new LinkedHashSet<>(oldIds);
        removed.removeAll(newIds);
        Set<String> added = new LinkedHashSet<>(newIds);
        added.removeAll(oldIds);
        if (before != null) {
            balanceOne(Farm2RegisteTypeEnum.PERF_SCORE, before.getId(), removed, false);
        }
        if (after != null) {
            balanceOne(Farm2RegisteTypeEnum.PERF_SCORE, after.getId(), added, true);
        }
    }

    /** P5 共填稳定行 ID 的附件差额平衡。 */
    public void rebalanceSharedRow(PerfSharedScore before, PerfSharedScore after, Set<String> fileValueKeys) {
        Set<String> oldIds = fileIds(before == null ? null : before.getValuesjson(), fileValueKeys);
        Set<String> newIds = fileIds(after == null ? null : after.getValuesjson(), fileValueKeys);
        Set<String> removed = new LinkedHashSet<>(oldIds);
        removed.removeAll(newIds);
        Set<String> added = new LinkedHashSet<>(newIds);
        added.removeAll(oldIds);
        if (before != null) {
            balanceOne(Farm2RegisteTypeEnum.PERF_SHARED_SCORE, before.getId(), removed, false);
        }
        if (after != null) {
            balanceOne(Farm2RegisteTypeEnum.PERF_SHARED_SCORE, after.getId(), added, true);
        }
    }

    private Set<String> fileIds(String valuesJson, Set<String> fileValueKeys) {
        Set<String> ids = new LinkedHashSet<>();
        if (valuesJson == null || fileValueKeys == null) {
            return ids;
        }
        Map<String, Object> values = PerfScoreValues.parse(valuesJson);
        for (String key : fileValueKeys) {
            Object value = values.get(key);
            if (value instanceof Collection<?> collection) {
                for (Object item : collection) {
                    if (item != null && !item.toString().isBlank()) {
                        ids.add(item.toString());
                    }
                }
            }
        }
        return ids;
    }

    /** 归属平衡通用核：空锚/空清单零调用；fileIds 去重去空白，submit/cancel 逐条走引用计数 */
    private void balanceOne(Farm2RegisteTypeEnum registeType, String appId,
                            Collection<String> fileIds, boolean submit) {
        if (appId == null || appId.isBlank() || fileIds == null || fileIds.isEmpty()) {
            return;
        }
        for (String fileId : new LinkedHashSet<>(fileIds)) {
            if (fileId == null || fileId.isBlank()) {
                continue;
            }
            if (submit) {
                resourceFileService.submit(fileId, registeType, appId);
            } else {
                resourceFileService.cancel(fileId, registeType, appId);
            }
        }
    }

    /**
     * 解析一行票中附件值槽的文件 ID 清单。
     * 契约形态=JSON 数组（D-54）；坏 JSON 由 PerfScoreValues 兜底空 Map，
     * 非数组形态（历史脏数据/畸形入参）记 warn 跳过，不让平衡事务炸在单条脏数据上——
     * 保存口 TicketValueValidator 的 fail-closed 校验保证合法链路上不会出现该形态。
     */
    private List<String> extractFileIds(PerfScore row, Set<String> fileValueKeys) {
        Map<String, Object> values = PerfScoreValues.parse(row.getValuesjson());
        List<String> ids = new java.util.ArrayList<>();
        for (String vk : fileValueKeys) {
            Object val = values.get(vk);
            if (val instanceof Collection<?> coll) {
                for (Object o : coll) {
                    if (o != null && !o.toString().isBlank()) {
                        ids.add(o.toString());
                    }
                }
            } else if (val != null) {
                log.warn("评分票附件值槽不是数组形态，平衡跳过：scoreId={}, valuekey={}, 实际类型={}",
                        row.getId(), vk, val.getClass().getSimpleName());
            }
        }
        return ids;
    }

    /*--------------------------------- 辅助 ---------------------------------*/

    /** 扩展名白名单归一：逗号（中英文）切分、去点、小写、去空去重；空入参返空集 */
    private Set<String> normalizeExnames(String exNamesCsv) {
        Set<String> out = new LinkedHashSet<>();
        if (exNamesCsv == null || exNamesCsv.isBlank()) {
            return out;
        }
        for (String p : exNamesCsv.split("[,，]")) {
            String t = stripDot(p);
            if (!t.isEmpty()) {
                out.add(t);
            }
        }
        return out;
    }

    private String stripDot(String exname) {
        return exname == null ? "" : exname.trim().replace(".", "").toLowerCase();
    }
}
