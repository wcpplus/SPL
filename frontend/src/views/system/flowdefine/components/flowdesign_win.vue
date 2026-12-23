<template>
  <el-drawer v-model="isOpen" :with-header="false" size="95%" :before-close="onBeforeClose" :destroy-on-close="true"
    class="flowdesign-drawer" @closed="emit('closed')">
    <!--画布自承载：标题行/节点面板/保存发布均在画布左侧面板内（挂载即自加载草稿）-->
    <Flow_canvas v-if="isOpen && defineid" ref="canvasRef" :defineid="defineid" :flowName="flowName"
      :nodeTypes="enabledTypes" class="canvas-fill" @close="onCanvasClose" />

    <!--未保存修改：选择关闭方式（右上 X=取消，继续编辑）-->
    <el-dialog v-model="confirmVisible" title="有未保存的修改" width="430px" append-to-body
      :close-on-click-modal="false" class="flowdesign-confirm">
      <p class="flowdesign-confirm__text">有未保存的修改，关闭将丢失。请选择关闭方式：</p>
      <template #footer>
        <el-button type="primary" :loading="acting === 'save'" :disabled="acting !== ''"
          @click="saveAndClose">保存后关闭</el-button>
        <el-button type="success" :loading="acting === 'publish'" :disabled="acting !== ''"
          @click="publishAndClose">发布后关闭</el-button>
        <el-button plain :disabled="acting !== ''" @click="closeDirectly">直接关闭</el-button>
      </template>
    </el-dialog>
  </el-drawer>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//流程设计器主窗口（95% 无头抽屉，决策补充#1：左侧竖向工具栏+其余全部画布，不丢列表上下文）
//壳层只负责：节点类型清单加载 + 关闭前脏检查；草稿读写/保存/发布由 Flow_canvas 自承载
import { computed, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import Flow_canvas from './flowcanvas/flow_canvas.vue';
import type { FlowNodeTypeMeta } from './flowcanvas/utils/flowTypes';

/**抽屉关闭后透出（父列表刷新发布状态等列——设计器内可能已保存/发布） */
const emit = defineEmits<{ (e: 'closed'): void }>();

const isOpen = ref(false);
const defineid = ref('');
const flowName = ref('');
const nodeTypes = ref<FlowNodeTypeMeta[]>([]);
const canvasRef = ref<InstanceType<typeof Flow_canvas>>();

/**面板只渲染启用类型（AI_NODE/BIZ_ACTION 已放开；TIMER 后续里程碑放开） */
const enabledTypes = computed(() => nodeTypes.value.filter(t => t.enabled));

const openWin = (isOpenFlag: boolean, row: { ID: string; NAME: string; FLOWKEY: string }) => {
  defineid.value = row.ID;
  flowName.value = row.NAME;
  isOpen.value = isOpenFlag;
  if (isOpenFlag) {
    loadNodeTypes();
    //画布挂载后 onMounted 自加载草稿/发布版本，无需父窗口驱动
  }
};

const loadNodeTypes = () => {
  farm2Request.submit('api/flownode/types', RequestTypeEnum.get, null, undefined)
    .then((response) => { nodeTypes.value = (response.data as FlowNodeTypeMeta[]) || []; })
    .catch((msg: string) => notice.byError(msg));
};

/**未保存修改确认弹窗（抽屉关闭与画布 ✕ 共用） */
const confirmVisible = ref(false);
/**当前执行中的关闭动作（''空闲 / save / publish），用于按钮 loading 与禁用 */
const acting = ref<'' | 'save' | 'publish'>('');
let pendingClose: (() => void) | null = null;

/**关闭确认：干净直接关，脏则弹出选择 */
const confirmClose = (closeFn: () => void) => {
  if (!canvasRef.value?.isGraphDirty()) {
    closeFn();
    return;
  }
  pendingClose = closeFn;
  acting.value = '';
  confirmVisible.value = true;
};

/**执行挂起的关闭动作并收起弹窗 */
const doPendingClose = () => {
  const fn = pendingClose;
  pendingClose = null;
  confirmVisible.value = false;
  acting.value = '';
  if (fn) fn();
};

/**保存/发布成功后关闭；失败报错、保持窗口可重试 */
const runThenClose = (kind: 'save' | 'publish') => {
  if (acting.value !== '' || !canvasRef.value) return;
  acting.value = kind;
  const p = kind === 'save'
    ? canvasRef.value.doSave() : canvasRef.value.doPublish();
  p.then(() => doPendingClose())
    .catch((msg: string) => {
      acting.value = '';
      notice.byError(msg);
    });
};

const saveAndClose = () => runThenClose('save');
const publishAndClose = () => runThenClose('publish');
/**直接关闭：放弃修改 */
const closeDirectly = () => doPendingClose();

const onBeforeClose = (done: () => void) => confirmClose(done);
const onCanvasClose = () => confirmClose(() => { isOpen.value = false; });

defineExpose({ openWin });
</script>
<style scoped>
.canvas-fill {
  height: 100%;
  min-height: 0;
}

:deep(.el-drawer__body) {
  padding: 0;
  overflow: hidden;
}
.flowdesign-confirm__text {
  margin: 0;
  font-size: 14px;
  line-height: 1.6;
  color: var(--el-text-color-regular);
}
</style>
