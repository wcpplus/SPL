package org.farm2.form.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.form.domain.FormVersion;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.db.commons.DBSort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 表单版本
 *
 * @author SPL
 */
@Repository
public class FormVersionDao extends SuperDao {
    @Autowired
    private FormVersionMapper formVersionMapper;
    private static String TABLE_NAME = "FORM_VERSION";
    private static String PRIMARY_KEY = "ID";

    public FormVersion findById(String id) {
        return formVersionMapper.findById(TABLE_NAME, id);
    }

    public void insert(FormVersion entity) {
        insert(formVersionMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(FormVersion entity) {
        update(formVersionMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    /** 查定义下指定状态的版本（如 0 草稿、1 当前发布） */
    public List<FormVersion> findByDefineidAndState(String defineid, String state) {
        return queryData(DataQuery.getInstance()
                        .addRule(new DBRule("DEFINEID", defineid, "="))
                        .addRule(new DBRule("STATE", state, "="))
                        .setCount(false))
                .getData(FormVersion.class);
    }

    /** 查定义下全部版本（按版本号倒序，取最大版本用） */
    public List<FormVersion> findByDefineid(String defineid) {
        return queryData(DataQuery.getInstance()
                        .addRule(new DBRule("DEFINEID", defineid, "="))
                        .addSort(new DBSort("VERSION", DBSort.SORT_TYPE.DESC))
                        .setCount(false).setPageSizeAll())
                .getData(FormVersion.class);
    }

    /** 定义下版本数（含草稿/历史） */
    public int countByDefineid(String defineid) {
        return countData(DataQuery.getInstance()
                .addRule(new DBRule("DEFINEID", defineid, "=")));
    }

    /** 物理删除定义下全部版本行（定义级联删除用；分组/字段须先按版本清） */
    public void deleteByDefineid(String defineid) {
        formVersionMapper.delete(TABLE_NAME,
                DBRuleList.getInstance().add(new DBRule("DEFINEID", defineid, "=")).toList());
    }

    public DataResult queryData(DataQuery query) {
        return queryData(formVersionMapper, query,
                generateSelectFields(FormVersion.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(formVersionMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
