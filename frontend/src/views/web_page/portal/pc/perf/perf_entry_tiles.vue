<template>
  <Portal_card icon="Menu" title="绩效专业入口">
    <div class="quick-grid perf-tile-grid">
      <div v-for="t in visibleTiles" :key="t.path" class="qtile" @click="router.push(t.path)">
        <span class="sq t-brand"><el-icon class="hi"><component :is="t.icon" /></el-icon></span>
        <div class="qn">{{ t.label }}</div>
      </div>
    </div>
    <div v-if="!visibleTiles.length" class="empty-mini">暂无可进入的绩效模块</div>
  </Portal_card>
</template>
<script setup lang="ts">
import { computed } from 'vue';
import { useRouter } from 'vue-router';
import Portal_card from '../../components/portal_card.vue';
import { usePermission } from '@/hook/usePermission';

defineOptions({ name: 'PerfEntryTiles' });

interface TileConf {
  label: string;
  icon: string;
  /** ACTIONS 授权 key（与后端 @farmAction.has 同源） */
  perm: string;
  /** 后台路由（MENUKEY 同构路径） */
  path: string;
}

const router = useRouter();
const { hasPerm } = usePermission();

/**
 * 六磁贴（点码口径）：
 * 026 考核项目 perfProject.query／027 数据注册 perfDataRegister.query／
 * 028 考核周期 perfCycle.query／140 人才盘点 perftreview.query／
 * 147 查看报表 perfAnalysis.view（挂 028 下的独立点码，深链回周期页进入）／
 * 129 申诉受理 perfAppeal.receive（申诉受理总台）。
 * 纯深链不重做功能；无点码磁贴不渲染（sysadmin 直通）。
 */
const TILES: TileConf[] = [
  { label: '考核项目', icon: 'Files', perm: 'perfProject.query', path: '/system/perfproject' },
  { label: '数据注册', icon: 'DataBoard', perm: 'perfDataRegister.query', path: '/system/perfdataregister' },
  { label: '考核周期', icon: 'Calendar', perm: 'perfCycle.query', path: '/system/perfcycle' },
  { label: '人才盘点', icon: 'Histogram', perm: 'perftreview.query', path: '/system/perftreview' },
  { label: '查看报表', icon: 'TrendCharts', perm: 'perfAnalysis.view', path: '/system/perfcycle' },
  { label: '申诉受理', icon: 'Service', perm: 'perfAppeal.receive', path: '/system/perfappealreceipt' },
];
const visibleTiles = computed(() => TILES.filter((t) => hasPerm(t.perm)));
</script>
<style scoped>
/* 六磁贴三列两行，避免一行六个过挤（默认 quick-grid 即三列，这里显式声明保持稳定） */
.perf-tile-grid {
  grid-template-columns: repeat(3, 1fr);
}
</style>
