package org.farm2.form.dto;

import lombok.Data;

import java.util.List;

/**
 * 表单定义批量删除入参
 *
 * @author SPL
 */
@Data
public class FormDefineDelDto {
    /** 待删除的定义 ID 列表 */
    private List<String> ids;
}
