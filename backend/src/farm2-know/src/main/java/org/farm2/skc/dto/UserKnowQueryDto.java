package org.farm2.skc.dto;

import lombok.Data;

@Data
public class UserKnowQueryDto {
    private String word;
    private int page;
    private String typeModel;//查询类型如：MY_KNOW：我的知识，MY_JOIN：我的收藏
}
