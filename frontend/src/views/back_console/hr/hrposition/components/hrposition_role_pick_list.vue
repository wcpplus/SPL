<template>
  <div>
    <div style="margin-bottom: 12px;">
      <el-button icon="Plus" type="primary" plain size="small" @click="addRolesClick">添加角色</el-button>
    </div>
    <el-table v-loading="isLoading" :data="roleList" :stripe="true" max-height="360">
      <el-table-column prop="KEYID" label="角色KEY" min-width="140" />
      <el-table-column prop="NAME" label="角色名称" min-width="160" />
      <el-table-column label="操作" width="90">
        <template #default="scope">
          <el-button link type="danger" icon="Delete" size="small"
            @click="removeRoleClick(scope.$index)">移除</el-button>
        </template>
      </el-table-column>
      <template #empty>
        <span>{{ emptyText }}</span>
      </template>
    </el-table>
  </div>
  <!--角色选择器（回调 KEYID 数组）-->
  <Role_choose_win ref="roleChooseRef" :choosehandle="chooseRolesHandle"></Role_choose_win>
</template>
<script lang="ts" setup>
/**
 * 岗位默认角色·选择列表（单岗位/批量设置两窗口共用的角色挑选块）：
 * 已选角色表格 + 添加（选择器）/移除；KEYID 为准、NAME 仅展示。
 */
import { ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import type { DataResult } from '@/types/commons/DataResult';
import Role_choose_win from '@/views/system/role/role_choose_win.vue';

defineProps<{ emptyText?: string }>();

const isLoading = ref(false);
const roleList = ref<{ KEYID: string, NAME: string }[]>([]);//已选角色
const roleChooseRef = ref();//角色选择器
const roleNameMap = ref<{ [key: string]: string }>({});//KEYID→NAME（新添加角色的名称展示）

/**
 * 回显已配置角色（窗口打开时调用；如单岗位窗口加载现有默认角色）
 */
const setRows = (rows: { KEYID: string, NAME: string }[]) => {
  roleList.value = rows.map(r => ({ KEYID: r.KEYID, NAME: r.NAME }));
}

/**
 * 取已选角色 KEYID 数组（保存时调用）
 */
const getKeys = (): string[] => roleList.value.map(r => r.KEYID);

/**
 * 预载角色名称映射（窗口打开时调用一次；供新添加角色回显名称，queryByPop 登录即可用。
 * 注意 pageSize=500：超出部分名称回退显示 KEYID——当前角色量级远小于此，够用）
 */
const loadRoleNameMap = () => {
  farm2Request.search('api/role/queryByPop', { page: 1, pageSize: 500 }, isLoading)
    .then((result: DataResult) => {
      const map: { [key: string]: string } = {};
      for (const row of result.data as { KEYID: string, NAME: string }[]) { map[row.KEYID] = row.NAME; }
      roleNameMap.value = map;
    }).catch(() => { });
}

const addRolesClick = () => {
  roleChooseRef.value.openWin();
}

/**角色选择回调（KEYID 数组，去重追加） */
const chooseRolesHandle = (keys: string[]) => {
  for (const keyid of keys) {
    if (!roleList.value.some(r => r.KEYID === keyid)) {
      roleList.value.push({ KEYID: keyid, NAME: roleNameMap.value[keyid] || keyid });
    }
  }
}

const removeRoleClick = (index: number) => {
  roleList.value.splice(index, 1);
}

//------------------------------------------------------------------------------------
defineExpose({ setRows, getKeys, loadRoleNameMap });
</script>
