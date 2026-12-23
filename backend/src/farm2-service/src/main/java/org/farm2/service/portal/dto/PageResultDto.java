package org.farm2.service.portal.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 门户列表弹窗统一分页返回（对齐前端 PageResult&lt;T&gt;）。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PageResultDto<T> {

    private List<T> data;
    private int totalSize;
    private int page;
    private int pageSize;
}
