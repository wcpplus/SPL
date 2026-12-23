package org.farm2.service.dto.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 接口：知识上传 - 请求参数
 * <p>
 * 用于通过 Bearer Token 由外部系统上传/更新知识。
 * 新建与更新的定位优先级：
 * <ol>
 *     <li>传了 {@code id} → 直接作为更新目标</li>
 *     <li>否则传了 {@code syncid} 且已存在同 syncid 的知识 → 取其 id 作为更新目标（幂等）</li>
 *     <li>都未命中 → 新建（新建时会把 syncid 写入知识，供下次定位）</li>
 * </ol>
 *
 * @author cbtg自动生成
 */
@Data
public class ApiKnowUploadDto {
    /**
     * 知识id，可选。传了则直接更新该知识
     */
    private String id;

    /**
     * 外部系统同步id，可选。id 为空时用它定位已存在的知识（幂等），命中则更新、未命中则新建
     */
    private String syncid;

    /**
     * 知识标题，必填，最大 256 字
     */
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(max = 256, message = "{farm2.validate.template.size}")
    private String title;

    /**
     * 正文，必填。
     * <p>
     * 格式由 {@link #contentFormat} 指定：默认 html；为 md 时，服务端会先将其转换为 html 再保存
     * （系统底层富文本为 html 格式）。
     */
    @NotBlank(message = "{farm2.validate.template.notnull}")
    private String text;

    /**
     * 正文格式，可选，取值 {@code html}（默认）或 {@code md}。
     * <p>
     * 为 {@code md} 时，服务端把 {@link #text} 按 markdown 解析并转成 html 后保存；
     * 为空或 {@code html} 时按原样作为 html 富文本处理。大小写不敏感。
     */
    private String contentFormat;

    /**
     * 所属分类id列表，必填，支持多选（写入权限校验对象；当前版本审批模块已移除，知识提交即发布，无审核任务）
     */
    @NotEmpty(message = "{farm2.validate.template.notnull}")
    private List<String> typeIds;

    /**
     * 标签key列表，可选（关联已有标签或新建）
     */
    private List<String> tagKeys;

    /**
     * 简述/摘要，可选，最大 512 字
     */
    @Size(max = 512, message = "{farm2.validate.template.size}")
    private String docdescribe;
}
