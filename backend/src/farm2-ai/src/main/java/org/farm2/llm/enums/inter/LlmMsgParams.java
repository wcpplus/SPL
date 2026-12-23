package org.farm2.llm.enums.inter;

import org.apache.commons.lang3.StringUtils;

import java.util.*;

/**
 * 生成模型提示词，时参数集合
 */
public class LlmMsgParams {
    private List<LlmMsgParam> params;
    private Map<LlmMsgParaEnum, LlmMsgParam> dic = new HashMap<>();

    public static LlmMsgParams getInstance() {
        return new LlmMsgParams();
    }

    public LlmMsgParams add(LlmMsgParam param) {
        params.add(param);
        dic.put(param.getType(), param);
        return this;
    }

    public LlmMsgParams add(LlmMsgParam[] params) {
        if (params != null) {
            for (LlmMsgParam node : params) {
                this.add(node);
            }
        }
        return this;
    }

    public LlmMsgParam[] toArray() {
        LlmMsgParam[] result = new LlmMsgParam[params.size()];
        for (int i = 0; i < params.size(); i++) {
            result[i] = (LlmMsgParam) params.get(i);
        }
        return result;
    }

    private LlmMsgParams() {
        this.params = new ArrayList<>();
    }

    public LlmMsgParams(LlmMsgParam[] params) {
        this.params = Arrays.stream(params).toList();
        for (LlmMsgParam param : params) {
            dic.put(param.getType(), param);
        }
    }

    public boolean only(LlmMsgParaEnum llmMsgParaEnum) {
        //判断是否仅有参数llmMsgParaEnum
        if (dic.get(llmMsgParaEnum) != null && params.size() == 1) {
            return true;
        }
        return false;
    }

    /**
     * 返回参数llmMsgParaEnum的值
     *
     * @param llmMsgParaEnum
     * @return
     */
    public String getVal(LlmMsgParaEnum llmMsgParaEnum) {
        if (dic.get(llmMsgParaEnum) != null) {
            return dic.get(llmMsgParaEnum).getVal();
        } else {
            return null;
        }
    }

    /**
     * 是否同时存在多个参数类型
     *
     * @param llmMsgParaEnums
     * @return
     */
    public boolean has(LlmMsgParaEnum... llmMsgParaEnums) {
        boolean isHas = true;
        for (LlmMsgParaEnum node : llmMsgParaEnums) {
            if (!dic.containsKey(node)) {
                isHas = false;
            } else {
                LlmMsgParam val = dic.get(node);
                if (val == null || StringUtils.isBlank(val.getVal())) {
                    isHas = false;
                }
            }
        }
        return isHas;
    }

    public int size() {
        return params.size();
    }


}
