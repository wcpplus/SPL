<template>
  <el-dialog :title="state.title" v-if="state.dialogVisible" :append-to-body="true" :close-on-click-modal="false"
    @opened="() => {
      loadJson();
      loadChunkers();
    }" :close-on-press-escape="false" style="background-color: rgb(248, 248, 250);max-width: 90%;"
    v-model="state.dialogVisible" width="1200" :before-close="handleBeforeClose">
    <aiflow_flow ref="flowRef" v-if="state.loadflow && state.loadchunkers" :components="state.chunkerModels"
      component-base-api-url="api/aiflowchunker" :json-string="state.jsonString" :save-handle="saveFlow">
    </aiflow_flow>
  </el-dialog>
</template>
<script setup lang="ts">
import { reactive, ref } from 'vue';
import farmClientUtils from '@/hook/farmClientUtils';
import FarmNotice from '@/components/msg/FarmNotice';
import { ElMessageBox } from 'element-plus';
import type { AiflowApp } from '../aiflowapp/utils/aiflowapp';
import Aiflow_flow from '../flow/aiflow_flow.vue';
import type { ChunkerImpl } from '../aiflowchunker/utils/ChunkerImpl';
import type { AiflowNodeComponent } from '../flow/type/AiflowNodeComponent';
const state = reactive({
  dialogVisible: false,
  loadflow: false,
  loadchunkers: false,
  title: '',
  id: '',
  jsonString: '',
  chunkerModels: [] as Array<AiflowNodeComponent>,
});
const flowRef = ref();
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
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

const loadJson = () => {
  farmClientUtils.postObject('api/aiflowchunkflow/getFlow', { id: state.id }, (app: object) => {
    const aiFlowApp = app as AiflowApp;
    state.loadflow = true;
    state.jsonString = aiFlowApp.flowjson!;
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
  farmClientUtils.postList('api/aiflowchunker/chunkerConfigs', {}, (chunkerModels: []) => {
    const chunkerModelsVar = chunkerModels as Array<ChunkerImpl>;
    state.chunkerModels = chunkerModelsVar.map(chunkerModel => {
      //success,info,primary
      //EMBEDDING
      let className = 'info';
      if (chunkerModel.modelKey.includes("CHUNKER")) {
        className = 'success';
      }
      if (chunkerModel.modelKey.includes("EMBEDDING")) {
        className = 'primary';
      }
      let icon = 'Cpu';
      if (chunkerModel.modelKey.includes("CHUNKER")) {
        icon = 'KnifeFork';
      }
      if (chunkerModel.modelKey.includes("EMBEDDING")) {
        icon = 'HotWater';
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

const saveFlow = (jsonVar: string) => {
  farmClientUtils.postObject('api/aiflowchunkflow/saveFlowJson', { key: state.id, val: jsonVar }, async () => {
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
