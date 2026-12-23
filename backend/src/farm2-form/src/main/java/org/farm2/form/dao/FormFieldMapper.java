package org.farm2.form.dao;

import org.apache.ibatis.annotations.Mapper;
import org.farm2.base.db.SuperMapper;
import org.farm2.form.domain.FormField;

/**
 * FormField
 *
 * @author SPL
 */
@Mapper
public interface FormFieldMapper extends SuperMapper<FormField> {
}
