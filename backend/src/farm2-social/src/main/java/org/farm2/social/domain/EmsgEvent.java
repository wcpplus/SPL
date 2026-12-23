package org.farm2.social.domain;

import lombok.Data;

/**事件消息规则 
 * @author cbtg自动生成  2026-5-12 21:35:52 
 */
@Data
public class EmsgEvent {
    private String id;
    private String state;
    private String note;
    private String name;
    private String objecttype;
    private String actiontype;
    private String msgtitle;
    private String msgcontent;
}