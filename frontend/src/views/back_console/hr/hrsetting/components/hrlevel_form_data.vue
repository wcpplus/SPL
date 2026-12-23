<template>
  <el-drawer v-model="formCtrl.isDrawerOpen" class="farm2-data-form" :append-to-body="true" :with-header="false"
    size="500px">
    <div class="title">{{ currentFormType.type.title }}职级</div>
    <el-form v-loading="isLoading" :model="form" label-width="auto" ref="ruleFormRef" :disabled="!formCtrl.isAbledForm">
      <el-form-item label="名称:" prop="name" v-if="isShowform.name" :rules="v.getRules(true, 0, 128)">
        <el-input v-model="form.name" placeholder="如 M3、P5" />
      </el-form-item>
      <el-form-item label="编码:" prop="code" v-if="isShowform.code" :rules="v.getRules(true, 0, 64)">
        <el-input v-model="form.code" placeholder="全局唯一，如 M3" />
      </el-form-item>
      <el-form-item label="所属序列:" prop="seriesid" v-if="isShowform.seriesid" :rules="v.getRules(true)">
        <el-select v-model="form.seriesid" placeholder="请选择岗位序列" style="width: 100%;">
          <el-option v-for="node in seriesOptions" :key="node.ID"
            :label="node.NAME + (node.STATE === '1' ? '' : '(停用)')" :value="node.ID"
            :disabled="node.STATE !== '1'" />
        </el-select>
      </el-form-item>
      <!--当前序列只读信息：随「所属序列」选择联动，方便录入时核对上下文-->
      <el-form-item v-if="currentSeries" label="" style="padding: 4px;background: #ffffff;">
        <el-descriptions :column="1" border size="small" class="series-context" style="width:100%;">
          <el-descriptions-item label="序列名称">{{ currentSeries.NAME }}</el-descriptions-item>
          <el-descriptions-item label="序列编码">{{ currentSeries.CODE }}</el-descriptions-item>
          <el-descriptions-item label="备注">{{ currentSeries.NOTE || '—' }}</el-descriptions-item>
        </el-descriptions>
      </el-form-item>
      <el-form-item label="对应职等:" prop="gradeid" v-if="isShowform.gradeid" :rules="v.getRules(true)">
        <el-select v-model="form.gradeid" placeholder="请选择职等" style="width: 100%;">
          <el-option v-for="node in gradeOptions" :key="node.ID" :label="node.NAME + '(' + node.LEVELNUM + ')'"
            :value="node.ID" />
        </el-select>
      </el-form-item>
      <el-form-item label="序列内排序:" prop="sortcode" v-if="isShowform.sortcode" :rules="v.getRules(false)">
        <el-input-number v-model="form.sortcode" :min="1" :max="9999" placeholder="不填自动排末尾"
          controls-position="right" style="width: 100%;" />
        <div style="font-size: 12px; color: var(--el-text-color-secondary);">同序列内排序，系统自动避免重号</div>
      </el-form-item>
      <el-form-item label="状态：" prop="state" v-if="isShowform.state" :rules="v.getRules(true)">
        <el-switch v-model="form.state" active-value="1" inactive-value="0" />
      </el-form-item>
      <el-form-item label="备注：" prop="note" v-if="isShowform.note" :rules="v.getRules(false, 0, 512)">
        <el-input v-model="form.note" autosize type="textarea" />
      </el-form-item>
      <el-form-item>
        <el-row class="farm2-form-button">
          <el-col :span="14">
            <el-button v-if="formCtrl.isShowSubmit" type="primary" @click="onSubmitForm(addData)">提交{{
              currentFormType.type.title }}</el-button>
            <el-switch v-if="formCtrl.isShowRetain" v-model="isRetainForm" size="small" inactive-text="提交后保留表单" />
          </el-col>
          <el-col :span="10" class="farm2-right">
            <el-button v-if="formCtrl.isShowReset" type="warning" @click="onResetForm">清空</el-button>
            <el-button v-if="formCtrl.isShowSubmit" type="info" plain @click="drawerWinOpen(false)">取消</el-button>
          </el-col>
        </el-row>
      </el-form-item>
    </el-form>
  </el-drawer>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
import { computed, onMounted, reactive, ref } from 'vue';
import v from '@/hook/farmFormValids';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import { getCreatType, getUpdateType, getViewType, type FormParam } from '@/types/commons/FormType';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { DataResult } from '@/types/commons/DataResult';
import { PageEvent } from '@/types/commons/PageEvent';
import farmFormUtils from '@/hook/farmFormUtils';
import { useEventBus } from '@/hook/useEventBus';
const eventBus = useEventBus();//注入页面事件总线
const OPEN_EVENT = 'hr_open_level_form';//本维度表单私有打开事件
const ruleFormRef = ref()//表单对象（可调用验证表单，清空表单方法）
const isLoading = ref(false);//加载状态：true|false
const isRetainForm = ref(false);//提交后是否保留表单
const currentFormType = reactive<FormParam>({ type: getViewType(), id: '', data: {} });//表单类型
//序列行（下拉+只读信息共用；加载含停用序列，停用项在下拉禁用，保证编辑/查看时当前序列可回显）
type SeriesRow = { ID: string, NAME: string, CODE: string, NOTE: string, STATE: string };
const seriesOptions = ref<SeriesRow[]>([]);//序列下拉选项
const gradeOptions = ref<{ ID: string, NAME: string, LEVELNUM: number }[]>([]);//职等下拉选项

//页面控制
const formCtrl = reactive({
  isShowRetain: true,
  isShowSubmit: true,
  isDrawerOpen: false,
  isAbledForm: false,
  isShowReset: true
});

//是否展示字段
const isShowform = reactive({
  name: true,
  code: true,
  seriesid: true,
  gradeid: true,
  sortcode: true,
  state: true,
  note: true,
});

// 表单默认值
const form = reactive({
  id: '',
  name: '',
  code: '',
  seriesid: '',
  gradeid: '',
  sortcode: null as number | null,
  state: '1',
  note: '',
});

/**
 * 当前所选序列（随「所属序列」下拉联动），用于只读展示 名称/编码/备注
 */
const currentSeries = computed<SeriesRow | undefined>(() =>
  seriesOptions.value.find((node) => node.ID === form.seriesid));

/**
 * 加载序列/职等下拉选项（开放状态）
 */
const loadOptions = () => {
  farm2Request.search('api/hrseries/query', { page: 1, pageSize: 200, sorts: [{ field: 'SORTCODE', sort_type: 'ASC' }] }, isLoading)
    .then((result: DataResult) => { seriesOptions.value = result.data as SeriesRow[]; })
    .catch((msg: string) => { notice.byError(msg); });
  farm2Request.search('api/hrgrade/query', { page: 1, pageSize: 200, rules: [{ key: 'STATE', value: '1', compara: '=' }], sorts: [{ field: 'LEVELNUM', sort_type: 'ASC' }] }, isLoading)
    .then((result: DataResult) => { gradeOptions.value = result.data as { ID: string, NAME: string, LEVELNUM: number }[]; })
    .catch((msg: string) => { notice.byError(msg); });
}

/**
 * 打开或关闭表单窗口
 */
const drawerWinOpen = (isOpen: boolean, formParam?: FormParam) => {
  if (!isOpen) {
    formCtrl.isDrawerOpen = isOpen;
  } else {
    if (formParam?.type.key !== currentFormType?.type.key) {
      ruleFormRef.value?.resetFields();
    }
    Object.assign(currentFormType, formParam);
    loadOptions();
    if (formParam?.type.key == getCreatType().key) {
      farmFormUtils.initFormCtrl(getCreatType(), formCtrl);
      //列表页带入的预填值（当前选中的序列）
      const preset = (formParam?.data || {}) as { SERIESID?: string };
      form.seriesid = preset.SERIESID || '';
      formCtrl.isDrawerOpen = true;
    }
    if (formParam?.type.key == getUpdateType().key) {
      farmFormUtils.initFormCtrl(getUpdateType(), formCtrl);
      viewData(formParam.id as string);
      formCtrl.isDrawerOpen = true;
    }
    if (formParam?.type.key == getViewType().key) {
      farmFormUtils.initFormCtrl(getViewType(), formCtrl);
      viewData(formParam.id as string);
      formCtrl.isDrawerOpen = true;
    }
  }
};

/**
 * 展示信息（加载数据）
 */
const viewData = async (id: string) => {
  farm2Request.submit('api/hrlevel/' + id, RequestTypeEnum.get, isLoading).then((response: DataResponse) => {
    Object.assign(form, response.data)
  }).catch((msg: string) => {
    notice.byError(msg);
  });
}

/**
 * 执行提交按钮（创建/更新）
 */
const addData = async () => {
  //创建提交
  if (currentFormType.type.key == getCreatType().key) {
    farm2Request.submit('api/hrlevel', RequestTypeEnum.post, isLoading, form).then(() => {
      notice.bySuccess("创建成功!");
      eventBus?.emit(PageEvent.data_do_query);//刷新列表
      if (!isRetainForm.value) {
        onResetForm();
        drawerWinOpen(false);
      }
    }).catch((msg: string) => {
      notice.byError(msg);
    });
  }
  //更新提交
  if (currentFormType.type.key == getUpdateType().key) {
    farm2Request.submit('api/hrlevel/' + form.id, RequestTypeEnum.put, isLoading, form).then(() => {
      notice.bySuccess("更新成功!");
      eventBus?.emit(PageEvent.data_do_query);
      onResetForm();
      drawerWinOpen(false);
    }).catch((msg: string) => {
      notice.byError(msg);
    });
  }
}

/**清空表单 */
const onResetForm = () => {
  ruleFormRef.value.resetFields();
}

/**
 * 校验表单，准备提交
 */
const onSubmitForm = async (func: () => void) => {
  await ruleFormRef.value.validate((valid: boolean) => { if (valid) { func() } });
}
//------------------------------------------------------------------------------------
onMounted(() => {
  eventBus?.on(OPEN_EVENT, (paras) => {//注册打开form表单方法（维度私有事件）
    drawerWinOpen((paras as { isOpen: boolean }).isOpen, (paras as { type: FormParam }).type);
  })
});
</script>
