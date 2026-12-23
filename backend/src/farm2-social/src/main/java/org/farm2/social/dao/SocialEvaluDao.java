package org.farm2.social.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.social.domain.SocialEvalu;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**用户评价明细
 */
@Repository
public class SocialEvaluDao extends SuperDao {
    @Autowired
    private SocialEvaluMapper socialEvaluMapper;
    private static String TABLE_NAME = "SOCIAL_EVALU";
    private static String PRIMARY_KEY = "ID";


    public SocialEvalu findById(String id) {
        return socialEvaluMapper.findById(TABLE_NAME, id);
    }

    public List<SocialEvalu> findAll() {
        return socialEvaluMapper.findAll(TABLE_NAME);
    }

    public void insert(SocialEvalu socialEvalu) {
        insert(socialEvaluMapper, socialEvalu, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(SocialEvalu socialEvalu) {
        update(socialEvaluMapper, socialEvalu, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        socialEvaluMapper.deleteById(TABLE_NAME, id);
    }

    public void delete(List<QueryRule> rules) {
        socialEvaluMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(socialEvaluMapper, query, generateSelectFields(SocialEvalu.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public SocialEvalu queryOne(List<QueryRule> rules) {
        return queryOne(socialEvaluMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(SocialEvalu.class, "A").getTitles(), addAlias(TABLE_NAME, "A"), SocialEvalu.class);
    }

    public int countData(DataQuery query) {
        return countData(socialEvaluMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public List<SocialEvalu> find(List<QueryRule> rules) {
        return socialEvaluMapper.find(TABLE_NAME, rules);
    }
}
