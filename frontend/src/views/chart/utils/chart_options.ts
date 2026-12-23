/**
 * 通用 echarts option 构造（原 dashboard/utils/chart_options.ts，数据看板删除后
 * 仅保留 lucene 页等在用的环形分布图）。
 */

/** 分布项：名称 + 值（key 为业务主键，可选透传） */
export interface DistItemDto {
  name: string;
  key: string;
  value: number;
}

/**
 * 统一调色板。
 *
 * PALETTE[0] 是项目主蓝（= base.css 的 --el-color-primary），**单色图表一律用它**：
 * 趋势线、比率环、条形图这类只表达一个量的图，换色不携带任何信息，只会让页面
 * 看起来像五个不同的系统。其余颜色只用于需要区分维度的多色图（饼图/树图）。
 */
const PALETTE = [
  '#4379c6', // 主蓝
  '#4fbe87', // 绿
  '#e6a23c', // 橙
  '#ef6d59', // 红
  '#9b59b6', // 紫
  '#36cfc9', // 青
  '#f1c40f', // 金
  '#7f8fa6', // 灰蓝
];

const tooltip = {
  backgroundColor: 'rgba(255,255,255,0.98)',
  borderColor: 'rgba(0,0,0,0.06)',
  borderWidth: 1,
  padding: [8, 12],
  textStyle: { color: '#25396f', fontSize: 12 },
  extraCssText: 'box-shadow:0 4px 16px rgba(0,0,0,0.10);border-radius:8px;',
};

/** 环形分布图：竖排图例在右，圆角扇形 */
export function donutOption(data: DistItemDto[]) {
  return {
    tooltip: { trigger: 'item', formatter: '{b}<br/>{c} ({d}%)', ...tooltip },
    legend: {
      type: 'scroll',
      orient: 'vertical',
      right: 4,
      top: 'middle',
      itemWidth: 8,
      itemHeight: 8,
      icon: 'circle',
      textStyle: { fontSize: 11, color: '#7a869a' },
    },
    color: PALETTE,
    series: [
      {
        type: 'pie',
        radius: ['52%', '76%'],
        center: ['34%', '50%'],
        avoidLabelOverlap: true,
        itemStyle: { borderRadius: 4, borderColor: '#fff', borderWidth: 2 },
        label: { show: false },
        labelLine: { show: false },
        emphasis: {
          scaleSize: 6,
          itemStyle: { shadowBlur: 12, shadowColor: 'rgba(0,0,0,0.15)' },
        },
        data: data.map((d) => ({ name: d.name, value: d.value })),
      },
    ],
  };
}
