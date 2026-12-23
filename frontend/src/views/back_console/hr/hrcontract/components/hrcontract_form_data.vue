<template>
  <el-drawer v-model="formCtrl.isDrawerOpen" class="farm2-data-form" :append-to-body="true" :with-header="false"
    size="560px" style="background-color: var(--el-skc-theme-body-back-c);">
    <div class="title">{{ currentFormType.type.title }}合同</div>
    <el-form v-loading="isLoading" :model="form" label-width="auto" ref="ruleFormRef" :disabled="!formCtrl.isAbledForm">
      <el-form-item label="员工：" prop="userkey" :rules="v.getRules(true, 0, 64)">
        <el-input v-if="isUpdate" :model-value="empDisplay" readonly />
        <template v-else>
          <el-input :model-value="empDisplay" readonly placeholder="点击选择员工" @click="userChooseRef?.openWin(true)">
            <template #append v-if="form.userkey">
              <el-button icon="Close" @click="clearEmp" />
            </template>
          </el-input>
          <Localuser_choose ref="userChooseRef" :chooseHandle="chooseEmpHandle" />
        </template>
      </el-form-item>
      <el-form-item label="合同类型：" prop="cttype" :rules="v.getRules(true, 0, 64)">
        <el-select v-model="form.cttype" placeholder="请选择" style="width: 100%;">
          <el-option v-for="t in ctTypes" :key="t.keyid" :label="t.name" :value="t.keyid" />
        </el-select>
      </el-form-item>
      <!--两次固定期限提示（不阻断，劳动合同法口径）-->
      <el-form-item v-if="showFixedTermAlert">
        <el-alert type="warning" :closable="false" show-icon
          title="该员工名下已有 2 份及以上固定期限合同，依《劳动合同法》连续两次固定期限后应订立无固定期限合同" />
      </el-form-item>
      <el-form-item label="合同编号：" prop="ctno" :rules="v.getRules(true, 0, 128)">
        <el-input v-model="form.ctno" placeholder="同员工内唯一" />
      </el-form-item>
      <el-form-item label="签订/起始日期：" prop="ctstart" :rules="v.getRules(true, 0, 8)">
        <el-date-picker v-model="form.ctstart" type="date" value-format="YYYYMMDD" placeholder="请选择日期"
          style="width: 100%;" />
      </el-form-item>
      <el-form-item label="到期日期：" prop="ctend" :rules="v.getRules(false, 0, 8)">
        <el-date-picker v-model="form.ctend" type="date" value-format="YYYYMMDD" placeholder="留空=无固定期限"
          style="width: 100%;" />
      </el-form-item>
      <el-form-item label="解除/终止日期：" prop="ctterminate" :rules="v.getRules(false, 0, 8)">
        <el-date-picker v-model="form.ctterminate" type="date" value-format="YYYYMMDD"
          placeholder="留空=未解除；填写后不再到期提醒" style="width: 100%;" />
      </el-form-item>
      <el-form-item label="合同附件：">
        <Profile_file_field v-model="fileIds" :files="fileMetas" :exnames="CONTRACT_FILE_EXNAMES" />
      </el-form-item>
      <el-form-item label="备注：" prop="ctnote" :rules="v.getRules(false, 0, 1024)">
        <el-input v-model="form.ctnote" autosize type="textarea" />
      </el-form-item>
      <el-form-item>
        <el-row class="farm2-form-button">
          <el-col :span="14">
            <el-button v-if="formCtrl.isShowSubmit" type="primary" @click="onSubmitForm(addData)">提交</el-button>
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
import { computed, onMounted, reactive, ref, watch } from 'vue';
import v from '@/hook/farmFormValids';
import farmClientUtils from '@/hook/farmClientUtils';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import { getCreatType, getUpdateType, getViewType, type FormParam } from '@/types/commons/FormType';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { DataResult } from '@/types/commons/DataResult';
import { PageEvent } from '@/types/commons/PageEvent';
import farmFormUtils from '@/hook/farmFormUtils';
import { useEventBus } from '@/hook/useEventBus';
import Localuser_choose from '@/views/system/localuser/localuser_choose.vue';
import Profile_file_field from '@/views/system/empprofile/components/profile_file_field.vue';
import { CONTRACT_FILE_EXNAMES, CONTRACT_FILE_MAX, DICT_CONTRACT_TYPE, NONE, type FileMeta } from '../utils/hrcontract';
import dic from '../utils/dictinarys';

const eventBus = useEventBus();//注入页面事件总线
const ruleFormRef = ref()//表单对象
const isLoading = ref(false);//加载状态
const isRetainForm = ref(false);//提交后是否保留表单
const currentFormType = reactive<FormParam>({ type: getViewType(), id: '', data: {} });//表单类型
const userChooseRef = ref();//员工选择器
const empName = ref('');//员工姓名（展示）

//合同类型字典项
const ctTypes = reactive<{ keyid: string, name: string }[]>([]);
//附件（profile_file_field 的 v-model=文件id数组；提交时序列化为 CTFILES JSON）
const fileIds = ref<string[]>([]);
const fileMetas = ref<FileMeta[]>([]);

// 表单默认值（NONE 口径在提交/回显边界转换，表单内始终用空串表达"无"）
const form = reactive({
  id: '',
  userkey: '',
  cttype: '',
  ctno: '',
  ctstart: dic.today(),
  ctend: '',
  ctterminate: '',
  ctnote: '',
});

const isUpdate = computed(() => currentFormType.type.key === getUpdateType().key);
const empDisplay = computed(() => empName.value ? `${empName.value}（${form.userkey}）` : form.userkey);

//两次固定期限警示：员工名下 FIXED_TERM 行数≥2 且本次仍选固定期限（提示不阻断）
const fixedTermCount = ref(0);
const showFixedTermAlert = computed(() =>
  form.cttype === 'FIXED_TERM' && fixedTermCount.value >= 2);
watch(() => [form.userkey, form.cttype], () => {
  if (!form.userkey) {
    fixedTermCount.value = 0;
    return;
  }
  farm2Request.search('api/hrcontract/query', {
    page: 1, pageSize: 1,
    rules: [{ key: 'USERKEY', value: form.userkey, compara: '=' },
    { key: 'CTTYPE', value: 'FIXED_TERM', compara: '=' }],
  }, undefined).then((result: DataResult) => {
    fixedTermCount.value = result.totalSize || 0;
  }).catch(() => { fixedTermCount.value = 0; });
});

//页面控制
const formCtrl = reactive({
  isShowRetain: true,
  isShowSubmit: true,
  isDrawerOpen: false,
  isAbledForm: false,
  isShowReset: true
});

const chooseEmpHandle = (loginNames: string[]) => {
  if (loginNames.length === 0) {
    return;
  }
  form.userkey = loginNames[0];
  //补齐姓名（展示用；localuser/query 无权限注解）
  farm2Request.search('api/localuser/query', {
    page: 1, pageSize: 1,
    rules: [{ key: 'LOGINNAME', value: form.userkey, compara: '=' }],
  }, isLoading).then((result: DataResult) => {
    const rows = result.data as { LOGINNAME: string, NAME: string }[];
    empName.value = rows.length > 0 ? rows[0].NAME : '';
  }).catch(() => { });
}
const clearEmp = () => {
  form.userkey = '';
  empName.value = '';
};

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
    if (formParam?.type.key == getCreatType().key) {
      initCreatForm(formParam);//创建（含续签预填）
    }
    if (formParam?.type.key == getUpdateType().key) {
      initUpdateForm(formParam.id);
    }
    if (formParam?.type.key == getViewType().key) {
      initViewForm(formParam.id);
    }
  }
};

/**
 * 初始化创建窗口；formParam.data 可携带续签预填载荷 { userkey, empName, cttype }
 */
const initCreatForm = (formParam: FormParam) => {
  farmFormUtils.initFormCtrl(getCreatType(), formCtrl);
  Object.assign(form, { id: '', userkey: '', cttype: '', ctno: '', ctstart: dic.today(), ctend: '', ctterminate: '', ctnote: '' });
  empName.value = '';
  fileIds.value = [];
  fileMetas.value = [];
  fixedTermCount.value = 0;
  const renew = formParam?.data as { userkey?: string, empName?: string, cttype?: string } | undefined;
  if (renew?.userkey) {
    //续签预填：同员工+类型默认同前；CTNO/CTEND/附件/解除必清空（编号同员工唯一）
    form.userkey = renew.userkey;
    form.cttype = renew.cttype || '';
    empName.value = renew.empName || '';
  }
}

/**
 * 初始化更新窗口（员工锁定不可改）
 */
const initUpdateForm = (id: string | undefined) => {
  farmFormUtils.initFormCtrl(getUpdateType(), formCtrl);
  if (!id) {
    notice.byError("id不能为空");
  } else {
    viewData(id);
  }
}

/**
 * 初始化浏览窗口
 */
const initViewForm = (id: string | undefined) => {
  farmFormUtils.initFormCtrl(getViewType(), formCtrl);
  if (!id) {
    notice.byError("id不能为空");
  } else {
    viewData(id);
  }
}

/**
 * 展示信息（加载数据；NONE→空串、CTFILES JSON→id 数组）
 */
const viewData = async (id: string) => {
  farm2Request.submit('api/hrcontract/' + id, RequestTypeEnum.get, isLoading).then((response: DataResponse) => {
    const data = response.data as Record<string, string> & { files?: FileMeta[] };
    Object.assign(form, {
      id: data.id,
      userkey: data.userkey,
      cttype: data.cttype,
      ctno: data.ctno,
      ctstart: data.ctstart,
      ctend: data.ctend === NONE ? '' : (data.ctend || ''),
      ctterminate: data.ctterminate === NONE ? '' : (data.ctterminate || ''),
      ctnote: data.ctnote || '',
    });
    //编辑员工姓名：本页列表行带来的富化列优先，退化为反查
    const row = currentFormType.data as { EMPNAME?: string } | undefined;
    if (row?.EMPNAME) {
      empName.value = row.EMPNAME;
    } else {
      chooseEmpHandle([form.userkey]);
    }
    try {
      fileIds.value = data.ctfiles ? (JSON.parse(data.ctfiles) as string[]) : [];
    } catch (_e) {
      fileIds.value = [];
    }
    fileMetas.value = data.files || [];
  }).catch((msg: string) => {
    notice.byError(msg);
  });
}

/**
 * 执行提交按钮（创建/更新；空串/NONE 边界转换 + 附件数防呆）
 */
const addData = async () => {
  if (fileIds.value.length > CONTRACT_FILE_MAX) {
    notice.byError(`合同附件最多 ${CONTRACT_FILE_MAX} 个`);
    return;
  }
  const payload = {
    userkey: form.userkey,
    cttype: form.cttype,
    ctno: form.ctno.trim(),
    ctstart: form.ctstart,
    ctend: form.ctend || NONE,
    ctterminate: form.ctterminate || NONE,
    ctfiles: fileIds.value.length > 0 ? JSON.stringify(fileIds.value) : '[]',
    ctnote: form.ctnote,
  };
  //创建提交
  if (currentFormType.type.key == getCreatType().key) {
    farm2Request.submit('api/hrcontract', RequestTypeEnum.post, isLoading, payload).then(() => {
      notice.bySuccess("登记成功!");
      eventBus?.emit(PageEvent.data_do_query);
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
    farm2Request.submit('api/hrcontract/' + form.id, RequestTypeEnum.put, isLoading, payload).then(() => {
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
  fileIds.value = [];
  fileMetas.value = [];
}

/**
 * 校验表单，准备提交
 */
const onSubmitForm = async (func: () => void) => {
  await ruleFormRef.value.validate((valid: boolean) => { if (valid) { func() } });
}
//------------------------------------------------------------------------------------
onMounted(() => {
  eventBus?.on(PageEvent.data_form_open, (paras) => {//注册打开form表单方法
    drawerWinOpen((paras as { isOpen: boolean }).isOpen, (paras as { type: FormParam }).type);
  });
  //合同类型字典项（无权限注解接口）
  farmClientUtils.postList('api/dictype/dicTypes', { id: DICT_CONTRACT_TYPE }, (list: []) => {
    Object.assign(ctTypes, list);
  });
});
</script>
