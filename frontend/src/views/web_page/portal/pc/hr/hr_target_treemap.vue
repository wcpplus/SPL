<template>
  <Portal_card icon="Aim" title="目标分解">
    <!--空态（非加载中且无数据）切白底修饰类：蓝底本是树图缝隙透色用，空态露出纯蓝难看-->
    <div v-loading="loading" class="ttm-wrap"
      :class="{ 'ttm-wrap--empty': !tree.length && !loading }">
      <!--容器常驻（v-show 而非 v-if）：保证 onMounted 能挂上 ResizeObserver，空态切回时尺寸监听不丢-->
      <div v-show="tree.length" ref="chartEl" class="ttm-chart" />
      <div v-if="!tree.length && !loading" class="ttm-empty">暂无组织目标</div>
    </div>
  </Portal_card>
</template>
<script setup lang="ts">
/**
 * HR 门户"目标分解"矩形树图卡（自治卡范式：独立端点、失败静默显空态、expose reload 接座舱刷新）。
 * 样式移植自 skc 看板 treemapOption（知识分类分布）：无面包屑/无下钻纯总览、borderWidth=0 靠 gapWidth
 * 透缝、父级名走白字 upperLabel 标题带、PALETTE 分色相。
 * 适配点：skc 数据仅两级且靠 echarts colorSaturation 自动派生深浅；本卡四级（企业/部门/岗位/个人，
 * 可跳层），叶子 value 恒为 1、单链子树值很小，自动配色会把中间层 upperLabel 洗成近白色带，
 * 故改为前端按分支基色手动混合白色生成各层颜色（mixWhite），逐节点同时给 itemStyle.color 与
 * borderColor（同色）：叶子填充读 fill、父级标题带读 stroke（见 echarts TreemapView 源码），
 * 缺 borderColor 会掉默认浅色形成白带上白字。borderWidth=0 不画真边框，缝隙仍由 gapWidth 撑开。
 * 面积口径=目标数量（后端 value=叶子后代累计）；禁用目标手动灰显。移动端不上（图表卡同尺只服务 PC）。
 */
import { onActivated, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import * as echarts from 'echarts/core';
import { TreemapChart } from 'echarts/charts';
import { TooltipComponent } from 'echarts/components';
import { CanvasRenderer } from 'echarts/renderers';
import Portal_card from '../../components/portal_card.vue';
import portalService from '../../service/portalService';
import type { TargetTreeNode } from '../../types/portal';

echarts.use([TreemapChart, TooltipComponent, CanvasRenderer]);

defineOptions({ name: 'HrTargetTreemap' });

/** 与 skc 看板 PALETTE/门户环图同源的 8 色调色板 */
const PALETTE = ['#4379c6', '#4fbe87', '#e6a23c', '#ef6d59', '#9b59b6', '#36cfc9', '#f1c40f', '#7f8fa6'];
const LEVEL_NAMES: Record<string, string> = {
  '1': '企业目标',
  '2': '部门目标',
  '3': '岗位目标',
  '4': '个人目标',
};
/** 禁用统一灰：数据项手动 itemStyle 优先于 levels 视觉映射，灰显不被分支色相覆盖 */
const DISABLED_COLOR = '#C0C4CC';

interface TreemapDatum {
  name: string;
  value: number;
  tgtlevel: string;
  state: string;
  totalCount: number;
  /**
   * 方块样式（每节点手动给定）。color=叶子块填充；borderColor=父节点标题带底色——
   * echarts treemap 源码 TreemapView.js 中 upperLabel 带读 style.stroke 而非 fill，
   * 不给 borderColor 会掉默认浅色形成白带上白字，故两者必须同色；borderWidth=0 不画真边框。
   */
  itemStyle?: { color: string; borderColor: string };
  children?: TreemapDatum[];
}

const loading = ref(false);
const tree = ref<TargetTreeNode[]>([]);

const load = () => {
  loading.value = true;
  portalService
    .targetTree()
    .then((roots) => { tree.value = roots ?? []; })
    .catch(() => { tree.value = []; })
    .finally(() => { loading.value = false; });
};
onMounted(load);
defineExpose({ reload: load });

/*---------------- echarts 数据装配 ----------------*/

/** #rrggbb 按 ratio（0~1）向白色混合，生成同色相淡彩 */
const mixWhite = (hex: string, ratio: number): string => {
  const r = parseInt(hex.slice(1, 3), 16);
  const g = parseInt(hex.slice(3, 5), 16);
  const b = parseInt(hex.slice(5, 7), 16);
  const toWhite = (c: number) => Math.round(c + (255 - c) * ratio);
  return `#${[toWhite(r), toWhite(g), toWhite(b)]
    .map((c) => c.toString(16).padStart(2, '0')).join('')}`;
};
/** 分支根以下各层的调白比例：最深一层也只混 46% 白，保证标题带仍是可见淡彩 */
const TINT_RATIO = [0, 0.16, 0.32, 0.46];

/**
 * 后端树 → echarts data（每个节点手动着色，不依赖 echarts 自动视觉映射）。
 * 分色层 branchDepth：单根森林时给根的直接子节点（各部门目标线）分色相，
 * 多根森林时给各根本身分色——保证彩色大块出现在视图第一层；
 * 子孙继承分支基色、按相对深度调白派生深浅。禁用节点手动给灰，优先级最高。
 */
const buildChartData = (): TreemapDatum[] => {
  const branchDepth = tree.value.length === 1 ? 1 : 0;
  let hueCursor = 0;
  const walk = (nodes: TargetTreeNode[], depth: number, inheritedHue: string | null): TreemapDatum[] =>
    nodes.map((n) => {
      let hue = inheritedHue;
      let color: string;
      if (n.state === '0') {
        color = DISABLED_COLOR;
      } else if (depth === branchDepth) {
        hue = PALETTE[hueCursor++ % PALETTE.length];
        color = hue;
      } else if (hue) {
        const rel = Math.max(0, Math.min(depth - branchDepth, TINT_RATIO.length - 1));
        color = mixWhite(hue, TINT_RATIO[rel]);
      } else {
        //分色层之上的唯一企业根（单根森林 depth0）：主蓝兜底
        hue = PALETTE[0];
        color = hue;
      }
      const datum: TreemapDatum = {
        name: n.name,
        value: n.value,
        tgtlevel: n.tgtlevel,
        state: n.state,
        totalCount: n.totalCount,
        //color 喂叶子填充、borderColor 喂父级标题带，同色保证带与块一致
        itemStyle: { color, borderColor: color },
      };
      if (n.children?.length) datum.children = walk(n.children, depth + 1, hue);
      return datum;
    });
  return walk(tree.value, 0, null);
};

const buildOption = (): echarts.EChartsCoreOption => ({
  color: PALETTE,
  tooltip: {
    trigger: 'item',
    //限制在图表容器内定位，避免长路径提示框飘出卡片
    confine: true,
    backgroundColor: 'rgba(255,255,255,0.98)',
    borderColor: 'rgba(0,0,0,0.06)',
    borderWidth: 1,
    padding: [8, 12],
    textStyle: { color: '#25396f', fontSize: 12 },
    //echarts 提示框默认 white-space:nowrap，必须显式改 normal 长路径才会按 max-width 换行
    extraCssText: 'box-shadow:0 4px 16px rgba(0,0,0,0.10);border-radius:8px;max-width:300px;'
      + 'white-space:normal;word-break:break-word;',
    //用 treePathInfo 给完整层级路径（{b} 只有单级名），再补层级/状态/下属数
    formatter: (info: { treePathInfo?: Array<{ name: string }>; data: TreemapDatum; name: string }) => {
      const path = (info.treePathInfo ?? [])
        .slice(1)
        .map((n) => n.name)
        .filter(Boolean)
        .join(' / ');
      const d = info.data;
      const level = LEVEL_NAMES[d.tgtlevel] ?? '目标';
      const stateText = d.state === '0' ? ' · <span style="color:#909399">禁用</span>' : '';
      const sub = d.totalCount - 1;
      const subLine = sub > 0 ? `<br/>下属目标：<b>${sub}</b> 个` : '<br/>末端目标';
      return `<b>${path || info.name}</b><br/>${level}${stateText}${subLine}`;
    },
  },
  series: [
    {
      type: 'treemap',
      //同 skc：纯总览图，关掉下钻与面包屑，避免点进去丢失整体感
      roam: false,
      nodeClick: false,
      breadcrumb: { show: false },
      top: 4,
      left: 4,
      right: 4,
      bottom: 4,
      /*
       * levels 按视觉 depth 索引（depth0=不可见虚拟根）。颜色已在 buildChartData 逐节点手动给定，
       * 这里只管缝隙尺规（同 skc：borderWidth 全 0，缝隙靠 gapWidth 透卡片白底）。
       */
      levels: [
        //虚拟根：关 upperLabel 防空名白带；gapWidth=3 撑出一级大块之间的主缝隙
        { upperLabel: { show: false }, itemStyle: { gapWidth: 3, borderWidth: 0 } },
        { itemStyle: { gapWidth: 2, borderWidth: 0 } },
        { itemStyle: { gapWidth: 1, borderWidth: 0 } },
        { itemStyle: { gapWidth: 1, borderWidth: 0 } },
        { itemStyle: { gapWidth: 1, borderWidth: 0 } },
      ],
      //叶子块标签：白字内嵌、超长省略（叶子 value 恒为 1，不显数字）；淡阴影保证浅彩块上可读
      label: {
        show: true,
        fontSize: 11,
        color: '#fff',
        overflow: 'truncate',
        ellipsis: '…',
        textShadowColor: 'rgba(15,35,80,0.35)',
        textShadowBlur: 4,
      },
      //父级名唯一显示位置：父块被子块铺满，普通 label 无处安放，走顶部白字标题带
      upperLabel: {
        show: true,
        height: 18,
        fontSize: 11,
        color: '#fff',
        overflow: 'truncate',
        ellipsis: '…',
        textShadowColor: 'rgba(15,35,80,0.35)',
        textShadowBlur: 4,
      },
      //borderWidth 两级都为 0，缝隙由 gapWidth 撑开透卡片白底；borderColor 仅兜底
      itemStyle: { borderColor: '#fff' },
      emphasis: { itemStyle: { shadowBlur: 10, shadowColor: 'rgba(0,0,0,0.2)' } },
      data: buildChartData(),
    },
  ],
});

const chartEl = ref<HTMLDivElement | null>(null);
let chart: echarts.ECharts | null = null;
let resizeObserver: ResizeObserver | null = null;
let resizeRaf = 0;

const renderChart = () => {
  if (!chartEl.value || !tree.value.length) return;
  if (!chart) chart = echarts.init(chartEl.value);
  chart.setOption(buildOption(), true);
};
const scheduleResize = () => {
  cancelAnimationFrame(resizeRaf);
  resizeRaf = requestAnimationFrame(() => chart?.resize());
};

onMounted(() => {
  if (chartEl.value) {
    resizeObserver = new ResizeObserver(scheduleResize);
    resizeObserver.observe(chartEl.value);
  }
  window.addEventListener('resize', scheduleResize);
});
//数据到达（含空→非空）：post flush 等 v-show 容器完成显示再 init，避免零尺寸；空数据销毁实例
watch(tree, () => {
  if (tree.value.length) renderChart();
  else {
    chart?.dispose();
    chart = null;
  }
}, { flush: 'post' });
//keep-alive 切回时 canvas 重新适配容器
onActivated(() => chart?.resize());
onBeforeUnmount(() => {
  cancelAnimationFrame(resizeRaf);
  resizeObserver?.disconnect();
  window.removeEventListener('resize', scheduleResize);
  chart?.dispose();
  chart = null;
});
</script>
<style scoped>
.ttm-wrap { min-height: 380px; display: flex;border-radius: 8px;
  background-color: #4D70CE; }
/*空态白底：与其他卡片空态风格一致，灰字虚线框在白底上才看得清；有数据时此类不挂、蓝底不变*/
.ttm-wrap--empty { background-color: #fff; }
/*空态与左侧知识卡 .know-list（min-height:290px）同高、顶部对齐：两卡空提示落在同一水平线；
  外层仍保持 380 高，虚线框以下为留白，卡片总高不变*/
.ttm-wrap--empty .ttm-empty { flex: none; width: 100%; height: 290px; }
.ttm-chart { flex: 1; min-width: 0; height: 380px; }
/* 无卡片壳兜底：空态给虚线框，避免一片看不出边界的空隙（尺规同 skc treemap-empty） */
.ttm-empty {
  flex: 1;
  height: 380px;
  display: flex;
  align-items: center;
  justify-content: center;
  border: 1px dashed var(--el-border-color-lighter, #e4e7ed);
  border-radius: 8px;
  font-size: 12px;
  color: var(--el-text-color-secondary, #999);
}
</style>
