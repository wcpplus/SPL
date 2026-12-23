package org.farm2.form.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.form.domain.FormGroup;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.db.commons.DBSort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 表单分组
 *
 * @author SPL
 */
@Repository
public class FormGroupDao extends SuperDao {
    @Autowired
    private FormGroupMapper formGroupMapper;
    private static String TABLE_NAME = "FORM_GROUP";
    private static String PRIMARY_KEY = "ID";

    public FormGroup findById(String id) {
        return formGroupMapper.findById(TABLE_NAME, id);
    }

    public void insert(FormGroup entity) {
        insert(formGroupMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(FormGroup entity) {
        update(formGroupMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    /** 查版本下全部分组（按 SORTCODE） */
    public List<FormGroup> findByVersionid(String versionid) {
        return queryData(DataQuery.getInstance()
                        .addRule(new DBRule("VERSIONID", versionid, "="))
                        .addRule(new DBRule("STATE", "1", "="))
                        .addSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC))
                        .setCount(false).setPageSizeAll())
                .getData(FormGroup.class);
    }

    /** 物理删除版本下分组（仅草稿行可调用） */
    public void deleteByVersionid(String versionid) {
        formGroupMapper.delete(TABLE_NAME,
                DBRuleList.getInstance().add(new DBRule("VERSIONID", versionid, "=")).toList());
    }

    public DataResult queryData(DataQuery query) {
        return queryData(formGroupMapper, query,
                generateSelectFields(FormGroup.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }
}
