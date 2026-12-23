package org.farm2.form.service.impl;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.form.dao.FormCategoryDao;
import org.farm2.form.dao.FormDefineDao;
import org.farm2.form.domain.FormCategory;
import org.farm2.form.service.FormCategoryServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 表单分类（树形）维护
 *
 * @author SPL
 */
@Service
public class FormCategoryServiceImpl implements FormCategoryServiceInter {

    @Autowired
    private FormCategoryDao formCategoryDao;
    @Autowired
    private FormDefineDao formDefineDao;

    @Override
    public DataResult getTreeData(DataQuery query) {
        Object parentid = query.getRuleValue("PARENTID");
        Map<String, Integer> defineCounts = getDefineCounts();
        if (parentid == null || StringUtils.isBlank(parentid.toString())) {
            //根行：虚拟"表单分类"节点
            List<Map<String, Object>> list = new ArrayList<>();
            Map<String, Object> node = new HashMap<>();
            node.put("ID", "NONE");
            node.put("value", "NONE");
            node.put("NAME", "表单分类");
            node.put("isLeaf", formCategoryDao.countChildren("NONE") <= 0);
            //根节点显示全部有效定义总数（不能用累计 map 求和：后代数已在祖先行重复计入）
            node.put("DEFINECOUNT", formDefineDao.countData(DataQuery.getInstance()
                    .addRule(new DBRule("STATE", "1", "="))));
            list.add(node);
            return new DataResult(list, 1);
        }
        List<FormCategory> children = formCategoryDao.findByParentid(parentid.toString());
        List<Map<String, Object>> rows = new ArrayList<>();
        for (FormCategory child : children) {
            Map<String, Object> row = new HashMap<>();
            row.put("ID", child.getId());
            row.put("value", child.getId());
            row.put("NAME", child.getName());
            row.put("NOTE", child.getNote());
            row.put("SORTCODE", child.getSortcode());
            row.put("isLeaf", formCategoryDao.countChildren(child.getId()) <= 0);
            row.put("DEFINECOUNT", defineCounts.getOrDefault(child.getId(), 0));
            rows.add(row);
        }
        return new DataResult(rows, rows.size());
    }

    @Override
    public FormCategory insert(FormCategory entity) {
        if (StringUtils.isBlank(entity.getName())) {
            throw new RuntimeException("分类名称不能为空");
        }
        String parentid = StringUtils.isBlank(entity.getParentid()) ? "NONE" : entity.getParentid();
        entity.setParentid(parentid);
        if (!"NONE".equals(parentid) && formCategoryDao.findById(parentid) == null) {
            throw new RuntimeException("父分类不存在:" + parentid);
        }
        entity.setState("1");
        entity.setTreecode("");//先占位，插入后按 父TREECODE+自身ID 回填
        if (entity.getSortcode() == null) {
            entity.setSortcode(1);
        }
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        entity.setState("1");
        formCategoryDao.insert(entity);
        //回填 TREECODE：父链 + 自身 ID（顶级即自身 ID）
        String parentTreecode = "NONE".equals(parentid) ? "" : formCategoryDao.findById(parentid).getTreecode();
        entity.setTreecode(parentTreecode + entity.getId());
        formCategoryDao.update(entity);
        return entity;
    }

    @Override
    public FormCategory update(FormCategory entity) {
        FormCategory exist = formCategoryDao.findById(entity.getId());
        if (exist == null || !"1".equals(exist.getState())) {
            throw new RuntimeException("分类不存在:" + entity.getId());
        }
        if (StringUtils.isBlank(entity.getName())) {
            throw new RuntimeException("分类名称不能为空");
        }
        exist.setName(entity.getName());
        exist.setNote(entity.getNote());
        if (entity.getSortcode() != null) {
            exist.setSortcode(entity.getSortcode());
        }
        FarmDbFields.initUpdateBean(exist, FarmUserContextLoader.getCurrentUser());
        formCategoryDao.update(exist);
        return exist;
    }

    @Override
    public void delete(String id) {
        FormCategory exist = formCategoryDao.findById(id);
        if (exist == null || !"1".equals(exist.getState())) {
            throw new RuntimeException("分类不存在:" + id);
        }
        if (formCategoryDao.countChildren(id) > 0) {
            throw new RuntimeException("请先删除子分类:" + exist.getName());
        }
        if (formDefineDao.countByCategoryid(id) > 0) {
            throw new RuntimeException("分类下存在表单定义，不能删除:" + exist.getName());
        }
        //物理删（删除保护已是充分安全网，不留逻辑删死行）
        formCategoryDao.deleteById(id);
    }

    @Override
    public List<FormCategory> getChildren(String parentid) {
        return formCategoryDao.findByParentid(parentid);
    }

    @Override
    public Map<String, Integer> getDefineCounts() {
        //直属数：按 CATEGORYID 精确匹配（与点节点时右侧列表的过滤口径一致；
        //不做后代累计——列表只显示直属，徽标累计会误导）
        Map<String, Integer> direct = new HashMap<>();
        for (Map<String, Object> row : formDefineDao.queryData(DataQuery.getInstance()
                        .addRule(new DBRule("STATE", "1", "="))
                        .setCount(false).setPageSizeAll())
                .getData()) {
            String categoryid = String.valueOf(row.get("CATEGORYID"));
            direct.merge(categoryid, 1, Integer::sum);
        }
        return direct;
    }
}
