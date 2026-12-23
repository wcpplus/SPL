package org.farm2.external.channel.wecom;

import lombok.extern.slf4j.Slf4j;
import org.farm2.external.channel.MessageChannel;
import org.springframework.stereotype.Component;

/**
 * 企微 Message Channel 实现（占位）
 * <p>
 * v0.4.1 暂不实现消息发送，保留接口占位。
 *
 * @author wecom-integration 2026-08-29
 */
@Component
@Slf4j
public class WecomMessageChannel implements MessageChannel {

    @Override
    public void sendText(String exuserid, String content) {
        throw new UnsupportedOperationException(
                "WecomMessageChannel.sendText v0.4.1 不实现，预留接口");
    }
}
