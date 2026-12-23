<template>
  <el-drawer v-model="isOpenWin" class="farm2-data-form" :append-to-body="true" :with-header="false" size="500px">
    <div class="title">任职记录纠错</div>
    <el-alert type="warning" :closable="false" style="margin-bottom: 12px;">
      原记录将被<strong>作废</strong>（保留留痕），并按本表单重开一条正确记录。
    </el-alert>
    <el-form v-loading="isLoading" :model="form" label-width="auto" ref="ruleFormRef">
      <el-form-item label="正确岗位:" prop="positionid" :rules="v.getRules(true)">
        <el-select v-model="form.positionid" placeholder="请选择岗位" filterable style="width: 100%;">
          <el-option v-for="node in positionOptions" :key="node.ID" :label="node.NAME + '（' + node.CODE + '）'"
            :value="node.ID" />
        </el-select>
      </el-form-item>
      <el-form-item label="生效日期:" prop="startdate" :rules="v.getRules(true)">
        <el-date-picker v-model="form.startdate" type="date" value-format="YYYYMMDD" style="width: 100%;" />
      </el-form-item>
      <el-form-item label="结束日期:" prop="enddate">
        <el-date-picker v-model="form.enddate" type="date" value-format="YYYYMMDD" placeholder="留空=在职"
          style="width: 100%;" />
      </el-form-item>
      <el-form-item label="变动类型:" prop="changetype" :rules="v.getRules(true)">
        <el-select v-model="form.changetype" style="width: 100%;">
          <el-option v-for="node in changeTypeOptions" :key="node.value" :label="node.label" :value="node.value" />
        </el-select>
      </el-form-item>
      <el-form-item label="纠错说明：" prop="note" :rules="v.getRules(true, 0, 512)">
        <el-input v-model="form.note" autosize type="textarea" placeholder="必填：说明纠错原因" />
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
import type { DataResult } from '@/types/commons/DataResult';
import { useEventBus } from '@/hook/useEventBus';

interface EmpRow {
  ID: string; POSITIONID: string; STARTDATE: string; ENDDATE: string; CHANGETYPE: string;
}

const eventBus = useEventBus();//注入页面事件总线
const ruleFormRef = ref();//表单对象
const isLoading = ref(false);
const isOpenWin = ref(false);
const positionOptions = ref<{ ID: string, NAME: string, CODE: string }[]>([]);

// 表单默认值
const form = reactive({
  id: '',
  positionid: '',
  startdate: '',
  enddate: '',
  changetype: '2',
  note: '',
});

//变动类型枚举（与 hr_emp_position.CHANGETYPE 列 COMMENT 一致）
const changeTypeOptions = [
  { value: '1', label: '入职' },
  { value: '2', label: '调岗' },
  { value: '3', label: '兼职调整' },
  { value: '4', label: '晋升/降级' },
  { value: '9', label: '初始化' },
];

/**
 * 打开窗口（带入原记录值）
 */
const openWin = (row: EmpRow) => {
  form.id = row.ID;
  form.positionid = row.POSITIONID;
  form.startdate = row.STARTDATE;
  form.enddate = row.ENDDATE === 'NONE' ? '' : row.ENDDATE;
  form.changetype = row.CHANGETYPE;
  form.note = '';
  isOpenWin.value = true;
  loadPositions();
}

/**
 * 加载岗位选项（开放状态）
 */
const loadPositions = () => {
  farm2Request.search('api/hrposition/query', { page: 1, pageSize: 500, rules: [{ key: 'STATE', value: '1', compara: '=' }], sorts: [{ field: 'SORTCODE', sort_type: 'ASC' }] }, isLoading)
    .then((result: DataResult) => { positionOptions.value = result.data as { ID: string, NAME: string, CODE: string }[]; })
    .catch((msg: string) => { notice.byError(msg); });
}

/**
 * 提交（纠错：作废原记录+重开）
 */
const submitData = async () => {
  const submitForm = { ...form, enddate: form.enddate || 'NONE' };
  farm2Request.submit('api/hrempposition/correct', RequestTypeEnum.post, isLoading, submitForm).then(() => {
    notice.bySuccess("纠错成功!");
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
  eventBus?.on('hr_open_emp_correct_form', (row) => {
    openWin(row as EmpRow);
  })
});
</script>
