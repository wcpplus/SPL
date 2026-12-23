<template>
  <!-- 考核范围/360候选范围编辑器（P4-F1，POSTSCOPE 与 SCOPEJSON 共用）：
       岗位（主兼岗在任）∪机构子树 ∪角色成员，allowUsers 时再加指定人；并集去重，空=全员 -->
  <div class="scope-editor">
    <div class="scope-row">
      <span class="scope-row__label">岗位</span>
      <div class="scope-row__body">
        <el-tag v-for="p in scope.posts" :key="p.id" closable disable-transitions
          @close="removeItem('posts', p.id)">{{ p.name }}</el-tag>
        <el-button type="primary" plain icon="Plus" @click="() => positionRef?.openWin(true)">选择岗位</el-button>
      </div>
    </div>

    <div class="scope-row">
      <span class="scope-row__label">机构</span>
      <div class="scope-row__body">
        <el-tag v-for="o in scope.orgs" :key="o.id" closable disable-transitions
          @close="removeItem('orgs', o.id)">{{ o.name }}</el-tag>
        <el-button type="primary" plain icon="Plus" @click="() => orgRef?.openWin(true)">选择机构</el-button>
      </div>
    </div>

    <div class="scope-row">
      <span class="scope-row__label">角色</span>
      <div class="scope-row__body">
        <el-tag v-for="r in scope.roles" :key="r.id" closable disable-transitions
          @close="removeItem('roles', r.id)">{{ r.name }}</el-tag>
        <el-button type="primary" plain icon="Plus" @click="() => roleRef?.openWin()">选择角色</el-button>
      </div>
    </div>

    <div v-if="allowUsers" class="scope-row">
      <span class="scope-row__label">指定人</span>
      <div class="scope-row__body">
        <el-tag v-for="login in scope.users" :key="login" closable disable-transitions
          @close="removeLogin(login)">
          {{ userNameMap[login] ? userNameMap[login] + '（' + login + '）' : login }}
        </el-tag>
        <el-button type="primary" plain icon="Plus" @click="() => userRef?.openWin(true)">选择人员</el-button>
      </div>
    </div>

    <div class="scope-empty-hint">四类范围取并集；一项都不选={{ emptyText }}</div>

    <Hrposition_choose_win ref="positionRef" :choosehandle="onPositionsChosen" />
    <Org_choose ref="orgRef" :choosehandle="onOrgChosen" />
    <Role_choose_win ref="roleRef" :choosehandle="onRolesChosen" />
    <Localuser_choose v-if="allowUsers" ref="userRef" :chooseHandle="onUsersChosen" />
  </div>
</template>

<script setup lang="ts">
//------------------------------------------------------------------------------------
//三维/四维范围编辑器：v-model 绑 ScopeJson 对象（父级负责 JSON 序列化）。
//角色选择器回传业务键 KEYID（名称靠 queryByPop 预载映射）；人员选择器回传 loginname。
import { computed, onMounted, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import type { DataResult } from '@/types/commons/DataResult';
import type { RefIdName, ScopeJson } from '../utils/perfproject';
import Hrposition_choose_win from '@/views/back_console/hr/hrposition/components/hrposition_choose_win.vue';
import Org_choose from '@/components/datas/org_choose.vue';
import Role_choose_win from '@/views/system/role/role_choose_win.vue';
import Localuser_choose from '@/views/system/localuser/localuser_choose.vue';

const props = withDefaults(defineProps<{
  modelValue: ScopeJson;
  allowUsers?: boolean;
  emptyText?: string;
}>(), {
  allowUsers: false,
  emptyText: '全员',
});
const emit = defineEmits<{ (e: 'update:modelValue', v: ScopeJson): void }>();

const scope = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v),
});

const positionRef = ref();
const orgRef = ref();
const roleRef = ref();
const userRef = ref();

const roleNameMap = reactive<Record<string, string>>({});
const userNameMap = reactive<Record<string, string>>({});

onMounted(() => {
  //角色名映射预载（角色量级小，pageSize=500 与 hrposition_role_pick_list 同口径）
  farm2Request.search('api/role/queryByPop', { page: 1, pageSize: 500 }, undefined)
    .then((result: DataResult) => {
      for (const row of result.data as { KEYID: string; NAME: string }[]) {
        roleNameMap[row.KEYID] = row.NAME;
      }
    }).catch(() => { /*回退显示 KEYID*/ });
  //回显已选指定人姓名
  for (const login of props.modelValue.users || []) { loadUserName(login); }
});

/**人员姓名反查（逐个等值查；查不到回退登录名）*/
const loadUserName = (login: string) => {
  if (userNameMap[login]) { return; }
  farm2Request.search('api/localuser/query',
    { page: 1, pageSize: 1, rules: [{ key: 'LOGINNAME', value: login, compara: '=' }] }, undefined)
    .then((result: DataResult) => {
      const row = (result.data as { NAME?: string }[])[0];
      if (row?.NAME) { userNameMap[login] = row.NAME; }
    }).catch(() => { /*回退登录名*/ });
};

const commit = () => emit('update:modelValue', { ...scope.value });

const onPositionsChosen = (rows: { ID: string; NAME: string }[]) => {
  const list = scope.value.posts || [];
  for (const r of rows) {
    if (!list.some((p) => p.id === r.ID)) { list.push({ id: r.ID, name: r.NAME }); }
  }
  scope.value.posts = list;
  commit();
};

const onOrgChosen = (o: RefIdName) => {
  const list = scope.value.orgs || [];
  if (!list.some((x) => x.id === o.id)) {
    list.push({ id: o.id, name: o.name });
    scope.value.orgs = list;
    commit();
  }
};

const onRolesChosen = (keys: string[]) => {
  const list = scope.value.roles || [];
  for (const keyid of keys) {
    if (!list.some((r) => r.id === keyid)) {
      list.push({ id: keyid, name: roleNameMap[keyid] || keyid });
    }
  }
  scope.value.roles = list;
  commit();
};

const onUsersChosen = (logins: string[]) => {
  const list = scope.value.users || [];
  for (const login of logins) {
    if (!list.includes(login)) {
      list.push(login);
      loadUserName(login);
    }
  }
  scope.value.users = list;
  commit();
};

const removeItem = (dim: 'posts' | 'orgs' | 'roles', id: string) => {
  scope.value[dim] = (scope.value[dim] || []).filter((x) => x.id !== id);
  commit();
};

const removeLogin = (login: string) => {
  scope.value.users = (scope.value.users || []).filter((x) => x !== login);
  commit();
};
</script>

<style scoped>
.scope-editor {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.scope-row {
  display: flex;
  align-items: flex-start;
  gap: 10px;
}
.scope-row__label {
  flex: 0 0 48px;
  padding-top: 5px;
  color: var(--el-text-color-regular);
  text-align: right;
}
.scope-row__body {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  align-items: center;
  flex: 1;
}
.scope-row__hint {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.scope-empty-hint {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  padding-left: 58px;
}
</style>
