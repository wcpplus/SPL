package org.farm2.form.dto;

import lombok.Data;

/**
 * 表单发布结果
 *
 * @author SPL
 */
@Data
public class FormPublishResultDto {
    /** 新发布表单版本 ID */
    private String id;
    /** 新版本号 */
    private Integer version;

    public FormPublishResultDto(String id, Integer version) {
        this.id = id;
        this.version = version;
    }
}
