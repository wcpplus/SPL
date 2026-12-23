<template>
  <Portal_card icon="Promotion" title="快捷发起" more-text="发起中心" @more-click="goStartCenter">
    <div v-loading="loading">
      <div class="qs-scroll">
        <template v-if="flows.length">
          <!--v0.1.5 起取消业务分组，全部平铺；无权流程后端已过滤，清单即"我能发起的全部流程"-->
          <div class="quick-grid">
            <div v-for="f in flows" :key="f.flowkey" class="qtile" @click="openStart(f)">
              <span class="sq t-brand"><el-icon class="hi" style="width:20px;height:20px"><component :is="iconOf(f)" /></el-icon></span>
              <div class="qn">{{ f.name }}</div>
            </div>
          </div>
        </template>
        <el-empty v-else-if="!loading" description="暂无可发起流程" :image-size="64" />
      </div>
    </div>
    <Flow_start_dialog ref="startDialogRef" @started="onStarted" />
  </Portal_card>
</template>
<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { isEpIcon } from '@/hook/epIcons';
import { usePortalStore } from '@/store/usePortalStore';
import { notifyMsgRefresh } from '@/hook/useMsgRefresh';
import Portal_card from '../../components/portal_card.vue';
import Flow_start_dialog from '@/views/flowcenter/flowstart/components/flow_start_dialog.vue';
import type { StartableFlow } from '@/views/flowcenter/types';

defineOptions({ name: 'MeQuickStart' });
const router = useRouter();
const portalStore = usePortalStore();
const flows = ref<StartableFlow[]>([]);
const loading = ref(false);
const startDialogRef = ref();

/** 发起成功：强刷汇总（hero"我的申请·进行中"即时 +1），并同步最新消息卡/顶栏铃铛未读 */
const onStarted = () => {
  portalStore.loadMe(true);
  notifyMsgRefresh();
};

/** 标题右侧"发起中心"入口：门户轻量平铺 → 带分类树/搜索的完整清单 */
const goStartCenter = () => router.push('/system/flowcenter/flowstart');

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
<style scoped>
/* 卡片区限高，超出内部滚动；卡片标题与底部说明固定可见 */
.qs-scroll { max-height: 360px; overflow-y: auto; padding-right: 4px;padding-top: 6px; }
</style>
