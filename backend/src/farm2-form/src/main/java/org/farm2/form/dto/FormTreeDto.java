package org.farm2.form.dto;

import lombok.Data;

import java.util.List;

/**
 * 表单树（草稿/发布整树读写的请求与响应）
 *
 * @author SPL
 */
@Data
public class FormTreeDto {
    /** 表单版本行 ID（响应返回；请求可空） */
    private String id;
    /** 版本号（响应返回：发布版本从1递增，草稿为0；请求可空） */
    private Integer version;
    private String note;
    private List<FormGroupNodeDto> groups;
}
