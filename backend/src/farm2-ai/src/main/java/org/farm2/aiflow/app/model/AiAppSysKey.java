package org.farm2.aiflow.app.model;

import lombok.Data;
import org.farm2.aiflow.app.enums.AiAppKeyIdEnums;

/**
 * 约定系统智能应用KEYS
 */
@Data
public class AiAppSysKey {
    private String title;
    private String describe;
    private String key;

    public AiAppSysKey(AiAppKeyIdEnums key) {
        this.title = key.getTitle();
        this.describe = key.getDescribe();
        this.key = key.name();
    }
}
