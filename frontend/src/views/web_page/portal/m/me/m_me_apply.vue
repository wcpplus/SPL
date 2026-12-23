<template>
  <div>
    <div class="m-sec">
      <span class="m-sec-ico"><el-icon class="hi"><Document /></el-icon></span>
      <h2>我的申请</h2>
      <span class="m-sec-more" @click="openApply()">全部<el-icon class="hi"><ArrowRight /></el-icon></span>
    </div>
    <div v-loading="loading" class="m-todo-card">
      <template v-if="rows.length">
        <div v-for="r in rows" :key="r.ID" class="m-todo-row" @click="openDetail(r)">
          <div class="m-todo-main">
            <div class="m-todo-title">{{ r.TITLE }}</div>
            <div class="m-todo-sub">发起 {{ dic.formatTime14(r.CTIME) }}</div>
          </div>
          <span class="m-tag-mini" :class="{ 'is-done': r.STATE === '2' }">{{ stateText(r) }}</span>
          <span class="m-chev"><el-icon class="hi"><ArrowRight /></el-icon></span>
        </div>
      </template>
      <div v-else-if="!loading" class="m-todo-empty">暂无进行中的申请</div>
    </div>

    <!--实例详情抽屉（发起人形态，窄屏已 100% 适配）-->
    <Instance_detail_drawer mode="mine" ref="detailDrawerRef" />
  </div>
</template>
<script setup lang="ts">
/**
 * 移动员工视图"我的申请"（前 3 条，直连 api/flowmine/instances/query）。
 * 行点击→instance_detail_drawer mode=mine 查审批进度；"全部"→ me_apply_dialog（三态筛选）。
 * 状态文案与 PC me_apply_dialog 一致：已完成灰化 / 定时等待中优先 / 其余按实例状态。
 */
import { onMounted, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import Instance_detail_drawer from '@/views/flowcenter/components/instance_detail_drawer.vue';
import dic from '@/views/flowcenter/utils/dictinarys';
import { useMeDialogs } from '../../pc/me/useMeDialogs';

defineOptions({ name: 'MMeApply' });
interface MineInstanceRow {
  ID: string;
  TITLE?: string;
  STATE: string;
  CTIME: string;
  WAITTRIGERTIME?: string;
}
const { openApply } = useMeDialogs();
const detailDrawerRef = ref();
const rows = ref<MineInstanceRow[]>([]);
const loading = ref(false);

const stateText = (r: MineInstanceRow): string =>
  r.STATE === '2' ? '已完成' : r.WAITTRIGERTIME ? '定时等待中' : dic.instanceStateName(r.STATE);

const load = async () => {
  loading.value = true;
  try {
    // 前台申请卡只看未完成（STATE=1 进行中）；历史申请由"全部"进弹窗筛选或到后台查看
    const res = await farm2Request.search('api/flowmine/instances/query', {
      page: 1,
      pageSize: 3,
      rules: [{ key: 'STATE', value: '1', compara: '=' }],
    });
    rows.value = (res.data ?? []) as MineInstanceRow[];
  } catch {
    rows.value = [];
  } finally {
    loading.value = false;
  }
};
const openDetail = (r: MineInstanceRow) => detailDrawerRef.value.openWin(true, r.ID);

onMounted(load);

defineExpose({ reload: load });
</script>
