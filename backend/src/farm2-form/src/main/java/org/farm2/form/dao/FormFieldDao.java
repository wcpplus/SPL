package org.farm2.form.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.form.domain.FormField;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.WhereInRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 表单字段
 *
 * @author SPL
 */
@Repository
public class FormFieldDao extends SuperDao {
    @Autowired
    private FormFieldMapper formFieldMapper;
    private static String TABLE_NAME = "FORM_FIELD";
    private static String PRIMARY_KEY = "ID";

    public FormField findById(String id) {
        return formFieldMapper.findById(TABLE_NAME, id);
    }

    public void insert(FormField entity) {
        insert(formFieldMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(FormField entity) {
        update(formFieldMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    /** 查版本下全部字段（按 SORTCODE） */
    public List<FormField> findByVersionid(String versionid) {
        return queryData(DataQuery.getInstance()
                        .addRule(new DBRule("VERSIONID", versionid, "="))
                        .addRule(new DBRule("STATE", "1", "="))
                        .addSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC))
                        .setCount(false).setPageSizeAll())
                .getData(FormField.class);
    }

    /** 物理删除版本下字段（仅草稿行可调用） */
    public void deleteByVersionid(String versionid) {
        formFieldMapper.delete(TABLE_NAME,
                DBRuleList.getInstance().add(new DBRule("VERSIONID", versionid, "=")).toList());
    }

    /** 定义内按 FIELDKEY 查（跨该定义全部版本；撞 key 校验用，空版本集短路） */
    public List<FormField> findByDefineidAndFieldkey(Set<String> versionIds, String fieldkey) {
        if (versionIds == null || versionIds.isEmpty()) {
            return new ArrayList<>();
        }
        return queryData(DataQuery.getInstance()
                        .addRule(new WhereInRule("VERSIONID", versionIds))
                        .addRule(new DBRule("FIELDKEY", fieldkey, "="))
                        .setCount(false).setPageSizeAll())
                .getData(FormField.class);
    }

    /** 定义内全部字段（f### 序号扫描用，空版本集短路） */
    public List<FormField> findByVersionids(Set<String> versionIds) {
        if (versionIds == null || versionIds.isEmpty()) {
            return new ArrayList<>();
        }
        return queryData(DataQuery.getInstance()
                        .addRule(new WhereInRule("VERSIONID", versionIds))
                        .setCount(false).setPageSizeAll())
                .getData(FormField.class);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(formFieldMapper, query,
                generateSelectFields(FormField.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }
}
