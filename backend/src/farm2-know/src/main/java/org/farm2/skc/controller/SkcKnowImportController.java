package org.farm2.skc.controller;

import jakarta.validation.Valid;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.skc.dto.SkcKnowDto;
import org.farm2.skc.service.SkcKnowFileServiceInter;
import org.farm2.skc.service.SkcKnowImportServiceInter;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.skc.service.SkcKnowVersionServiceInter;
import org.farm2.skc.service.SkcPermissionServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.ResultDataHandle;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 知识 导入
 *
 * @author cbtg自动生成  2025-2-4 12:13:51
 */
@RestController
@RequestMapping("/api/knowImport")
public class SkcKnowImportController {
    @Autowired
    private SkcKnowImportServiceInter skcKnowImportServiceImpl;
    @Autowired
    private SkcPermissionServiceInter skcPermissionServiceImpl;

    /**
     * 获得导入目录
     *
     * @return
     */
    @PreAuthorize("@farmAction.has('knowImport.info')")
    @PostMapping("/info")
    public FarmResponseResult info() {
        Path path = skcKnowImportServiceImpl.getKnowImportPath();
        Map<String, String> dic = new HashMap<>();
        dic.put("path", path.toString());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, dic);
    }


    /**
     * 开始扫描导入文件
     *
     * @return
     */
    @PreAuthorize("@farmAction.has('knowImport.filesscan')")
    @PostMapping("/filesScan")
    public FarmResponseResult filesScan() {
        checkSuperMng();
        String key = skcKnowImportServiceImpl.startScanImportFiles();
        Map<String, String> dic = new HashMap<>();
        dic.put("key", key);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, dic);
    }

    /**
     * 开始导入文件
     *
     * @return
     */
    @PreAuthorize("@farmAction.has('knowImport.doimport')")
    @PostMapping("/doimport")
    public FarmResponseResult doimport() {
        checkSuperMng();
        String key = skcKnowImportServiceImpl.startImportFiles();
        Map<String, String> dic = new HashMap<>();
        dic.put("key", key);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, dic);
    }

    /**
     * 知识批量导入是系统级批量操作（扫描服务器目录批量建知识），不归属单一分类，仅超级管理员可执行
     */
    private void checkSuperMng() {
        if (!skcPermissionServiceImpl.isCurrentUserTypeSuperMng()) {
            throw new RuntimeException("知识批量导入为系统级操作，仅超级管理员可执行");
        }
    }

}
