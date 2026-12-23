package org.farm2.hr.dto.importdto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 导入预检单行结果。
 *
 * @author SPL
 */
@Data
public class ImportPreviewRowDto {

    /** Excel 物理行号（从 1 起，含表头） */
    private Integer rowNo;
    private String loginname;
    private String name;
    /** NEW 新建 / UPDATE 更新（库内已有登录名）；有错误时为 null */
    private String action;
    /** 阻断性错误（有则该行不可导入） */
    private List<String> errors = new ArrayList<>();
    /** 非阻断提示（如更新行不处理员工状态） */
    private List<String> warnings = new ArrayList<>();

    public void addError(String message) {
        errors.add(message);
    }

    public void addWarning(String message) {
        warnings.add(message);
    }
}
