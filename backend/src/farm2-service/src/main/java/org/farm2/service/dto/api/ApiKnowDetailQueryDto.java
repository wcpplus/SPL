package org.farm2.service.dto.api;

import lombok.Data;

import java.util.List;

/**
 * 接口：知识详情查询 - 请求参数
 *
 * @author cbtg自动生成
 */
@Data
public class ApiKnowDetailQueryDto {
    /**
     * 知识id列表（必填，最多 50 个，超出会被截断）。
     * 列表中接口用户无阅读权限或不存在的知识会被静默跳过，不在返回中出现。
     */
    private List<String> knowIds;
}
