<template>
  <el-drawer v-model="isOpen" class="farm2-data-form" :append-to-body="true" :with-header="false"
    size="600px" :before-close="onBeforeClose" @opened="onDrawerOpened" @closed="onDrawerClosed">
    <div class="title">{{ isCreate ? '新建' : '编辑' }}指标</div>
    <el-form ref="ruleFormRef" v-loading="loadingFlag" :model="form" label-width="auto">
      <!--①基本信息-->
      <el-form-item label="指标名称" prop="name" :rules="v.getRules(true, 0, 256)">
        <el-input v-model="form.name" maxlength="256" />
      </el-form-item>
      <el-form-item label="指标标识" prop="indkey" :rules="indkeyRules">
        <el-input v-model="form.indkey" maxlength="64" :disabled="!isCreate"
          placeholder="小写字母开头的小写字母/数字/下划线（2~64位），全局唯一锚点，创建后不可改">
          <template v-if="isCreate" #append>
            <el-button icon="MagicStick" type="primary" plain
              title="自动生成（i### 库级顺序号，撞码由后端唯一校验兜底）" @click="genKey" />
          </template>
        </el-input>
      </el-form-item>

      <!--②指标值（R23 平权：所有录入值同构，至少一个；位置紧随指标名称）-->
      <el-form-item label="指标值" required :error="valuesError">
        <div class="iv-box">
          <div v-if="values.length > 0" class="iv-list">
            <div v-for="(val, idx) in values" :key="val.valuekey" class="iv-row">
              <div class="iv-main" @click="editValue(idx)">
                <i v-if="val.isrequired === '1'" class="iv-required" title="必填">*</i>
                <span class="iv-name" :class="{ 'is-empty': !val.name.trim() }">
                  {{ val.name || '未命名（点此配置）' }}
                </span>
                <el-tag size="small" effect="plain">{{ formatValueType(val.valuetype) }}</el-tag>
                <el-tag v-if="val.isassist === '1'" size="small" effect="plain" type="info"
                  title="佐证值：仅录入留痕，不参与得分">佐证</el-tag>
                <span class="iv-key">{{ val.valuekey }}</span>
              </div>
              <div class="iv-ops">
                <el-button link size="small" :disabled="idx === 0" title="上移"
                  @click="moveValue(idx, -1)">↑</el-button>
                <el-button link size="small" :disabled="idx === values.length - 1" title="下移"
                  @click="moveValue(idx, 1)">↓</el-button>
                <el-button link type="primary" size="small" @click="editValue(idx)">编辑</el-button>
                <el-button link type="danger" size="small" @click="removeValue(idx, val)">删</el-button>
              </div>
            </div>
          </div>
          <div v-if="values.length === 0" class="iv-empty">尚未配置指标值，点「添加值」创建（至少 1 个）</div>
          <div class="iv-add-row">
            <el-button class="aux-btn" type="primary" plain icon="Plus" @click="addValue">添加值</el-button>
            <el-tooltip placement="top" effect="light">
              <template #content>
                <div style="max-width: 300px; line-height: 1.6;">数字/选项型值参与计分：单个+无公式=录入即得分（选项取档分），多个必须配公式；</div>
                <div style="max-width: 300px; line-height: 1.6;">文本/日期/附件型值仅佐证留档。</div>
              </template>
              <el-icon class="field-tip-icon"><InfoFilled /></el-icon>
            </el-tooltip>
          </div>
        </div>
      </el-form-item>

      <el-form-item label="得分公式">
        <!--2026-11-27 旧 formula_insert_win 退役：换六场景通用编辑器宿主条（LIB 纯静态闸，真编译保存口兜底）-->
        <Perf_lib_formula_editor ref="libFormulaRef" v-model="form.scoreformula"
          :own-indkey="form.indkey" :own-ind-name="form.name" :values="values" />
      </el-form-item>
      <el-form-item label="绑定目标">
        <div class="pick-field">
          <el-input v-model="targetName" readonly placeholder="不绑定目标（NONE）" />
          <el-button v-if="!lockTarget" type="primary" plain
            @click="targetChooseRef?.openWin(true)">选择</el-button>
          <el-button v-if="!lockTarget && form.targetid !== 'NONE'" link type="danger"
            @click="clearTarget">✕</el-button>
        </div>
      </el-form-item>
      <!--标签/备注 P1 已从表单收敛（字段保留，回显原样回传防误清空，需要时恢复控件即可）-->
      <el-form-item label="分类归属">
        <!--全量树多选（指标可归属多个分类，左树按此过滤）-->
        <Perfindicator_itype_pick v-model="typeIds" />
      </el-form-item>
      <!--富文本指标说明：抽屉展开动画结束后才挂载编辑器（沿用目标表单防闪做法，无版本基线）-->
      <el-form-item v-if="editorVisible" label="指标说明">
        <div class="rich-editor-box">
          <tiptap_editor ref="editorRef" app-key="PERF_INDICATOR" :app-id="form.id || 'NONE'"
            :button-keys="['BOLD', 'ITALIC', 'STRIKE', 'BLOCKQUOTE', 'H1', 'HR', 'LIST', 'LINK']" />
        </div>
      </el-form-item>
      <el-form-item v-else label="指标说明">
        <div class="rich-editor-placeholder">指标说明加载中…</div>
      </el-form-item>

      <el-form-item>
        <!--标准表单按钮区（同 demo 模板表单：提交+保留开关在左，预览/清空+取消在右；
            预览为例外只读按钮，规范 §2.5）-->
        <el-row class="farm2-form-button">
          <el-col :span="14">
            <el-button type="primary" :loading="savingFlag"
              @click="onSubmitForm(saveSubmit)">提交{{ isCreate ? '创建' : '修改' }}</el-button>
            <el-switch v-if="isCreate" v-model="isRetainForm" size="small" inactive-text="提交后保留表单" />
          </el-col>
          <el-col :span="10" class="farm2-right">
            <el-button type="info" plain @click="openPreview">预览</el-button>
            <el-button v-if="isCreate" type="warning" @click="onResetForm">清空</el-button>
            <el-button type="info" plain @click="onCancelClick">取消</el-button>
          </el-col>
        </el-row>
      </el-form-item>
    </el-form>
    <!--绑定目标选择（showRoot 不开：NONE 靠外挂 ✕ 清空）-->
    <Perftarget_choose ref="targetChooseRef" :choosehandle="targetChooseHandle" />
    <!--指标值编辑弹窗（抽屉→值弹窗两级；选项编辑内嵌，无第三级）-->
    <Perfindicator_ivalue_win ref="valueWinRef" @ok="onValueOk" />
    <!--评价人视角控件预览（F6a.1/F6b）：一个指标一行-->
    <Perfindicator_preview_win ref="previewRef" />
  </el-drawer>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//指标新建/编辑抽屉（R23 平权模型）：指标值 perf_ivalue 同构平权（随指标整体保存删旧插新）。
//两个宿主页面（指标管理页、R15 目标页绑定指标抽屉）均 ref 直调 openCreate/openEdit，
//不走 data_form_open 总线避免同页双监听。
import { computed, nextTick, reactive, ref, watch } from 'vue';
import { InfoFilled } from '@element-plus/icons-vue';
import { ElMessageBox } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataResponse } from '@/types/commons/DataResponse';
import tiptap_editor from '@/views/web_page/editor/tiptap_editor.vue';
import Perftarget_choose from '@/views/back_console/perf/perftarget/components/perftarget_choose.vue';
import Perfindicator_itype_pick from './perfindicator_itype_pick.vue';
import Perf_lib_formula_editor from '../../perfproject/designer/perf_lib_formula_editor.vue';
import Perfindicator_ivalue_win from './perfindicator_ivalue_win.vue';
import Perfindicator_preview_win from './perfindicator_preview_win.vue';
import dic, { SCORABLE_TYPES } from '../utils/dictinarys';
import { nextShortCode } from '@/views/back_console/perf/perfproject/utils/perfproject';
import v from '@/hook/farmFormValids';
import type { DataResult } from '@/types/commons/DataResult';
import type { IdResult } from '../../perfprocess/utils/perfprocess';
import type {
  IndicatorCreateOpts, IndicatorDetail, IndicatorPreviewData, IndicatorValueForm,
} from '../utils/perfindicator';

const emit = defineEmits<{
  (e: 'saved', payload?: { targetid: string; id?: string }): void;
  /**抽屉关闭（提交关闭/取消关闭/脏确认后关闭）——宿主可借此重拉鲜活数据兜底（配置抽屉 F4b）*/
  (e: 'closed'): void;
}>();

const isOpen = ref(false);
const isCreate = ref(true);
const loadingFlag = ref(false);
const savingFlag = ref(false);
/**表单校验对象（validate/clearValidate/validateField） */
const ruleFormRef = ref();
/**新建态：提交成功后是否保留表单（连录），标准表单按钮区开关 */
const isRetainForm = ref(false);
/**指标标识规则：必填+锚点格式（重名/保留词由后端兜底） */
const indkeyRules = [
  { required: true, message: '请输入指标标识', trigger: 'blur' },
  { pattern: /^[a-z][a-z0-9_]{1,63}$/, message: '小写字母开头的小写字母/数字/下划线（2~64位）', trigger: 'blur' },
];
const form = reactive({
  id: '', indkey: '', name: '', targetid: 'NONE',
  scoreformula: '',
  tags: '', content: '', note: '',
});
const typeIds = ref<string[]>([]);
/**指标值（R23：至少 1 个；数组顺序=位次） */
const values = ref<IndicatorValueForm[]>([]);
/**指标值表单项内联错误（至少一个值/值名为空），提交时置位、值变化后清除 */
const valuesError = ref('');
const lockTarget = ref(false);
const targetName = ref('');
const targetChooseRef = ref();
const valueWinRef = ref<InstanceType<typeof Perfindicator_ivalue_win>>();

const formatValueType = (t: string) => dic.formatValueType(t);

//---------------- 指标值维护（概览列表 + 弹窗编辑） ----------------
const existingKeys = () => values.value.map((x) => x.valuekey);

/**编辑行在数组中的位置（弹窗确定时区分新增/替换） */
const editIndex = ref<number | null>(null);

const addValue = () => {
  //显式置空编辑位：上一次"编辑→取消"不会回调 onValueOk，editIndex 会残留旧行号，
  //不复位会导致新值 splice 顶掉旧值定义（2026-10-25 审查 M1）
  editIndex.value = null;
  //首个值建议 key=value；其后 v### 指标内顺序号（P2-20：指标内 max+1，删除不复用=max+1 口径同 g/u）
  const suggest = values.value.length === 0 ? 'value' : nextShortCode(existingKeys(), 'v');
  valueWinRef.value?.openWin(null, { existingKeys: existingKeys(), suggestKey: suggest });
};
const editValue = (idx: number) => {
  editIndex.value = idx;
  valueWinRef.value?.openWin(values.value[idx], { existingKeys: existingKeys() });
};
const onValueOk = (val: IndicatorValueForm) => {
  if (editIndex.value != null) {
    values.value.splice(editIndex.value, 1, val);
  } else {
    values.value.push(val);
  }
  editIndex.value = null;
};
const moveValue = (index: number, delta: number) => {
  const target = index + delta;
  if (target < 0 || target >= values.value.length) return;
  const arr = values.value;
  [arr[index], arr[target]] = [arr[target], arr[index]];
};
/**删除值：被得分公式引用时先警告（L5：公式保存期不做全量解析，此处做自身引用提醒） */
const removeValue = (idx: number, val: IndicatorValueForm) => {
  const inFormula = form.scoreformula.includes('.' + val.valuekey);
  const doRemove = () => {
    values.value.splice(idx, 1);
  };
  if (inFormula) {
    ElMessageBox.confirm(`值「${val.name || val.valuekey}」正被得分公式引用，删除后引用将失效，确认删除？`,
      '引用警告', { type: 'warning', confirmButtonText: '仍要删除' })
      .then(doRemove).catch(() => { });
  } else {
    doRemove();
  }
};
//值行变化（值弹窗内编辑不经此）后：清除内联错误
watch(values, () => {
  if (values.value.length > 0) valuesError.value = '';
}, { deep: true });

//---------------- 绑定目标 ----------------
/**全量目标 map（编辑回显目标名用，按需加载一次） */
let targetMapPromise: Promise<Map<string, string>> | null = null;
const loadTargetMap = () => {
  if (!targetMapPromise) {
    targetMapPromise = farm2Request.search('api/perftarget/map', {})
      .then((result: DataResult) => {
        const rows = (result.data || []) as Array<{ ID: string; NAME: string }>;
        return new Map(rows.map((r) => [r.ID, r.NAME]));
      })
      .catch((msg: Error) => { notice.byError(msg.message); return new Map<string, string>(); });
  }
  return targetMapPromise;
};
const targetChooseHandle = (row: { ID: string; NAME: string }) => {
  form.targetid = row.ID;
  targetName.value = row.NAME;
};
const clearTarget = () => {
  form.targetid = 'NONE';
  targetName.value = '';
};

//---------------- 富文本防闪 ----------------
const editorRef = ref();
const drawerOpened = ref(false);
const editorReady = ref(false);
const editorVisible = computed(() => drawerOpened.value && editorReady.value);
const onDrawerOpened = () => { drawerOpened.value = true; };
const onDrawerClosed = () => {
  drawerOpened.value = false;
  editorReady.value = false;
  dirtySnapshot.value = '';
  emit('closed');
};

/*---------------- 脏关闭确认（值定义/选项未提交防静默丢弃，2026-10-29 真机反馈） ----------------*/
/**打开态数据快照（不含富文本 content——tiptap getHtml 与 setHtml 规范化差异会误报脏）*/
const dirtySnapshot = ref('');
const dirtyStateJson = () => JSON.stringify({
  f: { ...form }, t: [...typeIds.value], v: values.value.map((x) => ({ ...x })),
});
const captureSnapshot = () => { dirtySnapshot.value = dirtyStateJson(); };
const dirty = computed(() => isOpen.value && dirtySnapshot.value !== ''
  && dirtyStateJson() !== dirtySnapshot.value);

/**关闭前统一闸门：✕/ESC 走 before-close，取消按钮显式调用（v-model 编程置 false 不拦）*/
const onBeforeClose = (done: () => void) => {
  const close = () => { isOpen.value = false; done(); };
  if (dirty.value) {
    ElMessageBox.confirm('指标定义有未保存的修改（含指标值/选项），关闭将丢弃，确认？', '未保存',
      { type: 'warning' })
      .then(close).catch(() => {});
  } else {
    close();
  }
};
/**取消按钮入口（绕过 v-model 直关，确保与 ✕ 同走脏确认）*/
const onCancelClick = () => onBeforeClose(() => { isOpen.value = false; });
watch(editorVisible, (visible) => {
  if (visible) {
    nextTick(() => editorRef.value?.setHtml(form.content || ''));
  }
});

/**自动生成指标标识：i### 库级顺序号（P2-20；服务端 SELECT MAX 算下一号，仍可手改，
 * 撞码由后端唯一校验兜底；并发撞号概率与旧随机码同级） */
const genKey = () => {
  farm2Request.submit('api/perfindicator/nextindkey', RequestTypeEnum.get, undefined)
    .then((resp) => {
      form.indkey = ((resp as DataResponse).data as IdResult).id;
      ruleFormRef.value?.clearValidate('indkey');
    })
    .catch((msg: Error) => notice.byError(msg.message));
};

//---- 得分公式编辑器（LIB 宿主条：点条开六场景通用弹窗，静态闸 validate 供保存口调用）----
const libFormulaRef = ref<InstanceType<typeof Perf_lib_formula_editor>>();

//---------------- 打开/初始化 ----------------
const resetForm = () => {
  Object.assign(form, {
    id: '', indkey: '', name: '', targetid: 'NONE',
    scoreformula: '',
    tags: '', content: '', note: '',
  });
  typeIds.value = [];
  values.value = [];
  valuesError.value = '';
  lockTarget.value = false;
  targetName.value = '';
};

/**新建（opts：R15 目标页入口预填锁定 TARGETID；指标管理页左树选中分类时预勾归属）。
 * 不带默认值行——由用户点「添加值」显式创建（首行建议 key=value），保存前校验至少一个值 */
const openCreate = (opts?: IndicatorCreateOpts) => {
  isCreate.value = true;
  resetForm();
  if (opts?.typeIds && opts.typeIds.length > 0) {
    typeIds.value = [...opts.typeIds];
  }
  if (opts?.targetid && opts.targetid !== 'NONE') {
    form.targetid = opts.targetid;
    targetName.value = opts.targetname || '';
    lockTarget.value = !!opts.lockTarget;
    if (!opts.targetname) {
      loadTargetMap().then((m) => { targetName.value = m.get(opts.targetid!) || ''; });
    }
  }
  editorReady.value = true;
  isOpen.value = true;
  nextTick(() => ruleFormRef.value?.clearValidate());
  captureSnapshot();
};

/**编辑：GET 详情回显（小写实体 + typeIds + values） */
const openEdit = (id: string) => {
  isCreate.value = false;
  resetForm();
  editorReady.value = false;
  isOpen.value = true;
  loadingFlag.value = true;
  farm2Request.submit('api/perfindicator/' + id, RequestTypeEnum.get, loadingFlag)
    .then((resp: DataResponse) => {
      const d = resp.data as IndicatorDetail;
      Object.assign(form, {
        id: d.id ?? '', indkey: d.indkey, name: d.name,
        targetid: d.targetid || 'NONE',
        scoreformula: d.scoreformula ?? '',
        tags: d.tags ?? '', content: d.content ?? '', note: d.note ?? '',
      });
      typeIds.value = d.typeIds || [];
      values.value = (d.values || []).map((x) => ({
        valuekey: x.valuekey, name: x.name, valuetype: x.valuetype,
        minval: x.minval ?? null, maxval: x.maxval ?? null,
        scale: x.valuetype === '3' ? (x.scale ?? 2) : null, unit: x.unit ?? '',
        options: x.options ?? null, exnames: x.exnames ?? '',
        isrequired: x.isrequired ?? '0', isassist: x.isassist ?? '0', inputtip: x.inputtip ?? null,
        validlen: x.validlen ?? null,
      }));
      if (form.targetid !== 'NONE') {
        loadTargetMap().then((m) => { targetName.value = m.get(form.targetid) || ''; });
      }
      form.content = d.content ?? '';
      editorReady.value = true;
      nextTick(() => ruleFormRef.value?.clearValidate());
      captureSnapshot();
    })
    .catch((msg: Error) => notice.byError(msg.message));
};

//---------------- 保存 ----------------
/**标准提交入口：先字段级校验（红框红字），通过后才执行提交函数（同 demo 模板 onSubmitForm） */
const onSubmitForm = async (func: () => void) => {
  const valid = await ruleFormRef.value?.validate().catch(() => false);
  if (!valid) return;
  func();
};

/**提交前值与四态校验（后端同样拦截；值数量/名称错误走表单项内联红字，定位到具体必填项） */
const validateValuesBeforeSave = (): boolean => {
  if (values.value.length === 0) {
    valuesError.value = '指标至少要配置一个指标值，请点「添加值」';
    return false;
  }
  const blank = values.value.findIndex((x) => !x.name.trim());
  if (blank >= 0) {
    valuesError.value = `第 ${blank + 1} 个指标值的名称为空，请点编辑配置`;
    return false;
  }
  const scorable = values.value.filter((x) => SCORABLE_TYPES.includes(x.valuetype)).length;
  if (!form.scoreformula.trim() && scorable >= 2) {
    notice.byError('配置了多个数字/选项型值时，必须配置得分公式');
    return false;
  }
  //非空公式走 LIB 静态闸（形态/值槽/佐证/函数白名单，与后端保存口同尺子；真编译提交时后端兜底）
  if (form.scoreformula.trim()) {
    const formulaErr = libFormulaRef.value?.validate();
    if (formulaErr) {
      notice.byError(formulaErr);
      return false;
    }
  }
  return true;
};

/**清空：非标准控件多，用自有 resetForm 整体归默认（比 resetFields 覆盖更全），同步清编辑器与红字 */
const onResetForm = () => {
  resetForm();
  nextTick(() => {
    editorRef.value?.setHtml('');
    ruleFormRef.value?.clearValidate();
  });
};

const saveSubmit = () => {
  if (!validateValuesBeforeSave()) return;
  const content = editorVisible.value ? (editorRef.value?.getHtml() ?? form.content) : form.content;
  const payload = {
    id: form.id || undefined,
    indkey: form.indkey.trim(),
    name: form.name.trim(),
    targetid: form.targetid,
    scoreformula: form.scoreformula.trim() || null,
    tags: form.tags.trim() || null,
    content: content || null,
    note: form.note.trim() || null,
    typeIds: typeIds.value,
    //指标值：扩展属性按类型传空（后端同样兜底强制清空他型列）
    values: values.value.map((x) => ({
      valuekey: x.valuekey,
      name: x.name.trim(),
      valuetype: x.valuetype,
      minval: x.valuetype === '3' ? (x.minval ?? null) : null,
      maxval: x.valuetype === '3' ? (x.maxval ?? null) : null,
      scale: x.valuetype === '3' ? (x.scale ?? 2) : null,
      unit: x.valuetype === '3' ? (x.unit?.trim() || null) : null,
      options: x.valuetype === '11' ? (x.options || []) : null,
      exnames: x.valuetype === '7' ? (x.exnames?.trim() || null) : null,
      isrequired: x.isrequired,
      isassist: (x.valuetype === '3' || x.valuetype === '11') ? (x.isassist ?? '0') : '0',
      //填写提示全类型通用（与他型扩展列不同，不按类型清空）
      inputtip: x.inputtip?.trim() || null,
      validlen: (x.valuetype === '1' || x.valuetype === '2') ? (x.validlen ?? null) : null,
    })),
  };
  const req = isCreate.value
    ? farm2Request.submit('api/perfindicator', RequestTypeEnum.post, savingFlag, payload)
    : farm2Request.submit('api/perfindicator/' + form.id, RequestTypeEnum.put, savingFlag, payload);
  req.then((resp) => {
    notice.bySuccess(isCreate.value ? '创建成功' : '更新成功');
    //创建成功把新 ID 带给宿主（设计器"创建并挂接"一键到底流程用；F4a）。
    //后端 IdResult 包装（{id} 对象，非裸字符串），与 nextindkey 同取法（7116703d 契约重构漏网修复）
    emit('saved', { targetid: form.targetid,
      id: isCreate.value ? ((resp as DataResponse)?.data as IdResult | undefined)?.id : undefined });
    if (isCreate.value && isRetainForm.value) {
      //连录：窗不关、目标/分类/值定义便于复制式连建，唯 INDKEY 全局锚点必须换
      form.indkey = '';
      nextTick(() => ruleFormRef.value?.clearValidate('indkey'));
      captureSnapshot();//已保存落库，重拍快照防后续关闭误报"未保存"
    } else {
      onResetForm();
      isOpen.value = false;
    }
  }).catch((msg: Error) => notice.byError(msg.message));
};

//---------------- 控件预览 ----------------
const previewRef = ref<InstanceType<typeof Perfindicator_preview_win>>();
/**预览当前表单态（未保存也可试）；纯佐证指标/多值形态均按四态渲染 */
const openPreview = () => {
  if (!validateValuesBeforeSave()) return;
  //富文本说明取编辑器实时 HTML（与提交同口径；form.content 仅回显时同步）
  const content = editorVisible.value ? (editorRef.value?.getHtml() ?? form.content) : form.content;
  const data: IndicatorPreviewData = {
    name: form.name.trim() || '未命名指标',
    indkey: form.indkey,
    content: content ?? '',
    scoreformula: form.scoreformula,
    values: values.value.map((x) => ({
      valuekey: x.valuekey, name: x.name.trim(), valuetype: x.valuetype,
      minval: x.minval ?? null, maxval: x.maxval ?? null,
      scale: x.valuetype === '3' ? (x.scale ?? 2) : null, unit: x.unit ?? '',
      options: x.options ?? null, exnames: x.exnames ?? null,
      isrequired: x.isrequired, inputtip: x.inputtip ?? null,
      validlen: x.validlen ?? null,
    })),
  };
  previewRef.value?.openWin(data);
};

defineExpose({ openCreate, openEdit });
</script>
<style scoped>
/*辅助说明收进 info 图标（el-tooltip 悬浮展开），默认只显图标节省纵向空间。
  颜色全绩效域统一 secondary 灰（2026-10-29 真机批），hover 主色*/
.field-tip-icon {
  margin-left: 6px;
  font-size: 15px;
  color: var(--el-text-color-secondary);
  cursor: help;
}

.field-tip-icon:hover {
  color: var(--el-color-primary);
}

/*gap 容器内间距由父 gap 控制，不叠加左 margin*/
.iv-add-row .field-tip-icon {
  margin-left: 0;
}

.iv-add-row {
  display: flex;
  align-items: center;
  gap: 6px;
}

/*两个同类辅助按钮（添加值/插入函数参数）统一默认尺寸+等宽*/
.aux-btn {
  width: 152px;
}

.pick-field {
  display: flex;
  width: 100%;
  gap: 8px;
  align-items: center;
}

/*指标值概览列表（卡片行，点击整行进编辑弹窗）*/
.iv-box {
  width: 100%;
}

.iv-list {
  margin-bottom: 8px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.iv-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 6px 10px;
  background: #fff;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 4px;
}

.iv-main {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
  cursor: pointer;
  flex: 1;
}

.iv-required {
  color: var(--el-color-danger);
  font-style: normal;
  flex: none;
}

.iv-name {
  font-size: 13px;
  color: var(--el-text-color-regular);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.iv-name.is-empty {
  color: var(--el-text-color-placeholder);
}

.iv-key {
  font-family: Consolas, Monaco, monospace;
  font-size: 12px;
  color: var(--el-text-color-placeholder);
  flex: none;
}

.iv-ops {
  flex: none;
  white-space: nowrap;
}

.iv-empty {
  margin-bottom: 8px;
  padding: 10px;
  font-size: 12px;
  color: var(--el-text-color-placeholder);
  background-color: #ffffff;
  border: 1px dashed var(--el-border-color);
  border-radius: 4px;
  text-align: center;
}

.rich-editor-placeholder {
  width: 100%;
  min-height: 150px;
  border: 1px dashed var(--el-border-color);
  border-radius: 4px;
  background: #fff;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
}

/*富文本编辑区白底盒子（与抽屉表单灰底区分；编辑器内容区本身透明透底。同目标表单 .rich-editor-box）*/
.rich-editor-box {
  width: 100%;
  background-color: #ffffff;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 4px;
}
</style>
