package org.farm2.service.impl;

import org.farm2.aiflow.app.face.KnowAiContentFace;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.parameter.FarmParameterInter;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.skc.enums.KnowFileTypeEnum;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.tools.files.Farm2FileUtils;
import org.farm2.tools.web.Farm2HtmlUtils;
import org.farm2.wdap.convertor.filemode.impl.TextFileMode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.File;
import java.util.List;

/**
 * AI 提问背景组装服务：按知识ID在后台组装「知识正文 + 附件解析文本」。
 *
 * <p>替代旧方案「前端推送知识HTML + api/wknow/fileContent 查检索索引取附件文本」：
 * <ul>
 *   <li>附件文本直接读取 wdap 解析产物（text/text.txt），不依赖检索索引，
 *       避免「附件解析完成早于知识绑定导致索引缺失」时取不到内容；</li>
 *   <li>组装前校验当前用户的知识阅读权限；附件文本另需预览或下载权限；</li>
 * </ul>
 */
@Component
@Slf4j
public class WebKnowAiContentService implements KnowAiContentFace {

    /**
     * 默认最大字符数（约1.6万字符，适配32k上下文模型）
     */
    private static final int DEFAULT_MAX_CHARS = 16000;

    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private WebPermissionService webPermissionService;
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;
    @Autowired
    private FarmParameterInter farmParameter;

    /**
     * 组装知识的AI提问背景内容（正文优先，附件按序追加，超限截断）
     *
     * @param knowId 知识id
     * @return 组装后的纯文本内容（已按上限截断）
     */
    @Override
    public String getKnowContentForAi(String knowId) {
        return getKnowContentForAi(knowId, true);
    }

    /**
     * @param includeAttachments 调用方是否希望追加附件解析文本；最终仍会在本服务内部
     *                           再查一次 FILE_VIEW/FILE_DOWNLOAD，防止新调用方漏判或传错开关
     */
    public String getKnowContentForAi(String knowId, boolean includeAttachments) {
        // 先校验知识存在性（不存在时权限校验会误报"无阅读权限"），再校验阅读权限
        SkcKnow know = skcKnowServiceImpl.getSkcKnowById(knowId);
        if (know == null) {
            throw new RuntimeException("知识不存在：" + knowId);
        }
        // 阅读权限校验（无权限抛出异常，由调用方反馈给提问用户）
        webPermissionService.checkKnowPermissionByRead(knowId);
        boolean canReadAttachments = false;
        if (includeAttachments) {
            try {
                canReadAttachments = webPermissionService.canReadAttachments(knowId);
            } catch (RuntimeException e) {
                // 权限判定异常失败关闭：只返回正文，不读取附件。
                log.warn("AI 知识背景附件权限判定失败，本次不读取附件, knowId={}", knowId, e);
            }
        }
        int maxChars = getMaxChars();
        StringBuilder content = new StringBuilder();
        // 1.知识正文（去HTML标签）
        String knowText = Farm2HtmlUtils.getTextByHtml(skcKnowServiceImpl.getKnowText(know, true));
        if (StringUtils.isNotBlank(knowText)) {
            content.append(knowText.trim());
        }
        // 2.附件解析文本（直接读wdap解析产物，不依赖检索索引）；最终以服务内附件权限判定为准
        List<String> fileIds = canReadAttachments
                ? skcKnowServiceImpl.getKnowFiles(knowId, KnowFileTypeEnum.KNOW_FILE.getKey())
                : List.of();
        for (String fileId : fileIds) {
            if (content.length() >= maxChars) {
                break;
            }
            String fileText = getFileParsedText(fileId);
            if (StringUtils.isBlank(fileText)) {
                continue;
            }
            if (content.length() > 0) {
                content.append("\n\n");
            }
            content.append("【附件内容】\n").append(fileText.trim());
        }
        // 3.超限截断并提示（避免模型对残缺内容做"完整总结"的误判）
        if (content.length() > maxChars) {
            return content.substring(0, maxChars)
                    + "\n（知识内容过长已截断，以上为前" + maxChars + "字）";
        }
        return content.toString();
    }

    /**
     * 读取附件的wdap解析文本（图片、html附件跳过；未解析或解析失败返回null）
     */
    private String getFileParsedText(String fileId) {
        try {
            ResourceFile rFile = resourceFileServiceImpl.getResourceFileById(fileId, true);
            if (rFile == null || Farm2FileUtils.isImg(rFile.getExname()) || "html".equals(rFile.getExname())) {
                return null;
            }
            File textFile = new TextFileMode().getFile(rFile, resourceFileServiceImpl);
            if (!textFile.exists()) {
                return null;
            }
            String text = Farm2FileUtils.readText(textFile);
            if (StringUtils.isNotBlank(text) && StringUtils.isNotBlank(rFile.getTitle())) {
                return "《" + rFile.getTitle() + "》\n" + text;
            }
            return text;
        } catch (Exception e) {
            log.warn("读取附件解析文本失败,fileId:{} ,{}", fileId, e.getMessage());
            return null;
        }
    }

    /**
     * 读取配置的内容上限字符数，参数缺失或非法时回退默认值
     */
    private int getMaxChars() {
        try {
            Object val = farmParameter.getObjectParameter("farm2.config.data.ai.know.content.max");
            if (val != null) {
                int parsed = Integer.parseInt(val.toString().trim());
                if (parsed > 0) {
                    return parsed;
                }
            }
        } catch (Exception e) {
            log.warn("参数{}读取失败，使用默认值{} ,{}", "farm2.config.data.ai.know.content.max", DEFAULT_MAX_CHARS, e.getMessage());
        }
        return DEFAULT_MAX_CHARS;
    }
}
