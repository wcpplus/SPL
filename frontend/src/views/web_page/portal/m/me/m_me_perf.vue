<template>
  <div>
    <div class="m-sec">
      <span class="m-sec-ico m-sec-ico-perf"><el-icon class="hi"><Trophy /></el-icon></span>
      <h2>我的绩效</h2>
    </div>
    <div v-loading="loading" class="m-todo-card">
      <template v-if="visibleCycles.length">
        <div v-for="c in visibleCycles" :key="c.sheetId" class="m-perf-row"
          :class="{ 'is-clickable': c.resultEntry }"
          @click="openResult(c)">
          <div class="m-todo-main">
            <!--方案名为主标题（周期名跨方案易重名）；方案被删回退周期名，副行不再重复-->
            <div class="m-todo-title">{{ c.projectName || c.cycleName }}</div>
            <!--本人视角不显示被评人姓名，只保留周期名（有方案名时）与周期状态标签-->
            <div class="m-todo-sub">
              <span v-if="c.projectName" class="m-perf-cycle">{{ c.cycleName }}</span>
              <el-tag size="small" effect="plain" :type="cstateType(c.cstate)" class="m-perf-state">
                {{ cstateLabel(c.cstate) }}
              </el-tag>
            </div>
          </div>
          <!--考核结果只读入口（无结果周期只显状态，不出按钮/箭头，防死链）；
              P6-9 起点评面谈办理同步上移动，有点评任务的周期加描边钮，stop 冒泡不触发行点击-->
          <span v-if="c.interviewEntry && c.interviewId" class="m-perf-btn m-perf-btn-ghost"
            @click.stop="openInterview(c)">点评面谈</span>
          <template v-if="c.resultEntry">
            <span class="m-perf-btn">考核结果</span>
            <span class="m-chev"><el-icon class="hi"><ArrowRight /></el-icon></span>
          </template>
        </div>
        <div v-if="cycles.length > MAX" class="m-perf-more-tip">
          仅显示最近 {{ MAX }} 条，更多请在电脑端「我的绩效」查看
        </div>
      </template>
      <div v-else-if="!loading" class="m-todo-empty">暂无绩效周期</div>
    </div>
  </div>
</template>
<script setup lang="ts">
/**
 * 移动员工视图“我的绩效”（E2 同接口同口径，与 PC me_perf_card 同范围：全部非归档周期、限 5 条）。
 * 每行保留“考核结果”只读入口（resultEntry 由后端按 CSTATE=6/7+本人双闸下发）；
 * P6-9 起点评面谈办理同步上移动（interviewEntry 周期出描边钮，办结窗在工作台根统一挂载），
 * 其余方案确认/申诉/公示/过程入口仍不上移动。点击复用 usePerfDialogs 结果窗。
 */
import { computed, onMounted, ref, watch } from 'vue';
import { Trophy, ArrowRight } from '@element-plus/icons-vue';
import portalPerfService from '../../service/portalPerfService';
import { usePerfDialogs } from '../../pc/perf/usePerfDialogs';
import { CSTATE_DICT } from
  '@/views/back_console/perf/perfconfirm/utils/perfconfirm';
import type { MyPerfCycle } from '../../types/portal';

defineOptions({ name: 'MMePerf' });
/** 卡内限显条数（与 PC 卡同尺） */
const MAX = 5;
const perfDialogs = usePerfDialogs();
const cycles = ref<MyPerfCycle[]>([]);
const loading = ref(false);

const visibleCycles = computed(() => cycles.value.slice(0, MAX));

const cstateLabel = (cstate: string) => CSTATE_DICT[cstate]?.label ?? '—';
const cstateType = (cstate: string) => CSTATE_DICT[cstate]?.type ?? 'info';

/**仅出结果的周期可点（无入口行点击无动作，与按钮显隐同闸）*/
const openResult = (c: MyPerfCycle) => {
  if (c.resultEntry) perfDialogs.openResult(c);
};
/**P6-9 点评面谈办理：后端已保证 interviewId 随 interviewEntry 一起下发*/
const openInterview = (c: MyPerfCycle) => {
  if (c.interviewId) perfDialogs.openInterview(c.interviewId);
};

const load = () => {
  loading.value = true;
  portalPerfService
    .myPerfCycles()
    .then((list) => {
      cycles.value = list;
    })
    .catch(() => {
      //故障隔离：绩效卡失败静默显空态，不拖垮门户其它卡片
      cycles.value = [];
    })
    .finally(() => {
      loading.value = false;
    });
};

onMounted(load);
//弹窗办结后重查（状态标签/结果入口显隐即时收敛）
watch(() => perfDialogs.state.changedTick, (n, old) => {
  if (n !== old) load();
});

defineExpose({ reload: load });
</script>
<style scoped>
/* 周期名副行片段：灰色随全局 m-todo-sub，仅与右侧状态标签留间隔 */
.m-perf-cycle { margin-right: 8px; }
</style>
