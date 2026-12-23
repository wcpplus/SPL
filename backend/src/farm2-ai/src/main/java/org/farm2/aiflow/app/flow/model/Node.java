package org.farm2.aiflow.app.flow.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Getter;
import lombok.Setter;

@Setter
@Getter
@JsonIgnoreProperties(ignoreUnknown = true)
public class Node {
    // Getters and Setters
    private String id;
    private String type;
    private Position position;
    private NodeData data; // 或者使用 Map<String, Object> data;

}
