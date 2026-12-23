package com.farm2.llm.client.impl;

import com.alibaba.dashscope.common.Message;
import com.alibaba.dashscope.common.Role;
import com.farm2.llm.client.handle.inter.Farm2LlmMessageHandleInter;
import com.farm2.llm.client.inter.Farm2LlmClientInter;
import com.farm2.llm.client.msg.AiTextPrompt;
import org.farm2.base.process.FarmProcessUtils;
import org.farm2.llm.domain.LlmClient;
import org.farm2.llm.domainx.LlmCountMessage;
import org.farm2.llm.domainx.LlmSendInfo;
import org.farm2.llm.dto.AiMsgDto;
import org.farm2.llm.enums.LlmCommandModelEnum;
import org.farm2.llm.enums.LlmFuncKeyEnum;
import org.farm2.llm.utils.LlmClientImplUtils;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.json.FarmJsons;

import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Farm2LlmDemoClientImpl implements Farm2LlmClientInter {
    private LlmClient paras = null;
    private static ExecutorService fixedThreadPool = Executors.newFixedThreadPool(20);

    static {
        //注册大模型客户端
        LlmClientImplUtils.registImpl(LlmFuncKeyEnum.TALK, "演示对话模型", "回复固定示例对话字符", Farm2LlmDemoClientImpl.class);
    }
    @Override
    public String getName() {
        return "demo_Talk_SDK";
    }

    @Override
    public Map<String, ParamConf> getNeedParams() {
        //演示模型回复固定文本，仅需tokensize
        return Map.of(
                "tokensize", ParamConf.of("10000", true)
        );
    }

    @Override
    public void init(LlmClient client) {
        paras = client;
    }

    @Override
    public int getTokenSize() {
        return paras.getTokensize();
    }


    @Override
    public LlmSendInfo sendMsg(AiTextPrompt msg, Farm2LlmMessageHandleInter handle) {
        List<LlmCountMessage> msgs = new ArrayList<>();
        {
            // 构建历史消息
            msgs.add(new LlmCountMessage("SYS", msg.getSysTip()));
            for (AiMsgDto smsg : msg.getHisMsgs()) {
                msgs.add(new LlmCountMessage("USER", smsg.getUserMsg()));
                msgs.add(new LlmCountMessage("BACK", smsg.getBackMsg()));
            }
            // 构建用户消息
            msgs.add(new LlmCountMessage("USER", msg.getMsg()));
        }
        final StringBuffer backMsg = new StringBuffer();
        if (msg.getCommandModel() == LlmCommandModelEnum.QUOTE_SEARCH_JSON) {
            backMsg.append(extractKnowledgeIds(msg.getMsg()));
        } else if (msg.getCommandModel() == LlmCommandModelEnum.QUOTE_SUMMARY) {
            backMsg.append("这是一个演示模型，正在演示阅读知识内容：" + msg.getMsg().length());
        } else if ((msg.getCommandModel() == LlmCommandModelEnum.FORM_COMPLETION || msg.getCommandModel() == LlmCommandModelEnum.FORM_JSON_BLANK) && msg.getMsg().indexOf("标签") > 0) {
            backMsg.append("测试标签");
        } else if (msg.getMsg().indexOf("返回json格式的knowid") >= 0) {
            backMsg.append(msg.getMsg());
        }else if (msg.getMsg().indexOf("请帮我从后面的知识中提炼不超过") >= 0) {
            backMsg.append("这是一个阅读demo");
        } else if (msg.getMsg().indexOf("当前主题相关的标签") >= 0) {
            backMsg.append("演示标签1，演示标签2，演示标签3，演示标签4，演示标签5");
        } else if (msg.getMsg().indexOf("直接生成15字以内的标题") >= 0) {
            backMsg.append("这是一个15字的演示标题，接口备注***(" + paras.getNote() + ")***");
        } else if (msg.getMsg().indexOf("直接生成100字以内的摘要") >= 0) {
            backMsg.append("这是一个100字的演示摘要，接口备注***(" + paras.getNote() + ")***");
            backMsg.append("您目前使用的是演示环境，由于演示环境的限制，系统无法生成实际内容，也无法提供智能回答。这一模式主要是为了让您体验交互流程和功能界面。\n" +
                    "如果需要获得真实的内容生成或智能回答，请确保在正式环境中使用，或者前往系统后台配置相应的模型服务。配置完成后，系统将能够为您提供更加精准、智能的服务！\n" +
                    "如有其他疑问，欢迎随时向我们反馈。感谢您的理解与支持！ \uD83D\uDE0A");
        } else {
            if (msg.getMsg().length() > 64) {
                msg.setMsg(msg.getMsg().substring(0, 64));
            }
            backMsg.append("您好！您的问题是：{{" + msg.getMsg() + "}}，接口备注***(" + paras.getNote() + ")***");
            backMsg.append("，您目前使用的是演示环境，由于演示环境的限制，系统无法生成实际内容，也无法提供智能回答。这一模式主要是为了让您体验交互流程和功能界面。\n" +
                    "\n" +
                    "如果需要获得真实的内容生成或智能回答，请确保在正式环境中使用，或者前往系统后台配置相应的模型服务。配置完成后，系统将能够为您提供更加精准、智能的服务！\n" +
                    "\n" +
                    "如有其他疑问，欢迎随时向我们反馈。感谢您的理解与支持！ \uD83D\uDE0A");
        }

        fixedThreadPool.submit(() -> {
            FarmProcessUtils.sleep(300);
            for (String str : FarmStringUtils.splitStringByLength(backMsg.toString(), 30)) {
                FarmProcessUtils.sleep(200);
                handle.onMsg(str);
            }
            handle.onClosed();
        });
        return new LlmSendInfo(FarmJsons.toFormatJson(msgs).length());
    }


    /**
     * 从消息中抓取id
     *
     * @param input
     * @return
     */
    public static String extractKnowledgeIds(String input) {
        StringBuffer knowledgeIds = new StringBuffer();

        // 正则表达式匹配 knowid 字段
        Pattern pattern = Pattern.compile("'id':'([a-f0-9]{32})'");
        Matcher matcher = pattern.matcher(input);

        // 查找所有匹配的knowid
        while (matcher.find()) {
            String knowid = matcher.group(1);
            knowledgeIds.append("" + knowid + ",");
            // 最多只取3条
            if (knowledgeIds.length() >= 50) {
                break;
            }
        }

        return knowledgeIds.toString();
    }










}
