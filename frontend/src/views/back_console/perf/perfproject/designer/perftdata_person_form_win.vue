<template>
  <!--被评人表单（R22：添加/修改共用完整表单——姓名/机构/岗位字典/系数/免考核/离职/事件；
      取代原"人档案表格式编辑窗"。改名保存时测试数据自动跟随迁移（后端 renameFrom 级联））-->
  <el-dialog v-model="isOpen" :title="editName ? '修改被评人' : '添加被评人'" width="640px" append-to-body
    :close-on-click-modal="false" class="farm-section-dialog">
    <el-form label-width="auto" class="pp-form">
      <el-form-item label="姓名" required>
        <el-input v-model="form.objkey" maxlength="64" placeholder="任意标签名（不一定是人名），全项目各分组卡通用" />
        <div v-if="editName && form.objkey && form.objkey !== editName" class="pp-tip">
          改名后该被评人的测试样本与引用分将自动跟随迁移到新名
        </div>
      </el-form-item>
      <el-form-item label="机构">
        <el-select v-model="form.orgid" filterable clearable placeholder="可选（仅分段方案需要）" class="pp-dict">
          <el-option v-for="o in orgOptions" :key="o.id" :label="o.name" :value="o.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="岗位">
        <el-select v-model="form.postid" filterable clearable placeholder="可选（仅分段方案需要）" class="pp-dict">
          <el-option v-for="o in postOptions" :key="o.id" :label="o.name" :value="o.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="负荷系数">
        <el-input-number v-model="form.coef" :min="0" :precision="2" controls-position="right"
          placeholder="默认 1（仅公式用 {sheet.coef} 时有意义）" class="pp-num" />
      </el-form-item>
      <el-form-item label="免考核">
        <el-input v-model="form.exempttype" maxlength="32" placeholder="默认否；非 0/非空=特殊处理态（照算分不进定档）" class="pp-dict" />
      </el-form-item>
      <el-form-item label="离职">
        <el-switch v-model="form.resigned" />
      </el-form-item>
      <el-form-item label="事件">
        <div class="pp-events">
          <div v-for="(ev, i) in form.events" :key="i" class="pp-event-row">
            <el-select v-model="ev.type" filterable placeholder="事件类型" class="pp-ev-type">
              <el-option v-for="t in typeOptions" :key="t.code" :label="t.name" :value="t.code" />
              <el-option v-for="code in orphanTypes" :key="'orphan-' + code"
                :label="`${code}（字典外，条件不会命中）`" :value="code" class="pp-orphan-opt" />
            </el-select>
            <el-input v-model="ev.key" placeholder="key（如 annual_star）" class="pp-ev-key" />
            <el-input-number v-model="ev.level" :controls="false" placeholder="等级" class="pp-ev-level" />
            <el-input v-model="ev.date" placeholder="日期 yyyyMMdd" class="pp-ev-date" />
            <el-button link type="danger" size="small" @click="form.events.splice(i, 1)">删</el-button>
          </div>
          <div v-if="orphanTypes.length > 0" class="pp-orphan-tip">
            有字典外的历史事件类型（红色项）：引擎按英文码精确匹配，这类值不会命中任何事件条件，建议重选字典类型
          </div>
          <el-button v-if="form.events.length === 0" link type="success" size="small"
            @click="form.events.push({ type: '', key: '', level: null, date: '' })">＋ 加事件</el-button>
          <span v-else class="pp-ev-add" @click="form.events.push({ type: '', key: '', level: null, date: '' })">＋ 加事件</span>
        </div>
        <div class="pp-tip">分档规则的条件 has_event/event_count 消费（定档用）</div>
      </el-form-item>
      <!--R52 录入偏好（本地，不随人档案入库）：控制数据录入窗是否自动铺空白样本草稿卡-->
      <el-form-item label="录入偏好">
        <el-checkbox v-model="autoFillOn" @change="onAutoFillChange">按评价单元补齐样本</el-checkbox>
        <div class="pp-tip">
          打开「数据录入」窗时，自动为还没有样本的评价单元各铺一张空白样本卡（数据提取单元除外）；
          仅窗内草稿，点「存入测试数据」才落库，取消勾选则恢复手工逐张新增
        </div>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="isOpen = false">取消</el-button>
      <el-button type="success" :loading="saving" @click="save">{{ editName ? '保存修改' : '添加' }}</el-button>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
//--------------------------------------------------------------------------------------------------
//被评人表单（P3-F6a R22）：添加/修改共用（完整属性）；保存=读全档→本行增/改/删键→PUT persons
//（修改改名时带 renameFrom，后端把该人票与引用分键迁移到新名）。
import { ref, reactive, computed } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { tdataAutoFillPref } from '../../utils/perftestpref';
import { loadKeyeventTypes, type KeyeventTypeOption }
  from '../../perfprocess/utils/perfprocess';
import { fetchTdataPersons, saveTdataPersons } from '../utils/perfTdata';

type EventRow = { type: string; key: string; level: number | null; date: string };

const emit = defineEmits<{ saved: [] }>();
const isOpen = ref(false);
const saving = ref(false);
const tdataId = ref('');
/**编辑中的原名（空=添加态）*/
const editName = ref('');
const form = reactive({
  objkey: '', orgid: '', postid: '', coef: null as number | null,
  exempttype: '', resigned: false, events: [] as EventRow[],
});
/**R52 录入偏好（本地，不进人档案）：开窗自动补齐样本草稿，默认选中*/
const autoFillOn = ref(true);
/**事件类型字典（模块级缓存；NONE 普通功过不参与 has_event 条件，不列出）*/
const typeOptions = ref<KeyeventTypeOption[]>([]);
/**字典外历史类型码（旧手敲值）：补红色临时项保回显，不静默丢值*/
const orphanTypes = computed<string[]>(() => {
  const known = new Set(typeOptions.value.map((t) => t.code));
  return [...new Set(form.events.map((e) => e.type).filter((t) => t && !known.has(t)))];
});
const onAutoFillChange = (val: boolean | string | number): void => {
  tdataAutoFillPref.set(!!val);
};
/**机构/岗位字典（真实 ID，R19：与分档树分段池同一套字典才能对上池）*/
const orgOptions = ref<Array<{ id: string; name: string }>>([]);
const postOptions = ref<Array<{ id: string; name: string }>>([]);

const loadDicts = async () => {
  try {
    const orgs = await farm2Request.search('api/localorg/query',
      { page: 1, pageSize: 500, rules: [{ key: 'STATE', value: '1', compara: '=' }] });
    orgOptions.value = ((orgs.data || []) as Array<{ ID: string; NAME: string }>)
      .map((o) => ({ id: o.ID, name: o.NAME }));
  } catch { orgOptions.value = []; }
  try {
    const posts = await farm2Request.search('api/hrposition/query',
      { page: 1, pageSize: 500, rules: [{ key: 'STATE', value: '1', compara: '=' }] });
    postOptions.value = ((posts.data || []) as Array<{ ID: string; NAME: string }>)
      .map((p) => ({ id: p.ID, name: p.NAME }));
  } catch { postOptions.value = []; }
};

const blank = () => {
  editName.value = '';
  form.objkey = '';
  form.orgid = '';
  form.postid = '';
  form.coef = null;
  form.exempttype = '';
  form.resigned = false;
  form.events = [];
};

const save = async () => {
  const name = form.objkey.trim();
  if (!name) { notice.byError('请填写被评人姓名'); return; }
  const p: Record<string, unknown> = { objkey: name, coef: form.coef ?? 1 };
  if (form.orgid) { p.orgid = form.orgid; }
  if (form.postid) { p.postid = form.postid; }
  if (form.exempttype.trim()) { p.exempttype = form.exempttype.trim(); }
  if (form.resigned) { p.resigned = true; }
  if (form.events.length > 0) {
    p.events = form.events
      .filter((e) => e.type.trim() || e.key.trim())
      .map((e) => ({
        type: e.type.trim(), key: e.key.trim(),
        level: e.level ?? undefined, date: e.date.trim() || undefined,
      }));
  }

  saving.value = true;
  try {
    const persons = await fetchTdataPersons(tdataId.value);
    const renamed = editName.value && editName.value !== name;
    const others = persons.filter((x) => x.objkey !== editName.value && x.objkey !== name);
    if (others.some((x) => x.objkey === name) || (!editName.value && persons.some((x) => x.objkey === name))) {
      notice.byError('该被评人已存在');
      return;
    }
    await saveTdataPersons(tdataId.value, [...others, p], renamed ? editName.value : undefined);
    notice.bySuccess(renamed ? `已改名为「${name}」，测试数据已跟随迁移` : '被评人已保存');
    isOpen.value = false;
    emit('saved');
  } catch (msg) {
    notice.byError((msg as Error).message);
  } finally {
    saving.value = false;
  }
};

/**
 * @param id 测试数据套 ID
 * @param person 编辑时的原人档案（缺省=添加空白表单）
 */
const openWin = async (
  id: string,
  person?: Record<string, unknown>,
) => {
  tdataId.value = id;
  isOpen.value = true;
  loadDicts();
  //事件字典（模块级缓存+内置兜底，不会抛）；NONE 不参与条件不列出
  typeOptions.value = (await loadKeyeventTypes()).filter((t) => t.code !== 'NONE');
  autoFillOn.value = tdataAutoFillPref.get();
  blank();
  if (person) {
    editName.value = String(person.objkey || '');
    form.objkey = editName.value;
    form.orgid = person.orgid ? String(person.orgid) : '';
    form.postid = person.postid ? String(person.postid) : '';
    form.coef = person.coef != null ? Number(person.coef) : null;
    form.exempttype = person.exempttype ? String(person.exempttype) : '';
    form.resigned = person.resigned === true;
    form.events = Array.isArray(person.events)
      ? (person.events as Array<Record<string, unknown>>).map((e) => ({
        type: String(e.type || ''), key: String(e.key || ''),
        level: e.level != null ? Number(e.level) : null,
        date: e.date ? String(e.date) : '',
      })) : [];
  }
};
defineExpose({ openWin });
</script>
<style scoped>
.pp-form { padding: 0 6px; }
.pp-dict { width: 320px; }
.pp-num { width: 160px; }
.pp-tip { font-size: 12px; color: var(--el-text-color-secondary); line-height: 1.6; }
.pp-events { display: flex; flex-direction: column; gap: 4px; }
.pp-event-row { display: flex; align-items: center; gap: 6px; }
.pp-ev-type, .pp-ev-key { width: 170px; }
.pp-ev-level { width: 80px; }
.pp-ev-date { width: 130px; }
.pp-ev-add {
  align-self: flex-start;
  font-size: 12px;
  color: var(--el-color-success);
  cursor: pointer;
}
.pp-orphan-tip {
  margin-top: 2px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--el-color-danger);
}
</style>
<style>
/*teleport 下拉项在 body 下，scoped 选不中；唯一类名限定防穿透*/
.pp-orphan-opt { color: var(--el-color-danger); }
</style>
