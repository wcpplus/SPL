package org.farm2.social.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**社交属性信息 
 * @author cbtg自动生成  2025-4-21 11:00:49 
 */
@Data
@NoArgsConstructor
public class SocialInfoDto {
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
    private boolean userjoin;
    /**当前登录用户的评分（0表示未评价，评价后可随时修改）*/
    private Integer mypoint;
}