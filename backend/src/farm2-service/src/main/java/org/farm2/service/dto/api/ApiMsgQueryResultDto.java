package org.farm2.service.dto.api;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 接口：用户消息列表（带分页）
 *
 * @author cbtg自动生成
 */
@Data
public class ApiMsgQueryResultDto {
    private int page;
    private int pageSize;
    private int totalSize;
    private int totalPage;
    private List<ApiMsgItemDto> data = new ArrayList<>();
}
