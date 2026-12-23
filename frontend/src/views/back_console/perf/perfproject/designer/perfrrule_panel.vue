<template>
  <!--结果规则面板（F7）：项目级规则子表 CRUD（R34 起嵌入设计页结果规则窗）。仅项目保存后可用；NOGRADE=1 整页禁用-->
  <div class="rrule-panel">
    <!--新建未保存-->
    <el-alert v-if="!projectId" type="info" :closable="false" show-icon
      title="请先保存项目" description="结果运用规则挂在考核项目下，项目首次保存后即可在此配置。" />
    <!--不定档-->
    <el-alert v-else-if="nograde === '1'" type="info" :closable="false" show-icon
      title="不定档项目不触发等次结果规则" description="本项目为不定档形态，不产生等次，规则页不可用。" />

    <template v-else>
      <div class="rp-head">
        <div class="rp-note">
          规则在被考核人等次满足触发条件时由系统发出所选事件，奖金/调岗/通知等响应由各业务域监听实现。
          <b>结果运用规则在考核流程（P4/P5）上线后生效</b>，当前仅配置不执行；规则保存即时生效，不随本窗口关闭回滚。
        </div>
        <el-button type="primary" plain icon="Plus" @click="onAdd">添加规则</el-button>
      </div>

      <el-table :data="rows" v-loading="loading" class="rp-table">
        <el-table-column label="等次" width="110">
          <template #default="{ row }">
            <el-tag v-if="row.grade === RRULE_EXEMPT" type="info" effect="plain">EXEMPT</el-tag>
            <el-tag v-else type="warning" effect="plain">{{ row.grade }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="触发条件" width="130">
          <template #default="{ row }">{{ triggerSummary(row.triggertype, row.trignum) }}</template>
        </el-table-column>
        <el-table-column label="结果事件" min-width="220">
          <template #default="{ row }">
            <div class="ev-title">{{ eventTitle(row.actiontype) }}</div>
            <div class="ev-token">{{ row.actiontype }}</div>
            <div v-if="paramSummary(row)" class="ev-params">{{ paramSummary(row) }}</div>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="170" align="right">
          <template #default="{ row, $index }">
            <el-button link type="primary" :disabled="$index === 0" @click="onMove(row, -1)">上移</el-button>
            <el-button link type="primary" :disabled="$index === rows.length - 1"
              @click="onMove(row, 1)">下移</el-button>
            <el-button link type="primary" @click="onEdit(row)">编辑</el-button>
            <el-button link type="danger" @click="onDelete(row)">删除</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无结果规则" :image-size="60" />
        </template>
      </el-table>
    </template>

    <PerfRruleEditWin ref="editWinRef" @saved="onRuleSaved" />
  </div>
</template>

<script setup lang="ts">
//------------------------------------------------------------------------------------
//结果规则子表面板（F7）：嵌入设计页结果规则窗（R34 前在项目抽屉第 3 页签）。规则即时落库（独立 4 端点）。
//事件中文标题/参数规格取 /eventlog/cascade 做反查（动作目录唯一真相源）。
import { computed, ref, watch } from 'vue';
import { ElMessageBox } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import notice from '@/components/msg/FarmNotice';
import farmClientUtils from '@/hook/farmClientUtils';
import PerfRruleEditWin from './perfrrule_edit_win.vue';
import {
  RRULE_EXEMPT, triggerSummary, parseRruleParas,
  type EventParamMeta, type GradeItem, type RruleRow,
} from '../utils/perfproject';

const props = defineProps<{
  /**已保存项目 ID（空=新建未保存，整页禁用）*/
  projectId: string;
  /**不定档标志 '1' 整页禁用*/
  nograde: string;
  /**服务端信封加载的等次清单（未保存的页内脏修改不混入）*/
  grades: GradeItem[];
}>();

interface CascadeAction { key: string; title: string; params: EventParamMeta[] }
interface CascadeObject { key: string; title: string; actions: CascadeAction[] }

const loading = ref(false);
const rows = ref<RruleRow[]>([]);
const editWinRef = ref<InstanceType<typeof PerfRruleEditWin> | null>(null);
/**身份串 → {对象标题,动作标题,参数规格}*/
const eventMeta = ref<Map<string, { title: string; params: EventParamMeta[] }>>(new Map());

/**等次选项=项目等级+固定 EXEMPT（编辑窗用）*/
const gradeOptions = computed<GradeItem[]>(() => [
  ...props.grades,
  { key: RRULE_EXEMPT, name: '不确定档次/豁免', color: null, sort: 0, minScore: null, maxScore: null },
]);

const reload = () => {
  if (!props.projectId) return;
  farm2Request.submit('api/perfrrule/query', RequestTypeEnum.post, loading, { projectid: props.projectId })
    .then((resp) => {
      rows.value = ((resp as DataResponse).data as RruleRow[]) || [];
    })
    .catch((msg: unknown) => {
      if (msg instanceof Error) notice.byError(msg.message);
    });
};

const loadCascade = () => {
  if (eventMeta.value.size > 0) return;
  const flag = ref(false);
  farmClientUtils.postObject('api/eventlog/cascade', {}, (list: object) => {
    const groups = list as { objects: CascadeObject[] }[];
    const map = new Map<string, { title: string; params: EventParamMeta[] }>();
    for (const g of groups || []) {
      for (const obj of g.objects || []) {
        for (const act of obj.actions || []) {
          map.set(`${obj.key}.${act.key}`, {
            title: `${obj.title}·${act.title}`,
            params: act.params || [],
          });
        }
      }
    }
    eventMeta.value = map;
  }, flag);
};

//挂载即鲜活重查（R34 前宿主=项目抽屉页签，挂载时 id 恒空、异步到达才触发；
//设计页窗内挂载时 id 已就位→immediate 同步回调，故本 watch 必须置于 reload/loadCascade 声明之后，防 TDZ）
watch(() => props.projectId, (id) => {
  if (id) {
    reload();
    loadCascade();
  } else {
    rows.value = [];
  }
}, { immediate: true });

const eventTitle = (token: string): string => eventMeta.value.get(token)?.title || token;

const paramSummary = (row: RruleRow): string => {
  const vals = parseRruleParas(row.parasjson);
  const specs = eventMeta.value.get(row.actiontype)?.params || [];
  const parts = Object.entries(vals).map(([k, v]) => {
    const spec = specs.find((p) => p.key === k);
    return `${spec ? spec.title : k}=${v}`;
  });
  return parts.join('；');
};

const emit = defineEmits<{ (e: 'changed'): void }>();

const onAdd = () => editWinRef.value?.openAdd(props.projectId, gradeOptions.value);
const onEdit = (row: RruleRow) => editWinRef.value?.openEdit(row, gradeOptions.value);

/**规则增删改排序成功：局部重载+通知宿主刷新项目发布状态签（PUB-2 保存即回草稿）*/
const onRuleSaved = () => {
  reload();
  emit('changed');
};

const onMove = (row: RruleRow, delta: number) => {
  const idx = rows.value.findIndex((r) => r.id === row.id);
  const target = idx + delta + 1;//FarmSortUtils 位次从 1 起
  const flag = ref(false);
  farm2Request.submit('api/perfrrule/' + row.id, RequestTypeEnum.put, flag, {
    projectid: props.projectId,
    grade: row.grade,
    triggertype: row.triggertype,
    trignum: row.trignum,
    actiontype: row.actiontype,
    parasjson: row.parasjson,
    sortcode: target,
  }).then(() => { reload(); emit('changed'); }).catch((msg: unknown) => {
    if (msg instanceof Error) notice.byError(msg.message);
  });
};

const onDelete = (row: RruleRow) => {
  ElMessageBox.confirm(`确认删除规则「${row.grade} · ${triggerSummary(row.triggertype, row.trignum)}→${eventTitle(row.actiontype)}」？`,
    '删除规则', { type: 'warning' })
    .then(() => farm2Request.submit('api/perfrrule/' + row.id, RequestTypeEnum.delete))
    .then(() => {
      notice.bySuccess('已删除');
      reload();
      emit('changed');
    })
    .catch((msg: unknown) => {
      //ElMessageBox 取消 reject 的是字符串，只有业务 Error 才提示
      if (msg instanceof Error) notice.byError(msg.message);
    });
};

defineExpose({ reload });
</script>

<style scoped>
.rrule-panel {
  padding: 4px 0 12px;
}
.rp-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
}
.rp-note {
  font-size: 12px;
  line-height: 1.6;
  color: var(--el-text-color-secondary);
}
.ev-title {
  font-size: 13px;
}
.ev-token {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  font-family: monospace;
}
.ev-params {
  margin-top: 2px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
</style>
