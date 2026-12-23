package org.farm2.service.dto;

import lombok.Data;

import java.util.List;

/**
 * 附件知识（通过附件创建知识的封装）
 * <p>
 * isBatch 区分"单条上传"与"批量上传"两种调用场景：
 * - false（默认）：单条上传，普通用户（具备 wknow.add 权限 + 目标分类写权限）即可调用
 * - true：批量上传，仅 super admin 可调用（前端批量页面统一传 true）
 * <p>
 * 不传该字段时走单条分支，行为兼容历史调用。
 */
@Data
public class FileKnowDto {
    private String fileId;
    private String title;
    private List<String> typeIds;
    private List<String> tagKeys;
    private boolean isBatch;
}
