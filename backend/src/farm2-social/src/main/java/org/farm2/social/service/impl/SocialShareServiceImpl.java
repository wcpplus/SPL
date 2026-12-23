package org.farm2.social.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmAppException;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.base.password.FarmPasswordEncoder;
import org.farm2.social.dao.SocialShareDao;
import org.farm2.social.domain.SocialComment;
import org.farm2.social.domain.SocialInfo;
import org.farm2.social.domain.SocialShare;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.social.service.SocialInfoServiceInter;
import org.farm2.social.service.SocialShareServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.ParseException;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

/**
 * 链接分享
 *
 * @author cbtg自动生成  2025-4-22 14:57:29
 */
@Service
@Slf4j
public class SocialShareServiceImpl implements SocialShareServiceInter {

    @Autowired
    private SocialInfoServiceInter socialInfoServiceImpl;
    @Autowired
    private SocialShareDao socialShareDao;

    @Transactional
    @Override
    public SocialShare insertSocialShareEntity(SocialShare socialShare) {
        FarmDbFields.initInsertBean(socialShare, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(socialShare.getType(), "1", socialShare::setType);
        socialShareDao.insert(socialShare);
        //[tree：树形结构使用]
        //initTreeCode(actions.getId());
        return socialShare;
    }

    @Transactional
    @Override
    public SocialShare editSocialShareEntity(SocialShare socialShare) {
        SocialShare saveSocialShare = getSocialShareById(socialShare.getId());
        FarmExceptionUtils.throwNullEx(saveSocialShare, I18n.msg("链接分享不存在:?", socialShare.getId()));
        saveSocialShare.setId(socialShare.getId());
        saveSocialShare.setCtime(socialShare.getCtime());
        saveSocialShare.setState(socialShare.getState());
        saveSocialShare.setCuserkey(socialShare.getCuserkey());
        saveSocialShare.setNote(socialShare.getNote());
        saveSocialShare.setAppid(socialShare.getAppid());
        saveSocialShare.setAppmodel(socialShare.getAppmodel());
        saveSocialShare.setName(socialShare.getName());
        saveSocialShare.setSharetype(socialShare.getSharetype());
        saveSocialShare.setSharelive(socialShare.getSharelive());
        saveSocialShare.setVisitnum(socialShare.getVisitnum());
        saveSocialShare.setSharekey(socialShare.getSharekey());
        saveSocialShare.setSharesecret(socialShare.getSharesecret());

        FarmDbFields.initUpdateBean(saveSocialShare, FarmUserContextLoader.getCurrentUser());
        socialShareDao.update(saveSocialShare);
        return saveSocialShare;
    }

    @Transactional
    @Override
    public SocialShare getSocialShareById(String id) {
        return socialShareDao.findById(id);
    }

    @Override
    public List<SocialShare> getSocialShares(DataQuery query) {
        return socialShareDao.queryData(query.setCount(false)).getData(SocialShare.class);
    }


    @Transactional
    @Override
    public DataResult searchSocialShare(DataQuery query) {
        DataResult result = socialShareDao.queryData(query);
        return result;
    }

    @Override
    public int getSocialShareNum(DataQuery query) {
        return socialShareDao.countData(query);
    }


    @Transactional
    @Override
    public void delSocialShare(String id) {
        /*[tree：树形结构使用]
        if ( socialShareDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        */
        socialShareDao.deleteById(id);
    }

    @Override
    public int getNum(DataQuery query) {
        return socialShareDao.countData(query);
    }

    @Transactional
    @Override
    public SocialShare addShare(F2EObjectT appModel, String appId, String title, boolean isNeedCode, int liveHour) {
        SocialInfo info = socialInfoServiceImpl.loadInfo(appModel, appId, false);
        info.setSharenum(info.getSharenum() + 1);
        socialInfoServiceImpl.editSocialInfoEntity(info);
        if (!FarmUserContextLoader.isLogin()) {
            throw new RuntimeException("请登录后分享知识");
        }
        SocialShare share = new SocialShare();
        share.setName(title);
        share.setCtime(FarmTimeTool.getTimeDate14());
        share.setState("1");
        share.setCuserkey(FarmUserContextLoader.getCurrentUserKey());
        share.setAppid(appId);
        share.setAppmodel(appModel.name());
        share.setSharetype(isNeedCode ? "1" : "0");
        share.setSharelive(liveHour);
        share.setVisitnum(0);
        share.setSharekey(FarmUUID.getUUID32().toLowerCase().substring(16, 32));
        share.setSharesecret(FarmUUID.getUUID32().toLowerCase().substring(26, 32));
        socialShareDao.insert(share);
        return share;
    }

    @Transactional
    @Override
    public SocialShare visitShare(String shareKey, String shareSecret) {
        SocialShare share = socialShareDao.queryOne(DBRuleList.getInstance().add(new DBRule("SHAREKEY", shareKey, "=")).toList());
        if (share == null) {
            throw new RuntimeException("分享链接无效，无此资源");
        }
        //有效期（小时）
        int hourNum = share.getSharelive();
        try {
            Date startDate = FarmTimeTool.getFormatTimeDate(share.getCtime());
            Date endDate = FarmTimeTool.getDateAddHour(startDate, hourNum);
            if (hourNum > 0 && (new Date().getTime()) > endDate.getTime()) {
                throw new RuntimeException("分享链接过期，有效期：" + FarmTimeTool.format(endDate, "yyyy年MM月dd日HH时mm分ss秒"));
            }
        } catch (ParseException e) {
            throw new RuntimeException(e);
        }
        if (share.getSharetype().equals("1") && (!share.getSharesecret().equals(shareSecret))) {
            throw new RuntimeException("提取码无效：" + shareSecret);
        }
        share.setVisitnum(share.getVisitnum() + 1);
        socialShareDao.update(share);
        return share;
    }

    @Transactional
    @Override
    public SocialShare getSocialShareByKey(String shareKey) {
        SocialShare share = socialShareDao.queryOne(DBRuleList.getInstance().add(new DBRule("SHAREKEY", shareKey, "=")).toList());
        if (share == null) {
            throw new RuntimeException("分享链接无效，无此资源");
        }
        return share;
    }
    
    /*[tree：树形结构使用]
    @Transactional
    @Override
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        for (String sourceId : sourceIds) {
            // 移动节点
            SocialShare node = getSocialShareById(sourceId);
            if (!"NONE".equals(targetId)) {
                SocialShare target = getSocialShareById(targetId);
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            socialShareDao.update(node);
            // 构造所有树TREECODE
            List<SocialShare> list = socialShareDao.findSubNodes(sourceId);
            for (SocialShare treenode : list) {
                initTreeCode(treenode.getId());
            }
        }
    }*/

    /**[tree：树形结构使用]
     * 构造treecode字段
     * @param treeNodeId
    private void initTreeCode(String treeNodeId) {
    SocialShare node = socialShareDao.findById(treeNodeId);
    if (node.getParentid().equals("NONE")) {
    node.setTreecode(node.getId());
    } else {
    node.setTreecode(socialShareDao.findById(node.getParentid()).getTreecode() + node.getId());
    }
    socialShareDao.update(node);
    }
     */
    /* [tree：树形结构使用]
    @Transactional
    @Override
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            SocialShare node =  socialShareDao.findById(id);
            if (sort == 0) {
                sort = node.getSortcode();
            }
            node.setSortcode(sort++);
            socialShareDao.update(node);
        }
    }*/
}
