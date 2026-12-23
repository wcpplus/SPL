package org.farm2.perf.domain;

import lombok.Data;

/** P5 大快照分块 perf_rsnapshot_chunk，同一份逻辑快照共享 SNAPID。 */
@Data
public class PerfRsnapshotChunk {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    private String snapid;
    /** VERSION/APPEAL/LOG */
    private String ownerkind;
    private String ownerid;
    private Integer chunkno;
    private String content;
}
