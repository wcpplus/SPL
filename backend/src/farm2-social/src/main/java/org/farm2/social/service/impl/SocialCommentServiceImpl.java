package org.farm2.social.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.base.exception.FarmAppException;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.base.password.FarmPasswordEncoder;
import org.farm2.social.dao.SocialCommentDao;
import org.farm2.social.domain.SocialComment;
import org.farm2.social.domain.SocialInfo;
import org.farm2.social.service.SocialCommentServiceInter;
import org.farm2.social.service.SocialInfoServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;

/**
 * 评论表
 *
 * @author cbtg自动生成  2025-4-21 11:09:29
 */
@Service
@Slf4j
public class SocialCommentServiceImpl implements SocialCommentServiceInter {

    @Autowired
    private SocialInfoServiceInter socialInfoServiceImpl;
    @Autowired
    private SocialCommentDao socialCommentDao;

    @Transactional
    @Override
    public SocialComment insertSocialCommentEntity(SocialComment socialComment) {
        FarmDbFields.initInsertBean(socialComment, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(socialComment.getType(), "1", socialComment::setType);
        socialCommentDao.insert(socialComment);
        //[tree：树形结构使用]
        //initTreeCode(actions.getId());
        return socialComment;
    }

    @Transactional
    @Override
    public SocialComment editSocialCommentEntity(SocialComment socialComment) {
        SocialComment saveSocialComment = getSocialCommentById(socialComment.getId());
        FarmExceptionUtils.throwNullEx(saveSocialComment, I18n.msg("评论表不存在:?", socialComment.getId()));
        saveSocialComment.setId(socialComment.getId());
        saveSocialComment.setCuserkey(socialComment.getCuserkey());
        saveSocialComment.setState(socialComment.getState());
        saveSocialComment.setNote(socialComment.getNote());
        saveSocialComment.setCtime(socialComment.getCtime());
        saveSocialComment.setContent(socialComment.getContent());
        saveSocialComment.setUpnum(socialComment.getUpnum());
        saveSocialComment.setDownnum(socialComment.getDownnum());
        saveSocialComment.setParentid(socialComment.getParentid());
        saveSocialComment.setRid(socialComment.getRid());
        saveSocialComment.setAppid(socialComment.getAppid());
        saveSocialComment.setAppmodel(socialComment.getAppmodel());

        FarmDbFields.initUpdateBean(saveSocialComment, FarmUserContextLoader.getCurrentUser());
        socialCommentDao.update(saveSocialComment);
        return saveSocialComment;
    }

    @Transactional
    @Override
    public SocialComment getSocialCommentById(String id) {
        return socialCommentDao.findById(id);
    }

    @Override
    public List<SocialComment> getSocialComments(DataQuery query) {
        return socialCommentDao.queryData(query.setCount(false)).getData(SocialComment.class);
    }


    @Transactional
    @Override
    public DataResult searchSocialComment(DataQuery query) {
        DataResult result = socialCommentDao.queryData(query);
        return result;
    }

    @Override
    public int getSocialCommentNum(DataQuery query) {
        return socialCommentDao.countData(query);
    }


    @Transactional
    @Override
    public void delSocialComment(String id) {
        /*[tree：树形结构使用]
        if ( socialCommentDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        */
        socialCommentDao.deleteById(id);
    }

    @Override
    public int getNum(DataQuery query) {
        return socialCommentDao.countData(query);
    }

    @Override
    @Transactional
    public void addComment(F2EObjectT socialAppModel, String appId, String msg) {
        addComment(socialAppModel, appId, msg, null);
    }

    @Override
    @Transactional
    public void addComment(F2EObjectT socialAppModel, String appId, String msg, String parentId) {
        SocialInfo info = socialInfoServiceImpl.loadInfo(socialAppModel, appId, false);
        info.setCommentnum(info.getCommentnum() + 1);
        socialInfoServiceImpl.editSocialInfoEntity(info);
        if (!FarmUserContextLoader.isLogin()) {
            throw new RuntimeException("请登录后发表评论");
        }
        SocialComment comment = new SocialComment();
        comment.setAppid(appId);
        comment.setAppmodel(socialAppModel.name());
        comment.setContent(msg);
        comment.setParentid("NONE");
        if (StringUtils.isNotBlank(parentId)) {
            comment.setParentid(parentId);
        }
        comment.setCtime(FarmTimeTool.getTimeDate14());
        comment.setCuserkey(FarmUserContextLoader.getCurrentUserKey());
        comment.setState("1");
        comment.setDownnum(0);
        comment.setUpnum(0);
        socialCommentDao.insert(comment);

        //构造一个消息回复事件
        if (StringUtils.isNotBlank(parentId)) {
            //如果当前评论是回复其他评论就生成一条回复事件，传入父评论的所有者
            SocialComment parentComment = socialCommentDao.findById(parentId);
            if (parentComment != null) {
                //回复事件：对象属主为父消息发布者（供 OBJECT_USER 收件人解析）
                Farm2Events.builder(socialAppModel, appId, F2EActionT.COMMENT_REPLY)
                        .objectOwner(parentComment.getCuserkey()).emit();
            }
        }
        Farm2Events.builder(socialAppModel, appId, F2EActionT.COMMENT).emit();
    }

    @Override
    @Transactional
    public void doUp(String id) {
        String userKey = FarmUserContextLoader.getCurrentUserKey();
        if (StringUtils.isBlank(userKey)) {
            throw new RuntimeException("请登录系统");
        }
        String cacheKey = userKey + "COMMENT" + id + "_" + "UP";
        if (!FarmCaches.getInstance().isCacheData(cacheKey, FarmCacheKeys.SOCIAL_REPEAT_CHECK)) {
            //添加点击
            SocialComment comment = socialCommentDao.findById(id);
            comment.setUpnum(comment.getUpnum() + 1);
            socialCommentDao.update(comment);
            FarmCaches.getInstance().putCacheData(cacheKey, "TRUE", FarmCacheKeys.SOCIAL_REPEAT_CHECK);
        } else {
            //取消点击
            SocialComment comment = socialCommentDao.findById(id);
            comment.setUpnum(comment.getUpnum() - 1);
            socialCommentDao.update(comment);
            FarmCaches.getInstance().removeCacheData(cacheKey, FarmCacheKeys.SOCIAL_REPEAT_CHECK);
        }
    }

    @Override
    @Transactional
    public void doDown(String id) {
        String userKey = FarmUserContextLoader.getCurrentUserKey();
        if (StringUtils.isBlank(userKey)) {
            throw new RuntimeException("请登录系统");
        }
        String cacheKey = userKey + "COMMENT" + id + "_" + "DOWN";
        if (!FarmCaches.getInstance().isCacheData(cacheKey, FarmCacheKeys.SOCIAL_REPEAT_CHECK)) {
            //添加点击
            SocialComment comment = socialCommentDao.findById(id);
            comment.setDownnum(comment.getDownnum() + 1);
            socialCommentDao.update(comment);
            FarmCaches.getInstance().putCacheData(cacheKey, "TRUE", FarmCacheKeys.SOCIAL_REPEAT_CHECK);
        } else {
            //取消点击
            SocialComment comment = socialCommentDao.findById(id);
            comment.setDownnum(comment.getDownnum() - 1);
            socialCommentDao.update(comment);
            FarmCaches.getInstance().removeCacheData(cacheKey, FarmCacheKeys.SOCIAL_REPEAT_CHECK);
        }
    }

}
