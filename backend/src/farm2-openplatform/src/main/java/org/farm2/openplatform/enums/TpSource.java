package org.farm2.openplatform.enums;

/**
 * 开放平台渠道
 *
 * @author farm2-openplatform
 */
public enum TpSource {
    /**
     * 企业微信
     */
    WECOM("企业微信"),
    /**
     * 钉钉
     */
    DINGTALK("钉钉"),
    ;

    private final String title;

    TpSource(String title) {
        this.title = title;
    }

    public String getTitle() {
        return title;
    }
}
