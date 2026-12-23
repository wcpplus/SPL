package org.farm2.form.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.form.domain.FormDefine;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 表单定义
 *
 * @author SPL
 */
@Repository
public class FormDefineDao extends SuperDao {
    @Autowired
    private FormDefineMapper formDefineMapper;
    private static String TABLE_NAME = "FORM_DEFINE";
    private static String PRIMARY_KEY = "ID";

    public FormDefine findById(String id) {
        return formDefineMapper.findById(TABLE_NAME, id);
    }

    public void insert(FormDefine entity) {
        insert(formDefineMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(FormDefine entity) {
        update(formDefineMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        formDefineMapper.deleteById(TABLE_NAME, id);
    }

    /** 按绑定标识查（KEY 全局唯一） */
    public FormDefine findByKey(String key) {
        List<FormDefine> rows = queryData(DataQuery.getInstance()
                        .addRule(new DBRule("FORMKEY", key, "="))
                        .addRule(new DBRule("STATE", "1", "="))
                        .setCount(false))
                .getData(FormDefine.class);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** 按 KEY 前缀查有效定义（如 FLOW_<流程KEY>_ 清流程残留内联表单；LIKE- 前缀匹配） */
    public List<FormDefine> findByKeyPrefix(String keyPrefix) {
        return queryData(DataQuery.getInstance()
                        .addRule(new DBRule("FORMKEY", keyPrefix, "like-"))
                        .addRule(new DBRule("STATE", "1", "="))
                        .setCount(false).setPageSizeAll())
                .getData(FormDefine.class);
    }

    /** 分类下有效定义数（分类删除保护用） */
    public int countByCategoryid(String categoryid) {
        return countData(DataQuery.getInstance()
                .addRule(new DBRule("CATEGORYID", categoryid, "="))
                .addRule(new DBRule("STATE", "1", "=")));
    }

    public DataResult queryData(DataQuery query) {
        return queryData(formDefineMapper, query,
                generateSelectFields(FormDefine.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(formDefineMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
