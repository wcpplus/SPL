package org.farm2.social.domain;

import lombok.Data;

/**社交属性信息 
 * @author cbtg自动生成  2025-4-21 11:00:49 
 */
@Data
public class SocialInfo {
    private String id;
    private String note;
    private Integer commentnum;
    private Integer evalunum;
    private Integer evalusum;
    private Integer visitnum;
    private Integer sharenum;
    private Integer joinnum;
    private Integer booknum;
    private Integer favornum;
    private Integer versionnum;
    private String appid;
    private String appmodel;
}