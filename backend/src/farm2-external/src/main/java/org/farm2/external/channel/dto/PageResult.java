package org.farm2.external.channel.dto;

import lombok.Data;

import java.util.List;

/**
 * 通用分页结果包装（Channel 层）
 * <p>
 * 用于 Channel 接口的分页返回，避免各实现各自定义 Result 类。
 *
 * @author wecom-integration 2026-08-29
 */
@Data
public class PageResult<T> {
    private List<T> items;
    private int total;
    private int offset;
    private int limit;
}
