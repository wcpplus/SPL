package org.farm2.social.dto.web;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 待发送消息
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class SkcMsgDto {
    private String title;
    private String content;
    private String userKey;
}
