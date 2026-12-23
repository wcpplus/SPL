package org.farm2.perf.treview.service.impl;

import jakarta.annotation.Resource;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.hr.service.HrEmpManagerServiceInter;
import org.farm2.perf.dao.PerfScopeMapper;
import org.farm2.perf.domain.OrgTreeCode;
import org.farm2.perf.domain.PersonProfile;
import org.farm2.perf.service.impl.PerfScopeResolver;
import org.farm2.perf.treview.constant.PerfTreviewConstants;
import org.farm2.perf.treview.dao.PerfTreviewDao;
import org.farm2.perf.treview.dao.PerfTreviewMemberDao;
import org.farm2.perf.treview.domain.CycleGradeRow;
import org.farm2.perf.treview.domain.PerfTreview;
import org.farm2.perf.treview.domain.PerfTreviewMember;
import org.farm2.perf.treview.dto.TreviewImportDto;
import org.farm2.perf.treview.dto.TreviewMemberSaveDto;
import org.farm2.perf.treview.service.PerfTreviewMemberServiceInter;
import org.farm2.perf.treview.utils.TreviewScopeUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 盘点成员/圈人服务实现。弱闸口径（详设 §4.1）：四维并集 + 账号启用闸，
 * 不做"在任主岗交集"（与离职保留 TR-18 冲突），落库即冻结。
 *
 * @author farm2-perf
 */
@Service
public class PerfTreviewMemberServiceImpl implements PerfTreviewMemberServiceInter {

    /** IN 查询单批上限，与 PerfScopeResolver.BATCH 一致 */
    private static final int BATCH = 500;

    @Resource
    private PerfTreviewMemberDao memberDao;
    @Resource
    private PerfTreviewDao treviewDao;
    @Resource
    private PerfTreviewAccessService accessService;
    @Resource
    private org.farm2.perf.treview.dao.PerfTreviewCellDao cellDao;
    @Resource
    private org.farm2.perf.treview.dao.PerfTreviewAuditDao auditDao;
    @Resource
    private org.farm2.perf.treview.dao.PerfTreviewTagDao tagDao;
    @Resource
    private PerfScopeMapper scopeMapper;
    @Resource
    private PerfScopeResolver scopeResolver;
    @Resource
    private HrEmpManagerServiceInter hrEmpManagerService;

    @Override
    public List<PersonProfile> resolveScope(String scopeJson) {
        TreviewScopeUtils.ScopeParts parts = TreviewScopeUtils.extract(scopeJson);
        Set<String> keys = new LinkedHashSet<>();

        // 岗位维：主兼岗在任者
        for (List<String> batch : partition(parts.postIds())) {
            keys.addAll(scopeMapper.findUsersByPositionIds(batch));
        }
        // 机构维：机构 ID → treecode → 子树在任主岗
        if (!parts.orgIds().isEmpty()) {
            List<String> treeCodes = new ArrayList<>();
            for (List<String> batch : partition(parts.orgIds())) {
                for (OrgTreeCode o : scopeMapper.findOrgTreeCodes(batch)) {
                    treeCodes.add(o.getTreecode());
                }
            }
            for (List<String> batch : partition(treeCodes)) {
                keys.addAll(scopeMapper.findMainUsersByOrgTreeCodes(batch));
            }
        }
        // 汇报线维：Java BFS 下链（directOnly 控制一层/全层级），自动线手工线均含
        for (TreviewScopeUtils.ManagerCond cond : parts.managers()) {
            keys.addAll(hrEmpManagerService.findSubChain(cond.getManagerKey(), cond.isDirectOnly()));
        }
        // 手动维：指定登录名原样并入（账号闸在统一弱闸处过）
        keys.addAll(parts.users());

        // 统一弱闸：仅过账号启用（STATE=1 且 TYPE≠9），不做主岗交集
        Set<String> enabled = scopeResolver.enabledOnly(keys);
        return enrichProfiles(enabled);
    }

    @Transactional
    @Override
    public int saveMembers(TreviewMemberSaveDto dto, String login) {
        PerfTreview treview = requireMemberEditable(dto.getTreviewId());
        if (dto.getMemberKeys() == null || dto.getMemberKeys().isEmpty()) {
            throw new RuntimeException("请先选择要加入名单的人员");
        }
        String joinSource = normalizeJoinSource(dto.getJoinSource());
        Map<String, PersonProfile> profileMap = profileMap(dto.getMemberKeys());
        Map<String, String> nameMap = scopeResolver.nameMap(dto.getMemberKeys());

        int affected = 0;
        for (String key : new LinkedHashSet<>(dto.getMemberKeys())) {
            PersonProfile profile = profileMap.get(key);
            String name = profile != null ? profile.getName() : nameMap.getOrDefault(key, key);
            String orgName = profile != null && profile.getOrgname() != null ? profile.getOrgname() : "";
            String postName = profile != null && profile.getPostname() != null ? profile.getPostname() : "";

            PerfTreviewMember existing = memberDao.findByBiz(treview.getId(), key);
            if (existing == null) {
                PerfTreviewMember member = new PerfTreviewMember();
                member.setTreviewid(treview.getId());
                member.setMemberkey(key);
                member.setNamesnap(name);
                member.setOrgnamesnap(orgName);
                member.setPostnamesnap(postName);
                member.setJoinsource(joinSource);
                FarmDbFields.initInsertBean(member, FarmUserContextLoader.getCurrentUser());
                memberDao.insert(member);
                affected++;
            } else if ("0".equals(existing.getState())) {
                // STATE=0 已移出：uk 内复活并刷新快照（重新加入不物理插新行）
                existing.setNamesnap(name);
                existing.setOrgnamesnap(orgName);
                existing.setPostnamesnap(postName);
                existing.setJoinsource(joinSource);
                memberDao.reactivate(existing, now(), login);
                affected++;
            }
            // STATE=1 已在名单：跳过，不覆盖手动维护
        }
        if (isRunning(treview) && affected > 0) {
            writeAudit(treview.getId(), PerfTreviewConstants.NONE, PerfTreviewConstants.Action.MEMBER_REVISE,
                    "名单修订：加入 " + affected + " 人", login);
        }
        return affected;
    }

    @Override
    public List<PerfTreviewMember> listMembers(String treviewId) {
        accessService.requireReadable(treviewId);
        return memberDao.listActiveByTreview(treviewId);
    }

    @Transactional
    @Override
    public int importParticipants(TreviewImportDto dto, String login) {
        PerfTreview treview = requireMemberEditable(dto.getTreviewId());
        Set<String> imported = collectCycleParticipants(treview, dto.getMode());
        if (imported.isEmpty()) {
            throw new RuntimeException("所选周期没有可导入的正式参与人");
        }
        // 只增不删：减去已在名单（STATE=1）的人
        Set<String> existing = new LinkedHashSet<>();
        for (PerfTreviewMember m : memberDao.listActiveByTreview(treview.getId())) {
            existing.add(m.getMemberkey());
        }
        List<String> fresh = new ArrayList<>();
        for (String key : imported) {
            if (!existing.contains(key)) {
                fresh.add(key);
            }
        }
        if (fresh.isEmpty()) {
            return 0;
        }
        TreviewMemberSaveDto save = new TreviewMemberSaveDto();
        save.setTreviewId(treview.getId());
        save.setMemberKeys(fresh);
        save.setJoinSource(PerfTreviewConstants.JOIN_IMPORT);
        return saveMembers(save, login);
    }

    @Transactional
    @Override
    public void removeMember(String treviewId, String memberKey, String login) {
        PerfTreview treview = requireMemberEditable(treviewId);
        PerfTreviewMember member = memberDao.findByBiz(treviewId, memberKey);
        if (member == null || !"1".equals(member.getState())) {
            throw new RuntimeException("该成员不在名单中");
        }
        memberDao.softRemove(member.getId(), now(), login);
        if (isRunning(treview)) {
            // TR-32：态1 移出名单，同事务清格位、撤销有效标签，留痕与历史标签行保留
            cellDao.deleteByMember(treviewId, memberKey);
            tagDao.softRemoveByMember(treviewId, memberKey, now(), login);
            writeAudit(treviewId, memberKey, PerfTreviewConstants.Action.REMOVE, "移出名单（同事务清格位与有效标签）", login);
        }
    }

    @Transactional
    @Override
    public int batchRemoveMembers(TreviewMemberSaveDto dto, String login) {
        PerfTreview treview = requireMemberEditable(dto.getTreviewId());
        if (dto.getMemberKeys() == null || dto.getMemberKeys().isEmpty()) {
            throw new RuntimeException("请先勾选要移除的成员");
        }
        int affected = memberDao.batchSoftRemove(dto.getTreviewId(),
                new ArrayList<>(new LinkedHashSet<>(dto.getMemberKeys())), now(), login);
        if (isRunning(treview) && affected > 0) {
            for (String key : dto.getMemberKeys()) {
                cellDao.deleteByMember(dto.getTreviewId(), key);
                tagDao.softRemoveByMember(dto.getTreviewId(), key, now(), login);
            }
            writeAudit(dto.getTreviewId(), PerfTreviewConstants.NONE, PerfTreviewConstants.Action.REMOVE,
                    "批量移出名单 " + affected + " 人（同事务清格位与有效标签）", login);
        }
        return affected;
    }

    /** 按项目绑定的周期取正式参与人，交集/并集（TR-17/31，publishedParticipant 谓词） */
    private Set<String> collectCycleParticipants(PerfTreview treview, String mode) {
        List<Set<String>> sets = new ArrayList<>();
        if (!PerfTreviewConstants.NONE.equals(treview.getCyclexid())) {
            sets.add(gradeKeys(treview.getCyclexid()));
        }
        if (!PerfTreviewConstants.NONE.equals(treview.getCycleyid())) {
            sets.add(gradeKeys(treview.getCycleyid()));
        }
        if (sets.isEmpty()) {
            throw new RuntimeException("纯手工白板项目没有绑定周期，不能从周期导入，请用四圈法圈人");
        }
        boolean intersect = "intersect".equalsIgnoreCase(mode);
        Set<String> result = new LinkedHashSet<>(sets.get(0));
        for (int i = 1; i < sets.size(); i++) {
            if (intersect) {
                result.retainAll(sets.get(i));
            } else {
                result.addAll(sets.get(i));
            }
        }
        return result;
    }

    private Set<String> gradeKeys(String cycleId) {
        Set<String> keys = new LinkedHashSet<>();
        for (CycleGradeRow row : treviewDao.listCycleGradeRows(cycleId)) {
            keys.add(row.getObjkey());
        }
        return keys;
    }

    /** 名单可编辑态：草稿(0)/盘点中(1)均可；已定稿(2)/作废(9)拒绝。态1 的增删走名单修订并留痕 */
    private PerfTreview requireMemberEditable(String treviewId) {
        PerfTreview treview = accessService.requireReadable(treviewId);
        String ts = treview.getTstate();
        if (!PerfTreviewConstants.TSTATE_DRAFT.equals(ts) && !PerfTreviewConstants.TSTATE_RUNNING.equals(ts)) {
            throw new RuntimeException("已定稿或作废的项目不可修订名单");
        }
        return treview;
    }

    private boolean isRunning(PerfTreview treview) {
        return PerfTreviewConstants.TSTATE_RUNNING.equals(treview.getTstate());
    }

    /** 名单修订留痕（态1 增删人；TR-32/33） */
    private void writeAudit(String treviewId, String memberKey, String action, String reason, String login) {
        org.farm2.base.domain.FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        org.farm2.perf.treview.domain.PerfTreviewAudit audit = new org.farm2.perf.treview.domain.PerfTreviewAudit();
        audit.setTreviewid(treviewId);
        audit.setMemberkey(memberKey);
        audit.setOperkey(login);
        audit.setOpername(user != null ? user.getName() : login);
        audit.setAction(action);
        audit.setReason(reason);
        FarmDbFields.initInsertBean(audit, user);
        auditDao.insert(audit);
    }

    private String normalizeJoinSource(String raw) {
        return switch (raw == null ? "" : raw) {
            case PerfTreviewConstants.JOIN_ORG, PerfTreviewConstants.JOIN_POST,
                 PerfTreviewConstants.JOIN_MANAGER, PerfTreviewConstants.JOIN_MANUAL,
                 PerfTreviewConstants.JOIN_IMPORT -> raw;
            default -> PerfTreviewConstants.JOIN_MANUAL;
        };
    }

    /** 一批登录名 → 画像（无主岗者不返回，调用方兜底） */
    private Map<String, PersonProfile> profileMap(List<String> keys) {
        Map<String, PersonProfile> map = new LinkedHashMap<>();
        for (List<String> batch : partition(new ArrayList<>(new LinkedHashSet<>(keys)))) {
            for (PersonProfile p : scopeMapper.findPersonProfiles(batch)) {
                map.putIfAbsent(p.getUserkey(), p);
            }
        }
        return map;
    }

    /** 富化为画像行：有主岗用画像，无主岗用姓名投影兜底，再无则姓名落登录名 */
    private List<PersonProfile> enrichProfiles(Set<String> keys) {
        Map<String, PersonProfile> profileMap = profileMap(new ArrayList<>(keys));
        Map<String, String> nameMap = scopeResolver.nameMap(keys);
        List<PersonProfile> out = new ArrayList<>();
        for (String key : keys) {
            PersonProfile p = profileMap.get(key);
            if (p != null) {
                out.add(p);
                continue;
            }
            PersonProfile fallback = new PersonProfile();
            fallback.setUserkey(key);
            fallback.setName(nameMap.getOrDefault(key, key));
            out.add(fallback);
        }
        return out;
    }

    private List<List<String>> partition(List<String> all) {
        List<List<String>> batches = new ArrayList<>();
        for (int from = 0; from < all.size(); from += BATCH) {
            batches.add(all.subList(from, Math.min(from + BATCH, all.size())));
        }
        return batches;
    }

    private String now() {
        return org.farm2.tools.time.FarmTimeTool.getTimeDate14();
    }
}
