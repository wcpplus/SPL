package org.farm2.luser.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.luser.dao.LocalOrgDao;
import org.farm2.luser.dao.LocalUserDao;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.dto.api.ApiOrgDto;
import org.farm2.luser.dto.api.ApiOrgsDto;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.FarmSortUtils;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.db.commons.WhereInRule;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 组织机构
 *
 * @author cbtg自动生成  2025-1-2 22:01:57
 */
@Service
@Slf4j
public class LocalOrgServiceImpl implements LocalOrgServiceInter {


    @Autowired
    private LocalOrgDao localOrgDao;
    @Autowired
    private LocalUserDao localUserDao;

    @Transactional
    @Override
    public LocalOrg insertLocalOrgEntity(LocalOrg localOrg) {
        // initInsertBean 会把空 sortcode 兜底为1，需提前记录用户是否真正指定了排序位
        Integer userSortcode = localOrg.getSortcode();
        FarmDbFields.initInsertBean(localOrg, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(localOrg.getType(), "1", localOrg::setType);
        // 根节点兜底：parentid 为空一律视为根（'NONE'），否则 initTreeCode 拼父节点 treecode 时 NPE
        if (StringUtils.isBlank(localOrg.getParentid())) {
            localOrg.setParentid("NONE");
        }
        localOrgDao.insert(localOrg);
        if (StringUtils.isBlank(localOrg.getCode())) {
            localOrg.setCode(localOrg.getId());
            localOrgDao.update(localOrg);//更新机构code
        }
        initTreeCode(localOrg.getId());
        // 插入后按用户指定的sortcode位置重排，避免sort重复；未指定时自动追加末尾
        if (userSortcode != null && userSortcode >= 1) {
            doSort(localOrg.getId(), localOrg.getParentid(), userSortcode);
        } else {
            // 未指定排序位：追加到同级末尾（doSort 越界自动收敛到末尾，同时把存量乱序/重号一并重排修复）
            doSort(localOrg.getId(), localOrg.getParentid(), localOrgDao.findByParentId(localOrg.getParentid()).size());
        }
        //变更留痕：新增机构（经事件总线，EventLogHandle 统一入事件日志）
        Farm2Events.builder(F2EObjectT.ORG, localOrg.getId(), F2EActionT.ADD)
                .content(localOrg.getName()).emit();
        return localOrg;
    }

    @Transactional
    @Override
    public LocalOrg editLocalOrgEntity(LocalOrg localOrg) {
        LocalOrg saveLocalOrg = getLocalOrgById(localOrg.getId());
        FarmExceptionUtils.throwNullEx(saveLocalOrg, I18n.msg("组织机构不存在:?", localOrg.getId()));
        // sortcode 是否变化（决定更新后是否需要重排）
        boolean needResort = !Objects.equals(saveLocalOrg.getSortcode(), localOrg.getSortcode());
        saveLocalOrg.setId(localOrg.getId());
        saveLocalOrg.setName(localOrg.getName());
        saveLocalOrg.setCtime(localOrg.getCtime());
        saveLocalOrg.setEtime(localOrg.getEtime());
        saveLocalOrg.setEuserkey(localOrg.getEuserkey());
        saveLocalOrg.setCuserkey(localOrg.getCuserkey());
        saveLocalOrg.setState(localOrg.getState());
        saveLocalOrg.setNote(localOrg.getNote());
        saveLocalOrg.setSortcode(localOrg.getSortcode());
        saveLocalOrg.setParentid(localOrg.getParentid());
        saveLocalOrg.setTreecode(localOrg.getTreecode());
        saveLocalOrg.setCode(localOrg.getCode());
        saveLocalOrg.setSource(localOrg.getSource());//v0.4.1 同步来源字段（LOCAL / WECOM / ...）
        FarmDbFields.initUpdateBean(saveLocalOrg, FarmUserContextLoader.getCurrentUser());
        localOrgDao.update(saveLocalOrg);
        // sortcode 变化时按指定位置重排同级兄弟节点，避免排序重复
        if (needResort && localOrg.getSortcode() != null) {
            doSort(localOrg.getId(), saveLocalOrg.getParentid(), localOrg.getSortcode());
        }
        //变更留痕：修改机构
        Farm2Events.builder(F2EObjectT.ORG, saveLocalOrg.getId(), F2EActionT.UPDATE)
                .content(saveLocalOrg.getName()).emit();
        return saveLocalOrg;
    }

    /**
     * [tree：树形结构使用]
     * 将指定节点插入到同级目标排序位（sort 从1开始），其余兄弟节点依次让位，同级从1开始重新编号，保证排序号不重号
     */
    private void doSort(String id, String parentId, Integer sort) {
        if (StringUtils.isBlank(id) || StringUtils.isBlank(parentId) || sort == null) {
            throw new RuntimeException("参数不能为空");
        }
        List<LocalOrg> siblings = localOrgDao.findByParentId(parentId);
        FarmSortUtils.doSort(siblings, id, sort, LocalOrg::getId, LocalOrg::getSortcode,
                LocalOrg::setSortcode, localOrgDao::update);
    }

    @Transactional
    @Override
    public LocalOrg getLocalOrgById(String id) {
        if (StringUtils.isBlank(id)) {
            return null;
        }
        return localOrgDao.findById(id);
    }

    /**
     * 按 code 查 LocalOrg（v0.4.1 企微对接：查同步时是否已存在）
     */
    @Override
    public LocalOrg getLocalOrgByCode(String code) {
        if (StringUtils.isBlank(code)) {
            return null;
        }
        DataQuery query = new DataQuery();
        query.addRule(new DBRule("code", code, "="));
        List<LocalOrg> orgs = localOrgDao.queryData(query.setCount(false)).getData(LocalOrg.class);
        return orgs.isEmpty() ? null : orgs.get(0);
    }

    @Override
    public List<LocalOrg> getLocalOrgs(DataQuery query) {
        return localOrgDao.queryData(query.setCount(false)).getData(LocalOrg.class);
    }

    @Transactional
    @Override
    public DataResult searchLocalOrg(DataQuery query) {
        DataResult result = localOrgDao.queryData(query);
        return result;
    }

    @Override
    public int getLocalOrgNum(DataQuery query) {
        return localOrgDao.countData(query);
    }

    @Override
    public Map<String, int[]> getOrgUserCounts(List<Map<String, Object>> orgRows) {
        Map<String, Integer> directCounts = localUserDao.countUsersGroupByOrg();
        // 机构 id→treecode（用于前缀匹配汇总累计人数）
        Map<String, String> orgTreecodes = new HashMap<>();
        for (LocalOrg org : localOrgDao.findAll()) {
            if (StringUtils.isNotBlank(org.getTreecode())) {
                orgTreecodes.put(org.getId(), org.getTreecode());
            }
        }
        Map<String, int[]> counts = new HashMap<>();
        for (Map<String, Object> row : orgRows) {
            String id = String.valueOf(row.get("ID"));
            Object treecodeObj = row.get("TREECODE");
            String treecode = treecodeObj == null ? "" : treecodeObj.toString();
            int direct = directCounts.getOrDefault(id, 0);
            int total = 0;
            for (Map.Entry<String, Integer> entry : directCounts.entrySet()) {
                String orgTreecode = orgTreecodes.get(entry.getKey());
                // 机构 TREECODE 以目标前缀开头即为其自身或下级；目标无前缀（根）时累计全部
                if (treecode.isEmpty() || (orgTreecode != null && orgTreecode.startsWith(treecode))) {
                    total += entry.getValue();
                }
            }
            counts.put(id, new int[]{direct, total});
        }
        return counts;
    }

    /**
     * 移动树节点到目标节点下
     *
     * @param sids
     * @param targetId
     */
    @Transactional
    @Override
    public void moveLocalOrgs(List<String> sids, String targetId) {
        for (String sOrgid : sids) {
            // 移动节点
            LocalOrg node = getLocalOrgById(sOrgid);
            if (!"NONE".equals(targetId)) {
                LocalOrg target = getLocalOrgById(targetId);
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            localOrgDao.update(node);
            // 构造所有树TREECODE
            List<LocalOrg> list = localOrgDao.findSubNodes(sOrgid);
            for (LocalOrg org : list) {
                initTreeCode(org.getId());
            }
            //变更留痕：移动机构（每个被移动机构一条，note 记目标机构名）
            String targetName = "NONE".equals(targetId) ? "根节点"
                    : Optional.ofNullable(getLocalOrgById(targetId)).map(LocalOrg::getName).orElse(targetId);
            Farm2Events.builder(F2EObjectT.ORG, sOrgid, F2EActionT.MOVE)
                    .content("移动到：" + targetName).emit();
        }
    }

    @Override
    public List<LocalOrg> getOrgPath(String orgid) {
        LocalOrg node = localOrgDao.findById(orgid);
        if (node == null) {
            return List.of();
        }
        Set<String> ids = FarmStringUtils.splitStringByLength(node.getTreecode(), 32).stream().collect(Collectors.toSet());
        return localOrgDao.find(DBRuleList.getInstance().add(new WhereInRule("ID", ids)).toList());
    }

    @Transactional
    @Override
    public void syncOrgs(ApiOrgsDto orgs, LocalUser apiUser) {
        if (!"9".equals(apiUser.getType())) {
            throw new RuntimeException("非接口用户无法执行同步操作: " + apiUser.getName());
        }

        String loginName = apiUser.getLoginname();
        if (StringUtils.isBlank(loginName)) {
            throw new RuntimeException("接口用户 loginname 为空");
        }

        // 本次同步时间戳
        String time = FarmTimeTool.getTimeDate14();

        if (orgs == null || orgs.getOrgs() == null || orgs.getOrgs().isEmpty()) {
            // 传空列表：清空该用户所有机构（可选，按需保留）
            localOrgDao.delete(DBRuleList.getInstance()
                    .add(new DBRule("CUSERKEY", loginName, "="))
                    .toList());
            return;
        }

        // 1. 查询该用户当前所有的机构（用于判断是否存在）
        List<LocalOrg> existingUserOrgs = localOrgDao.find(
                DBRuleList.getInstance()
                        .add(new DBRule("CUSERKEY", loginName, "="))
                        .toList()
        );
        Map<String, LocalOrg> existingCodeMap = existingUserOrgs.stream()
                .collect(Collectors.toMap(LocalOrg::getCode, Function.identity(), (e1, e2) -> e1));

        // 2. 校验输入
        Set<String> inputCodes = new HashSet<>();
        for (ApiOrgDto dto : orgs.getOrgs()) {
            if (StringUtils.isBlank(dto.getCode())) {
                throw new RuntimeException("机构 code 不能为空，名称: " + dto.getName());
            }
            String code = dto.getCode().trim();
            if ("NONE".equalsIgnoreCase(code)) {
                throw new RuntimeException("机构 code 不能为 'NONE'（保留字），名称: " + dto.getName());
            }
            if (!inputCodes.add(code)) {
                throw new RuntimeException("机构 code 重复: " + code);
            }
            dto.setCode(code);
        }

        int sortcode = 1;

        // 3. 处理新增/更新（统一设置 ETIME = time）
        for (ApiOrgDto dto : orgs.getOrgs()) {
            // 解析父引用（暂存 parentCode）
            String parentIdRef = "NONE";
            String parentCode = dto.getParentCode();
            if (StringUtils.isNotBlank(parentCode)) {
                String normParent = parentCode.trim();
                if (!"NONE".equalsIgnoreCase(normParent)) {
                    if (!inputCodes.contains(normParent) && !existingCodeMap.containsKey(normParent)) {
                        throw new RuntimeException("父机构不存在: " + normParent + "（当前机构: " + dto.getCode() + "）");
                    }
                    parentIdRef = normParent;
                }
            }

            LocalOrg org = existingCodeMap.get(dto.getCode());
            boolean isNew = (org == null);

            if (isNew) {
                org = new LocalOrg();
                org.setCode(dto.getCode());
                org.setCuserkey(loginName);
                org.setCtime(time); // 首次创建时间
            }

            // 所有被处理的机构：更新字段 + 设置 ETIME = time
            org.setName(dto.getName());
            org.setEuserkey(loginName);
            org.setEtime(time); // ✅ 关键：标记为“本次同步过”
            org.setState("1");
            org.setNote("接口导入");
            org.setSortcode(sortcode++);
            org.setTreecode("");
            org.setParentid(parentIdRef); // 临时存 code

            if (isNew) {
                localOrgDao.insert(org);
                existingCodeMap.put(org.getCode(), org);
            } else {
                localOrgDao.update(org);
            }
        }

        // 4. 修正 parentid（code → id）并更新 treecode
        for (ApiOrgDto dto : orgs.getOrgs()) {
            LocalOrg org = existingCodeMap.get(dto.getCode());
            String tempRef = org.getParentid();

            if ("NONE".equals(tempRef)) {
                org.setParentid("NONE");
            } else {
                LocalOrg parent = existingCodeMap.get(tempRef);
                if (parent == null) {
                    throw new RuntimeException("内部错误：父机构解析失败 " + tempRef);
                }
                org.setParentid(parent.getId());
            }

            localOrgDao.update(org);
            initTreeCode(org.getId());
        }

        // 5. ✅ 删除该用户创建的、但本次未同步的机构（ETIME != time）
        localOrgDao.delete(DBRuleList.getInstance()
                .add(new DBRule("CUSERKEY", apiUser.getLoginname(), "="))
                .add(new DBRule("ETIME", time, "!="))
                .toList());
    }

    /**
     * 自动设置排序号
     *
     * @param ids
     */
    @Transactional
    @Override
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            LocalOrg org = localOrgDao.findById(id);
            if (sort == 0) {
                sort = org.getSortcode();
            }
            org.setSortcode(sort++);
            localOrgDao.update(org);
        }
    }

    /**
     * 构造treecode字段
     *
     * @param treeNodeId
     */
    private void initTreeCode(String treeNodeId) {
        LocalOrg node = localOrgDao.findById(treeNodeId);
        if (node.getParentid().equals("NONE")) {
            node.setTreecode(node.getId());
        } else {
            node.setTreecode(localOrgDao.findById(node.getParentid()).getTreecode() + node.getId());
        }
        localOrgDao.update(node);
    }

    /**
     * 公开版 rebuildTreeCode（v0.4.2 D 企微多级同步专用）
     * <p>
     * 见 {@link LocalOrgServiceInter#rebuildTreeCode(String)}。
     */
    @Override
    public void rebuildTreeCode(String orgId) {
        initTreeCode(orgId);
    }

    @Transactional
    @Override
    public void delLocalOrg(String id) {
        if (localOrgDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        //变更留痕：删除机构（删前发，对象尚在；note 记机构名）
        LocalOrg org = getLocalOrgById(id);
        Farm2Events.builder(F2EObjectT.ORG, id, F2EActionT.DELETE)
                .content(org == null ? "" : org.getName()).emit();
        localOrgDao.deleteById(id);
    }
}
