package org.farm2.social.dao;

import org.apache.ibatis.annotations.Mapper;
import org.farm2.base.db.SuperMapper;
import org.farm2.social.domain.SocialEvalu;

/**用户评价明细
 */
@Mapper
public interface SocialEvaluMapper extends SuperMapper<SocialEvalu> {}
