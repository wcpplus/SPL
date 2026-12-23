package org.farm2.social.service;

import java.util.Collection;
import java.util.Set;

/**
 * 社交目标对象存在性校验器（解耦扩展点）。
 *
 * <p>社交模块（{@code farm2-social}）不能反向依赖业务主域模块（否则形成循环依赖），
 * 因此对"书签/收藏等绑定的业务对象是否已被删除"的判断通过本接口下沉到各主域实现：
 * 例如知识域提供 KNOW 的校验器。由 {@code farm2-service} 启动时统一装配。</p>
 *
 * <p>用于后台书签管理页标记"业务对象已失效"（如知识被删除），提示管理员清理孤儿数据。</p>
 */
public interface SocialTargetExistChecker {

    /**
     * 本校验器负责的业务模型，取值见 {@code org.farm2.base.event.enums.F2EObjectT}，
     * 例如 "KNOW"。
     */
    String supportAppModel();

    /**
     * 批量返回给定 id 集合中"仍然存在（未删除）"的 id 集合。
     * 调用方用 (全部 id - 存在 id) 得到失效 id。
     *
     * @param appIds 待校验的业务对象 id
     * @return 仍然存在的 id 集合
     */
    Set<String> findExistingIds(Collection<String> appIds);
}
