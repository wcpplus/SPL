package org.farm2.service.utils;

import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.face.FarmParameter;
import org.farm2.base.parameter.FarmParameterInter;
import org.farm2.base.web.Farm2BeanFactory;
import org.farm2.search.api.dto.SearchDto;
import org.farm2.search.api.dto.SearchLimitDto;

/**
 * 检索词解析器。
 * <p>当前仅保留检索精度（accurate）的解析：优先取查询条件中的 ACCURATE 限制，否则取后台参数
 * {@code farm2.config.lucene.search.accurate}。两档语义：{@code 2}=精确（短语），其余（含旧 0/1）=宽松（多词 OR）。
 */
public class FarmSearchAnalysisUtils {

    /**
     * 从检索条件中查找检索精确度
     *
     * @param searchDto
     * @return
     */
    public static String getAccurate(@Valid SearchDto searchDto) {
        if (searchDto.getLimits() != null) {
            for (SearchLimitDto node : searchDto.getLimits()) {
                if (node.getModel().equals("ACCURATE") && node.getVal() != null && !node.getVal().isEmpty()) {
                    return node.getVal().get(0);
                }
            }
        }
        FarmParameterInter paramService = (FarmParameterInter) Farm2BeanFactory.getBean(FarmParameter.class);
        String state = paramService.getStringParameter("farm2.config.lucene.search.accurate");
        return StringUtils.isBlank(state) ? "1" : state;
    }
}
