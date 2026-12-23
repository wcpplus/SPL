package org.farm2.service.controller.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.luser.domain.LocalUser;
import org.farm2.service.dto.AuditKnowDto;
import org.farm2.service.dto.api.ApiKnowUploadDto;
import org.farm2.service.impl.WebPermissionService;
import org.farm2.service.inter.FarmUserServiceInter;
import org.farm2.service.utils.FarmSkcApiUtils;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.skc.dto.web.WebKnowDto;
import org.farm2.skc.dto.web.WebTagDto;
import org.farm2.skc.dto.web.WebTypeDto;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.skc.service.SkcTagServiceInter;
import org.farm2.tools.web.Farm2HtmlUtils;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 接口：知识上传
 * <p>
 * 通过 Bearer Token 验证接口用户身份，按接口用户的权限范围校验分类写入权限；
 * 支持新建与更新（更新目标由 id 或 syncid 定位）。当前版本审批模块已移除，知识提交即发布。
 *
 * @author cbtg自动生成
 */
@RestController
@RequestMapping("/api/v1/know")
@Slf4j
public class WebApiV1KnowController {
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private SkcTagServiceInter skcTagServiceImpl;
    @Autowired
    private WebPermissionService webPermissionService;
    @Autowired
    private FarmUserServiceInter farmUserService;

    /**
     * 上传（新建/更新）知识
     * <p>
     * 定位规则：传了 {@code id} 直接更新；否则传了 {@code syncid} 且已存在同 syncid 的知识则更新（幂等）；
     * 都未命中则新建，并把 syncid 写入新知识供下次定位。
     * <p>
     * 权限：接口用户须对目标分类有写入/创建权限，否则抛异常；
     * 审核：审批模块已移除，知识提交即发布，isNeedAudit 恒为 false，返回 audit 恒 false。
     *
     * @param request     上传参数
     * @param httpRequest http请求
     * @return {@link AuditKnowDto}，含 id/versionId/audit（当前版本恒 false）
     */
    @PostMapping("/upload")
    public FarmResponseResult<?> upload(@Valid @RequestBody ApiKnowUploadDto request,
                                        HttpServletRequest httpRequest) {
        FarmUserContext userContext = authenticate(httpRequest);
        FarmUserContextLoader.put(userContext);
        try {
            // 1. 组装 web 端知识 DTO
            WebKnowDto webKnowDto = toWebKnowDto(request);

            // 2. 权限判定（审批模块已移除，知识直接发布无需审核）
            webPermissionService.checkKnowPermissionByWrite(webKnowDto.getTypes(), webKnowDto.getId());
            boolean isNeedAudit = false;
            if (!webPermissionService.isHashAllTypeCreatPop(
                    webKnowDto.getTypes().stream().map(WebTypeDto::getId).collect(Collectors.toSet()))) {
                throw new RuntimeException("用户无分类下的一个或多个知识创建权限");
            }

            // 3. 新建 or 更新
            SkcKnow know;
            if (StringUtils.isBlank(webKnowDto.getId())) {
                know = skcKnowServiceImpl.creatKnow(webKnowDto, isNeedAudit);
            } else {
                // 更新时无删除权限则不允许改动分类与编辑权限信息（与 addSubmit 一致）
                if (!webPermissionService.getUserKnowPermissions(webKnowDto.getId()).contains("DELETE")) {
                    webKnowDto.setTypes(null);
                    webKnowDto.setEditPop(null);
                }
                know = skcKnowServiceImpl.editKnow(webKnowDto, isNeedAudit);
            }

            // 4. 检索号
            AuditKnowDto auditKnow = new AuditKnowDto();
            auditKnow.setId(know.getId());
            auditKnow.setAudit(isNeedAudit);
            auditKnow.setVersionId(know.getVersionid());
            skcKnowServiceImpl.initSNO(know);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, auditKnow);
        } finally {
            // 清理线程上下文，避免污染后续请求（线程池复用场景下尤其必要）
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * 把上传参数转换为 web 端知识 DTO，并解析新建/更新目标 id
     */
    private WebKnowDto toWebKnowDto(ApiKnowUploadDto request) {
        WebKnowDto dto = new WebKnowDto();
        dto.setTitle(request.getTitle());
        // 正文格式：md 时先转成 html（系统底层富文本为 html），否则按原样 html 处理
        dto.setText(convertTextToHtml(request.getText(), request.getContentFormat()));
        dto.setDocdescribe(request.getDocdescribe());
        dto.setSyncid(request.getSyncid());

        // 定位更新目标：优先 id，其次 syncid
        String targetId = request.getId();
        if (StringUtils.isBlank(targetId) && StringUtils.isNotBlank(request.getSyncid())) {
            SkcKnow exist = skcKnowServiceImpl.getSkcKnowBySyncId(request.getSyncid());
            if (exist != null) {
                targetId = exist.getId();
            }
        }
        dto.setId(targetId);

        // 分类：typeId 列表 → WebTypeDto 列表
        List<WebTypeDto> types = new ArrayList<>();
        if (request.getTypeIds() != null) {
            for (String typeId : request.getTypeIds()) {
                if (StringUtils.isBlank(typeId)) {
                    continue;
                }
                WebTypeDto type = new WebTypeDto();
                type.setId(typeId);
                types.add(type);
            }
        }
        dto.setTypes(types);

        // 标签：tagKey 列表 → WebTagDto 列表，用系统标签格式化（与 addSubmit 一致）
        // 始终设置 tags（tagKeys 为空/省略时用空列表兜底），避免下游 creatKnow 调用 getTags().stream() 触发 NPE
        List<WebTagDto> tags = new ArrayList<>();
        if (request.getTagKeys() != null) {
            for (String tagKey : request.getTagKeys()) {
                if (StringUtils.isBlank(tagKey)) {
                    continue;
                }
                WebTagDto tag = new WebTagDto();
                tag.setTagkey(tagKey);
                tag.init(skcTagServiceImpl.getTagByNameOrKey(tagKey));
                tags.add(tag);
            }
        }
        dto.setTags(tags);
        return dto;
    }

    /**
     * 根据正文格式返回 html。
     * <p>
     * {@code contentFormat} 为 md（大小写不敏感）时，把 markdown 正文转成 html；
     * 为空或 html 时原样返回（按 html 富文本处理）。
     *
     * @param text          正文原文
     * @param contentFormat 正文格式：html（默认）/ md
     * @return html 正文
     */
    private String convertTextToHtml(String text, String contentFormat) {
        if ("md".equalsIgnoreCase(StringUtils.trimToNull(contentFormat))) {
            return Farm2HtmlUtils.getHtmlByMarkDown(text);
        }
        return text;
    }

    /**
     * 校验接口用户身份（token、IP白名单）并加载用于权限过滤的 FarmUserContext
     */
    private FarmUserContext authenticate(HttpServletRequest httpRequest) {
        LocalUser apiUser = FarmSkcApiUtils.getApiUser(httpRequest);
        FarmUserContext userContext = farmUserService.getUserByLoginName(apiUser.getLoginname(), true);
        if (userContext == null) {
            throw new RuntimeException("Invalid apiUser:" + apiUser.getLoginname());
        }
        return userContext;
    }
}
