package org.farm2.service.tools.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 版本类配套语句参数（拍板②）：导出版本行之前，先把同定义下其他"当前发布"行置历史。
 * 生成 UPDATE <table> SET STATE='9' WHERE <defineColumn>=? AND STATE='1' AND ID<>?（可重复执行）。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class SeedVersionPurge {
    private String table;
    private String defineColumn;
    private String defineId;
    /** 本次导出的新版行 ID（置历史时排除它） */
    private String keepId;
}
