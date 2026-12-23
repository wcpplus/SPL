<template>
  <el-drawer v-model="isOpenWin" class="farm2-data-form" :append-to-body="true" :with-header="false" size="500px">
    <div class="title">变更直属上级</div>
    <el-form v-loading="isLoading" :model="form" label-width="auto" ref="ruleFormRef">
      <el-form-item label="员工:">
        <el-input v-model="userDisplay" disabled />
      </el-form-item>
      <el-form-item label="新直属上级:" prop="managerkey">
        <el-input v-model="managerDisplay" placeholder="留空=无上级（NONE）">
          <template #append>
            <el-button @click="chooseManagerClick">选择</el-button>
          </template>
        </el-input>
      </el-form-item>
      <el-form-item label="生效日期:" prop="startdate" :rules="v.getRules(true)">
        <el-date-picker v-model="form.startdate" type="date" value-format="YYYYMMDD" style="width: 100%;" />
        <div style="font-size: 12px; color: var(--el-text-color-secondary);">
          原汇报关系将自动结束于生效日前一天
        </div>
      </el-form-item>
      <el-form-item label="备注：" prop="note" :rules="v.getRules(false, 0, 512)">
        <el-input v-model="form.note" autosize type="textarea" />
      </el-form-item>
      <el-form-item>
        <el-row class="farm2-form-button">
          <el-col :span="14">
            <el-button type="primary" @click="onSubmitForm(submitData)">提交</el-button>
          </el-col>
          <el-col :span="10" class="farm2-right">
            <el-button type="info" plain @click="isOpenWin = false">取消</el-button>
          </el-col>
        </el-row>
      </el-form-item>
    </el-form>
  </el-drawer>
  <!--用户选择器（回调 loginname 数组）-->
  <Localuser_choose ref="userChooseRef" :chooseHandle="chooseManagerHandle"></Localuser_choose>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
import { computed, onMounted, reactive, ref } from 'vue';
import v from '@/hook/farmFormValids';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataResult } from '@/types/commons/DataResult';
import dic from '../utils/dictinarys';
import Localuser_choose from '@/views/system/localuser/localuser_choose.vue';
import { useEventBus } from '@/hook/useEventBus';

const eventBus = useEventBus();//注入页面事件总线
const ruleFormRef = ref();//表单对象
const isLoading = ref(false);
const isOpenWin = ref(false);
const username = ref('');//员工姓名（展示用）
const managerName = ref('');//新上级姓名（展示用）
const userChooseRef = ref();//用户选择器

// 表单默认值
const form = reactive({
  userkey: '',
  managerkey: '',
  startdate: dic.today(),
  note: '',
});

const userDisplay = computed(() => username.value ? username.value + '（' + form.userkey + '）' : form.userkey);
const managerDisplay = computed(() => managerName.value ? managerName.value + '（' + form.managerkey + '）' : form.managerkey);

/**
 * 打开窗口
 */
const openWin = (payload: { userkey: string, username?: string }) => {
  form.userkey = payload.userkey;
  form.managerkey = '';
  form.startdate = dic.today();
  form.note = '';
  username.value = payload.username || '';
  managerName.value = '';
  isOpenWin.value = true;
}

/**
 * 选择新上级
 */
const chooseManagerClick = () => {
  userChooseRef.value.openWin(true);
}
const chooseManagerHandle = (loginNames: string[]) => {
  if (loginNames.length === 0) {
    return;
  }
  form.managerkey = loginNames[0];
  //补齐姓名（展示用）
  farm2Request.search('api/localuser/query', { page: 1, pageSize: 1, rules: [{ key: 'LOGINNAME', value: form.managerkey, compara: '=' }] }, isLoading)
    .then((result: DataResult) => {
      const rows = result.data as { LOGINNAME: string, NAME: string }[];
      managerName.value = rows.length > 0 ? rows[0].NAME : '';
    }).catch(() => { });
}

/**
 * 提交（变更直属上级）
 */
const submitData = async () => {
  farm2Request.submit('api/hrempmanager/change', RequestTypeEnum.post, isLoading, form).then(() => {
    notice.bySuccess("变更上级成功!");
    eventBus?.emit('hr_emp_refresh');
    isOpenWin.value = false;
  }).catch((msg: string) => {
    notice.byError(msg);
  });
}

/**
 * 校验表单，准备提交
 */
const onSubmitForm = async (func: () => void) => {
  await ruleFormRef.value.validate((valid: boolean) => { if (valid) { func() } });
}
//------------------------------------------------------------------------------------
onMounted(() => {
  eventBus?.on('hr_open_manager_change_form', (payload) => {
    openWin(payload as { userkey: string, username?: string });
  })
});
</script>
