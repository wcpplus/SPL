package org.farm2.service.dto;

import lombok.Data;

/**
 * 业务信息封装
 */
@Data
public class AppInfoDto {
    private String id;
    private String title;
    private String url;
    private String userKey;
}
