package org.farm2.social.service;

import org.farm2.social.domain.SocialShare;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 链接分享
 *
 * @author cbtg自动生成  2025-4-22 14:57:29
 */
public interface SocialShareServiceInter {

    public SocialShare insertSocialShareEntity(SocialShare socialShare);

    public SocialShare editSocialShareEntity(SocialShare socialShare);

    public void delSocialShare(String id);

    public SocialShare getSocialShareById(String id);

    public List<SocialShare> getSocialShares(DataQuery query);

    public DataResult searchSocialShare(DataQuery query);

    public int getSocialShareNum(DataQuery query);

    public int getNum(DataQuery query);

    /**
     * 生成链接分享
     *
     * @param appModel   业务模型
     * @param appId      业务id
     * @param title      内容名称
     * @param isNeedCode 是否需要提取码
     * @param liveHour   有效期：0表示永久
     * @return
     */
    public SocialShare addShare(F2EObjectT appModel, String appId, String title, boolean isNeedCode, int liveHour);

    /**
     * 访问一个分享，返回分享信息（过期或不存在会报错）
     *
     * @param shareKey
     * @return
     */
    public SocialShare visitShare(String shareKey, String shareSecret);

    /**
     * 获取分享信息
     *
     * @param shareKey
     * @return
     */
    public SocialShare getSocialShareByKey(String shareKey);
    /*[tree：树形结构使用]
    public void moveTreeNode(List<String> ids, String id);

    void autoSort(List<String> ids);
    */
}
