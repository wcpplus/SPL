package org.farm2.flow.dto;

import lombok.Data;

/**
 * 附件元数据视图（办理窗 fileMetas 元素；结构兼容前端渲染组件的 FileMeta）。
 *
 * @author SPL
 */
@Data
public class FileMetaView {
    private String id;
    private String title;
    private String filename;
    private String exname;
    private Long filesize;
}
