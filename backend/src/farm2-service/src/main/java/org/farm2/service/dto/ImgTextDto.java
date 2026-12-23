package org.farm2.service.dto;

import lombok.Data;

/**
 * 图片文字提取请求参数。
 *
 * <p>两种来源二选一：</p>
 * <ul>
 *   <li>普通图片附件：传 {@link #id}（ResourceFile 主键，32 位）。</li>
 *   <li>PPT/PDF 预览转出的图片册：单页图片并非独立 ResourceFile，
 *       而是磁盘上由一条 WdapExtendFile（filemodel=IMGS_FILE）统一登记的文件，
 *       因此须传 {@link #extendFileId} + {@link #page}（页号，从 1 开始）。</li>
 * </ul>
 */
@Data
public class ImgTextDto {
    /** 普通图片附件的 ResourceFile id。 */
    private String id;
    /** 图片册扩展文件 id（WdapExtendFile.id）。 */
    private String extendFileId;
    /** 图片册页号，从 1 开始。 */
    private Integer page;
}
