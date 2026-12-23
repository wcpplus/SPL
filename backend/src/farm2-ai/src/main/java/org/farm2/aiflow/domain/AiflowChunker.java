package org.farm2.aiflow.domain;

import lombok.Data;
import org.farm2.aiflow.app.paras.model.JsonParamFieldModel;

import java.util.List;

/**素材切片器 
 * @author cbtg自动生成  2026-3-4 17:37:36 
 */
@Data
public class AiflowChunker {
    private String id;
    private String ctime;
    private String etime;
    private String euserkey;
    private String cuserkey;
    private String state;
    private String note;
    private String name;
    private String classkey;
    private String paras;
    private Integer sucnum;
    private Integer errnum;
    private String flowid;
}