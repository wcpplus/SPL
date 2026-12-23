package org.farm2.llm.utils;

/**
 * 在同步时候，处理提示词的回调接口
 */
public interface AiSyncMsgHandle {
    void handle(String msg);
}
