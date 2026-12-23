package org.farm2.files.controller;

import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.elementplus.Icons;
import org.farm2.files.domain.ResourceDoc;
import org.farm2.files.dto.ResourceDocDto;
import org.farm2.files.service.ResourceDocServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.dto.IdAndIdsDto;
import org.farm2.tools.db.ResultDataHandle;
import org.farm2.tools.web.dto.IdDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 富文档
 *
 * @author cbtg自动生成  2026-1-23 15:12:38
 */
@RestController
@RequestMapping("/api/resourcedoc")
public class ResourceDocController {
    @Autowired
    private ResourceDocServiceInter resourceDocServiceImpl;

    /**
     * 条件查询
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('resourceDoc.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("ETIME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and (NAME like ?)", FarmDbLikeModel.ALL);
        DataResult result = resourceDocServiceImpl.searchResourceDoc(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    @PostMapping("/save")
    public FarmResponseResult save(@RequestBody ResourceDocDto doc) {
        ResourceDocDto dto = resourceDocServiceImpl.save(doc);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, dto);
    }

    @PostMapping("/htmlById")
    public FarmResponseResult htmlById(@RequestBody IdDto id) {
        String html = resourceDocServiceImpl.getHtmlById(id.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, "", html);
    }

    @PostMapping("/htmlByAppid")
    public FarmResponseResult htmlByAppid(@RequestBody IdDto AppId) {
        String html = resourceDocServiceImpl.getHtmlByAppId(AppId.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, "", html);
    }

    /**
     * 添加数据
     *
     * @param resourceDocDto
     * @return
     */
    @PreAuthorize("@farmAction.has('resourceDoc.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody ResourceDocDto resourceDocDto) {
        ResourceDoc resourceDoc = resourceDocServiceImpl.insertResourceDocEntity(FarmBeanUtils.copyProperties(resourceDocDto, new ResourceDoc()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, resourceDoc.getId());
    }

    /**
     * 修改数据
     *
     * @param id
     * @param resourceDocDto
     * @return
     */
    @PreAuthorize("@farmAction.has('resourceDoc.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody ResourceDocDto resourceDocDto) {
        resourceDocDto.setId(id);
        resourceDocServiceImpl.editResourceDocEntity(FarmBeanUtils.copyProperties(resourceDocDto, new ResourceDoc()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除数据
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('resourceDoc.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        resourceDocServiceImpl.delResourceDoc(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('resourceDoc.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            resourceDocServiceImpl.delResourceDoc(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 数据浏览
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('resourceDoc.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        String html = resourceDocServiceImpl.getHtmlById(id);
        ResourceDoc resourceDoc = resourceDocServiceImpl.getResourceDocById(id);
        ResourceDocDto dto = FarmBeanUtils.copyProperties(resourceDoc, new ResourceDocDto());
        dto.setHtml(html);
        return new FarmResponseResult(FarmResponseCode.SUCESS, dto);
    }


}
