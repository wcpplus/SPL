package org.farm2.service.controller;

import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.process.FarmProcessTypeEnum;
import org.farm2.base.process.FarmProcessUtils;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.service.inter.WebResourceServiceInter;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.tools.web.Farm2HttpUtils;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.domain.WebDoc;
import org.farm2.tools.web.dto.IdDto;
import org.farm2.tools.web.dto.UrlDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 知识
 *
 * @author cbtg自动生成  2025-2-4 12:13:51
 */
@RestController
@RequestMapping("/api/wordToHtml")
@Slf4j
public class WebImportWordController {
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;

    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;

    @Autowired
    private WebResourceServiceInter webResourceService;

    /**
     * 下载web页面
     *
     * @param fileid
     * @return
     */
    @PreAuthorize("@farmAction.has('wknow.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody IdDto fileid) {
        FarmProcessUtils.setProcess(fileid.getId(), FarmProcessTypeEnum.WEBPAGE_IMPORT_WORD, 1, "开始");
        if (StringUtils.isBlank(fileid.getId())) {
            FarmProcessUtils.setProcessEnd(fileid.getId(), FarmProcessTypeEnum.WEBPAGE_IMPORT_WORD, "请检查附件是否正确上传，是否有效的docx格式文件");
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "请检查附件是否正确上传，是否有效的docx格式文件", null);
        }
        WebDoc doc = webResourceService.wordParseToHtml(fileid.getId());
        FarmProcessUtils.setProcessEnd(fileid.getId(), FarmProcessTypeEnum.WEBPAGE_IMPORT_WORD, "完成");
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, doc);
    }
}
