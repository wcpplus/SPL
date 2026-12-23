package org.farm2.aiflow.app.flow.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

// 对应 node.position
@JsonIgnoreProperties(ignoreUnknown = true)
public class Position {
    private double x;
    private double y;

    public double getX() { return x; }
    public void setX(double x) { this.x = x; }
    public double getY() { return y; }
    public void setY(double y) { this.y = y; }
}