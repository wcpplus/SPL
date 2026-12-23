<template>
  <div>
    <div class="m-sec">
      <span class="m-sec-ico"><el-icon class="hi"><Promotion /></el-icon></span>
      <h2>快捷发起</h2>
    </div>
    <div v-loading="loading" class="m-qs-card">
      <template v-if="flows.length">
        <!--v0.1.5 起取消业务分组，全部平铺；无权流程后端已过滤，清单即"我能发起的全部流程"-->
        <div class="m-qs-grid">
          <div v-for="f in flows" :key="f.flowkey" class="m-qtile" @click="openStart(f)">
            <span class="m-qt-ico"><el-icon class="hi"><component :is="iconOf(f)" /></el-icon></span>
            <span class="m-qt-name">{{ f.name }}</span>
          </div>
        </div>
      </template>
      <div v-else-if="!loading" class="m-qs-empty">暂无可发起流程</div>
    </div>

    <Flow_start_dialog ref="startDialogRef" @started="onStarted" />
  </div>
</template>
<script setup lang="ts">
/**
 * 移动员工视图"快捷发起"：平铺磁贴（v0.1.5 起取消按流程一级分类分组）。
 * 清单由后端按发起范围+任职状态过滤，点击→flow_start_dialog.openWin。
 */
import { onMounted, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { isEpIcon } from '@/hook/epIcons';
import { usePortalStore } from '@/store/usePortalStore';
import { notifyMsgRefresh } from '@/hook/useMsgRefresh';
import Flow_start_dialog from '@/views/flowcenter/flowstart/components/flow_start_dialog.vue';
import type { StartableFlow } from '@/views/flowcenter/types';

defineOptions({ name: 'MMeQuickStart' });
const emit = defineEmits<{
  /** 转发发起弹窗的 started：父工作台据此重刷"我的申请"常驻列表卡 */
  (e: 'started'): void;
}>();
const portalStore = usePortalStore();
const flows = ref<StartableFlow[]>([]);
const loading = ref(false);
const startDialogRef = ref();

/** 发起成功：强刷汇总（hero"我的申请·进行中"即时 +1）、同步头栏铃铛未读，并冒泡给父组件刷申请列表卡 */
const onStarted = () => {
  portalStore.loadMe(true);
  notifyMsgRefresh();
  emit('started');
};

const iconOf = (f: StartableFlow): string =>
  f.icon && isEpIcon(f.icon) ? f.icon : 'Promotion';
const openStart = (flow: StartableFlow) => startDialogRef.value?.openWin(flow);

onMounted(async () => {
  loading.value = true;
  try {
    //平铺后不再需要分类树数据，只拉流程清单
    const resp = await farm2Request.submit('api/flowstart/myflows', RequestTypeEnum.get, null);
    flows.value = (resp.data ?? []) as StartableFlow[];
  } catch {
    flows.value = [];
  } finally {
    loading.value = false;
  }
});
</script>
