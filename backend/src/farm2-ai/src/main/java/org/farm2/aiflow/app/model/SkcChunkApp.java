package org.farm2.aiflow.app.model;

import lombok.Data;
import org.farm2.base.event.enums.F2EObjectT;

import java.util.List;

/**
 * 在创建chunk时，封装来源对象的信息，如果是附件也要添加fileid信息
 */
@Data
public class SkcChunkApp {
    /**
     * APPMODEL             varchar(64) comment '知识附件、问答等',
     * APPID                varchar(32) comment '知识id或问答id，方便删除',
     * FILEID               varchar(32) comment '如果是附件就传入附件id',
     * APPTITLE             varchar(512) not null comment '来源对象的标题',
     * APPJTYPES            varchar(512) comment '来源对象的分类或板块，用来控制权限和创建索引',
     * APPTAGS              varchar(512) comment '来源对象的标签',
     * APPUTIME             varchar(14) not null comment '源文件更新时间',
     */
    private String appmodel;
    private String appid;
    private String fileid;
    private String apptitle;
    private List<SkcAppTag> tags;
    private List<SkcAppType> types;
    private String apputime;
    private String fileExName;

    public SkcChunkApp(F2EObjectT appmodel, String appid, String apptitle, String apputime, List<SkcAppType> types, String fileid, String fileExName) {
        this.appmodel = appmodel.name();
        this.appid = appid;
        this.apptitle = apptitle;
        this.fileid = fileid;
        this.apputime = apputime;
        this.fileExName = fileExName;
        this.types = types;
    }

    public SkcChunkApp(F2EObjectT appmodel, String appid, String apptitle, String apputime, List<SkcAppType> types) {
        this.appmodel = appmodel.name();
        this.appid = appid;
        this.apptitle = apptitle;
        this.fileid = "NONE";
        this.apputime = apputime;
        this.types = types;
    }


}
