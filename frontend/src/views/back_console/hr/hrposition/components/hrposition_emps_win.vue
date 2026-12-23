<template>
  <el-dialog v-model="isOpenWin" :title="'在岗人员 - ' + positionName" width="860px" append-to-body>
    <div style="margin-bottom: 10px;">
      <el-button type="primary" icon="Plus" size="small" plain @click="addEmpClick">添加在岗人员</el-button>
    </div>
    <el-table v-loading="isLoading" :data="emps" :stripe="true" max-height="420">
      <el-table-column prop="USERNAME" label="姓名" min-width="100" />
      <el-table-column prop="USERKEY" label="登录名" min-width="100" />
      <el-table-column prop="ISMAIN" label="岗位属性" width="90">
        <template #default="scope">
          <el-tag v-if="scope.row.ISMAIN === '1'" type="success" size="small">主岗</el-tag>
          <el-tag v-else type="info" size="small">兼职</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="STARTDATE" label="任职生效日" min-width="110">
        <template #default="scope">{{ formatDate(scope.row.STARTDATE) }}</template>
      </el-table-column>
      <el-table-column prop="CHANGETYPE" label="变动类型" min-width="90">
        <template #default="scope">{{ formatChangeType(scope.row.CHANGETYPE) }}</template>
      </el-table-column>
      <el-table-column prop="NOTE" label="备注" min-width="120" show-overflow-tooltip />
      <el-table-column label="操作" width="80" fixed="right">
        <template #default="scope">
          <el-button link type="warning" size="small" icon="Position"
            @click="empPositionClick(scope.row)">定岗</el-button>
        </template>
      </el-table-column>
      <template #empty><span>该岗位当前无在岗人员，可点击上方"添加在岗人员"</span></template>
    </el-table>
  </el-dialog>
  <!--用户定岗（预选本岗位；提交成功后刷新本列表）-->
  <Emp_position_win ref="empPositionWinRef"></Emp_position_win>
  <!--用户选择器（添加在岗人员，回调 loginname 数组）-->
  <Localuser_choose ref="userChooseRef" :chooseHandle="chooseUserHandle"></Localuser_choose>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//岗位当前在岗人员弹窗（岗位管理-在岗人数列点击打开；数据 GET api/hrposition/{id}/emps）
//按岗动线入口：添加在岗人员/行内定岗，复用用户定岗大弹窗（预选本岗位）
import { ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { DataResult } from '@/types/commons/DataResult';
import notice from '@/components/msg/FarmNotice';
import Emp_position_win from '@/views/back_console/hr/hremployment/components/emp_position_win.vue';
import Localuser_choose from '@/views/system/localuser/localuser_choose.vue';

interface EmpRow {
  ID: string; USERKEY: string; USERNAME: string;
  ISMAIN: string; STARTDATE: string; CHANGETYPE: string; NOTE: string;
}

const isOpenWin = ref(false);
const isLoading = ref(false);
const positionId = ref('');
const positionName = ref('');
const emps = ref<EmpRow[]>([]);
const empPositionWinRef = ref();//用户定岗窗口
const userChooseRef = ref();//用户选择器

/**
 * 打开窗口并加载在岗人员
 */
const openWin = (id: string, name: string) => {
  positionId.value = id;
  positionName.value = name;
  isOpenWin.value = true;
  loadEmps();
}

/**
 * 加载在岗人员
 */
const loadEmps = () => {
  farm2Request.submit('api/hrposition/' + positionId.value + '/emps', RequestTypeEnum.get, isLoading)
    .then((response: DataResponse) => {
      emps.value = response.data as EmpRow[];
    }).catch((msg: string) => {
      notice.byError(msg);
    });
}

/**
 * 行内定岗（打开该员工的定岗窗口，预选本岗位）
 */
const empPositionClick = (row: EmpRow) => {
  empPositionWinRef.value.openWin({
    userkey: row.USERKEY, username: row.USERNAME, positionid: positionId.value, onSubmitted: loadEmps
  });
}

/**
 * 添加在岗人员（选人后打开定岗窗口，预选本岗位）
 */
const addEmpClick = () => {
  userChooseRef.value.openWin(true);
}
const chooseUserHandle = (loginNames: string[]) => {
  if (loginNames.length === 0) {
    return;
  }
  const loginname = loginNames[0];
  //补齐姓名后打开定岗窗口
  farm2Request.search('api/localuser/query', { page: 1, pageSize: 1, rules: [{ key: 'LOGINNAME', value: loginname, compara: '=' }] }, isLoading)
    .then((result: DataResult) => {
      const rows = result.data as { LOGINNAME: string, NAME: string }[];
      empPositionWinRef.value.openWin({
        userkey: loginname,
        username: rows.length > 0 ? rows[0].NAME : '',
        positionid: positionId.value,
        onSubmitted: loadEmps
      });
    }).catch((msg: string) => { notice.byError(msg); });
}

/** yyyyMMdd → yyyy-MM-dd */
const formatDate = (v: string) => {
  if (!v || v === 'NONE' || v.length !== 8) return v;
  return v.substring(0, 4) + '-' + v.substring(4, 6) + '-' + v.substring(6, 8);
}

/** 变动类型转义（与任职记录口径一致） */
const formatChangeType = (v: string) => {
  const dic: { [key: string]: string } = {
    '1': '入职', '2': '调岗', '3': '兼职调整', '4': '晋升/降级', '9': '初始化',
  };
  return dic[v] || v;
}

defineExpose({ openWin });
</script>
