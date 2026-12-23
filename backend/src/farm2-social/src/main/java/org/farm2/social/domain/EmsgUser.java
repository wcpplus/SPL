package org.farm2.social.domain;

import lombok.Data;

/**事件消息接收人
 * @author cbtg自动生成  2026-5-12 21:37:28
 */
@Data
public class EmsgUser {
    private String id;
    private String receivertype;
    private String receiverkey;
    private String emsgeventid;
    /**
     * 是否跳过操作人：1-跳过，0-不跳（默认，v0.9.0 起）。
     * 仅在 WebUserMsgService.getMsgUserKeys 解析层过滤"actor == receiver"；
     * 不在 EventSendMessagesHandle 入口兜底（理由见 ADR-0018）。
     * 详见 social-domain-overview.md §4.5。
     */
    private String skipself;
    private String ctime;
    private String cuserkey;
}