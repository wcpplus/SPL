package org.farm2.perf.treview.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 某成员人才标签全量保存入参：tagKeys 为保存后的目标集合，空数组表示全部撤销。
 *
 * @author farm2-perf
 */
@Data
public class TreviewTagSaveDto {
    private String treviewId;
    private String memberKey;
    private List<String> tagKeys = new ArrayList<>();
}
