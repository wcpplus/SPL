package org.farm2.hr.dto.importdto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 员工导入确认结果。
 *
 * @author SPL
 */
@Data
public class ImportConfirmResultDto {

    private int successCount;
    private int newCount;
    private int updateCount;
    private int skipCount;
    private int failCount;

    /** 写入期失败行（正常为 0：预检已拦截；仅并发数据变动等极端情况下出现，可下载回执） */
    private List<ImportFailRowDto> failures = new ArrayList<>();

    /** 回执数据列标题（与 failures[].values 对齐，含前两列"Excel行号/错误信息"之外的原始列） */
    private List<String> dataTitles = new ArrayList<>();

    @Data
    public static class ImportFailRowDto {
        private Integer rowNo;
        private String loginname;
        private String message;
        /** 与导入模板数据列顺序对齐的原始值 */
        private List<String> values;
    }
}
