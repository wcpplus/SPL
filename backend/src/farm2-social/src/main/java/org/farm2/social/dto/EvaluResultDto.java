package org.farm2.social.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 评价提交结果
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class EvaluResultDto {
    /**提交的评分（1-10）*/
    private int point;
    /**评价平均分（总分/评价次数）*/
    private int average;
    /**是否首次评价或评分发生了变化（相同时不产生事件）*/
    private boolean changed;
}
