<template>
  <el-dialog v-model="isOpenWin" :title="isCreate ? '新建流程' : '修改流程'" width="680px" append-to-body
    :close-on-click-modal="false" style="background-color: var(--el-skc-theme-body-back-c);">
    <el-form :model="form" label-width="98px">
      <el-form-item label="流程名称" required>
        <el-input v-model="form.name" maxlength="64" />
      </el-form-item>
      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item label="流程标识" required>
            <el-input v-model="form.flowkey" :disabled="!isCreate" maxlength="64" placeholder="大写字母/数字/下划线">
              <template #append>
                <el-button icon="MagicStick" v-if="isCreate" type="primary" plain title="按流程名称自动生成" @click="genKey" />
              </template>
            </el-input>
            <div class="key-tip">全局唯一标识，保存后不可修改</div>
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="业务类型">
            <el-select v-model="form.portalTypes" multiple collapse-tags collapse-tags-tooltip placeholder="空=普通流程"
              style="width: 100%">
              <!--禁用分组仅回显存量已选值（可取消勾选、不可新选），防幽灵 key 裸显-->
              <el-option v-for="t in portalTypeOptions" :key="t.key" :value="t.key"
                :label="t.state === '1' ? t.name : t.name + '（已禁用）'" :disabled="t.state !== '1'" />
            </el-select>
            <div class="key-tip">勾选后进入门户待办分组（分组可在「业务分组定义」中维护），可多选</div>
          </el-form-item>
        </el-col>
      </el-row>
      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item label="所属分类">
            <el-tree-select :key="ctgTreeKey" v-model="form.categoryid" :props="{ label: 'NAME', isLeaf: 'isLeaf' }"
              node-key="ID" lazy :load="loadCtgNodes" check-strictly :render-after-expand="false"
              :default-expanded-keys="['NONE', ...ctgPath]" style="width: 100%" placeholder="流程分类=未分类"
              @change="form.sortcode = 0" />
            <!--改分类后旧位次数值无参照意义：清零=自动排新分类末尾（0 语义），要指定位次请重填排序号-->
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="流程图标">
            <Ep_icon_picker v-model="form.icon" />
          </el-form-item>
        </el-col>
      </el-row>
      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item label="发起范围">
            <el-radio-group v-model="form.scopetype" @change="scopeItems = []">
              <el-radio value="0">全体</el-radio>
              <el-radio value="1">角色</el-radio>
              <el-radio value="2">岗位</el-radio>
            </el-radio-group>
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="状态">
            <el-radio-group v-model="form.state">
              <el-radio value="1">启用</el-radio>
              <el-radio value="0">停用</el-radio>
            </el-radio-group>
          </el-form-item>
        </el-col>
      </el-row>
      <el-form-item v-if="form.scopetype !== '0'" label="范围目标">
        <div class="scope-choose-area">
          <el-button type="primary" plain icon="Plus" size="small" class="scope-choose-btn" :loading="scopeNameLoading"
            @click="form.scopetype === '1' ? roleChooseRef?.openWin() : positionChooseRef?.openWin(true)">
            {{ form.scopetype === '1' ? '选择角色' : '选择岗位' }}
          </el-button>
          <el-tag v-for="item in scopeItems" :key="item.key" closable type="primary" effect="plain" class="scope-tag"
            @close="removeScopeItem(item.key)">{{ item.name }}</el-tag>
          <span v-if="scopeItems.length === 0" class="key-tip">尚未选择</span>
        </div>
        <div class="key-tip" style="border-top: 1px solid #e4e7ed;">流程可见范围按此过滤；角色存 KEYID、岗位存 ID（岗位无业务编码唯一约束）；
          范围解析：角色由权限体系判定，HR 岗位按任职台账命中在职员工</div>
      </el-form-item>
      <el-form-item label="任职状态">
        <el-checkbox-group v-model="form.empstatus">
          <el-checkbox v-for="opt in STATUS_OPTIONS" :key="opt.value" :value="opt.value">{{ opt.label }}</el-checkbox>
        </el-checkbox-group>
        <div class="key-tip">勾选后仅该任职状态的员工可发起，一个都不勾=不限制（所有状态可用）</div>
      </el-form-item>
      <el-form-item label="标题模板">
        <div class="key-input-row">
          <el-input ref="titletplInputRef" v-model="form.titletpl" maxlength="256"
            placeholder="占位符 {变量key} 运行时从流程上下文取值；" />
          <el-button type="primary" plain style="margin-left: 0px;" icon="MagicStick"
            @click="varChooseRef?.openWin(true)">插入变量</el-button>
        </div>
      </el-form-item>
      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item label="发起介绍">
            <el-radio-group v-model="form.startintro">
              <el-radio value="0">不展示</el-radio>
              <el-radio value="1">展示</el-radio>
            </el-radio-group>
            <div class="key-tip">开启后，用户发起时先看到流程介绍页（流程图+基本信息+流程描述），再填写启动表单</div>
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="排序号">
            <el-input-number v-model="form.sortcode" :min="0" :max="99999" :precision="0" style="width: 100%" />
            <div class="key-tip">目标位次（1=同分类最前），其余流程自动让位重排；0=自动排到同分类末尾</div>
          </el-form-item>
        </el-col>
      </el-row>
      <el-form-item label="备注">
        <el-input v-model="form.note" type="textarea" :rows="2" maxlength="256" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="isOpenWin = false">取消</el-button>
      <el-button type="primary" @click="submit">保存</el-button>
    </template>
  </el-dialog>

  <!--角色选择窗口（左侧角色类别树+多选，返回 KEYID 数组）-->
  <Role_choose ref="roleChooseRef" :choosehandle="onRolesChosen"></Role_choose>
  <!--岗位选择窗口（左侧机构树+多选，返回 {ID,NAME,CODE} 数组）-->
  <Hrposition_choose_win ref="positionChooseRef" :choosehandle="onPositionsChosen"></Hrposition_choose_win>
  <!--标题模板插入变量（变量树选择器；新流程传 NONE 只出系统变量组）-->
  <Flow_var_choose ref="varChooseRef" :defineid="form.id || 'NONE'" :choosehandle="onVarInsert" />
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//流程定义新增/编辑弹窗：KEY 仅新建时可填（保存后只读，防业务绑定失效）；发起范围三选一+目标多选
import { reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import farmClientUtils from '@/hook/farmClientUtils';
import notice from '@/components/msg/FarmNotice';
import Role_choose from '@/views/system/role/role_choose.vue';
import Hrposition_choose_win from '@/views/back_console/hr/hrposition/components/hrposition_choose_win.vue';
import Flow_var_choose from '@/components/datas/flow_var_choose.vue';
import Ep_icon_picker from '@/components/datas/ep_icon_picker.vue';
import { STATUS_OPTIONS } from '@/views/back_console/hr/utils/empStatusOptions';

interface DefineRow {
  ID: string; NAME: string; FLOWKEY: string; SCOPETYPE: string; SCOPEKEYS: string;
  TITLETPL: string; CATEGORYID: string; STATE: string; NOTE: string; ICON?: string; PORTALTYPES?: string;
  STARTINTRO?: string; SORTCODE?: number; EMPSTATUS?: string;
}

interface PortalTypeOption { key: string; name: string; state: string }

const emit = defineEmits(['saved']);
const isOpenWin = ref(false);
const isCreate = ref(true);
const form = reactive({
  id: '', name: '', flowkey: '', scopetype: '0',
  titletpl: '', categoryid: 'NONE', state: '1', note: '', icon: '',
  portalTypes: [] as string[], startintro: '0', sortcode: 0,
  //任职状态码多选（0未入职/1试用/2正式/3离职/4退休）；空数组=不限制，提交时拼逗号串
  empstatus: [] as string[],
});

//---------------- 业务类型（门户待办分组用；flow_biztype 动态分组表，每次开窗重载——维护弹窗改完即生效；失败不阻塞编辑） ----------------
const portalTypeOptions = ref<PortalTypeOption[]>([]);
const loadPortalTypeOptions = () => {
  farm2Request.submit('api/flowdefine/portaltypes', RequestTypeEnum.post)
    .then((resp) => { portalTypeOptions.value = (resp.data || []) as PortalTypeOption[]; })
    .catch((e) => {
      //不阻塞编辑（已打标值仍以 key 文本回显并原样保存），仅留降级痕迹便于排查
      console.warn('业务类型选项加载失败，本次开窗使用空选项', e);
      portalTypeOptions.value = [];
    });
};

//---------------- 所属分类（懒加载树选择；根节点「流程分类」=未分类 NONE） ----------------
interface CtgNode { ID: string; NAME: string; isLeaf: boolean }
const ctgTreeKey = ref(0);//树选择器刷新key（路径到位后强制重挂载，蓝本 user_form_data 机构树）
const ctgPath = ref<string[]>([]);//编辑回显时的分类祖先展开路径
const loadCtgNodes = (node: { level: number; data: CtgNode }, resolve: (data: CtgNode[]) => void) => {
  const rules = node.level === 0 ? [] : [{ key: 'parentid', value: node.data.ID, compara: '=' }];
  farm2Request.search('api/flowcategory/tree', { rules }, undefined)
    .then((result) => resolve((result?.data || []) as CtgNode[]))
    .catch(() => resolve([]));
};

/**回显时加载分类祖先路径：懒加载树沿 default-expanded-keys 自动展开到目标节点后 label 才能解析
（/path 返回实体 JSON 为小写 id，区别于 /tree 的 DataResult 大写行——蓝本 user_form_data 同取 node.id） */
const loadCtgPath = () => {
  ctgPath.value = [];
  if (form.categoryid && form.categoryid !== 'NONE') {
    farmClientUtils.postList('api/flowcategory/path', { id: form.categoryid }, (list: []) => {
      ctgPath.value = (list as { id: string }[]).map(n => n.id);
      ctgTreeKey.value++;
    });
  } else {
    ctgTreeKey.value++;
  }
};

//---------------- 范围目标（已选标签+弹窗选择；角色存 KEYID、岗位存 ID） ----------------
interface ScopeItem { key: string; name: string }
const scopeItems = ref<ScopeItem[]>([]);
const scopeNameLoading = ref(false);
const roleChooseRef = ref<InstanceType<typeof Role_choose>>();
const positionChooseRef = ref<InstanceType<typeof Hrposition_choose_win>>();

const removeScopeItem = (key: string) => {
  scopeItems.value = scopeItems.value.filter(i => i.key !== key);
};

/**追加已选项（按 key 去重） */
const appendScopeItems = (items: ScopeItem[]) => {
  const exists = new Set(scopeItems.value.map(i => i.key));
  scopeItems.value = [...scopeItems.value, ...items.filter(i => !exists.has(i.key))];
};

/**反查名称：小表全量加载（前 500 行）后按 KEYID/ID 客户端映射；查不到时回退显示 key 本身。
（不能用 compara='in' 批量查：后端 wipeVirus_compara 白名单不含 IN，会被注入防护拦截） */
const fetchScopeNames = (scopetype: string, keys: string[]): Promise<ScopeItem[]> => {
  if (keys.length === 0) { return Promise.resolve([]); }
  const url = scopetype === '1' ? 'api/role/queryByPop' : 'api/hrposition/query';
  return farm2Request.search(url, { page: 1, pageSize: 500 }, undefined)
    .then((result) => {
      const rows = (result?.data || []) as { ID?: string; NAME?: string; KEYID?: string }[];
      const nameMap = new Map(rows.map(r => [(scopetype === '1' ? r.KEYID : r.ID) || '', r.NAME || '']));
      return keys.map(k => ({ key: k, name: nameMap.get(k) || k }));
    }).catch(() => keys.map(k => ({ key: k, name: k })));
};

/**角色选择回调（返回 KEYID 数组，需反查名称） */
const onRolesChosen = (keys: string[]) => {
  const newKeys = keys.filter(k => !scopeItems.value.some(i => i.key === k));
  scopeNameLoading.value = true;
  fetchScopeNames('1', newKeys)
    .then(items => appendScopeItems(items))
    .finally(() => { scopeNameLoading.value = false; });
};

/**岗位选择回调（返回行数据，自带名称） */
const onPositionsChosen = (rows: { ID: string; NAME: string }[]) => {
  appendScopeItems(rows.map(r => ({ key: r.ID, name: r.NAME })));
};

//---------------- 标题模板：插入变量（光标处插入 {key}，取不到光标则追加） ----------------
const titletplInputRef = ref();
const varChooseRef = ref<InstanceType<typeof Flow_var_choose>>();
const onVarInsert = (v: { key: string }) => {
  const placeholder = '{' + v.key + '}';
  const inputEl = titletplInputRef.value?.input as HTMLInputElement | undefined;
  const pos = inputEl?.selectionStart ?? -1;
  if (pos >= 0) {
    form.titletpl = form.titletpl.slice(0, pos) + placeholder + form.titletpl.slice(pos);
  } else {
    form.titletpl += placeholder;
  }
};

/**自动生成标识：提取名称中英文/数字段转大写下划线连接（有语义）；
纯中文名则 FLOW_+时间编码（保证唯一合法，格式 ^[A-Z][A-Z0-9_]{1,63}$） */
const genKey = () => {
  const parts = form.name.match(/[a-zA-Z0-9]+/g) || [];
  let key = parts.join('_').toUpperCase().replace(/^(\d)/, 'F$1');
  if (!key) {
    key = 'FLOW_' + Date.now().toString(36).toUpperCase();
  }
  form.flowkey = key.substring(0, 64);
};

/**SCOPEKEYS 存储为 JSON 数组字符串 */
const parseScopekeys = (raw: string): string[] => {
  try {
    const arr = JSON.parse(raw || '[]');
    return Array.isArray(arr) ? arr : [];
  } catch { return []; }
};

/**打开：create 模式传 null+预选分类（列表页当前树节点）；edit 模式传行数据 */
const openWin = (row: DefineRow | null, categoryid?: string) => {
  isCreate.value = !row;
  form.id = row?.ID || '';
  form.name = row?.NAME || '';
  form.flowkey = row?.FLOWKEY || '';
  form.scopetype = row?.SCOPETYPE || '0';
  form.titletpl = row?.TITLETPL || '';
  form.categoryid = row?.CATEGORYID || categoryid || 'NONE';
  form.state = row?.STATE || '1';
  form.note = row?.NOTE || '';
  form.icon = row?.ICON || '';
  form.portalTypes = (row?.PORTALTYPES || '').split(',').map(s => s.trim()).filter(Boolean);
  form.empstatus = (row?.EMPSTATUS || '').split(',').map(s => s.trim()).filter(Boolean);
  form.startintro = row?.STARTINTRO || '0';
  form.sortcode = row?.SORTCODE ?? 0;
  loadPortalTypeOptions();
  //分类回显：取祖先路径后强制重挂载树选择器（编辑与新建预选都走这里）
  loadCtgPath();
  //范围目标回显：按存储的 KEYID/ID 反查名称
  scopeItems.value = [];
  const scopeKeys = parseScopekeys(row?.SCOPEKEYS || '');
  if (form.scopetype !== '0' && scopeKeys.length > 0) {
    scopeNameLoading.value = true;
    fetchScopeNames(form.scopetype, scopeKeys)
      .then(items => { scopeItems.value = items; })
      .finally(() => { scopeNameLoading.value = false; });
  }
  isOpenWin.value = true;
};

const submit = () => {
  if (!form.name.trim()) { notice.byError('请填写流程名称'); return; }
  if (isCreate.value && !/^[A-Z][A-Z0-9_]{1,63}$/.test(form.flowkey)) {
    notice.byError('流程标识须为大写字母开头的字母/数字/下划线(2~64位)');
    return;
  }
  if (form.scopetype !== '0' && scopeItems.value.length === 0) {
    notice.byError('指定范围时请选择范围目标'); return;
  }
  const payload = {
    ...form,
    scopekeys: form.scopetype === '0' ? '' : JSON.stringify(scopeItems.value.map(i => i.key)),
    //多选数组转逗号分隔存储串（空串=普通流程）；服务端做白名单校验+规范化
    portalTypes: form.portalTypes.join(','),
    //任职状态多选转逗号串（空串=不限制）；服务端再次白名单校验+规范化
    empstatus: form.empstatus.join(','),
  };
  farm2Request.submit('api/flowdefine', isCreate.value ? RequestTypeEnum.post : RequestTypeEnum.put, null, payload)
    .then(() => {
      notice.bySuccess('已保存');
      isOpenWin.value = false;
      emit('saved');
    }).catch((msg: string) => notice.byError(msg));
};

defineExpose({ openWin });
</script>
<style scoped>
.key-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin-top: 2px;
}

.scope-choose-area {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  width: 100%;
}

.scope-choose-btn {
  width: 100%;
  margin-left: 0;
}


.scope-tag {
  max-width: 220px;
}

.key-input-row {
  display: flex;
  gap: 8px;
  width: 100%;
}
</style>
