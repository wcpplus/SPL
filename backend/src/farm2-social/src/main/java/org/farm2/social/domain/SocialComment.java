package org.farm2.social.domain;

import lombok.Data;

/**评论表 
 * @author cbtg自动生成  2025-4-21 11:09:29 
 */
@Data
public class SocialComment {
    private String id;
    private String cuserkey;
    private String state;
    private String note;
    private String ctime;
    private String content;
    private Integer upnum;
    private Integer downnum;
    private String parentid;
    private String rid;
    private String appid;
    private String appmodel;
}