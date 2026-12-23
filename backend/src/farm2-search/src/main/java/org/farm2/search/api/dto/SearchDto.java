package org.farm2.search.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class SearchDto {
    //@RegExValidator(type = ValidType.loginName)//自定义校验方法
    //@NotBlank(message = "{farm2.validate.template.notnull}")
    private String word;
    private List<SearchLimitDto> limits;
    private int page;
    private String model;//KNOW_DOC/FILE\
    private String clientId;//AI客户端id
    private int pagesize;
    /**
     * 结构化标签 key 过滤（精确匹配 tagKeys KEYWORD 字段，替代旧的 word 里 "TAG-xxx" 拼接）。
     * 后端读取优先级：顶层 tagKeys 优先，fallback 到 limits 中 model=TAGS 的值。
     */
    private List<String> tagKeys;
    /**
     * 结构化分类 id 过滤（精确匹配 typeIds 多值 KEYWORD 字段，替代旧的 word 里 "TYPE-xxx" 拼接）。
     * 后端读取优先级：顶层 typeIds 优先，fallback 到 limits 中 model=TYPES 的值。
     */
    private List<String> typeIds;
}
