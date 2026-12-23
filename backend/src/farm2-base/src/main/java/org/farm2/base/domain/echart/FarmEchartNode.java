package org.farm2.base.domain.echart;

import lombok.Data;

// { id: 'id1', name: '技术文档',  symbolSize: 70, itemStyle: { color: '#91cc75' } },
//    { id: 'id2', name: '项目资料',  symbolSize: 20 }
@Data
public class FarmEchartNode {
    private String id;
    private String name;
    private Integer symbolSize;
    private FarmEchartItemStyle itemStyle;
    /**
     * 节点分类标识（如标签分级 DOMAIN/ENTITY/SCENE/MANAGE），供前端图例/分组展示，可空
     */
    private String category;
    /**
     * 真实标签 id。骨架+卫星结构下，卫星为"同名不同 id"的复制节点，其 id 唯一但 tagid 指向真实 SkcTag.id，
     * 供前端下钻时解析真实标签用。为空时前端回退使用 id。
     */
    private String tagid;
    /**
     * "是否属于当前登录用户已接触的标签"标记。
     * <p>
     * 语义：调用方为节点打上"我的"标记时为 true；未设置时前端应把 null 视为"未标注"，等价于 false。
     * <p>
     * 注意：此字段是"是否是我的"的展示标注，与权限过滤（getUserVisibleTagIds）无关；
     * 权限已在共现图边裁剪阶段完成，本字段仅影响前端高亮样式。
     */
    private Boolean mine;

    public FarmEchartNode(String id, String name, Integer symbolSize, FarmEchartItemStyle itemStyle) {
        this.id = id;
        this.name = name;
        this.symbolSize = symbolSize;
        this.itemStyle = itemStyle;
    }

    public FarmEchartNode(String id, String name, Integer symbolSize) {
        this.id = id;
        this.name = name;
        this.symbolSize = symbolSize;
    }

    public FarmEchartNode() {
    }
}
