package org.farm2.llm.dto;

import lombok.Data;

/**
 * 封装测试消息
 */
@Data
public class TestMsgDto {
    private String msg;//对话消息
    private String fileId;
    private String clientId;//客户端id
    private String talkKey;//对话缓存关键字
    private String userKey;
}
