package org.farm2.wdap.convertor.impl;

import com.farm2.llm.client.inter.Farm2LlmClientInter;
import com.farm2.llm.client.msg.AiTextPrompt;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.process.FarmProcessTypeEnum;
import org.farm2.base.process.FarmProcessUtils;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.llm.enums.LlmCommandModelEnum;
import org.farm2.llm.enums.LlmFuncKeyEnum;
import org.farm2.llm.utils.AiSyncMsgHandle;
import org.farm2.llm.utils.AiSyncUtils;
import org.farm2.tools.files.Farm2FileUtils;
import org.farm2.tools.files.Farm2ImgUtils;
import org.farm2.wdap.convertor.filemode.impl.ResourceFileMode;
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

@Slf4j
public class ImageAIConvertor implements FileConvertorInter {
    static {
        //注册转换器实现类
        ConvertUtils.registImpl(ImageAIConvertor.class);
    }

    @Override
    public List<ConvertorParam> getParams() {
        List<ConvertorParam> paras = new ArrayList<>();
        paras.add(new ConvertorParam("CLIENTID", "图片解析客户端ClientId", "AI模型客户端" + LlmFuncKeyEnum.IMG_U.name() + "的ClientId", "AUTO"));
        paras.add(new ConvertorParam("PROMPTS", "送入模型的提示词", "", "解析图片"));
        return paras;
    }

    @Override
    public String getTitle() {
        return "AI解析单个图片";
    }

    @Override
    public String getNote() {
        return "通过AI从图片中提取或总结得到文本";
    }

    @Override
    public ConvertResult runConvert(ResourceFile resourcefile, FileModel filemodel, WdapConvertor convertor, Map<String, ConvertorParam> params, Map<String, Object> flowContext, ResourceFileServiceInter resourceFileServiceImpl) {
        File imgFile = filemodel.getFile(resourcefile, resourceFileServiceImpl);
        FarmProcessUtils.setProcess(resourcefile.getId(), FarmProcessTypeEnum.CONVERT_EXFILE, getTitle() + "...");
        InputStream inputStream = null;
        //----------------------------------------------------
        try {
            TextFileMode textFileMode = new TextFileMode();
            File toFile = textFileMode.getFile(resourcefile, resourceFileServiceImpl);
            //获取模型
            Farm2LlmClientInter client = getTalkClient(params.get("CLIENTID").getValue());
            if (client == null) {
                //静默降级：未配置 IMG_U 客户端已在 OcrByLlmUtils.resolveImgClient 内收敛为 null 且不打日志；
                //真正的获取异常由 OcrByLlmUtils 自行打 warn（含 clientId/err），此处不再重复打。
                return new ConvertResult(true);
            }
            AiTextPrompt sendMsg = new AiTextPrompt(params.get("PROMPTS").getValue(), "你是一个图片解析器，负责提取图片信息", LlmCommandModelEnum.NONE);
            if (resourcefile.getExname().trim().toUpperCase().equals("GIF")) {
                inputStream = Farm2ImgUtils.convertToSafeJpgStream(imgFile);
            } else {
                inputStream = new FileInputStream(imgFile);
            }
            sendMsg.setFileInputStream(inputStream);
            String text =
                    AiSyncUtils.sendMsgSync(client, sendMsg
                            , 120, new AiSyncMsgHandle() {
                                @Override
                                public void handle(String msg) {
                                    log.info(msg);
                                }
                            });
            if (StringUtils.isBlank(text)) {
                throw new RuntimeException("AI返回结果为空，未能提取图片内容");
            }
            Farm2FileUtils.writeToFile(text, toFile);
            //-----------------------------------------------------
            ConvertResult result = new ConvertResult(true);
            result.addFileModel(new TextFileMode().getKey());
            // 不需要使用 setProcessEnd 外部会处理
            FarmProcessUtils.setProcess(resourcefile.getId(), FarmProcessTypeEnum.CONVERT_EXFILE, "解析完成");
            return result;
        } catch (Exception e) {
            log.error("AI图片转换失败，文件ID: {}, 错误: {}", resourcefile.getId(), e.getMessage(), e);
            FarmProcessUtils.setProcess(resourcefile.getId(), FarmProcessTypeEnum.CONVERT_EXFILE, "转换失败: " + e.getMessage());
            return new ConvertResult(false);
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

    public static Farm2LlmClientInter getTalkClient(String llmClientId) {
        // 统一走 OcrByLlmUtils.resolveImgClient——它对"AUTO 但缺配置"、"Bean 层异常"、
        // "指定 id 但获取失败"都收敛为返回 null（+ warn 日志）。本方法保持既有调用契约：
        // 返回值可能为 null，由调用方决定"静默降级"还是"抛异常"（当前调用点是前者）。
        return OcrByLlmUtils.resolveImgClient(llmClientId);
    }

    @Override
    public List<FileModel> getSourceFileModel() {
        return List.of(new ResourceFileMode());
    }

    @Override
    public FileModel getTargetFileModel() {
        return new TextFileMode();
    }

    @Override
    public void valideParams(List<ConvertorParam> params) {

    }
}
