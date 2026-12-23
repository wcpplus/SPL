package org.farm2.form.face;

import java.util.List;

/**
 * 表单引用上报 face（依赖倒置）：持有表单引用的业务模块（farm2-flow 等）实现并注册，
 * farm2-form 在「删除保护校验 / 列表引用列」时聚合所有实现，自身对业务模块零编译依赖。
 * 蓝本：farm2-ai 的 ChunkKnowFace（farm2-know 实现）。
 *
 * @author SPL
 */
public interface FormRefFace {

    /** 查表单被本模块业务引用的明细（无引用返回空表，勿返 null） */
    List<FormRefInfo> getRefs(String formkey);
}
