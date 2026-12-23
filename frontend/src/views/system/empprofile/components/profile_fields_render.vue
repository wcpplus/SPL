<template>
  <el-form :model="model" ref="formRef" :disabled="disabled" label-position="top">
    <div v-for="group in groups" :key="group.id || group.name" :id="'pf-group-' + group.id"
      class="pf-group" :class="{ 'pf-group--error': isDetail(group) && groupError[group.id] }">
      <div class="pf-group-title">
        <span :class="{ 'pf-title-text--error': isDetail(group) && groupError[group.id] }">{{ group.name }}</span>
        <el-tag v-if="isDetail(group)" size="small" type="warning" effect="plain">明细</el-tag>
        <span v-if="isDetail(group) && groupError[group.id]" class="pf-group-err">
          {{ groupError[group.id] }}
        </span>
      </div>
      <!--明细分组（GTYPE=2）：可增删行表格，值=model[GROUPKEY] 数组（每行一个对象）-->
      <div v-if="isDetail(group)" class="pf-detail">
        <el-table :data="detailRows(group)" size="small" border class="pf-detail-table">
          <el-table-column v-for="field in sortedFields(group)" :key="field.fieldkey" min-width="130">
            <template #header>
              <span v-if="showRequired(group, field)" class="pf-req-star">* </span>{{ field.name }}
            </template>
            <template #default="{ row }">
              <!--静态文本列：每行显示相同展示内容（占位符按表单上下文插值）-->
              <span v-if="field.fieldtype === '8'" class="pf-readonly pf-static">
                {{ resolvePlaceholders(field.content || '') }}
              </span>
              <!--只读展示（字段只读或整表只读）-->
              <span v-else-if="readonly || isFieldReadonly(field) || isGroupReadonly(group)" class="pf-readonly">
                <span v-if="cellText(field, row)">{{ cellText(field, row) }}</span>
                <span v-else class="pf-empty-val">—</span>
              </span>
              <!--行内编辑控件（附件类型不入明细，设计期已被拦）-->
              <template v-else>
                <!--登录名（16）/身份证号（17）：单行文本，trim；登录名验重、身份证校验位在提交前后端执行-->
                <el-input v-if="field.fieldtype === '16' || field.fieldtype === '17'"
                  v-model.trim="row[field.fieldkey]" :maxlength="field.fieldtype === '17' ? 18 : undefined" />
                <el-input v-else-if="field.fieldtype === '1'" v-model="row[field.fieldkey]" />
                <el-input v-else-if="field.fieldtype === '2'" type="textarea"
                  :autosize="{ minRows: 1, maxRows: 4 }" v-model="row[field.fieldkey]" />
                <el-input-number v-else-if="field.fieldtype === '3'" controls-position="right"
                  style="width: 100%" v-model="row[field.fieldkey]" />
                <el-date-picker v-else-if="field.fieldtype === '4' || field.fieldtype === '20'" type="date"
                  value-format="YYYYMMDD" style="width: 100%" v-model="row[field.fieldkey]" />
                <!--时间（14）：时分秒，值 6 位 HHmmss-->
                <el-time-picker v-else-if="field.fieldtype === '14'"
                  value-format="HHmmss" format="HH:mm:ss" style="width: 100%"
                  v-model="row[field.fieldkey]" />
                <el-select v-else-if="field.fieldtype === '5'" filterable style="width: 100%"
                  v-model="row[field.fieldkey]" clearable>
                  <el-option v-for="item in dicItems[field.dicid || ''] || []" :key="item.keyid"
                    :label="item.name" :value="item.keyid" />
                </el-select>
                <el-select v-else-if="field.fieldtype === '6'" multiple filterable collapse-tags
                  collapse-tooltip style="width: 100%" v-model="row[field.fieldkey]">
                  <el-option v-for="item in dicItems[field.dicid || ''] || []" :key="item.keyid"
                    :label="item.name" :value="item.keyid" />
                </el-select>
                <!--内置选项：11 来自字段 OPTIONS；18/19 为类型内禀选项（性别/学历）-->
                <el-select v-else-if="field.fieldtype === '11' || isBuiltinOptionType(field.fieldtype)"
                  filterable style="width: 100%"
                  v-model="row[field.fieldkey]" clearable>
                  <el-option v-for="item in fieldOptions(field)" :key="item.value"
                    :label="item.label" :value="item.value" />
                </el-select>
                <el-select v-else-if="field.fieldtype === '12'" multiple filterable collapse-tags
                  collapse-tooltip style="width: 100%" v-model="row[field.fieldkey]">
                  <el-option v-for="item in fieldOptions(field)" :key="item.value"
                    :label="item.label" :value="item.value" />
                </el-select>
              </template>
            </template>
          </el-table-column>
          <el-table-column v-if="!readonly && !disabled && !isGroupReadonly(group)" width="56" align="center">
            <template #default="{ $index }">
              <el-button text type="danger" size="small" icon="Delete"
                @click="removeDetailRow(group, $index)" />
            </template>
          </el-table-column>
          <template #empty><span class="pf-empty-val">暂无明细行，点击下方按钮添加</span></template>
        </el-table>
        <el-button v-if="!readonly && !disabled && !isGroupReadonly(group)" class="pf-detail-add"
          size="small" type="primary" plain icon="Plus" @click="addDetailRow(group)">添加一行</el-button>
      </div>
      <el-row v-else :gutter="12" class="pf-fields">
        <el-col v-for="field in sortedFields(group)" :key="field.fieldkey"
          :span="fieldSpan(field)">
          <el-form-item :id="'pf-field-' + field.fieldkey" :label="field.name" :required="showRequired(group, field)"
            :prop="field.fieldkey"
            :error="fieldError[field.fieldkey]"
            :rules="showRequired(group, field) ? [{ required: true, message: '「' + field.name + '」不能为空', trigger: ['blur', 'change'] }] : []">
            <!--静态文本：纯展示内容（{变量key} 占位符按上下文插值），无值无校验-->
            <div v-if="field.fieldtype === '8'" class="pf-static">
              {{ resolvePlaceholders(field.content || '') }}
            </div>
            <!--用户详情：编辑/只读态都渲染为查看按钮；未关联到用户登录名时禁用-->
            <template v-else-if="field.fieldtype === '13'">
              <el-tooltip :disabled="!!userKeyOf(field)" content="未关联到用户变量" placement="top">
                <span class="pf-user-detail">
                  <el-button type="primary" plain icon="View" size="small"
                    :disabled="!userKeyOf(field)" @click="openUserDetail(field)">查看用户详情</el-button>
                </span>
              </el-tooltip>
            </template>
            <!--附件（只读/编辑统一卡片组件）：只读时隐藏上传/移除，卡片与预览/下载保留-->
            <Profile_file_field v-else-if="field.fieldtype === '7'"
              v-model="model[field.fieldkey]"
              :files="fileMetas[field.fieldkey] || []"
              :exnames="parseExnames(field.exnames)"
              :readonly="readonly || isFieldReadonly(field) || isGroupReadonly(group)" />
            <!--只读展示（非附件：字段只读标记或整表只读）-->
            <span v-else-if="readonly || isFieldReadonly(field) || isGroupReadonly(group)" class="pf-readonly">
              <span v-if="readText(field)">{{ readText(field) }}</span>
              <span v-else class="pf-empty-val">—</span>
            </span>
            <!--编辑控件-->
            <template v-else>
              <!--登录名（16）/身份证号（17）：单行文本，trim；登录名验重、身份证校验位在提交前后端执行-->
              <el-input v-if="field.fieldtype === '16' || field.fieldtype === '17'"
                v-model.trim="model[field.fieldkey]" :maxlength="field.fieldtype === '17' ? 18 : undefined" />
              <el-input v-else-if="field.fieldtype === '1'" v-model="model[field.fieldkey]" />
              <el-input v-else-if="field.fieldtype === '2'" type="textarea" :autosize="{ minRows: 2 }"
                v-model="model[field.fieldkey]" />
              <el-input-number v-else-if="field.fieldtype === '3'" controls-position="right"
                style="width: 100%" v-model="model[field.fieldkey]" />
              <el-date-picker v-else-if="field.fieldtype === '4' || field.fieldtype === '20'" type="date"
                value-format="YYYYMMDD" style="width: 100%" v-model="model[field.fieldkey]" />
              <!--时间（14）：时分秒，值 6 位 HHmmss-->
              <el-time-picker v-else-if="field.fieldtype === '14'" format="HH:mm:ss"
                value-format="HHmmss" style="width: 100%"
                v-model="model[field.fieldkey]" />
              <el-select v-else-if="field.fieldtype === '5'" filterable style="width: 100%"
                v-model="model[field.fieldkey]" clearable>
                <el-option v-for="item in dicItems[field.dicid || ''] || []" :key="item.keyid"
                  :label="item.name" :value="item.keyid" />
              </el-select>
              <el-select v-else-if="field.fieldtype === '6'" multiple filterable collapse-tags
                collapse-tooltip style="width: 100%" v-model="model[field.fieldkey]">
                <el-option v-for="item in dicItems[field.dicid || ''] || []" :key="item.keyid"
                  :label="item.name" :value="item.keyid" />
              </el-select>
              <!--内置选项：11 来自字段 OPTIONS；18/19 为类型内禀选项（性别/学历）-->
              <el-select v-else-if="field.fieldtype === '11' || isBuiltinOptionType(field.fieldtype)"
                filterable style="width: 100%"
                v-model="model[field.fieldkey]" clearable>
                <el-option v-for="item in fieldOptions(field)" :key="item.value"
                  :label="item.label" :value="item.value" />
              </el-select>
              <el-select v-else-if="field.fieldtype === '12'" multiple filterable collapse-tags
                collapse-tooltip style="width: 100%" v-model="model[field.fieldkey]">
                <el-option v-for="item in fieldOptions(field)" :key="item.value"
                  :label="item.label" :value="item.value" />
              </el-select>
              <!--人员/岗位/机构选择：统一 pick_field（只读名称 + 右侧选择按钮 + 框内清除）-->
              <Pick_field v-else-if="field.fieldtype === '9' || field.fieldtype === '10'
                  || field.fieldtype === '15'"
                :model-value="String(model[field.fieldkey] || '')"
                :display-text="pickDisplay(field)"
                placeholder="未选择"
                :choose-text="pickChooseText(field)"
                @choose="openPick(field)"
                @clear="clearPick(field)" />
            </template>
          </el-form-item>
        </el-col>
      </el-row>
    </div>
    <!--人员选择（单选；回调取首元素）-->
    <Localuser_choose ref="userChooseRef" :single="true"
      :chooseHandle="onUserChosen" />
    <!--岗位选择（单选）-->
    <Hrposition_choose_win ref="positionChooseRef" :single="true"
      :choosehandle="onPositionChosen" />
    <!--组织机构选择（单选）-->
    <Org_choose ref="orgChooseRef" :choosehandle="onOrgChosen" />
    <!--用户详情（13 字段弹窗；免管理权限聚合接口）-->
    <User_profile_detail_dialog ref="userDetailRef" />
  </el-form>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//档案字段渲染（设计器预览/档案录入/详情只读三处复用）：按字段定义渲染 1~19 各类控件
import { computed, reactive, ref, watch } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { DataResult } from '@/types/commons/DataResult';
import Profile_file_field from './profile_file_field.vue';
import Pick_field from '@/components/datas/pick_field.vue';
import Localuser_choose from '@/views/system/localuser/localuser_choose.vue';
import Hrposition_choose_win from '@/views/back_console/hr/hrposition/components/hrposition_choose_win.vue';
import Org_choose from '@/components/datas/org_choose.vue';
import User_profile_detail_dialog from '@/views/flowcenter/components/user_profile_detail_dialog.vue';
import { builtinOptionsOf, isBuiltinOptionType, isValidIdCard } from './builtinField';
import { useDeviceStore } from '@/store/useDeviceStore';

interface FieldDef {
  fieldkey: string; name: string; fieldtype: string; isrequired: string; readonly?: string;
  span: number; sortcode: number; dicid?: string; validreg?: string; validlen?: number | null;
  content?: string;
  /**内置选项清单 JSON [{label,value}]（fieldtype=11/12） */
  options?: string;
  /**附件字段允许的扩展名，逗号分隔；空=沿用全局白名单 */
  exnames?: string;
}
interface GroupDef {
  id: string; name: string;
  /**1普通分组（缺省）、2明细分组（可重复行表格；值=model[GROUPKEY] 数组） */
  gtype?: string;
  /**分组标识（明细分组必填；工作流上下文变量 key=表单key.GROUPKEY） */
  groupkey?: string;
  /**1分组只读、0可编辑（缺省） */
  greadonly?: string;
  //草稿树用 fields；视图分组也用 fields（含定义键）
  fields: FieldDef[];
}
interface FileMeta { id: string; title: string; filename: string }

const props = defineProps({
  groups: { type: Array<GroupDef>, default: () => [] },
  modelValue: { type: Object, default: () => ({}) },
  readonly: { type: Boolean, default: false },
  disabled: { type: Boolean, default: false },
  fileMetas: { type: Object, default: () => ({}) },
});
/**表单值：直接复用父组件传入的响应式对象（原地读写）。
 * 不做内部副本+watch 同步——副本与父对象互相回写会形成无限回声循环，
 * 表现为下拉/日期选中失效、触发 Vue 递归更新报错 */
const model = computed(() => props.modelValue as { [key: string]: unknown });

/**组内字段按 SORTCODE */
const sortedFields = (group: GroupDef): FieldDef[] =>
  [...(group.fields || [])].sort((a, b) => (a.sortcode || 0) - (b.sortcode || 0));

/** 窄屏字段恒单列（移动专项：一处改，设计器预览/档案录入/任务办理/详情只读四处受益） */
const deviceStore = useDeviceStore();
const fieldSpan = (field: FieldDef): number =>
  deviceStore.isMobile ? 24 : (field.span === 2 ? 24 : 12);

const isRequired = (field: FieldDef) => field.isrequired === '1';
/**字段级只读（整表 readonly prop 之外的单字段回显） */
const isFieldReadonly = (field: FieldDef) => field.readonly === '1';
/**分组级只读（整组字段文本回显/明细不可增删行） */
const isGroupReadonly = (group: GroupDef) => group.greadonly === '1';
/**必填星号/必填规则：仅可编辑时生效（只读字段=系统回显，用户无法编辑，星号误导；
 * 与只读文本回显同口径：整表/字段/分组三种只读；设计器预览走 disabled 不受影响） */
const showRequired = (group: GroupDef, field: FieldDef) =>
  isRequired(field) && !props.readonly && !isFieldReadonly(field) && !isGroupReadonly(group);

/**占位符插值：{key} → 上下文值（未找到留空），静态文本展示用 */
const resolvePlaceholders = (text: string): string =>
  text.replace(/\{([^{}]+)\}/g, (_m, key: string) => {
    const v = model.value[key.trim()];
    return v === undefined || v === null ? '' : String(v);
  });

//---------------- 明细分组（GTYPE=2）：行数组读写 ----------------
type DetailRow = { [fieldkey: string]: unknown };
const isDetail = (group: GroupDef) => group.gtype === '2' && !!group.groupkey;

/**明细行数组（原地读写父级 model；非数组时原地初始化为空数组） */
const detailRows = (group: GroupDef): DetailRow[] => {
  const key = group.groupkey as string;
  const cur = model.value[key];
  if (Array.isArray(cur)) return cur as DetailRow[];
  const rows: DetailRow[] = [];
  model.value[key] = rows;
  return rows;
};
const addDetailRow = (group: GroupDef) => detailRows(group).push({});
const removeDetailRow = (group: GroupDef, index: number) => detailRows(group).splice(index, 1);

/**选项清单：11/12 解析字段 OPTIONS JSON；18/19 取类型内禀固定选项（性别/学历）；异常容错为空 */
const fieldOptions = (field: FieldDef): { label: string; value: string }[] => {
  if (isBuiltinOptionType(field.fieldtype)) return builtinOptionsOf(field.fieldtype);
  try {
    return JSON.parse(field.options || '[]') as { label: string; value: string }[];
  } catch {
    return [];
  }
};

const cellText = (field: FieldDef, row: DetailRow): string => {
  const raw = row[field.fieldkey];
  if (raw === undefined || raw === null || raw === '') return '';
  if (field.fieldtype === '4' || field.fieldtype === '20') {
    const s = String(raw);
    return s.length === 8 ? s.substring(0, 4) + '-' + s.substring(4, 6) + '-' + s.substring(6, 8) : s;
  }
  if (field.fieldtype === '14') {
    const s = String(raw);
    return s.length === 6
      ? s.substring(0, 2) + ':' + s.substring(2, 4) + ':' + s.substring(4, 6) : s;
  }
  if (field.fieldtype === '5') {
    const item = (dicItems[field.dicid || ''] || []).find(i => i.keyid === raw);
    return item ? item.name : String(raw);
  }
  if (field.fieldtype === '6') {
    const items = dicItems[field.dicid || ''] || [];
    const names = (Array.isArray(raw) ? raw : [raw])
      .map(v => items.find(i => i.keyid === v)?.name ?? String(v));
    return names.join('、');
  }
  if (field.fieldtype === '9' || field.fieldtype === '10' || field.fieldtype === '15') {
    //明细只读列：与普通字段同口径"名称（标识）"
    const s = String(raw);
    const name = field.fieldtype === '9' ? userNameMap[s]
      : field.fieldtype === '15' ? orgNameMap[s] : positionNameMap[s];
    return name ? `${name}（${s}）` : s;
  }
  if (field.fieldtype === '11' || isBuiltinOptionType(field.fieldtype)) {
    const item = fieldOptions(field).find(i => i.value === raw);
    return item ? item.label : String(raw);
  }
  if (field.fieldtype === '12') {
    const items = fieldOptions(field);
    const names = (Array.isArray(raw) ? raw : [raw])
      .map(v => items.find(i => i.value === v)?.label ?? String(v));
    return names.join('、');
  }
  return String(raw);
};

//字典项缓存（dicid 即字典实体 KEYID）
const dicItems = reactive<{ [dicid: string]: { keyid: string; name: string }[] }>({});
const loadDicItems = (dicid: string) => {
  if (!dicid || dicItems[dicid]) return;
  farm2Request.submit('api/dictype/dicTypes', RequestTypeEnum.post, null, { id: dicid })
    .then((response: DataResponse) => {
      dicItems[dicid] = (response.data || []) as { keyid: string; name: string }[];
    }).catch(() => { });
};

//人员登录名→姓名、岗位编码→岗位名（须在下方 immediate watch 之前声明，否则回调触发 TDZ）
const userNameMap = reactive<{ [loginname: string]: string }>({});
const positionNameMap = reactive<{ [code: string]: string }>({});
const userChooseRef = ref<InstanceType<typeof Localuser_choose>>();
const positionChooseRef = ref<InstanceType<typeof Hrposition_choose_win>>();
const orgChooseRef = ref<InstanceType<typeof Org_choose>>();
/**机构 ID→名称 */
const orgNameMap = reactive<{ [id: string]: string }>({});
/**当前正在选择的字段 key（选择器回调写值用） */
let pickFieldKey = '';

const loadUserNames = () => {
  if (Object.keys(userNameMap).length) return;
  farm2Request.search('api/localuser/query', { page: 1, pageSize: 500 }, ref(false))
    .then((result: DataResult) => {
      for (const row of result.data as { LOGINNAME: string; NAME: string }[]) {
        userNameMap[row.LOGINNAME] = row.NAME;
      }
    }).catch(() => { });
};
/**岗位编码→名称：经免管理权限的 refnames 批量解析（原 api/hrposition/query 需岗位管理权限，普通审批用户无权） */
const resolvePositionCodes = (codes: string[]) => {
  //已解析/重复的不再请求
  const distinct = [...new Set(codes.map(c => String(c).trim()).filter(c => c && !(c in positionNameMap)))];
  if (!distinct.length) return;
  farm2Request.submit('api/flowinstance/refnames', RequestTypeEnum.post, null,
    { positioncodes: distinct })
    .then((response: DataResponse) => {
      const positions = ((response.data as { positions?: Record<string, string> }) || {}).positions;
      if (positions) Object.assign(positionNameMap, positions);
    }).catch(() => { });
};

/**从当前表单值收集岗位编码（普通字段+明细行），按需解析 */
const collectPositionCodes = () => {
  const codes: string[] = [];
  for (const group of props.groups || []) {
    if (!(group.fields || []).some(f => f.fieldtype === '10')) continue;
    if (isDetail(group)) {
      for (const row of detailRows(group)) {
        for (const f of group.fields) {
          if (f.fieldtype === '10' && row[f.fieldkey]) codes.push(String(row[f.fieldkey]));
        }
      }
    } else {
      for (const f of group.fields) {
        if (f.fieldtype === '10' && model.value[f.fieldkey]) {
          codes.push(String(model.value[f.fieldkey]));
        }
      }
    }
  }
  resolvePositionCodes(codes);
};

/**机构 ID→名称：经免管理权限的 refnames 批量解析 */
const resolveOrgIds = (ids: string[]) => {
  const distinct = [...new Set(ids.map(c => String(c).trim()).filter(c => c && !(c in orgNameMap)))];
  if (!distinct.length) return;
  farm2Request.submit('api/flowinstance/refnames', RequestTypeEnum.post, null,
    { orgids: distinct })
    .then((response: DataResponse) => {
      const map = ((response.data as { orgs?: Record<string, string> }) || {}).orgs;
      if (map) Object.assign(orgNameMap, map);
    }).catch(() => { });
};

/**从当前表单值收集机构 ID（普通字段+明细行），按需解析 */
const collectOrgIds = () => {
  const ids: string[] = [];
  for (const group of props.groups || []) {
    if (!(group.fields || []).some(f => f.fieldtype === '15')) continue;
    if (isDetail(group)) {
      for (const row of detailRows(group)) {
        for (const f of group.fields) {
          if (f.fieldtype === '15' && row[f.fieldkey]) ids.push(String(row[f.fieldkey]));
        }
      }
    } else {
      for (const f of group.fields) {
        if (f.fieldtype === '15' && model.value[f.fieldkey]) ids.push(String(model.value[f.fieldkey]));
      }
    }
  }
  resolveOrgIds(ids);
};

//监听字段，按需加载字典/名称（immediate：必须位于上方全部声明之后）
watch(() => props.groups, (groups) => {
  for (const group of groups || []) {
    for (const field of group.fields || []) {
      if (field.fieldtype === '5' || field.fieldtype === '6') loadDicItems(field.dicid || '');
      if (field.fieldtype === '9') loadUserNames();
      if (field.fieldtype === '10') collectPositionCodes();
      if (field.fieldtype === '15') collectOrgIds();
    }
  }
}, { immediate: true, deep: true });

const openPick = (field: FieldDef) => {
  pickFieldKey = field.fieldkey;
  const cur = String(model.value[field.fieldkey] || '');
  if (field.fieldtype === '9') {
    userChooseRef.value?.openWin(true);
  } else if (field.fieldtype === '15') {
    orgChooseRef.value?.openWin(true, cur || undefined);
  } else {
    positionChooseRef.value?.openWin(true);
  }
};
const onOrgChosen = (org: { id: string; name: string }) => {
  orgNameMap[org.id] = org.name;//选择回调带名称，直接缓存
  model.value[pickFieldKey] = org.id;
};
/**选择按钮文案 */
const pickChooseText = (field: FieldDef): string =>
  field.fieldtype === '9' ? '选择人员'
    : field.fieldtype === '15' ? '选择机构' : '选择岗位';
const onUserChosen = (loginnames: string[]) => {
  model.value[pickFieldKey] = loginnames[0];
};
const onPositionChosen = (rows: { CODE: string; NAME: string }[]) => {
  const first = rows[0];
  positionNameMap[first.CODE] = first.NAME;//选择回调已带名称，直接缓存（免再次解析）
  model.value[pickFieldKey] = first.CODE;
};
const clearPick = (field: FieldDef) => {
  model.value[field.fieldkey] = '';
};

//用户详情（13）：按钮取模型中绑定解析来的用户登录名
const userDetailRef = ref<InstanceType<typeof User_profile_detail_dialog>>();
const userKeyOf = (field: FieldDef): string => {
  const v = model.value[field.fieldkey];
  return v === undefined || v === null ? '' : String(v);
};
const openUserDetail = (field: FieldDef) => {
  const key = userKeyOf(field);
  if (key) userDetailRef.value?.openWin(key);
};

/**选择字段回显名（未匹配到名称时退显原始值） */
const pickDisplay = (field: FieldDef): string => {
  const raw = model.value[field.fieldkey];
  if (!raw) return '';
  const name = field.fieldtype === '9'
    ? userNameMap[String(raw)]
    : field.fieldtype === '15'
      ? orgNameMap[String(raw)] : positionNameMap[String(raw)];
  return name || String(raw);
};

/**只读文本：日期/字典/人员/岗位值解析为可读文本 */
const readText = (field: FieldDef): string => {
  const raw = model.value[field.fieldkey];
  if (raw === undefined || raw === null || raw === '') return '';
  if (field.fieldtype === '9' || field.fieldtype === '10' || field.fieldtype === '15') {
    //只读回显统一"名称（标识）"；名称未解析到则只显标识
    const s = String(raw);
    const name = field.fieldtype === '9' ? userNameMap[s]
      : field.fieldtype === '15' ? orgNameMap[s] : positionNameMap[s];
    return name ? `${name}（${s}）` : s;
  }
  if (field.fieldtype === '4' || field.fieldtype === '20') {
    const s = String(raw);
    return s.length === 8 ? s.substring(0, 4) + '-' + s.substring(4, 6) + '-' + s.substring(6, 8) : s;
  }
  if (field.fieldtype === '14') {
    const s = String(raw);
    return s.length === 6
      ? s.substring(0, 2) + ':' + s.substring(2, 4) + ':' + s.substring(4, 6) : s;
  }
  if (field.fieldtype === '5') {
    const item = (dicItems[field.dicid || ''] || []).find(i => i.keyid === raw);

    return item ? item.name : String(raw);
  }
  if (field.fieldtype === '11' || isBuiltinOptionType(field.fieldtype)) {
    const item = fieldOptions(field).find(i => i.value === raw);
    return item ? item.label : String(raw);
  }
  if (field.fieldtype === '12') {
    const items = fieldOptions(field);
    return (Array.isArray(raw) ? raw : [raw])
      .map(v => items.find(i => i.value === v)?.label ?? String(v)).join('、');
  }
  return String(raw);
};

/**附件字段白名单：逗号分隔文本 → 数组（空=不限制），传给附件组件 */
const parseExnames = (raw?: string): string[] =>
  (raw || '').split(',').map(s => s.trim()).filter(Boolean);

const formRef = ref();

const isNumber = (v: unknown): boolean =>
  typeof v === 'number' ? !isNaN(v) : (typeof v === 'string' && v.trim() !== '' && !isNaN(Number(v)));

const isValidDate = (s: string): boolean => {
  if (!/^\d{8}$/.test(s)) return false;
  const y = Number(s.substring(0, 4));
  const m = Number(s.substring(4, 6));
  const d = Number(s.substring(6, 8));
  const dt = new Date(y, m - 1, d);
  return dt.getFullYear() === y && dt.getMonth() === m - 1 && dt.getDate() === d;
};

/**时间 HHmmss：6 位且时分秒各自在有效范围内 */
const isValidTime6 = (s: string): boolean =>
  /^\d{6}$/.test(s)
  && Number(s.substring(0, 2)) <= 23
  && Number(s.substring(2, 4)) <= 59
  && Number(s.substring(4, 6)) <= 59;

/**
 * 明细分组校验错误（group.id → 首个错误消息）：明细单元格不是 el-form-item，
 * el-form 内置错误无处渲染，必须在分组卡片头上自行展示（红框+红字）。
 */
const groupError = reactive<Record<string, string>>({});

/**
 * 服务端校验错误（fieldkey → 错误文案）：如登录名(16)提交时验重失败。
 * 后端错误按"；"聚合、每条以「字段名」开头，这里解析后内联到控件下方（el-form-item 的 error）。
 * 用户修改对应字段值后自动清除；解析不到字段的错误仍由调用方 toast 展示。
 */
const fieldError = reactive<Record<string, string>>({});
/** 错误挂载时的字段值快照：model 是父级传入的同一引用，原地改值时 deep watch 的 nv/ov
 *  同引用无法直接比较，须与挂载时快照比；值一变（含数组类控件）即清该字段红字 */
const fieldErrorSnapshot: Record<string, string> = {};

const clearFieldErrors = () => {
  for (const key of Object.keys(fieldError)) delete fieldError[key];
  for (const key of Object.keys(fieldErrorSnapshot)) delete fieldErrorSnapshot[key];
};

/** 接收服务端提交失败的原始错误文案，按「字段名」挂到普通字段下方；
 * 返回是否所有错误段都实际挂到了字段（全部内联时调用方可抑制 toast；
 * 明细行错误无锚点、同字段第二段错误无处内联，均返回 false 由调用方 toast） */
const applyServerErrors = (rawMsg: unknown): boolean => {
  clearFieldErrors();
  //farm2Request.submit reject 的是 Error 对象，这里容错取 message
  const text = typeof rawMsg === 'string' ? rawMsg
    : rawMsg instanceof Error ? rawMsg.message : String(rawMsg ?? '');
  if (!text) return false;
  //候选只取普通分组字段（明细行无内联锚点，其错误必须走 toast；同名取第一个）
  const fieldByName = new Map<string, FieldDef>();
  for (const group of props.groups || []) {
    if (isDetail(group)) continue;
    for (const field of group.fields || []) {
      if (!fieldByName.has(field.name)) fieldByName.set(field.name, field);
    }
  }
  const segments = text.split('；').map(s => s.trim()).filter(Boolean);
  let firstMatchedKey: string | null = null;
  const allMatched = segments.every(seg => {
    const hitName = [...fieldByName.keys()].find(n => seg.includes(`「${n}」`));
    const field = hitName ? fieldByName.get(hitName) : undefined;
    //未匹配到字段，或该字段已有一段错误（同字段多错误无法并列内联）→ 交 toast 完整展示
    if (!field || field.fieldkey in fieldError) return false;
    fieldError[field.fieldkey] = seg;
    fieldErrorSnapshot[field.fieldkey] = JSON.stringify(model.value?.[field.fieldkey]);
    if (!firstMatchedKey) firstMatchedKey = field.fieldkey;
    return true;
  });
  if (firstMatchedKey) {
    document.getElementById('pf-field-' + firstMatchedKey)
      ?.scrollIntoView({ behavior: 'smooth', block: 'center' });
  }
  return segments.length > 0 && allMatched;
};

/** 用户改动字段值（与错误挂载快照不同）即清除该字段的服务端错误 */
watch(model, () => {
  for (const key of Object.keys(fieldError)) {
    if (JSON.stringify(model.value?.[key]) !== fieldErrorSnapshot[key]) {
      delete fieldError[key];
      delete fieldErrorSnapshot[key];
    }
  }
}, { deep: true });

/**换表单/重开弹窗（groups 整体替换）时清空上次的服务端错误，避免红字串单 */
watch(() => props.groups, () => clearFieldErrors());

/**校验（仅编辑态使用）：先调 el-form 内置校验渲染普通字段下方错误，再跑自定义校验。
 * 普通字段（必填/格式/身份证等）错误一律内联到控件下方（fieldError，改值即清）；
 * 明细组错误挂分组卡片头。返回 message 仅保留明细组错误（普通字段已内联无需再 toast） */
const validate = async (): Promise<{ valid: boolean; message: string | null }> => {
  //重新校验前清掉上一次的服务端错误（如登录名验重），避免改对后红字残留
  clearFieldErrors();
  //触发 el-form-item 的 rules 校验，让普通字段下方显示红色错误（blur 已触发的也统一刷新）
  try { await formRef.value?.validate(); } catch { /* 忽略，下面自定义校验会给出消息 */ }
  //重新计算前清空旧的分组错误
  for (const key of Object.keys(groupError)) delete groupError[key];
  let detailError: string | null = null;
  let firstErrorGroupId: string | null = null;
  let firstErrorFieldKey: string | null = null;
  let hasScalarError = false;
  for (const group of props.groups || []) {
    if (isGroupReadonly(group)) continue;
    if (isDetail(group)) {
      let rowIndex = 0;
      for (const row of detailRows(group)) {
        rowIndex++;
        for (const field of group.fields || []) {
          if (field.fieldtype === '8' || isFieldReadonly(field)) continue;
          const err = checkField(field, row[field.fieldkey], `第 ${rowIndex} 行：`);
          if (err) {
            //每组只挂首个错误（提示"哪组哪行哪个字段"，避免卡片头堆叠多条）
            if (!groupError[group.id]) groupError[group.id] = err;
            if (!detailError) {
              detailError = `「${group.name}」${err}`;
              firstErrorGroupId = group.id;
            }
            break;//该行已定位一个错误，继续下一行
          }
        }
      }
      continue;
    }
    for (const field of group.fields || []) {
      if (field.fieldtype === '8' || isFieldReadonly(field)) continue;
      const err = checkField(field, model.value[field.fieldkey], null);
      if (err) {
        hasScalarError = true;
        //普通字段错误内联到控件下方（与必填/服务端错误同一红字通道，改值即清）
        if (!(field.fieldkey in fieldError)) {
          fieldError[field.fieldkey] = err;
          fieldErrorSnapshot[field.fieldkey] = JSON.stringify(model.value[field.fieldkey]);
          if (!firstErrorFieldKey) firstErrorFieldKey = field.fieldkey;
        }
      }
    }
  }
  //优先滚动到第一个出错字段；没有字段锚点（明细组）再滚到分组卡片
  const errorAnchor = firstErrorFieldKey
    ? document.getElementById('pf-field-' + firstErrorFieldKey)
    : firstErrorGroupId ? document.getElementById('pf-group-' + firstErrorGroupId) : null;
  errorAnchor?.scrollIntoView({ behavior: 'smooth', block: 'center' });
  return { valid: !hasScalarError && detailError === null, message: detailError };
};

/**单字段校验：返回错误信息（null=通过）；prefix 用于明细行定位 */
const checkField = (field: FieldDef, value: unknown, prefix: string | null): string | null => {
  const name = prefix == null ? `「${field.name}」` : `${prefix}「${field.name}」`;
  const empty = value === undefined || value === null
    || (typeof value === 'string' && value.trim() === '')
    || (Array.isArray(value) && value.length === 0);
  if (isRequired(field) && empty) return `${name}不能为空`;
  if (!empty) {
    if (field.fieldtype === '3' && !isNumber(value)) return `${name}必须为数字`;
    if ((field.fieldtype === '4' || field.fieldtype === '20') && !isValidDate(String(value))) return `${name}日期格式不合法（YYYYMMDD）`;
    if (field.fieldtype === '14' && !isValidTime6(String(value)))
      return `${name}时间格式不合法（HHmmss）`;
    if (field.fieldtype === '17' && !isValidIdCard(value))
      return `${name}身份证号不合法（须为18位且校验位正确）`;
    if (typeof value === 'string') {
      if (field.validlen && value.length > field.validlen) return `${name}长度不能超过 ${field.validlen} 个字符`;
      if (field.validreg && !new RegExp(field.validreg).test(value)) return `${name}格式不合法`;
    }
  }
  return null;
};
defineExpose({ validate, applyServerErrors });
</script>
<style scoped>
/*字段名称加粗（录入端/实时预览端统一），标签更醒目 */
:deep(.el-form-item__label) {
  font-weight: 600;
}
/*明细表头：浅灰底+半粗体，与只读档案面板表头同款（三个场景视觉统一）*/
:deep(.pf-detail-table .el-table__header th.el-table__cell) {
  background: var(--el-fill-color-light);
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-regular);/*表头文字深色（主题默认主色蓝不采用）*/
}
/*分组卡片化：与档案模板设计器的分组卡片同一视觉语言（浅灰卡片头+主色竖条）*/
.pf-group {
  border: 1px solid var(--el-border-color-light);
  border-radius: 8px;
  background: var(--el-bg-color);
  margin-bottom: 14px;
  overflow: hidden;/*卡片头底色不溢出圆角*/
}
.pf-group-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-primary);
  padding: 9px 12px;
  background: var(--el-fill-color-light);
  border-bottom: 1px solid var(--el-border-color-lighter);
}
.pf-group-title::before {
  content: '';
  width: 3px;
  height: 12px;
  border-radius: 2px;
  background: var(--el-color-primary);
  flex-shrink: 0;
}
/*明细分组校验失败：卡片红框、标题红条红字（明细单元格非 el-form-item，错误无处内联展示）*/
.pf-group--error {
  border-color: var(--el-color-danger);
}
.pf-group--error .pf-group-title {
  background: var(--el-color-danger-light-9);
  border-bottom-color: var(--el-color-danger-light-5);
}
.pf-group--error .pf-group-title::before {
  background: var(--el-color-danger);
}
.pf-title-text--error {
  color: var(--el-color-danger);
}
.pf-group-err {
  font-size: 12px;
  font-weight: 400;
  color: var(--el-color-danger);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.pf-fields {
  padding: 14px 14px 2px;/*底部交给 form-item 自带 margin*/
}
.pf-detail {
  padding: 12px;
}
.pf-detail-table {
  width: 100%;
}
.pf-detail-add {
  margin-top: 8px;
  width: 100%;
  border-style: dashed;
}
.pf-req-star {
  color: var(--el-color-danger);
}
/*静态文本：无背景块，灰字说明（轻量，不与字段浅灰底视觉打架）*/
.pf-static {
  display: block;
  font-size: 13px;
  line-height: 22px;
  color: var(--el-text-color-secondary);
}
.pf-readonly {
  font-size: 13px;
  line-height: 22px;
  color: var(--el-text-color-primary);
}
.pf-empty-val {
  color: var(--el-text-color-placeholder);/*空值淡化，与有值区分*/
}
</style>
