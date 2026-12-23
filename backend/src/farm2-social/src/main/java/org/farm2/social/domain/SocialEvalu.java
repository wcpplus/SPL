package org.farm2.social.domain;

import lombok.Data;

/**用户评价明细（同一用户对同一应用对象仅一条，评价后可随时修改，修改时覆盖旧分）
 */
@Data
public class SocialEvalu {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String appid;
    private String appmodel;
    private Integer point;
}
