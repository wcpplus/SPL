package org.farm2.perf.domain;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 考核表：每个被考核对象（人/机构）在一个周期内一张。
 * 对应表 perf_sheet；SSTATE 九态见域模型 §7.2。
 * ORGID/POSTID/MGRKEY 均为启动时点快照（域模型 §7.3 调岗不重算）；
 * MGRKEY 仅供目标确认，开窗找评价上级是另一时点活体链，两时点刻意分离。
 *
 * @author farm2-perf
 */
@Data
public class PerfSheet {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String cusername;
    private String eusername;
    /** 骨架状态（恒 1；移除=物理删级联七表） */
    private String state;
    /** 本期备注（启动向导临时剔除/加人说明写此） */
    private String note;
    /** 所属周期 */
    private String cycleid;
    /** 被考核员工 loginname */
    private String objkey;
    /** 被考核对象姓名/机构名（启动时冗余） */
    private String objname;
    /** 考核时点机构快照ID */
    private String orgid;
    /** 机构名快照 */
    private String orgname;
    /** 考核时点主岗快照ID */
    private String postid;
    /** 主岗名快照 */
    private String postname;
    /** 启动时点直属上级 loginname 快照；NONE=无上级，只能管理员强制确认 */
    private String mgrkey;
    /** 表态：1待目标确认、2执行中、3待评价、4评价中、5待校准、6待点评面谈、7待本人确认、8已完成、9特殊处理 */
    private String sstate;
    /** 综合得分（重算回写，4 位小数） */
    private BigDecimal totalscore;
    /** 乐观锁版本（CAS 重算冲突重试一轮） */
    private Integer revision;
    /** 负荷与价值系数（默认 1；{sheet.coef} 仅公式显式引用时参与） */
    private BigDecimal coef;
    /** 校准后等次 key（P5；锁定值，重算不覆盖） */
    private String grade;
    /** 校准前等次（P5） */
    private String origrade;
    /** 分布范围内排位（P5） */
    private Integer rankno;
    /** 冻结离职/应出分判定与当前定档解释（P5） */
    private String resultjson;
    /** 特殊处理：0正常、1试用期不定档、2病事假超半年、3立案未结、4其他 */
    private String exempttype;
    /** 本人目标确认：1已确认、0未确认 */
    private String selfconfirm;
    /** 本人确认时间 */
    private String selfconfirmtime;
    /** 上级复核：1已复核、0未复核 */
    private String mgrconfirm;
    /** 上级复核时间 */
    private String mgrconfirmtime;
    /** 周期归档时生成的人员级轻量过程统计摘要；非归档为空 */
    private String archstatjson;
}
