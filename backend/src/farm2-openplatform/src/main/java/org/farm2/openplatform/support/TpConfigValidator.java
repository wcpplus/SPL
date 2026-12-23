package org.farm2.openplatform.support;

import jakarta.annotation.PostConstruct;
import org.farm2.openplatform.channel.TpChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 启动期配置校验
 * <p>
 * 规则：<b>渠道 state=true 但缺凭据 → 启动即失败</b>，并明确列出缺失项，
 * 避免"参数开了但拉不动、问题拖到运行期才暴露"。
 * <p>
 * 渠道未启用时不校验凭据、不装配任何拉取行为，对现有系统零影响。
 *
 * @author farm2-openplatform
 */
@Component
public class TpConfigValidator {

    private static final Logger log = LoggerFactory.getLogger(TpConfigValidator.class);

    @Autowired
    private List<TpChannel> channelList;
    @Autowired
    private TpConfig tpConfig;

    @PostConstruct
    public void validate() {
        int enabledCount = 0;
        for (TpChannel channel : channelList) {
            if (!channel.enabled()) {
                continue;
            }
            enabledCount++;
            tpConfig.validateCredentials(channel.source());
        }
        log.info("[开放平台] 启动期配置校验通过，已启用渠道 {} 个", enabledCount);
    }
}
