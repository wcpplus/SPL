package org.farm2.flow.engine.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 字段/明细组的上下文绑定（PARAS.fieldBinds / detailBinds 的值）。
 *
 * @author SPL
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class FieldBind {
    /** 绑定的上下文 key（写入/回显取值口径） */
    private String bind;
    /** 可编辑字段初值的上下文 key（仅 fieldBinds 用；JSON 键为 default——Java 保留字） */
    @JsonProperty("default")
    private String defaultkey;
}
