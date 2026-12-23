package org.farm2.social.service;

import org.farm2.social.domain.SocialJoin;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 用户收藏
 *
 * @author cbtg自动生成  2025-4-24 10:15:10
 */
public interface SocialJoinServiceInter {

    public SocialJoin insertSocialJoinEntity(SocialJoin socialJoin);

    public SocialJoin editSocialJoinEntity(SocialJoin socialJoin);

    public void delSocialJoin(String id);

    public void delSocialJoinByAppid(String appid);

    public SocialJoin getSocialJoinById(String id);

    public List<SocialJoin> getSocialJoins(DataQuery query);

    public DataResult searchSocialJoin(DataQuery query);

    public int getSocialJoinNum(DataQuery query);

    public int getNum(DataQuery query);

    public boolean join(F2EObjectT appModel, String appId);

    public boolean joinIs(F2EObjectT appModel, String appId, Boolean isCache);

    /**
     * 查询收藏知识
     *
     * @param dataQuery
     * @return
     */
    public DataResult searchJoinKnow(DataQuery dataQuery);

    /**
     * 查询收藏知识
     *
     * @param dataQuery
     * @return
     */
    public DataResult searchJoinTag(DataQuery dataQuery);

    /**
     * 获得用户收藏标签数量
     *
     * @param userKey
     * @return
     */
    public int getJoinNum(String userKey, F2EObjectT model);

    public SocialJoin getSocialJoinByAppId(String appid);

    /**
     * 获得业务模型下用户收藏appid合集
     *
     * @param currentUserKey
     * @param socialAppModel
     * @return
     */
    public List<String> getSocialJoinsByUserModel(String currentUserKey, F2EObjectT socialAppModel);
    /*[tree：树形结构使用]
    public void moveTreeNode(List<String> ids, String id);
    
    void autoSort(List<String> ids);
    */
}
