package org.farm2.perf.dto.cycle;

import lombok.Data;

/**
 * P6-4 门户 E4：进行中周期轻量分页查询（farm2-service 门户层装配后下发）。
 * 口径固定为 STATE=1、ARCHSTATE=0、CSTATE∈(2..7) 六档，本对象只承载可变条件，
 * 不含待启动(1)/已停止(8)/已归档谓词——那些在 Mapper SQL 内写死，防止调用方绕过。
 *
 * @author SPL
 */
@Data
public class ActiveCycleQuery {

    /** 周期名/所属项目名模糊；服务层 trim 后空白归 null（不加过滤） */
    private String keyword;

    /** 环图图例单档下钻：CSTATE 2~7 之一；null=六档全量。服务层白名单夹取，非法值归 null */
    private String cstate;

    /** 页码（1 起；服务层夹取） */
    private Integer page;

    /** 每页条数（服务层夹取 1~100，默认 20） */
    private Integer pageSize;
}
