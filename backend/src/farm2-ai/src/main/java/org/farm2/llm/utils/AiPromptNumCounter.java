package org.farm2.llm.utils;

import org.farm2.llm.enums.inter.LlmMsgParaEnum;
import org.farm2.llm.enums.inter.LlmMsgParam;
import org.farm2.llm.enums.inter.LlmMsgParams;

import java.util.HashMap;
import java.util.Map;

/**
 * 计算提示词参数中每个参数的最大字符数量
 */
public class AiPromptNumCounter {
    public static LlmMsgParams reloadParasSizes(LlmMsgParams paras, int maxTokenNum, LlmMsgParaEnum... llmMsgParaEnum) {
        maxTokenNum = maxTokenNum - 500;
        if (maxTokenNum <= 0) {
            maxTokenNum = 200;
        }
        Map<LlmMsgParaEnum, Integer> sizes = new HashMap<>();
        int lessMaxSize = maxTokenNum;
        for (LlmMsgParaEnum enumObj : llmMsgParaEnum) {
            sizes.put(enumObj, 0);
        }
        {
            sizes.put(LlmMsgParaEnum.LIMIT_NUM, 1);
        }
        {
            //先取出用户USER_MSG,//用户消息
            if (getValLen(paras, LlmMsgParaEnum.USER_MSG) > 1000) {
                sizes.put(LlmMsgParaEnum.USER_MSG, 1000);
            } else {
                sizes.put(LlmMsgParaEnum.USER_MSG, getValLen(paras, LlmMsgParaEnum.USER_MSG));
            }
        }
        {//再取出  // JSON_LIST,//JSON格式的引用内容
            lessMaxSize = maxTokenNum - getAllAvlLen(sizes);
            if (getValLen(paras, LlmMsgParaEnum.JSON_LIST) > lessMaxSize) {
                sizes.put(LlmMsgParaEnum.JSON_LIST, lessMaxSize);
            } else {
                sizes.put(LlmMsgParaEnum.JSON_LIST, getValLen(paras, LlmMsgParaEnum.JSON_LIST));
            }
        }
        {
            lessMaxSize = maxTokenNum - getAllAvlLen(sizes);
            int maxQuoteSize = (int) (lessMaxSize * 0.6);//引用知识最大允许为剩余长度的60%；
            //再取出  QUOTE_CURRENT, //当前引用内容
            int limitsize = Math.min(lessMaxSize, maxQuoteSize);
            if (getValLen(paras, LlmMsgParaEnum.QUOTE_CURRENT) > limitsize) {
                sizes.put(LlmMsgParaEnum.QUOTE_CURRENT, limitsize);
            } else {
                sizes.put(LlmMsgParaEnum.QUOTE_CURRENT, getValLen(paras, LlmMsgParaEnum.QUOTE_CURRENT));
            }
        }
        {//再取出  QUOTE_KNOWS, //知识库引用内容
            lessMaxSize = maxTokenNum - getAllAvlLen(sizes);
            if (getValLen(paras, LlmMsgParaEnum.QUOTE_KNOWS) > lessMaxSize) {
                sizes.put(LlmMsgParaEnum.QUOTE_KNOWS, lessMaxSize);
            } else {
                sizes.put(LlmMsgParaEnum.QUOTE_KNOWS, getValLen(paras, LlmMsgParaEnum.QUOTE_KNOWS));
            }
        }
        return parasLenHandle(paras, sizes);
    }


    /**
     * 按最大值截取参数
     *
     * @param paras
     * @param sizes
     * @return
     */
    private static LlmMsgParams parasLenHandle(LlmMsgParams paras, Map<LlmMsgParaEnum, Integer> sizes) {
        LlmMsgParams newParas = LlmMsgParams.getInstance();
        for (LlmMsgParaEnum key : sizes.keySet()) {
            String val = paras.getVal(key);
            if (sizes.get(key) < 0) {
                throw new RuntimeException("提示词截取错误：" + key + ":" + sizes.get(key) + ",请检查AI模型接口‘最大提示词长度’");
            }
            if (val != null && val.length() > 0 && val.length() > sizes.get(key)) {
                newParas.add(new LlmMsgParam(key, val.substring(0, sizes.get(key))));
            } else {
                if (val != null && val.length() > 0) {
                    newParas.add(new LlmMsgParam(key, val));
                }
            }
        }
        return newParas;
    }


    private static int getValLen(LlmMsgParams paras, LlmMsgParaEnum key) {
        if (paras.getVal(key) == null) {
            return 0;
        }
        return paras.getVal(key).length();
    }

    private static int getAllAvlLen(Map<LlmMsgParaEnum, Integer> sizes) {
        int allsize = 0;
        for (int size : sizes.values()) {
            allsize = allsize + size;
        }
        return allsize;
    }
}
