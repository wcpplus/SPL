<template>
  <el-drawer v-model="isOpenWin" class="farm2-data-form" :append-to-body="true" :with-header="false" size="500px">
    <div class="title">{{ form.event === '4' ? '退休办理' : '离职办理' }}：{{ username || form.userkey }}（{{ form.userkey }}）</div>
    <!--身份条：明确正在给谁办理-->
    <el-form v-loading="isLoading" :model="form" label-width="auto" ref="ruleFormRef">
      <el-form-item label="类型:" prop="event" :rules="v.getRules(true)">
        <el-radio-group v-model="form.event">
          <el-radio value="3">离职</el-radio>
          <el-radio value="4">退休</el-radio>
        </el-radio-group>
      </el-form-item>
      <el-form-item label="日期:" prop="eventdate" :rules="v.getRules(true)">
        <el-date-picker v-model="form.eventdate" type="date" value-format="YYYYMMDD"
          :placeholder="form.event === '4' ? '退休日期' : '离职日期'" style="width: 100%;" />
        <div style="font-size: 12px; color: var(--el-text-color-secondary);">
          当前任职与汇报关系将于该日同步结束，账号同步停用（角色保留）
        </div>
      </el-form-item>
      <el-form-item label="原因说明：" prop="note" :rules="v.getRules(false, 0, 512)">
        <el-input v-model="form.note" autosize type="textarea" placeholder="如：个人原因提出离职" />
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
//离职/退休办理：结束任职+汇报关系、停用账号、写离职/退休事件（同一事务）
import { reactive, ref } from 'vue';
import v from '@/hook/farmFormValids';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import { ElMessageBox } from 'element-plus';
import dic from '../utils/dictinarys';

const ruleFormRef = ref();//表单对象
const isLoading = ref(false);
const isOpenWin = ref(false);
const username = ref('');//办理对象姓名（身份条显示）
let onSubmitted: (() => void) | null = null;//提交成功回调（列表刷新）

// 表单默认值
const form = reactive({
  userkey: '',
  event: '3',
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
  form.event = '3';
  form.eventdate = dic.today();
  form.note = '';
  isOpenWin.value = true;
}

/**
 * 提交（离职/退休办理；高影响操作，提交前二次确认汇总后果）
 */
const submitData = async () => {
  const actionName = form.event === '4' ? '退休' : '离职';
  ElMessageBox.confirm(
    '将于 ' + form.eventdate + ' 为「' + (username.value || form.userkey) + '」办理' + actionName
      + '：\n· 当前任职与汇报关系同步结束；\n· 账号停用，之后不可登录；\n· 角色保留。\n确认办理？',
    actionName + '确认', { icon: 'Warning', type: 'warning', confirmButtonText: '确认办理', cancelButtonText: '取消' }
  ).then(() => {
    farm2Request.submit('api/hremplifecycle/leave', RequestTypeEnum.post, isLoading, form).then(() => {
      notice.bySuccess(actionName + "办理成功!");
      isOpenWin.value = false;
      onSubmitted?.();
    }).catch((msg: string) => {
      notice.byError(msg);
    });
  }).catch(() => { });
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
