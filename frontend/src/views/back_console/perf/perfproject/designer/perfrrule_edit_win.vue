<template>
  <!--结果运用规则 新建/编辑 同一弹窗（F7）。动作=系统事件选择器，参数按事件规格动态渲染-->
  <Farm_section_dialog v-model="isOpen" :title="mode === 'add' ? '添加结果规则' : '编辑结果规则'"
    width="640px" :saving="savingFlag" :before-close="onBeforeClose" @save="saveSubmit">
    <el-form :model="form" label-width="96px" class="rrule-form">
      <Farm_dialog_section title="触发条件">
        <el-form-item label="等次" required>
          <el-select v-model="form.grade" class="full" placeholder="选择等次">
            <el-option v-for="g in gradeOptions" :key="g.key" :value="g.key"
              :label="g.key === RRULE_EXEMPT ? 'EXEMPT（不确定档次/豁免）' : `${g.key} ${g.name}`" />
          </el-select>
          <div class="field-hint">规则在被考核人拿到该等次时参与判定；EXEMPT=不确定档次/豁免的特殊情形</div>
        </el-form-item>
        <el-form-item label="触发类型" required>
          <el-radio-group v-model="form.triggertype">
            <el-radio value="1">当次</el-radio>
            <el-radio value="2">连续 N 次</el-radio>
            <el-radio value="3">累计 N 次</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="form.triggertype !== '1'" label="次数 N" required>
          <el-input-number v-model="form.trignum" :min="1" :step="1" :precision="0"
            controls-position="right" placeholder="≥1" />
          <div class="field-hint">{{ form.triggertype === '2' ? '连续' : '累计' }}达到该次数（按历史周期判定，P5 执行）</div>
        </el-form-item>
      </Farm_dialog_section>

      <Farm_dialog_section title="结果动作（系统事件）">
        <el-form-item label="事件" required>
          <el-input :model-value="eventLabel" readonly class="event-input"
            :placeholder="loadingCascade ? '事件目录加载中…' : '请选择事件'">
            <template #append>
              <el-button @click="eventChooseRef?.openWin(true)">选择事件</el-button>
            </template>
          </el-input>
          <el-button v-if="form.actiontype" link type="primary" @click="clearEvent">清除重选</el-button>
          <div class="field-hint">
            规则命中时由系统发出该事件，奖金/调岗/通知等后续响应由各业务域监听实现；
            可在全部系统事件中选择，是否适用由管理员判断
          </div>
        </el-form-item>

        <el-form-item v-if="form.actiontype" label="事件参数">
          <div v-if="eventParams.length === 0" class="field-hint">该事件无可配置参数（运行期上下文由系统在考核执行时注入）</div>
          <div v-else class="param-list">
            <div v-for="p in eventParams" :key="p.key" class="param-row">
              <div class="param-label">
                {{ p.title }}<span class="param-key">{{ p.key }}</span>
                <span class="param-optional">选填</span>
              </div>
              <div class="param-control">
                <!--INT/LONG 整数-->
                <el-input-number v-if="p.type === 'INT' || p.type === 'LONG'"
                  :model-value="paras[p.key] === undefined || paras[p.key] === '' ? undefined : Number(paras[p.key])"
                  :precision="0" :step="1" controls-position="right" class="full"
                  @update:model-value="(v: number | undefined) => setParam(p.key, v == null ? '' : String(v))" />
                <!--DECIMAL 小数-->
                <el-input-number v-else-if="p.type === 'DECIMAL'"
                  :model-value="paras[p.key] === undefined || paras[p.key] === '' ? undefined : Number(paras[p.key])"
                  :step="0.1" controls-position="right" class="full"
                  @update:model-value="(v: number | undefined) => setParam(p.key, v == null ? '' : String(v))" />
                <!--BOOL 布尔-->
                <el-switch v-else-if="p.type === 'BOOL'"
                  :model-value="paras[p.key] === 'true'"
                  @update:model-value="(v: boolean) => setParam(p.key, v ? 'true' : 'false')" />
                <!--DATETIME 12/14 位时间码-->
                <el-date-picker v-else-if="p.type === 'DATETIME'" type="datetime"
                  v-model="paras[p.key]" value-format="YYYYMMDDHHmmss" class="full"
                  placeholder="选择日期时间" />
                <!--TEXT 文本（统一 ≤512，与 F2EParam 发射白名单同口径）-->
                <el-input v-else v-model="paras[p.key]" maxlength="512" show-word-limit
                  type="textarea" :autosize="{ minRows: 1, maxRows: 3 }" />
              </div>
            </div>
          </div>
        </el-form-item>
      </Farm_dialog_section>
    </el-form>

    <!--事件选择器（工作流通用件：分组→对象→动作三级点选，数据源 /eventlog/cascade）-->
    <EventChoose ref="eventChooseRef" :choosehandle="onEventChosen" />
  </Farm_section_dialog>
</template>

<script setup lang="ts">
//------------------------------------------------------------------------------------
//结果运用规则新建/编辑（F7）：提交 POST/PUT /api/perfrrule。
//动作选择复用工作流事件选择器 event_choose；参数规格（params）随回选事件携带，
//编辑回显时从级联目录按身份串反查。PARASJSON 值统一字符串、全选填。
import { computed, reactive, ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import EventChoose from '@/views/system/flowdefine/components/flowcanvas/event_choose.vue';
import farmClientUtils from '@/hook/farmClientUtils';
import {
  RRULE_EXEMPT, TRIGGER_TYPE,
  type EventChooseResult, type EventParamMeta, type GradeItem, type RruleRow,
} from '../utils/perfproject';

interface CascadeAction { key: string; title: string; params: EventParamMeta[] }
interface CascadeObject { key: string; title: string; actions: CascadeAction[] }
interface CascadeGroup { group: string; title: string; objects: CascadeObject[] }

const emit = defineEmits<{ (e: 'saved'): void }>();

const isOpen = ref(false);
const savingFlag = ref(false);
const dirty = ref(false);
const mode = ref<'add' | 'edit'>('add');
const projectId = ref('');
const editingId = ref('');
const gradeOptions = ref<GradeItem[]>([]);
const eventChooseRef = ref<InstanceType<typeof EventChoose> | null>(null);

const form = reactive({
  grade: '',
  triggertype: TRIGGER_TYPE.ONCE,
  trignum: undefined as number | undefined,
  actiontype: '',
});
/**事件静态参数（字符串字面量）*/
const paras = reactive<Record<string, string>>({});
/**选中事件的展示/规格信息（级联目录反查）*/
const chosenEvent = ref<EventChooseResult | null>(null);
const cascade = ref<CascadeGroup[]>([]);
const loadingCascade = ref(false);
const snapshot = ref('');

const eventParams = computed<EventParamMeta[]>(() => chosenEvent.value?.params || []);
const eventLabel = computed(() => chosenEvent.value
  ? `${chosenEvent.value.objectTitle}·${chosenEvent.value.actionTitle}（${chosenEvent.value.object}.${chosenEvent.value.action}）`
  : '');

const stateJson = () => JSON.stringify({ form, paras, event: form.actiontype });
const captureSnapshot = () => { snapshot.value = stateJson(); dirty.value = false; };

const openAdd = (pId: string, grades: GradeItem[]) => {
  mode.value = 'add';
  projectId.value = pId;
  editingId.value = '';
  gradeOptions.value = grades;
  resetForm({ grade: '', triggertype: TRIGGER_TYPE.ONCE, trignum: undefined, actiontype: '' });
  Object.keys(paras).forEach((k) => delete paras[k]);
  chosenEvent.value = null;
  isOpen.value = true;
  ensureCascade();
};

const openEdit = (row: RruleRow, grades: GradeItem[]) => {
  mode.value = 'edit';
  projectId.value = row.projectid;
  editingId.value = row.id;
  gradeOptions.value = grades;
  resetForm({
    grade: row.grade,
    triggertype: row.triggertype,
    trignum: row.trignum ?? undefined,
    actiontype: row.actiontype,
  });
  Object.keys(paras).forEach((k) => delete paras[k]);
  Object.assign(paras, parseStoredParas(row.parasjson));
  chosenEvent.value = null;
  isOpen.value = true;
  ensureCascade(() => locateChosen(row.actiontype));
};

const parseStoredParas = (raw: string | null): Record<string, string> => {
  if (!raw) return {};
  try {
    return (JSON.parse(raw) as Record<string, string>) || {};
  } catch {
    return {};
  }
};

const resetForm = (vals: typeof form) => {
  Object.assign(form, vals);
  captureSnapshot();
};

const setParam = (key: string, val: string) => {
  paras[key] = val;
  dirty.value = true;
};

const clearEvent = () => {
  form.actiontype = '';
  chosenEvent.value = null;
  Object.keys(paras).forEach((k) => delete paras[k]);
  dirty.value = true;
};

/**事件目录懒加载一次（级联数据用于回选展示与编辑反查）*/
const ensureCascade = (then?: () => void) => {
  if (cascade.value.length > 0) {
    then?.();
    return;
  }
  loadingCascade.value = true;
  farmClientUtils.postObject('api/eventlog/cascade', {}, (list: object) => {
    cascade.value = (list as CascadeGroup[]) || [];
    loadingCascade.value = false;
    then?.();
  }, loadingCascade);
};

/**按 身份串 在级联目录反查事件标题与参数规格*/
const locateChosen = (token: string) => {
  const dot = token.indexOf('.');
  if (dot < 0) return;
  const objKey = token.substring(0, dot);
  const actKey = token.substring(dot + 1);
  for (const g of cascade.value) {
    const obj = g.objects.find((o) => o.key === objKey);
    if (!obj) continue;
    const act = obj.actions.find((a) => a.key === actKey);
    if (act) {
      chosenEvent.value = {
        object: obj.key, objectTitle: obj.title,
        action: act.key, actionTitle: act.title, params: act.params || [],
      };
      //已存参数中规格已不存在的键保留显示（后端保存校验会拦，给管理员人工消解）
      return;
    }
  }
};

const onEventChosen = (ev: EventChooseResult) => {
  form.actiontype = `${ev.object}.${ev.action}`;
  chosenEvent.value = ev;
  //切事件后参数键集合不同：清空旧值，仅保留新规格同名键
  const nextSpecs = new Set((ev.params || []).map((p) => p.key));
  Object.keys(paras).forEach((k) => {
    if (!nextSpecs.has(k)) delete paras[k];
  });
  dirty.value = true;
};

const onBeforeClose = (done: () => void) => {
  const close = () => { isOpen.value = false; done(); };
  if (stateJson() !== snapshot.value) {
    ElMessageBox.confirm('有未保存的修改，关闭将丢弃，确认？', '未保存', { type: 'warning' })
      .then(close).catch(() => {});
  } else {
    close();
  }
};

const saveSubmit = () => {
  if (!form.grade) { notice.byError('请选择等次'); return; }
  if (form.triggertype !== TRIGGER_TYPE.ONCE && (!form.trignum || form.trignum < 1)) {
    notice.byError('连续/累计触发时次数须为 ≥1 的整数');
    return;
  }
  if (!form.actiontype) { notice.byError('请选择结果动作事件'); return;
  }
  //只提交非空参数（参数全选填；值统一字符串，类型由后端按事件规格校验）
  const entries = Object.entries(paras).filter(([, v]) => v !== '' && v != null);
  const payload = {
    projectid: projectId.value,
    grade: form.grade,
    triggertype: form.triggertype,
    trignum: form.triggertype === TRIGGER_TYPE.ONCE ? null : form.trignum,
    actiontype: form.actiontype,
    parasjson: entries.length ? JSON.stringify(Object.fromEntries(entries)) : null,
  };
  const url = mode.value === 'add' ? 'api/perfrrule' : 'api/perfrrule/' + editingId.value;
  const type = mode.value === 'add' ? RequestTypeEnum.post : RequestTypeEnum.put;
  farm2Request.submit(url, type, savingFlag, payload).then(() => {
    notice.bySuccess(mode.value === 'add' ? '已添加' : '已保存');
    isOpen.value = false;
    emit('saved');
  }).catch((msg: Error) => notice.byError(msg.message));
};

defineExpose({ openAdd, openEdit });
</script>

<style scoped>
.full {
  width: 100%;
}
.event-input {
  width: calc(100% - 80px);
}
.field-hint {
  width: 100%;
  font-size: 12px;
  line-height: 1.5;
  color: var(--el-text-color-secondary);
  margin-top: 2px;
}
.param-list {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.param-row {
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 4px;
  padding: 8px 10px;
  background: var(--el-fill-color-blank);
}
.param-label {
  font-size: 13px;
  margin-bottom: 6px;
  color: var(--el-text-color-primary);
}
.param-key {
  margin-left: 6px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  font-family: monospace;
}
.param-optional {
  margin-left: 8px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.param-control {
  width: 100%;
}
</style>
