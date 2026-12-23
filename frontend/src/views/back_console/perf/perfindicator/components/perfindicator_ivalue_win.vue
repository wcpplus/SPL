<template>
  <!--指标值编辑弹窗（R23：抽屉内值概览列表点"添加/编辑"打开；表单窗防误关，规范 §2.5）-->
  <el-dialog v-model="isOpen" :title="isNew ? '新建指标值' : '编辑指标值'" width="640px" append-to-body
    :close-on-click-modal="false" style="background-color: var(--el-skc-theme-body-back-c);">
    <el-form ref="ruleFormRef" :model="form" label-width="92px">
      <el-form-item label="值名称" required>
        <el-input v-model="form.name" maxlength="128" placeholder="如：季度新签额 / 客户满意度档 / 完成证据" />
      </el-form-item>
      <el-form-item label="值标识" required>
        <el-input v-model="form.valuekey" maxlength="64" :disabled="!isNew"
          placeholder="小写字母开头的小写字母/数字/下划线（2~64位）">
          <template v-if="isNew" #append>
            <el-button icon="MagicStick" type="primary" plain title="随机生成 val_+8位" @click="genKey" />
          </template>
        </el-input>
        <div v-if="isNew" class="v-tip">公式第五段锚点，保存后锁定；单值指标建议用 value</div>
      </el-form-item>
      <el-form-item label="值类型" required>
        <el-select v-model="form.valuetype" style="width: 220px" :disabled="!isNew"
          @change="onTypeChange">
          <el-option v-for="o in VALUE_TYPE_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
        </el-select>
        <span v-if="!isNew" class="v-tip" style="margin-left: 8px;">类型保存后不可改（避免扩展属性与公式引用错位）</span>
      </el-form-item>
      <el-form-item label="是否必填">
        <el-switch v-model="form.isrequired" active-value="1" inactive-value="0" />
        <span class="v-tip">评价录入时必填（作用域按评价任务类型，P4 定义）</span>
      </el-form-item>
      <el-form-item v-if="form.valuetype === '3' || form.valuetype === '11'" label="佐证值">
        <el-switch v-model="form.isassist" active-value="1" inactive-value="0" />
        <span class="v-tip">开=仅录入留痕、不参与得分（不占"多计分值须配公式"名额、公式不得引用、漏填不判异常样本）；方案校验不再提醒"未出现在得分公式"</span>
      </el-form-item>
      <el-form-item label="填写提示">
        <el-input v-model="form.inputtip" type="textarea" :rows="2" maxlength="200" show-word-limit
          placeholder="评价人录入该值时，显示在输入控件下方的口径/填写说明（纯文本，200 字内，留空不显示）" />
      </el-form-item>

      <!--数字型：小数位数+取值区间+单位-->
      <template v-if="form.valuetype === '3'">
        <el-form-item label="小数位数">
          <el-input-number v-model="form.scale" :min="0" :max="6" :step="1" :precision="0"
            controls-position="right" style="width: 150px" />
          <span class="v-tip" style="margin-left: 8px">0=整数（如人数、件数），默认 2 位（如比率、金额）</span>
        </el-form-item>
        <el-form-item label="取值区间">
          <el-input-number v-model="form.minval" :precision="numScale" :step="numStep" controls-position="right"
            placeholder="下限" style="width: 150px" />
          <span style="margin: 0 8px">~</span>
          <el-input-number v-model="form.maxval" :precision="numScale" :step="numStep" controls-position="right"
            placeholder="上限" style="width: 150px" />
          <span class="v-tip" style="margin-left: 8px">留空=不限</span>
        </el-form-item>
        <el-form-item label="计量单位">
          <el-input v-model="form.unit" maxlength="32" style="width: 200px" placeholder="如 %、万元、天" />
        </el-form-item>
      </template>

      <!--选项型：选项清单+默认档分（档分挂接时可覆盖）-->
      <template v-else-if="form.valuetype === '11'">
        <el-form-item label="选项清单">
          <div class="opt-box">
            <div class="opt-bar">
              <!--必须带括号空参调用：裸引用会把 PointerEvent 当 label 传入，显示名变 [object PointerEvent]（2026-10-29 真机实踩）-->
              <el-button type="primary" plain size="small" icon="Plus" @click="addOption()">添加选项</el-button>
              <el-button plain size="small" @click="fillTemplate('grade')">填充 优/良/中/差</el-button>
              <el-button plain size="small" @click="fillTemplate('yesno')">填充 是/否</el-button>
              <span class="v-tip">至少 2 项；默认档分可空（挂接考核项目时可覆盖）</span>
            </div>
            <div class="opt-head">
              <span class="opt-col-label">显示名</span>
              <span class="opt-col-value">存值（自动）</span>
              <span class="opt-col-score">默认档分</span>
              <span class="opt-col-op"></span>
            </div>
            <div v-for="(o, idx) in form.options" :key="o.value" class="opt-row">
              <el-input v-model="o.label" maxlength="32" placeholder="选项显示名" class="opt-col-label" />
              <span class="opt-col-value opt-code">{{ o.value }}</span>
              <el-input-number v-model="o.score" :precision="2" :step="1" controls-position="right"
                placeholder="可空" class="opt-col-score" />
              <el-button class="opt-col-op" link type="danger" size="small"
                @click="form.options!.splice(idx, 1)">删</el-button>
            </div>
          </div>
        </el-form-item>
      </template>

      <!--文本族：长度上限-->
      <template v-else-if="isTextLike">
        <el-form-item label="长度上限">
          <el-input-number v-model="form.validlen" :min="1" :step="50" controls-position="right"
            placeholder="不限制" style="width: 180px" />
          <span class="v-tip" style="margin-left: 8px">留空=不限制</span>
        </el-form-item>
      </template>

      <!--附件型：扩展名白名单勾选（子集于全局白名单 farm2.config.file.exnames）-->
      <template v-else-if="form.valuetype === '7'">
        <el-form-item label="允许类型">
          <div class="ext-box">
            <el-checkbox-group v-if="globalExts.length > 0" v-model="pickedExts">
              <el-checkbox v-for="ext in globalExts" :key="ext" :value="ext">{{ ext }}</el-checkbox>
            </el-checkbox-group>
            <div v-else class="v-tip">系统未配置全局附件白名单（farm2.config.file.exnames），将不限制类型</div>
            <div class="v-tip">不勾选=沿用全局白名单全部类型</div>
          </div>
        </el-form-item>
      </template>
    </el-form>
    <template #footer>
      <el-button type="primary" @click="onOk">确 定</el-button>
      <el-button @click="isOpen = false">取 消</el-button>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//指标值编辑（R23 平权模型）：抽屉概览列表点添加/编辑打开本弹窗，确定后由父组件写入 values 数组。
//类型保存后锁定（防扩展属性/公式引用错位）；选项 value=opt_+8位短码自动生成且只读。
import { computed, reactive, ref } from 'vue';
import farmUuidUtils from '@/hook/farmUuidUtils';
import { nextShortCode } from '@/views/back_console/perf/perfproject/utils/perfproject';
import farmConfig from '@/hook/farmConfig';
import notice from '@/components/msg/FarmNotice';
import { VALUE_TYPE_OPTIONS, TEXT_LIKE_TYPES } from '../utils/dictinarys';
import type { IndicatorValueForm } from '../utils/perfindicator';

const emit = defineEmits<{ (e: 'ok', value: IndicatorValueForm): void }>();

const isOpen = ref(false);
const isNew = ref(true);
const ruleFormRef = ref();
/**编辑态原 key（重复校验排除自身用） */
const originalKey = ref('');
/**同指标已占用的值 key（小写） */
const existingKeys = ref<string[]>([]);

const emptyForm = (): IndicatorValueForm => ({
  valuekey: '', name: '', valuetype: '3',
  minval: null, maxval: null, scale: 2, unit: '',
  options: null, exnames: '', isrequired: '0', isassist: '0', inputtip: null, validlen: null,
});
const form = reactive<IndicatorValueForm>(emptyForm());
const isTextLike = computed(() => TEXT_LIKE_TYPES.includes(form.valuetype));
/**数字型有效小数位数（空按默认 2） */
const numScale = computed(() => form.scale ?? 2);
/**区间控件步进：整数 1，小数 10^-scale */
const numStep = computed(() => {
  const s = numScale.value;
  return s === 0 ? 1 : Number(Math.pow(10, -s).toFixed(6));
});

/**值标识自动生成：v### 指标内顺序号（P2-20：指标内 max+1；删除不复用=max+1 口径同 g/u） */
const genKey = () => {
  form.valuekey = nextShortCode(existingKeys.value, 'v');
};
/**选项存值：opt_+8 位小写短码（稳定锚点，label 改名不动码） */
const genOptionValue = () => 'opt_' + farmUuidUtils.getUUIDMin().substring(0, 8);
const addOption = (label: string = '', score: number | null = null): void => {
  if (!form.options) form.options = [];
  form.options.push({ label, value: genOptionValue(), score });
};

/**快捷模板（覆盖现有选项）：优良中差 100/80/60/0；是/否 100/0 */
const fillTemplate = (tpl: 'grade' | 'yesno') => {
  const defs = tpl === 'grade'
    ? [['优', 100], ['良', 80], ['中', 60], ['差', 0]]
    : [['是', 100], ['否', 0]];
  form.options = defs.map(([label, score]) => ({
    label: label as string, value: genOptionValue(), score: score as number,
  }));
};

/**切类型：清掉他型扩展属性（与后端按类型强制清空同口径，防残留入库） */
const onTypeChange = () => {
  form.minval = null;
  form.maxval = null;
  form.scale = form.valuetype === '3' ? 2 : null;
  form.unit = '';
  form.options = null;
  form.exnames = '';
  form.validlen = null;
  if (form.valuetype === '11') {
    addOption();
    addOption();
  }
  if (form.valuetype === '7') {
    syncPickedExts();
  }
};

//---------------- 附件白名单（全局参数子集勾选，蓝本=formdefine field_edit） ----------------
const globalExts = ref<string[]>([]);
const pickedExts = ref<string[]>([]);
let extsLoaded = false;
const loadGlobalExts = () => {
  if (extsLoaded) return;
  extsLoaded = true;
  farmConfig.loadParaByPromise('farm2.config.file.exnames').then((val) => {
    globalExts.value = String(val ?? '').split(',').map((s) => s.trim()).filter(Boolean);
    syncPickedExts();
  });
};
const syncPickedExts = () => {
  pickedExts.value = (form.exnames || '').split(',').map((s) => s.trim())
    .filter((e) => !!e && globalExts.value.includes(e));
};

//---------------- 打开/确定 ----------------
/**
 * @param value  null=新建；否则编辑副本
 * @param opts   existingKeys 同指标已占用 key（小写）；suggestKey 新建时建议 key
 */
const openWin = (
  value: IndicatorValueForm | null,
  opts: { existingKeys: string[]; suggestKey?: string },
) => {
  existingKeys.value = opts.existingKeys.map((k) => k.toLowerCase());
  Object.assign(form, emptyForm());
  if (value) {
    isNew.value = false;
    originalKey.value = value.valuekey;
    Object.assign(form, JSON.parse(JSON.stringify(value)));
    form.options = (value.options || []).map((o) => ({ ...o }));
    //历史数字值未配小数位数时按默认 2 展示（保存即补齐）
    if (form.valuetype === '3' && form.scale == null) form.scale = 2;
  } else {
    isNew.value = true;
    originalKey.value = '';
    form.valuekey = opts.suggestKey || '';
  }
  pickedExts.value = [];
  isOpen.value = true;
  loadGlobalExts();
  if (form.valuetype === '7') syncPickedExts();
};

const onOk = () => {
  const name = form.name.trim();
  if (!name) {
    notice.byError('值名称不能为空');
    return;
  }
  const key = form.valuekey.trim();
  if (!/^[a-z][a-z0-9_]{1,63}$/.test(key)) {
    notice.byError('值标识须为小写字母开头的小写字母/数字/下划线（2~64位）');
    return;
  }
  const clash = existingKeys.value
    .some((k) => k === key.toLowerCase() && k !== originalKey.value.toLowerCase());
  if (clash) {
    notice.byError('值标识在同一指标内重复：' + key);
    return;
  }
  if (form.valuetype === '3'
    && form.minval != null && form.maxval != null && form.minval > form.maxval) {
    notice.byError('数值下限不能大于上限');
    return;
  }
  if (form.valuetype === '11') {
    const opts = form.options || [];
    const labels = opts.map((o) => o.label.trim());
    if (opts.length < 2) {
      notice.byError('选项型值至少配置 2 个选项');
      return;
    }
    if (labels.some((l) => !l)) {
      notice.byError('选项显示名不能为空');
      return;
    }
    if (new Set(labels).size !== labels.length) {
      notice.byError('选项显示名重复');
      return;
    }
  }
  const result: IndicatorValueForm = {
    valuekey: key,
    name,
    valuetype: form.valuetype,
    isrequired: form.isrequired,
    isassist: form.isassist,
    inputtip: form.inputtip?.trim() || null,
    minval: null, maxval: null, scale: null, unit: null,
    options: null, exnames: null, validlen: null,
  };
  if (form.valuetype === '3') {
    result.minval = form.minval ?? null;
    result.maxval = form.maxval ?? null;
    result.scale = form.scale ?? 2;
    result.unit = form.unit?.trim() || null;
  } else if (form.valuetype === '11') {
    result.options = (form.options || []).map((o) => ({
      label: o.label.trim(), value: o.value, score: o.score ?? null,
    }));
  } else if (TEXT_LIKE_TYPES.includes(form.valuetype)) {
    result.validlen = form.validlen ?? null;
  } else if (form.valuetype === '7') {
    result.exnames = pickedExts.value.join(',') || null;
  }
  emit('ok', result);
  isOpen.value = false;
};

defineExpose({ openWin });
</script>
<style scoped>
.v-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.opt-box {
  width: 100%;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 4px;
  padding: 10px;
  background: #fff;
}

.opt-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
  flex-wrap: wrap;
}

.opt-head,
.opt-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.opt-head {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin-bottom: 6px;
}

.opt-row {
  margin-bottom: 8px;
}

.opt-col-label {
  flex: 1 1 0;
  min-width: 0;
}

.opt-col-value {
  flex: none;
  width: 116px;
}

.opt-code {
  font-family: Consolas, Monaco, monospace;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.opt-col-score {
  flex: none;
  width: 120px;
}

.opt-col-op {
  flex: none;
  width: 40px;
}

.ext-box {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 6px;
}
</style>
