package org.farm2.hr.dto.importdto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 员工导入确认入参（预检通过后）。
 *
 * @author SPL
 */
@Data
public class ImportConfirmDto {

    /** 预检时上传的文件 ID（api/files/upload 返回）；服务端重新解析校验后写入 */
    @NotBlank
    private String fileId;

    /** 库内已存在登录名的处理：UPDATE 更新（默认）/ SKIP 跳过；文件内重名始终判错 */
    private String dupStrategy;

    public boolean isSkip() {
        return "SKIP".equalsIgnoreCase(dupStrategy);
    }
}
