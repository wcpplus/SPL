package org.farm2.skc.utils.domain;

import lombok.Data;
import org.farm2.skc.domain.SkcKnowFile;

import java.util.List;

@Data
public class FarmHtmlFileInfo {
    private String html;
    private List<SkcKnowFile> files;
}
