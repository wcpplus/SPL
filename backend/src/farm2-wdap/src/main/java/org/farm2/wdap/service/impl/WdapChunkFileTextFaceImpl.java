package org.farm2.wdap.service.impl;

import org.farm2.aiflow.app.face.ChunkFileTextFace;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.wdap.convertor.filemode.impl.TextFileMode;
import org.farm2.wdap.service.WdapExtendFileServiceInter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;

/**
 * {@link ChunkFileTextFace} 的 wdap 模块实现：附件经 TextFileMode 转换链产出纯文本文件。
 * ai-flow 经此接口消费附件文本，不直接依赖本模块（依赖方向：farm2-wdap → farm2-ai）。
 */
@Service
public class WdapChunkFileTextFaceImpl implements ChunkFileTextFace {
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;
    @Autowired
    private WdapExtendFileServiceInter wdapExtendFileServiceImpl;

    @Override
    public File toTextFile(ResourceFile rfile) {
        return new TextFileMode().getFile(rfile, resourceFileServiceImpl);
    }

    @Override
    public String getExtendFileText(String fileId) {
        return wdapExtendFileServiceImpl.getFileText(fileId);
    }
}
