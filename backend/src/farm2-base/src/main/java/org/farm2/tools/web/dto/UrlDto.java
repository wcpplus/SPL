package org.farm2.tools.web.dto;

import lombok.Getter;
import lombok.Setter;

/**
 * 封装id
 */
public class UrlDto {
    @Setter
    @Getter
    private String url;

    @Setter
    @Getter
    private String baseUrl;

    @Setter
    @Getter
    private String key;
    @Setter
    @Getter
    private Boolean isOnlyContent;


}
