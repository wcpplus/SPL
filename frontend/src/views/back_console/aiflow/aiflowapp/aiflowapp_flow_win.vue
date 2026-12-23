<template>
  <el-dialog :title="state.title" v-if="state.dialogVisible" :append-to-body="true" :close-on-click-modal="false"
    @opened="() => {
      loadJson();
      loadChunkers();
    }" :close-on-press-escape="false" style="background-color: rgb(248, 248, 250);max-width: 95%;width: 90%;"
    v-model="state.dialogVisible" :before-close="handleBeforeClose">
    <template #header="{ titleClass }">
      <div class="my-header">
        <div style="display: flex;">
          <div style=" flex: 1;font-weight: 700;" :class="titleClass">{{ state.title }}</div>
          <el-button type="danger" @click="() => {
            state.debug = !state.debug;
          }" style="width: 180px;">
            <el-icon class="el-icon--left">
              <VideoPlay v-if="!state.debug" />
              <CloseBold v-if="state.debug" />
            </el-icon>
            测试流程
          </el-button>
        </div>
      </div>
    </template>
    <el-container>
      <el-main>
        <aiflow_flow ref="flowRef" v-if="state.loadflow && state.loadchunkers" :components="state.chunkerModels"
          component-base-api-url="api/aiflowappcomponent" :json-string="state.jsonString" :flow-id="state.id" :save-handle="saveFlow">
        </aiflow_flow>
      </el-main>
      <el-aside v-if="state.debug" width="460px">
        <!--流程测试面板（节点时间线+对话）-->
        <aiflowapp_flow_test_panel :app-key="state.appKey" @node-event="forwardNodeEvent" />
      </el-aside>
    </el-container>
  </el-dialog>
</template>
<script setup lang="ts">
import { reactive, ref } from 'vue';
import farmClientUtils from '@/hook/farmClientUtils';
import FarmNotice from '@/components/msg/FarmNotice';
import { ElMessageBox } from 'element-plus';
import type { AiflowApp } from '../aiflowapp/utils/aiflowapp';
import Aiflow_flow from '../flow/aiflow_flow.vue';
import aiflowapp_flow_test_panel from './test_panel/aiflowapp_flow_test_panel.vue';
import type { ChunkerImpl } from '../aiflowchunker/utils/ChunkerImpl';
import type { AiflowNodeComponent } from '../flow/type/AiflowNodeComponent';
const state = reactive({
  dialogVisible: false,
  loadflow: false,
  loadchunkers: false,
  title: '',
  id: '',
  appKey: '',//智能应用key（测试面板用）
  jsonString: '',
  chunkerModels: [] as Array<AiflowNodeComponent>,
  debug: false,
});
const flowRef = ref();
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
/**
 * 转发测试面板的节点事件到流程画布（节点运行状态高亮）
 */
const forwardNodeEvent = (nodeId: string, runState: string) => {
  if (runState === 'clear') {
    flowRef.value?.clearNodeRunStates?.();
    return;
  }
  flowRef.value?.setNodeRunState?.(nodeId, runState);
}

const loadJson = () => {
  farmClientUtils.postObject('api/aiflowapp/getFlow', { id: state.id }, (app: object) => {
    const aiFlowApp = app as AiflowApp;
    state.loadflow = true;
    state.jsonString = aiFlowApp.flowjson!;
    state.appKey = aiFlowApp.keyid!;
  });
}

/*
* 加载chunker
 {
    type: 'TYPE-SEARCH-CHUNK',
    className: 'default-node',
    title: '检索-内容切片',
    iconName: 'Search',
    note: '通过关键字检索知识切片'
  },
*/
const loadChunkers = () => {
  farmClientUtils.postList('api/aiflowapp/appComponentConfigs', {}, (chunkerModels: []) => {
    const chunkerModelsVar = chunkerModels as Array<ChunkerImpl>;
    state.chunkerModels = chunkerModelsVar.map(chunkerModel => {
      //TYPE-APPCOM-CHUNKSEARCH
      //console.log(chunkerModel);
      let className = 'info';
      if (chunkerModel.modelKey.includes("SEARCH")) {
        className = 'primary';
      }
      if (chunkerModel.modelKey.includes("LLMTALK")) {
        className = 'success';
      }
      if (chunkerModel.modelKey.includes("-SYS-")) {
        className = 'info';
      }
      // Dify 节点：调用外部第三方 AI 平台，区分于内部 LLM 节点用告警色
      if (chunkerModel.modelKey.includes("DIFY")) {
        className = 'warning';
      }
      // Agent 节点：智能体（工具调用型），墨绿色独立配色
      if (chunkerModel.modelKey.includes("AGENT")) {
        className = 'agent';
      }
      let icon = 'Cpu';
      if (chunkerModel.modelKey.includes("SEARCH")) {
        icon = 'Search';
      }
      if (chunkerModel.modelKey.includes("LLMTALK")) {
        icon = 'ChatLineSquare';
      }
      if (chunkerModel.modelKey.includes("-SYS-")) {
        icon = 'Cpu';
      }
      // Dify 节点用 Connection 图标表示"外部连接"语义
      if (chunkerModel.modelKey.includes("DIFY")) {
        icon = 'Connection';
      }
      // Agent 节点用 MagicStick 图标表示"智能体"语义
      if (chunkerModel.modelKey.includes("AGENT")) {
        icon = 'MagicStick';
      }
      return {
        type: chunkerModel.modelKey,
        className: className,
        title: chunkerModel.title!,
        iconName: icon,
        note: chunkerModel.description!
      };
    })
    state.loadchunkers = true;
  })
}

/**
 * 关闭前确认：流程图有未保存修改时提示，避免误关丢失编辑成果
 */
const handleBeforeClose = (done: () => void) => {
  if (flowRef.value?.isGraphDirty?.()) {
    ElMessageBox.confirm(
      '流程图有未保存的修改，关闭后将丢失。确定关闭吗？',
      '未保存修改',
      {
        confirmButtonText: '放弃修改并关闭',
        cancelButtonText: '继续编辑',
        type: 'warning',
      }
    ).then(() => done()).catch(() => {
      // 继续编辑：不关闭
    });
    return;
  }
  done();
};

const saveFlow = (jsonVar: string) => {
  farmClientUtils.postObject('api/aiflowapp/saveFlowJson', { key: state.id, val: jsonVar }, async () => {
    FarmNotice.bySuccess('保存成功');
    // 更新脏检查基线（否则保存后关闭仍提示"有未保存修改"）
    flowRef.value?.markSaved?.();
    try {
      await ElMessageBox.confirm(
        '完成保存是否关闭窗口？',
        '保存确认',
        {
          confirmButtonText: '关闭',
          cancelButtonText: '取消',
          type: 'info',
          dangerouslyUseHTMLString: true,
        }
      );
      state.dialogVisible = false;
      // eslint-disable-next-line @typescript-eslint/no-unused-vars
    } catch (error) {

    }
  }
  );
}
const openWin = (isOpen: boolean, appId: string, appTitle: string) => {
  state.loadflow = false;
  state.dialogVisible = isOpen;
  state.title = appTitle;
  state.id = appId;
}
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
defineExpose({
  openWin,
});
</script>
<style scoped>
/* 样式可以根据需要添加 */
</style>
