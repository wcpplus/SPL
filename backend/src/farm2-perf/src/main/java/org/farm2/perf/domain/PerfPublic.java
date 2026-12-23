package org.farm2.perf.domain;

import lombok.Data;

/**
 * 对外公示名单行（P5-R2，对应表 perf_public，详设 §9.2）。
 * 一个周期一张考核表至多一行（uk_perf_public_sheet）；请求体只传 sheetId，
 * OBJKEY/OBJNAME/ORGID/ORGNAME 全部由服务端从考核表快照解析，前端不可篡改。
 * OBJKEY 仅服务端鉴权/审计使用，禁止进入公开 DTO。
 *
 * @author farm2-perf
 */
@Data
public class PerfPublic {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 骨架状态（恒 1） */
    private String state;
    private String note;
    /** 所属周期 */
    private String cycleid;
    /** 被公示考核表 */
    private String sheetid;
    /** 被考核人 loginname（仅服务端使用，不进公开 DTO） */
    private String objkey;
    /** 姓名快照（保存时从考核表冗余） */
    private String objname;
    /** 机构快照 ID，无则 NONE */
    private String orgid;
    /** 公示机构名快照，可空 */
    private String orgname;
}
