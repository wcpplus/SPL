package org.farm2.service.tools.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 种子导出可选项（meta 面板一行） */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class SeedOption {
    private String id;
    private String label;
    /** 补充说明（如分类/状态/归属） */
    private String sub;
}
