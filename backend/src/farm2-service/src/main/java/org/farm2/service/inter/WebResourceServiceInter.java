package org.farm2.service.inter;

import org.farm2.tools.web.domain.WebDoc;

public interface WebResourceServiceInter {
    /**
     * @param url
     * @param processKey
     * @param isOnlyContent 是否提取正文（不一定好使）
     * @return
     */
    public WebDoc downloadWebPage(String url, String processKey, Boolean isOnlyContent);

    /**
     * 解析Word文档(docx)为HTML
     * @param fileId 文件ID
     * @return WebDoc包含HTML内容
     */
    public WebDoc wordParseToHtml(String fileId);
}
