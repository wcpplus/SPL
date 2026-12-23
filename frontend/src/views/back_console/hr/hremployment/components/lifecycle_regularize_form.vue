<template>
  <el-drawer v-model="isOpenWin" class="farm2-data-form" :append-to-body="true" :with-header="false" size="500px">
    <div class="title">转正办理：{{ username || form.userkey }}（{{ form.userkey }}）</div>
    <!--身份条：明确正在给谁办理-->
    <el-form v-loading="isLoading" :model="form" label-width="auto" ref="ruleFormRef">
      <el-form-item label="转正日期:" prop="eventdate" :rules="v.getRules(true)">
        <el-date-picker v-model="form.eventdate" type="date" value-format="YYYYMMDD" placeholder="转正日期"
          style="width: 100%;" />
        <div style="font-size: 12px; color: var(--el-text-color-secondary);">
          登记转正事件，任职状态由"试用"变为"正式"
        </div>
      </el-form-item>
      <el-form-item label="备注：" prop="note" :rules="v.getRules(false, 0, 512)">
        <el-input v-model="form.note" autosize type="textarea" placeholder="说明信息" />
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
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//转正办理：登记转正事件（需已入职且有有效主岗）
import { reactive, ref } from 'vue';
import v from '@/hook/farmFormValids';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import dic from '../utils/dictinarys';

const ruleFormRef = ref();//表单对象
const isLoading = ref(false);
const isOpenWin = ref(false);
const username = ref('');//办理对象姓名（身份条显示）
let onSubmitted: (() => void) | null = null;//提交成功回调（列表刷新）

// 表单默认值
const form = reactive({
  userkey: '',
  eventdate: dic.today(),
  note: '',
});

/**
 * 打开窗口
 */
const openWin = (payload: { userkey: string; username?: string; onSubmitted?: () => void }) => {
  form.userkey = payload.userkey;
  username.value = payload.username || '';
  onSubmitted = payload.onSubmitted || null;
  form.eventdate = dic.today();
  form.note = '';
  isOpenWin.value = true;
}

/**
 * 提交（转正办理）
 */
const submitData = async () => {
  farm2Request.submit('api/hremplifecycle/regularize', RequestTypeEnum.post, isLoading, form).then(() => {
    notice.bySuccess("转正办理成功!");
    isOpenWin.value = false;
    onSubmitted?.();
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
defineExpose({ openWin });
</script>
<style scoped>
.lc-ident {
  margin: -8px 0 14px 2px;
  font-size: 13px;
  color: var(--el-text-color-regular);
}
</style>
