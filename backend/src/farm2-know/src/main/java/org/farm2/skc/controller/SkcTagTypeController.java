package org.farm2.skc.controller;

import org.apache.commons.lang3.StringUtils;
import org.farm2.skc.domain.SkcTag;
import org.farm2.skc.dto.BindTagKnowTypeDto;
import org.farm2.skc.dto.SkcTagTypeDto;
import org.farm2.skc.dto.SkcTagTypeSortDto;
import org.farm2.skc.service.SkcKnowTagServiceInter;
import org.farm2.skc.service.SkcTagServiceInter;
import org.farm2.skc.service.SkcTagTypeServiceInter;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * 系统标签分类
 *
 * @author cbtg自动生成  2025-4-15 11:36:41
 */
@RestController
@RequestMapping("/api/skctagtype")
public class SkcTagTypeController {
    @Autowired
    private SkcTagTypeServiceInter skcTagTypeServiceImpl;
    @Autowired
    private SkcTagServiceInter skcTagServiceImpl;
    @Autowired
    private SkcKnowTagServiceInter skcKnowTagServiceImpl;
    /**
     * 添加子分类
     *
     * @param type
     * @return
     */
    @PreAuthorize("@farmAction.has('skcTagType.add')")
    @PostMapping("/add")
    public FarmResponseResult addType(@RequestBody SkcTagTypeDto type) {
        SkcTag tag = skcTagServiceImpl.getTagByNameOrKey(type.getTagkey());
        if (tag == null) {
            throw new RuntimeException("当前标签key不存在:" + type.getTagkey());
        }
        for (String name : type.getName().replace("，", ",").split(",")) {
            if (StringUtils.isNotBlank(name.trim())) {
                skcTagTypeServiceImpl.insertType(type.getParentid(), name, tag.getTagkey());
            }
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 修改分类
     *
     * @param type
     * @return
     */
    @PreAuthorize("@farmAction.has('skcTagType.edit')")
    @PostMapping("/edit")
    public FarmResponseResult editType(@RequestBody SkcTagTypeDto type) {
        skcTagTypeServiceImpl.editType(type.getParentid(), type.getName());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除分类
     *
     * @param type
     * @return
     */
    @PreAuthorize("@farmAction.has('skcTagType.del')")
    @PostMapping("/del")
    public FarmResponseResult delType(@RequestBody SkcTagTypeDto type) {
        skcTagTypeServiceImpl.delType(type.getParentid());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 修改分类排序
     *
     * @param sort
     * @return
     */
    @PreAuthorize("@farmAction.has('skcTagType.sort')")
    @PostMapping("/sort")
    public FarmResponseResult sortType(@RequestBody SkcTagTypeSortDto sort) {
        SkcTag tag = skcTagServiceImpl.getTagByNameOrKey(sort.getTagKey());
        if (tag == null) {
            throw new RuntimeException("当前系统标签不存在：" + sort.getTagKey());
        }
        skcTagTypeServiceImpl.sortType(sort.getId(), sort.getIsUpSort(), tag.getTagkey());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 为知识绑定标签分类
     *
     * @param bindinfo
     * @return
     */
    @PreAuthorize("@farmAction.has('skcTagType.bind')")
    @PostMapping("/bindtype")
    public FarmResponseResult bindKnowType(@RequestBody BindTagKnowTypeDto bindinfo) {
        // id1: typeId, id2: knowId
        SkcTag tag = skcTagServiceImpl.getTagByNameOrKey(bindinfo.getTagkey());
        if (tag == null) {
            throw new RuntimeException("当前系统标签不存在：" + bindinfo.getTagkey());
        }
        skcKnowTagServiceImpl.bindKnowType(bindinfo.getKnowid(), bindinfo.getTypeid(), tag.getTagkey());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

}
