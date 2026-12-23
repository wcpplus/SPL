<template>
  <el-dialog v-model="isOpenWin" :title="'默认角色配置：' + positionName" width="640px" :append-to-body="true">
    <el-alert type="info" :closable="false" style="margin-bottom: 12px;">
      员工定岗/调岗到本岗位时，系统自动把以下角色<strong>差量补齐</strong>到员工角色（已存在跳过，只增不收）。
    </el-alert>
    <!--角色挑选（公共组件：表格+添加/移除）-->
    <Role_pick_list ref="pickRef" empty-text="未配置默认角色" />
    <template #footer>
      <el-button type="primary" @click="saveClick" :loading="isLoading">保存</el-button>
      <el-button type="info" plain @click="isOpenWin = false">取消</el-button>
    </template>
  </el-dialog>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
import { ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataResponse } from '@/types/commons/DataResponse';
import Role_pick_list from './hrposition_role_pick_list.vue';

const emit = defineEmits<{ (e: 'saved'): void }>();

const isOpenWin = ref(false);//窗口是否打开
const isLoading = ref(false);//加载状态
const positionId = ref('');//当前岗位ID
const positionName = ref('');//当前岗位名称
const pickRef = ref();//角色挑选组件

/**
 * 打开窗口（加载已配置角色 + 角色名称映射）
 */
const openWin = (id: string, name: string) => {
  positionId.value = id;
  positionName.value = name;
  isOpenWin.value = true;
  pickRef.value?.setRows([]);
  //已配置的默认角色
  farm2Request.submit('api/hrposition/' + id + '/roles', RequestTypeEnum.get, isLoading)
    .then((response: DataResponse) => {
      const roles = (response.data || []) as { keyid: string, name: string }[];
      pickRef.value?.setRows(roles.map(r => ({ KEYID: r.keyid, NAME: r.name })));
    }).catch((msg: string) => {
      notice.byError(msg);
    });
  pickRef.value?.loadRoleNameMap();
}

/**
 * 保存（PUT KEYID 数组，后端解析为 ROLEID 全量替换）
 */
const saveClick = () => {
  farm2Request.submit('api/hrposition/' + positionId.value + '/roles', RequestTypeEnum.put, isLoading,
    { roleKeyids: pickRef.value?.getKeys() })
    .then(() => {
      notice.bySuccess("保存成功!");
      isOpenWin.value = false;
      emit('saved');//父列表刷新（ROLENUM 计数随保存变化）
    }).catch((msg: string) => {
      notice.byError(msg);
    });
}
//------------------------------------------------------------------------------------
defineExpose({
  openWin,
});
</script>
