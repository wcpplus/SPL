package org.farm2.wdap.convertor.impl;

import com.farm2.llm.client.inter.Farm2LlmClientInter;
import com.farm2.llm.client.msg.AiTextPrompt;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.process.FarmProcessTypeEnum;
import org.farm2.base.process.FarmProcessUtils;
import org.farm2.base.validation.Farm2ValidUtils;
import org.farm2.base.validation.ValidType;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.llm.enums.LlmCommandModelEnum;
import org.farm2.llm.enums.LlmFuncKeyEnum;
import org.farm2.llm.utils.AiSyncMsgHandle;
import org.farm2.llm.utils.AiSyncUtils;
import org.farm2.tools.files.Farm2FileUtils;
import org.farm2.wdap.convertor.filemode.impl.ImgsFileMode;
import org.farm2.wdap.convertor.filemode.impl.TextFileMode;
import org.farm2.wdap.convertor.filemode.inter.FileModel;
import org.farm2.wdap.convertor.inter.FileConvertorInter;
import org.farm2.wdap.convertor.utils.ConvertResult;
import org.farm2.wdap.convertor.utils.ConvertUtils;
import org.farm2.wdap.convertor.utils.ConvertorParam;
import org.farm2.wdap.domain.WdapConvertor;
import org.farm2.wdap.utils.OcrByLlmUtils;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * AI解析图片册：面向PDF转换流程，
 * 从"PDF转图片"产出的图片册（ImgsFileMode）中依次取出每张图片，
 * 逐张经AI视觉模型提取文字，汇总后存回附件文本（TextFileMode）。
 * 单页失败不中断，失败页占比超过阈值（参数FAILRATE，默认30%）时整体转换失败；
 * 最多提取页数由参数MAXNUM控制（默认20页）。
 * 在流程中排在"PDF文件转文本"等文本转换器之后时，
 * 若附件文本已有足够内容（参数TEXTMIN，默认50字）则跳过AI提取（文本型PDF无需烧token）。
 */
@Slf4j
public class ImagesAIConvertor implements FileConvertorInter {
    /**
     * 默认允许的单页失败占比上限（%），超过则整体失败
     */
    private static final int DEFAULT_MAX_FAIL_RATE = 30;
    /**
     * 默认最多提取页数
     */
    private static final int DEFAULT_MAX_NUM = 20;
    /**
     * 默认跳过阈值：附件文本最少字符数（0表示不跳过）
     */
    private static final int DEFAULT_TEXT_MIN = 50;

    static {
        //注册转换器实现类
        ConvertUtils.registImpl(ImagesAIConvertor.class);
    }

    @Override
    public List<ConvertorParam> getParams() {
        List<ConvertorParam> paras = new ArrayList<>();
        paras.add(new ConvertorParam("CLIENTID", "图片解析客户端ClientId", "AI模型客户端" + LlmFuncKeyEnum.IMG_U.name() + "的ClientId", "AUTO"));
        paras.add(new ConvertorParam("PROMPTS", "送入模型的提示词", "", "提取图片中文字"));
        paras.add(new ConvertorParam("FAILRATE", "失败页占比上限(%)", "单页解析失败占比超过该百分比时整体转换失败，默认30", String.valueOf(DEFAULT_MAX_FAIL_RATE), ConvertorParam.TYPE_NUMBER));
        paras.add(new ConvertorParam("MAXNUM", "最多提取页数", "图片册页数超过该值时只提取前N页，默认20", String.valueOf(DEFAULT_MAX_NUM), ConvertorParam.TYPE_NUMBER));
        paras.add(new ConvertorParam("TEXTMIN", "跳过阈值：附件文本最少字符数", "排在文本转换器之后时，附件文本字符数达到该值则跳过AI提取；0表示不跳过，默认50", String.valueOf(DEFAULT_TEXT_MIN), ConvertorParam.TYPE_NUMBER));
        return paras;
    }

    @Override
    public String getTitle() {
        return "AI解析图片册";
    }

    @Override
    public String getNote() {
        return "从PDF转换出的图片册中依次取出图片，经AI生成文本并存回附件文本";
    }

    @Override
    public ConvertResult runConvert(ResourceFile resourcefile, FileModel filemodel, WdapConvertor convertor, Map<String, ConvertorParam> params, Map<String, Object> flowContext, ResourceFileServiceInter resourceFileServiceImpl) {
        FarmProcessUtils.setProcess(resourcefile.getId(), FarmProcessTypeEnum.CONVERT_EXFILE, getTitle() + "...");
        try {
            // 跳过判断：排在"PDF文件转文本"等文本转换器之后时，附件文本已有足够内容则无需AI提取
            int textMin = getIntParam(params, "TEXTMIN", DEFAULT_TEXT_MIN);
            if (textMin > 0) {
                String existText = readExistText(resourcefile, resourceFileServiceImpl);
                int existLen = existText == null ? 0 : existText.trim().length();
                if (existLen >= textMin) {
                    String note = "附件文本已有内容(" + existLen + "字≥" + textMin + ")，跳过AI解析";
                    log.info("AI解析图片册跳过，文件ID: {}, 原因: {}", resourcefile.getId(), note);
                    FarmProcessUtils.setProcess(resourcefile.getId(), FarmProcessTypeEnum.CONVERT_EXFILE, note);
                    ConvertResult result = new ConvertResult(true);
                    // 写入任务转换日志（引擎记"执行成功"时拼上该说明）
                    result.setNote(note);
                    return result;
                }
            }
            // 取出图片册（按页序排好的分页图片）
            List<File> imgFiles = filemodel.getFiles(resourcefile, resourceFileServiceImpl);
            if (imgFiles == null || imgFiles.isEmpty()) {
                String note = "图片册为空，请先执行PDF转图片";
                log.warn("AI解析图片册拦截，文件ID: {}, 原因: {}", resourcefile.getId(), note);
                FarmProcessUtils.setProcess(resourcefile.getId(), FarmProcessTypeEnum.CONVERT_EXFILE, "转换失败: " + note);
                return new ConvertResult(false);
            }
            //获取模型
            Farm2LlmClientInter client = getTalkClient(params.get("CLIENTID").getValue());
            if (client == null) {
                //静默降级：未配置 IMG_U 客户端已在 OcrByLlmUtils.resolveImgClient 内收敛为 null 且不打日志；
                //真正的获取异常由 OcrByLlmUtils 自行打 warn（含 clientId/err），此处不再重复打。
                return new ConvertResult(true);
            }
            // 逐页解析（受最多提取页数限制）
            int maxFailRate = getIntParam(params, "FAILRATE", DEFAULT_MAX_FAIL_RATE);
            int maxNum = getIntParam(params, "MAXNUM", DEFAULT_MAX_NUM);
            int total = Math.min(imgFiles.size(), maxNum);
            int skipCount = imgFiles.size() - total;
            int failCount = 0;
            StringBuilder allText = new StringBuilder();
            for (int i = 0; i < total; i++) {
                int pageNo = i + 1;
                FarmProcessUtils.setProcess(resourcefile.getId(), FarmProcessTypeEnum.CONVERT_EXFILE,
                        getTitle() + " (" + pageNo + "/" + total + ")...");
                String pageText = parseOnePage(client, imgFiles.get(i), params.get("PROMPTS").getValue(),
                        resourcefile.getId(), pageNo);
                if (pageText == null) {
                    failCount++;
                    allText.append("【第").append(pageNo).append("页】（本页解析失败）\n\n");
                } else {
                    allText.append("【第").append(pageNo).append("页】\n").append(pageText).append("\n\n");
                }
            }
            // 失败页占比超过阈值则整体失败
            if (failCount > 0 && failCount * 100 / total > maxFailRate) {
                String note = "失败页占比超过" + maxFailRate + "%（" + failCount + "/" + total + "页解析失败）";
                log.error("AI解析图片册失败，文件ID: {}, 原因: {}", resourcefile.getId(), note);
                FarmProcessUtils.setProcess(resourcefile.getId(), FarmProcessTypeEnum.CONVERT_EXFILE, "转换失败: " + note);
                return new ConvertResult(false);
            }
            // 图片册页数超过最多提取页数时，在文末标注截断信息
            if (skipCount > 0) {
                allText.append("（图片册共").append(imgFiles.size()).append("页，仅提取前").append(total).append("页）\n");
            }
            if (StringUtils.isBlank(allText)) {
                throw new RuntimeException("AI返回结果为空，未能提取图片册内容");
            }
            // 汇总写回附件文本
            File toFile = new TextFileMode().getFile(resourcefile, resourceFileServiceImpl);
            Farm2FileUtils.writeToFile(allText.toString(), toFile);
            //-----------------------------------------------------
            ConvertResult result = new ConvertResult(true);
            result.addFileModel(new TextFileMode().getKey());
            // 不需要使用 setProcessEnd 外部会处理
            String doneNote = failCount > 0 ? "解析完成（" + failCount + "/" + total + "页失败）" : "解析完成";
            FarmProcessUtils.setProcess(resourcefile.getId(), FarmProcessTypeEnum.CONVERT_EXFILE, doneNote);
            return result;
        } catch (Exception e) {
            log.error("AI解析图片册失败，文件ID: {}, 错误: {}", resourcefile.getId(), e.getMessage(), e);
            FarmProcessUtils.setProcess(resourcefile.getId(), FarmProcessTypeEnum.CONVERT_EXFILE, "转换失败: " + e.getMessage());
            return new ConvertResult(false);
        }
    }

    /**
     * 解析单页图片，失败时返回 null（不中断整体流程）
     *
     * @param client    图片理解模型客户端
     * @param imgFile   分页图片文件
     * @param prompts   提示词
     * @param fileId    附件ID（用于日志）
     * @param pageNo    页码（用于日志）
     * @return 提取的文本，失败返回 null
     */
    private String parseOnePage(Farm2LlmClientInter client, File imgFile, String prompts, String fileId, int pageNo) {
        InputStream inputStream = null;
        try {
            AiTextPrompt sendMsg = new AiTextPrompt(prompts, "你是一个图片解析器，负责提取图片信息", LlmCommandModelEnum.NONE);
            inputStream = new FileInputStream(imgFile);
            sendMsg.setFileInputStream(inputStream);
            String text = AiSyncUtils.sendMsgSync(client, sendMsg, 120, new AiSyncMsgHandle() {
                @Override
                public void handle(String msg) {
                    log.info(msg);
                }
            });
            if (StringUtils.isBlank(text)) {
                log.warn("AI解析图片册单页结果为空，文件ID: {}, 页码: {}", fileId, pageNo);
                return null;
            }
            return text;
        } catch (Exception e) {
            log.error("AI解析图片册单页失败，文件ID: {}, 页码: {}, 错误: {}", fileId, pageNo, e.getMessage(), e);
            return null;
        } finally {
            if (inputStream != null) {
                try {
                    inputStream.close();
                } catch (IOException e) {
                    log.warn("关闭文件流失败: {}", e.getMessage());
                }
            }
        }
    }

    /**
     * 读取附件文本（text.txt）现有内容；不存在/为空/读取失败均按无文本处理（返回 null）
     */
    private static String readExistText(ResourceFile resourcefile, ResourceFileServiceInter resourceFileServiceImpl) {
        try {
            File textFile = new TextFileMode().getFile(resourcefile, resourceFileServiceImpl);
            if (!textFile.exists() || textFile.length() == 0) {
                return null;
            }
            return Farm2FileUtils.readText(textFile);
        } catch (Exception e) {
            log.warn("读取附件文本失败，按无文本处理，文件ID: {}, 错误: {}", resourcefile.getId(), e.getMessage());
            return null;
        }
    }

    /**
     * 解析整型参数，缺省/非法时回退默认值
     */
    private static int getIntParam(Map<String, ConvertorParam> params, String field, int defaultValue) {
        ConvertorParam param = params.get(field);
        if (param == null || StringUtils.isBlank(param.getValue())) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(param.getValue().trim());
        } catch (NumberFormatException e) {
            log.warn("转换器参数{}的值\"{}\"不是合法数字，使用默认值{}", field, param.getValue(), defaultValue);
            return defaultValue;
        }
    }

    public static Farm2LlmClientInter getTalkClient(String llmClientId) {
        // 统一走 OcrByLlmUtils.resolveImgClient——它对"AUTO 但缺配置"、"Bean 层异常"、
        // "指定 id 但获取失败"都收敛为返回 null（+ warn 日志）。本方法保持既有调用契约：
        // 返回值可能为 null，由调用方决定"静默降级"还是"抛异常"（当前调用点是前者）。
        return OcrByLlmUtils.resolveImgClient(llmClientId);
    }

    @Override
    public List<FileModel> getSourceFileModel() {
        return List.of(new ImgsFileMode());
    }

    @Override
    public FileModel getTargetFileModel() {
        return new TextFileMode();
    }

    @Override
    public void valideParams(List<ConvertorParam> params) {
        for (ConvertorParam param : params) {
            if ("FAILRATE".equals(param.getField()) || "MAXNUM".equals(param.getField())) {
                // 两个数值参数都必须是正整数
                Farm2ValidUtils.valid(param.getValue(), ValidType.pInteger, false, true, param.getTitle());
            }
            if ("FAILRATE".equals(param.getField())) {
                int rate = Integer.parseInt(param.getValue().trim());
                if (rate > 100) {
                    throw new IllegalArgumentException(param.getTitle() + "不能大于100");
                }
            }
            if ("TEXTMIN".equals(param.getField())) {
                // 允许填0（表示不跳过），因此不用正整数校验，单独按"不小于0的整数"校验
                String value = param.getValue() == null ? "" : param.getValue().trim();
                if (!value.matches("\\d+")) {
                    throw new IllegalArgumentException(param.getTitle() + "必须为不小于0的整数");
                }
            }
        }
    }
}
