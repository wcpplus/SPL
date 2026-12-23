package org.farm2.wdap.controller;

import jakarta.validation.Valid;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.wdap.domain.WdapFlowLink;
import org.farm2.wdap.dto.WdapFlowLinkDto;
import org.farm2.wdap.service.WdapFlowLinkServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**流程连线 
 * @author cbtg自动生成  2025-1-21 22:42:51 
 */
@RestController
@RequestMapping("/api/wdapflowlink")
public class WdapFlowLinkController {
    @Autowired
    private WdapFlowLinkServiceInter wdapFlowLinkServiceImpl;

    /**
     * 条件查询
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('wdapFlowLink.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("ETIME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and (NAME like ?)", FarmDbLikeModel.ALL);
        DataResult result = wdapFlowLinkServiceImpl.searchWdapFlowLink(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }
    
    /**
     * 添加数据
     *
     * @param wdapFlowLinkDto
     * @return
     */
    @PreAuthorize("@farmAction.has('wdapFlowLink.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody WdapFlowLinkDto wdapFlowLinkDto) {
        WdapFlowLink wdapFlowLink = wdapFlowLinkServiceImpl.insertWdapFlowLinkEntity(FarmBeanUtils.copyProperties(wdapFlowLinkDto, new WdapFlowLink()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, wdapFlowLink.getId());
    }

    /**修改数据
     * @param id
     * @param wdapFlowLinkDto
     * @return
     */
    @PreAuthorize("@farmAction.has('wdapFlowLink.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody WdapFlowLinkDto wdapFlowLinkDto) {
        wdapFlowLinkDto.setId(id);
        wdapFlowLinkServiceImpl.editWdapFlowLinkEntity(FarmBeanUtils.copyProperties(wdapFlowLinkDto, new WdapFlowLink()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**删除数据
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('wdapFlowLink.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        wdapFlowLinkServiceImpl.delWdapFlowLink(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('wdapFlowLink.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            wdapFlowLinkServiceImpl.delWdapFlowLink(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**数据浏览
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('wdapFlowLink.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        WdapFlowLink wdapFlowLink = wdapFlowLinkServiceImpl.getWdapFlowLinkById(id);
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(wdapFlowLink, new WdapFlowLinkDto()));
    }
}
