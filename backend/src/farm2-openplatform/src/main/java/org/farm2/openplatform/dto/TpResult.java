package org.farm2.openplatform.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 渠道取数结果
 * <p>
 * 分页已在模块内闭环：调用方只看到完整列表，<b>无游标、无 nextPage</b>。
 *
 * @author farm2-openplatform
 */
@Data
public class TpResult<T> {

    /**
     * 数据列表
     */
    private List<T> items = new ArrayList<>();

    /**
     * 条数
     */
    private int totalCount;

    /**
     * 构造结果
     *
     * @param items 数据列表
     * @return 结果
     */
    public static <T> TpResult<T> of(List<T> items) {
        TpResult<T> result = new TpResult<>();
        if (items != null) {
            result.setItems(items);
            result.setTotalCount(items.size());
        }
        return result;
    }

    /**
     * 空结果
     *
     * @return 结果
     */
    public static <T> TpResult<T> empty() {
        return new TpResult<>();
    }
}
