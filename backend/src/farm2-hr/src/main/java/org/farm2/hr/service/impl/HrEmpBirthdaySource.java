package org.farm2.hr.service.impl;

import org.farm2.form.dao.FormFieldDao;
import org.farm2.form.dao.FormGroupDao;
import org.farm2.form.domain.FormDefine;
import org.farm2.form.domain.FormField;
import org.farm2.form.domain.FormGroup;
import org.farm2.form.domain.FormVersion;
import org.farm2.form.service.FormDefineServiceInter;
import org.farm2.form.service.FormVersionServiceInter;
import org.farm2.form.service.impl.FormFieldType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Set;

/**
 * 员工生日来源共享件（M2 从 HrEmpBirthdayRemindScanner 提取，扫描器与智能体工具共用，防口径漂移）：
 * 锚定链——发布模板首个 FIELDTYPE='20' 生日类型字段优先；无则回退首个 17 身份证
 * 类型字段（证件号第 7~14 位 yyyyMMdd 派生生日，保存期已过 GB11643+真实日历校验）；
 * 两者皆无则 null（功能休眠）。
 *
 * <p>只认标量字段：明细组列的值按 GROUPKEY 整组存 JSON，FIELDKEY 精确匹配查不到，
 * 锚到明细列会零行休眠并吞掉回退（与花名册 loadScalarFields 同口径排除 gtype=2）。
 * 每次调用重新解析（字段被删/换 key 即休眠，防历史值行仍在时误用）。
 */
@Component
public class HrEmpBirthdaySource {

    /** 生日来源：字段标识 + 是否从身份证号派生（true=取第 7~14 位 yyyyMMdd） */
    public record Source(String fieldkey, boolean deriveFromIdCard) {
    }

    @Autowired
    private FormDefineServiceInter formDefineService;
    @Autowired
    private FormVersionServiceInter formVersionService;
    @Autowired
    private FormFieldDao formFieldDao;
    @Autowired
    private FormGroupDao formGroupDao;

    /**
     * 解析生日来源：发布模板首个生日类型（20）字段优先；无则回退首个身份证类型（17）字段；
     * 两者皆无返回 null。
     */
    public Source resolve() {
        FormDefine define = formDefineService.getByKey("HR_EMP_PROFILE");
        if (define == null) {
            return null;
        }
        FormVersion published = formVersionService.getPublishedRow(define.getId());
        if (published == null) {
            return null;
        }
        Set<String> detailGroupIds = new HashSet<>();
        for (FormGroup group : formGroupDao.findByVersionid(published.getId())) {
            if ("2".equals(group.getGtype())) {
                detailGroupIds.add(group.getId());
            }
        }
        String idCardFieldkey = null;
        for (FormField field : formFieldDao.findByVersionid(published.getId())) {
            if (detailGroupIds.contains(field.getGroupid())) {
                continue;
            }
            if (FormFieldType.BIRTHDAY.equals(field.getFieldtype())) {
                return new Source(field.getFieldkey(), false);
            }
            if (idCardFieldkey == null && FormFieldType.ID_CARD.equals(field.getFieldtype())) {
                idCardFieldkey = field.getFieldkey();
            }
        }
        return idCardFieldkey == null ? null : new Source(idCardFieldkey, true);
    }

    /** 取生日串：身份证来源截取第 7~14 位（长度不足的脏值原样放行，由下游解析拒绝后跳过） */
    public static String birthdayOf(Source source, String rawValue) {
        if (source.deriveFromIdCard() && rawValue.length() >= 14) {
            return rawValue.substring(6, 14);
        }
        return rawValue;
    }
}
