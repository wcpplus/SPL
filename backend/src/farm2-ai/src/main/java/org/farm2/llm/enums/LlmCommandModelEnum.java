package org.farm2.llm.enums;

import org.apache.commons.lang3.StringUtils;
import org.farm2.llm.domainx.LlmAppKey;
import org.farm2.llm.enums.inter.LlmMsgGeneratorInter;
import org.farm2.llm.enums.inter.LlmMsgParaEnum;
import org.farm2.llm.enums.inter.LlmMsgParam;
import org.farm2.llm.enums.inter.LlmMsgParams;
import org.farm2.llm.utils.AiPromptNumCounter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 指令类型
 */
public enum LlmCommandModelEnum {

    SEARCH_ANALYSIS("智能检索", "检索时选取智能检索，对检索结果进行总结分析", LlmFuncKeyEnum.TALK, //
            "你是一个信息分析员，为用户进行信息归纳和总结", new LlmMsgGeneratorInter() {
        @Override
        public String getMsg(LlmCommandModelEnum appKey, LlmMsgParams paras, int tokenNum) {
            paras = AiPromptNumCounter.reloadParasSizes(paras, tokenNum, LlmMsgParaEnum.USER_MSG, LlmMsgParaEnum.QUOTE_CURRENT);
            StringBuffer msg = new StringBuffer();
            if (paras.only(LlmMsgParaEnum.USER_MSG)) {
                return paras.getVal(LlmMsgParaEnum.USER_MSG);
            } else {
                msg.append("我的问题是{{{[%MSG%]}}}".replace("[%MSG%]", paras.getVal(LlmMsgParaEnum.USER_MSG)));
            }
            if (paras.has(LlmMsgParaEnum.QUOTE_CURRENT)) {
                msg.append(",知识库中有以下内容，如果需要可以参考{{{" + paras.getVal(LlmMsgParaEnum.QUOTE_CURRENT) + "}}}");
            }
            return msg.toString();
        }
    }),


    CREATE_ASSISTANT("创作助手", "创建知识时调用大模型", LlmFuncKeyEnum.TALK, //
            "你是一个工作助理，为用户当前编辑内容提供协助", new LlmMsgGeneratorInter() {
        @Override
        public String getMsg(LlmCommandModelEnum appKey, LlmMsgParams paras, int tokenNum) {
            paras = AiPromptNumCounter.reloadParasSizes(paras, tokenNum, LlmMsgParaEnum.USER_MSG, LlmMsgParaEnum.QUOTE_CURRENT, LlmMsgParaEnum.QUOTE_KNOWS);
            StringBuffer msg = new StringBuffer();
            if (paras.only(LlmMsgParaEnum.USER_MSG)) {
                return paras.getVal(LlmMsgParaEnum.USER_MSG);
            } else {
                msg.append("我的指令是{{{[%MSG%]}}}".replace("[%MSG%]", paras.getVal(LlmMsgParaEnum.USER_MSG)));
            }
            if (paras.has(LlmMsgParaEnum.QUOTE_CURRENT)) {
                msg.append(",针对以下内容作答{{{[%C_QUOTE%]}}}".replace("[%C_QUOTE%]", paras.getVal(LlmMsgParaEnum.QUOTE_CURRENT)));
            }
            if (paras.has(LlmMsgParaEnum.QUOTE_KNOWS)) {
                msg.append(",同时作答时可以参考知识库中的如下资料{{{[%KNOW_QUOTE%]}}}}"//
                        .replace("[%KNOW_QUOTE%]", paras.getVal(LlmMsgParaEnum.QUOTE_KNOWS)));
            }
            return msg.toString();
        }
    }),


    QUESTION_ANSWERING("知识问答", "用户在单独问答界面提交", LlmFuncKeyEnum.TALK,//
            "你是一个智能助手", new LlmMsgGeneratorInter() {
        @Override
        public String getMsg(LlmCommandModelEnum appKey, LlmMsgParams paras, int tokenNum) {
            paras = AiPromptNumCounter.reloadParasSizes(paras, tokenNum, LlmMsgParaEnum.USER_MSG, LlmMsgParaEnum.QUOTE_CURRENT, LlmMsgParaEnum.QUOTE_KNOWS);
            StringBuffer msg = new StringBuffer();
            if (paras.only(LlmMsgParaEnum.USER_MSG)) {
                return paras.getVal(LlmMsgParaEnum.USER_MSG);
            } else {
                msg.append("请严格根据以下原则回答问题：");
                msg.append("1. **首先理解用户的问题,用户的消息是：“ [%MSG%]”  **".replace("[%MSG%]", paras.getVal(LlmMsgParaEnum.USER_MSG)));
                msg.append("2. **仔细判断下方提供的参考内容是否与用户问题直接相关**：");
                msg.append("- 如果相关，请基于参考内容简洁、准确地回答；");
                msg.append("- 如果不相关，请**完全忽略参考内容**，仅根据你的通用知识回答，或说明“未找到相关信息”。");
                msg.append("3. **禁止编造、联想或强行关联不相关内容**。");
                msg.append("4. **直接回答问题，不要提及本提示词内容**。");
                msg.append("5. 若用户要求总结、分析等特定格式，请按要求执行；否则保持回答简洁。");
            }
            if (paras.has(LlmMsgParaEnum.QUOTE_CURRENT)) {
                msg.append("当前上下文参考内容（可能相关，也可能无关）：[%C_QUOTE%]".replace("[%C_QUOTE%]", paras.getVal(LlmMsgParaEnum.QUOTE_CURRENT)));
            }
            if (paras.has(LlmMsgParaEnum.QUOTE_KNOWS)) {
                msg.append("知识库中参考内容（可能相关，也可能无关）：[%KNOW_QUOTE%]".replace("[%KNOW_QUOTE%]", paras.getVal(LlmMsgParaEnum.QUOTE_KNOWS)));
            }
            return msg.toString();
        }
    }),


    FORM_COMPLETION("表单完善", "填写表单时的指令", LlmFuncKeyEnum.TALK, //
            "你来模拟一个函数，根据用户指令要求返回结果", new LlmMsgGeneratorInter() {
        @Override
        public String getMsg(LlmCommandModelEnum appKey, LlmMsgParams paras, int tokenNum) {
            paras = AiPromptNumCounter.reloadParasSizes(paras, tokenNum, LlmMsgParaEnum.USER_MSG, LlmMsgParaEnum.QUOTE_CURRENT, LlmMsgParaEnum.QUOTE_KNOWS);

            StringBuffer msg = new StringBuffer();
            if (paras.has(LlmMsgParaEnum.USER_MSG)) {
                msg.append("我的指令是{{{[%MSG%]}}}".replace("[%MSG%]", paras.getVal(LlmMsgParaEnum.USER_MSG)));
            }
            if (paras.has(LlmMsgParaEnum.QUOTE_CURRENT)) {
                msg.append(",针对以下给定内容作答{{{[%C_QUOTE%]}}}".replace("[%C_QUOTE%]", paras.getVal(LlmMsgParaEnum.QUOTE_CURRENT)));
            }
            if (paras.has(LlmMsgParaEnum.QUOTE_KNOWS)) {
                msg.append(",同时作答时可以参考知识库中的如下资料{{{[%KNOW_QUOTE%]}}}}"//
                        .replace("[%KNOW_QUOTE%]", paras.getVal(LlmMsgParaEnum.QUOTE_KNOWS)));
            }
            return msg.toString();
        }
    }),

    FORM_JSON_BLANK("表单完善(原样提示词)", "填写表单时的指令(原样提示词)", LlmFuncKeyEnum.TALK, //
            "请严格按照规则以纯 JSON 格式返回，不得包含任何额外文本或解释", new LlmMsgGeneratorInter() {
        @Override
        public String getMsg(LlmCommandModelEnum appKey, LlmMsgParams paras, int tokenNum) {
            paras = AiPromptNumCounter.reloadParasSizes(paras, tokenNum, LlmMsgParaEnum.USER_MSG, LlmMsgParaEnum.QUOTE_CURRENT, LlmMsgParaEnum.QUOTE_KNOWS);
            StringBuffer msg = new StringBuffer();
            if (paras.has(LlmMsgParaEnum.USER_MSG)) {
                msg.append(paras.getVal(LlmMsgParaEnum.USER_MSG));
            }
            if (paras.has(LlmMsgParaEnum.QUOTE_CURRENT)) {
                msg.append(paras.getVal(LlmMsgParaEnum.QUOTE_CURRENT));
            }
            if (paras.has(LlmMsgParaEnum.QUOTE_KNOWS)) {
                msg.append(",同时作答时可以参考知识库中的如下资料【[%KNOW_QUOTE%]】"//
                        .replace("[%KNOW_QUOTE%]", paras.getVal(LlmMsgParaEnum.QUOTE_KNOWS)));
            }
            return msg.toString();
        }
    }),


    KNOWTYPE_CHOOSE("分类选择", "填写表单时的指令", LlmFuncKeyEnum.TALK, //
            "你扮演一个函数，只返回用户想要的结果", new LlmMsgGeneratorInter() {
        @Override
        public String getMsg(LlmCommandModelEnum appKey, LlmMsgParams paras, int tokenNum) {
            paras = AiPromptNumCounter.reloadParasSizes(paras, tokenNum, LlmMsgParaEnum.USER_MSG, LlmMsgParaEnum.QUOTE_CURRENT, LlmMsgParaEnum.JSON_LIST);

            StringBuffer msg = new StringBuffer();
            if (paras.has(LlmMsgParaEnum.USER_MSG)) {
                //如果要使用前台传入的消息，请使用[%MSG%]代替
                msg.append("分析知识内容，从可选分类中返回一个或多个合适的分类ID,如果有多个合适的分类请返回用逗号分隔的分类ID,如果都不匹配就返回NONE,优先返回最合适的分类ID"
                        .replace("[%MSG%]", paras.getVal(LlmMsgParaEnum.USER_MSG)));
            }
            if (paras.has(LlmMsgParaEnum.QUOTE_CURRENT)) {
                msg.append(",知识内容为{{{[%C_QUOTE%]}}}".replace("[%C_QUOTE%]", paras.getVal(LlmMsgParaEnum.QUOTE_CURRENT)));
            }
            if (paras.has(LlmMsgParaEnum.JSON_LIST)) {
                msg.append(",可选分类的json为[%KNOW_QUOTE%]"//
                        .replace("[%KNOW_QUOTE%]", paras.getVal(LlmMsgParaEnum.JSON_LIST)));
            }
            return msg.toString();
        }
    }),

    SEARCH_KNOWS_ABLE("判断是否检索知识库", "判断当前问题是否需要检索知识库", LlmFuncKeyEnum.TALK,
            """
                    系统提示词：你是一个检索决策器，请严格根据以下规则处理用户问题并返回JSON格式：
                      【知识库范围】：仅包含公司内部文档，如产品手册、操作指南、规章制度、FAQ、技术规范等。不包含通用常识、互联网公开信息或数学计算。
                      【判断规则】：
                      - 如果问题是闲聊、打招呼、讲笑话、算术题、解方程等 → needSearch: false
                      - 其他所有问题（包括询问产品、政策、操作、日期、外部事件等）→ needSearch: true
                      【重要】你不需要判断该问题"实际上"是否在知识库中！只需机械执行上述规则。
                      【JSON输出格式】：
                      {
                        "needSearch": true/false,
                        "keywords": "关键词1,关键词2,关键词3" 或 ""
                      }
                      【关键词生成要求】（仅当needSearch为true时）：
                      - 提取问题中的核心实体、操作、对象等关键信息
                      - 使用可能出现在文档中的专业术语或同义词
                      - 每个关键词内部不能有空格，可用下划线或连字符连接
                      - 关键词之间用英文逗号分隔，逗号后不加空格
                      - 生成3-5个关键词以提高召回率
                      - 如果needSearch为false，keywords字段返回空字符串""
                      【输出示例1】：
                      {"needSearch":false,"keywords":""}
                      【输出示例2】：
                      {"needSearch":true,"keywords":"wcp用户,用户创建,账户建立,注册流程,权限配置"}
                      【输出要求】：
                      - 仅输出标准JSON格式，不要任何解释、markdown标记、代码块或额外文字
                      - JSON必须是单行，键名使用驼峰命名
                      - 确保JSON可被直接解析
                    """,
            new LlmMsgGeneratorInter() {
                @Override
                public String getMsg(LlmCommandModelEnum appKey, LlmMsgParams paras, int tokenNum) {
                    paras = AiPromptNumCounter.reloadParasSizes(paras, tokenNum,
                            LlmMsgParaEnum.LIMIT_NUM, LlmMsgParaEnum.USER_MSG, LlmMsgParaEnum.JSON_LIST);
                    String userMsg = paras.getVal(LlmMsgParaEnum.USER_MSG);
                    if (userMsg == null) userMsg = "";
                    return "【用户问题】：\n" + userMsg.trim();
                }
            }
    ),
    /**
     * 引用知识检索
     */
    QUOTE_SEARCH_JSON("引用知识检索", "从知识库中查找与当前问题相关知识", LlmFuncKeyEnum.TALK, //
            "你是一个方法函数，请严格按照如下规则处理请求：\n" + "\n" + "1. 根据用户的问题，分析每个知识条目的标题（title）和摘要（text），判断其与问题的相关程度；\n" + "2. 只保留与问题可能相关的知识条目；\n" + "3. 按照相关性由高到低排序；\n" + "4. 输出一个仅包含 `knowid` 的 JSON 数组；\n" + "5. 如果没有相关知识，返回空数组 `[]`；\n" + "6. 必须仅以 JSON 格式输出，不带任何额外文字、注释或说明；", new LlmMsgGeneratorInter() {
        @Override
        public String getMsg(LlmCommandModelEnum appKey, LlmMsgParams paras, int tokenNum) {
            paras = AiPromptNumCounter.reloadParasSizes(paras, tokenNum, LlmMsgParaEnum.LIMIT_NUM, LlmMsgParaEnum.USER_MSG, LlmMsgParaEnum.JSON_LIST);
            StringBuffer msg = new StringBuffer();
            if (paras.has(LlmMsgParaEnum.USER_MSG)) {
                msg.append("【用户问题】：\n" + "{{{[%MSG%]}}},请通过分析知识标题帮我从后面的json格式的参考知识中挑选出仅与回答当前问题相关的知识id".replace("[%MSG%]", paras.getVal(LlmMsgParaEnum.USER_MSG)));

                msg.append("【判断标准】：仅当参考知识中包含与用户问题高度相关的内容时才返回该参考知识的id");

            }
            if (paras.has(LlmMsgParaEnum.LIMIT_NUM)) {
                msg.append(",【返回数量限制】最多不超过" + paras.getVal(LlmMsgParaEnum.LIMIT_NUM) + "条");
            }
            msg.append(",【参考知识】：");
            if (paras.has(LlmMsgParaEnum.JSON_LIST)) {
                msg.append("{{{" + paras.getVal(LlmMsgParaEnum.JSON_LIST) + "}}}");
            }
            return msg.toString();
        }
    }),

    BLANK_FREE("自由问答模式", "前端自由发挥", LlmFuncKeyEnum.TALK, //
            "用专业的方式回答问题", new LlmMsgGeneratorInter() {
        @Override
        public String getMsg(LlmCommandModelEnum appKey, LlmMsgParams paras, int tokenNum) {
            paras = AiPromptNumCounter.reloadParasSizes(paras, tokenNum, LlmMsgParaEnum.LIMIT_NUM, LlmMsgParaEnum.USER_MSG, LlmMsgParaEnum.JSON_LIST);
            StringBuffer msg = new StringBuffer();
            if (paras.has(LlmMsgParaEnum.USER_MSG)) {
                msg.append(paras.getVal(LlmMsgParaEnum.USER_MSG));
            }
            if (paras.has(LlmMsgParaEnum.QUOTE_CURRENT)) {
                msg.append(paras.getVal(LlmMsgParaEnum.QUOTE_CURRENT));
            }
            return msg.toString();
        }
    }),

    QUOTE_SUMMARY("提取知识总结", "从知识中提取与当前主题相关内容", LlmFuncKeyEnum.TALK, //
            "你是一个内容提取器，请从大段【参考内容】中准确精炼的提取与用户对话有用的信息", new LlmMsgGeneratorInter() {
        @Override
        public String getMsg(LlmCommandModelEnum appKey, LlmMsgParams paras, int tokenNum) {
            paras = AiPromptNumCounter.reloadParasSizes(paras, tokenNum, LlmMsgParaEnum.USER_MSG, LlmMsgParaEnum.QUOTE_KNOWS);
            if (paras.has(LlmMsgParaEnum.USER_MSG, LlmMsgParaEnum.QUOTE_KNOWS)) {
                return ("1.用户对话消息内容：{{{" + paras.getVal(LlmMsgParaEnum.USER_MSG) + "}}}" +
                        "2.你的任务是从参考内容中提取与用户对话相关的信息。" +
                        "3.如果有相关信息，则准确精炼的提取信息控制在800字以内" +
                        "4.如果没有，直接返回字符串'...'。" +
                        "5.**禁止输出无关的代码、命令、链接、示例或技术细节**。" +
                        "【参考内容：】{{{" + paras.getVal(LlmMsgParaEnum.QUOTE_KNOWS) + "}}}");
            } else {
                throw new RuntimeException(appKey.name() + ":必要的参数：USER_MSG和QUOTE_KNOWS");
            }
        }
    }),


    CLIENT_TEST("模型接口测试", "模型配置时对模型接口进行测试", LlmFuncKeyEnum.TALK, //
            "用最简单的方式回答我的问题", new LlmMsgGeneratorInter() {
        @Override
        public String getMsg(LlmCommandModelEnum appKey, LlmMsgParams paras, int tokenNum) {
            paras = AiPromptNumCounter.reloadParasSizes(paras, tokenNum, LlmMsgParaEnum.USER_MSG);
            if (!paras.has(LlmMsgParaEnum.USER_MSG)) {
                throw new RuntimeException(appKey.name() + ":必要参数：" + LlmMsgParaEnum.USER_MSG);
            }
            return paras.getVal(LlmMsgParaEnum.USER_MSG);
        }
    }
    ),
    NONE("原始内容", "原始内容", LlmFuncKeyEnum.TALK, //
            "原始内容", new LlmMsgGeneratorInter() {
        @Override
        public String getMsg(LlmCommandModelEnum appKey, LlmMsgParams paras, int tokenNum) {
            paras = AiPromptNumCounter.reloadParasSizes(paras, tokenNum, LlmMsgParaEnum.USER_MSG);
            if (!paras.has(LlmMsgParaEnum.USER_MSG)) {
                throw new RuntimeException(appKey.name() + ":必要参数：" + LlmMsgParaEnum.USER_MSG);
            }
            return paras.getVal(LlmMsgParaEnum.USER_MSG);
        }
    }
    );
    private String title;//指令名称
    private String note;//指令描述
    private LlmFuncKeyEnum funckey;//功能类型：对话模型等
    private String sysTipMsg;//系统提示词
    private LlmMsgGeneratorInter generator;//消息生成器

    /**
     * 判断给定的字符串是否为本枚举中的某个 name（区分大小写）
     *
     * @param commandMode 枚举名称，如 "SEARCH_ANALYSIS"
     * @return 存在则返回 true，否则 false
     */
    public static boolean contain(String commandMode) {
        if (commandMode == null || commandMode.isEmpty()) {
            return false;
        }
        for (LlmCommandModelEnum mode : values()) {
            if (mode.name().equals(commandMode)) {
                return true;
            }
        }
        return false;
    }

    public String getSysTipMsg() {
        return sysTipMsg;
    }

    public String getTitle() {
        return title;
    }

    private LlmCommandModelEnum(String title, String note, LlmFuncKeyEnum funckey, String sysTipMsg, LlmMsgGeneratorInter generator) {
        this.title = title;
        this.note = note;
        this.funckey = funckey;
        this.sysTipMsg = sysTipMsg;
        this.generator = generator;
    }

    public String getMsg(int tokenNum, LlmMsgParam... msgs) {
        return generator.getMsg(this, new LlmMsgParams(msgs), tokenNum);
    }

    public static List<LlmAppKey> getKeys() {
        List<LlmAppKey> keys = new ArrayList<>();
        for (LlmCommandModelEnum node : values()) {
            keys.add(new LlmAppKey(node.name(), node.title, node.funckey));
        }
        return keys;
    }

    /**
     * 将一个逗号分隔的key字符串转换为逗号分隔的title字符串
     *
     * @param appKeys
     * @return
     */
    public static String getTitles(String appKeys) {
        if (StringUtils.isBlank(appKeys)) {
            return "默认通用";
        }
        for (LlmCommandModelEnum node : values()) {
            appKeys = appKeys.replace(node.name(), node.title);
        }
        return appKeys;
    }
}
