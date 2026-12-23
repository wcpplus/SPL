<template>
  <el-dialog :model-value="open" title="字段属性" width="520px" append-to-body
    style="background-color: var(--el-skc-theme-body-back-c);"
    @update:model-value="(v: boolean) => emit('update:open', v)">
    <el-form :model="form" label-width="108px">
      <el-form-item label="字段名称" required>
        <el-input v-model="form.name" maxlength="32" />
      </el-form-item>

      <el-form-item label="字段类型" required>
        <el-tree-select v-model="form.fieldtype" :data="fieldTypeTree" node-key="value"
          :props="treeSelectProps" :default-expanded-keys="typeGroupKeys"
          :render-after-expand="false" style="width: 100%"
          placeholder="选择字段类型" />
        <div class="reg-tip" v-if="inDetail">明细分组内字段即表格列，不支持附件/人员/岗位/机构选择/用户详情类型</div>
      </el-form-item>

      <!--绑定字典（字典单选/多选）：紧跟类型-->
      <el-form-item v-if="isDic" required>
        <template #label>
          <span class="dic-label">绑定字典
            <el-popover placement="right" width="300" trigger="click">
              <template #reference>
                <el-icon class="label-help"><QuestionFilled /></el-icon>
              </template>
              <div class="dic-help">
                <p><b>作用</b>：为字典单选/多选字段提供可选项来源。</p>
                <p><b>绑定什么</b>：选择一个「字典实体」，它下面维护的字典项即为表单中的可选值。</p>
                <p><b>去哪维护</b>：系统管理 → 数据字典。先创建字典实体、再在其下维护字典项，回到此处即可选择。</p>
                <p><b>存储方式</b>：档案值存的是字典项标识，之后调整字典项名称不影响已保存的数据。</p>
              </div>
            </el-popover>
          </span>
        </template>
        <el-select v-model="form.dicid" filterable style="width: 100%" placeholder="选择字典实体">
          <el-option v-for="d in dicEntities" :key="d.keyid" :label="d.name" :value="d.keyid" />
        </el-select>
      </el-form-item>

      <!--内置选项（选项单选/多选）：选项直接配在字段上，免建字典实体-->
      <el-form-item v-if="isOption" required>
        <template #label>
          <span class="dic-label">选项清单
            <el-popover placement="right" width="300" trigger="click">
              <template #reference>
                <el-icon class="label-help"><QuestionFilled /></el-icon>
              </template>
              <div class="dic-help">
                <p><b>显示名</b>：表单中展示的文字（如 男）。</p>
                <p><b>存值</b>：实际存储与判断用的值（条件表达式/API 对接），默认同显示名。</p>
                <p>固定少量选项直接在此配置；跨表单共享的选项集（部门、职级等）建议用字典单选/多选统一维护。</p>
              </div>
            </el-popover>
          </span>
        </template>
        <div class="opt-edit">
          <div v-for="(o, idx) in optionRows" :key="idx" class="opt-row">
            <el-input v-model="o.label" placeholder="显示名（如 男）" maxlength="32"
              class="opt-label" @input="mirrorOptionValue(idx)" />
            <span class="opt-eq">=</span>
            <el-input v-model="o.value" placeholder="存值（默认同显示名）" maxlength="32"
              class="opt-value" />
            <el-button link type="danger" icon="Delete"
              :disabled="optionRows.length <= 1" @click="removeOptionRow(idx)" />
          </div>
        </div>
        <el-button size="small" type="primary" plain icon="Plus" class="opt-add"
          @click="addOptionRow">添加选项</el-button>
        <div class="reg-tip">多选的值为逗号分隔存值；选项即值来源，无需绑定字典</div>
      </el-form-item>

      <!--附件类型限制（仅附件）：从全局白名单勾选子集；不勾=沿用全局白名单-->
      <el-form-item v-if="isFile" label="允许的类型">
        <el-checkbox-group v-model="pickedExnames" class="exname-group">
          <el-checkbox v-for="ex in globalExnames" :key="ex" :value="ex">.{{ ex }}</el-checkbox>
        </el-checkbox-group>
        <div class="reg-tip">
          不勾选允许全局白名单内全部类型；
          勾选则仅允许所选类型
        </div>
      </el-form-item>

      <!--静态文本专属：展示内容（支持 {变量key} 占位符，运行时按上下文插值）-->
      <el-form-item v-if="isStatic" label="展示内容" required>
        <el-input v-model="form.content" type="textarea" :autosize="{ minRows: 2, maxRows: 6 }"
          maxlength="1024" show-word-limit
          placeholder="纯展示文字，可插入 {变量key} 占位符，如：请确认 {sys.starterName} 的申请" />
      </el-form-item>

      <!--布局跨度（明细列宽自适应、静态整行，不显示此项）；上提至类型区下方-->
      <el-form-item v-if="!inDetail && !isStatic" label="布局跨度">
        <el-radio-group v-model="form.span" @change="onSpanManual">
          <el-radio :value="1">占一列</el-radio>
          <el-radio :value="2">跨两列</el-radio>
        </el-radio-group>
      </el-form-item>

      <!--必填/只读同一行（静态/用户详情无输入隐藏；只读态下必填无意义仅显示只读）；说明收进 label 问号弹窗-->
      <el-form-item v-if="!isStatic && !isUserDetail">
        <template #label>
          <span class="dic-label">只读/必填
            <el-popover placement="right" width="280" trigger="click">
              <template #reference>
                <el-icon class="label-help"><QuestionFilled /></el-icon>
              </template>
              <div class="dic-help">
                <p><b>只读</b>：渲染为纯文本，用户不能修改{{ groupReadonly ? '；当前所属分组已设为只读，字段强制只读且不可改回' : '' }}。</p>
                <p><b>必填</b>：提交时校验非空，仅可编辑字段有效。</p>
              </div>
            </el-popover>
          </span>
        </template>
        <div class="switch-row">
          <el-switch v-model="readonlyBool" :disabled="groupReadonly" />
          <span class="switch-label">只读</span>
           <el-switch v-if="!isReadonlyNow" v-model="requiredBool" />
          <span v-if="!isReadonlyNow" class="switch-label">必填</span>
        </div>
      </el-form-item>

      <!--数据设置（低频，默认收起；已有值时自动展开）：流程变量绑定 + 字段标识；
          无任何可配置项时（静态/只读且非流程表单）整体隐藏-->
      <el-collapse v-if="(varBinding && !isStatic) || !fieldkeyHidden" v-model="dataOpen"
        class="adv-collapse">
        <el-collapse-item name="data">
          <template #title>
            <span class="adv-title">数据设置（绑定 / 标识）</span>
          </template>
          <!--关联变量（值去向；只读回显时=显示值来源）：仅流程内联表单、非静态-->
          <el-form-item v-if="varBinding && !isStatic" label="绑定变量到" class="bind-item">
            <el-tag v-if="form.fieldbinds?.bind" closable size="small" :title="form.fieldbinds.bind"
              @close="clearVarBind('bind')">{{ form.fieldbinds.bind }}</el-tag>
            <el-button size="small" type="primary" plain @click="openVarChoose('bind')">
              {{ form.fieldbinds?.bind ? '重选' : (isReadonlyNow ? '选择显示来源' : '选择变量') }}
            </el-button>
            <div class="reg-tip" v-if="isUserDetail">绑定一个值为用户登录名的变量；表单中显示"查看用户详情"按钮</div>
          </el-form-item>
          <!--默认值来源（只读回显/用户详情无默认值概念，隐藏）-->
          <el-form-item v-if="varBinding && !isStatic && !isReadonlyNow && !isUserDetail"
            label="默认值来源" class="bind-item">
            <el-tag v-if="form.fieldbinds?.default" closable size="small" :title="form.fieldbinds.default"
              @close="clearVarBind('default')">{{ form.fieldbinds.default }}</el-tag>
            <el-button size="small" type="primary" plain @click="openVarChoose('default')">
              {{ form.fieldbinds?.default ? '重选' : '选择变量' }}</el-button>
          </el-form-item>
          <!--字段标识：仅"可编辑 + 非只读 + 未绑值去向"时需要设计者关注（新建可改/已有只读）；
              静态、只读、已绑定 → 隐藏，系统自动分配 f###-->
          <el-form-item v-if="!fieldkeyHidden" label="字段标识">
            <div class="key-input-row">
              <el-input v-model="form.fieldkey" :disabled="!isNewField" maxlength="32"
                placeholder="留空自动分配（如 f001）；小写字母开头，字母/数字/下划线" />
              <el-button v-if="isNewField" type="primary" plain title="按字段名称自动生成"
                @click="genKey">自动</el-button>
            </div>
            <div class="reg-tip" v-if="isNewField">值数据按标识关联，发布后不可修改；用于 API/工作流对接</div>
          </el-form-item>
        </el-collapse-item>
      </el-collapse>

      <!--更多设置（低频，默认收起；已有值时自动展开）：最大长度 + 校验正则，单行/多行文本/登录名均可-->
      <el-collapse v-if="['1', '2', '16'].includes(form.fieldtype)" v-model="advOpen" class="adv-collapse">
        <el-collapse-item name="adv">
          <template #title>
            <span class="adv-title">更多设置（长度 / 正则）</span>
          </template>
          <el-form-item label="最大长度">
            <el-input-number v-model="form.validlen" :min="1" :max="2048" />
          </el-form-item>
          <el-form-item label="校验正则" class="reg-form-item">
            <el-input v-model="form.validreg" placeholder="可选" />
          </el-form-item>
          <!--快捷填入：通栏面板（不占标签列缩进），胶囊按钮 hover 显正则原文-->
          <div class="reg-panel">
            <div v-for="g in REGEX_GROUPS" :key="g.label" class="reg-group">
              <span class="reg-group-label">{{ g.label }}</span>
              <span v-for="r in g.items" :key="r.label" class="reg-chip" :title="r.pattern"
                @click="form.validreg = r.pattern">{{ r.label }}</span>
            </div>
          </div>
        </el-collapse-item>
      </el-collapse>
    </el-form>
    <template #footer>
      <el-button @click="emit('update:open', false)">取消</el-button>
      <el-button type="primary" @click="confirm">确定</el-button>
    </template>

    <!--流程变量树选择器（varBinding 门控时出现）-->
    <Flow_var_choose v-if="varBinding" ref="varChooseRef" :defineid="varBinding.defineid"
      :livenodes="varBinding.livenodes" :choosehandle="onVarChosen" />
  </el-dialog>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//字段属性编辑：名称/类型/字典/只读/数据绑定/必填/标识/布局，长度·正则收进折叠区
import { computed, reactive, ref, watch } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import farmConfig from '@/hook/farmConfig';
import notice from '@/components/msg/FarmNotice';
import type { DataResult } from '@/types/commons/DataResult';
import Flow_var_choose from '@/components/datas/flow_var_choose.vue';

interface FieldBinds { bind?: string; default?: string; }
interface FieldModel {
  fieldkey: string; name: string; fieldtype: string; isrequired: string; readonly?: string;
  span: number; dicid: string; validreg: string; validlen: number | null; content?: string;
  /**内置选项清单 JSON [{label,value}]（fieldtype=11/12） */
  options?: string;
  /**附件字段（fieldtype=7）允许的扩展名，逗号分隔；空=沿用全局白名单 */
  exnames?: string;
  isNew?: boolean;
  /**流程内联表单专属：绑定变量/默认值绑定（随字段对象携带，最终存 flow_node.PARAS.fieldBinds） */
  fieldbinds?: FieldBinds;
}

const props = defineProps({
  open: { type: Boolean, default: false },
  field: { type: Object as () => FieldModel, required: true },
  /**创建会话（父组件 createGIdx 非空）：智能跨度只认这个——不能看 field.isNew，
   * 该标记会随 saved 回写泄漏到树上，再次编辑时仍为 true 会把已保存的跨度踩回类型默认值 */
  createMode: { type: Boolean, default: false },
  /**流程设计上下文（流程定义 ID + 可选画布实时节点提供者）；传了才显示数据绑定 */
  varBinding: {
    type: Object as () => { defineid: string; livenodes?: (() => unknown[]) | null } | null,
    default: null,
  },
  /**明细分组内字段：禁附件类型、隐藏布局跨度（列宽表格自适应） */
  inDetail: { type: Boolean, default: false },
  /**所属分组已只读：只读强制且不可改回 */
  groupReadonly: { type: Boolean, default: false },
  /**新字段需变量绑定时，分配下一个稳定内部键 f###（由页面按当前表单计算，避免绑定挂临时键） */
  nextFieldKeyHandle: {
    type: Function as unknown as () => (() => string) | null, default: null,
  },
});
const emit = defineEmits(['update:open', 'saved']);

/**字段类型树（分组节点不可选；业务选择类随业务域扩展持续增加） */
interface FieldTypeNode {
  value?: string;
  label: string;
  disabled?: boolean;
  children?: FieldTypeNode[];
}
const FIELD_TYPE_TREE: FieldTypeNode[] = [
  { value: '__g_base', label: '基础类型', children: [
    { value: '1', label: '单行文本' },
    { value: '2', label: '多行文本' },
    { value: '3', label: '数字' },
    { value: '4', label: '日期' },
    { value: '14', label: '时间（时分秒）' },
    { value: '11', label: '选项单选' },
    { value: '12', label: '选项多选' },
    { value: '8', label: '静态文本（纯展示）' },
  ]},
  { value: '__g_dic', label: '字典', children: [
    { value: '5', label: '字典单选' },
    { value: '6', label: '字典多选' },
  ]},
  { value: '__g_file', label: '附件', children: [
    { value: '7', label: '附件' },
  ]},
  { value: '__g_biz', label: '业务选择', children: [
    { value: '9', label: '人员选择' },
    { value: '10', label: '岗位选择' },
    { value: '15', label: '组织机构选择' },
  ]},
  { value: '__g_profile', label: '档案字段', children: [
    { value: '17', label: '身份证号（18位校验）' },
    { value: '18', label: '性别（男/女标准选项）' },
    { value: '19', label: '学历（标准学历选项）' },
    { value: '20', label: '生日（日期，驱动生日提醒）' },
    { value: '21', label: '籍贯（省级标准选项）' },
  ]},
  { value: '__g_system', label: '系统字段', children: [
    { value: '16', label: '登录名（仅流程表单提交时自动验重）' },
  ]},
  { value: '__g_display', label: '展示组件', children: [
    { value: '13', label: '用户详情' },
  ]},
];
/**明细分组内禁用的类型（行内文件/弹窗选择器无法按表格列索引，后端保存同样拦截） */
const DETAIL_DISABLED_TYPES = ['7', '9', '10', '13', '15', '16'];
/**默认整行宽的类型（新字段智能默认跨两列） */
const FULLWIDTH_TYPES = ['2', '6', '7', '8'];
const treeSelectProps = { label: 'label', children: 'children', disabled: 'disabled' };
const typeGroupKeys = FIELD_TYPE_TREE.map(g => g.value);

/**分组节点恒不可选；明细分组内不支持的叶子节点一并置灰（深拷贝避免污染常量树） */
const fieldTypeTree = computed<FieldTypeNode[]>(() =>
  FIELD_TYPE_TREE.map(g => ({
    value: g.value,
    label: g.label,
    disabled: true,
    children: g.children!.map(leaf => ({
      value: leaf.value,
      label: leaf.label,
      disabled: props.inDetail && DETAIL_DISABLED_TYPES.includes(leaf.value!),
    })),
  })));

/**
 * 校验正则快捷填入预置：全部是字符组合/格式类通用规则（无业务含义），
 * 一律带 ^$ 锚点（前端 new RegExp().test() 与后端 Pattern.matches() 全串匹配口径一致）。
 */
const REGEX_GROUPS: { label: string; items: { label: string; pattern: string }[] }[] = [
  {
    label: '通用', items: [
      { label: '纯数字', pattern: '^\\d+$' },
      { label: '纯字母', pattern: '^[a-zA-Z]+$' },
      { label: '纯小写字母', pattern: '^[a-z]+$' },
      { label: '字母或数字', pattern: '^[a-zA-Z0-9]+$' },
      { label: '字母数字下划线', pattern: '^\\w+$' },
      { label: '字母开头+数字下划线', pattern: '^[a-zA-Z][a-zA-Z0-9_]*$' },
      { label: '小写开头+数字下划线', pattern: '^[a-z][a-z0-9_]*$' },
      { label: '整数（可负）', pattern: '^-?\\d+$' },
      { label: '小数（可负）', pattern: '^-?\\d+(\\.\\d+)?$' },
      { label: '不含空格', pattern: '^\\S+$' },
      { label: '纯汉字', pattern: '^[一-龥]+$' },
      { label: '中英数字下划线', pattern: '^[\\w一-龥]+$' },
    ],
  },
  {
    label: '联络', items: [
      { label: '手机号', pattern: '^1[3-9]\\d{9}$' },
      { label: '邮箱', pattern: '^[\\w.+-]+@[\\w-]+\\.[\\w.-]+$' },
    ],
  },
];

const form = reactive<FieldModel>({
  fieldkey: '', name: '', fieldtype: '1', isrequired: '0', readonly: '0',
  span: 1, dicid: '', validreg: '', validlen: null, content: '', fieldbinds: {},
});

const isDic = computed(() => form.fieldtype === '5' || form.fieldtype === '6');
const isStatic = computed(() => form.fieldtype === '8');
/**用户详情按钮字段：无值、仅绑变量，隐藏只读/必填/默认值 */
const isUserDetail = computed(() => form.fieldtype === '13');
/**内置选项类（11 单选/12 多选）：选项清单编辑 */
const isOption = computed(() => form.fieldtype === '11' || form.fieldtype === '12');
/**附件字段：扩展名白名单勾选 */
const isFile = computed(() => form.fieldtype === '7');

/**全局附件扩展名白名单（farm2.config.file.exnames），勾选只能是其子集 */
const globalExnames = ref<string[]>([]);
/**字段当前勾选的扩展名（空数组=不限制，沿用全局白名单） */
const pickedExnames = ref<string[]>([]);
const loadGlobalExnames = () => {
  farmConfig.loadParaByPromise('farm2.config.file.exnames').then(val => {
    globalExnames.value = String(val ?? '').split(',').map(s => s.trim())
      .filter(s => !!s);
    //丢弃配置中已不在全局白名单的历史勾选（防参数收缩后残留）
    pickedExnames.value = pickedExnames.value.filter(ex => globalExnames.value.includes(ex));
  });
};
/**按 form.exnames 装载勾选集合（打开弹窗/切到附件类型时同一口径）*/
const syncPickedExnames = () => {
  pickedExnames.value = (form.exnames || '').split(',').map(s => s.trim())
    .filter(Boolean);
};

//---------------- 内置选项行编辑 ----------------
interface OptionRow { label: string; value: string }
const optionRows = ref<OptionRow[]>([{ label: '', value: '' }]);
/**显示名输入联动：存值为空时跟随显示名（用户填过存值则独立，不覆盖） */
const mirrorOptionValue = (idx: number) => {
  const row = optionRows.value[idx];
  if (row && !row.value) {
    row.value = row.label;
  }
};
const addOptionRow = () => optionRows.value.push({ label: '', value: '' });
const removeOptionRow = (idx: number) => optionRows.value.splice(idx, 1);
/**打开/切类型时从 form.options 装载行（空给一行待填） */
const loadOptionRows = () => {
  let rows: OptionRow[] = [];
  try {
    const parsed = JSON.parse(form.options || '[]') as OptionRow[];
    if (Array.isArray(parsed)) {
      rows = parsed.map(o => ({ label: o.label || '', value: o.value || '' }));
    }
  } catch { /*配置异常按空处理，保存时校验兜底*/ }
  optionRows.value = rows.length ? rows : [{ label: '', value: '' }];
};
/**有效行（label/value 均非空）序列化回 form.options */
const serializeOptions = () => {
  const rows = optionRows.value.filter(o => o.label.trim() || o.value.trim());
  form.options = rows.length ? JSON.stringify(rows) : '';
};
/**新建字段（page 端 addField 打 isNew 标记）：允许自定义标识 */
const isNewField = computed(() => !!props.field?.isNew);
/**当前是否只读态（字段自身只读或所属分组只读） */
const isReadonlyNow = computed(() => props.groupReadonly || form.readonly === '1');

/**字段标识是否对设计者隐藏：静态 / 只读 / 已绑值去向 → 系统自动分配，无需手填 */
const fieldkeyHidden = computed(() => {
  if (isStatic.value) return true;
  if (isReadonlyNow.value) return true;
  if (form.fieldbinds?.bind) return true;
  return false;
});

const readonlyBool = computed({
  get: () => form.readonly === '1',
  set: (v: boolean) => { form.readonly = v ? '1' : '0'; },
});
const requiredBool = computed({
  get: () => form.isrequired === '1',
  set: (v: boolean) => { form.isrequired = v ? '1' : '0'; },
});

//---------------- 折叠区（数据设置：绑定/标识；更多设置：长度/正则）----------------
const dataOpen = ref<string[]>([]);
const advOpen = ref<string[]>([]);

//---------------- 智能默认布局跨度 ----------------
/**span 是否仍由系统按类型自动管理（用户手动选过则停止） */
const spanAuto = ref(true);
const onSpanManual = () => { spanAuto.value = false; };

//字典实体列表（query 接口返回行为大写列名，需映射）
const dicEntities = ref<{ keyid: string; name: string }[]>([]);
const loadDicEntities = () => {
  if (dicEntities.value.length > 0) return;
  farm2Request.search('api/dicentity/query', { page: 1, pageSize: 200 }, ref(false))
    .then((result: DataResult) => {
      dicEntities.value = (result.data as { KEYID: string; NAME: string }[])
        .map(d => ({ keyid: d.KEYID, name: d.NAME }));
    }).catch((e: unknown) => notice.byError('字典列表加载失败:' + (e instanceof Error ? e.message : String(e))));
};

watch(() => props.open, (open) => {
  if (open) {
    Object.assign(form, props.field);
    //fieldbinds 浅拷贝：编辑改的是副本，点"取消"不污染树中字段（saved 回写时才生效）
    form.fieldbinds = props.field.fieldbinds ? { ...props.field.fieldbinds } : {};
    //所属分组只读 → 字段强制只读（覆盖字段自身设置，故新建字段默认也勾上）
    if (props.groupReadonly) form.readonly = '1';
    //新建字段的 tmp### 是临时内部标识（拖拽定位用），输入框显示空交由用户填写/自动分配
    if (isNewField.value && form.fieldkey.startsWith('tmp')) form.fieldkey = '';
    //明细分组内禁用附件/选择器：分组切换后存量不支持字段兜底回退单行文本（后端保存亦拦截）
    if (props.inDetail && DETAIL_DISABLED_TYPES.includes(form.fieldtype)) form.fieldtype = '1';
    if (isDic.value) loadDicEntities();
    if (isOption.value) loadOptionRows();
    if (isFile.value) {
      syncPickedExnames();
      loadGlobalExnames();
    } else {
      pickedExnames.value = [];
    }
    //折叠区：数据设置已有绑定/标识值则展开；更多设置已有长度/正则配置则展开，否则收起
    const hasKeyVal = !isNewField.value && form.fieldkey && !form.fieldkey.startsWith('tmp');
    dataOpen.value = (form.fieldbinds?.bind || form.fieldbinds?.default || hasKeyVal)
      ? ['data'] : [];
    advOpen.value = (form.validlen || (form.validreg && form.validreg.trim())) ? ['adv'] : [];
    //智能布局：仅创建会话自动；按当前类型给初始跨度（编辑已建字段不回改已保存的跨度）
    spanAuto.value = props.createMode;
    if (props.createMode) form.span = FULLWIDTH_TYPES.includes(form.fieldtype) ? 2 : 1;
  }
}, { immediate: true });

//切换字段类型：补字典加载/选项行装载 + 清掉新类型不消费的残留配置 + 智能跨度（未手动改过时）
watch(() => form.fieldtype, (ft) => {
  //validlen/validreg 仅文本类（1/2/16）消费；dicid 仅字典型（5/6）消费。
  //残留会让运行校验按旧规则拦截（后端持久化也会按类型兜底清洗，这里同步清避免弹窗内所见即所得错位）
  if (!['1', '2', '16'].includes(ft)) {
    form.validlen = null;
    form.validreg = '';
  }
  if (ft !== '5' && ft !== '6') form.dicid = '';
  if (isDic.value) loadDicEntities();
  if (isOption.value && optionRows.value.every(o => !o.label && !o.value)) loadOptionRows();
  //附件类型：弹窗内切到附件同样要装载勾选+全局白名单（白名单走参数缓存，重复切换不重复请求）；
  //切走清空勾选（confirm 时非附件 exnames 本就清空，切回再按 form.exnames 重装）
  if (isFile.value) {
    syncPickedExnames();
    loadGlobalExnames();
  } else {
    pickedExnames.value = [];
  }
  //用户详情无只读/必填语义：切到该类型时清掉旧值，避免遗留
  if (isUserDetail.value) { form.readonly = '0'; form.isrequired = '0'; }
  if (props.createMode && spanAuto.value) {
    form.span = FULLWIDTH_TYPES.includes(ft) ? 2 : 1;
  }
});

//---------------- 流程字段级绑定（varBinding 门控）----------------
const varChooseRef = ref();
let varBindTarget: 'bind' | 'default' = 'bind';
const openVarChoose = (target: 'bind' | 'default') => {
  //新字段在保存前要绑定 → 先分配稳定内部键 f###，否则绑定会挂在临时/空键上，保存后错位
  if (isNewField.value && props.varBinding
      && (!form.fieldkey || form.fieldkey.startsWith('tmp'))
      && typeof props.nextFieldKeyHandle === 'function') {
    form.fieldkey = props.nextFieldKeyHandle();
  }
  varBindTarget = target;
  varChooseRef.value?.openWin(true, form.fieldbinds?.[target] || undefined);
};
const onVarChosen = (v: { key: string }) => {
  if (!form.fieldbinds) form.fieldbinds = {};
  form.fieldbinds[varBindTarget] = v.key;
};
const clearVarBind = (target: 'bind' | 'default') => {
  if (form.fieldbinds) form.fieldbinds[target] = '';
};

/**自动生成标识：提取名称中英文/数字段转小写下划线连接（有语义）；
纯中文名则 f_+时间编码（保证唯一合法，格式 ^[a-z][a-z0-9_]{0,31}$） */
const genKey = () => {
  const parts = form.name.match(/[a-zA-Z0-9]+/g) || [];
  let key = parts.join('_').toLowerCase();
  if (!/^[a-z]/.test(key)) key = '';//数字开头不符合格式，按无名处理
  if (!key) key = 'f_' + Date.now().toString(36);
  form.fieldkey = key.substring(0, 32);
};

const confirm = () => {
  if (!form.name.trim()) { notice.byError('请填写字段名称'); return; }
  if (isStatic.value && !(form.content || '').trim()) { notice.byError('请填写静态文本展示内容'); return; }
  if (isDic.value && !form.dicid) { notice.byError('请选择绑定字典'); return; }
  if (isOption.value) {
    //选项校验：≥1 个有效行、每行两项非空、存值不重复（与后端 validateOptions 同口径）
    serializeOptions();
    const rows = (JSON.parse(form.options || '[]') as OptionRow[]);
    if (!rows.length) { notice.byError('请至少配置一个选项'); return; }
    const values: string[] = [];
    for (const o of rows) {
      if (!o.label.trim() || !o.value.trim()) {
        notice.byError('选项的显示名/存值不能为空'); return;
      }
      if (values.includes(o.value)) {
        notice.byError('选项存值重复：' + o.value); return;
      }
      values.push(o.value);
    }
  } else {
    form.options = '';//非选项类型不带残留
  }

  //附件扩展名：勾选序列化为逗号分隔；不勾清空（沿用全局白名单）；非附件类型清残留
  form.exnames = isFile.value ? pickedExnames.value.join(',') : '';

  if (!fieldkeyHidden.value) {
    const key = form.fieldkey.trim();
    if (key && !/^[a-z][a-z0-9_]{0,31}$/.test(key)) {
      notice.byError('字段标识须为小写字母开头的字母/数字/下划线(≤32位)');
      return;
    }
    form.fieldkey = key || props.field.fieldkey;
  }
  //字段标识隐藏时：保留当前值——已预分配的 f###（绑定用）原样提交；空则后端自动分配
  emit('saved', { ...form });
  emit('update:open', false);
};
</script>
<style scoped>
/*校验正则快捷填入：通栏浅底面板，胶囊按钮扁平等距换行*/
.reg-form-item {
  margin-bottom: 8px;
}
.reg-panel {
  margin: 0 4px 14px;
  padding: 8px 10px;
  background: #f7f8fa;
  border-radius: 6px;
}
.reg-group {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
}
.reg-group + .reg-group {
  margin-top: 6px;
}
.reg-group-label {
  flex: none;
  font-size: 12px;
  color: #909399;
  margin-right: 2px;
}
.reg-chip {
  font-size: 12px;
  color: #606266;
  background: #fff;
  border: 1px solid #dcdfe6;
  border-radius: 4px;
  padding: 1px 8px;
  line-height: 18px;
  cursor: pointer;
  user-select: none;
}
.reg-chip:hover {
  color: var(--el-color-primary);
  border-color: var(--el-color-primary);
}
/*附件扩展名复选：多选项自动换行排列*/
.exname-group {
  display: flex;
  flex-wrap: wrap;
  gap: 0 4px;
}
/*必填/只读同一行：开关+文字标签并排*/
.switch-row {
  display: flex;
  align-items: center;
  gap: 6px;
}
/*内置选项行编辑：显示名 = 存值 两列 + 删除*/
.opt-edit {
  display: flex;
  flex-direction: column;
  gap: 6px;
  width: 100%;
  margin-bottom: 6px;
}
.opt-row {
  display: flex;
  align-items: center;
  gap: 4px;
}
.opt-label {
  flex: 1;
  min-width: 0;
}
.opt-eq {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  flex-shrink: 0;
}
.opt-value {
  flex: 1;
  min-width: 0;
}
.opt-add {
  margin-left: 0;
}
.switch-label {
  font-size: 13px;
  margin-right: 8px;
}
.key-input-row {
  display: flex;
  gap: 8px;
  width: 100%;
}
/*关联变量/默认值来源项：长变量名标签可收缩、超长内部省略号；选择按钮始终可见可点*/
.bind-item :deep(.el-tag) {
  flex: 1 1 auto;
  min-width: 0;
  margin-right: 6px;
}
.bind-item :deep(.el-tag__content) {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.bind-item .el-button {
  flex-shrink: 0;
}
/*折叠区：去掉外层留白与左侧竖线，贴合表单*/
.adv-collapse {
  border-top: 0;
}
/*折叠条目整体=一块淡色面板（title 与展开内容同底色；底色比弹窗灰底浅一档、冷灰蓝调）*/
.adv-collapse :deep(.el-collapse-item) {
  background-color: #fafbfd;
  border: 1px solid rgba(123, 161, 215, 0.28);
  border-radius: 4px;
  margin-bottom: 8px;
}
.adv-collapse :deep(.el-collapse-item__header) {
  height: 32px;
  font-size: 13px;
  padding: 0 10px;
  border-bottom: 0;
  background: transparent;
}
.adv-collapse :deep(.el-collapse-item.is-active .el-collapse-item__header) {
  /*展开时标题与内容间加一条同色系细分隔线*/
  border-bottom: 1px dashed rgba(123, 161, 215, 0.28);
}
.adv-collapse :deep(.el-collapse-item__wrap) {
  border-bottom: 0;
  background: transparent;
}
/*展开内容：内边距（不贴面板边框）；默认 25px 底部留白换小间距（表单项自带 margin-bottom）*/
.adv-collapse :deep(.el-collapse-item__content) {
  padding: 10px 10px 2px;
  margin-bottom: 0;
}
/*面板内表单项间距收窄（默认 18px 偏松）*/
.adv-collapse :deep(.el-form-item) {
  margin-bottom: 12px;
}
.adv-collapse :deep(.el-form-item:last-child) {
  margin-bottom: 8px;
}
.adv-title {
  color: var(--el-text-color-secondary);
  padding-left: 2px;
}
/*绑定字典 label：文字+问号水平排列且垂直居中，不换行*/
.dic-label {
  display: inline-flex;
  align-items: center;
  white-space: nowrap;
}
.label-help {
  margin-left: 4px;
  color: var(--el-text-color-secondary);
  cursor: pointer;
}
.label-help:hover {
  color: var(--el-color-primary);
}
.dic-help p {
  margin: 0 0 6px;
  font-size: 12px;
  line-height: 1.6;
}
.dic-help p:last-child {
  margin-bottom: 0;
}
</style>
