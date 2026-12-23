package org.farm2.hr.flow;

import org.farm2.form.dao.FormFieldDao;
import org.farm2.form.dao.FormGroupDao;
import org.farm2.form.domain.FormDefine;
import org.farm2.form.domain.FormField;
import org.farm2.form.domain.FormGroup;
import org.farm2.form.domain.FormVersion;
import org.farm2.form.service.FormDefineServiceInter;
import org.farm2.form.service.FormVersionServiceInter;
import org.farm2.form.service.impl.FormFieldType;
import org.farm2.flow.node.FlowDynamicField;
import org.farm2.flow.node.FlowDynamicFieldProvider;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 员工档案动态字段提供者：HR_EMP_PROFILE 已发布表单的可写字段（流程动态映射目标口径）。
 *
 * <p>排除：明细分组的列字段（本期不支持明细映射）、静态文本、用户详情按钮。
 *
 * @author SPL
 */
@Component
public class HrProfileDynamicFieldProvider implements FlowDynamicFieldProvider {

    /** schema 标识=员工档案表单锚点 KEY */
    public static final String SCHEMA_KEY = "HR_EMP_PROFILE";

    private final FormDefineServiceInter formDefineServiceImpl;
    private final FormVersionServiceInter formVersionServiceImpl;
    private final FormGroupDao formGroupDao;
    private final FormFieldDao formFieldDao;

    public HrProfileDynamicFieldProvider(FormDefineServiceInter formDefineServiceImpl,
                                         FormVersionServiceInter formVersionServiceImpl,
                                         FormGroupDao formGroupDao,
                                         FormFieldDao formFieldDao) {
        this.formDefineServiceImpl = formDefineServiceImpl;
        this.formVersionServiceImpl = formVersionServiceImpl;
        this.formGroupDao = formGroupDao;
        this.formFieldDao = formFieldDao;
    }

    @Override
    public String getSchemaKey() {
        return SCHEMA_KEY;
    }

    @Override
    public List<FlowDynamicField> getFields() {
        FormDefine define = formDefineServiceImpl.getByKey(SCHEMA_KEY);
        if (define == null) {
            return List.of();
        }
        FormVersion template = formVersionServiceImpl.getPublishedRow(define.getId());
        if (template == null) {
            return List.of();
        }
        List<FormGroup> groups = formGroupDao.findByVersionid(template.getId());
        groups.sort(Comparator.comparing(g -> g.getSortcode() == null ? 0 : g.getSortcode()));
        Set<String> detailGroupIds = new HashSet<>();
        for (FormGroup g : groups) {
            if ("2".equals(g.getGtype())) {
                detailGroupIds.add(g.getId());
            }
        }
        List<FormField> fields = formFieldDao.findByVersionid(template.getId());
        fields.sort(Comparator.comparing(f -> f.getSortcode() == null ? 0 : f.getSortcode()));
        return fields.stream()
                .filter(f -> !detailGroupIds.contains(f.getGroupid()))
                .filter(f -> !FormFieldType.STATIC_TEXT.equals(f.getFieldtype())
                        && !FormFieldType.USER_DETAIL.equals(f.getFieldtype()))
                .map(f -> {
                    String groupName = groups.stream()
                            .filter(g -> g.getId().equals(f.getGroupid()))
                            .map(FormGroup::getName).findFirst().orElse("");
                    boolean multi = FormFieldType.DIC_MULTI.equals(f.getFieldtype())
                            || FormFieldType.FILE.equals(f.getFieldtype())
                            || FormFieldType.OPTION_MULTI.equals(f.getFieldtype());
                    return new FlowDynamicField(f.getFieldkey(), f.getName(), f.getFieldtype(),
                            "1".equals(f.getIsrequired()), multi, groupName);
                })
                .toList();
    }
}
