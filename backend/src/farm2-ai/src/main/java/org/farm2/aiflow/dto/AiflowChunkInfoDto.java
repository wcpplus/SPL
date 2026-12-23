package org.farm2.aiflow.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 素材切片信息
 *
 * @author cbtg自动生成  2026-3-6 11:56:23
 */
@Data
@NoArgsConstructor
public class AiflowChunkInfoDto {
    //@RegExValidator(type = ValidType.loginName)//自定义校验方法

    private String id;

    private String ctime;

    private String cuserkey;

    private String state;

    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;

    @Size(min = 0, max = 64, message = "{farm2.validate.template.size}")
    private String appmodel;

    private String appid;

    private String fileid;
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String apptitle;

    private String apputime;

    private Integer partno;

    private Integer partall;

    private String flowid;
    private String chunktext;

    private String indexstate;

    private byte[] embedding;

    private Integer embsize;

    private String embmodel;
}