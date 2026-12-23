package org.farm2.skc.dto.web;

import lombok.Data;

import java.util.List;

/**
 * 系统标签（如果不添加allPath，在检索结果中就不会展示，但是可做权限过滤）
 *
 * @author cbtg自动生成  2025-2-11 15:32:01
 */
@Data
public class WebTypeDto {
    //1系统绑定，2系统可选，3自定义,0特殊标签
    private String name;
    private String id;
    private List<WebTypeDto> allPath;
}