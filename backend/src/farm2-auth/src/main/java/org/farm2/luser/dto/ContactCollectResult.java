package org.farm2.luser.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 联系方式批量收集结果（流程业务动作 / 批量入口用）。
 *
 * @author SPL
 */
@Data
public class ContactCollectResult {
    /** 本次实际新建的行 ID */
    private List<String> createdIds = new ArrayList<>();
    /** 因同类型同值已存在而跳过的类型码 */
    private List<String> skippedModels = new ArrayList<>();
    /** 幂等命中（同流程实例已收集过）：true 时 createdIds 为空、existingIds 为已有行 */
    private boolean idempotentHit;
    /** 幂等命中时的已有行 ID */
    private List<String> existingIds = new ArrayList<>();
}
