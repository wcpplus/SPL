package com.farm2.llm.client.inter;

import lombok.Data;
import org.farm2.llm.domain.LlmClient;

import java.util.HashMap;
import java.util.Map;

/**
 * 大模型对话接口
 */
public interface Farm2ClientInter {
    /**
     * 设置客户端参数
     *
     * @param client
     */
    public void init(LlmClient client);

    /**
     * 该实现需要配置的参数及默认值。
     * key 不存在 = 前端隐藏该参数项；
     * {@link ParamConf#getDefaultValue()} 为空串 = 显示但无默认值，非空 = 显示并带出默认值；
     * {@link ParamConf#isRequired()} 控制前端必填校验。
     * 默认返回全部参数（未来新实现类不重写时行为与历史一致）。
     *
     * @return 参数key -> 参数配置
     */
    public default Map<String, ParamConf> getNeedParams() {
        Map<String, ParamConf> params = new HashMap<>();
        params.put("baseurl", ParamConf.required());
        params.put("apikey", ParamConf.optional());
        params.put("modelkey", ParamConf.required());
        params.put("tokensize", ParamConf.required());
        params.put("dimensions", ParamConf.optional());
        params.put("enformat", ParamConf.optional());
        return params;
    }

    /**
     * 客户端参数配置项（前端表单项的显隐/默认值/必填规则）
     */
    @Data
    class ParamConf {
        /**
         * 默认值（空串表示无默认值）
         */
        private String defaultValue = "";
        /**
         * 是否必填
         */
        private boolean required;

        public ParamConf() {
        }

        public ParamConf(String defaultValue, boolean required) {
            this.defaultValue = defaultValue;
            this.required = required;
        }

        /**
         * 必填、无默认值
         */
        public static ParamConf required() {
            return new ParamConf("", true);
        }

        /**
         * 非必填、无默认值
         */
        public static ParamConf optional() {
            return new ParamConf("", false);
        }

        /**
         * 带默认值
         */
        public static ParamConf of(String defaultValue, boolean required) {
            return new ParamConf(defaultValue, required);
        }
    }
}
