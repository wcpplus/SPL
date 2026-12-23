package org.farm2.perf.controller;

import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.perf.domain.PerfTarget;
import org.farm2.perf.dto.PerfTargetDto;
import org.farm2.perf.dto.process.IdResult;
import org.farm2.perf.dao.PerfIndicatorDao;
import org.farm2.perf.dao.PerfTalignDao;
import org.farm2.perf.dao.PerfTargetDao;
import org.farm2.perf.domain.PerfTalign;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.PerfTargetServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.hr.service.HrPositionServiceInter;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.SqlRule;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.db.ResultDataHandle;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.base.dto.DoSortDto;
import org.farm2.tools.web.dto.IdAndIdsDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 战略目标（四级树：企业/部门/岗位/个人）
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perftarget")
public class PerfTargetController {
    @Autowired
    private PerfTargetServiceInter perfTargetServiceImpl;
    @Autowired
    private PerfAuditServiceInter perfAuditService;
    @Autowired
    private LocalOrgServiceInter localOrgServiceImpl;
    @Autowired
    private LocalUserServiceInter localUserServiceImpl;
    @Autowired
    private PerfTalignDao perfTalignDao;
    @Autowired
    private PerfIndicatorDao perfIndicatorDao;
    @Autowired
    private PerfTargetDao perfTargetDao;
    @Autowired
    private HrPositionServiceInter hrPositionServiceImpl;

    /**
     * 条件查询（树表格：无 rules 时默认只列根层；筛选激活=平铺模式由前端显式传规则）
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('perfTarget.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        dataQuery.setRuleAsSql("default", "and (NAME like ?)", FarmDbLikeModel.ALL);
        //标签多选过滤：TAGS 规则值=逗号分隔 tagkey 清单，转 FIND_IN_SET 的 OR 拼接（值逐个参数化防注入）
        transformTagsRule(dataQuery);
        if (dataQuery.getRules() == null || dataQuery.getRules().isEmpty()) {
            //树模式初始：只列根层（懒加载展开由前端传 PARENTID 规则；平铺模式前端传 STATE 等规则）
            dataQuery.addRule(new DBRule("PARENTID", "NONE", "="));
        }
        DataResult result = perfTargetServiceImpl.searchPerfTarget(dataQuery);
        enrichRows(result);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /** 标签规则转 OR（平铺模式用；规则值="k1,k2"） */
    private void transformTagsRule(DataQuery dataQuery) {
        if (dataQuery.getRules() == null) {
            return;
        }
        DBRule tagsRule = null;
        for (org.farm2.tools.db.commons.QueryRule rule : dataQuery.getRules()) {
            if (rule instanceof DBRule dbrule && "TAGS".equals(dbrule.getKey()) && dbrule.getValue() != null
                    && StringUtils.isNotBlank(dbrule.getValue().toString())) {
                tagsRule = dbrule;
                break;
            }
        }
        if (tagsRule == null) {
            return;
        }
        dataQuery.getRules().remove(tagsRule);
        List<String> segs = new ArrayList<>();
        List<String> paras = new ArrayList<>();
        for (String key : tagsRule.getValue().toString().split(",")) {
            if (!key.isBlank()) {
                segs.add("FIND_IN_SET(?,IFNULL(A.TAGS,''))");
                paras.add(key.trim());
            }
        }
        if (!segs.isEmpty()) {
            dataQuery.addRule(new SqlRule(" and (" + String.join(" or ", segs) + ")", paras));
        }
    }

    /** 行加工：绑定对象名称回填（BINDNAME）+ hasChildren（树表格展开箭头）+ 直属指标数徽标 */
    private void enrichRows(DataResult result) {
        enrichBindName(result);
        enrichIndicatorCount(result);
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                row.put("hasChildren", perfTargetServiceImpl.getNum(
                        DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) > 0);
            }
        });
    }

    /**
     * 直属绑定指标数回填（R15/F6a.2）：一条 GROUP BY 全量取计数 Map 后内存匹配，不产生 N+1；
     * 直属口径不累计子孙——徽标数必须与"绑定指标"抽屉列表行数一致。
     */
    private void enrichIndicatorCount(DataResult result) {
        Map<String, Integer> counts = perfIndicatorDao.countIndicatorsByTarget();
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                Object id = row.get("ID");
                row.put("INDICATORCOUNT", id == null ? 0 : counts.getOrDefault(id.toString(), 0));
            }
        });
    }

    /** 行加工：绑定对象名称回填（BINDNAME；/map 复用——不含 hasChildren 计数） */
    private void enrichBindName(DataResult result) {
        Map<String, String> orgNames = new HashMap<>();
        Map<String, String> postNames = new HashMap<>();
        Map<String, String> userNames = new HashMap<>();
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                row.put("BINDNAME", resolveBindName(String.valueOf(row.get("TGTLEVEL")),
                        String.valueOf(row.get("ORGID")), String.valueOf(row.get("POSTID")),
                        String.valueOf(row.get("OWNERKEY")), orgNames, postNames, userNames));
            }
        });
    }

    /**
     * 单行绑定对象名解析（按层级查机构/岗位/人员；NONE 等占位值归一空串），
     * 供列表行加工与详情接口共用；缓存 Map 由调用方持有防同页 N+1。
     */
    private String resolveBindName(String level, String orgid, String postid, String ownerkey,
                                   Map<String, String> orgNames,
                                   Map<String, String> postNames,
                                   Map<String, String> userNames) {
        if ("2".equals(level) && orgid != null && !"NONE".equals(orgid) && !"null".equals(orgid)) {
            return orgNames.computeIfAbsent(orgid, k -> {
                LocalOrg org = localOrgServiceImpl.getLocalOrgById(k);
                return org == null ? k : org.getName();
            });
        } else if ("3".equals(level) && postid != null && !"NONE".equals(postid) && !"null".equals(postid)) {
            return postNames.computeIfAbsent(postid, k -> {
                org.farm2.hr.domain.HrPosition post = hrPositionServiceImpl.getPositionById(k);
                return post == null ? k : post.getName();
            });
        } else if ("4".equals(level) && ownerkey != null && !"NONE".equals(ownerkey) && !"null".equals(ownerkey)) {
            return userNames.computeIfAbsent(ownerkey, k -> {
                List<LocalUser> users = localUserServiceImpl.getLocalUsers(
                        DataQuery.getInstance().addRule(new DBRule("LOGINNAME", k, "=")).setCount(false));
                return users.isEmpty() ? k : users.get(0).getName();
            });
        }
        return "";
    }

    /**
     * [tree：树形结构使用]
     * 查询树（懒加载：无parentid返回虚拟根数组；有parentid返回直接子节点）
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('perfTarget.query')")
    @PostMapping("/tree")
    public FarmResponseResult treeload(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        dataQuery.setPageSizeAll();
        dataQuery.setPageSize(100);
        dataQuery.setRuleAsSql("default", "and (NAME like ?)", FarmDbLikeModel.ALL);
        Object parentid = dataQuery.getRuleValue("PARENTID");
        if (parentid == null || StringUtils.isBlank(parentid.toString())) {
            //虚拟根节点
            List<Map<String, Object>> list = new ArrayList<>();
            Map<String, Object> node = new HashMap<>();
            node.put("ID", "NONE");
            node.put("value", "NONE");
            node.put("NAME", "目标树");
            node.put("isLeaf", perfTargetServiceImpl.getNum(
                    DataQuery.getInstance().addRule(new DBRule("PARENTID", "NONE", "="))) <= 0);
            list.add(node);
            DataResult result = new DataResult(list, 1);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
        }
        DataResult result = perfTargetServiceImpl.searchPerfTarget(dataQuery);
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                row.put("isLeaf", perfTargetServiceImpl.getNum(
                        DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
                row.put("value", row.get("ID"));
            }
        });
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 目标地图/选择器数据：未删除目标全量（量级数百不分页；含 TAGS 与 BINDNAME 供地图 tooltip）
     *
     * @return
     */
    @PreAuthorize("@farmAction.has('perfTarget.query')")
    @PostMapping("/map")
    public FarmResponseResult map() {
        List<PerfTarget> targets = perfTargetServiceImpl.getMapTargets();
        Map<String, Integer> indicatorCounts = perfIndicatorDao.countIndicatorsByTarget();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (PerfTarget t : targets) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("ID", t.getId());
            row.put("PARENTID", t.getParentid());
            row.put("NAME", t.getName());
            row.put("TGTLEVEL", t.getTgtlevel());
            row.put("ORGID", t.getOrgid());
            row.put("POSTID", t.getPostid());
            row.put("OWNERKEY", t.getOwnerkey());
            row.put("TAGS", t.getTags());
            row.put("STATE", t.getState());
            row.put("SORTCODE", t.getSortcode());
            row.put("INDICATORCOUNT", indicatorCounts.getOrDefault(t.getId(), 0));
            rows.add(row);
        }
        DataResult result = new DataResult(rows, rows.size());
        enrichBindName(result);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 关系图数据：节点（同 /map）+ 对齐关系（纵向承接/横向协同）；树形父子边由前端按 PARENTID 自构
     *
     * @return
     */
    @PreAuthorize("@farmAction.has('perfTarget.query')")
    @PostMapping("/relation")
    public FarmResponseResult relation() {
        Map<String, Object> payload = new LinkedHashMap<>();
        List<PerfTarget> targets = perfTargetServiceImpl.getMapTargets();
        Map<String, Integer> indicatorCounts = perfIndicatorDao.countIndicatorsByTarget();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (PerfTarget t : targets) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("ID", t.getId());
            row.put("PARENTID", t.getParentid());
            row.put("NAME", t.getName());
            row.put("TGTLEVEL", t.getTgtlevel());
            row.put("ORGID", t.getOrgid());
            row.put("POSTID", t.getPostid());
            row.put("OWNERKEY", t.getOwnerkey());
            row.put("TAGS", t.getTags());
            row.put("STATE", t.getState());
            row.put("CONTENT", t.getContent());
            row.put("INDICATORCOUNT", indicatorCounts.getOrDefault(t.getId(), 0));
            rows.add(row);
        }
        DataResult nodeResult = new DataResult(rows, rows.size());
        enrichBindName(nodeResult);
        payload.put("nodes", nodeResult.getData());
        //对齐行走大写键 Map：实体直接 JSON 序列化是小写属性名，前端按 SRCID/DSTID/ALIGNTYPE 取值会静默丢边
        List<Map<String, Object>> alignRows = new ArrayList<>();
        for (PerfTalign a : perfTalignDao.findAllRows()) {
            Map<String, Object> align = new LinkedHashMap<>();
            align.put("ID", a.getId());
            align.put("SRCID", a.getSrcid());
            align.put("DSTID", a.getDstid());
            align.put("ALIGNTYPE", a.getAligntype());
            alignRows.add(align);
        }
        payload.put("aligns", alignRows);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, payload);
    }

    /**
     * 添加数据
     *
     * @param dto
     * @return
     */
    @PreAuthorize("@farmAction.has('perfTarget.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody PerfTargetDto dto) {
        PerfTarget entity = perfTargetServiceImpl.insertPerfTargetEntity(
                FarmBeanUtils.copyProperties(dto, new PerfTarget()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, entity.getId());
    }

    /**
     * 修改数据（触版本字段变更时 reason 必填）
     *
     * @param id
     * @param dto
     * @return
     */
    @PreAuthorize("@farmAction.has('perfTarget.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody PerfTargetDto dto) {
        dto.setId(id);
        perfTargetServiceImpl.editPerfTargetEntity(
                FarmBeanUtils.copyProperties(dto, new PerfTarget()), dto.getReason());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除数据（有子目标/被指标绑定拒绝；对齐关系级联清理）
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('perfTarget.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        perfTargetServiceImpl.delPerfTarget(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new IdResult(id));
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('perfTarget.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            perfTargetServiceImpl.delPerfTarget(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 数据浏览
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('perfTarget.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        PerfTarget entity = perfTargetServiceImpl.getPerfTargetById(id);
        FarmExceptionUtils.throwNullEx(entity, I18n.msg("目标不存在:?", id));
        PerfTargetDto dto = FarmBeanUtils.copyProperties(entity, new PerfTargetDto());
        //信息窗复用所需的两个非表字段：绑定对象名 + 直属指标数
        dto.setBindName(resolveBindName(entity.getTgtlevel(), entity.getOrgid(),
                entity.getPostid(), entity.getOwnerkey(), new HashMap<>(), new HashMap<>(), new HashMap<>()));
        //单行 count（删除保护同口径），不为单个开窗做全表 GROUP BY
        dto.setIndicatorCount(perfTargetDao.countIndicatorRefs(entity.getId()));
        return new FarmResponseResult(FarmResponseCode.SUCESS, dto);
    }

    /**
     * 变更历史（perf_audit OBJTYPE='TARGET' 按 OPTIME 倒序）
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('perfTarget.info')")
    @GetMapping("/{id}/audits")
    public FarmResponseResult audits(@PathVariable String id) {
        DataResult result = perfAuditService.searchByObj("TARGET", id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * [tree：树形结构使用]
     * 移动节点结构
     *
     * @param paras
     * @return
     */
    @PreAuthorize("@farmAction.has('perfTarget.move')")
    @PostMapping("/move")
    public FarmResponseResult move(@RequestBody IdAndIdsDto paras) {
        perfTargetServiceImpl.moveTreeNode(paras.getIds(), paras.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }

    /**
     * [tree：树形结构使用]
     * 设置节点排序（插入指定位置）
     *
     * @param sortDto
     * @return
     */
    @PreAuthorize("@farmAction.has('perfTarget.move')")
    @PostMapping("/doSort")
    public FarmResponseResult doSort(@RequestBody DoSortDto sortDto) {
        perfTargetServiceImpl.doSort(sortDto.getId(), sortDto.getParentId(), sortDto.getSort());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }

    /**
     * [tree：树形结构使用]
     * 按传入 ids 顺序重排
     *
     * @param ids
     * @return
     */
    @PreAuthorize("@farmAction.has('perfTarget.autosort')")
    @PostMapping("/autosort")
    public FarmResponseResult autoSortSubmit(@RequestBody List<String> ids) {
        perfTargetServiceImpl.autoSort(ids);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }
}
