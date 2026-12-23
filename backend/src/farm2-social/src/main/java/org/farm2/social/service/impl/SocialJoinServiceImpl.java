package org.farm2.social.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.social.dao.SocialJoinDao;
import org.farm2.social.domain.SocialInfo;
import org.farm2.social.domain.SocialJoin;
import org.farm2.social.service.SocialInfoServiceInter;
import org.farm2.social.service.SocialJoinServiceInter;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.caches.handle.FarmCachesCreator;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * 用户收藏
 *
 * @author cbtg自动生成  2025-4-24 10:15:10
 */
@Service
@Slf4j
public class SocialJoinServiceImpl implements SocialJoinServiceInter {
    @Autowired
    private SocialInfoServiceInter socialInfoServiceImpl;
    @Autowired
    private SocialJoinDao socialJoinDao;

    @Transactional
    @Override
    public SocialJoin insertSocialJoinEntity(SocialJoin socialJoin) {
        FarmDbFields.initInsertBean(socialJoin, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(socialJoin.getType(), "1", socialJoin::setType);
        socialJoinDao.insert(socialJoin);
        //[tree：树形结构使用]
        //initTreeCode(actions.getId());
        return socialJoin;
    }

    @Transactional
    @Override
    public SocialJoin editSocialJoinEntity(SocialJoin socialJoin) {
        SocialJoin saveSocialJoin = getSocialJoinById(socialJoin.getId());
        FarmExceptionUtils.throwNullEx(saveSocialJoin, I18n.msg("用户收藏不存在:?", socialJoin.getId()));
        saveSocialJoin.setId(socialJoin.getId());
        saveSocialJoin.setCtime(socialJoin.getCtime());
        saveSocialJoin.setState(socialJoin.getState());
        saveSocialJoin.setCuserkey(socialJoin.getCuserkey());
        saveSocialJoin.setNote(socialJoin.getNote());
        saveSocialJoin.setAppid(socialJoin.getAppid());
        saveSocialJoin.setAppmodel(socialJoin.getAppmodel());

        FarmDbFields.initUpdateBean(saveSocialJoin, FarmUserContextLoader.getCurrentUser());
        socialJoinDao.update(saveSocialJoin);
        return saveSocialJoin;
    }

    @Transactional
    @Override
    public SocialJoin getSocialJoinById(String id) {
        return socialJoinDao.findById(id);
    }

    @Override
    public List<SocialJoin> getSocialJoins(DataQuery query) {
        return socialJoinDao.queryData(query.setCount(false)).getData(SocialJoin.class);
    }


    @Transactional
    @Override
    public DataResult searchSocialJoin(DataQuery query) {
        DataResult result = socialJoinDao.queryData(query);
        return result;
    }

    @Override
    public int getSocialJoinNum(DataQuery query) {
        return socialJoinDao.countData(query);
    }


    @Transactional
    @Override
    public void delSocialJoin(String id) {
        socialJoinDao.deleteById(id);
    }

    @Transactional
    @Override
    public void delSocialJoinByAppid(String appid) {
        socialJoinDao.delete(DBRuleList.getInstance().add(new DBRule("APPID", appid, "=")).toList());
    }

    @Override
    public int getNum(DataQuery query) {
        return socialJoinDao.countData(query);
    }

    @Override
    @Transactional
    public boolean join(F2EObjectT appModel, String appId) {
        String userKey = FarmUserContextLoader.getCurrentUserKey();
        if (StringUtils.isBlank(userKey)) {
            throw new RuntimeException("请登录系统");
        }
        boolean isJoin = true;
        SocialInfo info = socialInfoServiceImpl.loadInfo(appModel, appId, false);
        SocialJoin join = socialJoinDao.queryOne(DBRuleList.getInstance()
                .add(new DBRule("APPID", appId, "="))
                .add(new DBRule("CUSERKEY", userKey, "="))
                .toList());
        if (join == null) {
            //收藏
            isJoin = true;
            join = new SocialJoin();
            join.setAppid(appId);
            join.setAppmodel(appModel.name());
            join.setState("1");
            join.setCtime(FarmTimeTool.getTimeDate14());
            join.setCuserkey(userKey);
            socialJoinDao.insert(join);
            info.setJoinnum(info.getJoinnum() + 1);
        } else {
            socialJoinDao.delete(DBRuleList.getInstance()
                    .add(new DBRule("APPID", appId, "="))
                    .add(new DBRule("CUSERKEY", userKey, "="))
                    .toList());
            //取消收藏
            isJoin = false;
            info.setJoinnum(info.getJoinnum() - 1);
        }
        socialInfoServiceImpl.editSocialInfoEntity(info);
        Farm2Events.builder(appModel, appId, isJoin ? F2EActionT.JOIN : F2EActionT.JOIN_UN)
                .objectOwner(userKey).emit();
        return isJoin;
    }

    @Override
    public boolean joinIs(F2EObjectT appModel, String appId, Boolean isCache) {
        String userKey = FarmUserContextLoader.getCurrentUserKey();
        return FarmCaches.getInstance().getCacheData(FarmCaches.getKey(appModel.name(), appId, userKey), FarmCacheKeys.SOCIAL_JOIN_IS,
                new FarmCachesCreator() {
                    @Override
                    public Object handle(String key) {
                        if (StringUtils.isBlank(userKey)) {
                            return false;
                        }
                        SocialJoin join = socialJoinDao.queryOne(DBRuleList.getInstance()
                                .add(new DBRule("APPID", appId, "="))
                                .add(new DBRule("CUSERKEY", userKey, "="))
                                .toList());
                        if (join == null) {
                            return false;
                        } else {
                            return true;
                        }
                    }
                }, isCache);
    }

    @Override
    public DataResult searchJoinKnow(DataQuery dataQuery) {
        return socialJoinDao.searchJoinKnow(dataQuery);
    }

    @Override
    public DataResult searchJoinTag(DataQuery dataQuery) {
        return socialJoinDao.searchJoinTag(dataQuery);
    }

    @Override
    public int getJoinNum(String userKey, F2EObjectT model) {
        return socialJoinDao.countData(DBRuleList.getInstance().add(new DBRule("CUSERKEY", userKey, "=")).add(new DBRule("APPMODEL", model.name(), "=")).toList());
    }

    @Override
    public SocialJoin getSocialJoinByAppId(String appid) {
        return socialJoinDao.queryOne(DBRuleList.getInstance().add(new DBRule("APPID", appid, "=")).toList());
    }

    @Override
    public List<String> getSocialJoinsByUserModel(String currentUserKey, F2EObjectT socialAppModel) {
        List<SocialJoin> list = getSocialJoins(DataQuery.getInstance()
                .setPageSize(100)
                .addRule(new DBRule("APPMODEL", socialAppModel.name(), "="))
                .addRule(new DBRule("CUSERKEY", currentUserKey, "=")));
        return list.stream().map(node -> node.getAppid()).toList();
    }
    /*[tree：树形结构使用]
    @Transactional
    @Override
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        for (String sourceId : sourceIds) {
            // 移动节点
            SocialJoin node = getSocialJoinById(sourceId);
            if (!"NONE".equals(targetId)) {
                SocialJoin target = getSocialJoinById(targetId);
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            socialJoinDao.update(node);
            // 构造所有树TREECODE
            List<SocialJoin> list = socialJoinDao.findSubNodes(sourceId);
            for (SocialJoin treenode : list) {
                initTreeCode(treenode.getId());
            }
        }
    }*/

    /**[tree：树形结构使用]
     * 构造treecode字段
     * @param treeNodeId
    private void initTreeCode(String treeNodeId) {
    SocialJoin node = socialJoinDao.findById(treeNodeId);
    if (node.getParentid().equals("NONE")) {
    node.setTreecode(node.getId());
    } else {
    node.setTreecode(socialJoinDao.findById(node.getParentid()).getTreecode() + node.getId());
    }
    socialJoinDao.update(node);
    }
     */
    /* [tree：树形结构使用]
    @Transactional
    @Override
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            SocialJoin node =  socialJoinDao.findById(id);
            if (sort == 0) {
                sort = node.getSortcode();
            }
            node.setSortcode(sort++);
            socialJoinDao.update(node);
        }
    }*/
}
