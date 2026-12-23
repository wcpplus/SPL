package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 门户合同列表行内的合同附件元数据（台账富化 FILES 裁剪，仅预览/下载所需列）。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalContractFileDto {

    /** 资源文件 id（预览/下载据此取文件） */
    private String id;
    private String title;
    private String filename;
    private String exname;
}
