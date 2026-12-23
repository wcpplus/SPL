package org.farm2.hr.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 劳动合同台账入参 DTO
 *
 * @author farm2-hr
 */
@Data
@NoArgsConstructor
public class HrContractDto {

    private String id;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 64, message = "{farm2.validate.template.size}")
    private String userkey;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 64, message = "{farm2.validate.template.size}")
    private String cttype;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 128, message = "{farm2.validate.template.size}")
    private String ctno;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 8, message = "{farm2.validate.template.size}")
    private String ctstart;

    /** 空/缺省=无固定期限（服务端归一 'NONE'） */
    @Size(min = 0, max = 8, message = "{farm2.validate.template.size}")
    private String ctend;

    /** 空/缺省=未解除（服务端归一 'NONE'） */
    @Size(min = 0, max = 8, message = "{farm2.validate.template.size}")
    private String ctterminate;

    /** 附件文件 id 的 JSON 数组（前端 profile_file_field 提交） */
    private String ctfiles;

    @Size(min = 0, max = 1024, message = "{farm2.validate.template.size}")
    private String ctnote;

    private String state;

    /** 来源（流程动作传入 'FLW:实例ID'；手工登记留空归一 'NONE'） */
    @Size(min = 0, max = 64, message = "{farm2.validate.template.size}")
    private String srckey;

    /** 附件元数据（详情端点回显附加，不入库；键：id/title/filename/exname/filesize） */
    private java.util.List<java.util.Map<String, Object>> files;
}
