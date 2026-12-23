<template>
  <el-dialog v-model="visible" :title="dialogTitle" width="min(600px, calc(100vw - 16px))"
    top="6vh" :close-on-click-modal="false" append-to-body class="fc-start-dialog"
    @close="onClose">
    <!--第一步·流程介绍页（定义级 STARTINTRO 开关开启时才出现；试运行不展示）-->
    <div v-if="step === 'intro'" class="fc-intro" v-loading="introLoading">
      <template v-if="introData">
        <!--名称不重复展示：弹窗标题栏已有流程名-->
        <div class="fc-intro__tags">
          <span v-if="introData.categoryName" class="fc-intro__tag">{{ introData.categoryName }}</span>
          <span class="fc-intro__tag fc-intro__tag--key">{{ introData.flowkey }}</span>
          <span v-if="introData.publishTime" class="fc-intro__pub">发布于 {{ fmtDay(introData.publishTime) }}</span>
        </div>
        <div class="fc-intro__note" :class="{ 'fc-intro__note--empty': !introData.note }">
          {{ introData.note || '暂无流程描述' }}
        </div>
        <div class="fc-intro__canvas">
          <!--卡片空间有限关缩略图；预览模式按节点设计色渲染（无执行态，全灰 pending 太素）-->
          <Flow_progress_canvas :flowjson="introData.flowjson || null" :nodes="[]" :path-edges="[]"
            :mini-map="false" preview />
        </div>
      </template>
    </div>
    <!--第二步·启动表单（介绍页阶段并行加载，切步即填）-->
    <div v-show="step === 'form'" class="fc-dialog-body" v-loading="loadingFlag">
      <Profile_fields_render ref="renderRef" :groups="formTree?.groups || []"
        :model-value="model"></Profile_fields_render>
    </div>
    <template #footer>
      <template v-if="step === 'intro'">
        <el-button @click="visible = false">取消</el-button>
        <el-button type="primary" :disabled="!introData" @click="step = 'form'">开始</el-button>
      </template>
      <template v-else>
        <el-button v-if="introEnabled" @click="step = 'intro'">上一步</el-button>
        <el-button @click="visible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitForm">提交</el-button>
      </template>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import Profile_fields_render from '@/views/system/empprofile/components/profile_fields_render.vue';
import Flow_progress_canvas from '@/views/flowcenter/components/flow_progress_canvas.vue';
import { computed, reactive, ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { FlowFormTree } from '@/views/flowcenter/types';

interface StartableFlow {
  flowkey: string;
  name: string;
}

/**发起前介绍数据（api/flowstart/intro 响应） */
interface StartIntro {
  intro: string;
  name: string;
  note?: string;
  flowkey: string;
  categoryName?: string;
  publishTime?: string;
  flowjson?: string | null;
}

const emit = defineEmits<{
  (e: 'test-cancel'): void;
  /** 正式发起成功广播（试运行不产生真实例，不发）：门户等宿主据此即时重拉汇总/消息 */
  (e: 'started'): void;
}>();

const visible = ref(false);
const loadingFlag = ref(false);
const submitting = ref(false);
const state = reactive<{ flow: StartableFlow | null }>({ flow: null });
const formTree = ref<FlowFormTree | null>(null);
/**表单值：渲染组件原地读写 */
const model = reactive<Record<string, unknown>>({});
const renderRef = ref();

//---------------- 发起前介绍页（定义级 STARTINTRO 开关；两步切换） ----------------
const step = ref<'intro' | 'form'>('form');
const introEnabled = ref(false);//开关命中：控制「上一步」按钮
const introLoading = ref(false);
const introData = ref<StartIntro | null>(null);
/**yyyyMMddHHmmss → yyyy-MM-dd */
const fmtDay = (s?: string) => (s && s.length >= 8 ? `${s.slice(0, 4)}-${s.slice(4, 6)}-${s.slice(6, 8)}` : '');

/* 试运行模式：由外部 prepare 阶段直接提供表单树与提交回调（不走正式 startform/start 接口） */
const testMode = ref(false);
let testSubmit: ((formData: Record<string, unknown>) => Promise<void> | void) | null = null;

const dialogTitle = computed(() => {
  const name = state.flow?.name || '发起流程';
  return testMode.value ? name + ' · 试运行' : name;
});

/**重置 model（新打开时清空上次填写） */
const resetModel = () => {
  Object.keys(model).forEach(k => delete model[k]);
};

/**正式发起：传入流程卡片；启动表单与介绍数据并行拉取（开关命中先出介绍页） */
const openWin = (flow: StartableFlow) => {
  testMode.value = false;
  testSubmit = null;
  state.flow = flow;
  visible.value = true;
  formTree.value = null;
  resetModel();
  step.value = 'form';
  introEnabled.value = false;
  introData.value = null;
  farm2Request.submit(
    'api/flowstart/startform?flowkey=' + encodeURIComponent(flow.flowkey),
    RequestTypeEnum.get, loadingFlag)
      .then(response => {
        formTree.value = response.data as FlowFormTree;
      })
      .catch((msg: string) => {
        notice.byError(msg);
        visible.value = false;
      });
  loadIntro(flow.flowkey);
};

/**介绍数据：开关命中切到介绍页；加载失败静默直进表单（不阻断发起主流程） */
const loadIntro = (flowkey: string) => {
  introLoading.value = true;
  farm2Request.submit('api/flowstart/intro?flowkey=' + encodeURIComponent(flowkey),
    RequestTypeEnum.get, null)
    .then(response => {
      const data = response.data as StartIntro;
      if (data.intro === '1') {
        introEnabled.value = true;
        introData.value = data;
        step.value = 'intro';
      }
    })
    .catch(() => { /* 介绍页是增强体验，失败降级为原发起流程 */ })
    .finally(() => { introLoading.value = false; });
};

/**试运行：外部已通过 prepare 拿到启动表单树，直接渲染；提交交外部处理 */
const openTestWin = (flow: StartableFlow, form: FlowFormTree,
                      onSubmit: (formData: Record<string, unknown>) => Promise<void> | void) => {
  testMode.value = true;
  testSubmit = onSubmit;
  state.flow = flow;
  visible.value = true;
  formTree.value = form;
  loadingFlag.value = false;
  resetModel();
  //试运行不展示介绍页（设计人员自测无需被介绍）
  step.value = 'form';
  introEnabled.value = false;
  introData.value = null;
};

const submitForm = async () => {
  const result = await renderRef.value?.validate();
  if (!result?.valid) {
    //普通字段下方有内联错误；明细组错误挂分组卡片头，这里 toast 保证必有反馈
    if (result.message) notice.byError(result.message);
    return;
  }
  //防误触：发起提交统一确认（与办理弹窗同口径，先校验后确认；2026-10-16 拍板）
  const flowName = state.flow?.name || '流程';
  try {
    await ElMessageBox.confirm(
      testMode.value
        ? `确认提交【${flowName}】？提交后试运行快照流程将继续流转。`
        : `确认提交【${flowName}】？提交后流程将正式发起，不可撤回。`,
      '提交确认',
      { type: 'warning', confirmButtonText: '确认提交', cancelButtonText: '再想想' });
  } catch {
    return;//用户取消
  }
  submitting.value = true;
  try {
    if (testMode.value && testSubmit) {
      await testSubmit({ ...model });
    } else {
      await farm2Request.submit('api/flowstart/start', RequestTypeEnum.post, null, {
        flowkey: state.flow?.flowkey,
        formData: model,
      });
      notice.bySuccess('提交成功，后台处理中');
      //正式发起成功才广播：宿主（门户快捷发起等）即时重拉"我的申请"计数与消息；试运行分支不走这里
      emit('started');
    }
    visible.value = false;
  } catch (msg) {
    //submit reject 的是 Error 对象：取 message；服务端校验失败（如登录名验重）
    //能匹配字段的在控件下方显红字，其余仍 toast
    const text = msg instanceof Error ? msg.message : String(msg ?? '');
    if (!text || !renderRef.value?.applyServerErrors(text)) notice.byError(text || (msg as string));
  } finally {
    submitting.value = false;
  }
};

/**关闭时：试运行未提交则通知外部丢弃快照 */
const onClose = () => {
  if (testMode.value) {
    emit('test-cancel');
  }
};

defineExpose({ openWin, openTestWin });
</script>

<style scoped>
.fc-dialog-body {
  max-height: 68vh;
  overflow-y: auto;
  padding-right: 6px;
}

/*窄屏适配（移动专项 D2：宽度已由 min() 原生自适应）：body 不限高不内滚，随页面整条滚动 */
@media (max-width: 640px) {
  .fc-dialog-body {
    max-height: none;
    overflow-y: visible;
    padding-right: 0;
  }
}

/*---------------- 发起前介绍页 ----------------*/
.fc-intro {
  max-height: 68vh;
  overflow-y: auto;
  padding-right: 6px;
}

.fc-intro__tags {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.fc-intro__tag {
  font-size: 12px;
  padding: 2px 10px;
  border-radius: 999px;
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
}

.fc-intro__tag--key {
  background: var(--el-fill-color-light);
  color: var(--el-text-color-secondary);
  font-family: 'Courier New', Courier, monospace;
}

.fc-intro__pub {
  margin-left: auto;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.fc-intro__note {
  margin-top: 12px;
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--el-fill-color-light);
  font-size: 13px;
  line-height: 1.7;
  color: var(--el-text-color-regular);
  white-space: pre-wrap;
}

.fc-intro__note--empty {
  color: var(--el-text-color-secondary);
}

.fc-intro__canvas {
  margin-top: 12px;
}

/*介绍页画布收矮（组件默认 460px，弹窗内过高）*/
.fc-intro__canvas :deep(.fpc-root) {
  height: 300px;
}

/*窄屏：介绍页不限高随页面滚动；画布再收矮*/
@media (max-width: 640px) {
  .fc-intro {
    max-height: none;
    overflow-y: visible;
    padding-right: 0;
  }

  .fc-intro__pub {
    margin-left: 0;
    width: 100%;
  }

  .fc-intro__canvas :deep(.fpc-root) {
    height: 240px;
  }
}
</style>
