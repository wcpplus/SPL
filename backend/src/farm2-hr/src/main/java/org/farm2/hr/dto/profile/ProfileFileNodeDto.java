package org.farm2.hr.dto.profile;

import lombok.Data;

/**
 * 档案附件节点（文件元数据）
 *
 * @author SPL
 */
@Data
public class ProfileFileNodeDto {
    private String id;
    private String title;
    private String filename;
    private String exname;
    private Long filesize;
}
