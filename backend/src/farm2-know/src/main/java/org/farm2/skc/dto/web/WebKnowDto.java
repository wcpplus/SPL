package org.farm2.skc.dto.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.farm2.skc.domain.SkcKnowVersion;
import org.farm2.social.dto.SocialInfoDto;

import java.util.List;
import java.util.Set;

/**
 * 知识
 *
 * @author cbtg自动生成  2025-2-4 12:13:51
 */
@Data
@NoArgsConstructor
public class WebKnowDto {
    //@RegExValidator(type = ValidType.loginName)//自定义校验方法
    private String id;
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 256, message = "{farm2.validate.template.size}")
    private String title;
    @NotBlank(message = "{farm2.validate.template.notnull}")
    private String text;
    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String docdescribe;
    private List<WebTagDto> tags;
    private List<WebTypeDto> types;
    private String editPop;
    private String author;
    private String versionid;
    private String etime;
    private String state;
    private String pubtime;
    private String syncid;
    private String knowModel;
    private Integer sno;
    private String validitys;
    private String validitye;
    private String fullFileId;//在正文中需要全屏展示的附件
    private String versionNote;//版本备注
    private SocialInfoDto info;
    private SkcKnowVersion version;
    /**
     * 分享场景下，分享人对该知识的 pop 权限集合（对应 FarmKnowPopEnum，例如 FILE_DOWNLOAD/FILE_VIEW）。
     * 语义：分享链接把"分享人已有的权限"让渡给访问者。前端在分享上下文用它决定"下载/预览"按钮是否显示，
     * 从而修复"无下载权用户给自己分享一条知识即可绕过下载校验"的漏洞。
     * 非分享场景（/view /version 等）该字段保持 null；调用方按普通 pop 校验流程判断。
     * 该值由后端按当前分享人的实时权限计算，分享人被撤权后立即生效（非分享创建时的快照）。
     */
    private Set<String> sharePops;
}