<template>
  <Farm_section_dialog v-model="isOpen" :title="dialogTitle" width="760px" :saving="saving"
    :before-close="onBeforeClose" @save="onSubmitForm">
    <el-form v-loading="loading" ref="formRef" :model="form" :disabled="isView" label-width="108px">
      <!--①基本信息-->
      <Farm_dialog_section title="基本信息">
        <el-form-item label="指标" required>
          <el-input :model-value="indicatorDisplay" readonly class="full" placeholder="点右侧按钮从分类树选择指标">
            <template #append>
              <el-button :disabled="isEdit || isView" @click="indicatorPickRef?.openWin(true)">选择</el-button>
            </template>
          </el-input>
          <el-button v-if="form.indid && !isEdit && !isView" link type="primary" @click="clearIndicator">
            清除重选
          </el-button>
        </el-form-item>
        <el-form-item label="指标值" required>
          <el-radio-group v-model="form.valuekey" :disabled="isEdit || isView" class="pfd-opts">
            <el-radio v-for="v in indicatorValues" :key="v.valuekey" :value="v.valuekey"
              :disabled="!REGISTERABLE_TYPES.includes(v.valuetype)">
              {{ v.name }}
              <span class="pfd-type-tag">{{ VALUETYPE_LABEL[v.valuetype] ?? '类型' + v.valuetype + ' 不可注册' }}</span>
            </el-radio>
          </el-radio-group>
          <div v-if="indicatorValues.length === 0" class="field-hint">请先选择指标</div>
        </el-form-item>
        <el-form-item label="主体类型" required>
          <el-radio-group v-model="form.subjecttype" :disabled="isEdit || isView">
            <el-radio v-for="o in SUBJECT_OPTIONS" :key="o.value" :value="o.value">{{ o.label }}</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="注册名称" prop="regname" :rules="requiredRule">
          <el-input v-model="form.regname" maxlength="128" show-word-limit placeholder="如：CRM回款金额"
            @input="onRegnameInput" />
          <div class="field-hint">选中指标值后自动带出「指标名·值名（主体）」，可手动修改；手动修改后不再自动覆盖</div>
        </el-form-item>
      </Farm_dialog_section>

      <!--②治理-->
      <Farm_dialog_section title="推送治理">
        <el-form-item label="保留天数">
          <el-input-number v-model="form.retaindays" :min="1" :precision="0" controls-position="right" />
          <div class="field-hint">池数据按接收时间保留，超期由清理任务物理删除，默认 365 天</div>
        </el-form-item>
        <el-form-item label="推送窗口天数">
          <el-input-number v-model="form.pushwindowdays" :min="1" :precision="0" controls-position="right"
            placeholder="空=不限" />
          <div class="field-hint">业务发生日距推送当天允许的最大天数，空=不限制提前推送</div>
        </el-form-item>
        <el-form-item label="允许接口账号">
          <el-input v-model="allowedUsersText" type="textarea" :autosize="{ minRows: 1, maxRows: 3 }" readonly
            placeholder="空=任意接口账号均可推送" class="full">
            <template #append>
              <el-button @click="userChooseRef?.openWin(true)">选择账号</el-button>
            </template>
          </el-input>
          <el-button v-if="form.allowedusers" link type="primary" @click="clearAllowedUsers">清空账号限制</el-button>
        </el-form-item>
      </Farm_dialog_section>

      <!--③事件绑定（选填）-->
      <Farm_dialog_section title="事件绑定（选填）">
        <el-form-item label="绑定事件">
          <el-input :model-value="eventLabel" readonly class="full" placeholder="不绑定=仅 HTTP/Excel 入口">
            <template #append>
              <el-button @click="eventChooseRef?.openWin(true)">选择事件</el-button>
            </template>
          </el-input>
          <el-button v-if="form.eventkey" link type="primary" @click="clearEvent">清除重选</el-button>
          <div class="field-hint">
            绑定后事件总线命中该身份即按下方参数映射自动入池；绩效内部生命周期事件（PERF_ 前缀）不可绑定，
            专用注入身份 PERF_VALUE.INJECT 仅供业务代码发起，不在此配置
          </div>
        </el-form-item>
        <template v-if="chosenEvent">
          <el-form-item>
            <template #label>
              <span class="pfd-label">
                <span>值映射</span>
                <el-tooltip placement="top" effect="light">
                  <template #content>
                    <div class="pfd-tip">决定把哪个参数的数值落进数据池：选择事件里装着业务数值（数字或选项值）的那个参数。</div>
                  </template>
                  <el-icon class="pfd-label-info"><InfoFilled /></el-icon>
                </el-tooltip>
              </span>
            </template>
            <el-select v-model="form.valueparam" clearable filterable placeholder="选择承载数值的事件参数" class="full">
              <el-option v-for="p in valueParamOptions(chosenEvent.params)" :key="p.key"
                :label="`${p.title}（${p.key}）`" :value="p.key" />
              <template #empty>该事件无数值型参数可选</template>
            </el-select>
          </el-form-item>
          <el-form-item>
            <template #label>
              <span class="pfd-label">
                <span>主体映射</span>
                <el-tooltip placement="top" effect="light">
                  <template #content>
                    <div class="pfd-tip">
                      决定这条数据算在谁头上。首选事件内置身份：触发者（操作人）、对象作者（对象所属人）、对象 ID（留空等效）；
                      也可选择事件里装着登录名或机构 ID 的文本参数。公司级主体固定 NONE 无需配置；
                      内置身份缺席（匿名操作或对象无属主）时该行自动跳过。
                    </div>
                  </template>
                  <el-icon class="pfd-label-info"><InfoFilled /></el-icon>
                </el-tooltip>
              </span>
            </template>
            <el-select v-model="form.subjectparam" clearable filterable placeholder="选择主体来源，留空=事件对象 ID"
              class="full" :disabled="form.subjecttype === '3'">
              <el-option-group label="事件内置身份">
                <el-option v-for="o in SUBJECT_BUILTIN_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
              </el-option-group>
              <el-option-group v-if="subjectParamOptions(chosenEvent.params).length" label="事件参数（文本型）">
                <el-option v-for="p in subjectParamOptions(chosenEvent.params)" :key="p.key"
                  :label="`${p.title}（${p.key}）`" :value="p.key" />
              </el-option-group>
            </el-select>
            <div v-if="form.subjecttype === '3'" class="field-hint">公司级主体固定 NONE，无需映射</div>
          </el-form-item>
          <el-form-item>
            <template #label>
              <span class="pfd-label">
                <span>日期映射</span>
                <el-tooltip placement="top" effect="light">
                  <template #content>
                    <div class="pfd-tip">
                      决定这条数据的业务发生日期：取所选参数值的前 8 位（yyyyMMdd）。
                      留空则自动用事件本身的发生日期。
                    </div>
                  </template>
                  <el-icon class="pfd-label-info"><InfoFilled /></el-icon>
                </el-tooltip>
              </span>
            </template>
            <el-select v-model="form.dateparam" clearable filterable placeholder="留空=事件发生时间前 8 位" class="full">
              <el-option v-for="p in dateParamOptions(chosenEvent.params)" :key="p.key"
                :label="`${p.title}（${p.key}）`" :value="p.key" />
              <template #empty>该事件无日期型参数可选</template>
            </el-select>
          </el-form-item>
        </template>
      </Farm_dialog_section>

      <!--④备注与状态-->
      <Farm_dialog_section title="其他">
        <el-form-item label="状态">
          <el-switch v-model="form.state" active-value="1" inactive-value="0"
            active-text="启用" inactive-text="停用" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.note" type="textarea" :autosize="{ minRows: 2, maxRows: 4 }"
            maxlength="512" show-word-limit />
        </el-form-item>
      </Farm_dialog_section>
    </el-form>

    <EventChoose ref="eventChooseRef" :choosehandle="onEventChosen" />
    <LocaluserChoose ref="userChooseRef" user-type="9" :choose-handle="onUsersChosen" />
    <IndicatorPickWin ref="indicatorPickRef" @pick="onIndicatorPicked" />
  </Farm_section_dialog>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue';
import { InfoFilled } from '@element-plus/icons-vue';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import EventChoose from '@/views/system/flowdefine/components/flowcanvas/event_choose.vue';
import LocaluserChoose from '@/views/system/localuser/localuser_choose.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import farmClientUtils from '@/hook/farmClientUtils';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import { PageEvent } from '@/types/commons/PageEvent';
import { getCreatType, getUpdateType, getViewType, type FormParam } from '@/types/commons/FormType';
import { useEventBus } from '@/hook/useEventBus';
import type { IndicatorDetail, IndicatorValueForm } from '@/views/back_console/perf/perfindicator/utils/perfindicator';
import {
  REGISTERABLE_TYPES, VALUETYPE_LABEL, SUBJECT_OPTIONS,
  SUBJECT_BUILTIN_OPTIONS, subjectParamOptions, valueParamOptions, dateParamOptions,
  saveRegister, type RegisterSaveBody,
} from '../utils/perfdataregister';
import IndicatorPickWin, { type IndicatorPickRow } from './perfindicator_pick_win.vue';

interface EventChooseParam { key: string; title: string; type: string }
interface EventChooseResult {
  object: string; objectTitle: string;
  action: string; actionTitle: string;
  params: EventChooseParam[];
}

const eventBus = useEventBus();
const isOpen = ref(false);
const loading = ref(false);
const saving = ref(false);
const isView = ref(false);
const isEdit = ref(false);
const formRef = ref();
const eventChooseRef = ref();
const userChooseRef = ref();
const indicatorPickRef = ref();

/**当前选中指标的展示信息（抽屉单选后保存，替代旧下拉的全量 options）*/
const selectedIndicatorName = ref('');
const selectedIndicatorKey = ref('');
const indicatorValues = ref<IndicatorValueForm[]>([]);
const chosenEvent = ref<EventChooseResult | null>(null);
const editingId = ref('');
/**注册名称是否被手动改过：true 后一切联动都不再自动覆盖（编辑老数据进入即 true）*/
const nameTouched = ref(false);

const indicatorDisplay = computed(() => selectedIndicatorName.value
  ? `${selectedIndicatorName.value}（${selectedIndicatorKey.value}）`
  : '');

/**自动名=指标名·值名（主体中文），任一素材缺失返回空串；超长按列上限截断 */
const buildAutoName = (): string => {
  const valueName = indicatorValues.value.find((v) => v.valuekey === form.valuekey)?.name ?? '';
  const subjectLabel = SUBJECT_OPTIONS.find((o) => o.value === form.subjecttype)?.label ?? '';
  if (!selectedIndicatorName.value || !valueName || !subjectLabel) {
    return '';
  }
  return `${selectedIndicatorName.value}·${valueName}（${subjectLabel}）`.slice(0, 128);
};
const onRegnameInput = () => {
  nameTouched.value = true;
};

const requiredRule = [{ required: true, message: '必填', trigger: 'blur' }];

const emptyForm = (): RegisterSaveBody => ({
  regname: '',
  indid: '',
  valuekey: '',
  subjecttype: '1',
  retaindays: 365,
  pushwindowdays: null,
  allowedusers: null,
  eventkey: null,
  valueparam: null,
  subjectparam: null,
  dateparam: null,
  note: null,
  state: '1',
  sortcode: null,
});
const form = reactive<RegisterSaveBody>(emptyForm());

//未手动改名时：选值/切主体联动自动名；valuekey 被清空（换指标）则同步清空。
//必须在 form 声明之后：watch 注册即首次执行回调，提前写会踩 const 暂时性死区
watch([() => form.valuekey, () => form.subjecttype], () => {
  if (nameTouched.value) {
    return;
  }
  form.regname = buildAutoName();
});

const allowedUsersText = computed(() => {
  if (!form.allowedusers) {
    return '';
  }
  try {
    return (JSON.parse(form.allowedusers) as string[]).join('，');
  } catch {
    return form.allowedusers;
  }
});

const eventLabel = computed(() => chosenEvent.value
  ? `${chosenEvent.value.objectTitle}·${chosenEvent.value.actionTitle}（${chosenEvent.value.object}.${chosenEvent.value.action}）`
  : '');

const dialogTitle = computed(() => {
  if (isView.value) {
    return '查看数据注册';
  }
  return isEdit.value ? '编辑数据注册' : '新建数据注册';
});

/**指标抽屉单选回调：保存展示信息并拉详情取指标值清单*/
const onIndicatorPicked = async (row: IndicatorPickRow) => {
  form.indid = row.ID;
  selectedIndicatorName.value = row.NAME;
  selectedIndicatorKey.value = row.INDKEY;
  await loadIndicatorValues(row.ID);
};

/**清除指标（仅新建态可用）：坐标段与值清单、自动名一起清空*/
const clearIndicator = () => {
  form.indid = '';
  form.valuekey = '';
  selectedIndicatorName.value = '';
  selectedIndicatorKey.value = '';
  indicatorValues.value = [];
  if (!nameTouched.value) {
    form.regname = '';
  }
};

/**按指标 ID 拉详情：值清单（仅数字/选项型可勾）+ 指标名（编辑回显时抽屉未开过也能取名）*/
const loadIndicatorValues = async (indid: string) => {
  form.valuekey = '';
  indicatorValues.value = [];
  if (!indid) {
    return;
  }
  const detail = await farm2Request.submit('api/perfindicator/' + encodeURIComponent(indid),
    RequestTypeEnum.get, loading) as { data: IndicatorDetail };
  indicatorValues.value = detail.data?.values ?? [];
  if (detail.data?.name) {
    selectedIndicatorName.value = detail.data.name;
    selectedIndicatorKey.value = detail.data.indkey ?? selectedIndicatorKey.value;
  }
  //可注册值（数字 3/选项单选 11）恰好一个时直接选中，省一次手动操作；
  //多个或零个可注册值时保持空，交给用户在单选组里手动选（编辑态随后由 row.valuekey 覆盖回显）
  const registerable = (detail.data?.values ?? []).filter((v) => REGISTERABLE_TYPES.includes(v.valuetype));
  if (!form.valuekey && registerable.length === 1) {
    form.valuekey = registerable[0].valuekey;
  }
};

const onUsersChosen = (loginnames: string[]) => {
  form.allowedusers = loginnames.length ? JSON.stringify(loginnames) : null;
};
const clearAllowedUsers = () => {
  form.allowedusers = null;
};

const onEventChosen = (ev: EventChooseResult) => {
  //防自激双保险之一（契约 §八-5）：PERF_ 前缀身份一律不可界面绑定；
  //PERF_VALUE.INJECT 专用注入仅供业务代码 emit，不经此表单配置
  if (ev.object.startsWith('PERF_')) {
    notice.byError('绩效内部生命周期事件不可绑定（PERF_VALUE.INJECT 专用注入由业务代码发起，不在此配置）');
    return;
  }
  form.eventkey = `${ev.object}.${ev.action}`;
  chosenEvent.value = ev;
  //切事件后参数规格变化，清空旧映射
  form.valueparam = null;
  form.subjectparam = null;
  form.dateparam = null;
};
const clearEvent = () => {
  form.eventkey = null;
  chosenEvent.value = null;
  form.valueparam = null;
  form.subjectparam = null;
  form.dateparam = null;
};

const initCreate = () => {
  isEdit.value = false;
  isView.value = false;
  nameTouched.value = false;
  Object.assign(form, emptyForm());
  indicatorValues.value = [];
  selectedIndicatorName.value = '';
  selectedIndicatorKey.value = '';
  chosenEvent.value = null;
};

const initEditOrView = async (id: string, view: boolean) => {
  isEdit.value = true;
  isView.value = view;
  //老名称视为已定：禁止后续指标/主体联动覆盖
  nameTouched.value = true;
  const res = await farm2Request.submit('api/perfdataregister/' + encodeURIComponent(id),
    RequestTypeEnum.get, loading) as { data: RegisterSaveBody & { eventkey?: string | null } };
  const row = res.data;
  Object.assign(form, emptyForm(), row);
  //回显指标值清单与事件规格（详情同时回填指标名/标识，编辑态无需开抽屉）
  if (row.indid) {
    await loadIndicatorValues(row.indid);
    form.valuekey = row.valuekey;
  }
  if (row.eventkey) {
    const [object, action] = row.eventkey.split('.');
    //回显必须补全事件参数元数据：否则三个映射下拉找不到旧值 option 显示空白（L4 修复，接口与事件选择器同源）
    const params = await loadEventParams(row.eventkey);
    chosenEvent.value = { object, objectTitle: object, action, actionTitle: action, params };
  }
};

/**级联目录最小结构（仅取回显所需字段，完整结构见 event_choose.vue） */
interface CascadeActionMeta { key: string; params?: EventChooseParam[] }
interface CascadeObjectMeta { key: string; actions?: CascadeActionMeta[] }
interface CascadeGroupMeta { objects?: CascadeObjectMeta[] }

/**按事件身份（对象.动作）从级联目录拉该动作的参数规格，找不到返空数组 */
const loadEventParams = (eventkey: string): Promise<EventChooseParam[]> =>
  new Promise((resolve) => {
    const [objKey, actKey] = eventkey.split('.');
    farmClientUtils.postObject('api/eventlog/cascade', {}, (list) => {
      const groups = (list ?? []) as CascadeGroupMeta[];
      for (const g of groups) {
        const obj = (g.objects ?? []).find((o) => o.key === objKey);
        const act = obj?.actions?.find((a) => a.key === actKey);
        if (act) {
          resolve(act.params ?? []);
          return;
        }
      }
      resolve([]);
    });
  });

const onSubmitForm = async () => {
  if (isView.value) {
    isOpen.value = false;
    return;
  }
  try {
    await formRef.value.validate();
  } catch {
    notice.byError('请补全必填项');
    return;
  }
  if (!form.indid || !form.valuekey || !form.subjecttype) {
    notice.byError('指标、指标值、主体类型必填');
    return;
  }
  saving.value = true;
  try {
    await saveRegister({ ...form }, isEdit.value ? editingId.value : undefined);
    notice.bySuccess(isEdit.value ? '已保存' : '已创建');
    eventBus?.emit(PageEvent.data_do_query);
    isOpen.value = false;
  } catch (e) {
    notice.byError(e instanceof Error ? e.message : String(e));
  } finally {
    saving.value = false;
  }
};

const onBeforeClose = (done: () => void) => done();

onMounted(() => {
  eventBus?.on(PageEvent.data_form_open, (paras) => {
    const p = paras as { isOpen: boolean; type: FormParam };
    if (!p.isOpen) {
      isOpen.value = false;
      return;
    }
    isOpen.value = true;
    const formId = p.type.id ?? '';
    editingId.value = formId;
    const modeKey = p.type.type.key;
    if (modeKey === getCreatType().key) {
      initCreate();
    } else if (modeKey === getUpdateType().key) {
      initEditOrView(formId, false);
    } else if (modeKey === getViewType().key) {
      initEditOrView(formId, true);
    }
  });
});
</script>

<style scoped>
.full {
  width: 100%;
}
.field-hint {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  line-height: 1.6;
  padding-left: 4px;
}
.pfd-type-tag {
  margin-left: 6px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
/*指标值单选组：选项数量随指标走，允许换行+长文字内部折行，避免选项冲出 760px 弹窗被截断*/
.pfd-opts {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 12px;
  max-width: 100%;
}
.pfd-opts :deep(.el-radio) {
  white-space: normal;
  margin-right: 0;
}
.pfd-opts :deep(.el-radio__label) {
  white-space: normal;
}
/*标签文字+说明图标同一行垂直居中（vertical-align 基线对不齐，flex 根治）*/
.pfd-label {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  white-space: nowrap;
}
/*表单标签内联说明图标（挂组件自身 DOM，scoped 可选中；间距由父级 gap 接管）*/
.pfd-label-info {
  font-size: 13px;
  color: var(--el-text-color-secondary);
  cursor: help;
}
.pfd-label-info:hover {
  color: var(--el-color-primary);
}
</style>

<!--el-tooltip 内容 teleport 到 body，scoped 选不中；非 scoped + 唯一类名限定（EP 浮层坑）-->
<style>
.pfd-tip {
  max-width: 280px;
  line-height: 1.6;
}
</style>
