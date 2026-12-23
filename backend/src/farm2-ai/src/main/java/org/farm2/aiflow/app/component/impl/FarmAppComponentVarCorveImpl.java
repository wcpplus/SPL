package org.farm2.aiflow.app.component.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.component.inter.FarmAppComponentInter;
import org.farm2.aiflow.app.component.utils.AppComponentUtils;
import org.farm2.aiflow.app.enums.AiAppLogEnums;
import org.farm2.aiflow.app.model.AiAppRunnerContext;
import org.farm2.aiflow.app.paras.enums.JsonParamFieldType;
import org.farm2.aiflow.app.paras.model.JsonParamFieldModel;
import org.farm2.aiflow.app.paras.model.JsonParamOption;

import java.util.List;
import java.util.Map;

/**
 * 文本输出组件：向客户端发送指定文本消息，并可选地将消息内容写入上下文变量。
 */
@Slf4j
public class FarmAppComponentVarCorveImpl implements FarmAppComponentInter {
    @Override
    public String getTitle() {
        return "写入-参数";
    }

    @Override
    public String getModelKey() {
        return "APPCOM-SYS-PARACOVER";
    }

    @Override
    public String getDescription() {
        return "写入参数到上下文中";
    }

    @Override
    public void run(Map<String, Object> params, AiAppRunnerContext context) {
        try {
            context.log(getTitle(), "---组件开始---", AiAppLogEnums.Debug);

            // 获取配置参数
            String directValue = (String) params.get("direct_value");      // 直接输入的值
            String sourceVar = (String) params.get("source_var");          // 来源变量（可选）
            String targetVar = (String) params.get("target_var");          // 目标变量（必填）
            String valueType = (String) params.get("value_type");          // 类型：string/number/boolean

            // 校验目标变量
            if (StringUtils.isBlank(targetVar) || "NONE".equals(targetVar)) {
                context.log(getTitle(), "未指定目标变量，跳过赋值", AiAppLogEnums.Warn);
                return;
            }

            // 1. 确定原始值：优先使用来源变量，否则使用直接输入
            String rawValue;
            if (StringUtils.isNotBlank(sourceVar) && !"NONE".equals(sourceVar)) {
                rawValue = context.getParaString(sourceVar);
                context.log(getTitle(), "从变量 [" + sourceVar + "] 读取值: " + rawValue, AiAppLogEnums.Debug);
            } else {
                rawValue = StringUtils.defaultString(directValue);
                context.log(getTitle(), "使用直接输入值: " + rawValue, AiAppLogEnums.Debug);
            }

            // 2. 类型转换
            Object finalValue = convertValue(rawValue, valueType, context);

            // 3. 写入目标变量
            context.setParas(targetVar, finalValue);
            context.log(getTitle(), "已将值 [" + finalValue + "] 写入变量 [" + targetVar + "]", AiAppLogEnums.Info);

            context.log(getTitle(), "---组件结束---", AiAppLogEnums.Debug);
        } catch (Exception e) {
            if (AppComponentUtils.isClientAbort(e)) {
                // 客户端已断开：静默返回，不再向死连接写错误日志（会触发 Tomcat ERROR 堆栈）
                log.debug("客户端中止参数写入流（正常）：{}", e.getMessage());
                return;
            }
            context.log(getModelKey(), "执行失败: " + e.getMessage(), AiAppLogEnums.Error);
        }
    }

    /**
     * 根据指定类型转换字符串值
     */
    private Object convertValue(String rawValue, String type, AiAppRunnerContext context) {
        if (StringUtils.isBlank(rawValue)) {
            // 空值按类型返回默认值
            if ("number".equals(type)) return 0;
            if ("boolean".equals(type)) return false;
            return ""; // string 默认空串
        }
        try {
            return switch (type) {
                case "number" -> Double.parseDouble(rawValue.trim());
                case "boolean" -> {
                    String lower = rawValue.trim().toLowerCase();
                    yield "true".equals(lower) || "1".equals(lower) || "yes".equals(lower);
                }
                default -> rawValue; // 保持原字符串
            };
        } catch (NumberFormatException nfe) {
            context.log(getTitle(), "数值转换失败，使用原始字符串: " + rawValue, AiAppLogEnums.Warn);
            return rawValue;
        }
    }

    @Override
    public List<JsonParamFieldModel> getParams() {
        return List.of(
                JsonParamFieldModel.getInstance(
                        "direct_value",
                        "直接输入值",
                        JsonParamFieldType.TEXTAREA,
                        "",
                        "当未选择来源变量时使用此值"
                ),
                JsonParamFieldModel.getInstance(
                        "source_var",
                        "来源变量（可选）",
                        JsonParamFieldType.SELECT,
                        "",
                        AppComponentUtils.getAppContextVals()
                ),
                JsonParamFieldModel.getInstance(
                        "target_var",
                        "目标变量",
                        JsonParamFieldType.SELECT,
                        "",
                        AppComponentUtils.getAppContextVals()
                ),
                JsonParamFieldModel.getInstance(
                        "value_type",
                        "数据类型",
                        JsonParamFieldType.SELECT,
                        "",
                        List.of(
                                new JsonParamOption("字符串", "string"),
                                new JsonParamOption("数字", "number"),
                                new JsonParamOption("布尔", "boolean")
                        )
                )
        );
    }
}