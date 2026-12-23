<template>
  <!--套级引用参数值编辑窗（F6a）：参数声明在各评价组 PARAMJSON（项目级命名空间），
      引擎入参在项目顶层，故值必须套级；与 EngineInput.paramValues 同构 {paramKey:分}-->
  <el-dialog v-model="isOpen" title="引用参数值（套级）" width="560px" append-to-body
    :close-on-click-modal="false" class="farm-section-dialog">
    <div v-if="defs.length === 0" class="tq-empty">
      本项目还没有声明引用参数。参数在评价组的「引用参数」卡中声明（{param.xxx} 公式变量），
      声明后此处填值即可参与运算。
    </div>
    <div v-else class="tq-list">
      <div v-for="d in defs" :key="d.key" class="tq-row">
        <div class="tq-info">
          <span class="tq-name">{{ d.name }}</span>
          <span class="tq-key">{{ d.key }}</span>
          <span class="tq-meta">{{ INST_AGGR_NAME[d.instaggr] || '平均' }} · 缺失{{ MISSING_NAME[d.missingpolicy] || '按0' }}</span>
        </div>
        <el-input-number v-model="values[d.key]" :controls="false" :precision="2" placeholder="不填=缺失"
          class="tq-input" />
      </div>
    </div>
    <template #footer>
      <el-button @click="isOpen = false">取消</el-button>
      <el-button type="success" :loading="saving" @click="save">保存参数值</el-button>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
//--------------------------------------------------------------------------------------------------
//套级引用参数值编辑（P3-F6a 详设 §2.3）：读写 perf_tdata.PARAMVALS {paramKey:分}。
import { ref, reactive } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';

const INST_AGGR_NAME: Record<string, string> = {
  avg: '平均', sum: '累加', last: '取最近', max: '取最大', min: '取最小',
};
const MISSING_NAME: Record<string, string> = { zero: '按0', block: '阻塞' };

const emit = defineEmits<{ saved: [] }>();
const isOpen = ref(false);
const saving = ref(false);
const tdataId = ref('');
/**参数声明（design_win 汇总传入：key=被引项目 PROKEY）*/
const defs = ref<{ key: string; name: string; instaggr: string; missingpolicy: string }[]>([]);
const values = reactive<Record<string, number | null>>({});

const save = async () => {
  const out: Record<string, number> = {};
  for (const d of defs.value) {
    const v = values[d.key];
    if (v != null) { out[d.key] = v; }
  }
  saving.value = true;
  try {
    await farm2Request.submit(`api/perftdata/${tdataId.value}/params`,
      RequestTypeEnum.put, undefined, { paramValsJson: JSON.stringify(out) });
    notice.bySuccess('参数值已保存');
    isOpen.value = false;
    emit('saved');
  } catch (msg) {
    notice.byError((msg as Error).message);
  } finally {
    saving.value = false;
  }
};

const openWin = (id: string, paramDefs: { key: string; name: string; instaggr: string;
  missingpolicy: string }[]) => {
  tdataId.value = id;
  defs.value = [...paramDefs];
  isOpen.value = true;
  Object.keys(values).forEach((k) => delete values[k]);
  for (const d of defs.value) { values[d.key] = null; }
  farm2Request.submit(`api/perftdata/${id}/params`, RequestTypeEnum.get, undefined)
    .then((resp) => {
      const data = (resp as { data?: Record<string, number> }).data || {};
      for (const k of Object.keys(data)) { values[k] = Number(data[k]); }
    })
    .catch((msg) => notice.byError((msg as Error).message));
};
defineExpose({ openWin });
</script>
<style scoped>
.tq-empty {
  font-size: 13px;
  color: var(--el-text-color-secondary);
  line-height: 1.8;
  padding: 8px 4px;
}
.tq-list { display: flex; flex-direction: column; gap: 8px; }
.tq-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  background: #fff;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  padding: 8px 14px;
}
.tq-info { display: flex; align-items: baseline; gap: 8px; min-width: 0; }
.tq-name { font-size: 14px; font-weight: 600; }
.tq-key { font-size: 12px; color: var(--el-text-color-secondary); }
.tq-meta {
  font-size: 12px;
  color: var(--el-color-success);
  background: var(--el-color-success-light-9);
  border-radius: 999px;
  padding: 1px 8px;
}
.tq-input { width: 140px; }
</style>
