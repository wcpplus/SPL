package org.farm2.service.controller;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.event.F2EventBuilder;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.search.api.dto.SearchDto;
import org.farm2.service.dto.*;
import org.farm2.service.enums.FarmKnowPopEnum;
import org.farm2.service.impl.WebEventService;
import org.farm2.service.impl.WebKnowTagService;
import org.farm2.service.impl.WebPermissionService;
import org.farm2.service.impl.WebSocialService;
import org.farm2.service.inter.FarmUserServiceInter;
import org.farm2.skc.domain.SkcTag;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.skc.service.SkcTagServiceInter;
import org.farm2.social.domain.SocialEvalu;
import org.farm2.social.domain.SocialInfo;
import org.farm2.social.domain.SocialShare;
import org.farm2.social.dto.EvaluResultDto;
import org.farm2.social.dto.SocialInfoDto;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.social.service.*;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.caches.handle.FarmCachesCreator;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.ResultDataHandle;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.dto.IdAndIdDto;
import org.farm2.tools.web.dto.IdDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;


@RestController
@RequestMapping("/api/social")
@Slf4j

public class WebSocialController {
    @Autowired
    private WebPermissionService webPermissionService;
    @Autowired
    private SocialCommentServiceInter socialCommentServiceImpl;
    @Autowired
    private FarmUserServiceInter farmUserService;
    @Autowired
    private SocialInfoServiceInter socialInfoServiceImpl;
    @Autowired
    private SocialShareServiceInter socialShareServiceImpl;
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private SocialJoinServiceInter socialJoinServiceImpl;
    @Autowired
    private WebKnowTagService webKnowTagService;
    @Autowired
    private SkcTagServiceInter skcTagServiceImpl;
    @Autowired
    private WebSocialService webSocialService;
    @Autowired
    private WebEventService webEventService;

    @PostMapping("/appInfo")
    public FarmResponseResult addComment(@RequestBody IdAndIdDto event) {
        String appKey = event.getId();
        String appId = event.getId1();
        AppInfoDto appInfo = webEventService.getAppInfo(appKey, appId);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, appInfo);
    }


    @PostMapping("/addComment")
    public FarmResponseResult addComment(@RequestBody CommentDto comment) {
        socialCommentServiceImpl.addComment(F2EObjectT.valueOf(comment.getAppModel()), comment.getAppId(), comment.getMsg(), comment.getParentId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    @PostMapping("/info")
    public FarmResponseResult info(@RequestBody CommentDto comment) {
        F2EObjectT appModel = F2EObjectT.valueOf(comment.getAppModel());
        SocialInfo info = socialInfoServiceImpl.loadInfo(appModel, comment.getAppId(), true);
        SocialInfoDto dto = FarmBeanUtils.copyProperties(info, new SocialInfoDto());
        dto.setUserjoin(socialJoinServiceImpl.joinIs(appModel, comment.getAppId(), true));
        //回显当前用户的评价分数（未登录或未评价时 mypoint=0），评价不限制修改时间
        SocialEvalu myEvalu = socialInfoServiceImpl.getMyEvalu(appModel, comment.getAppId());
        dto.setMypoint(myEvalu == null ? 0 : myEvalu.getPoint());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, dto);
    }

    /**
     * 后台-社交信息分页查询（附带业务对象标题）
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('socialInfo.query')")
    @PostMapping("/infoQuery")
    public FarmResponseResult infoQuery(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.setRuleAsSql("default", "and (APPID like ? or NOTE like ?)", FarmDbLikeModel.ALL);
        DataResult result = socialInfoServiceImpl.searchSocialInfo(dataQuery);
        result.runDataHandle(row -> {
            String appModel = (String) row.get("APPMODEL");
            try {
                F2EObjectT model = F2EObjectT.valueOf(appModel);
                row.put("APPMODEL_ALT", model.getTitle());
                row.put("OBJ_TITLE", webEventService.getObjTitle(model.name(), (String) row.get("APPID")));
            } catch (Exception e) {
                row.put("APPMODEL_ALT", appModel);
            }
        });
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 后台-查询某业务对象的评价明细（查询规则中按APPID/APPMODEL过滤）
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('socialInfo.query')")
    @PostMapping("/evaluDetails")
    public FarmResponseResult evaluDetails(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query).addSort(new DBSort("CTIME", DBSort.SORT_TYPE.DESC));
        DataResult result = socialInfoServiceImpl.searchSocialEvalu(dataQuery);
        result.runDataHandle(row -> row.put("USERNAME", farmUserService.getUserNameByLoginName((String) row.get("CUSERKEY"))));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    @PostMapping("/shareToMsg")
    public FarmResponseResult shareToMsg(@RequestBody ShareToMsgDto shareApp) {
        Integer num = webSocialService.sendShareToMsg(shareApp.getAppId(), shareApp.getAppModel(), shareApp.getRoleKeys());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, num);
    }


    /**
     * 获取应用评论信息
     *
     * @param id
     * @return
     */
    @PostMapping("/comments")
    public FarmResponseResult comments(@RequestBody SearchDto id) {
        DataResult result = socialCommentServiceImpl
                .searchSocialComment(DataQuery.getInstance()//
                        .setPage(id.getPage())//
                        .addRule(new DBRule("APPID", id.getWord(), "="))
                        .addRule(new DBRule("PARENTID", "NONE", "="))
                        .addSort(new DBSort("CTIME", DBSort.SORT_TYPE.DESC)));
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                row.put("USERNAME", farmUserService.getUserNameByLoginName((String) row.get("CUSERKEY")));
                row.put("PHOTOID", farmUserService.getUserPhotoIdByLoginName((String) row.get("CUSERKEY")));
                String parentId = (String) row.get("ID");
                if (StringUtils.isNotBlank(parentId)) {
                    DataResult result = socialCommentServiceImpl
                            .searchSocialComment(DataQuery.getInstance()//
                                    .setPage(1)//
                                    .setPageSize(20)//
                                    .addRule(new DBRule("PARENTID", parentId, "="))
                                    .addSort(new DBSort("CTIME", DBSort.SORT_TYPE.DESC)));
                    result.runDataHandle(new ResultDataHandle() {
                        @Override
                        public void handle(Map<String, Object> row) {
                            row.put("USERNAME", farmUserService.getUserNameByLoginName((String) row.get("CUSERKEY")));
                        }
                    });
                    row.put("CHILDRENS", result);
                }
            }
        });
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }


    /**
     * 获取应用评论数量
     *
     * @param id
     * @return
     */
    @PostMapping("/commentNum")
    public FarmResponseResult commentNum(@RequestBody IdDto id) {
        int num = FarmCaches.getInstance().getCacheData(id.getId(), FarmCacheKeys.SOCIAL_COMMENT_NUM
                , new FarmCachesCreator() {
                    @Override
                    public Object handle(String key) {
                        int num = socialCommentServiceImpl.getNum(DataQuery.getInstance()//
                                .addRule(new DBRule("APPID", id.getId(), "=")));
                        return num;
                    }
                });
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, num);
    }

    /**
     * 评论点赞
     *
     * @param comment
     * @return
     */
    @PostMapping("/commentup")
    public FarmResponseResult commentUp(@RequestBody CommentDto comment) {
        socialCommentServiceImpl.doUp(comment.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 评论点踩
     *
     * @param comment
     * @return
     */
    @PostMapping("/commentdown")
    public FarmResponseResult commentDown(@RequestBody CommentDto comment) {
        socialCommentServiceImpl.doDown(comment.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }


    /**
     * 评价知识
     *
     * @param point
     * @return
     */
    @PostMapping("/evalu")
    public FarmResponseResult evalu(@RequestBody EvaluDto point) {
        if (StringUtils.isBlank(point.getAppModel())) {
            throw new RuntimeException("缺少评价对象模型");
        }
        F2EObjectT appModel = F2EObjectT.valueOf(point.getAppModel());
        EvaluResultDto evalu = socialInfoServiceImpl.doEvaluPoint(appModel, point.getAppId(), point.getPoint());
        if (evalu.isChanged()) {
            //对象携带业务对象作者（供 OBJECT_USER 收件人/事件日志 OUSERKEY），
            //动作为当前评价人，参数 point=本次评分（规格见事件定义注册表）
            String objUserKey = webSocialService.getAppCuserKey(appModel, point.getAppId());
            F2EventBuilder builder = Farm2Events.builder(appModel, point.getAppId(), F2EActionT.EVALU)
                    .number("point", point.getPoint());
            if (StringUtils.isNotBlank(objUserKey)) {
                builder.objectOwner(objUserKey);
            }
            builder.emit();
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, evalu.getAverage());
    }


    /**
     * 生成分享链接
     *
     * @param share
     * @return
     */
    @PostMapping("/share")
    public FarmResponseResult share(@RequestBody ShareDto share) {
        String title = null;
        if (F2EObjectT.valueOf(share.getAppModel()).equals(F2EObjectT.KNOW)) {
            webPermissionService.checkKnowPermissionByRead(share.getAppId());
            webPermissionService.checkUserKnowPermissions(share.getAppId(), FarmKnowPopEnum.KNOW_SHARE);
            title = skcKnowServiceImpl.getSkcKnowById(share.getAppId()).getTitle();
        }
        SocialShare socialShare = socialShareServiceImpl.addShare(F2EObjectT.valueOf(share.getAppModel()), share.getAppId(), title, share.getType().equals("1"), share.getTime());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, socialShare);
    }


    /**
     * 是否需要提取码
     *
     * @param id
     * @return
     */
    @PostMapping("/sharesecret")
    public FarmResponseResult isNeedShareSecret(@RequestBody IdDto id) {
        SocialShare share = socialShareServiceImpl.getSocialShareByKey(id.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, share.getSharetype().equals("1"));
    }


    /**
     * 收藏
     *
     * @param join
     * @return
     */
    @PostMapping("/join")
    public FarmResponseResult join(@RequestBody EvaluDto join) {
        if (join.getAppModel().equals(F2EObjectT.TAG.name())) {
            SkcTag tag = skcTagServiceImpl.getTagByNameOrKey(join.getAppId());
            if (tag != null) {
                join.setAppId(tag.getTagkey());
            }
        }
        Boolean isJoin = socialJoinServiceImpl.join(F2EObjectT.valueOf(join.getAppModel()), join.getAppId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, isJoin);
    }


    /**
     * 用户是否收藏该知识
     *
     * @param join
     * @return
     */
    @PostMapping("/userjoin")
    public FarmResponseResult userjoin(@RequestBody EvaluDto join) {
        if (join.getAppModel().equals(F2EObjectT.TAG.name())) {
            SkcTag tag = skcTagServiceImpl.getTagByNameOrKey(join.getAppId());
            if (tag != null) {
                join.setAppId(tag.getTagkey());
            }
        }
        Boolean isJoin = socialJoinServiceImpl.joinIs(F2EObjectT.valueOf(join.getAppModel()), join.getAppId(), true);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, isJoin);
    }
}
