package org.farm2.llm.material;

import lombok.Data;
import org.farm2.llm.enums.AiMaterialModel;

/**
 * 参考资料
 */
@Data
public class AiMaterial {
    private AiMaterialModel model;//资料类型
    private String text;//资料正文
    private String title;
    private String id;
    private String url;//资料引用地址

    public AiMaterial() {
        super();
    }

    public AiMaterial(AiMaterialModel model, String text) {
        this.model = model;
        this.text = text;
    }
}
