package org.farm2.aiflow.domain;

import lombok.Data;

/**
 * 素材切片信息
 *
 * @author cbtg自动生成  2026-3-6 11:56:23
 */
@Data
public class AiflowChunkInfo {
    private String id;
    private String ctime;
    private String cuserkey;
    private String state;
    private String note;
    private String appmodel;
    private String appid;
    private String fileid;
    private String apptitle;
    private String apputime;
    private Integer partno;
    private Integer partall;
    private String chunktext;
    private String indexstate;
    private String flowid;
    private byte[] embedding;
    private Integer embsize;
    private String embmodel;
}