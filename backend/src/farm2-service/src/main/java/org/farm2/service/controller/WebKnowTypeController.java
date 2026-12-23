package org.farm2.service.controller;

import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.dto.KeyValueDto;
import org.farm2.auth.face.FarmParameter;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.elementplus.Icons;
import org.farm2.service.dto.KnowTypeDto;
import org.farm2.service.dto.SearchTypeKnowDto;
import org.farm2.service.impl.WebKnowSearchService;
import org.farm2.service.impl.WebKnowTypeService;
import org.farm2.service.impl.WebSearchService;
import org.farm2.skc.domain.SkcKnowType;
import org.farm2.skc.domain.SkcType;
import org.farm2.skc.dto.web.WebTagDto;
import org.farm2.skc.enums.FarmPermModelEnum;
import org.farm2.skc.service.SkcPermissionServiceInter;
import org.farm2.skc.service.SkcTypeServiceInter;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.ResultDataHandle;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.SqlRule;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.dto.IdAndIdsDto;
import org.farm2.tools.web.dto.IdDto;
import org.farm2.tools.web.dto.IdsDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 处理前台知识分类相关内容，如分类知识展示，分类展示等
 */
@RestController
@RequestMapping("/api/wtype")
public class WebKnowTypeController {
    @Autowired
    private SkcTypeServiceInter skcTypeServiceImpl;
    @Autowired
    private WebKnowSearchService webKnowSearchService;
    @Autowired
    private WebKnowTypeService webKnowTypeService;
    @Autowired
    private SkcPermissionServiceInter skcPermissionServiceImpl;
    @Autowired
    private WebSearchService webSearchService;

    /**
     * 通过分类的样式key加载分类
     *
     * @param key
     * @return
     */
    @PostMapping("/loadTypesByStyleKey")
    public FarmResponseResult loadTypesByStyleKey(@RequestBody KeyValueDto key) {
        List<SkcType> types = skcTypeServiceImpl.getSkcTypes(DataQuery.getInstance().addRule(new DBRule("STYLEKEY", key.getKey(), "=")).setPage(key.getNum()).addSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC)));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, types);
    }

    @PostMapping("/type")
    public FarmResponseResult type(@RequestBody IdDto typeId) {
        SkcType type = skcTypeServiceImpl.getSkcTypeById(typeId.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, type);
    }

    /**
     * [tree：树形结构使用]
     * 查询树----知识阅读树
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('wtype.query')")
    @PostMapping("/tree")
    public FarmResponseResult readTreeload(@RequestBody DataQueryDto query) {
        DataResult userResult = treeload(query, FarmPermModelEnum.KNOW_READ);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, userResult);
    }

    /**
     * [tree：树形结构使用]
     * 查询树----知识创建树
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('wtype.query')")
    @PostMapping("/creattree")
    public FarmResponseResult creatTreeload(@RequestBody DataQueryDto query) {
        DataResult userResult = treeload(query, FarmPermModelEnum.KNOW_CREAT);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, userResult);
    }


    public DataResult treeload(DataQueryDto query, FarmPermModelEnum permModel) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.setPageSize(100);
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        dataQuery.setPageSizeAll();
        String parentid = (String) dataQuery.getRuleValue("PARENTID");
        if (parentid == null) {
            parentid = "NONE";

        }
        dataQuery.addRule(new DBRule("PARENTID", parentid, "="));
        dataQuery.setCount(false);
        DataResult result = skcTypeServiceImpl.searchSkcType(dataQuery);
        List<Map<String, Object>> data = new ArrayList<>();
        Set<String> typeids = null;
        {//权限过滤
            if (permModel.equals(FarmPermModelEnum.KNOW_READ)) {
                //阅读权限
                typeids = skcPermissionServiceImpl.getUserReadTypeids(FarmUserContextLoader.getCurrentUserKey(), true);
            }
            if (permModel.equals(FarmPermModelEnum.KNOW_CREAT)) {
                //创建权限
                typeids = skcPermissionServiceImpl.getUserWriteTypeids(FarmUserContextLoader.getCurrentUserKey(), true);
            }
            for (Map<String, Object> row : result.getData()) {
                String typeid = (String) row.get("ID");
                if (typeids.contains(typeid)) {
                    data.add(row);
                }
            }
        }
        DataResult userResult = new DataResult(data, result.getPage(), result.getPageSize(), result.getTotalSize());
        Set<String> finalTypeids = typeids;
        userResult.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                row.put("isLeaf", skcTypeServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
                row.put("value", row.get("ID"));
                row.put("LEVEL", FarmStringUtils.splitStringByLength((String) row.get("TREECODE"), 32).size());
                row.put("ALLNUM", skcTypeServiceImpl.getAllKnowNum((String) row.get("ID"), finalTypeids));
                row.put("NUM", skcTypeServiceImpl.getSkcTypeById((String) row.get("ID")).getKnownum());
                if (FarmParameter.getInstance().getStringParameter("farm2.config.business.type.num").equals("1")) {
                    row.put("NUM", row.get("ALLNUM"));
                }
            }
        });
        return userResult;
    }


    /**
     * 加载分类的所有路径节点ID
     *
     * @param id 分类id
     * @return
     */
    @PreAuthorize("@farmAction.has('wtype.query')")
    @PostMapping("/path")
    public FarmResponseResult getPath(@RequestBody IdDto id) {
        SkcType type = skcTypeServiceImpl.getSkcTypeById(id.getId());
        if (type != null) {
            List<String> pathids = FarmStringUtils.splitStringByLength(type.getTreecode(), 32);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, pathids);
        } else {
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, List.of());
        }

    }

    @PostMapping("/pathTitle")
    public FarmResponseResult getPathTitle(@RequestBody IdDto id) {
        String title = skcTypeServiceImpl.getParents(id.getId()).stream().map(SkcType::getName).collect(Collectors.joining("/"));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, "", title);
    }

    /**
     * 加载分类下的标签
     *
     * @param typeids 分类id
     * @return
     */
    @PreAuthorize("@farmAction.has('wtype.typetags')")
    @PostMapping("/typetags")
    public FarmResponseResult getPath(@RequestBody IdAndIdsDto typeids) {
        List<WebTagDto> tags = skcTypeServiceImpl.getTypeTags(typeids.getIds());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, tags);
    }

    /**
     * 加载分类下知识"实际使用"的标签（知识列表页标签云）。
     * <p>
     * 与 {@link #getPath(IdAndIdsDto)}（/typetags，分类预先绑定的标签字典）不同：
     * 本接口聚合 SKC_KNOW_TAG 中该分类知识真实挂载的标签，附带每个标签的知识数（knowNum），
     * 供前端按标签过滤分类知识。口径与 /searchKnows 列表一致：仅当前分类直接知识、不含子分类。
     * 无阅读权限时返回空列表（与 searchKnows 的静默策略一致）。
     *
     * @param typeId 分类id（IdDto.id）
     * @return List&lt;WebTagDto&gt;，按知识数降序
     */
    @PreAuthorize("@farmAction.has('wtype.knows')")
    @PostMapping("/knowTags")
    public FarmResponseResult knowTags(@RequestBody IdDto typeId) {
        List<WebTagDto> tags = new ArrayList<>();
        Set<String> readTypes = skcPermissionServiceImpl.getUserReadTypeids(FarmUserContextLoader.getCurrentUserKey(), true);
        if (typeId.getId() != null && readTypes.contains(typeId.getId())) {
            tags = skcTypeServiceImpl.getTypeKnowTags(typeId.getId());
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, tags);
    }

    @PreAuthorize("@farmAction.has('wtype.typetags')")
    @PostMapping("/types")
    public FarmResponseResult types(@RequestBody IdsDto typeids) {
        List<SkcType> types = skcTypeServiceImpl.getTypes(typeids.getIds());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, types);
    }

    @PostMapping("/userTypes")
    public FarmResponseResult userTypes(@RequestBody IdsDto typeids) {
        List<SkcType> types = skcTypeServiceImpl.getTypes(typeids.getIds());
        if (!FarmUserContextLoader.isLogin()) {
            types = new ArrayList<>();
        }
        Set<String> userTypeids = skcPermissionServiceImpl.getUserWriteTypeids(FarmUserContextLoader.getCurrentUserKey(), true);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, types.stream().filter(node -> userTypeids.contains(node.getId())).toList());
    }

    /**
     * 查询分类下的知识
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('wtype.knows')")
    @PostMapping("/searchKnows")
    public FarmResponseResult searchKnows(@RequestBody SearchTypeKnowDto query) {
        Set<String> readTypes = skcPermissionServiceImpl.getUserReadTypeids(FarmUserContextLoader.getCurrentUserKey(), true);
        DataResult result = new DataResult(List.of(), 0);
        if (readTypes.contains(query.getTypeid())) {
            result = webKnowSearchService.searchTypeKnows(query);
        }
        Map<String, Object> backData = new HashMap<>();
        SkcType type = skcTypeServiceImpl.getSkcTypeById(query.getTypeid());
        backData.put("knows", result);
        List<KnowTypeDto> knowTypes = webKnowTypeService.getSubtypeInfo(query.getTypeid(), true);
        for (KnowTypeDto typeDto : knowTypes) {
            //部分知识内容
            List<Map<String, Object>> knows = webSearchService.getTypeKnows(typeDto.getTypeId(), 5);
            typeDto.setKnows(knows);
        }
        backData.put("subTypes", knowTypes);
        backData.put("path", webKnowTypeService.getTypePath(query.getTypeid()));
        backData.put("type", type);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, backData);
    }

    /**
     * 查询分类下的知识(通过分类id获取，仅查当前分类)
     *
     * @return
     */
    @PostMapping("/loadKnowsByTypeId")
    public FarmResponseResult loadKnowsByTypeId(@RequestBody IdDto type) {
        Set<String> readTypes = skcPermissionServiceImpl.getUserReadTypeids(FarmUserContextLoader.getCurrentUserKey(), true);
        DataResult result = new DataResult(List.of(), 0);
        if (readTypes.contains(type.getId())) {
            SearchTypeKnowDto query = new SearchTypeKnowDto();
            query.setPage(type.getNum());
            query.setTypeid(type.getId());
            query.setPagesize(20);
            query.setSortModel("ETIME");
            result = webKnowSearchService.searchTypeKnows(query);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result.getData());
    }

    /**
     * 查询分类及其全部子分类（整棵子树）下的知识，按 ETIME 倒序统一分页。
     * 入参/出参与 {@link #loadKnowsByTypeId} 同构；父分类或某子分类无读权限时该分类不参与聚合。
     *
     * @return
     */
    @PostMapping("/loadTreeKnowsByTypeId")
    public FarmResponseResult loadTreeKnowsByTypeId(@RequestBody IdDto type) {
        Set<String> readTypes = skcPermissionServiceImpl.getUserReadTypeids(FarmUserContextLoader.getCurrentUserKey(), true);
        DataResult result = new DataResult(List.of(), 0);
        if (readTypes.contains(type.getId())) {
            SearchTypeKnowDto query = new SearchTypeKnowDto();
            query.setPage(type.getNum());
            query.setTypeid(type.getId());
            query.setPagesize(20);
            query.setSortModel("ETIME");
            result = webKnowSearchService.searchTreeTypeKnows(query, readTypes);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result.getData());
    }
}
