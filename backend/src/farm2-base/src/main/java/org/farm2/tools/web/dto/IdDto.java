package org.farm2.tools.web.dto;

import lombok.Data;
import lombok.Getter;
import lombok.Setter;

/**
 * 封装id
 */
@Data
public class IdDto {
    @Setter
    @Getter
    private String id;
    private Boolean cacheAble;
    @Setter
    @Getter
    private Boolean isLazyload;
    private Integer num;

    public Boolean getCacheAble() {
        if (cacheAble == null) {
            return true;
        } else {
            return cacheAble;
        }
    }
}
