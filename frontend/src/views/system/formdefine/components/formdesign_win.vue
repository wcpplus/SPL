<template>
  <el-dialog v-model="isOpenWin" :title="'表单设计 · ' + defineName" width="900px" top="3vh" append-to-body
    :close-on-click-modal="false" class="formdesign-win" style="background-color: var(--el-skc-theme-body-back-c);">
    <div class="design-main">
      <!--工具栏：固定不滚动；流程内联表单（flowCtx）隐藏独立发布——由流程发布时级联-->
      <div class="toolbar">
        <el-button icon="Check" type="info" @click="save(false)">保存草稿</el-button>
        <el-button v-if="!flowCtx" type="success" icon="Promotion" @click="save(true)">保存并发布</el-button>
        <span class="version-tip">当前发布版本：{{ publishedVersion || '无' }}</span>
        <span v-if="flowCtx" class="inline-tip">流程内联表单：随流程发布自动级联发布</span>
      </div>

      <el-row :gutter="16" class="content-row">
        <!--左侧：模板设计（标题固定，内容独立滚动）-->
        <el-col :span="12" class="area-col">
          <div class="area-title area-title--edit" >
            <div class="area-title-text">
              <span class="area-title-main">在下方编辑表单</span>
            </div>
            <el-tag size="small" type="info" effect="plain" style="margin-right: 8px;">可拖拽分组和字段进行排序操作</el-tag>
          </div>
          <div class="area-body">
            <draggable :list="groups" item-key="id" handle=".group-handle" animation="200" ghost-class="drag-ghost">
              <template #item="{ element: group, index: gIdx }">
                <div class="group-card">
                  <div class="group-header">
                    <el-icon class="group-handle drag-handle">
                      <Rank />
                    </el-icon>
                    <el-input v-model="group.name" size="small" class="group-name" />
                    <el-tag v-if="group.gtype === '2'" size="small" type="warning" effect="plain"
                      class="group-type-tag">{{ group.groupkey ? '明细' : '明细·未设标识' }}</el-tag>
                    <el-tag v-if="group.greadonly === '1'" size="small" type="info" effect="plain"
                      class="group-type-tag">只读</el-tag>
                    <el-button link type="primary" size="small" icon="Setting"
                      @click="openGroupSetting(gIdx)">设置</el-button>
                    <el-button link type="primary" size="small" icon="Plus" @click="addField(gIdx)">添加字段</el-button>
                    <el-button link type="danger" size="small" icon="Delete" @click="removeGroup(gIdx)">删除</el-button>
                  </div>
                  <div class="group-body">
                    <draggable :list="group.fields" item-key="fieldkey" group="profileFields" handle=".field-handle"
                      animation="200" ghost-class="drag-ghost">
                      <template #item="{ element: field, index: fIdx }">
                        <div class="field-row">
                          <el-icon class="field-handle drag-handle">
                            <Operation />
                          </el-icon>
                          <span class="field-name">{{ field.name }}</span>
                          <el-tag v-if="field.span === 2" size="small" type="info">跨两列</el-tag>
                          <el-tag size="small" effect="plain">{{ typeName(field.fieldtype) }}</el-tag>
                          <el-button link type="primary" size="small" @click="editField(gIdx, fIdx)">编辑</el-button>
                          <el-button link type="danger" size="small" @click="removeField(gIdx, fIdx)">删除</el-button>
                        </div>
                      </template>
                    </draggable>
                    <div v-if="group.fields.length === 0" class="field-empty">暂无字段</div>
                  </div>
                </div>
              </template>
            </draggable>
            <div v-if="groups.length === 0" class="group-empty">暂无分组，点击下方按钮开始设计</div>
            <!--分组操作：新增空白 / 复制其他节点表单分组 / 回显其他节点分组（后两个仅内联表单模式）-->
            <div class="group-add-row">
              <el-button class="add-group-btn" icon="Plus" type="primary" @click="addGroup">新增分组</el-button>
              <el-button v-if="flowCtx" icon="CopyDocument" type="primary" size="small" plain
                @click="openGroupCopy('copy')">复制分组</el-button>
              <el-button v-if="flowCtx" icon="View" type="primary" size="small" plain
                @click="openGroupCopy('echo')">关联分组</el-button>
            </div>
          </div>
        </el-col>

        <!--右侧：实时预览（灰画布+仿窗口隐喻「这是最终展示效果」）；窗口整体常驻可见，内容在窗口内滚动-->
        <el-col :span="12" class="area-col">
          <div class="area-body area-body--preview">
            <div class="preview-window">
              <div class="preview-window-bar">
                <span class="preview-dot preview-dot--danger"></span>
                <span class="preview-dot preview-dot--warning"></span>
                <span class="preview-dot preview-dot--success"></span>
                <span class="preview-window-name">{{ defineName }} · 实时预览</span>
              </div>
              <div class="preview-window-body">
                <Profile_fields_render :groups="previewGroups" :model-value="previewModel" :disabled="true" />
                <div v-if="previewGroups.length === 0" class="preview-empty">
                  暂无预览内容，请先在左侧添加分组和字段
                </div>
              </div>
            </div>
          </div>
        </el-col>
      </el-row>
    </div>

    <!--字段属性编辑（新建/编辑共用；新建模式 saved 后才插入组；流程内联表单透传变量绑定；
        明细分组内字段不出字段级绑定且禁附件——整个明细是一个 JSON 数组变量）-->
    <Field_edit_dialog v-if="editing.field" :open="!!editing.field" :field="editing.field"
      :create-mode="editing.createGIdx !== null"
      :in-detail="editingGroupDetail" :group-readonly="editingGroupReadonly"
      :var-binding="flowCtx && !editingGroupDetail ? { defineid: flowCtx.defineid, livenodes: flowCtx.livenodes } : null"
      :next-field-key-handle="nextFieldKey"
      @update:open="() => { editing.field = null; editing.createGIdx = null; }" @saved="onFieldSaved" />
    <!--分组设置（新增/设置共用）：名称 + 普通/明细类型 + 明细分组标识 -->
    <el-dialog v-model="groupEditing.open" :title="groupEditing.index === null ? '新增分组' : '分组设置'" width="460px"
      append-to-body style="background-color: var(--el-skc-theme-body-back-c);">
      <el-form label-width="90px">
        <el-form-item label="分组名称" required>
          <el-input v-model="groupEditing.name" maxlength="32" placeholder="如：报销项目明细" />
        </el-form-item>
        <el-form-item label="分组类型">
          <el-radio-group v-model="groupEditing.gtype">
            <el-radio value="1">普通分组</el-radio>
            <el-radio value="2">明细分组</el-radio>
          </el-radio-group>
          <div class="group-tip">明细分组运行时是可增删行的表格，组内字段即表格列</div>
        </el-form-item>
        <el-form-item label="分组只读">
          <el-switch v-model="groupReadonlyBool" />
          <div class="group-tip">开启后整组字段以文本回显、明细不可增删行</div>
        </el-form-item>
        <el-form-item v-if="groupEditing.gtype === '2'" label="分组标识" required>
          <div class="key-input-row">
            <el-input v-model="groupEditing.groupkey" :disabled="groupKeyLocked" maxlength="32"
              placeholder="小写字母开头，字母/数字/下划线" />
            <el-button v-if="!groupKeyLocked" type="primary" plain title="按分组名称自动生成"
              @click="genGroupKey">自动</el-button>
          </div>
          <div class="group-tip">工作流变量 key=表单key.分组标识（整个明细=一个 JSON 数组变量，
            自动派生 行数.count 与数字列合计 .sum.&lt;列标识&gt; 供流程条件使用）</div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="groupEditing.open = false">取消</el-button>
        <el-button type="primary" @click="confirmGroup">确定</el-button>
      </template>
    </el-dialog>

    <!--复制/回显分组：选其他节点表单 → 勾选源分组 → 拷贝（回显=整组只读+绑定源变量）-->
    <el-dialog v-model="groupCopy.open" :title="groupCopy.mode === 'copy' ? '复制分组' : '回显分组'" width="620px"
      append-to-body style="background-color: var(--el-skc-theme-body-back-c);">
      <el-form label-width="80px">
        <el-form-item label="源表单（请先选中下方流程节点或动态表单，然后勾选源分组）" label-position="top">
          <!--复制模式：内嵌级联面板（本流程节点/各流程→节点表单/独立表单）+ 关键字实时过滤-->
          <div v-if="groupCopy.mode === 'copy'" ref="copyPanelRef" v-loading="groupCopy.remoteLoading"
            class="copy-source-panel">
            <el-input v-model="groupCopy.filterWord" clearable
              placeholder="输入流程/表单名筛选" class="copy-source-filter" />
            <el-cascader-panel v-model="groupCopy.sourceDefineId" :options="filteredCopyOptions"
              :props="{ emitPath: false }"
              @change="(v: unknown) => onCopySourceChange(v as string)">
              <template #default="{ data }">
                <span :class="{ 'copy-branch': data.value === '__local' || data.value === '__standalone' }">
                  {{ data.label }}
                </span>
              </template>
            </el-cascader-panel>
          </div>
          <!--回显模式：仅本流程节点（变量只在同一流程上下文生效）-->
          <el-select v-else v-model="groupCopy.sourceDefineId" filterable style="width: 100%"
            placeholder="选择本流程其他节点的表单" @change="onCopySourceChange">
            <el-option v-for="s in groupCopy.sources" :key="s.defineid" :value="s.defineid"
              :label="s.name + '（' + s.formkey + '）'" />
          </el-select>
        </el-form-item>
      </el-form>
      <div v-if="groupCopy.sourceGroups.length" v-loading="groupCopy.loading" class="copy-groups">
        <el-checkbox v-for="g in groupCopy.sourceGroups" :key="g.tmpId" v-model="g.checked" class="copy-group-item">
          <span style="margin-right: 6px;">{{ g.name }}</span>
          <el-tag v-if="g.gtype === '2'" size="small" type="warning" effect="plain">明细</el-tag>
          <el-tag v-if="g.greadonly === '1'" size="small" effect="plain">只读</el-tag>
        </el-checkbox>
      </div>
      <el-empty v-else-if="groupCopy.sourceDefineId && !groupCopy.loading" description="源表单暂无分组" :image-size="50" />
      <div v-else class="copy-tip">
        {{ groupCopy.mode === 'copy'
          ? '仅复制分组结构（组与字段定义），不携带变量绑定，可自由修改；可选本流程节点或任意其他表单'
          : '拷贝过来的分组整组只读，并自动绑定源表单变量，用于展示前序节点填写内容（仅限本流程节点——变量只在同一流程上下文生效）' }}
      </div>
      <template #footer>
        <el-button @click="groupCopy.open = false">取消</el-button>
        <el-button type="primary" @click="confirmGroupCopy">确定</el-button>
      </template>
    </el-dialog>
    <!--底部操作区：关闭 / 保存并关闭 / 发布并关闭（顶部工具栏保留设计中途的随手保存；
        发布并关闭与顶部口径一致——内联表单模式隐藏，由流程发布级联）-->
    <template #footer>
      <el-button @click="isOpenWin = false">关闭</el-button>
      <el-button type="primary" icon="Select" @click="saveAndClose">保存并关闭</el-button>
      <el-button v-if="!flowCtx" type="success" icon="Promotion" @click="publishAndClose">发布并关闭</el-button>
    </template>
  </el-dialog>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//通用表单设计器（大弹窗）：分组/字段拖拽维护 + 右侧实时预览 + 草稿/发布
//入参 defineid；数据接口 api/formversion/*（由 empprofiletemplate_page 提取通用化）
import { computed, nextTick, reactive, ref } from 'vue';
import draggable from 'vuedraggable';
import { ElMessageBox } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResult } from '@/types/commons/DataResult';
import { usePermission } from '@/hook/usePermission';
import notice from '@/components/msg/FarmNotice';
import Profile_fields_render from '@/views/system/empprofile/components/profile_fields_render.vue';
import Field_edit_dialog from './field_edit_dialog.vue';

interface FieldModel {
  fieldkey: string; name: string; fieldtype: string; isrequired: string; readonly?: string;
  span: number; sortcode: number; dicid: string; validreg: string; validlen: number | null; content?: string;
  /**内置选项清单 JSON [{label,value}]（fieldtype=11/12） */
  options?: string;
  isNew?: boolean;
  /**流程内联表单专属：绑定变量/默认值绑定（不落表单库，回传流程节点 PARAS.fieldBinds） */
  fieldbinds?: { bind?: string; default?: string };
}
interface GroupModel {
  id: string; name: string;
  /**1普通分组（缺省）、2明细分组（可重复行表格） */
  gtype?: string;
  /**明细分组标识（小写字母开头≤32位；工作流变量 key=表单key.groupkey） */
  groupkey?: string;
  /**1分组只读、0可编辑（缺省） */
  greadonly?: string;
  fields: FieldModel[];
}
/**流程设计上下文：传了即「内联表单模式」（隐藏独立发布、启用字段级绑定、草稿保存后回传绑定） */
interface FlowCtx {
  defineid: string; nodeid: string;
  fieldBinds?: { [fieldkey: string]: { bind?: string; default?: string } };
  /**明细分组绑定（groupkey→数据源上下文变量），回显明细分组用 */
  detailBinds?: { [groupkey: string]: { bind?: string } };
  /**画布实时节点提供者（透传给变量树选择器，变量树与画布即时一致；见 flow_var_choose 同名 prop） */
  livenodes?: (() => unknown[]) | null;
}

const props = defineProps({
  /**内联表单模式：草稿保存后回传字段级绑定汇总（流程设计器写入节点 PARAS） */
  fieldBindsHandle: { type: Function, required: false, default: null },
  /**内联表单模式：草稿保存后回传明细分组绑定（流程设计器写入节点 PARAS.detailBinds） */
  detailBindsHandle: { type: Function, required: false, default: null },
});

const isOpenWin = ref(false);
const defineid = ref('');
const defineName = ref('');
const flowCtx = ref<FlowCtx | null>(null);
const groups = ref<GroupModel[]>([]);
const publishedVersion = ref<number | null>(null);
const previewModel = reactive<{ [key: string]: unknown }>({});

let tempKeySeq = 0;
/**字段弹窗状态：field=编辑对象；createGIdx≠null 时为「新建模式」，saved 后插入该组（取消不产生行） */
const editing = reactive<{ field: FieldModel | null; createGIdx: number | null }>({
  field: null, createGIdx: null,
});

const TYPE_NAMES: { [key: string]: string } = {
  '1': '文本', '2': '多行文本', '3': '数字', '4': '日期',
  '5': '字典单选', '6': '字典多选', '7': '附件', '8': '静态文本',
  '9': '人员选择', '10': '岗位选择', '11': '选项单选', '12': '选项多选',
  '13': '用户详情', '14': '时间', '15': '组织机构选择', '16': '登录名',
  '17': '身份证号', '18': '性别', '19': '学历', '20': '生日', '21': '籍贯',
};
const typeName = (t: string) => TYPE_NAMES[t] || t;

/**打开设计器：按表单定义加载草稿与当前发布版本号；flowCtx=流程内联表单模式 */
const openWin = (payload: { defineid: string; name: string; flowCtx?: FlowCtx }) => {
  defineid.value = payload.defineid;
  defineName.value = payload.name;
  flowCtx.value = payload.flowCtx || null;
  groups.value = [];
  publishedVersion.value = null;
  isOpenWin.value = true;
  loadDraft();
};

/**加载草稿（无草稿后端返回空树；并取当前发布版本号；内联模式回注水字段级绑定） */
const loadDraft = () => {
  farm2Request.submit('api/formversion/draft?defineid=' + defineid.value, RequestTypeEnum.get, null, undefined)
    .then((response) => {
      const data = response.data as { id: string; groups: GroupModel[] };
      groups.value = (data.groups || []).map(g => ({ ...g, fields: g.fields || [] }));
      //明细绑定存在流程节点 PARAS（不在表单库），打开时载入内部映射
      detailBindMap.value = { ...(flowCtx.value?.detailBinds || {}) };
      //字段级绑定存在流程节点 PARAS 里（不在表单库），打开时按 fieldkey 回注到字段对象
      const binds = flowCtx.value?.fieldBinds;
      if (binds) {
        for (const g of groups.value) {
          for (const f of g.fields) {
            if (binds[f.fieldkey]) {
              f.fieldbinds = { ...binds[f.fieldkey] };
            }
          }
        }
      }
      syncKeyHighWater();//草稿字段加载后对齐取号高水位
    }).catch((msg: string) => notice.byError(msg));
  farm2Request.submit('api/formversion/published?defineid=' + defineid.value, RequestTypeEnum.get, null, undefined)
    .then((response) => {
      const data = response.data as { version: number } | null;
      publishedVersion.value = data ? data.version : null;
    }).catch(() => { });
}

/**分组设置弹窗状态：index=null 为新增模式，否则为对应分组下标 */
const groupEditing = reactive<{ open: boolean; index: number | null; name: string; gtype: string; groupkey: string; greadonly: string }>({
  open: false, index: null, name: '', gtype: '1', groupkey: '', greadonly: '0',
});
/**分组标识锁定：编辑「已有标识的明细分组」时禁改（值数据/工作流变量均按标识绑定，同字段标识防呆）；
普通分组转明细（首次产生标识）不锁。打开弹窗时确定，弹窗内切单选不改变 */
const groupKeyLocked = ref(false);

/**新增分组：打开设置弹窗（确认后才插入，取消不产生行） */
const addGroup = () => {
  Object.assign(groupEditing, { open: true, index: null, name: '', gtype: '1', groupkey: '', greadonly: '0' });
  groupKeyLocked.value = false;
};
/**分组设置：回显当前值 */
const openGroupSetting = (gIdx: number) => {
  const g = groups.value[gIdx];
  Object.assign(groupEditing, {
    open: true, index: gIdx, name: g.name, gtype: g.gtype === '2' ? '2' : '1',
    groupkey: g.gtype === '2' ? (g.groupkey || '') : '', greadonly: g.greadonly === '1' ? '1' : '0',
  });
  groupKeyLocked.value = g.gtype === '2' && !!g.groupkey;
};
/**自动生成分组标识：提取名称中英文/数字段转小写下划线连接（有语义）；
纯中文名等无法以小写字母合法开头时 g_+时间编码兜底（格式 ^[a-z][a-z0-9_]{0,31}$） */
const genGroupKey = () => {
  const parts = groupEditing.name.match(/[a-zA-Z0-9]+/g) || [];
  let key = parts.join('_').toLowerCase();
  if (!/^[a-z]/.test(key)) key = '';//数字开头不符合格式，按无名处理
  if (!key) key = 'g_' + Date.now().toString(36);
  groupEditing.groupkey = key.substring(0, 32);
};
/**分组设置确认：名称必填；明细分组标识格式+同树唯一校验 */
const confirmGroup = () => {
  const name = groupEditing.name.trim();
  if (!name) { notice.byError('请填写分组名称'); return; }
  const groupkey = groupEditing.groupkey.trim();
  if (groupEditing.gtype === '2') {
    if (!/^[a-z][a-z0-9_]{0,31}$/.test(groupkey)) {
      notice.byError('明细分组标识须为小写字母开头的字母/数字/下划线(≤32位)');
      return;
    }
    const dup = groups.value.some((g, i) => i !== groupEditing.index && g.gtype === '2' && g.groupkey === groupkey);
    if (dup) { notice.byError('分组标识 ' + groupkey + ' 已被其他明细分组使用'); return; }
  }
  if (groupEditing.index === null) {
    groups.value.push({
      id: 'tmpg' + String(++tempKeySeq).padStart(3, '0'),
      name, gtype: groupEditing.gtype, groupkey: groupEditing.gtype === '2' ? groupkey : '',
      greadonly: groupEditing.greadonly, fields: [],
    });
  } else {
    const g = groups.value[groupEditing.index];
    g.name = name;
    g.gtype = groupEditing.gtype;
    g.groupkey = groupEditing.gtype === '2' ? groupkey : '';
    g.greadonly = groupEditing.greadonly;
  }
  groupEditing.open = false;
};

/**组设置弹窗只读开关 */
const groupReadonlyBool = computed({
  get: () => groupEditing.greadonly === '1',
  set: (v: boolean) => { groupEditing.greadonly = v ? '1' : '0'; },
});

/**当前字段编辑目标是否落在明细分组内（明细分组字段禁附件/不出字段级绑定） */
const editingGroupDetail = computed(() => {
  if (editing.createGIdx !== null) return groups.value[editing.createGIdx]?.gtype === '2';
  if (!editing.field) return false;
  return groups.value.some(g => g.gtype === '2' && g.fields.includes(editing.field as FieldModel));
});
/**当前编辑字段所属分组是否只读（新建看 createGIdx、编辑看字段所属分组）：字段只读强制勾选且不可改 */
const editingGroupReadonly = computed(() => {
  if (editing.createGIdx !== null) return groups.value[editing.createGIdx]?.greadonly === '1';
  if (!editing.field) return false;
  return groups.value.some(g => g.greadonly === '1' && g.fields.includes(editing.field as FieldModel));
});
const removeGroup = (gIdx: number) => {
  ElMessageBox.confirm('删除分组？组内字段将在新版本中停用', '确认', { type: 'warning' })
    .then(() => groups.value.splice(gIdx, 1)).catch(() => { });
}

/**添加字段：直接弹字段属性窗口（新建模式），saved 后才插入组 */
const addField = (gIdx: number) => {
  editing.createGIdx = gIdx;
  editing.field = {
    fieldkey: 'tmp' + String(++tempKeySeq).padStart(3, '0'),
    name: '', fieldtype: '1', isrequired: '0', readonly: '0', span: 1, sortcode: 0,
    dicid: '', validreg: '', validlen: null, content: '', isNew: true,
  };
}
const removeField = (gIdx: number, fIdx: number) => groups.value[gIdx].fields.splice(fIdx, 1);

/**取号高水位（本次会话只增、不因删除下降）：删掉当前最大 f### 字段后，
 * 再新建异类型字段并绑变量时仍取更高号，避免复用"历史版本已占用、当前被删"的同号
 * （同号但类型不同，后端 persistTree 会拒绝）。草稿加载后按现有字段对齐。
 * 注意口径：前端只按当前草稿+高水位取号，后端 maxNewKeySeq 扫的是该定义【全部版本】；
 * 若历史版本号高于草稿（草稿从未有过该字段），极端情况下仍以后端校验为准（安全拒绝、不损数据）。 */
let keyHighWater = 0;
const syncKeyHighWater = () => {
  for (const g of groups.value) {
    for (const f of g.fields) {
      const m = /^f(\d+)$/.exec(f.fieldkey);
      if (m) keyHighWater = Math.max(keyHighWater, Number(m[1]));
    }
  }
};
/**新字段在"保存前"设置变量绑定时，用它分配稳定内部键 f###，避免绑定挂在临时 tmp 键上、保存后错位 */
const nextFieldKey = (): string => {
  syncKeyHighWater();//先对齐当前字段（高水位只增），再取号
  keyHighWater++;
  return 'f' + String(keyHighWater).padStart(3, '0');
};

const editField = (gIdx: number, fIdx: number) => {
  editing.createGIdx = null;
  editing.field = groups.value[gIdx].fields[fIdx];
}
const onFieldSaved = (saved: FieldModel) => {
  if (!editing.field) return;
  //自定义标识与其他字段撞 key 时拒绝（同树唯一；与历史版本冲突由后端保存时校验）
  if (saved.fieldkey !== editing.field.fieldkey || editing.createGIdx !== null) {
    const dup = groups.value.some(g => g.fields.some(f =>
      f.fieldkey === saved.fieldkey && (editing.createGIdx !== null || f !== editing.field)));
    if (dup) {
      notice.byError('字段标识 ' + saved.fieldkey + ' 已被其他字段使用');
      return;
    }
  }
  if (editing.createGIdx !== null) {
    //新建模式：确认后才插入目标组
    groups.value[editing.createGIdx].fields.push(saved);
  } else {
    //编辑模式：editing.field 即树中原对象引用，直接回写（用户可能改了 fieldkey，不能按旧 key 查找）
    Object.assign(editing.field, saved);
  }
  editing.field = null;
  editing.createGIdx = null;
}

/**规范化 SORTCODE（数组下标）并构造提交树；新字段 fieldkey 置空由后端分配 */
const buildPayload = () => {
  const payloadGroups = groups.value.map((g, gIdx) => ({
    id: g.id,
    name: g.name,
    gtype: g.gtype === '2' ? '2' : '1',
    groupkey: g.gtype === '2' ? (g.groupkey || '') : '',
    greadonly: g.greadonly === '1' ? '1' : '0',
    sortcode: gIdx + 1,
    fields: g.fields.map((f, fIdx) => {
      //fieldbinds 是流程节点参数（不落表单库），提交前剥离
      const { isNew, fieldbinds: _fieldbinds, ...rest } = f;
      return {
        ...rest,
        //新字段：tmp### 是未指定标识的临时值（置空由后端自动分配）；用户自定义过的标识直接提交
        fieldkey: (isNew && f.fieldkey.startsWith('tmp')) ? '' : f.fieldkey,
        sortcode: fIdx + 1,
      };
    }),
  }));
  return payloadGroups;
}

/**保存草稿 / 发布（返回是否成功；保存并关闭据此决定是否关窗） */
const save = async (publish: boolean): Promise<boolean> => {
  if (publish) {
    try {
      await ElMessageBox.confirm('将保存并发布为新版本，发布后使用该表单的页面按新版本展示。确认？',
        '发布确认', { type: 'warning', confirmButtonText: '保存并发布' });
    } catch { return false; }
  }
  const tree = { groups: buildPayload() };
  const url = 'api/formversion/' + (publish ? 'publish' : 'draft') + '?defineid=' + defineid.value;
  const method = publish ? RequestTypeEnum.post : RequestTypeEnum.put;
  try {
    const response = await farm2Request.submit(url, method, null, tree);
    if (publish) {
      const result = response.data as { version: number };
      publishedVersion.value = result.version;
      notice.bySuccess('已发布 v' + result.version);
    } else {
      notice.bySuccess('草稿已保存');
      reportFieldBinds();//内联表单模式：字段级绑定回传流程设计器（写节点 PARAS.fieldBinds）
      reportDetailBinds();//明细分组绑定回传（写节点 PARAS.detailBinds）
    }
    loadDraft();//用后端返回（含正式ID/key）替换
    return true;
  } catch (msg) {
    notice.byError(msg as string);
    return false;
  }
};

/**保存草稿成功后关窗（校验/保存失败留在窗内继续改） */
const saveAndClose = async () => {
  if (await save(false)) {
    isOpenWin.value = false;
  }
};

/**发布成功后关窗（save(true) 内含发布确认弹窗；取消/失败留在窗内） */
const publishAndClose = async () => {
  if (await save(true)) {
    isOpenWin.value = false;
  }
};

/**明细分组绑定（groupkey→数据源变量）；打开时从 flowCtx.detailBinds 初始化，回显分组自动写入 */
const detailBindMap = ref<{ [groupkey: string]: { bind?: string } }>({});

/**内联表单模式：明细绑定回传调用方（仅保留当前明细分组且有 bind 者，剔除已删组残留） */
const reportDetailBinds = () => {
  if (!flowCtx.value || typeof props.detailBindsHandle !== 'function') return;
  const currentDetailKeys = new Set(
    groups.value.filter(g => g.gtype === '2').map(g => g.groupkey || ''));
  const result: { [groupkey: string]: { bind?: string } } = {};
  for (const [gk, v] of Object.entries(detailBindMap.value)) {
    if (currentDetailKeys.has(gk) && v.bind) result[gk] = { bind: v.bind };
  }
  props.detailBindsHandle(result);
};

/**内联表单模式：汇总字段级绑定 {fieldkey:{bind,default}} 回传调用方（仅保留有值的字段） */
const reportFieldBinds = () => {
  if (!flowCtx.value || typeof props.fieldBindsHandle !== 'function') return;
  const binds: { [fieldkey: string]: { bind?: string; default?: string } } = {};
  for (const g of groups.value) {
    for (const f of g.fields) {
      if (f.fieldbinds && (f.fieldbinds.bind || f.fieldbinds.default)) {
        binds[f.fieldkey] = {
          bind: f.fieldbinds.bind || undefined,
          default: f.fieldbinds.default || undefined,
        };
      }
    }
  }
  props.fieldBindsHandle(binds);
};

//---------------- 复制/回显分组（仅内联表单模式） ----------------
const { hasPerm } = usePermission();
/**有表单定义查询权限时，【复制分组】候选扩到全部表单（跨流程/独立表单）；无权限保持本流程节点（现状行为）。
 * computed 而非快照：用户信息晚就绪时 hasPerm 先 false，反应式可随后续加载纠正 */
const canQueryAllForms = computed(() => hasPerm('formDefine.query'));
/**有流程定义查询权限时可按"流程→节点表单"归组；无权限则跨流程表单平铺到"其他流程表单"组 */
const canQueryFlows = computed(() => hasPerm('flowDefine.query'));
interface SourceForm {
  defineid: string; formkey: string; name: string;
  /**源节点 PARAS.fieldBinds（回显时继承源字段已绑变量） */
  fieldBinds?: { [fieldkey: string]: { bind?: string; default?: string } };
}
interface CopyGroupNode extends GroupModel {
  tmpId: string; checked: boolean;
}
/**级联面板容器（默认展开模拟点击的查找范围限定用） */
const copyPanelRef = ref<HTMLElement | null>(null);
const groupCopy = reactive({
  open: false,
  mode: 'copy' as 'copy' | 'echo',
  sources: [] as SourceForm[],
  /**复制模式专属：全部表单定义候选（跨流程/独立表单；关联分组绑源变量仅限同流程上下文，不开放） */
  remoteSources: [] as SourceForm[],
  /**复制模式专属：流程清单（级联按流程归组节点表单用） */
  flows: [] as { id: string; name: string; flowkey: string }[],
  /**复制模式专属：级联面板关键字过滤词 */
  filterWord: '',
  remoteLoading: false,
  sourceDefineId: '',
  sourceFormKey: '',
  sourceGroups: [] as CopyGroupNode[],
  loading: false,
});

const openGroupCopy = (mode: 'copy' | 'echo') => {
  groupCopy.open = true;
  groupCopy.mode = mode;
  groupCopy.sourceDefineId = '';
  groupCopy.sourceFormKey = '';
  groupCopy.sourceGroups = [];
  groupCopy.remoteSources = [];
  groupCopy.flows = [];
  groupCopy.filterWord = '';
  groupCopy.sources = loadCopySources();
  if (mode === 'copy' && canQueryAllForms.value) loadRemoteSources();
  //默认展开「本流程节点」分支：EP 级联面板无展开 API（父级非叶子不会被 syncMenuState 展开），
  //模拟点击左列首节点（本流程节点恒排第一）；父级不可选中，点击仅展开不污染选中值。
  //查找范围限定本实例面板 ref（弹窗 append-to-body 关闭后 DOM 残留，全文档选择器可能点中隐藏残留）
  if (mode === 'copy' && groupCopy.sources.length) {
    nextTick(() => {
      const first = copyPanelRef.value?.querySelector(
        '.el-cascader-menu .el-cascader-node') as HTMLElement | null;
      first?.click();
    });
  }
};

/**复制模式：拉全部表单定义作跨流程/独立表单候选（排除当前表单与本流程画布已列，去重；DataResult 行为大写列）；
 * 并行拉流程清单供级联归组（无 flowDefine.query 权限时跳过，跨流程表单平铺到"其他流程表单"组） */
const loadRemoteSources = () => {
  groupCopy.remoteLoading = true;
  const excluded = new Set(groupCopy.sources.map(s => s.defineid));
  excluded.add(defineid.value);
  //DBSort.SORT_TYPE 枚举只认大写 ASC/DESC
  const formsReq = farm2Request.search('api/formdefine/query', {
    page: 1, pageSize: 500,
    sorts: [{ field: 'FORMKEY', sort_type: 'ASC' }],
  });
  //流程清单允许缺失（缺失时跨流程表单平铺到"其他流程表单"兜底组），失败不连坐表单候选
  const flowsReq = canQueryFlows.value
    ? farm2Request.search('api/flowdefine/query', { page: 1, pageSize: 500 })
      .catch(() => null as DataResult | null)
    : Promise.resolve(null as DataResult | null);
  Promise.all([formsReq, flowsReq]).then(([formsResult, flowsResult]) => {
    //候选截断显式提示：表单总数超过单页上限时不再静默（量级遥远但堵"静默截断"缺口）
    if ((formsResult.totalSize ?? 0) > 500) {
      notice.byInfo(`表单数量较多（共 ${formsResult.totalSize} 个），候选已截断为前 500 个，请用上方关键字筛选定位源表单`);
    }
    const rows = (formsResult.data || []) as { ID: string; NAME: string; FORMKEY: string }[];
    groupCopy.remoteSources = rows
      .filter(r => !excluded.has(r.ID))
      .map(r => ({ defineid: r.ID, formkey: r.FORMKEY || '', name: r.NAME || r.FORMKEY }));
    groupCopy.flows = ((flowsResult?.data || []) as { ID: string; NAME: string; FLOWKEY: string }[])
      .map(r => ({ id: r.ID, name: r.NAME || r.FLOWKEY, flowkey: r.FLOWKEY || '' }));
  }).catch((msg: Error) => notice.byError(msg.message))
    .finally(() => { groupCopy.remoteLoading = false; });
};

/**内联表单 KEY=FLOW_<流程KEY>_<节点ID>：按流程 KEY 最长前缀匹配归属流程（流程 KEY 可含下划线，须最长匹配消歧）。
 * 已知歧义：节点 ID 清洗后也可含下划线（如流程 KPI 的节点 2026_REVIEW 与流程 KPI_2026 的节点 REVIEW 同 KEY），
 * 恒归最长前缀流程——仅影响面板分组展示，不影响查找（可筛选）与复制结果，不根治 */
const matchOwnerFlow = (formkey: string) => {
  let hit: (typeof groupCopy.flows)[number] | null = null;
  for (const f of groupCopy.flows) {
    if (formkey.startsWith('FLOW_' + f.flowkey + '_')
      && (!hit || f.flowkey.length > hit.flowkey.length)) hit = f;
  }
  return hit;
};

interface CopyCascaderOption { value: string; label: string; children?: CopyCascaderOption[] }
/**复制分组级联选项：本流程节点 → 各流程（节点表单）→ 未识别流程的流程表单 → 独立表单 */
const copyCascaderOptions = computed<CopyCascaderOption[]>(() => {
  const toLeaf = (s: SourceForm): CopyCascaderOption =>
    ({ value: s.defineid, label: s.name + '（' + s.formkey + '）' });
  const opts: CopyCascaderOption[] = [];
  if (groupCopy.sources.length) {
    opts.push({ value: '__local', label: '本流程节点', children: groupCopy.sources.map(toLeaf) });
  }
  const byFlow = new Map<string, SourceForm[]>();
  const unmatched: SourceForm[] = [];
  const standalone: SourceForm[] = [];
  for (const f of groupCopy.remoteSources) {
    if (!f.formkey.startsWith('FLOW_')) { standalone.push(f); continue; }
    const flow = matchOwnerFlow(f.formkey);
    if (flow) {
      const arr = byFlow.get(flow.id) || [];
      arr.push(f);
      byFlow.set(flow.id, arr);
    } else unmatched.push(f);
  }
  for (const flow of groupCopy.flows) {
    const arr = byFlow.get(flow.id);
    if (arr?.length) opts.push({ value: 'flow:' + flow.id, label: flow.name, children: arr.map(toLeaf) });
  }
  if (unmatched.length) {
    opts.push({ value: '__otherflow', label: '其他流程表单', children: unmatched.map(toLeaf) });
  }
  if (standalone.length) {
    opts.push({ value: '__standalone', label: '独立表单', children: standalone.map(toLeaf) });
  }
  return opts;
});

/**关键字实时过滤：分支名命中整支保留，否则只留命中叶子（大小写不敏感） */
const filteredCopyOptions = computed<CopyCascaderOption[]>(() => {
  const kw = groupCopy.filterWord.trim().toLowerCase();
  if (!kw) return copyCascaderOptions.value;
  const match = (label: string) => label.toLowerCase().includes(kw);
  const result: CopyCascaderOption[] = [];
  for (const branch of copyCascaderOptions.value) {
    if (match(branch.label)) { result.push(branch); continue; }
    const leaves = (branch.children || []).filter(l => match(l.label));
    if (leaves.length) result.push({ ...branch, children: leaves });
  }
  return result;
});

/**两候选池合并查找（本流程节点 + 全部表单） */
const findCopySource = (fid: string): SourceForm | undefined =>
  groupCopy.sources.find(s => s.defineid === fid)
  || groupCopy.remoteSources.find(s => s.defineid === fid);

/**从画布内存提取其他节点引用的表单候选（去重、排除当前表单；无需后端新接口） */
const loadCopySources = (): SourceForm[] => {
  const result: SourceForm[] = [];
  const seen = new Set<string>();
  const liveNodes = (flowCtx.value?.livenodes?.() || []) as
    { title: string; paras: string }[];
  for (const n of liveNodes) {
    let paras: {
      formDefineId?: string; formKey?: string; formName?: string;
      fieldBinds?: SourceForm['fieldBinds']
    } = {};
    try { paras = n.paras ? JSON.parse(n.paras) : {}; } catch { continue; }
    const fid = paras.formDefineId;
    if (!fid || fid === defineid.value || seen.has(fid)) continue;
    seen.add(fid);
    result.push({
      defineid: fid, formkey: paras.formKey || '',
      name: paras.formName || n.title, fieldBinds: paras.fieldBinds,
    });
  }
  return result;
};

/**选源表单：加载其草稿树列分组（草稿=设计中最新内容） */
const onCopySourceChange = (fid: string) => {
  groupCopy.sourceGroups = [];
  groupCopy.sourceFormKey = findCopySource(fid)?.formkey || '';
  if (!fid) return;
  groupCopy.loading = true;
  //readonly=1 只读预览：无草稿的源表单直接返回发布树，不在其定义下静默建草稿行（跨流程候选后触发面扩大）
  farm2Request.submit('api/formversion/draft?defineid=' + fid + '&readonly=1',
    RequestTypeEnum.get, null, undefined)
    .then((response) => {
      //竞态防护：快速连点时慢响应不覆盖后选表单的分组列表
      if (groupCopy.sourceDefineId !== fid) return;
      const data = response.data as { groups?: GroupModel[] };
      let seq = 0;
      groupCopy.sourceGroups = (data.groups || []).map(g => ({
        ...g, gtype: g.gtype === '2' ? '2' : '1', fields: g.fields || [],
        tmpId: 'cs' + String(++seq), checked: false,
      }));
    }).catch((msg: Error) => notice.byError(msg.message))//farm2Request reject 的是 Error 对象
    .finally(() => { groupCopy.loading = false; });
};

const confirmGroupCopy = () => {
  const selected = groupCopy.sourceGroups.filter(g => g.checked);
  if (!selected.length) { notice.byError('请勾选要拷贝的分组'); return; }
  const sourceForm = findCopySource(groupCopy.sourceDefineId);
  const errors: string[] = [];
  for (const src of selected) {
    try { copyOneGroup(src, sourceForm as SourceForm); }
    catch (e) { errors.push((e as Error).message); }
  }
  if (errors.length) { notice.byError(errors.join('；')); return; }
  notice.bySuccess(groupCopy.mode === 'copy' ? '分组已复制' : '回显分组已添加');
  groupCopy.open = false;
};

/**执行单组拷贝：复制=结构原样（key 冲突加后缀）；回显=整组只读+绑定源变量 */
const copyOneGroup = (src: CopyGroupNode, sourceForm: SourceForm) => {
  const isEcho = groupCopy.mode === 'echo';
  const srcDetail = src.gtype === '2';
  const usedFieldKeys = new Set(groups.value.flatMap(g => g.fields.map(f => f.fieldkey)));
  const usedGroupKeys = new Set(groups.value
    .filter(g => g.gtype === '2').map(g => g.groupkey || ''));
  //明细分组 groupkey：回显保持源标识（冲突报错——改名后源行数据取不到），复制加后缀
  let newGroupKey = '';
  if (srcDetail) {
    const origGk = src.groupkey || '';
    if (isEcho) {
      if (usedGroupKeys.has(origGk)) {
        throw new Error('明细分组「' + src.name + '」标识 ' + origGk
          + ' 与当前表单冲突（回显需保持源标识，请改用复制分组）');
      }
      newGroupKey = origGk;
    } else {
      newGroupKey = nextIdentifier(origGk, usedGroupKeys);
    }
  }
  const newGroup: GroupModel = {
    id: 'tmpg' + String(++tempKeySeq).padStart(3, '0'),
    name: src.name,
    gtype: srcDetail ? '2' : '1',
    groupkey: srcDetail ? newGroupKey : '',
    greadonly: isEcho ? '1' : (src.greadonly === '1' ? '1' : '0'),
    fields: [],
  };
  for (const srcField of src.fields) {
    const origFk = srcField.fieldkey;
    let newFk = origFk;
    if (usedFieldKeys.has(origFk)) {
      if (isEcho && srcDetail) {
        throw new Error('明细「' + src.name + '」列标识 ' + origFk
          + ' 与当前表单字段冲突（回显需保持源列标识）');
      }
      newFk = nextIdentifier(origFk, usedFieldKeys);
    }
    usedFieldKeys.add(newFk);
    const newField: FieldModel = {
      ...srcField,
      fieldkey: newFk, isNew: true, fieldbinds: undefined,
    };
    //普通回显分组：字段绑定源变量（源节点自绑则继承，否则 源formKey.源fieldkey）；静态文本无值不绑
    if (isEcho && !srcDetail && srcField.fieldtype !== '8') {
      const inherited = sourceForm.fieldBinds?.[origFk]?.bind;
      newField.fieldbinds = { bind: inherited || (groupCopy.sourceFormKey + '.' + origFk) };
    }
    newGroup.fields.push(newField);
  }
  groups.value.push(newGroup);
  //回显明细：整组绑定写入（M4.2 装配取该变量行数组；保存草稿后随 detailBinds 回传节点）
  if (isEcho && srcDetail) {
    detailBindMap.value[newGroupKey] = {
      bind: groupCopy.sourceFormKey + '.' + (src.groupkey || ''),
    };
  }
};

/**标识符加数字后缀消歧（amount→amount_2；触达 32 位上限先截断原名） */
const nextIdentifier = (key: string, used: Set<string>): string => {
  if (!used.has(key)) return key;
  let i = 2;
  let base = key;
  const suffixLen = () => ('_' + i).length;
  if (base.length + suffixLen() > 32) base = base.substring(0, 32 - suffixLen());
  while (used.has(base + '_' + i)) {
    i++;
    if (key.length + ('_' + i).length > 32) base = base.substring(0, 32 - ('_' + i).length);
  }
  return base + '_' + i;
};

/**预览：注入 SORTCODE（未保存也按当前顺序展示） */
const previewGroups = computed(() => buildPayload());

defineExpose({ openWin });
</script>
<style scoped>
/*弹窗内高度链：固定高度容器，自身不滚动（overflow hidden）*/
.design-main {
  display: flex;
  flex-direction: column;
  height: 78vh;
  min-height: 0;
  overflow: hidden;
  margin-left: 20px;
}

/*工具栏：固定不缩不滚动*/
.toolbar {
  flex-shrink: 0;
  margin-bottom: 14px;
}

/*内容行：占满剩余高度，两列在其内各自滚动*/
.content-row {
  flex: 1;
  min-height: 0;
  flex-wrap: nowrap;
  width: 100%;
  margin: 0 auto;
}

/*区域列：固定标题 + 独立滚动的内容体*/
.area-col {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  overflow: hidden;
}

/*区域标题基础：编辑/预览两侧靠修饰符差异化配色，强化「可操作 vs 只读」认知*/
.area-title {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 4px;
  margin-bottom: 10px;
  border-radius: 8px;
  margin-top: 8px;

}

.area-title--edit .area-title-icon {
  color: var(--el-color-primary);
}

.area-title-icon {
  font-size: 16px;
  flex-shrink: 0;
}

.area-title-text {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: baseline;
  gap: 8px;
}

.area-title-main {
  font-size: 14px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.area-title-sub {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.area-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  /*左右各自内部滚动，标题不随内容滚动*/
  padding-right: 8px;
  padding-bottom: 24px;
}

/*预览区内容体：浅灰画布（打印预览隐喻）自身不滚动，窗口整体常驻可见*/
.area-body--preview {
  background: var(--el-fill-color-light);
  border-radius: 8px;
  padding: 14px;
  display: flex;
  align-items: flex-start;
  /*窗口高度随内容，不撑满画布*/
  overflow-y: auto;
  /*内容超过画布高度时由灰画布滚动*/
}

.version-tip {
  margin-left: 10px;
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

.inline-tip {
  margin-left: 10px;
  font-size: 12px;
  color: var(--el-color-warning);
}

.group-card {
  border: 1px solid var(--el-border-color);
  border-left: 3px solid var(--el-color-primary-light-5);
  /*主色左边条：标识可编辑卡片*/
  border-radius: 8px;
  margin-bottom: 10px;
  background: var(--el-bg-color);
  overflow: hidden;
  /*卡片头底色不溢出圆角*/
}

/*分组卡片头：通栏浅灰底+下边框，与字段列表明确分层*/
.group-header {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 12px;
  background: var(--el-fill-color-light);
  border-bottom: 1px solid var(--el-border-color-lighter);
  min-width: 0;
}

.group-body {
  padding: 10px 12px;
}

.group-name {
  width: 160px;
  flex-shrink: 1;
  min-width: 80px;
}

.field-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 4px;
  border: 1px dashed var(--el-border-color-light);
  border-radius: 6px;
  margin-bottom: 6px;
  background: var(--el-fill-color-blank);
  min-width: 0;
  /*允许 flex 收缩，否则按钮总宽撑出横向滚动条*/
}

.field-name {
  flex: 1;
  font-size: 13px;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.drag-handle {
  cursor: move;
  color: var(--el-text-color-secondary);
}

.field-empty,
.group-empty {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  padding: 6px 2px;
}

.group-type-tag {
  flex-shrink: 0;
}

.key-input-row {
  display: flex;
  gap: 8px;
  width: 100%;
}
.group-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  line-height: 1.5;
  margin-top: 2px;
  margin-left: 4px;
}

.drag-ghost {
  opacity: 0.5;
  background: var(--el-color-primary-light-9);
}

/*分组操作行：新增（虚线主按钮）+复制/回显 */
.group-add-row {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.group-add-row .el-button {
  width: 100%;
  margin-left: 0;
}

.add-group-btn {
  border-style: dashed;
}

/*拷贝弹窗：源表单内嵌级联面板 + 关键字过滤框*/
.copy-source-panel {
  width: 100%;
}

/*级联面板白底（弹窗体是灰底，面板菜单默认透明会透出灰）*/
.copy-source-panel :deep(.el-cascader-panel),
.copy-source-panel :deep(.el-cascader-menu) {
  background: #fff;
  padding:4px 0px;
  padding-bottom: 6px;
}

/*EP 面板默认 width:fit-content（按内容撑宽，长标识会顶出弹窗）→ 锁容器宽；
  列等分剩余空间，左列（短流程名）收窄 38%，右列留给长表单标签*/
.copy-source-panel :deep(.el-cascader-panel) {
  width: 100%;
}

.copy-source-panel :deep(.el-cascader-menu) {
  min-width: 0;
  flex: 1 1 0;
}

.copy-source-panel :deep(.el-cascader-menu:first-child) {
  flex: 0 0 38%;
}

.copy-source-panel :deep(.el-cascader-node__label) {
  overflow: hidden;
  text-overflow: ellipsis;
}

.copy-source-filter {
  margin-bottom: 6px;
}

/*级联左列特殊分组（本流程节点/独立表单）强调：橙色加粗，避开 EP 选中态的"主题蓝+加粗"；
  "其他流程表单"兜底组刻意不强调（属异常归组而非入口分组）*/
.copy-branch {
  color: var(--el-color-warning);
  font-weight: 600;
}

/*左列（流程/分组）选中态去色去粗、改浅蓝底标识当前展开分支：
  不与特殊分组橙色强调互抢；右列表单叶子的选中样式（✓+蓝粗）保留*/
.copy-source-panel :deep(.el-cascader-menu:first-child) .el-cascader-node.in-active-path,
.copy-source-panel :deep(.el-cascader-menu:first-child) .el-cascader-node.is-selectable.in-checked-path,
.copy-source-panel :deep(.el-cascader-menu:first-child) .el-cascader-node.is-active {
  color: var(--el-cascader-menu-text-color);
  font-weight: normal;
  background-color: var(--el-color-primary-light-9);
}

/*拷贝弹窗：源分组复选纵向排列*/
.copy-groups {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-height: 60px;
}

.copy-group-item {
  display: flex;
  gap: 6px;
  padding: 6px 8px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  background: var(--el-fill-color-blank);
  /*EP checkbox 自带 margin-right/inline-flex，stretch 按外边距盒计算致视觉长短不一；锁死等宽*/
  width: 100%;
  box-sizing: border-box;
  margin-right: 0;
  margin-left: 0;
}

.copy-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  line-height: 1.6;
}

.add-group-btn:hover {
  color: var(--el-color-primary);
  border-color: var(--el-color-primary);
}

/*预览「纸张」：白色卡片+投影+仿窗口栏，模拟展示窗口；高度随内容伸缩，超高时由外层灰画布滚动*/
.preview-window {
  display: flex;
  flex-direction: column;
  width: 100%;
  min-width: 0;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  background: var(--el-bg-color);
  box-shadow: var(--el-box-shadow-light);
}

.preview-window-bar {
  flex-shrink: 0;
  /*窗口栏固定，不随内容滚动*/
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 8px 12px;
  background: var(--el-fill-color);
  border-bottom: 1px solid var(--el-border-color-lighter);
  border-radius: 8px 8px 0 0;
}

.preview-dot {
  width: 10px;
  height: 10px;
  border-radius: 50%;
  flex-shrink: 0;
}

.preview-dot--danger {
  background: var(--el-color-danger);
}

.preview-dot--warning {
  background: var(--el-color-warning);
}

.preview-dot--success {
  background: var(--el-color-success);
}

.preview-window-name {
  flex: 1;
  text-align: center;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  /*补偿左侧三个圆点宽度，使标题视觉居中*/
  margin-right: 36px;
}

.preview-window-body {
  padding: 12px;
}

.preview-empty {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  text-align: center;
  padding: 18px 0;
}
</style>
