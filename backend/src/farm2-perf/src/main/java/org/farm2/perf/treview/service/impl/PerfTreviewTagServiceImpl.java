package org.farm2.perf.treview.service.impl;

import jakarta.annotation.Resource;
import org.farm2.auth.domain.DicEntity;
import org.farm2.auth.domain.DicType;
import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.auth.service.DicTypeServiceInter;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.treview.constant.PerfTreviewConstants;
import org.farm2.perf.treview.dao.PerfTreviewAuditDao;
import org.farm2.perf.treview.dao.PerfTreviewMemberDao;
import org.farm2.perf.treview.dao.PerfTreviewTagDao;
import org.farm2.perf.treview.domain.PerfTreview;
import org.farm2.perf.treview.domain.PerfTreviewAudit;
import org.farm2.perf.treview.domain.PerfTreviewMember;
import org.farm2.perf.treview.domain.PerfTreviewTag;
import org.farm2.perf.treview.dto.TreviewTagOptionView;
import org.farm2.perf.treview.dto.TreviewTagSaveDto;
import org.farm2.perf.treview.service.PerfTreviewTagServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 人才标签服务实现。标签名称一律取服务端字典/历史快照，不信任前端名称；
 * 新增或复活标签必须仍属于 PERF_TALENT_TAG 且为启用态；保留中的历史停用标签不强制重验，允许随后撤销。
 *
 * @author farm2-perf
 */
@Service
public class PerfTreviewTagServiceImpl implements PerfTreviewTagServiceInter {

    @Resource
    private PerfTreviewAccessService accessService;
    @Resource
    private PerfTreviewMemberDao memberDao;
    @Resource
    private PerfTreviewTagDao tagDao;
    @Resource
    private PerfTreviewAuditDao auditDao;
    @Resource
    private DicEntityServiceInter dicEntityService;
    @Resource
    private DicTypeServiceInter dicTypeService;

    @Override
    public List<TreviewTagOptionView> options() {
        DicEntity entity = requireActiveDict();
        List<DicType> items = dicTypeService.getDicTypes(DataQuery.getInstance()
                .addRule(new DBRule("ENTITYID", entity.getId(), "="))
                .addRule(new DBRule("STATE", "1", "="))
                .setCount(false).setPageSizeAll());
        List<TreviewTagOptionView> result = new ArrayList<>();
        for (DicType item : items) {
            TreviewTagOptionView view = new TreviewTagOptionView();
            view.setKeyid(item.getKeyid());
            view.setName(item.getName());
            view.setState(item.getState());
            view.setSortcode(item.getSortcode());
            result.add(view);
        }
        return result;
    }

    @Override
    public List<PerfTreviewTag> list(String treviewId) {
        requireProject(treviewId);
        return tagDao.listActiveByTreview(treviewId);
    }

    @Transactional
    @Override
    public List<PerfTreviewTag> save(TreviewTagSaveDto dto, String login) {
        if (dto.getTagKeys() == null) {
            throw new RuntimeException("标签集合不能为空，全部撤销请传空数组");
        }
        requireRunning(dto.getTreviewId());
        PerfTreviewMember member = memberDao.findByBiz(dto.getTreviewId(), dto.getMemberKey());
        if (member == null || !"1".equals(member.getState())) {
            throw new RuntimeException("该成员不在盘点名单中，不能贴标");
        }
        Set<String> desired = normalizeKeys(dto.getTagKeys());
        Map<String, PerfTreviewTag> existingByKey = new LinkedHashMap<>();
        for (PerfTreviewTag row : tagDao.listByMember(dto.getTreviewId(), dto.getMemberKey())) {
            existingByKey.put(row.getTagkey(), row);
        }
        Map<String, String> activeNames = new LinkedHashMap<>();
        for (PerfTreviewTag row : existingByKey.values()) {
            if ("1".equals(row.getState())) {
                activeNames.put(row.getTagkey(), row.getTagnamesnap());
            }
        }

        // 只校验“新增/复活”的标签；保留中的历史停用标签仍可按原快照保留，避免一次无关保存被卡死。
        for (String key : desired) {
            if (!activeNames.containsKey(key)) {
                activeNames.put(key, requireActiveTagName(key));
            }
        }
        String now = FarmTimeTool.getTimeDate14();
        // 先撤后增：before/after 每行只装一个标签 key，避免 varchar(128) 被集合串撑爆。
        for (Map.Entry<String, PerfTreviewTag> entry : existingByKey.entrySet()) {
            PerfTreviewTag row = entry.getValue();
            if ("1".equals(row.getState()) && !desired.contains(entry.getKey())) {
                tagDao.softRemove(row.getId(), now, login);
                writeAudit(dto.getTreviewId(), dto.getMemberKey(), row.getTagkey(), null,
                        "撤销标签「" + row.getTagnamesnap() + "」", login);
            }
        }
        for (String key : desired) {
            PerfTreviewTag existing = existingByKey.get(key);
            if (existing != null && "1".equals(existing.getState())) {
                continue;
            }
            String tagName = activeNames.get(key);
            if (existing == null) {
                PerfTreviewTag row = new PerfTreviewTag();
                row.setTreviewid(dto.getTreviewId());
                row.setMemberkey(dto.getMemberKey());
                row.setTagkey(key);
                row.setTagnamesnap(tagName);
                FarmDbFields.initInsertBean(row, FarmUserContextLoader.getCurrentUser());
                tagDao.insert(row);
            } else {
                tagDao.reactivate(existing.getId(), tagName, now, login);
            }
            writeAudit(dto.getTreviewId(), dto.getMemberKey(), null, key,
                    "贴上标签「" + tagName + "」", login);
        }
        List<PerfTreviewTag> result = new ArrayList<>(tagDao.listActiveByTreview(dto.getTreviewId())
                .stream().filter(row -> dto.getMemberKey().equals(row.getMemberkey())).toList());
        result.sort(Comparator.comparing(PerfTreviewTag::getCtime).thenComparing(PerfTreviewTag::getId));
        return result;
    }

    private Set<String> normalizeKeys(List<String> raw) {
        Set<String> keys = new LinkedHashSet<>();
        if (raw == null) {
            return keys;
        }
        for (String key : raw) {
            if (key == null || key.isBlank()) {
                throw new RuntimeException("标签编码不能为空");
            }
            String normalized = key.trim();
            if (normalized.length() > 32) {
                throw new RuntimeException("标签编码长度不能超过 32 位");
            }
            keys.add(normalized);
        }
        return keys;
    }

    private DicEntity requireActiveDict() {
        DicEntity entity = dicEntityService.getDicEntityByKeyId(PerfTreviewConstants.TALENT_TAG_DICT);
        if (entity == null || !"1".equals(entity.getState())) {
            throw new RuntimeException("人才标签字典不存在或已停用");
        }
        return entity;
    }

    /** 字典归属与启用态双校验，查询异常不降级放行。 */
    private String requireActiveTagName(String tagKey) {
        DicEntity entity = requireActiveDict();
        List<DicType> items = dicTypeService.getDicTypes(DataQuery.getInstance()
                .addRule(new DBRule("ENTITYID", entity.getId(), "="))
                .addRule(new DBRule("KEYID", tagKey, "="))
                .addRule(new DBRule("STATE", "1", "="))
                .setCount(false).setPageSizeAll());
        if (items.size() != 1) {
            throw new RuntimeException("标签不存在、已停用或不属于人才标签字典：" + tagKey);
        }
        return items.get(0).getName();
    }

    private PerfTreview requireProject(String treviewId) {
        return accessService.requireReadable(treviewId);
    }

    private void requireRunning(String treviewId) {
        if (!PerfTreviewConstants.TSTATE_RUNNING.equals(requireProject(treviewId).getTstate())) {
            throw new RuntimeException("只有盘点中的项目可以编辑人才标签");
        }
    }

    private void writeAudit(String treviewId, String memberKey, String before, String after,
                            String reason, String login) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        PerfTreviewAudit audit = new PerfTreviewAudit();
        audit.setTreviewid(treviewId);
        audit.setMemberkey(memberKey);
        audit.setOperkey(login);
        audit.setOpername(user != null ? user.getName() : login);
        audit.setAction(PerfTreviewConstants.Action.TAG);
        audit.setBeforeval(before);
        audit.setAfterval(after);
        audit.setReason(reason);
        FarmDbFields.initInsertBean(audit, user);
        auditDao.insert(audit);
    }
}
