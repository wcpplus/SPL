package org.farm2.perf.treview.dto;

import lombok.Data;

/**
 * 盘点项目建档/编辑入参。轴配置以 JSON 字符串传入，服务端 parse 校验后落库；
 * 编辑时 revision 承载项目级乐观锁期望值。
 *
 * @author farm2-perf
 */
@Data
public class TreviewSaveDto {
    /** 编辑时必填，建档为空 */
    private String id;
    private String name;
    private String note;
    /** 横轴周期 ID，不绑传 NONE 或空 */
    private String cyclexid;
    /** 纵轴周期 ID，不绑传 NONE 或空 */
    private String cycleyid;
    /** 横轴配置 JSON 字符串 */
    private String axisxjson;
    /** 纵轴配置 JSON 字符串 */
    private String axisyjson;
    /** 圈人条件 JSON 字符串 */
    private String scopesnapjson;
    /** 格子配额 JSON 字符串（key=横档位次,纵档位次） */
    private String quotajson;
    /** 编辑乐观锁期望版本；建档不传 */
    private Integer revision;
}
