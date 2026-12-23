package org.farm2.social.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.social.domain.SocialComment;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**评论表 
 * @author cbtg自动生成  2025-4-21 11:09:29 
 */
@Repository
public class SocialCommentDao extends SuperDao {
    @Autowired
    private SocialCommentMapper socialCommentMapper;
    private static String TABLE_NAME = "SOCIAL_COMMENT";
    private static String PRIMARY_KEY = "ID";


    public SocialComment findById(String id) {
        return socialCommentMapper.findById(TABLE_NAME, id);
    }

    public List<SocialComment> findAll() {
        return socialCommentMapper.findAll(TABLE_NAME);
    }

    public void insert(SocialComment socialComment) {
        insert(socialCommentMapper, socialComment, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(SocialComment socialComment) {
        update(socialCommentMapper, socialComment, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        socialCommentMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        socialCommentMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        // 注入聚合字段 REPLYNUM：当前评论的"直接子回复"数（PARENTID = A.ID 且不为 'NONE'）。
        // 性能依赖 SOCIAL_COMMENT.PARENTID 索引；若缺失请 DBA 补 CREATE INDEX IDX_SOCIAL_COMMENT_PARENTID ON SOCIAL_COMMENT(PARENTID)。
        return queryData(socialCommentMapper, query,
                generateSelectFields(SocialComment.class, "A").ignore("PASSWORD").getTitles()
                        + ",(SELECT COUNT(*) FROM SOCIAL_COMMENT B WHERE B.PARENTID = A.ID AND B.PARENTID <> 'NONE') AS REPLYNUM",
                addAlias(TABLE_NAME, "A"));
    }

    public SocialComment queryOne(List<QueryRule> rules) {
        return queryOne(socialCommentMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(SocialComment.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), SocialComment.class);
    }
    public int countData(DataQuery query) {
        return countData(socialCommentMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(SocialComment.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(socialCommentMapper, query, addAlias(TABLE_NAME, "A"));
    }
    /**
     * 字段field上是否存在值value，id为id的记录除外（可以判断数据库中某个key是否存在的业务）
     *
     * @param excludeId 排除的id
     * @param fieldName
     * @param value
     * @return
     */
    public boolean isExist(String excludeId, String fieldName, String value) {
        if (StringUtils.isBlank(excludeId)) {
            excludeId = FarmUUID.getUUID32();
        }
        int n = socialCommentMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
    
    
    public List<SocialComment> find(List<QueryRule> rules) {
        return socialCommentMapper.find(TABLE_NAME, rules);
    }
    
    
    /**[tree：树形结构使用]
    public List<SocialComment> findSubNodes(String id) {
        return socialCommentMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }
    */
    /**[tree：树形结构使用]
    public List<SocialComment> findByParentId(String parentId) {
        return socialCommentMapper.findByParentId(TABLE_NAME, parentId);
    }
     */
}
