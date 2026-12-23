package org.farm2.service.dto.api;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 接口：删除操作结果。
 * <p>
 * 删除分类/标签会解绑知识上的对应关联（沿用后台既有级联行为，不拦截），
 * {@link #affectedKnowCount} 用于告知调用方本次删除影响了多少条知识关联，便于其知情/同步。
 *
 * @author cbtg
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ApiDeleteResultDto {
    /**
     * 被删除的分类/标签/类别 id。
     */
    private String id;

    /**
     * 受影响的知识关联数量：
     * 删分类 = 解绑的知识-分类关联行数；删标签 = 清除的知识-标签关联行数；删类别 = 0（类别不直接挂知识）。
     */
    private int affectedKnowCount;
}
