package org.farm2.service.dto.api;

import lombok.Data;

/**
 * 接口：用户消息列表项
 *
 * @author cbtg自动生成
 */
@Data
public class ApiMsgItemDto {
    /**
     * 消息id
     */
    private String id;

    /**
     * 消息主题/标题
     */
    private String title;

    /**
     * 消息内容
     */
    private String content;

    /**
     * 发送时间，14位 yyyyMMddHHmmss
     */
    private String ctime;

    /**
     * 读状态：0=未读，1=已读
     */
    private String readState;

    /**
     * 接收人登录名
     */
    private String readUserKey;

    /**
     * 接收人姓名
     */
    private String readUserName;

    /**
     * 接收人备注（来自 LocalUser.note）
     */
    private String readUserNote;
}
