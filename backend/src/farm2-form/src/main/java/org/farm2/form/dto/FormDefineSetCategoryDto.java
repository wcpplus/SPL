package org.farm2.form.dto;

import lombok.Data;

import java.util.List;

/**
 * 表单定义批量设置分类入参
 *
 * @author SPL
 */
@Data
public class FormDefineSetCategoryDto {
    private List<String> ids;
    /** 目标分类 form_category.ID；NONE=移到未分类 */
    private String categoryid;
}
