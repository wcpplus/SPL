package org.farm2.files.utils.domain;

import lombok.Data;
import org.farm2.files.domain.ex.FarmFile;
import org.farm2.files.dto.ResourceFileDto;

import java.util.List;

@Data
public class ResourceHtmlFileInfo {
    private String html;
    private List<FarmFile> files;//新增附件
    private List<FarmFile> delFiles;//删除附件
}
