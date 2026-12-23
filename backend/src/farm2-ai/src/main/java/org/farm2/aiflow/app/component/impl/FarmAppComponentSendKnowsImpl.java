package org.farm2.aiflow.app.component.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.component.enums.AiAppMsgTypeEnum;
import org.farm2.aiflow.app.component.enums.AiAppValsEnum;
import org.farm2.aiflow.app.component.inter.FarmAppComponentInter;
import org.farm2.aiflow.app.component.utils.AppComponentUtils;
import org.farm2.aiflow.app.enums.AiAppLogEnums;
import org.farm2.aiflow.app.model.AiAppRunnerContext;
import org.farm2.aiflow.app.model.SkcChunkIndexDoc;
import org.farm2.aiflow.app.paras.enums.JsonParamFieldType;
import org.farm2.aiflow.app.paras.model.JsonParamFieldModel;
import org.farm2.tools.web.Farm2HtmlUtils;

import java.util.*;

/**
 * 文本输出组件：向客户端发送指定文本消息，并可选地将消息内容写入上下文变量。
 */
@Slf4j
public class FarmAppComponentSendKnowsImpl implements FarmAppComponentInter {
    @Override
    public String getTitle() {
        return "推送-引用材料";
    }

    @Override
    public String getModelKey() {
        return "APPCOM-SYS-KNOWSEND";
    }

    @Override
    public String getDescription() {
        return "将引用材料推送给用户";
    }

    @Override
    public void run(Map<String, Object> params, AiAppRunnerContext context) {
        try {
            context.log(getTitle(), "---组件开始---", AiAppLogEnums.Debug);
            // 直接输入的值
            Integer quote_max_num = (Integer) params.get("quote_max_num");
            int maxNum = quote_max_num != null && quote_max_num > 0 ? quote_max_num : 3;
            List<SkcChunkIndexDoc> docs = context.getParaQuoteDocs(AiAppValsEnum.DOCS_CONTEXT_SYS.getKey());
            List<String> links = new ArrayList<>();
            if (!docs.isEmpty()) {
                Set<String> ids = new HashSet<>();
                for (SkcChunkIndexDoc doc : docs) {
                    if (links.size() >= maxNum) {
                        break;
                    }
                    if (!ids.contains(doc.getAppId())) {
                        ids.add(doc.getAppId());
                        String a = null;
                        if (doc.getModel().equals("KNOW")) {
                            a = "<a href='/knowview/" + doc.getAppId() + "'>" + Farm2HtmlUtils.getTextByHtml(doc.getTitle()) + "</a>";
                        }
                        if (doc.getModel().equals("TYPE")) {
                            // 分类知识页（/types）已删除，分类材料仅输出纯文本标题，避免生成死链
                            a = Farm2HtmlUtils.getTextByHtml(doc.getTitle());
                        }
                        if (doc.getModel().equals("TAG")) {
                            // 标签知识页（/tagknows）已删除，标签材料仅输出纯文本标题，避免生成死链
                            a = Farm2HtmlUtils.getTextByHtml(doc.getTitle());
                        }
                        if (a != null) {
                            links.add(a);
                        }
                    }
                }
            }
            if (!links.isEmpty()) {
                context.sendToClientMsg("\n<h3 class='skc_think'>推荐知识：</h3>", AiAppMsgTypeEnum.SYS_MSG);
                for (String a : links) {
                    context.sendToClientMsg(a, AiAppMsgTypeEnum.SYS_MSG);
                    context.sendToClientMsg(AiAppMsgTypeEnum.SYS_BR);
                }
            } else {
                context.log(getTitle(), "无推荐知识", AiAppLogEnums.Debug);
            }
            context.log(getTitle(), "---组件结束---", AiAppLogEnums.Debug);
        } catch (
                Exception e) {
            if (AppComponentUtils.isClientAbort(e)) {
                // 客户端已断开：静默返回，不再向死连接写错误日志（会触发 Tomcat ERROR 堆栈）
                log.debug("客户端中止引用材料推送流（正常）：{}", e.getMessage());
                return;
            }
            context.log(getModelKey(), "执行失败: " + e.getMessage(), AiAppLogEnums.Error);
        }
    }


    @Override
    public List<JsonParamFieldModel> getParams() {
        return List.of(
                JsonParamFieldModel.getInstance(
                        "quote_max_num",
                        "最大推荐数量",
                        JsonParamFieldType.NUMBER,
                        "3"
                )
        );
    }
}