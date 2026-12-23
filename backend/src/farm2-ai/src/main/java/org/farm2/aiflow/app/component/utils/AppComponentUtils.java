package org.farm2.aiflow.app.component.utils;

import com.farm2.llm.client.exceptions.CloseTalkException;
import lombok.extern.slf4j.Slf4j;
import org.farm2.aiflow.app.component.dto.ComponentImpleDto;
import org.farm2.aiflow.app.component.enums.AiAppValsEnum;
import org.farm2.aiflow.app.component.impl.*;
import org.farm2.aiflow.app.model.AiAppRunnerContext;
import org.farm2.aiflow.app.model.SkcAiHistoryMsg;
import org.farm2.aiflow.app.model.SkcChunkFieldEnum;
import org.farm2.aiflow.app.model.SkcChunkIndexDoc;
import org.farm2.aiflow.app.paras.model.JsonParamOption;
import org.farm2.base.web.Farm2BeanFactory;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.files.service.impl.ResourceFileServiceImpl;
import org.farm2.tools.json.FarmJsons;
import org.farm2.tools.time.FarmTimeTool;
import org.farm2.tools.web.Farm2HtmlUtils;
import org.farm2.aiflow.app.face.ChunkFileTextFace;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
public class AppComponentUtils {


    /**
     * 拼装"实际给到模型的输入"展示文本（系统提示+用户提示），供流程测试节点详情展示
     *
     * @param sysPrompt 系统提示（可空）
     * @param prompt    用户提示
     * @return 拼装后的文本
     */
    public static String buildModelInput(String sysPrompt, String prompt) {
        StringBuilder sb = new StringBuilder();
        if (sysPrompt != null && !sysPrompt.trim().isEmpty()) {
            sb.append("【系统提示】\n").append(sysPrompt).append("\n\n");
        }
        sb.append("【用户提示】\n").append(prompt == null ? "" : prompt);
        return sb.toString();
    }

    /**
     * 获得所有实现类
     *
     * @return
     */
    public static List<ComponentImpleDto> getComponentImplDtos() {
        //切片检索
        return List.of(
                new ComponentImpleDto(new FarmAppComponentChunkQueryImpl()),//切片检索
                new ComponentImpleDto(new FarmAppComponentBooleanLlmTalkImpl()),//模型返回一个boolean值，可用来判断
                new ComponentImpleDto(new FarmAppComponentLlmTalkImpl()),
                new ComponentImpleDto(new FarmAppComponentBackUserLlmTalkImpl()),
                new ComponentImpleDto(new FarmAppComponentRerankLlmTalkImpl()),
                new ComponentImpleDto(new FarmAppComponentInjectLlmTalkImpl()),//补充上下文
                new ComponentImpleDto(new FarmAppComponentSendMsgImpl()),
                new ComponentImpleDto(new FarmAppComponentVarCorveImpl()),
                new ComponentImpleDto(new FarmAppComponentSendKnowsImpl()),
                new ComponentImpleDto(new FarmAppComponentDifyImpl()),//调用外部 Dify 应用（Chatflow/Agent/Workflow/Completion）
                new ComponentImpleDto(new FarmAppComponentAgentImpl())//智能体对话（组件内部跑流式工具调用循环）
        );
    }


    /**
     * 获得所有可变参数
     *
     * @return
     */
    public static List<JsonParamOption> getAppContextVals() {
        List<JsonParamOption> options =
                new java.util.ArrayList<>(Arrays.stream(AiAppValsEnum.values()).map
                        (node -> new JsonParamOption(node.getDescription(), node.getKey())).toList());
        options.add(new JsonParamOption("无", "NONE"));
        return options;
    }

    public static String insertParas(String prompt, AiAppRunnerContext context) {
        // 建议使用泛型 Map<String, Object> 避免 Raw Type 警告
        Map<AiAppValsEnum, Object> paras = context.getParas();
        for (Map.Entry<AiAppValsEnum, Object> entry : paras.entrySet()) {
            AiAppValsEnum key = entry.getKey();
            String value;
            if (key.name().equals(AiAppValsEnum.HISTORY_MSG_LIST.getKey())) {
                List<SkcAiHistoryMsg> docs = context.getParaHisMsgs(AiAppValsEnum.HISTORY_MSG_LIST.getKey());
                if (docs == null || docs.isEmpty()) {
                    value = "无";
                } else {
                    value = FarmJsons.toFormatJson(docs);
                }
            }
            // 特殊处理：参考资料列表 (DOCS_CONTEXT)
            else if (key.name().equals(AiAppValsEnum.DOCS_CONTEXT_SYS.getKey())) {
                List<SkcChunkIndexDoc> docs = context.getParaQuoteDocs(AiAppValsEnum.DOCS_CONTEXT_SYS.getKey());
                if (docs == null || docs.isEmpty()) {
                    value = "未检索到相关参考资料。";
                } else {
                    // 根据上下文配置的字段集合动态拼装；未配置时退化为标题+ID+APPID+内容+更新时间
                    LinkedHashSet<SkcChunkFieldEnum> quoteFields = resolveQuoteFields(context);
                    value = docs.stream()
                            // 仅滤空白切片；不能用 length()>2 之类的阈值——TAG 切片文本可能仅是 2 字符标签名
                            // （如"物流"无索引词时），阈值过滤会让召回数与进 prompt 数不一致且静默丢掉合法短标签
                            .filter(doc -> doc.getText() != null && !doc.getText().trim().isEmpty())
                            .map(doc -> renderDocByFields(doc, quoteFields))
                            .collect(Collectors.joining("\n\n")); // 文档之间用双换行分隔，增加可读性
                }
            } else {
                // 普通参数处理
                Object objValue = entry.getValue();
                value = (objValue != null) ? objValue.toString() : "";
            }
            // 执行替换
            // 建议检查 key 是否为空，避免 replace 异常
            prompt = prompt.replace("{{{" + key + "}}}", value);
        }
        return prompt;
    }

    /**
     * 从上下文中解析参考资料装载字段集合；为空时退化为默认字段集（标题+ID+APPID+内容+更新时间）。
     */
    private static LinkedHashSet<SkcChunkFieldEnum> resolveQuoteFields(AiAppRunnerContext context) {
        LinkedHashSet<SkcChunkFieldEnum> result = new LinkedHashSet<>();
        Object raw = context.getParas().get(AiAppValsEnum.DOCS_QUOTE_FIELDS);
        if (raw instanceof List) {
            for (Object item : (List<?>) raw) {
                if (item == null) continue;
                SkcChunkFieldEnum f = SkcChunkFieldEnum.safeOf(item.toString());
                if (f != null) {
                    result.add(f);
                }
            }
        } else if (raw instanceof String) {
            for (String name : ((String) raw).split(",")) {
                SkcChunkFieldEnum f = SkcChunkFieldEnum.safeOf(name);
                if (f != null) {
                    result.add(f);
                }
            }
        }
        if (result.isEmpty()) {
            result.add(SkcChunkFieldEnum.title);
            result.add(SkcChunkFieldEnum.id);
            result.add(SkcChunkFieldEnum.appId);
            result.add(SkcChunkFieldEnum.text);
            result.add(SkcChunkFieldEnum.etime);
        }
        return result;
    }

    /**
     * 按选中的字段集合渲染单条参考资料：仅输出非空字段，etime 走时间格式化。
     */
    private static String renderDocByFields(SkcChunkIndexDoc doc, LinkedHashSet<SkcChunkFieldEnum> quoteFields) {
        StringBuilder sb = new StringBuilder("【参考资料片段】");
        for (SkcChunkFieldEnum field : quoteFields) {
            String raw = field.extract(doc);
            if (raw == null || raw.trim().isEmpty()) {
                continue;
            }
            String rendered;
            if (field == SkcChunkFieldEnum.etime) {
                rendered = FarmTimeTool.getFormatTimeDate12(raw, "yyyy-MM-dd").trim();
            } else if (field == SkcChunkFieldEnum.text) {
                rendered = raw.trim();
            } else {
                rendered = raw.trim();
            }
            sb.append("\n> ").append(field.getTitle()).append("：").append(rendered);
        }
        return sb.toString();
    }

    /**
     * 从系统中加载图片描述放入到markdown的描述中
     *
     * @param prompt
     */
    public static String loadImgInfo(String prompt) {
        if (prompt == null || prompt.isEmpty()) {
            return prompt;
        }

        try {
            // 1. 从prompt中提取图片标记，如![]([FARM2_BASEPATH_FLAG]api/files/download/019d811256be70939ffc9d41b0035e4d)
            Pattern imgPattern = Pattern.compile("!\\[([^\\]]*)\\]\\(([^)]*api/files/download/)([a-zA-Z0-9]+)\\)");
            Matcher matcher = imgPattern.matcher(prompt);

            StringBuffer result = new StringBuffer();

            while (matcher.find()) {
                String altText = matcher.group(1); // 图片alt文本
                String downloadPrefix = matcher.group(2); // 下载前缀
                String fileId = matcher.group(3); // 文件ID

                // 2. 用图片id取出图片信息
                String imgDescription = getImageDescription(fileId);

                // 3. 用图片信息填充到alt文本位置，保持URL不变
                String description = (imgDescription != null && !imgDescription.isEmpty()) ? imgDescription : altText;
                // 对alt文本进行Markdown转义
                String escapedDescription = escapeMarkdownAltText(description);
                String replacement = "![" + escapedDescription + "](" + downloadPrefix + fileId + ")";
                matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
            }
            matcher.appendTail(result);

            return result.toString();
        } catch (Exception e) {
            log.warn("加载图片信息失败: {}", e.getMessage());
            return prompt; // 如果失败，返回原始prompt
        }
    }

    /**
     * 转义Markdown alt文本中的特殊字符
     *
     * @param text 原始文本
     * @return 转义后的文本
     */
    private static String escapeMarkdownAltText(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        // 移除换行符，替换为空格
        text = text.replaceAll("[\r\n]+", " ");
        // 转义方括号（Markdown特殊字符）
        text = text.replace("[", "\\[").replace("]", "\\]");
        // 转义反斜杠（需要在最后处理，避免重复转义）
        // 注意：这里不需要额外处理，因为上面的替换已经添加了反斜杠
        return text;
    }

    /**
     * 根据文件ID获取图片描述文本
     *
     * @param fileId 文件ID
     * @return 图片描述文本
     */
    private static String getImageDescription(String fileId) {
        try {
            // 获取服务实例（通过Spring上下文）
            ResourceFileServiceInter resourceFileService = (ResourceFileServiceInter) Farm2BeanFactory.getBean(
                    ResourceFileServiceImpl.class);
            ChunkFileTextFace chunkFileTextFace = (ChunkFileTextFace) Farm2BeanFactory.getBean(
                    ChunkFileTextFace.class);
            // 获得图片的描述文件
            ResourceFile rfile = resourceFileService.getResourceFileById(fileId, true);
            if (rfile == null) {
                log.warn("文件不存在: {}", fileId);
                return null;
            }
            // 通过wdap的ImageAIConvertor生成的图片的扩展文件中获取文本
            String text = chunkFileTextFace.getExtendFileText(fileId);
            // 如果文本为空或只有空白字符，返回null
            if (text == null || text.trim().isEmpty()) {
                return null;
            }
            text = Farm2HtmlUtils.getTextByHtml(text, 100, true);
            return text.trim();
        } catch (Exception e) {
            log.error("获取图片描述失败，fileId: {}, 错误: {}", fileId, e.getMessage());
            return null;
        }
    }


    /**
     * 沿 cause 链识别"客户端中止 SSE 连接"（关闭/跳转/点停止生成）。
     * <p>
     * 组件在向 emitter 发送消息时，若客户端已断开，{@code sendToClientMsg} 会抛
     * {@link CloseTalkException}（可能被包装在其它异常里）。各组件 catch 后必须先调用本方法判断：
     * 命中则静默返回（不打 ERROR、不再向已断开的连接发送"组件执行失败"，否则会二次写入、
     * 让 Tomcat 刷出 "Servlet.service() ... threw exception ... 你的主机中的软件中止了一个已建立的连接"
     * 的 ERROR 堆栈）；未命中才按真实组件异常处理。
     */
    public static boolean isClientAbort(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof CloseTalkException) {
                return true;
            }
        }
        return false;
    }
}
