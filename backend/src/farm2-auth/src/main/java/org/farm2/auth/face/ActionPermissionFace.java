package org.farm2.auth.face;

/**
 * 编程式权限判定 Face（v0.17.0）。
 * <p>
 * 注解 {@code @PreAuthorize} 只能表达静态权限点；当同一端点的鉴权取决于请求体内容
 * （如档案保存的 contacts 载荷可选，传了才要求联系方式维护权限）时，业务模块经本接口
 * 在 Controller 内做条件鉴权。实现由 farm2-main 的 FarmActionCheck 提供
 * （与 @farmAction.has SpEL 同一口径：多参数为 OR、管理员全通过、具体权限点不收口通配）。
 *
 * @author SPL
 */
public interface ActionPermissionFace {

    /**
     * 当前登录用户是否持有任一权限点（OR 语义）。
     *
     * @param keys 权限点
     * @return 任一命中返回 true
     */
    boolean has(String... keys);
}
