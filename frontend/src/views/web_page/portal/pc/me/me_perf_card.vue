<template>
  <Portal_card icon="Trophy" more-text="查看全部" @more-click="goAll">
    <template #head>我的绩效</template>
    <div v-loading="loading">
      <template v-if="cycles.length">
        <div v-for="c in visibleCycles" :key="c.sheetId" class="mpc-row">
          <div class="mpc-main">
            <!--方案名为主标题（周期名跨方案易重名）；方案被删回退周期名，副行不再重复-->
            <div class="mpc-title">{{ c.projectName || c.cycleName }}</div>
            <div class="mpc-side">
              <span v-if="c.projectName" class="mpc-person mpc-cycle">{{ c.cycleName }}</span>
              <!--被评人在前、阶段标签在后（2026-11-30 走查换位）-->
              <span class="mpc-person">{{ c.objName || c.objKey }}</span>
              <el-tag size="small" effect="plain" :type="cstateType(c.cstate)">
                {{ cstateLabel(c.cstate) }}
              </el-tag>
            </div>
          </div>
          <div class="mpc-entries">
            <a v-if="c.schemeEntry" class="mpc-link" @click="perfDialogs.openScheme(c)">
              {{ schemeText(c) }}
            </a>
            <a v-if="c.appealEntry" class="mpc-link" @click="perfDialogs.openAppeal(c)">
              申诉<template v-if="c.openAppealCount > 0">（{{ c.openAppealCount }}）</template>
            </a>
            <!--公示按钮：仅公示中(6)周期显，N=该周期公示名单人数；门户无自包含公示窗，深链后台菜单-->
            <a v-if="c.publicityVisible" class="mpc-link" @click="goPublic">
              公示（{{ c.publicityCount }}）
            </a>
            <a v-if="c.checkinEntry" class="mpc-link" @click="perfDialogs.openCheckin(c)">过程</a>
            <!--P6-8 收口：仅点评人出办理入口；被点评人查看改走考核结果窗口的点评卡片-->
            <a v-if="c.interviewEntry && c.interviewId" class="mpc-link"
              @click="perfDialogs.openInterview(c.interviewId!)">点评面谈办理</a>
            <!--考核结果：置于入口组末尾并靠右独立展示（margin-left:auto 吃掉左侧空余空间），
                保证无论其他入口如何显隐，始终只有它一个贴行尾；点击行为与显隐条件不变-->
            <a
              v-if="c.resultEntry"
              class="mpc-link mpc-link-right"
              @click="perfDialogs.openResult(c)"
            >考核结果</a>
          </div>
        </div>
        <div v-if="cycles.length > MAX" class="mpc-more-tip">仅显示最近 {{ MAX }} 条，更多请进「我的绩效」</div>
      </template>
      <div v-else-if="!loading" class="empty-mini">暂无绩效周期</div>
    </div>
  </Portal_card>
</template>
<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import Portal_card from '../../components/portal_card.vue';
import portalPerfService from '../../service/portalPerfService';
import { usePerfDialogs } from '../perf/usePerfDialogs';
import { CSTATE_DICT } from
  '@/views/back_console/perf/perfconfirm/utils/perfconfirm';
import type { MyPerfCycle } from '../../types/portal';

defineOptions({ name: 'MePerfCard' });
/** 卡内限显条数（详设 §4.2 建议 5 条） */
const MAX = 5;
const router = useRouter();
const perfDialogs = usePerfDialogs();
const cycles = ref<MyPerfCycle[]>([]);
const loading = ref(false);

const visibleCycles = computed(() => cycles.value.slice(0, MAX));

const cstateLabel = (cstate: string) => CSTATE_DICT[cstate]?.label ?? '—';
const cstateType = (cstate: string) => CSTATE_DICT[cstate]?.type ?? 'info';

/** 方案入口文案与 095 页本人分支同尺：待确认态且本人未签显"确认"（E2 已收口为仅本人考核表） */
const schemeText = (c: MyPerfCycle): string =>
  c.sstate === '1' && c.selfConfirm === '0' ? '确认' : '方案';

const load = () => {
  loading.value = true;
  portalPerfService
    .myPerfCycles()
    .then((list) => {
      cycles.value = list;
    })
    .catch(() => {
      //故障隔离：绩效卡失败静默显空态，不拖垮门户主 summary
      cycles.value = [];
    })
    .finally(() => {
      loading.value = false;
    });
};

const goAll = () => router.push('/system/perfconfirm');
const goPublic = () => router.push('/system/perfpublic');

onMounted(load);
//弹窗办结后重查（入口显隐/申诉角标/状态标签即时收敛）
watch(() => perfDialogs.state.changedTick, (n, old) => {
  if (n !== old) load();
});

defineExpose({ reload: load });
</script>
<style scoped>
.mpc-row {
  padding: 8px 0;
  border-bottom: 1px solid #f0f2f5;
}
.mpc-row:last-of-type {
  border-bottom: none;
}
.mpc-main {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.mpc-title {
  font-size: 13px;
  color: var(--el-text-color-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.mpc-side {
  display: flex;
  align-items: center;
  gap: 8px;
  flex: none;
}
/*被评人姓名：次要灰色小字，不换行不被压缩*/
.mpc-person {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  white-space: nowrap;
  max-width: 96px;
  overflow: hidden;
  text-overflow: ellipsis;
}
.mpc-entries {
  margin-top: 6px;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 12px;
}
.mpc-link {
  font-size: 12px;
  color: var(--el-color-primary);
  cursor: pointer;
  white-space: nowrap;
}
.mpc-link:hover {
  text-decoration: underline;
}
/*考核结果入口：自动吃掉左侧空余空间贴到行尾，与其他入口分区、靠右独立展示*/
.mpc-link-right {
  margin-left: auto;
}
.mpc-more-tip {
  padding-top: 8px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
</style>
