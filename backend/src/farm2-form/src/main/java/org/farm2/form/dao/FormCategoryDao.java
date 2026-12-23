package org.farm2.form.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.form.domain.FormCategory;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 表单分类
 *
 * @author SPL
 */
@Repository
public class FormCategoryDao extends SuperDao {
    @Autowired
    private FormCategoryMapper formCategoryMapper;
    private static String TABLE_NAME = "FORM_CATEGORY";
    private static String PRIMARY_KEY = "ID";

    public FormCategory findById(String id) {
        return formCategoryMapper.findById(TABLE_NAME, id);
    }

    public void insert(FormCategory entity) {
        insert(formCategoryMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(FormCategory entity) {
        update(formCategoryMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        formCategoryMapper.deleteById(TABLE_NAME, id);
    }

    /** 查某父节点下有效子分类（树懒加载用，按 SORTCODE） */
    public List<FormCategory> findByParentid(String parentid) {
        return queryData(DataQuery.getInstance()
                        .addRule(new DBRule("PARENTID", parentid, "="))
                        .addRule(new DBRule("STATE", "1", "="))
                        .addSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC))
                        .setCount(false).setPageSizeAll())
                .getData(FormCategory.class);
    }

    /** 有效子节点数（树 isLeaf/删除保护用） */
    public int countChildren(String parentid) {
        return countData(DataQuery.getInstance()
                .addRule(new DBRule("PARENTID", parentid, "="))
                .addRule(new DBRule("STATE", "1", "=")));
    }

    public DataResult queryData(DataQuery query) {
        return queryData(formCategoryMapper, query,
                generateSelectFields(FormCategory.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(formCategoryMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
