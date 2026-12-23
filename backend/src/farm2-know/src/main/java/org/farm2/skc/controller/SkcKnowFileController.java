package org.farm2.skc.controller;

import org.farm2.skc.domain.SkcKnowFile;
import org.farm2.skc.dto.SkcKnowFileDto;
import org.farm2.skc.service.SkcKnowFileServiceInter;
import org.farm2.skc.service.SkcPermissionServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**知识附件 
 * @author cbtg自动生成  2025-2-4 12:19:26 
 */
@RestController
@RequestMapping("/api/skcknowfile")
public class SkcKnowFileController {
    @Autowired
    private SkcKnowFileServiceInter skcKnowFileServiceImpl;
    @Autowired
    private SkcPermissionServiceInter skcPermissionServiceImpl;

    /**
     * 条件查询
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('skcKnowFile.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("TYPE", DBSort.SORT_TYPE.ASC));
        dataQuery.setRuleAsSql("default", "and (FILEID like ?)", FarmDbLikeModel.ALL);
        DataResult result = skcKnowFileServiceImpl.searchSkcKnowFile(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }
    

    /**删除数据
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('skcKnowFile.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        checkFileKnowMngPop(id);
        skcKnowFileServiceImpl.delSkcKnowFile(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('skcKnowFile.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            checkFileKnowMngPop(id);
            skcKnowFileServiceImpl.delSkcKnowFile(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除附件前，校验当前用户对附件所属知识的管理权
     */
    private void checkFileKnowMngPop(String fileId) {
        SkcKnowFile knowFile = skcKnowFileServiceImpl.getSkcKnowFileById(fileId);
        if (knowFile != null) {
            skcPermissionServiceImpl.checkCurrentUserKnowMngPop(knowFile.getKnowid());
        }
    }

    /**数据浏览
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('skcKnowFile.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        SkcKnowFile skcKnowFile = skcKnowFileServiceImpl.getSkcKnowFileById(id);
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(skcKnowFile, new SkcKnowFileDto()));
    }
}
