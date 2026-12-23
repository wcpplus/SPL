package org.farm2.aiflow.app.flow.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Getter;
import lombok.Setter;

import java.util.List;
@Setter
@Getter
@JsonIgnoreProperties(ignoreUnknown = true)
public class GraphData {
    // Getters and Setters
    private List<Node> nodes;
    private List<Edge> edges;
    private Meta meta;

}
