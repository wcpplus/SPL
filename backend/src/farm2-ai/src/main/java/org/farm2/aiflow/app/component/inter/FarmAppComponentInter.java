package org.farm2.aiflow.app.component.inter;

import org.farm2.aiflow.app.component.utils.AppComponentUtils;
import org.farm2.aiflow.app.model.AiAppRunnerContext;
import org.farm2.aiflow.app.model.SkcChunk;
import org.farm2.aiflow.app.paras.model.JsonParamFieldModel;
import org.farm2.base.process.FarmProcessKey;

import java.util.List;
import java.util.Map;

/**
 * AI应用组件接口
 * 通过实现类来实现智能流程处理
 * 实现类需要在 AppComponentUtils 中注册
 */
public interface FarmAppComponentInter {

    /**
     * 获得切片器名称标题
     *
     * @return
     */
    public String getTitle();

    /**
     * 组件类型KEy
     * type: 'TYPE-APPCOM-RAGSEARCH',
     *
     * @return
     */
    public String getModelKey();

    /**
     * 组件描述
     *
     * @return
     */
    public String getDescription();


    /**
     * 获得切片器参数规格
     *
     * @return
     */
    public List<JsonParamFieldModel> getParams();

    /**
     * 执行组件
     *
     * @return
     */
    public void run(Map<String, Object> params, AiAppRunnerContext context);
}
