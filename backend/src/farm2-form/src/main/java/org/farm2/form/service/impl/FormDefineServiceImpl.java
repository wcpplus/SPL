package org.farm2.form.service.impl;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.form.dao.FormCategoryDao;
import org.farm2.form.dao.FormDefineDao;
import org.farm2.form.dao.FormFieldDao;
import org.farm2.form.dao.FormGroupDao;
import org.farm2.form.dao.FormVersionDao;
import org.farm2.form.domain.FormDefine;
import org.farm2.form.domain.FormVersion;
import org.farm2.form.enums.FormAnchorKeyEnum;
import org.farm2.form.face.FormRefFace;
import org.farm2.form.face.FormRefInfo;
import org.farm2.form.service.FormDefineServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 表单定义维护（业务按 KEY 绑定引用）
 *
 * @author SPL
 */
@Service
public class FormDefineServiceImpl implements FormDefineServiceInter {

    @Autowired
    private FormDefineDao formDefineDao;
    @Autowired
    private FormCategoryDao formCategoryDao;
    @Autowired
    private FormVersionDao formVersionDao;
    @Autowired
    private FormGroupDao formGroupDao;
    @Autowired
    private FormFieldDao formFieldDao;
    /** 各业务模块的表单引用上报实现（farm2-flow 等；无实现时为空表，本模块可独立运行） */
    @Autowired(required = false)
    private List<FormRefFace> formRefFaces = new ArrayList<>();

    @Override
    public DataResult search(DataQuery query) {
        return formDefineDao.queryData(query);
    }

    @Override
    public FormDefine insert(FormDefine entity) {
        validate(entity, true);
        entity.setState("1");
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        entity.setState("1");
        formDefineDao.insert(entity);
        return entity;
    }

    @Override
    public FormDefine update(FormDefine entity) {
        FormDefine exist = formDefineDao.findById(entity.getId());
        if (exist == null || !"1".equals(exist.getState())) {
            throw new RuntimeException("表单定义不存在:" + entity.getId());
        }
        //KEY 不允许变更：业务已按 KEY 绑定（如 HR_EMP_PROFILE），改了绑定即失效
        if (!exist.getFormkey().equals(entity.getFormkey())) {
            throw new RuntimeException("绑定标识(KEY)创建后不可修改:" + exist.getFormkey());
        }
        validate(entity, false);
        exist.setName(entity.getName());
        exist.setNote(entity.getNote());
        exist.setCategoryid(entity.getCategoryid());
        if (entity.getSortcode() != null) {
            exist.setSortcode(entity.getSortcode());
        }
        if (StringUtils.isNotBlank(entity.getState())) {
            exist.setState(entity.getState());
        }
        FarmDbFields.initUpdateBean(exist, FarmUserContextLoader.getCurrentUser());
        formDefineDao.update(exist);
        return exist;
    }

    /** 幂等：已不存在（重复删除/级联已清）直接放过；停用(0)/历史逻辑删残留(9)均可删，安全由锚点+引用校验保证 */
    @Transactional
    @Override
    public void delete(String id) {
        FormDefine exist = formDefineDao.findById(id);
        if (exist == null) {
            return;
        }
        //锚点 KEY：代码级契约（消费方按 KEY 绑定，如 HR 档案），禁止删除
        for (FormAnchorKeyEnum anchor : FormAnchorKeyEnum.values()) {
            if (anchor.name().equals(exist.getFormkey())) {
                throw new RuntimeException("锚点表单「" + anchor.getTitle() + "」(" + exist.getFormkey()
                        + ")被业务代码绑定，禁止删除");
            }
        }
        //业务引用校验：被任一模块引用（流程版本冻结快照等）则拒，报引用方
        List<FormRefInfo> refs = getRefs(exist.getFormkey());
        if (!refs.isEmpty()) {
            FormRefInfo first = refs.get(0);
            throw new RuntimeException("表单被" + first.getSource() + "引用（" + first.getDetail()
                    + (refs.size() > 1 ? " 等" + refs.size() + "处" : "") + "），不能删除:" + exist.getName());
        }
        //物理级联删：字段/分组 → 版本行 → 定义行（引用校验已是充分安全网，不留逻辑删死行）
        for (FormVersion version : formVersionDao.findByDefineid(id)) {
            formFieldDao.deleteByVersionid(version.getId());
            formGroupDao.deleteByVersionid(version.getId());
        }
        formVersionDao.deleteByDefineid(id);
        formDefineDao.deleteById(id);
    }

    @Override
    public List<FormRefInfo> getRefs(String formkey) {
        List<FormRefInfo> result = new ArrayList<>();
        for (FormRefFace face : formRefFaces) {
            result.addAll(face.getRefs(formkey));
        }
        return result;
    }

    @Override
    public List<FormDefine> findByKeyPrefix(String keyPrefix) {
        return formDefineDao.findByKeyPrefix(keyPrefix);
    }

    @Override
    public void batchSetCategory(List<String> ids, String categoryid) {
        if (ids == null || ids.isEmpty()) {
            throw new RuntimeException("请选择要移动的表单定义");
        }
        String ctg = StringUtils.isBlank(categoryid) ? "NONE" : categoryid;
        if (!"NONE".equals(ctg) && formCategoryDao.findById(ctg) == null) {
            throw new RuntimeException("目标分类不存在:" + ctg);
        }
        for (String id : ids) {
            FormDefine exist = formDefineDao.findById(id);
            if (exist == null || "9".equals(exist.getState())) {
                throw new RuntimeException("表单定义不存在:" + id);
            }
            exist.setCategoryid(ctg);
            FarmDbFields.initUpdateBean(exist, FarmUserContextLoader.getCurrentUser());
            formDefineDao.update(exist);
        }
    }

    @Override
    public FormDefine getById(String id) {
        return formDefineDao.findById(id);
    }

    @Override
    public FormDefine getByKey(String key) {
        return formDefineDao.findByKey(key);
    }

    /** 锚点 KEY 注册清单（FormAnchorKeyEnum）+ 占用状态（已被定义占用者附占用表单名） */
    @Override
    public List<Map<String, String>> getAnchorKeys() {
        List<Map<String, String>> result = new ArrayList<>();
        for (FormAnchorKeyEnum anchor : FormAnchorKeyEnum.values()) {
            Map<String, String> item = new HashMap<>();
            item.put("key", anchor.name());
            item.put("title", anchor.getTitle());
            item.put("note", anchor.getNote());
            FormDefine used = formDefineDao.findByKey(anchor.name());
            item.put("usedBy", used == null ? "" : used.getName());
            result.add(item);
        }
        return result;
    }

    /** 校验：名称非空、KEY 格式大写标识符、KEY 全局唯一（新增时）、分类存在 */
    private void validate(FormDefine entity, boolean isInsert) {
        if (StringUtils.isBlank(entity.getName())) {
            throw new RuntimeException("表单名称不能为空");
        }
        if (isInsert) {
            if (StringUtils.isBlank(entity.getFormkey())
                    || !entity.getFormkey().matches("^[A-Z][A-Z0-9_]{1,63}$")) {
                throw new RuntimeException("绑定标识(KEY)须为大写字母开头的大写字母/数字/下划线(2~64位):" + entity.getFormkey());
            }
            if (formDefineDao.findByKey(entity.getFormkey()) != null) {
                throw new RuntimeException("绑定标识(KEY)已存在:" + entity.getFormkey());
            }
        }
        String categoryid = StringUtils.isBlank(entity.getCategoryid()) ? "NONE" : entity.getCategoryid();
        entity.setCategoryid(categoryid);
        if (!"NONE".equals(categoryid)) {
            if (formCategoryDao.findById(categoryid) == null) {
                throw new RuntimeException("所属分类不存在:" + categoryid);
            }
        }
        if (entity.getSortcode() == null) {
            entity.setSortcode(1);
        }
    }
}
