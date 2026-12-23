package org.farm2.files.domain.ex;

import lombok.Data;
import org.farm2.files.utils.FarmFileTypeEnum;

@Data
public class FarmFile {
    private String fileid;
    private String exname;
    private String type;
    private String mark;

    public FarmFile(String fileid, FarmFileTypeEnum type) {
        this.fileid = fileid.trim();
        this.type = type.getKey();
    }

    public FarmFile() {
    }
}
