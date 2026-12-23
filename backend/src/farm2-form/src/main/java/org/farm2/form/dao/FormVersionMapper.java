package org.farm2.form.dao;

import org.apache.ibatis.annotations.Mapper;
import org.farm2.base.db.SuperMapper;
import org.farm2.form.domain.FormVersion;

/**
 * FormVersion
 *
 * @author SPL
 */
@Mapper
public interface FormVersionMapper extends SuperMapper<FormVersion> {
}
