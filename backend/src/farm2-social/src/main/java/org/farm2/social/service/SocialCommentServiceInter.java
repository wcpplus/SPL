package org.farm2.social.service;

import org.farm2.social.domain.SocialComment;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**评论表 
 * @author cbtg自动生成  2025-4-21 11:09:29 
 */
public interface SocialCommentServiceInter {

    public SocialComment insertSocialCommentEntity(SocialComment socialComment);

    public SocialComment editSocialCommentEntity(SocialComment socialComment);

    public void delSocialComment(String id);

    public SocialComment getSocialCommentById(String id);

    public List<SocialComment> getSocialComments(DataQuery query);

    public DataResult searchSocialComment(DataQuery query);

    public int getSocialCommentNum(DataQuery query);
    
    public int getNum(DataQuery query);

    public void addComment(F2EObjectT socialAppModel, String appId, String msg);

    public void addComment(F2EObjectT socialAppModel, String appId, String msg, String parentId);
    /**
     * 点赞评论
     *
     * @param id
     */
    public void doUp(String id);

    /**
     * 点踩评论
     *
     * @param id
     */
    public void doDown(String id);
    /*[tree：树形结构使用]
    public void moveTreeNode(List<String> ids, String id);
    
    void autoSort(List<String> ids);
    */
}
