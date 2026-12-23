<template>
  <el-drawer v-model="formCtrl.isDrawerOpen" class="farm2-data-form" :append-to-body="true" :with-header="false" size="500px">
    <div class="title">{{ currentFormType.type.title }}联系方式</div>
    <el-form :show-message="formCtrl.isShowValidMsg" v-loading="isLoading" :model="form" label-width="auto" ref="ruleFormRef"
      :disabled="!formCtrl.isAbledForm">
      <!-- 审计字段：创建/修改隐藏；查看时展示 -->
      <el-form-item label="主键:" prop="id" v-if="isShowform.id">
        <el-input v-model="form.id" disabled />
      </el-form-item>
      <el-form-item label="创建时间:" prop="ctime" v-if="isShowform.ctime">
        <el-input v-model="form.ctime" disabled />
      </el-form-item>
      <el-form-item label="修改时间:" prop="etime" v-if="isShowform.etime">
        <el-input v-model="form.etime" disabled />
      </el-form-item>
      <el-form-item label="修改用户:" prop="euserkey" v-if="isShowform.euserkey">
        <el-input v-model="form.euserkey" disabled />
      </el-form-item>
      <el-form-item label="创建用户:" prop="cuserkey" v-if="isShowform.cuserkey">
        <el-input v-model="form.cuserkey" disabled />
      </el-form-item>

      <!-- 业务字段 -->
      <el-form-item label="用户:" prop="loginname" v-if="isShowform.loginname"
        :rules="v.getRules(true, 0, 64)">
        <el-input v-model="form.loginname" placeholder="点击右侧按钮选择用户" readonly>
          <template #append>
            <el-button v-if="!loginnameLocked" @click="openUserChoose">选择用户</el-button>
          </template>
        </el-input>
      </el-form-item>

      <el-form-item label="联系方式类型:" prop="model" v-if="isShowform.model" :rules="v.getRules(true)">
        <el-select v-model="form.model" placeholder="请选择类型" @change="onModelChange" style="width: 100%;">
          <el-option v-for="o in dic.CONTACT_MODEL_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
        </el-select>
      </el-form-item>

      <el-form-item label="联系方式值:" prop="contact" v-if="isShowform.contact" :rules="contactRules">
        <el-input v-model="form.contact" :placeholder="contactPlaceholder" />
      </el-form-item>

      <el-form-item label="首选:" v-if="isShowform.model">
        <el-switch v-model="form.isprimary" active-value="1" inactive-value="0" />
        <span class="primary-hint">同类型至多一个首选；该类型尚无联系方式时新增自动成为首选</span>
      </el-form-item>

      <el-form-item label="备注:" prop="note" v-if="isShowform.note" :rules="v.getRules(false, 0, 512)">
        <el-input v-model="form.note" autosize type="textarea" />
      </el-form-item>

      <el-form-item>
        <el-row class="farm2-form-button">
          <el-col :span="14">
            <el-button v-if="formCtrl.isShowSubmit" type="primary"
              @click="onSubmitForm(addData)">提交{{ currentFormType.type.title }}</el-button>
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

  <!-- 独立页创建时选择用户；员工管理弹窗场景 loginname 已锁定，不渲染选择器 -->
  <Localuser_choose v-if="!loginnameLocked" :choose-handle="onUserChoose" ref="userChooseRef"></Localuser_choose>
</template>
<script lang="ts">
export default { name: 'LocalcontactsFormData' };
</script>
<script setup lang="ts">
import { inject, onMounted, reactive, ref, computed } from 'vue';
import v from '@/hook/farmFormValids';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import { getCreatType, getUpdateType, getViewType, type FormParam } from '@/types/commons/FormType';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { Emitter, EventType } from 'mitt';
import { PageEvent } from '@/types/commons/PageEvent';
import farmFormUtils from '@/hook/farmFormUtils';
import Localuser_choose from '@/views/system/localuser/localuser_choose.vue';
import dic from '../utils/dictinarys';

const eventBus = inject('eventBus') as Emitter<Record<EventType, unknown>>;
const ruleFormRef = ref();
const isLoading = ref(false);
const isRetainForm = ref(false);
const currentFormType = reactive<FormParam>({ type: getViewType(), id: '', data: {} });
const userChooseRef = ref();

const formCtrl = reactive({
  isShowRetain: true, isShowSubmit: true, isDrawerOpen: false,
  isAbledForm: false, isShowReset: true, isShowValidMsg: true, type: getViewType(),
});

const isShowform = reactive({
  id: false, ctime: false, etime: false, euserkey: false, cuserkey: false,
  loginname: true, model: true, contact: true, note: true,
});

const form = reactive({
  id: '', ctime: '', etime: '', euserkey: '', cuserkey: '',
  loginname: '', model: '', contact: '', note: '', isprimary: '0',
});

/** 员工管理/员工场景：loginname 由入口传入并锁定，不显示"选择用户" */
const loginnameLocked = ref(false);

const contactPlaceholder = computed(() => dic.modelOption(form.model)?.placeholder || '请先选择联系方式类型');

const contactRules = computed(() => {
  const opt = dic.modelOption(form.model);
  const rules = [...v.getRules(true, 0, 255)] as Record<string, unknown>[];
  if (opt) rules.push({ pattern: opt.pattern, message: `${opt.label}格式不正确`, trigger: 'blur' });
  return rules;
});

const openUserChoose = () => {
  userChooseRef.value.openWin(true);
};

const onUserChoose = (loginnames: string[]) => {
  if (loginnames && loginnames.length > 0) {
    form.loginname = loginnames[0];
  }
  userChooseRef.value?.openWin(false);
};

const onModelChange = () => {
  form.contact = '';
};

const drawerWinOpen = (isOpen: boolean, formParam?: FormParam) => {
  if (!isOpen) {
    formCtrl.isDrawerOpen = isOpen;
  } else {
    if (formParam?.type.key !== currentFormType?.type.key) {
      ruleFormRef.value?.resetFields();
    }
    Object.assign(currentFormType, formParam);
    formCtrl.type = formParam!.type;
    if (formParam?.type.key == getCreatType().key) initCreatForm(formParam);
    if (formParam?.type.key == getUpdateType().key) initUpdateForm(formParam.id);
    if (formParam?.type.key == getViewType().key) initViewForm(formParam.id);
  }
};

const initCreatForm = (formParam: FormParam) => {
  farmFormUtils.initFormCtrl(getCreatType(), formCtrl);
  formCtrl.isShowValidMsg = true;
  Object.assign(isShowform, {
    id: false, ctime: false, etime: false, euserkey: false, cuserkey: false,
    loginname: true, model: true, contact: true, note: true,
  });
  //入口预填登录名（员工管理"联系方式维护"弹窗）：锁定归属用户
  const preset = (formParam.data || {}) as { loginname?: string };
  loginnameLocked.value = !!preset.loginname;
  form.loginname = preset.loginname || '';
  form.model = '';
  form.contact = '';
  form.note = '';
  form.isprimary = '0';
};
const initUpdateForm = (id: string | undefined) => {
  farmFormUtils.initFormCtrl(getUpdateType(), formCtrl);
  loginnameLocked.value = true;
  if (!id) {
    notice.byError('id不能为空');
  } else {
    formCtrl.isShowValidMsg = true;
    viewData(id);
    Object.assign(isShowform, {
      id: false, ctime: false, etime: false, euserkey: false, cuserkey: false,
      loginname: true, model: true, contact: true, note: true,
    });
  }
};
const initViewForm = (id: string | undefined) => {
  farmFormUtils.initFormCtrl(getViewType(), formCtrl);
  loginnameLocked.value = true;
  if (!id) {
    notice.byError('id不能为空');
  } else {
    formCtrl.isShowValidMsg = false;
    viewData(id);
    Object.assign(isShowform, {
      id: true, ctime: true, etime: true, euserkey: true, cuserkey: true,
      loginname: true, model: true, contact: true, note: true,
    });
  }
};

const viewData = async (id: string) => {
  farm2Request.submit('api/localcontacts/' + id, RequestTypeEnum.get, isLoading).then((response: DataResponse) => {
    Object.assign(form, response.data);
  }).catch((msg: string) => {
    notice.byError(msg);
  });
};

const addData = async () => {
  if (currentFormType.type.key == getCreatType().key) {
    farm2Request.submit('api/localcontacts', RequestTypeEnum.post, isLoading, form).then(() => {
      notice.bySuccess('创建成功!');
      eventBus.emit(PageEvent.data_do_query);
      if (!isRetainForm.value) { onResetForm(); drawerWinOpen(false); }
    }).catch((msg: string) => {
      notice.byError(msg);
    });
  }
  if (currentFormType.type.key == getUpdateType().key) {
    farm2Request.submit('api/localcontacts/' + form.id, RequestTypeEnum.put, isLoading, form).then(() => {
      notice.bySuccess('更新成功!');
      eventBus.emit(PageEvent.data_do_query);
      onResetForm();
      drawerWinOpen(false);
    }).catch((msg: string) => {
      notice.byError(msg);
    });
  }
};

const onResetForm = () => {
  ruleFormRef.value?.resetFields();
};

const onSubmitForm = async (func: () => void) => {
  await ruleFormRef.value.validate((valid: boolean) => { if (valid) { func(); } });
};

onMounted(() => {
  eventBus.on(PageEvent.data_form_open, (paras) => {
    drawerWinOpen((paras as { isOpen: boolean }).isOpen, (paras as { type: FormParam }).type);
  });
});
</script>
<style scoped>
.primary-hint {
  margin-left: 10px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
</style>
