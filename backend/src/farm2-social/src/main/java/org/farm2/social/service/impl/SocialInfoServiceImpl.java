package org.farm2.social.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmAppException;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.base.password.FarmPasswordEncoder;
import org.farm2.social.dao.SocialEvaluDao;
import org.farm2.social.dao.SocialInfoDao;
import org.farm2.social.domain.SocialComment;
import org.farm2.social.domain.SocialEvalu;
import org.farm2.social.domain.SocialInfo;
import org.farm2.social.dto.EvaluResultDto;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.social.service.SocialInfoServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;

/**社交属性信息 
 * @author cbtg自动生成  2025-4-21 11:00:49 
 */
@Service
@Slf4j
public class SocialInfoServiceImpl implements SocialInfoServiceInter {


    @Autowired
    private SocialInfoDao socialInfoDao;

    @Autowired
    private SocialEvaluDao socialEvaluDao;

    @Transactional
    @Override
    public SocialInfo insertSocialInfoEntity(SocialInfo socialInfo) {
        FarmDbFields.initInsertBean(socialInfo, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(socialInfo.getType(), "1", socialInfo::setType);
        socialInfoDao.insert(socialInfo);
       //[tree：树形结构使用]
       //initTreeCode(actions.getId());
        return socialInfo;
    }

    @Transactional
    @Override
    public SocialInfo editSocialInfoEntity(SocialInfo socialInfo) {
        SocialInfo saveSocialInfo = getSocialInfoById(socialInfo.getId());
        FarmExceptionUtils.throwNullEx(saveSocialInfo, I18n.msg("社交属性信息不存在:?", socialInfo.getId()));
        saveSocialInfo.setId(socialInfo.getId());
        saveSocialInfo.setNote(socialInfo.getNote());
        saveSocialInfo.setCommentnum(socialInfo.getCommentnum());
        saveSocialInfo.setEvalunum(socialInfo.getEvalunum());
        saveSocialInfo.setEvalusum(socialInfo.getEvalusum());
        saveSocialInfo.setVisitnum(socialInfo.getVisitnum());
        saveSocialInfo.setJoinnum(socialInfo.getJoinnum());
        saveSocialInfo.setBooknum(socialInfo.getBooknum());
        saveSocialInfo.setFavornum(socialInfo.getFavornum());
        saveSocialInfo.setSharenum(socialInfo.getSharenum());
        saveSocialInfo.setVersionnum(socialInfo.getVersionnum());
        saveSocialInfo.setAppid(socialInfo.getAppid());
        saveSocialInfo.setAppmodel(socialInfo.getAppmodel());
        FarmDbFields.initUpdateBean(saveSocialInfo, FarmUserContextLoader.getCurrentUser());
        socialInfoDao.update(saveSocialInfo);
        return saveSocialInfo;
    }

    @Transactional
    @Override
    public SocialInfo getSocialInfoById(String id) {
        return socialInfoDao.findById(id);
    }

    @Override
    public List<SocialInfo> getSocialInfos(DataQuery query) {
        return socialInfoDao.queryData(query.setCount(false)).getData(SocialInfo.class);
    }



    @Transactional
    @Override
    public DataResult searchSocialInfo(DataQuery query) {
        DataResult result = socialInfoDao.queryData(query);
        return result;
    }

    @Override
    public int getSocialInfoNum(DataQuery query) {
        return socialInfoDao.countData(query);
    }


    @Transactional
    @Override
    public void delSocialInfo(String id) {
        /*[tree：树形结构使用]
        if ( socialInfoDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        */
        socialInfoDao.deleteById(id);
    }
    
    @Override
    public int getNum(DataQuery query) {
        return  socialInfoDao.countData(query);
    }

    @Override
    @Transactional
    public SocialInfo loadInfo(F2EObjectT socialAppModel, String appId, boolean cacheAble) {
        if (cacheAble) {
            SocialInfo info = FarmCaches.getInstance().getCacheData(appId, FarmCacheKeys.SOCIAL_INFO);
            if (info != null) {
                return info;
            }
        }
        SocialInfo info = socialInfoDao.queryOne(DBRuleList.getInstance().add(new DBRule("APPID", appId, "=")).toList());
        if (info == null) {
            info = new SocialInfo();
            info.setCommentnum(0);
            info.setEvalunum(0);
            info.setAppmodel(socialAppModel.name());
            info.setAppid(appId);
            info.setBooknum(0);
            info.setFavornum(0);
            info.setVersionnum(0);
            info.setSharenum(0);
            info.setVisitnum(0);
            info.setEvalusum(0);
            info.setJoinnum(0);
            socialInfoDao.insert(info);
        }
        FarmCaches.getInstance().putCacheData(appId, info, FarmCacheKeys.SOCIAL_INFO);
        return info;
    }

    @Override
    @Transactional
    public EvaluResultDto doEvaluPoint(F2EObjectT appModel, String appId, int point) {
        //评价分数范围为1-10分，不允许0分
        if (point < 1 || point > 10) {
            throw new RuntimeException("评价分数必须在1-10分之间");
        }
        String userKey = FarmUserContextLoader.getCurrentUserKey();
        if (StringUtils.isBlank(userKey)) {
            throw new RuntimeException("请登录系统");
        }
        SocialInfo info = loadInfo(appModel, appId, false);
        SocialEvalu evalu = socialEvaluDao.queryOne(DBRuleList.getInstance()
                .add(new DBRule("CUSERKEY", userKey, "="))
                .add(new DBRule("APPMODEL", appModel.name(), "="))
                .add(new DBRule("APPID", appId, "="))
                .toList());
        boolean pointChanged = false;
        if (evalu == null) {
            //首次评价：写入评价明细，总分/评价次数累加
            evalu = new SocialEvalu();
            evalu.setCuserkey(userKey);
            evalu.setAppmodel(appModel.name());
            evalu.setAppid(appId);
            evalu.setPoint(point);
            FarmDbFields.initInsertBean(evalu, FarmUserContextLoader.getCurrentUser());
            socialEvaluDao.insert(evalu);
            info.setEvalusum(info.getEvalusum() + point);
            info.setEvalunum(info.getEvalunum() + 1);
            pointChanged = true;
        } else {
            //重复评价：不限制修改时间，可随时覆盖旧分并同步总分
            if (!evalu.getPoint().equals(point)) {
                info.setEvalusum(info.getEvalusum() - evalu.getPoint() + point);
                evalu.setPoint(point);
                FarmDbFields.initUpdateBean(evalu, FarmUserContextLoader.getCurrentUser());
                socialEvaluDao.update(evalu);
                pointChanged = true;
            }
        }
        socialInfoDao.update(info);
        //不在此层发送事件：社交通用模块无法解析业务对象的作者，
        //事件由 Controller 层（farm2-service）参照访问事件携带对象作者后发出
        return new EvaluResultDto(point, info.getEvalusum() / info.getEvalunum(), pointChanged);
    }

    @Override
    public SocialEvalu getMyEvalu(F2EObjectT appModel, String appId) {
        String userKey = FarmUserContextLoader.getCurrentUserKey();
        if (StringUtils.isBlank(userKey)) {
            return null;
        }
        return socialEvaluDao.queryOne(DBRuleList.getInstance()
                .add(new DBRule("CUSERKEY", userKey, "="))
                .add(new DBRule("APPMODEL", appModel.name(), "="))
                .add(new DBRule("APPID", appId, "="))
                .toList());
    }

    @Override
    public DataResult searchSocialEvalu(DataQuery query) {
        return socialEvaluDao.queryData(query);
    }

    @Override
    @Transactional
    public int addVisitNum(F2EObjectT appModel, String appId, int addNum) {
        SocialInfo info = loadInfo(appModel, appId,false);
        info.setVisitnum(info.getVisitnum() + addNum);
        socialInfoDao.update(info);
        return info.getVisitnum();
    }
    
    /*[tree：树形结构使用]
    @Transactional
    @Override
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        for (String sourceId : sourceIds) {
            // 移动节点
            SocialInfo node = getSocialInfoById(sourceId);
            if (!"NONE".equals(targetId)) {
                SocialInfo target = getSocialInfoById(targetId);
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            socialInfoDao.update(node);
            // 构造所有树TREECODE
            List<SocialInfo> list = socialInfoDao.findSubNodes(sourceId);
            for (SocialInfo treenode : list) {
                initTreeCode(treenode.getId());
            }
        }
    }*/
    
     /**[tree：树形结构使用]
      * 构造treecode字段
     * @param treeNodeId
    private void initTreeCode(String treeNodeId) {
        SocialInfo node = socialInfoDao.findById(treeNodeId);
        if (node.getParentid().equals("NONE")) {
            node.setTreecode(node.getId());
        } else {
            node.setTreecode(socialInfoDao.findById(node.getParentid()).getTreecode() + node.getId());
        }
        socialInfoDao.update(node);
    }
     */
    /* [tree：树形结构使用]
    @Transactional
    @Override
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            SocialInfo node =  socialInfoDao.findById(id);
            if (sort == 0) {
                sort = node.getSortcode();
            }
            node.setSortcode(sort++);
            socialInfoDao.update(node);
        }
    }*/
}
