package org.farm2.perf.dto.interview;

import lombok.Data;

/** P6-8 单方版：点评人保存点评正文、页面版本和点评面谈日期；被点评人无写口。 */
@Data
public class PerfInterviewParticipantSaveDto {
    private String content;
    /** 当前页面读取的CONTENTREV；服务端锁内及SQL双重校验 */
    private Integer expectedContentRev;
    /** 点评面谈日期 yyyyMMdd，仅点评人可改 */
    private String intvDate;
}
