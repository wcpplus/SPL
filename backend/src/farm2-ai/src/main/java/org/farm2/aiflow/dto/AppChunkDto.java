package org.farm2.aiflow.dto;

import lombok.Data;
import org.farm2.aiflow.app.model.SkcChunkApp;

/**
 * 封装chunk素材（通过该素材生成Chunk）
 */
@Data
public class AppChunkDto {
    String text;
    SkcChunkApp app;
}
