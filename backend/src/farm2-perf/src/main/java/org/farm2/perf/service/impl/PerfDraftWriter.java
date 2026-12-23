package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.perf.dao.PerfDynitemMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.domain.PerfDynitem;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.dto.etask.DraftSaveDto;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 人工票草稿落库（F3-1 M3c-3，详设 §7.2/§20.8-3；代码审查 S1/S3/S4 加固）。
 *
 * <p>score 全量覆盖：任务在 TSTATE=1 时其票恒为草稿态，先物理删旧草稿再按业务键 upsert，
 * ON DUPLICATE KEY 兜底并发；移除行不残留、不撞 uk。F3-3 起附件随全量覆盖做归属平衡：
 * 删旧行前先按附件型值槽 cancel 旧文件归属，新行 upsert 后统一 submit（引用计数防误伤共享文件）。
 *
 * <p>服务端完整性三验（S3，不信任前端入参）：gitem 必须属于任务所在组、indkey 强制取快照值、
 * dynId 必须为 NONE 或本作用域可见动态行；未知键直接报错不静默跳过。
 *
 * <p>dynitem 全量 diff（D-29/D-36）：删/改 SQL 硬带 RATERKEY+ROWSTATE 属主条件，
 * 正式行（ROWSTATE=2）在草稿口只读，删除前查他单元已交引用硬拦。
 *
 * @author farm2-perf
 */
@Component
public class PerfDraftWriter {

    private static final String STATIC_DYN = "NONE";

    private final PerfScoreMapper scoreMapper;
    private final PerfDynitemMapper dynitemMapper;
    private final PerfAttachmentService attachmentService;

    public PerfDraftWriter(PerfScoreMapper scoreMapper, PerfDynitemMapper dynitemMapper,
                           PerfAttachmentService attachmentService) {
        this.scoreMapper = scoreMapper;
        this.dynitemMapper = dynitemMapper;
        this.attachmentService = attachmentService;
    }

    /**
     * 全量写草稿（调用方已完成属主/任务态/护栏/值校验/行锁）。
     * 编排：动态行注册表先落（新建行此时生成真实 ID），票值行再挂——同事务新建 ID 经
     * rowKey 映射并入解析，支持"含新行动态行一次提交"（F3-2b，免先存草稿再提交）。
     */
    @Transactional(rollbackFor = Exception.class)
    public void write(PerfEtask etask, Scheme scheme, DraftSaveDto dto, FarmUserContext user) {
        //入参 dynRows 的 indkey 必须命中本任务组内的动态指标，未知键报错不静默丢弃（二轮轻微6）
        validateDynRowIndkeys(etask, scheme, dto);
        //新建行 rowKey 必填且本请求内唯一，票值行凭它关联同事务新建的注册表行
        validateRowKeys(dto);
        //先加锁加载各动态作用域现有行（FOR UPDATE 串行化同作用域并发写）：
        //供 score 的 dynId 白名单校验与 dynitem diff 共用
        Map<String, List<PerfDynitem>> existingByIndkey = loadDynScopes(etask, scheme);
        //白名单收口到 indkey：防把指标 B 的动态行 ID 挂到指标 A 的票上（二轮中1）
        Map<String, Set<String>> allowedDynIdsByIndkey =
                collectVisibleDynIds(existingByIndkey, etask.getRaterkey());
        //先落注册表：返回 indkey → (rowKey → 新建行真实 ID)，供票值行解析
        Map<String, Map<String, String>> newIdsByIndkey =
                writeDynitems(etask, scheme, dto, user, existingByIndkey);
        writeScores(etask, scheme, dto, user, allowedDynIdsByIndkey, newIdsByIndkey);
    }

    /** 新建动态行（id 空）rowKey 必须非空且全请求唯一；已存行不强制 */
    private void validateRowKeys(DraftSaveDto dto) {
        if (dto.getDynRows() == null) {
            return;
        }
        Set<String> seen = new java.util.HashSet<>();
        for (DraftSaveDto.DynRowInput d : dto.getDynRows()) {
            if (d.getId() != null) {
                continue;
            }
            if (d.getRowKey() == null || d.getRowKey().isBlank()) {
                throw new RuntimeException("新增动态行缺少行标识 rowKey（指标：" + d.getIndkey() + "）");
            }
            if (!seen.add(d.getRowKey())) {
                throw new RuntimeException("动态行标识 rowKey 重复：" + d.getRowKey());
            }
        }
    }

    /*--------------------------------- perf_score ---------------------------------*/

    private void writeScores(PerfEtask etask, Scheme scheme, DraftSaveDto dto,
                             FarmUserContext user, Map<String, Set<String>> allowedDynIdsByIndkey,
                             Map<String, Map<String, String>> newIdsByIndkey) {
        //F3-3 附件平衡：先识别快照中全部附件型值槽（无附件指标时集合为空，平衡零调用）
        Set<String> fileValueKeys = attachmentService.collectFileValueKeys(scheme);
        //TSTATE=1 时本任务票恒草稿；清旧草稿保证全量覆盖（移除行物理删，不撞 uk）。
        //删行前先注销旧行附件归属（appid=旧行 ID，行将物理删，注册必须先撤）
        if (!fileValueKeys.isEmpty()) {
            List<PerfScore> oldDrafts = scoreMapper.listDraftByTask(
                    etask.getSheetid(), etask.getUnitid(), etask.getRaterkey());
            attachmentService.cancelByRows(oldDrafts, fileValueKeys);
        }
        scoreMapper.deleteDraftByTask(etask.getSheetid(), etask.getUnitid(), etask.getRaterkey());
        if (dto.getItems() == null) {
            return;
        }
        List<PerfScore> writtenRows = new ArrayList<>();
        for (DraftSaveDto.ItemInput item : dto.getItems()) {
            Scheme.Gitem gitem = scheme.gitemById == null ? null : scheme.gitemById.get(item.getGitemId());
            //S3①未知 gitem 报错，不静默 continue（否则"保存成功读不回"）
            if (gitem == null) {
                throw new RuntimeException("存在不属于当前方案的指标项：" + item.getGitemId());
            }
            //S3②组归属校验：防跨组 gitem 穿透宇宙落库污染算分
            if (!etask.getGroupid().equals(gitem.getGroupId())) {
                throw new RuntimeException("指标[" + gitem.getIndkey() + "]不属于本任务所在评价组，禁止写入");
            }
            if (item.getRows() == null) {
                continue;
            }
            for (DraftSaveDto.RowInput row : item.getRows()) {
                String dynId = resolveDynId(gitem, row, allowedDynIdsByIndkey, newIdsByIndkey);
                PerfScore score = new PerfScore();
                FarmDbFields.initInsertBean(score, user);
                score.setId(FarmUUID.getUUID32());
                score.setCycleid(etask.getCycleid());
                score.setSheetid(etask.getSheetid());
                score.setGroupid(gitem.getGroupId());
                score.setUnitid(etask.getUnitid());
                //indkey 强制取快照值，不信任入参（防错配导致读取侧静默 miss）
                score.setIndkey(gitem.getIndkey());
                score.setRaterkey(etask.getRaterkey());
                score.setDynid(dynId);
                score.setValuesjson(JSON.toJSONString(row.getValues() == null ? Map.of() : row.getValues()));
                //SUBMITTED/FROZEN 由 upsert SQL 写死 0；重跑同键走 ON DUPLICATE 覆盖
                scoreMapper.upsertDraftRow(score);
                writtenRows.add(score);
            }
        }
        //F3-3 附件平衡：新行落库后按新行 ID 注册附件归属（files 侧 submit 幂等）
        attachmentService.submitByRows(writtenRows, fileValueKeys);
    }

    /**
     * 票行动态行解析三分支：NONE=静态行直接放行；非空真实 ID 走 indkey 白名单；
     * 空白=同请求新建行，按 rowKey 从事务内新 ID 映射解析（按 indkey 分桶防跨指标挂票），找不到显式报错。
     */
    private String resolveDynId(Scheme.Gitem gitem, DraftSaveDto.RowInput row,
                               Map<String, Set<String>> allowedDynIdsByIndkey,
                               Map<String, Map<String, String>> newIdsByIndkey) {
        String dynId = row.getDynId();
        if (STATIC_DYN.equals(dynId)) {
            return STATIC_DYN;
        }
        if (dynId != null && !dynId.isBlank()) {
            Set<String> allowedDynIds = allowedDynIdsByIndkey.getOrDefault(gitem.getIndkey(), Set.of());
            if (!allowedDynIds.contains(dynId)) {
                throw new RuntimeException("动态行标识非法或不属于指标[" + gitem.getIndkey() + "]：" + dynId);
            }
            return dynId;
        }
        String resolved = newIdsByIndkey.getOrDefault(gitem.getIndkey(), Map.of()).get(row.getRowKey());
        if (resolved == null) {
            throw new RuntimeException("动态行未注册或行键不属于指标[" + gitem.getIndkey() + "]：" + row.getRowKey());
        }
        return resolved;
    }

    /*--------------------------------- perf_dynitem ---------------------------------*/

    /** @return indkey → (rowKey → 本事务新建动态行真实 ID)，供票值行解析 */
    private Map<String, Map<String, String>> writeDynitems(PerfEtask etask, Scheme scheme, DraftSaveDto dto,
                               FarmUserContext user, Map<String, List<PerfDynitem>> existingByIndkey) {
        Map<String, Map<String, String>> newIdsByIndkey = new LinkedHashMap<>();
        if (scheme.getGitems() == null) {
            return newIdsByIndkey;
        }
        for (Scheme.Gitem gitem : scheme.getGitems()) {
            if (!"1".equals(gitem.getDynamicadd()) || !etask.getGroupid().equals(gitem.getGroupId())) {
                continue;
            }
            Map<String, String> scopeNew = diffOneScope(etask, gitem, dto, user,
                    existingByIndkey.getOrDefault(gitem.getIndkey(), List.of()));
            if (!scopeNew.isEmpty()) {
                newIdsByIndkey.put(gitem.getIndkey(), scopeNew);
            }
        }
        return newIdsByIndkey;
    }

    /** @return 本作用域 rowKey → 新建动态行 ID */
    private Map<String, String> diffOneScope(PerfEtask etask, Scheme.Gitem gitem, DraftSaveDto dto,
                              FarmUserContext user, List<PerfDynitem> existing) {
        Map<String, String> newIdByRowKey = new LinkedHashMap<>();
        //入参中该 indkey 的行（含新增无 id）
        List<DraftSaveDto.DynRowInput> incoming = new ArrayList<>();
        Set<String> incomingIds = new HashSet<>();
        if (dto.getDynRows() != null) {
            for (DraftSaveDto.DynRowInput d : dto.getDynRows()) {
                if (gitem.getIndkey().equals(d.getIndkey())) {
                    incoming.add(d);
                    if (d.getId() != null) {
                        incomingIds.add(d.getId());
                    }
                }
            }
        }

        //删除：库里本人行不在入参集合（他人草稿/正式行不动；SQL 再带 RATERKEY 双保险）
        List<String> toDelete = new ArrayList<>();
        for (PerfDynitem d : existing) {
            if (etask.getRaterkey().equals(d.getRaterkey()) && !incomingIds.contains(d.getId())) {
                toDelete.add(d.getId());
            }
        }
        if (!toDelete.isEmpty()) {
            //删前他单元已交引用硬拦（D-29），收集全部冲突一次性点名
            List<String> referenced = new ArrayList<>();
            for (String dynId : toDelete) {
                if (scoreMapper.countDynIdRefFromOtherUnits(etask.getSheetid(), dynId, etask.getUnitid()) > 0) {
                    referenced.add(dynId);
                }
            }
            if (!referenced.isEmpty()) {
                throw new RuntimeException("以下动态行已被其他单元评分引用，不能删除：" + String.join("、", referenced));
            }
            dynitemMapper.deleteByIds(toDelete, etask.getRaterkey());
        }

        //新增/更新（仅本人属主行可写；正式行 ROWSTATE=2 在草稿口只读）
        Set<String> ownerExistingIds = new LinkedHashSet<>();
        for (PerfDynitem d : existing) {
            if (etask.getRaterkey().equals(d.getRaterkey())) {
                ownerExistingIds.add(d.getId());
            }
        }
        String now = FarmTimeTool.getTimeDate14();
        for (DraftSaveDto.DynRowInput in : incoming) {
            if (in.getId() == null) {
                PerfDynitem row = new PerfDynitem();
                FarmDbFields.initInsertBean(row, user);
                String newId = FarmUUID.getUUID32();
                row.setId(newId);
                row.setCycleid(etask.getCycleid());
                row.setSheetid(etask.getSheetid());
                row.setGroupid(gitem.getGroupId());
                row.setIndkey(gitem.getIndkey());
                row.setValuesjson(in.getValuesjson());
                row.setSortcode(in.getSortcode() == null ? 1 : in.getSortcode());
                row.setRowstate("1");//草稿
                row.setRaterkey(etask.getRaterkey());
                dynitemMapper.insertDraftRow(row);
                //rowKey→真实 ID 映射，供同请求票值行 resolveDynId 解析（一次提交含新行）
                if (in.getRowKey() != null && !in.getRowKey().isBlank()) {
                    newIdByRowKey.put(in.getRowKey(), newId);
                }
            } else if (ownerExistingIds.contains(in.getId())) {
                PerfDynitem existingRow = existing.stream()
                        .filter(d -> in.getId().equals(d.getId())).findFirst().orElseThrow();
                PerfDynitem row = new PerfDynitem();
                row.setId(in.getId());
                row.setValuesjson(in.getValuesjson());
                row.setSortcode(in.getSortcode() == null ? 1 : in.getSortcode());
                row.setEtime(now);
                row.setEuserkey(etask.getRaterkey());
                row.setRaterkey(etask.getRaterkey());//SQL 属主条件入参
                if ("2".equals(existingRow.getRowstate())) {
                    //组级共享行（作用域不含单元）：本人正式行在另一个同组待评任务的草稿口被改时，
                    //允许更新并降回草稿态（D-29 删除硬拦仍在；他单元读 score 快照不受影响）
                    int affected = dynitemMapper.updateFormalRowToDraft(row);
                    if (affected != 1) {
                        throw new RuntimeException("动态行更新失败，行可能已被他人修改：" + in.getId());
                    }
                } else {
                    dynitemMapper.updateRow(row);
                }
            } else {
                //入参 id 既非新增又不在本人现有行：显式报错，不静默丢弃
                throw new RuntimeException("动态行标识非法或不属当前评价人：" + in.getId());
            }
        }
        return newIdByRowKey;
    }

    /** 校验入参 dynRows 的每个 indkey 都命中本任务组内的动态指标，防静默丢行 */
    private void validateDynRowIndkeys(PerfEtask etask, Scheme scheme, DraftSaveDto dto) {
        if (dto.getDynRows() == null || dto.getDynRows().isEmpty() || scheme.getGitems() == null) {
            return;
        }
        Set<String> dynamicIndkeys = new HashSet<>();
        for (Scheme.Gitem g : scheme.getGitems()) {
            if ("1".equals(g.getDynamicadd()) && etask.getGroupid().equals(g.getGroupId())) {
                dynamicIndkeys.add(g.getIndkey());
            }
        }
        for (DraftSaveDto.DynRowInput row : dto.getDynRows()) {
            if (!dynamicIndkeys.contains(row.getIndkey())) {
                throw new RuntimeException("动态行指标不存在或非动态指标：" + row.getIndkey());
            }
        }
    }

    /*--------------------------------- 辅助 ---------------------------------*/

    private Map<String, List<PerfDynitem>> loadDynScopes(PerfEtask etask, Scheme scheme) {
        Map<String, List<PerfDynitem>> map = new java.util.LinkedHashMap<>();
        if (scheme.getGitems() == null) {
            return map;
        }
        for (Scheme.Gitem gitem : scheme.getGitems()) {
            if ("1".equals(gitem.getDynamicadd()) && etask.getGroupid().equals(gitem.getGroupId())) {
                //写路径锁读（FOR UPDATE），与 etask 行锁共同串行化同作用域并发
                map.put(gitem.getIndkey(), dynitemMapper.listByScopeForUpdate(
                        etask.getCycleid(), etask.getSheetid(), gitem.getGroupId(), gitem.getIndkey()));
            }
        }
        return map;
    }

    /**
     * 本任务可见动态行 ID 白名单，按 indkey 分桶（二轮中1）：正式行（ROWSTATE=2，人人可见）
     * +本人草稿行；他人草稿行不可见。票行只能挂同 indkey 桶内的 dynId。
     */
    private Map<String, Set<String>> collectVisibleDynIds(
            Map<String, List<PerfDynitem>> existingByIndkey, String raterKey) {
        Map<String, Set<String>> map = new LinkedHashMap<>();
        for (Map.Entry<String, List<PerfDynitem>> e : existingByIndkey.entrySet()) {
            Set<String> ids = new HashSet<>();
            for (PerfDynitem d : e.getValue()) {
                if ("2".equals(d.getRowstate()) || raterKey.equals(d.getRaterkey())) {
                    ids.add(d.getId());
                }
            }
            map.put(e.getKey(), ids);
        }
        return map;
    }
}
