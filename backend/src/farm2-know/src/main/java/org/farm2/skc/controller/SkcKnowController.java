package org.farm2.skc.controller;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.DataQueryBuilder;
import org.farm2.base.elementplus.Icons;
import org.farm2.base.validation.Farm2ValidUtils;
import org.farm2.files.utils.FileDownloadUtils;
import org.farm2.report.excel.ExcelColumn;
import org.farm2.report.excel.FarmExcel;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.skc.domain.SkcType;
import org.farm2.skc.dto.ChangeOwnerDto;
import org.farm2.skc.dto.SkcKnowDto;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.skc.dto.web.WebTypeDto;
import org.farm2.skc.service.SkcKnowFileServiceInter;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.skc.service.SkcKnowVersionServiceInter;
import org.farm2.skc.service.SkcPermissionServiceInter;
import org.farm2.skc.service.SkcTypeServiceInter;
import org.farm2.skc.service.impl.SkcKnowVersionServiceImpl;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.*;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.dto.IdAndIdsDto;
import org.farm2.tools.db.ResultDataHandle;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 知识
 *
 * @author cbtg自动生成  2025-2-4 12:13:51
 */
@RestController
@RequestMapping("/api/skcknow")
public class SkcKnowController {
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private SkcKnowFileServiceInter skcKnowFileServiceImpl;
    @Autowired
    private SkcKnowVersionServiceInter skcKnowVersionServiceImpl;
    @Autowired
    private SkcTypeServiceInter skcTypeServiceImpl;
    @Autowired
    private SkcPermissionServiceInter skcPermissionServiceImpl;
    @Autowired
    private LocalUserServiceInter localUserServiceImpl;
    @Autowired
    private LocalOrgServiceInter localOrgServiceImpl;
    @Autowired
    private FileDownloadUtils fileDownloadUtils;

    /**
     * 条件查询
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('skcKnow.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = buildKnowQuery(query);
        if (dataQuery == null) {
            //当前用户无可管理分类，或树节点与可管理分类无交集
            List<Map<String, Object>> emptyList = new ArrayList<>();
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new DataResult(emptyList, 0));
        }
        DataResult result = skcKnowServiceImpl.searchSkcKnow(dataQuery);
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                fillRowExtends(row);
            }
        });
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 单次导出上限：防止全量导出长时间占用连接和内存，超出时提示缩小查询范围
     */
    private static final int EXPORT_MAX_ROWS = 5000;
    private static final int EXPORT_PAGE_SIZE = 1000;

    /**
     * 导出知识列表Excel（口径与列表查询一致：相同的查询条件+分类管理权限过滤）。
     * 列由代码模型定义（{@link FarmExcel}），流式直写响应流，不再使用 JXLS 模板与服务端临时文件。
     *
     * @param query
     * @param response
     */
    @PreAuthorize("@farmAction.has('skcKnow.query')")
    @PostMapping("/export")
    public void export(@RequestBody DataQueryDto query, HttpServletResponse response) throws Exception {
        DataQuery dataQuery = buildKnowQuery(query);
        List<Map<String, Object>> rows = new ArrayList<>();
        //机构名称缓存（整个导出过程共用）：机构数量少，避免逐行findById
        Map<String, String> orgNameCache = new HashMap<>();
        if (dataQuery != null) {
            //先查第一页拿到总数，超出上限时在生成文件前报错
            dataQuery.setPage(1).setPageSize(EXPORT_PAGE_SIZE);
            DataResult firstPage = skcKnowServiceImpl.searchSkcKnow(dataQuery);
            int totalSize = firstPage.getTotalSize();
            if (totalSize > EXPORT_MAX_ROWS) {
                throw new RuntimeException("导出数量" + totalSize + "条，超过单次上限" + EXPORT_MAX_ROWS + "条，请缩小查询范围后重试");
            }
            appendExportRows(rows, firstPage, orgNameCache);
            //分页加载，避免数据一次性查入内存；后续页不再重复count
            dataQuery.setCount(false);
            for (int page = 2; rows.size() < totalSize; page++) {
                dataQuery.setPage(page);
                DataResult pageResult = skcKnowServiceImpl.searchSkcKnow(dataQuery);
                if (pageResult.getData().isEmpty()) {
                    break;
                }
                appendExportRows(rows, pageResult, orgNameCache);
            }
        }
        List<ExcelColumn> columns = new ArrayList<>();
        columns.add(ExcelColumn.of("TITLE", "标题").width(40));
        columns.add(ExcelColumn.of("TYPENAMES", "分类").width(24));
        columns.add(ExcelColumn.of("SNO", "查询码").width(16));
        columns.add(ExcelColumn.of("CUSERNAME", "创建人").width(14));
        columns.add(ExcelColumn.of("ORGNAME", "组织机构（创建人）").width(28));
        columns.add(ExcelColumn.of("STATETITLE", "状态").width(10));
        columns.add(ExcelColumn.of("CTIME_ALT", "创建时间").width(20));
        columns.add(ExcelColumn.of("ETIME_ALT", "修改时间").width(20));
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Content-Disposition",
                "attachment; filename*=utf-8''" + fileDownloadUtils.getFileNameByUTF8("知识列表.xlsx"));
        FarmExcel.write(response.getOutputStream(), "知识列表", columns, rows);
    }

    /**
     * 查询结果页追加为导出行（状态和时间按导出模板转为可读文案）。
     * 导出模板只需分类名称和机构名称：分类名称按页一次IN查询批量加载、机构名称走缓存，
     * 不复用列表的fillRowExtends（其附件/版本/分类/标签数量统计为逐行count，导出场景是N+1瓶颈）
     */
    private void appendExportRows(List<Map<String, Object>> rows, DataResult pageResult, Map<String, String> orgNameCache) {
        List<Map<String, Object>> pageData = pageResult.getData();
        List<String> knowids = pageData.stream().map(row -> (String) row.get("ID")).collect(Collectors.toList());
        Map<String, List<String>> knowTypeNames = skcTypeServiceImpl.getKnowTypeNames(knowids);
        for (Map<String, Object> row : pageData) {
            String knowid = (String) row.get("ID");
            row.put("TYPENAMES", String.join("、", knowTypeNames.getOrDefault(knowid, new ArrayList<>())));
            fillRowOrgName(row, orgNameCache);
            row.put("STATETITLE", getKnowStateTitle((String) row.get("STATE")));
            row.put("CTIME_ALT", formatTime14((String) row.get("CTIME"), "yyyy-MM-dd HH:mm:ss"));
            row.put("ETIME_ALT", formatTime14((String) row.get("ETIME"), "yyyy-MM-dd HH:mm:ss"));
            rows.add(row);
        }
    }

    /**
     * 导出行的机构名称（创建人所属机构）：用户查询带全局缓存，机构名称由调用方传入的缓存承接
     */
    private void fillRowOrgName(Map<String, Object> row, Map<String, String> orgNameCache) {
        String cuserkey = (String) row.get("CUSERKEY");
        if (StringUtils.isBlank(cuserkey)) {
            return;
        }
        LocalUser cuser = localUserServiceImpl.getLocalUserByLoginName(cuserkey, true);
        if (cuser == null || StringUtils.isBlank(cuser.getOrgid())) {
            return;
        }
        row.put("ORGNAME", orgNameCache.computeIfAbsent(cuser.getOrgid(), orgid -> {
            LocalOrg org = localOrgServiceImpl.getLocalOrgById(orgid);
            return org != null && org.getName() != null ? org.getName() : "";
        }));
    }

    /**
     * 将14位时间字符串格式化为指定pattern；空值或解析失败返回空串（与WtsHisPointController同名方法同风格）
     */
    private String formatTime14(String time14, String pattern) {
        if (time14 == null || time14.isEmpty()) {
            return "";
        }
        try {
            return FarmTimeTool.getFormatTimeDate12(time14, pattern);
        } catch (Exception e) {
            return time14;
        }
    }

    /**
     * 知识状态码转中文（与前端列表tag口径一致）
     */
    private String getKnowStateTitle(String state) {
        if (state == null) {
            return "";
        }
        return switch (state) {
            case "1" -> "可用";
            case "0" -> "禁用";
            case "2" -> "待审核";
            case "3" -> "归档";
            case "4" -> "审核拒绝";
            case "9" -> "删除";
            default -> state;
        };
    }

    /**
     * 构建知识查询条件（全部自定义条件+分类管理权限过滤），列表查询与Excel导出共用，保证两处口径一致。
     *
     * @return 查询对象；返回null表示当前用户不可能查到数据（无可管理分类，或树节点与可管理分类无交集）
     */
    private DataQuery buildKnowQuery(DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        Object typeNum = dataQuery.getRuleValue("TYPENUM_");
        dataQuery.removeRule("TYPENUM_");
        if (typeNum != null && StringUtils.isNotBlank(typeNum.toString())) {
            dataQuery.addRule(new SqlRule("and (select count(1) from SKC_KNOW_TYPE C where C.KNOWID = A.ID) = ?", typeNum.toString()));
        }
        //自定义条件：组织机构名称（按创建人所属机构过滤，子查询在用户/机构小表上执行）
        Object orgName = dataQuery.getRuleValue("ORGNAME_");
        dataQuery.removeRule("ORGNAME_");
        if (orgName != null && StringUtils.isNotBlank(orgName.toString())) {
            dataQuery.addRule(new SqlRule("and exists (select 1 from FARM2_LOCAL_USER U inner join FARM2_LOCAL_ORG O on U.ORGID = O.ID where U.LOGINNAME = A.CUSERKEY and O.NAME like ?)", "%" + orgName + "%"));
        }
        //自定义条件：创建/更新时间范围（14位时间串，字典序即时间序）
        addTimeRangeRule(dataQuery, "CTIME_B", "and A.CTIME >= ?");
        addTimeRangeRule(dataQuery, "CTIME_E", "and A.CTIME <= ?");
        addTimeRangeRule(dataQuery, "ETIME_B", "and A.ETIME >= ?");
        addTimeRangeRule(dataQuery, "ETIME_E", "and A.ETIME <= ?");
        dataQuery.addDefaultSort(new DBSort("ETIME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and (TITLE like ? or A.ID like ?)", FarmDbLikeModel.ALL);
        dataQuery.setDistinct(true, "A.ID");
        //非超管：只能看到可管理分类（TYPE_MNG授权分类+子孙）下的知识；无分类的私有知识仅超管可见
        Set<String> mngTypeids = null;
        if (!skcPermissionServiceImpl.isCurrentUserTypeSuperMng()) {
            mngTypeids = skcPermissionServiceImpl.getCurrentUserMngTypeids(true);
            if (mngTypeids.isEmpty()) {
                return null;
            }
        }
        String val = (String) dataQuery.getRuleValue("PARENTID");
        dataQuery.removeRule("PARENTID");
        if (StringUtils.isNotBlank(val) && !"NONE".equals(val)) {
            SkcType type = skcTypeServiceImpl.getSkcTypeById(val);
            List<SkcType> types = skcTypeServiceImpl.getSubTypes(type.getTreecode());
            if (type != null) {
                Set<String> typeids = types.stream().map((node) -> {
                    return node.getId();
                }).collect(Collectors.toSet());
                if (mngTypeids != null) {
                    //树上可能选中无权限的分类节点，与可管理分类取交集
                    typeids = typeids.stream().filter(mngTypeids::contains).collect(Collectors.toSet());
                    if (typeids.isEmpty()) {
                        return null;
                    }
                }
                dataQuery.addRule(new WhereInRule("B.TYPEID", typeids));
            }
        } else if (mngTypeids != null) {
            dataQuery.addRule(new WhereInRule("B.TYPEID", mngTypeids));
        }
        return dataQuery;
    }

    /**
     * 行扩展字段（列表与导出共用）：附件/版本/分类/标签数量、分类名称、组织机构
     */
    private void fillRowExtends(Map<String, Object> row) {
        String KNOWID = (String) row.get("ID");
        row.put("FILENUM", skcKnowFileServiceImpl.getNumByKnowId(KNOWID));
        row.put("VERSIONNUM", skcKnowVersionServiceImpl.getNumByKnowId(KNOWID));
        row.put("TYPENUM", skcKnowServiceImpl.getTypeNum(KNOWID));
        row.put("TAGNUM", skcKnowServiceImpl.getTagNum(KNOWID));
        //分类名称（走KNOW_SHOW_TYPES缓存，行成本低）
        row.put("TYPENAMES", skcTypeServiceImpl.getKnowViewTypes(KNOWID, false, true).stream()
                .map(WebTypeDto::getName).collect(Collectors.joining("、")));
        //组织机构（创建人）：用户查询带缓存，机构表为小表
        String cuserkey = (String) row.get("CUSERKEY");
        if (StringUtils.isNotBlank(cuserkey)) {
            LocalUser cuser = localUserServiceImpl.getLocalUserByLoginName(cuserkey, true);
            if (cuser != null && StringUtils.isNotBlank(cuser.getOrgid())) {
                LocalOrg org = localOrgServiceImpl.getLocalOrgById(cuser.getOrgid());
                row.put("ORGNAME", org != null ? org.getName() : "");
                //机构完整路径（根到叶子，"/"连接），前端点击机构名时展示
                row.put("ORGPATH", localUserServiceImpl.getLocalOrgs(cuserkey).stream()
                        .map(LocalOrg::getName).collect(Collectors.joining("/")));
            }
        }
    }

    /**
     * 处理时间范围查询条件（14位时间串比较，字典序即时间序）
     */
    private void addTimeRangeRule(DataQuery dataQuery, String ruleKey, String sql) {
        Object val = dataQuery.getRuleValue(ruleKey);
        dataQuery.removeRule(ruleKey);
        if (val != null && StringUtils.isNotBlank(val.toString())) {
            dataQuery.addRule(new SqlRule(sql, val.toString()));
        }
    }

    /**[tree：树形结构使用]
     * 条件查询(树形结构)
     *
     * @param query
     * @return
     @PreAuthorize("@farmAction.has('skcKnow.query')")
     @PostMapping("/query") public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
     DataQuery dataQuery = DataQuery.getInstance(query);
     dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
     dataQuery.setRuleAsSql("default", "and (NAME like ?)", FarmDbLikeModel.ALL);
     if(!dataQuery.hasRules()){
     dataQuery.addRule(new DBRule("PARENTID","NONE","="));
     }
     DataResult result = skcKnowServiceImpl.searchSkcKnow(dataQuery);
     result.runDataHandle(new ResultDataHandle() {
     @Override public void handle(Map<String, Object> row) {
     row.put("isLeaf", skcKnowServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
     }
     });
     return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
     }
     */


    /**[tree：树形结构使用]
     * 查询树
     *
     * @param query
     * @return

     @PreAuthorize("@farmAction.has('skcKnow.query')")
     @PostMapping("/tree") public FarmResponseResult treeload(@RequestBody DataQueryDto query) {
     DataQuery dataQuery = DataQuery.getInstance(query);
     dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
     dataQuery.setPageSizeAll();
     dataQuery.setRuleAsSql("default", "and (NAME like ?)", FarmDbLikeModel.ALL);
     Object parentid = dataQuery.getRuleValue("PARENTID");
     if (parentid == null || StringUtils.isBlank(parentid.toString())) {
     List<Map<String, Object>> list = new ArrayList<>();
     Map<String, Object> node = new HashMap<>();
     node.put("ID", "NONE");
     node.put("value", "NONE");
     node.put("ICON", Icons.HomeFilled.getSvg());
     node.put("NAME", "知识");
     node.put("isLeaf", skcKnowServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", "NONE", "="))) <= 0);
     list.add(node);
     DataResult result = new DataResult(list, 1);
     return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
     }
     DataResult result = skcKnowServiceImpl.searchSkcKnow(dataQuery);
     result.runDataHandle(new ResultDataHandle() {
     @Override public void handle(Map<String, Object> row) {
     row.put("isLeaf", skcKnowServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
     row.put("value", row.get("ID"));
     }
     });
     return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
     }
     */


    /**[tree：树形结构使用]
     * 移动节点结构
     *
     * @param paras
     * @return

     @PreAuthorize("@farmAction.has('skcKnow.move')")
     @PostMapping("/move") public FarmResponseResult move(@RequestBody IdAndIdsDto paras) {
     skcKnowServiceImpl.moveTreeNode(paras.getIds(), paras.getId());
     return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
     }
     */

    /**[tree：树形结构使用]
     * 自动设置排序
     *
     * @param ids
     * @return

     @PreAuthorize("@farmAction.has('skcKnow.autosort')")
     @PostMapping("/autosort") public FarmResponseResult autosort(@RequestBody List<String> ids) {
     skcKnowServiceImpl.autoSort(ids);
     return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
     }*/


    /**
     * 添加数据
     *
     * @param skcKnowDto
     * @return
     */
    @PreAuthorize("@farmAction.has('skcKnow.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody SkcKnowDto skcKnowDto) {
        SkcKnow skcKnow = skcKnowServiceImpl.insertSkcKnowEntity(FarmBeanUtils.copyProperties(skcKnowDto, new SkcKnow()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, skcKnow.getId());
    }

    /**
     * 恢复数据
     *
     * @param ids
     * @return
     */
    @PreAuthorize("@farmAction.has('skcKnow.reAble')")
    @PostMapping("/reAble")
    public FarmResponseResult reAble(@RequestBody List<String> ids) {
        for (String id : ids) {
            skcPermissionServiceImpl.checkCurrentUserKnowMngPop(id);
        }
        skcKnowServiceImpl.reAble(ids);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 批量设置知识归属人（创建人 + 可选作者）。
     * <p>
     * 默认仅修改 CUSERKEY/CUSERNAME；{@code changeAuthor=true} 时同步改 AUTHOR。
     * EUSERKEY/EUSERNAME（最后修改人）<b>不</b>动，保留为"最近真实编辑过这条知识的人"。
     * <p>
     * 权限复用 {@code skcKnow.edit}（"能编辑知识"+"能改归属"——避免新增 skcKnow.changeOwner
     * 权限点带来的角色/权限 SQL 初始化负担；如需更严可独立新权限点）。
     * <p>
     * 入参通过 {@link ChangeOwnerDto} 的 {@code @Valid} 校验——ids 非空 + loginname 非空。
     *
     * @param dto 包含 ids、loginname、changeAuthor
     * @return 成功响应，data 为实际影响行数（便于前端做"已成功修改 N 条"提示）
     */
    @PreAuthorize("@farmAction.has('skcKnow.edit')")
    @PostMapping("/changeOwner")
    public FarmResponseResult changeOwner(@Valid @RequestBody ChangeOwnerDto dto) {
        for (String id : dto.getIds()) {
            skcPermissionServiceImpl.checkCurrentUserKnowMngPop(id);
        }
        int rows = skcKnowServiceImpl.changeOwner(dto.getIds(), dto.getLoginname(), dto.isChangeAuthor());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, rows);
    }

    /**
     * 修改数据
     *
     * @param id
     * @param skcKnowDto
     * @return
     */
    @PreAuthorize("@farmAction.has('skcKnow.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody SkcKnowDto skcKnowDto) {
        skcPermissionServiceImpl.checkCurrentUserKnowMngPop(id);
        skcKnowDto.setId(id);
        skcKnowServiceImpl.editSkcKnowEntity(FarmBeanUtils.copyProperties(skcKnowDto, new SkcKnow()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除数据
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('skcKnow.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        skcPermissionServiceImpl.checkCurrentUserKnowMngPop(id);
        skcKnowServiceImpl.delSkcKnowByLogic(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据（逻辑）
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('skcKnow.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            skcPermissionServiceImpl.checkCurrentUserKnowMngPop(id);
            skcKnowServiceImpl.delSkcKnowByLogic(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 批量删除数据（物理）
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('skcKnow.del')")
    @DeleteMapping("/physics")
    public FarmResponseResult physicsDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            skcPermissionServiceImpl.checkCurrentUserKnowMngPop(id);
            skcKnowServiceImpl.delSkcKnowByPhysics(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 数据浏览
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('skcKnow.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        SkcKnow skcKnow = skcKnowServiceImpl.getSkcKnowById(id);
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(skcKnow, new SkcKnowDto()));
    }
}
