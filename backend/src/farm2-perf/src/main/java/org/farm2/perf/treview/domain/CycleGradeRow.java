package org.farm2.perf.treview.domain;

import lombok.Data;

/**
 * 周期正式参与人等次行（publishedParticipant 谓词，TR-31 导入与自动落格共用）。
 * 谓词两分支：正常完成（EXEMPTTYPE=0 且 SSTATE∈7,8 且非离职）∪ 依法不定档（EXEMPTTYPE≠0 且 SSTATE=9）；
 * 离职（resultjson.resigned=true）与无 sheet 者自然不在集合内。
 *
 * @author farm2-perf
 */
@Data
public class CycleGradeRow {
    private String objkey;
    private String objname;
    /** 校准后等次 key；依法不定档/未入档为 NULL */
    private String grade;
    /** 特殊处理：0正常、1试用期不定档、2病事假超半年、3立案未结、4其他 */
    private String exempttype;
    /** 表态：…7待本人确认、8已完成、9特殊处理 */
    private String sstate;
    /** 含 resigned 离职标记的结果 JSON */
    private String resultjson;
    private String orgid;
    private String orgname;
    private String postid;
    private String postname;
}
