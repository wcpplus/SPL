package org.farm2.auth.domain;

import lombok.Data;

/**事件日志 
 * @author cbtg自动生成  2026-2-23 18:43:15 
 */
@Data
public class EventStats {
    private String id;
    private String actiontype;
    private String objtype;
    private String ymd;
    private String ym;
    private String y;
    private Integer eventcount;
    private String etime;
}