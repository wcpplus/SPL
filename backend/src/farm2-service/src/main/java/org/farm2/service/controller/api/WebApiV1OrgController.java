package org.farm2.service.controller.api;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.dto.api.ApiOrgQueryDto;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.luser.dto.api.ApiOrgsDto;
import org.farm2.service.utils.FarmSkcApiUtils;
import org.farm2.service.utils.OpenApiAuthFailures;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;


/**
 * 开放 API 机构：全量同步（写）与 code→内部 ID 查询（只读）。
 *
 * @author cbtg自动生成  2025-2-4 12:13:51
 */
@RestController
@RequestMapping("/api/v1/org")
@Slf4j
public class WebApiV1OrgController {

    /** 分页默认每页条数（与 type/tag 开放查询同尺） */
    private static final int DEFAULT_PAGE_SIZE = 20;
    /** 分页每页上限，防外部误传超大值打满 DB */
    private static final int MAX_PAGE_SIZE = 200;

    @Autowired
    private LocalUserServiceInter localUserServiceImpl;
    @Autowired
    private LocalOrgServiceInter localOrgServiceImpl;

    /**
     * 本方法实现一个外部组织机构导入的功能，用户传入
     *
     * @param orgs        从外部同步的机构数据{orgs:[{}]}
     * @param httpRequest
     * @return
     */
    @PostMapping("/sync")
    public FarmResponseResult syncOrgs(@RequestBody ApiOrgsDto orgs,// 如果不需要 body 可设为 false
                                       HttpServletRequest httpRequest) {
        //获得接口用户（从head的token中加载）
        LocalUser apiUser = FarmSkcApiUtils.getApiUser(httpRequest);
        if (orgs == null || CollectionUtils.isEmpty(orgs.getOrgs())) {
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "机构列表不能为空");
        }
        localOrgServiceImpl.syncOrgs(orgs, apiUser);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 机构只读查询：解决纯 API 集成方无法取得机构内部 ID 的能力边界
     * （绩效推送机构主体的 subjectKey 要填该 ID）。
     *
     * <p>口径：全局只读、不按接口账号隔离（机构为基础主数据）；传 code 精确匹配
     * （同 code 多行全部返回，不随机取一），不传则分页全量；逻辑删除（STATE=9）不外露，
     * 停用机构保留并回显 state。本方法自带异常边界，响应不携带 token/IP/异常原文。
     */
    @PostMapping("/query")
    public FarmResponseResult query(@RequestBody(required = false) ApiOrgQueryDto dto,
                                    HttpServletRequest httpRequest) {
        try {
            LocalUser apiUser = FarmSkcApiUtils.getApiUser(httpRequest);
            log.debug("开放机构查询调用账号:{}", apiUser.getLoginname());
            ApiOrgQueryDto q = dto == null ? new ApiOrgQueryDto() : dto;

            DataQuery query = DataQuery.getInstance();
            if (StringUtils.isNotBlank(q.getCode())) {
                query.addRule(new DBRule("CODE", q.getCode().trim(), "="));
            }
            //逻辑删除不外露；停用（0）保留，调用方按 state 自行判断
            query.addRule(new DBRule("STATE", "9", "!="));
            query.addSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
            int page = q.getPage() == null || q.getPage() < 1 ? 1 : q.getPage();
            int pageSize = q.getPagesize() == null || q.getPagesize() < 1
                    ? DEFAULT_PAGE_SIZE : Math.min(q.getPagesize(), MAX_PAGE_SIZE);
            query.setPage(page);
            query.setPageSize(pageSize);
            query.setCount(true);

            DataResult raw = localOrgServiceImpl.searchLocalOrg(query);
            //字段裁剪：只给 code→ID 映射所需最小集，剔除 TREECODE/审计账号/备注
            List<Map<String, Object>> rows = new ArrayList<>();
            for (Map<String, Object> row : raw.getData()) {
                Map<String, Object> view = new LinkedHashMap<>();
                view.put("id", row.get("ID"));
                view.put("code", row.get("CODE"));
                view.put("name", row.get("NAME"));
                view.put("state", row.get("STATE"));
                view.put("parentId", row.get("PARENTID"));
                view.put("source", row.get("SOURCE"));
                view.put("sortcode", row.get("SORTCODE"));
                rows.add(view);
            }
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                    new DataResult(rows, page, pageSize, raw.getTotalSize()));
        } catch (Exception e) {
            return toAuthOrGenericFail(e);
        }
    }

    /**
     * 兜底分类：鉴权链路异常统一走 {@link OpenApiAuthFailures#classify} 精确归类，
     * 回固定中文文案与 errorCode 机器码（与 perf 开放控制器同尺），IP/token/异常原文不外泄。
     */
    private FarmResponseResult toAuthOrGenericFail(Exception e) {
        switch (OpenApiAuthFailures.classify(e)) {
            case IP_DENIED -> {
                log.warn("开放机构查询 IP 校验失败");
                return requestLevelFail("IP_DENIED", "来源 IP 不在接口账号白名单");
            }
            case AUTH_FAILED -> {
                log.warn("开放机构查询令牌校验失败");
                return requestLevelFail("AUTH_FAILED", "令牌缺失或失效");
            }
            default -> {
                log.error("开放机构查询未预期异常", e);
                return requestLevelFail("INTERNAL_ERROR", "请求处理失败，请联系管理员");
            }
        }
    }

    /** 请求级失败：整单退回，data 仅携带机器可读错误码（码值与 perf 开放接口同名同义） */
    private FarmResponseResult requestLevelFail(String errorCode, String message) {
        return FarmResponseResult.getInstance(FarmResponseCode.ERROR, message, Map.of("errorCode", errorCode));
    }
}
