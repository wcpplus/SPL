package org.farm2.external.channel;

/**
 * 外部系统消息 Channel 接口
 * <p>
 * 未来扩展：发文本 / 发卡片 / 发文件等。
 * v0.4.1 暂不实现，保留接口。
 *
 * @author wecom-integration 2026-08-29
 */
public interface MessageChannel {

    /**
     * 发送文本消息给指定外部用户
     */
    void sendText(String exuserid, String content);
}
