package org.farm2.skc.controller;

import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.dto.DoSortDto;
import org.farm2.base.elementplus.Icons;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.skc.domain.SkcType;
import org.farm2.skc.dto.SkcTypeDto;
import org.farm2.skc.enums.FarmPermAppModelEnum;
import org.farm2.skc.enums.FarmPermModelEnum;
import org.farm2.skc.service.SkcPermissionServiceInter;
import org.farm2.skc.service.SkcTypeServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.WhereInRule;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.dto.IdAndIdsDto;
import org.farm2.tools.db.ResultDataHandle;
import org.farm2.tools.web.dto.IdsSortDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 知识分类
 *
 * @author cbtg自动生成  2025-4-1 10:04:12
 */
@RestController
@RequestMapping("/api/skctype")
public class SkcTypeController {
    @Autowired
    private SkcTypeServiceInter skcTypeServiceImpl;
    @Autowired
    private SkcPermissionServiceInter skcPermissionServiceImpl;

    /**
     * [tree：树形结构使用]
     * 条件查询(树形结构)
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('skcType.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        dataQuery.setRuleAsSql("default", "and (NAME like ? or ID =?)", FarmDbLikeModel.ALL);
        if (!dataQuery.hasRules()) {
            dataQuery.addRule(new DBRule("PARENTID", "NONE", "="));
        }
        //当前用户对各分类的管理权标记（超管全部可管；普通用户按TYPE_MNG授权+子孙继承判定）
        boolean isSuperMng = skcPermissionServiceImpl.isCurrentUserTypeSuperMng();
        Set<String> mngTreecodes = isSuperMng ? Collections.emptySet() : skcPermissionServiceImpl.getCurrentUserMngTypeTreecodes(true);
        if (!isSuperMng) {
            //非超管：列表只展示可管理的分类（授权分类+子孙），在后端过滤以保证分页计数准确；树接口仍返回全量用于导航
            Set<String> mngTypeids = skcPermissionServiceImpl.getCurrentUserMngTypeids(true);
            if (mngTypeids.isEmpty()) {
                List<Map<String, Object>> emptyList = new ArrayList<>();
                return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new DataResult(emptyList, 0));
            }
            dataQuery.addRule(new WhereInRule("ID", mngTypeids));
        }
        DataResult result = skcTypeServiceImpl.searchSkcType(dataQuery);
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                row.put("isLeaf", skcTypeServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
                row.put("MNGABLE", isSuperMng || isTreecodeMngable((String) row.get("TREECODE"), mngTreecodes));
                row.put("TAGNUM", skcTypeServiceImpl.getTagsNum((String) row.get("ID")));
                row.put("PERMNUM1", skcPermissionServiceImpl.getPermNum((String) row.get("ID"), FarmPermAppModelEnum.TYPE, FarmPermModelEnum.KNOW_CREAT, true));
                row.put("PERMNUM2", skcPermissionServiceImpl.getPermNum((String) row.get("ID"), FarmPermAppModelEnum.TYPE, FarmPermModelEnum.KNOW_READ, true));
                row.put("PERMNUM3", skcPermissionServiceImpl.getPermNum((String) row.get("ID"), FarmPermAppModelEnum.TYPE, FarmPermModelEnum.FILE_VIEW, true));
                row.put("PERMNUM4", skcPermissionServiceImpl.getPermNum((String) row.get("ID"), FarmPermAppModelEnum.TYPE, FarmPermModelEnum.FILE_DOWNLOAD, true));
                row.put("PERMNUM5", skcPermissionServiceImpl.getPermNum((String) row.get("ID"), FarmPermAppModelEnum.TYPE, FarmPermModelEnum.KNOW_SHARE, true));
                row.put("PERMNUM6", skcPermissionServiceImpl.getPermNum((String) row.get("ID"), FarmPermAppModelEnum.TYPE, FarmPermModelEnum.TYPE_MNG, true));
            }
        });
        Farm2Events.builder(F2EObjectT.TYPE, "NONE", F2EActionT.REFRESH).emit();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }


    /**
     * [tree：树形结构使用]
     * 查询树
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('skcType.query')")
    @PostMapping("/tree")
    public FarmResponseResult treeload(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        dataQuery.setPageSizeAll();
        dataQuery.setPageSize(100);
        dataQuery.setRuleAsSql("default", "and (NAME like ?)", FarmDbLikeModel.ALL);
        //当前用户对各分类的管理权标记（超管全部可管；普通用户按TYPE_MNG授权+子孙继承判定）
        boolean isSuperMng = skcPermissionServiceImpl.isCurrentUserTypeSuperMng();
        Set<String> mngTreecodes = isSuperMng ? Collections.emptySet() : skcPermissionServiceImpl.getCurrentUserMngTypeTreecodes(true);
        Object parentid = dataQuery.getRuleValue("PARENTID");
        if (parentid == null || StringUtils.isBlank(parentid.toString())) {
            List<Map<String, Object>> list = new ArrayList<>();
            Map<String, Object> node = new HashMap<>();
            node.put("ID", "NONE");
            node.put("value", "NONE");
            node.put("icon", Icons.HomeFilled.getSvg());
            node.put("NAME", "知识分类");
            node.put("MNGABLE", isSuperMng);
            node.put("isLeaf", skcTypeServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", "NONE", "="))) <= 0);
            list.add(node);
            DataResult result = new DataResult(list, 1);
            result.runDataHandle(new ResultDataHandle() {
                @Override
                public void handle(Map<String, Object> row) {
                    String styleKey = (String) row.get("STYLEKEY");
                    if (StringUtils.isNotBlank(styleKey)) {
                        node.put("icon", Icons.StarFilled.getSvg());
                    }
                }
            });
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
        }
        DataResult result = skcTypeServiceImpl.searchSkcType(dataQuery);
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                row.put("isLeaf", skcTypeServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
                row.put("MNGABLE", isSuperMng || isTreecodeMngable((String) row.get("TREECODE"), mngTreecodes));
                row.put("value", row.get("ID"));
                String styleKey = (String) row.get("STYLEKEY");
                if (StringUtils.isNotBlank(styleKey)) {
                    row.put("icon", Icons.StarFilled.getSvg());
                }
            }
        });
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * treecode是否命中可管理分类（授权分类或其子孙）
     */
    private boolean isTreecodeMngable(String treecode, Set<String> mngTreecodes) {
        if (StringUtils.isBlank(treecode)) {
            return false;
        }
        for (String mngTreecode : mngTreecodes) {
            if (treecode.startsWith(mngTreecode)) {
                return true;
            }
        }
        return false;
    }


    /**
     * [tree：树形结构使用]
     * 移动节点结构
     *
     * @param paras
     * @return
     */
    @PreAuthorize("@farmAction.has('skcType.move')")
    @PostMapping("/move")
    public FarmResponseResult move(@RequestBody IdAndIdsDto paras) {
        //移动的源节点和目标父节点都需要管理权（目标为根时仅超管）
        for (String id : paras.getIds()) {
            skcPermissionServiceImpl.checkCurrentUserTypeMngPop(id);
        }
        skcPermissionServiceImpl.checkCurrentUserTypeMngPop(paras.getId());
        skcTypeServiceImpl.moveTreeNode(paras.getIds(), paras.getId());
        for (String id : paras.getIds()) {
            Farm2Events.builder(F2EObjectT.TYPE, id, F2EActionT.UPDATE).emit();
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }


    /**
     * 设置分类排序（向上或向下）
     *
     * @param sortDto
     * @return
     */
    @PreAuthorize("@farmAction.has('skcType.move')")
    @PostMapping("/doSort")
    public FarmResponseResult doSort(@RequestBody DoSortDto sortDto) {
        skcPermissionServiceImpl.checkCurrentUserTypeMngPop(sortDto.getId());
        skcTypeServiceImpl.doSort(sortDto.getId(), sortDto.getParentId(), sortDto.getSort());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }


    /**
     * [tree：树形结构使用]
     * 自动设置排序
     *
     * @param ids
     * @return
     */
    @PreAuthorize("@farmAction.has('skcType.autosort')")
    @PostMapping("/autosort")
    public FarmResponseResult autosort(@RequestBody List<String> ids) {
        for (String id : ids) {
            skcPermissionServiceImpl.checkCurrentUserTypeMngPop(id);
        }
        skcTypeServiceImpl.autoSort(ids);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }


    /**
     * 添加数据
     *
     * @param skcTypeDto
     * @return
     */
    @PreAuthorize("@farmAction.has('skcType.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody SkcTypeDto skcTypeDto) {
        //创建子分类需对父分类有管理权；创建根分类仅超管
        skcPermissionServiceImpl.checkCurrentUserTypeMngPop(skcTypeDto.getParentid());
        SkcType skcType = null;
        for (String name : skcTypeDto.getName().replace("，", ",").split(",")) {
            if (StringUtils.isNotBlank(name)) {
                skcTypeDto.setName(name.trim());
                skcType = skcTypeServiceImpl.insertSkcTypeEntity(FarmBeanUtils.copyProperties(skcTypeDto, new SkcType()));
                Farm2Events.builder(F2EObjectT.TYPE, skcType.getId(), F2EActionT.ADD).emit();
            }
        }

        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, skcType.getId());
    }

    /**
     * 修改数据
     *
     * @param id
     * @param skcTypeDto
     * @return
     */
    @PreAuthorize("@farmAction.has('skcType.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody SkcTypeDto skcTypeDto) {
        skcPermissionServiceImpl.checkCurrentUserTypeMngPop(id);
        //editSkcTypeEntity会写回parentid（相当于移动节点），父节点变化时校验新父节点的管理权
        SkcType existType = skcTypeServiceImpl.getSkcTypeById(id);
        if (existType != null && StringUtils.isNotBlank(skcTypeDto.getParentid())
                && !skcTypeDto.getParentid().equals(existType.getParentid())) {
            skcPermissionServiceImpl.checkCurrentUserTypeMngPop(skcTypeDto.getParentid());
        }
        skcTypeDto.setId(id);
        skcTypeServiceImpl.editSkcTypeEntity(FarmBeanUtils.copyProperties(skcTypeDto, new SkcType()));
        Farm2Events.builder(F2EObjectT.TYPE, skcTypeDto.getId(), F2EActionT.UPDATE).emit();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除数据
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('skcType.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        skcPermissionServiceImpl.checkCurrentUserTypeMngPop(id);
        skcTypeServiceImpl.delSkcType(id);
        Farm2Events.builder(F2EObjectT.TYPE, id, F2EActionT.DELETE).emit();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('skcType.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            skcPermissionServiceImpl.checkCurrentUserTypeMngPop(id);
            skcTypeServiceImpl.delSkcType(id);
            Farm2Events.builder(F2EObjectT.TYPE, id, F2EActionT.DELETE).emit();
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 数据浏览
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('skcType.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        SkcType skcType = skcTypeServiceImpl.getSkcTypeById(id);
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(skcType, new SkcTypeDto()));
    }
}
