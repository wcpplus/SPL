package org.farm2.perf.domain;

import lombok.Data;

/**
 * 申诉工单（P5-R3，对应表 perf_appeal，详设 §9.3 + §20.3 增量列）。
 *
 * <p>同考核表允许多条 1 态排队，同时仅一条 WORKGUARD='1' 进 2/3 修改通道
 * （uk_perf_appeal_work 借 InnoDB 唯一索引多 NULL 共存兜底）。
 * OBJKEY 仅服务端鉴权/审计，禁止进入本人端 DTO；状态码与来源码见 PerfAppealConstants。
 *
 * @author farm2-perf
 */
@Data
public class PerfAppeal {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 骨架状态（恒 1） */
    private String state;
    private String note;
    /** 周期 ID */
    private String cycleid;
    /** 考核表 ID */
    private String sheetid;
    /** 被考核人 loginname（仅服务端鉴权，不进本人 DTO） */
    private String objkey;
    /** 被考核人姓名冗余 */
    private String objname;
    /** 申诉理由（封顶 4000 字，removeEmoji） */
    private String reason;
    /** 1本人提交/2受理台代登记 */
    private String source;
    /** SELF/PHONE/OFFLINE/EMAIL/OTHER */
    private String contactway;
    /** 代登记原因；SOURCE=2 必填 */
    private String proxyreason;
    /** 1待受理/2待处理/3处理中/4已办结/5已终止 */
    private String astate;
    /** 当前处理人 loginname */
    private String resolverkey;
    /** 处理人姓名冗余 */
    private String resolvername;
    /** 受理截止时刻快照（复制 cycle.APPEALEND，varchar14） */
    private String deadline;
    /** 草稿快照定位（字节数/块数/SHA-256/schemaVersion）；大内容存 perf_rsnapshot_chunk */
    private String draftmetajson;
    /** 草稿基于的全场 RESULTREV；每次保存锁内重盖续命 */
    private Integer draftrev;
    /** 草稿编辑版本，单工单只增不减不清零 */
    private Integer drafteditrev;
    /** 最后草稿时间 */
    private String drafttime;
    /** 办结处理意见（封顶 4000 字） */
    private String result;
    /** 正常办结时间；终止保持 NULL */
    private String finishtime;
    /** 终止时间（撤回/作废/强停共用） */
    private String canceltime;
    /** 终止原因（512 字） */
    private String cancelreason;
    /** 终止来源：SELF/DESK/STOP；非终态 NULL */
    private String cancelsource;
    /** 唯一办结版本 ID；终止保持 NONE */
    private String versionid;
    /** 2/3 态为 1 其余 NULL；同 sheet 修改通道守卫 */
    private String workguard;
    /** 线下告知情况数组 JSON（方式/时间/经办人） */
    private String notifyjson;
    /** 证据附件注册清单锚点 JSON；物理归属走 files 的 PERF_APPEAL 类型 */
    private String evidencejson;
}
