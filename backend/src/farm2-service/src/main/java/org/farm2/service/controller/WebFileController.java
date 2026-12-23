package org.farm2.service.controller;

import com.farm2.llm.client.inter.Farm2LlmClientInter;
import com.farm2.llm.client.msg.AiTextPrompt;
import org.farm2.llm.enums.LlmCommandModelEnum;
import org.farm2.llm.utils.AiSyncMsgHandle;
import org.farm2.llm.utils.AiSyncUtils;
import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.service.dto.FileViewInfoDto;
import org.farm2.service.dto.ImgTextDto;
import org.farm2.tools.files.Farm2FileUtils;
import org.farm2.tools.json.FarmJsons;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.skc.dto.SkcKnowDto;
import org.farm2.skc.dto.web.WebKnowDto;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.files.Farm2ImgUtils;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.dto.IdAndIdDto;
import org.farm2.tools.web.dto.IdDto;
import org.farm2.wdap.convertor.filemode.impl.ImgsFileMode;
import org.farm2.wdap.convertor.filemode.impl.PageTextFileMode;
import org.farm2.wdap.domain.WdapExtendFile;
import org.farm2.wdap.domain.WdapTask;
import org.farm2.wdap.service.WdapExtendFileServiceInter;
import org.farm2.wdap.service.WdapTaskServiceInter;
import org.farm2.wdap.utils.FileModelUtils;
import org.farm2.wdap.utils.OcrByLlmUtils;
import org.farm2.wdap.utils.WdapTaskStateEnum;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 知识附件
 *
 * @author cbtg自动生成  2025-2-4 12:13:51
 */
@RestController
@RequestMapping("/api/wfile")
public class WebFileController {
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private WdapExtendFileServiceInter wdapExtendFileServiceImpl;
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;
    @Autowired
    private WdapTaskServiceInter wdapTaskServiceImpl;

    /** 为附件绑定/清除预览替身（附件运维；入参与环校验见 service 实现） */
    @PreAuthorize("@farmAction.has('resourceFile.update.state')")
    @PostMapping("/bindViewFile")
    public FarmResponseResult bindViewFile(@RequestBody IdAndIdDto ids) {
        resourceFileServiceImpl.bindViewFile(ids.getId1(), ids.getId2());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    @PostMapping("/imgText")
    public FarmResponseResult imgText(@RequestBody ImgTextDto param) {
        //获得图片的描述文件
        //通过附件id获得图片的描述文件，在通过wdap的ImageAIConvertor生成的图片的扩展文件中
        try {
            Map<String, Object> result = new HashMap<>();

            // 图片册（PPT/PDF 预览转出的分页图片）：单页不是 ResourceFile，
            // 用 extendFileId + page 读取该页预提取文本（PAGE_TEXT，与"复制第N页文字"同源）。
            if (StringUtils.isNotBlank(param.getExtendFileId())) {
                WdapExtendFile imgsExtend = wdapExtendFileServiceImpl.getWdapExtendFileById(param.getExtendFileId());
                if (imgsExtend == null) {
                    return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
                }
                ResourceFile rfile = resourceFileServiceImpl.getResourceFileById(imgsExtend.getFileid(), true);
                String fileName = rfile == null ? "" : rfile.getTitle();
                int page = param.getPage() == null ? 1 : param.getPage();
                String text = readAlbumPageText(imgsExtend.getFileid(), page);
                result.put("fileId", param.getExtendFileId());
                result.put("fileName", fileName + "(第" + page + "页)");
                result.put("text", text);
                result.put("hasText", text != null && !text.trim().isEmpty());
                return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
            }

            ResourceFile rfile = resourceFileServiceImpl.getResourceFileById(param.getId(), true);
            if (rfile == null) {
                //"文件不存在"
                return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
            }
            String text = wdapExtendFileServiceImpl.getFileText(param.getId());
            result.put("fileId", param.getId());
            result.put("fileName", rfile.getTitle());
            result.put("text", text);
            result.put("hasText", text != null && !text.trim().isEmpty());
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
        } catch (Exception e) {
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "获取图片文本失败: " + e.getMessage(), null);
        }

    }

    /**
     * 实时调用多模态大模型从图片中提取文本。
     *
     * <p>与 {@link #imgText(ImgTextDto)} 的区别：imgText 只读取由 wdap 的 ImageAIConvertor
     * 预先解析并落盘的扩展文本（可能为空或过期）；本接口每次都实时请求 {@code IMG_U}
     * 视觉模型（通义千问 VL / Ollama 等），由前端"提取文字"按钮触发，用户可随时重新识别。</p>
     *
     * <p>入参为 {@link ImgTextDto}：普通图片传 id，图片册传 extendFileId + page；
     * 当前固定按 AUTO 自动选择已配置的 IMG_U 客户端。未配置视觉模型时返回错误提示。</p>
     */
    @PostMapping("/imgTextLlm")
    public FarmResponseResult imgTextLlm(@RequestBody ImgTextDto param) {
        try {
            Map<String, Object> result = new HashMap<>();

            // 解析目标图片：图片册走 extendFileId+page 取磁盘分页图片，普通图片走 id 取 ResourceFile。
            ResourceFile rfile;
            File imgFile;
            String fileIdLabel;
            String fileName;
            String exname;
            if (StringUtils.isNotBlank(param.getExtendFileId())) {
                WdapExtendFile imgsExtend = wdapExtendFileServiceImpl.getWdapExtendFileById(param.getExtendFileId());
                if (imgsExtend == null) {
                    return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "图片册不存在", null);
                }
                rfile = resourceFileServiceImpl.getResourceFileById(imgsExtend.getFileid(), true);
                if (rfile == null) {
                    return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "文件不存在", null);
                }
                int page = param.getPage() == null ? 1 : param.getPage();
                imgFile = resolveAlbumPageFile(imgsExtend, rfile, page);
                if (imgFile == null || !imgFile.exists()) {
                    return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "图片册第" + page + "页不存在", null);
                }
                fileIdLabel = param.getExtendFileId();
                fileName = rfile.getTitle() + "(第" + page + "页)";
                // 图片册固定为 png（PdfToImgConvertor 输出 image-XXXX.png）
                exname = "png";
                result.put("fileId", fileIdLabel);
                result.put("fileName", fileName);
            } else {
                rfile = resourceFileServiceImpl.getResourceFileById(param.getId(), true);
                if (rfile == null) {
                    return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "文件不存在", null);
                }
                imgFile = resourceFileServiceImpl.getFile(rfile);
                fileIdLabel = param.getId();
                fileName = rfile.getTitle();
                exname = rfile.getExname();
                result.put("fileId", fileIdLabel);
                result.put("fileName", fileName);
            }

            // 获取已配置的视觉模型客户端（AUTO 自动选择 IMG_U）；未配置时 client 为 null
            Farm2LlmClientInter client = OcrByLlmUtils.resolveImgClient("AUTO");
            if (client == null) {
                return FarmResponseResult.getInstance(FarmResponseCode.ERROR,
                        "未配置图像理解模型（IMG_U），无法提取文字", result);
            }

            // 读取图片文件；GIF 等动态图先转成安全的 JPG 单帧再送模型（与 ImageAIConvertor 保持一致）
            InputStream inputStream;
            if ("GIF".equalsIgnoreCase(exname == null ? "" : exname.trim())) {
                inputStream = Farm2ImgUtils.convertToSafeJpgStream(imgFile);
            } else {
                inputStream = new FileInputStream(imgFile);
            }

            String text;
            try {
                AiTextPrompt sendMsg = new AiTextPrompt(
                        OcrByLlmUtils.DEFAULT_PROMPT,
                        "你是一个OCR文本识别器，负责从图片中忠实提取文本",
                        LlmCommandModelEnum.NONE);
                sendMsg.setFileInputStream(inputStream);
                text = AiSyncUtils.sendMsgSync(client, sendMsg, OcrByLlmUtils.DEFAULT_TIMEOUT_SEC, new AiSyncMsgHandle() {
                    @Override
                    public void handle(String msg) {
                        // 同步等待完整结果，流式片段不逐条处理
                    }
                });
            } finally {
                inputStream.close();
            }

            result.put("text", text == null ? "" : text);
            result.put("hasText", StringUtils.isNotBlank(text));
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
        } catch (Exception e) {
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "提取图片文字失败: " + e.getMessage(), null);
        }
    }

    /**
     * 读取图片册指定页的图片文件。
     *
     * <p>图片册由一条 WdapExtendFile（filemodel=IMGS_FILE）登记，所有分页图片存在其
     * 关联 ResourceFile 的扩展目录 imgs/ 下；{@link ImgsFileMode#getFiles} 按文件名字典序
     * 返回，与页码顺序一致。type=3 表示原图。</p>
     *
     * @param imgsExtend 图片册扩展文件
     * @param rfile      其 fileid 指向的原始 ResourceFile（用于定位扩展目录）
     * @param page       页号，从 1 开始
     * @return 该页图片文件；页号越界返回 null
     */
    private File resolveAlbumPageFile(WdapExtendFile imgsExtend, ResourceFile rfile, int page) {
        ImgsFileMode filemodel = (ImgsFileMode) FileModelUtils.getModel(imgsExtend.getFilemodel());
        List<File> files = filemodel.getFiles(rfile, resourceFileServiceImpl, "3");
        int idx = page - 1;
        if (idx < 0 || idx >= files.size()) {
            return null;
        }
        return files.get(idx);
    }

    /**
     * 读取图片册指定页的预提取文本（PAGE_TEXT）。
     *
     * <p>每页落盘为 text_pages/page_XXXX.json，序列化自 {@link TextParagraph}（sort/size/text），
     * 与前端"复制第N页文字"接口（{@code /api/exfiles/page/text}）使用同一份数据。
     * 此处解析 JSON 取出纯文本 text 返回；无文本或页号越界时返回空串。</p>
     *
     * @param resourceFileId 图片册关联的原始 ResourceFile.id
     * @param page           页号，从 1 开始
     */
    private String readAlbumPageText(String resourceFileId, int page) {
        ResourceFile rfile = resourceFileServiceImpl.getResourceFileById(resourceFileId, true);
        if (rfile == null) {
            return "";
        }
        List<File> pageFiles = new PageTextFileMode().getFiles(rfile, resourceFileServiceImpl);
        int idx = page - 1;
        if (idx < 0 || idx >= pageFiles.size()) {
            return "";
        }
        File textFile = pageFiles.get(idx);
        if (!textFile.exists()) {
            return "";
        }
        try {
            String json = Farm2FileUtils.readText(textFile);
            // 直接取 text 字段：TextParagraph 无无参构造且 text 无 setter，整体反序列化不可靠。
            Object text = FarmJsons.getJsonValue(json, "text");
            return text == null ? "" : text.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * 加载知识内容
     *
     * @param id
     * @return
     */
    @PostMapping("/info")
    public FarmResponseResult queryAll(@RequestBody IdDto id) {
        FileViewInfoDto viewInfo = new FileViewInfoDto();
        ResourceFile rfile = resourceFileServiceImpl.getResourceFileById(id.getId(), true);
        if (rfile == null) {
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "附件不存在:" + id.getId());
        }
        viewInfo.setTitle(rfile.getTitle());
        viewInfo.setSize(rfile.getFilesize());
        viewInfo.setState("3");
        viewInfo.setStateTitle("暂未生成预览任务");
        ResourceFile viewFile = null;
        if (StringUtils.isNotBlank(rfile.getVfileid())) {
            viewFile = resourceFileServiceImpl.getResourceFileById(rfile.getVfileid(), true);
        } else {
            viewFile = rfile;
        }
        viewInfo.setViewFileId(viewFile.getId());
        //获得附件任务信息     0等待，1转换中，2完成，3无需转换，9失败
        WdapTask task = wdapTaskServiceImpl.getWdapTaskByFileId(viewFile.getId());
        if (task != null) {
            viewInfo.setState(task.getPstate());
            viewInfo.setStateTitle(WdapTaskStateEnum.getDic().get(task.getPstate()));
        }
        //获得附件扩展文件
        List<WdapExtendFile> exfiles = wdapExtendFileServiceImpl.getWdapExtendFileByResourceFileId(viewFile.getId());
        WdapExtendFile extendFile = FileModelUtils.getBestView(exfiles);
        if (extendFile != null) {
            viewInfo.setExtendFile(extendFile);
        }

        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, viewInfo);
    }
}
