<template>
  <!-- 成员名单面板（P6-1 第三步）：主体=人员名单表格，多种方式直接添加、行内移除；选周期自动并集带入 -->
  <div class="mp">
    <div v-if="isDraft" class="mp-toolbar">
      <el-button size="small" type="primary" plain icon="OfficeBuilding" @click="() => orgRef?.openWin(true)">按机构添加</el-button>
      <el-button size="small" type="primary" plain icon="Postcard" @click="() => positionRef?.openWin(true)">按岗位添加</el-button>
      <el-button size="small" type="primary" plain icon="User" @click="() => managerRef?.openWin(true)">按主管添加</el-button>
      <el-checkbox v-model="directOnlyDraft" class="mp-direct">仅直接下属</el-checkbox>
      <el-button size="small" type="primary" plain icon="Plus" @click="() => userRef?.openWin(true)">手动添加</el-button>
      <el-button size="small" type="danger" plain :disabled="multipleSelection.length === 0"
        @click="batchRemove">批量移除</el-button>
      <template v-if="hasCycle">
        <el-divider direction="vertical" />
        <el-radio-group v-model="importMode" size="small">
          <el-radio-button value="union">并集</el-radio-button>
          <el-radio-button value="intersect">交集</el-radio-button>
        </el-radio-group>
        <el-button size="small" plain :loading="importing" @click="doImport">从周期导入</el-button>
      </template>
    </div>

    <el-table v-loading="loading" :data="members" size="small" max-height="360" stripe border class="mp-table"
      @selection-change="handleSelectionChange">
      <el-table-column v-if="isDraft" type="selection" width="46" />
      <el-table-column prop="name" label="姓名" width="130" />
      <el-table-column prop="orgname" label="机构" min-width="160" show-overflow-tooltip />
      <el-table-column prop="postname" label="主岗" min-width="140" show-overflow-tooltip />
      <el-table-column label="来源" width="100">
        <template #default="{ row }">{{ JOIN_LABEL[row.joinSource] || row.joinSource }}</template>
      </el-table-column>
      <el-table-column prop="memberkey" label="登录名" width="140" />
      <el-table-column v-if="isDraft" label="操作" width="90" align="center">
        <template #default="{ row }">
          <el-button link type="danger" size="small" @click="remove(row)">移除</el-button>
        </template>
      </el-table-column>
      <template #empty>
        <span class="el-table__empty-text">名单为空，请用上方按钮添加人员</span>
      </template>
    </el-table>
    <div class="mp-count">共 {{ members.length }} 人</div>

    <Org_choose ref="orgRef" :choosehandle="onOrgChosen" />
    <Hrposition_choose_win ref="positionRef" :choosehandle="onPostsChosen" />
    <Localuser_choose ref="managerRef" single :chooseHandle="onManagerChosen" />
    <Localuser_choose ref="userRef" :chooseHandle="onUsersChosen" />
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import Org_choose from '@/components/datas/org_choose.vue';
import Hrposition_choose_win from '@/views/back_console/hr/hrposition/components/hrposition_choose_win.vue';
import Localuser_choose from '@/views/system/localuser/localuser_choose.vue';
import { listMembers, resolveScope, saveMembers, importParticipants, removeMember, batchRemoveMembers, NONE } from '../utils/perftreview';

const props = defineProps<{
  treviewId: string;
  cycleXid: string;
  cycleYid: string;
  isDraft: boolean;
}>();

interface MemberRow { memberkey: string; name: string; orgname: string; postname: string; joinSource: string }

const members = ref<MemberRow[]>([]);
const loading = ref(false);
const importing = ref(false);
const directOnlyDraft = ref(false);
const importMode = ref<'union' | 'intersect'>('union');

const orgRef = ref();
const positionRef = ref();
const managerRef = ref();
const userRef = ref();

const JOIN_LABEL: Record<string, string> = {
  org: '机构', post: '岗位', manager: '主管', manual: '手动', import: '周期',
};

const hasCycle = computed(() =>
  (props.cycleXid && props.cycleXid !== NONE) || (props.cycleYid && props.cycleYid !== NONE));
const memberCount = computed(() => members.value.length);

async function load() {
  if (!props.treviewId) { members.value = []; return; }
  loading.value = true;
  try {
    const rows = await listMembers(props.treviewId) as { memberkey: string; namesnap: string; orgnamesnap: string; postnamesnap: string; joinsource: string }[];
    members.value = rows.map((r) => ({
      memberkey: r.memberkey, name: r.namesnap, orgname: r.orgnamesnap,
      postname: r.postnamesnap, joinSource: r.joinsource,
    }));
  } catch { members.value = []; } finally { loading.value = false; }
}

/** 添加：解析（过启用闸）→ 入册 → 刷新 */
async function addBy(scopeJson: string, joinSource: string) {
  const profiles = await resolveScope(scopeJson);
  const keys = profiles.map((p) => p.userkey);
  if (keys.length === 0) { ElMessage.warning('未解析到可添加的人员'); return; }
  const affected = await saveMembers(props.treviewId, keys, joinSource);
  ElMessage.success(affected > 0 ? `已添加 ${affected} 人` : '所选人员均已在名单中');
  await load();
}

const onOrgChosen = (o: { id: string; name: string }) => addBy(JSON.stringify({ orgs: [{ id: o.id, name: o.name }] }), 'org');
const onPostsChosen = (rows: { ID: string; NAME: string }[]) =>
  addBy(JSON.stringify({ posts: rows.map((r) => ({ id: r.ID, name: r.NAME })) }), 'post');
const onManagerChosen = (logins: string[]) => {
  const login = logins?.[0];
  if (!login) { return; }
  addBy(JSON.stringify({ managers: [{ managerKey: login, directOnly: directOnlyDraft.value }] }), 'manager');
};
const onUsersChosen = (logins: string[]) => addBy(JSON.stringify({ users: logins }), 'manual');

async function doImport() {
  importing.value = true;
  try {
    const added = await importParticipants(props.treviewId, importMode.value);
    ElMessage.success(added > 0 ? `已导入 ${added} 人` : '周期参与人均已在名单中');
    await load();
  } finally { importing.value = false; }
}

async function remove(row: MemberRow) {
  await ElMessageBox.confirm(`确定把「${row.name}」移出名单？`, '移除成员', { type: 'warning' });
  await removeMember(props.treviewId, row.memberkey);
  ElMessage.success('已移除');
  await load();
}

/** 多选批量移除 */
const multipleSelection = ref<MemberRow[]>([]);
function handleSelectionChange(rows: MemberRow[]) {
  multipleSelection.value = rows;
}
async function batchRemove() {
  const keys = multipleSelection.value.map((m) => m.memberkey);
  if (keys.length === 0) { return; }
  await ElMessageBox.confirm(`确定把选中的 ${keys.length} 人移出名单？`, '批量移除', { type: 'warning' });
  const affected = await batchRemoveMembers(props.treviewId, keys);
  ElMessage.success(`已移除 ${affected} 人`);
  await load();
}

// 进入第三步：加载名单；若绑了周期且名单为空，自动按并集带入周期参与人
watch(() => props.treviewId, async (id) => {
  if (!id) { return; }
  await load();
  if (members.value.length === 0 && hasCycle.value && props.isDraft) {
    try {
      await importParticipants(id, 'union');
      await load();
    } catch { /* 周期无参与人时忽略，靠手动添加 */ }
  }
}, { immediate: true });

defineExpose({ memberCount, reload: load });
</script>

<style scoped>
.mp-toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  margin-bottom: 10px;
}
.mp-direct {
  margin-right: 8px;
}
.mp-table {
  width: 100%;
}
.mp-count {
  margin-top: 8px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  text-align: right;
}
</style>
