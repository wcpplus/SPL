package org.farm2.luser.face;

import java.util.List;
import java.util.Map;

/**
 * 用户列表 HR 信息富化 SPI（依赖倒置）。
 *
 * <p>接口定义在 farm2-auth、由 farm2-hr 实现并由 Spring 扫描注入，使 farm2-auth
 * 对 farm2-hr 保持编译期零依赖；HR 模块缺席时调用方以 {@code null} 实现处理（跳过富化）。
 *
 * @author SPL
 */
public interface LocalUserHrInfoFace {

    /**
     * 原地给用户查询结果行批量补 HR 列：
     * POSITIONNAME=当前主岗名称（无主岗为"—"），EMPSTATUS=员工状态中文名
     * （试用/正式/离职/退休；未办理入职为空串）。
     *
     * @param rows 用户列表行（含 LOGINNAME 列；原地写入）
     */
    void enrichUserRows(List<Map<String, Object>> rows);
}
