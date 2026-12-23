package org.farm2.service.dto;

import lombok.Data;

import java.util.List;

/**
 * 封装一个分享到消息的参数
 */
@Data
public class ShareToMsgDto {
    private String appId;
    private String appModel;
    private List<String> roleKeys;
}
