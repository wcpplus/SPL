package org.farm2.social.service;

import org.farm2.social.domain.SocialEvalu;
import org.farm2.social.domain.SocialInfo;
import org.farm2.social.dto.EvaluResultDto;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**社交属性信息 
 * @author cbtg自动生成  2025-4-21 11:00:49 
 */
public interface SocialInfoServiceInter {

    public SocialInfo insertSocialInfoEntity(SocialInfo socialInfo);

    public SocialInfo editSocialInfoEntity(SocialInfo socialInfo);

    public void delSocialInfo(String id);

    public SocialInfo getSocialInfoById(String id);

    public List<SocialInfo> getSocialInfos(DataQuery query);

    public DataResult searchSocialInfo(DataQuery query);

    public int getSocialInfoNum(DataQuery query);
    
    public int getNum(DataQuery query);

    public SocialInfo loadInfo(F2EObjectT socialAppModel, String appId, boolean cacheAble);

    /**
     * 提交评价（首次评价写入明细，重复评价覆盖旧分并同步总分）
     *
     * @return 评价结果（平均分、评分是否变化）；业务事件由调用方在 Controller 层携带对象作者发出
     */
    public EvaluResultDto doEvaluPoint(F2EObjectT appModel, String appId, int point);

    /**
     * 获得当前登录用户对指定应用对象的评价明细（未登录或未评价返回null）
     *
     * @param appModel
     * @param appId
     */
    public SocialEvalu getMyEvalu(F2EObjectT appModel, String appId);

    /**
     * 后台分页查询评价明细（规则中按APPID/APPMODEL过滤）
     *
     * @param query
     */
    public DataResult searchSocialEvalu(DataQuery query);

    /**
     * 增加访问量
     *
     * @param appModel
     * @param appId
     * @param addNum   增加的访问量数量
     */
    public int addVisitNum(F2EObjectT appModel, String appId, int addNum);
    /*[tree：树形结构使用]
    public void moveTreeNode(List<String> ids, String id);
    
    void autoSort(List<String> ids);
    */
}
