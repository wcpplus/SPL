package org.farm2.skc.dto;

import lombok.Data;

import java.util.List;

/**
 * 封装权限删除信息
 */
@Data
public class SkcDelPermDto {
    private List<String> ids;
    private Boolean isLoadSub;
    private Boolean isLoadParent;
}
