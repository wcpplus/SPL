package org.farm2.aiflow.app.face;

import org.farm2.files.domain.ResourceFile;

import java.io.File;

/**
 * 附件文本抽取（依赖倒置接口，由 farm2-wdap 实现并注入）。
 *
 * <p>ai-flow 分块管道需要把知识附件转为纯文本，转换能力在文档转换模块（wdap）；
 * ai-flow 作为基础模块不依赖 wdap，由其实现本接口。</p>
 */
public interface ChunkFileTextFace {

    /**
     * 附件转文本文件（内部走 wdap 的 TextFileMode 转换链）。
     * 返回的 File 可能不存在（无法转换时），调用方需自行判断 exists()。
     */
    File toTextFile(ResourceFile rfile);

    /**
     * 附件的扩展文本（如 wdap ImageAIConvertor 生成的图片描述文本），无则返回 null。
     */
    String getExtendFileText(String fileId);
}
