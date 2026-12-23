package org.farm2.wdap.domain;

import lombok.Data;

/**转换任务 
 * @author cbtg自动生成  2025-1-25 9:21:04 
 */
@Data
public class WdapTask {
    private String id;
    private String fileid;
    private String pstate;
    private String logjson;
    private String etime;
    private String ctime;
    private String note;
    private String serverid;
    /**
     * 非表字段：由 queryData() LEFT JOIN FARM2_RESOURCE_FILE 注入，用于列表/摘要展示。
     * DAO 层写入时会被 generateSelectFields 忽略。
     */
    private String title;
}