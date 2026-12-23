<template>
  <el-drawer v-model="isOpenWin" class="farm2-data-form" :append-to-body="true" :with-header="false" size="500px">
    <div class="title">结束任职</div>
    <el-form v-loading="isLoading" :model="form" label-width="auto" ref="ruleFormRef">
      <el-form-item label="结束日期:" prop="enddate" :rules="v.getRules(true)">
        <el-date-picker v-model="form.enddate" type="date" value-format="YYYYMMDD" placeholder="任职结束日"
          style="width: 100%;" />
        <div style="font-size: 12px; color: var(--el-text-color-secondary);">
          结束任职不会新增记录；该员工的有效汇报关系将同步结束
        </div>
      </el-form-item>
      <el-form-item label="原因说明：" prop="note" :rules="v.getRules(false, 0, 512)">
        <el-input v-model="form.note" autosize type="textarea" placeholder="如：离职、调离本岗位" />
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
import { onMounted, reactive, ref } from 'vue';
import v from '@/hook/farmFormValids';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import dic from '../utils/dictinarys';
import { useEventBus } from '@/hook/useEventBus';

const eventBus = useEventBus();//注入页面事件总线
const ruleFormRef = ref();//表单对象
const isLoading = ref(false);
const isOpenWin = ref(false);

// 表单默认值
const form = reactive({
  id: '',
  enddate: dic.today(),
  note: '',
});

/**
 * 打开窗口
 */
const openWin = (payload: { id: string }) => {
  form.id = payload.id;
  form.enddate = dic.today();
  form.note = '';
  isOpenWin.value = true;
}

/**
 * 提交（结束任职）
 */
const submitData = async () => {
  farm2Request.submit('api/hrempposition/end', RequestTypeEnum.post, isLoading, form).then(() => {
    notice.bySuccess("结束任职成功!");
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
  eventBus?.on('hr_open_end_form', (payload) => {
    openWin(payload as { id: string });
  })
});
</script>
