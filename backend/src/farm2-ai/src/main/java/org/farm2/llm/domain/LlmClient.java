package org.farm2.llm.domain;

import lombok.Data;

/**大模型接口 
 * @author cbtg自动生成  2025-2-13 22:00:30 
 */
@Data
public class LlmClient {
    private String id;
    private String state;
    private String note;
    private String etime;
    private String name;
    private String implclass;
    private String apikey;
    private String appkeys;
    private String title;
    private String baseurl;
    private String modelkey;
    private Integer tokensize;
    private String proxyip;
    private Integer proxyport;
    //----------------------
    private String funckey;//模型类型，如：对话模型，向量模型
    private Integer modellevel;//自动选择优先级：组件配置"自动适配"模型时优先选高档接口，取值0:低/1:中/2:高，空值视为0(低)
    private Integer dimensions;//向量尺寸，如1024
    private String enformat;//编码格式，如float
    private String thinkable;//深度思考类型
    private String toolable;//支持工具调用：1支持/0不支持（智能体节点 AUTO 选型收敛依据）
}