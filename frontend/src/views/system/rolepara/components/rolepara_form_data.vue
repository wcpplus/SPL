<template>
  <el-drawer v-model="formCtrl.isDrawerOpen" class="farm2-data-form" :append-to-body="true" :with-header="false"
    size="500px">
    <div class="title">{{ currentFormType.type.title }}数据</div>
    <el-form :show-message="formCtrl.isShowValidMsg" v-loading="isLoading" :model="form" label-width="auto"
      ref="ruleFormRef" :disabled="!formCtrl.isAbledForm">
      <el-form-item label="名称：" prop="name" v-if="isShowform.name" :rules="v.getRules(true, 0, 256)">
        <el-input v-model="form.name" :disabled="formCtrl.isPkeyReadonly" />
      </el-form-item>
      <el-form-item label="参数key:" prop="pkey" v-if="isShowform.pkey" :rules="v.getRules(true, 0, 64)">
        <el-input v-model="form.pkey" :disabled="formCtrl.isPkeyReadonly" />
      </el-form-item>
      <el-form-item label="参数说明：" prop="describes" v-if="isShowform.describes && form.describes">
        <div>{{ form.describes }}</div>
      </el-form-item>
      <el-form-item label="参数类型：" prop="vtype" v-if="isShowform.vtype && form.vtype">
        <el-tag size="small" type="info">
          {{ form.vtype == '1' ? '文本' : '' }}
          {{ form.vtype == '2' ? '布尔' : '' }}
          {{ form.vtype == '3' ? '数值' : '' }}
          {{ form.vtype == '4' ? '大文本' : '' }}
        </el-tag>
      </el-form-item>
      <el-form-item label="参数值：" prop="pvalue" v-if="isShowform.pvalue" :rules="v.getRules(true, 0, 2048)">
        <!-- 文本 -->
        <el-input v-if="!form.vtype || form.vtype == '1'" v-model="form.pvalue" autosize type="textarea" />
        <!-- 大文本 -->
        <el-input v-else-if="form.vtype == '4'" v-model="form.pvalue" :rows="7" type="textarea" />
        <!-- 布尔 -->
        <el-switch v-else-if="form.vtype == '2'" v-model="form.pvalue" size="large" active-value="true"
          inactive-value="false" active-text="是" inactive-text="否" />
        <!-- 数值 -->
        <el-input-number v-else-if="form.vtype == '3'" v-model="form.pvalue" />
        <!-- 其他 -->
        <el-input v-else v-model="form.pvalue" autosize type="textarea" />
      </el-form-item>
      <el-form-item label="备注：" prop="note" v-if="isShowform.note" :rules="v.getRules(false, 0, 512)">
        <el-input v-model="form.note" autosize type="textarea" />
      </el-form-item>
      <el-form-item>
        <el-row class="farm2-form-button">
          <el-col :span="14">
            <el-button v-if="formCtrl.isShowSubmit" type="primary" @click="onSubmitForm(addData)">提交{{
              currentFormType.type.title }}</el-button>
            <el-switch v-if="formCtrl.isShowRetain && false" v-model="isRetainForm" size="small"
              inactive-text="提交后保留表单" />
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
import { inject, onMounted, reactive, ref } from 'vue';
import v from '@/hook/farmFormValids';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import { getCreatType, getUpdateType, getViewType, type FormParam } from '@/types/commons/FormType';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { Emitter, EventType } from 'mitt';
import { PageEvent } from '@/types/commons/PageEvent';
import farmFormUtils from '@/hook/farmFormUtils';
const eventBus = inject('eventBus') as Emitter<Record<EventType, unknown>>;
const ruleFormRef = ref()//表单对象（可调用验证表单，清空表单方法）
const isLoading = ref(false);//加载状态：true|false
const isRetainForm = ref(false);//提交后是否保留表单
const currentFormType = reactive<FormParam>({ type: getViewType(), id: '', data: {} });//表单类型

//页面控制
const formCtrl = reactive({
  isShowRetain: true,//是否展示（提交后保留表单）选项
  isShowSubmit: true,//是否展示提交按钮
  isDrawerOpen: false,//当前窗口是否打开
  isAbledForm: false,//是否禁用表单
  isShowReset: true,//是否展示清空按钮
  isShowValidMsg: true,//是否展示校验信息
  isPkeyReadonly: false,//参数key和名称是否只读（从系统参数添加时只读）
});

//是否展示字段
const isShowform = reactive({
  id: true,//主鍵
  ctime: true,//创建时间
  euserkey: true,//修改用户
  state: true,//状态
  note: true,//备注
  name: true,//名称
  pkey: true,//参数key
  pvalue: true,//参数值
  roleid: true,//角色id
  postkey: true,//角色key
  describes: true,//参数说明
  vtype: true,//参数类型
});

// 表单默认值
const form = reactive({
  id: '',
  ctime: '',
  euserkey: '',
  state: '',
  note: '',
  name: '',
  pkey: '',
  pvalue: '',
  roleid: '',
  postkey: '',
  describes: '',//参数说明（从系统参数带入）
  vtype: '',//参数类型（从系统参数带入）
})


/**
 * 打开或关闭表单窗口
 * @param isOpen
 * @param formType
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
      initCreatForm(formParam);//创建
    }
    if (formParam?.type.key == getUpdateType().key) {
      initUpdateForm(formParam.id); //更新
    }
    if (formParam?.type.key == getViewType().key) {
      initViewForm(formParam.id);//浏览
    }
  }
};

/**
 * 初始化创建窗口
 */
const initCreatForm = (formParam: FormParam) => {
  farmFormUtils.initFormCtrl(getCreatType(), formCtrl);
  formCtrl.isShowValidMsg = true;
  formCtrl.isPkeyReadonly = false;
  Object.assign(isShowform, {
    name: true,
    pkey: true,
    pvalue: true,
    note: true,
    describes: true,
    vtype: true,
  });
  if (formParam?.data) {
    //从系统参数选择后预填充数据
    const selData = formParam.data as {
      name?: string; pkey?: string; pvalue?: string; note?: string;
      roleid?: string; postkey?: string; describes?: string; vtype?: string;
    };
    if (selData.pkey) {
      formCtrl.isPkeyReadonly = true;//从系统参数添加时，参数key和名称不可修改
    }
    Object.assign(form, {
      name: selData.name || '',
      pkey: selData.pkey || '',
      pvalue: selData.pvalue || '',
      note: selData.note || '',
      roleid: selData.roleid || '',
      postkey: selData.postkey || '',
      describes: selData.describes || '',
      vtype: selData.vtype || '1',
    });
  }
}

/**
 * 初始化更新窗口
 * @param id
 */
const initUpdateForm = (id: string | undefined) => {
  farmFormUtils.initFormCtrl(getUpdateType(), formCtrl);
  if (!id) {
    notice.byError("id不能为空");
  } else {
    formCtrl.isShowValidMsg = true;
    formCtrl.isPkeyReadonly = true;//更新时参数key不可修改
    viewData(id);
    Object.assign(isShowform, {
      name: true,
      pkey: true,
      pvalue: true,
      note: true,
      describes: true,
      vtype: true,
    });
  }
}

/**
 * 初始化浏览窗口
 * @param id
 */
const initViewForm = (id: string | undefined) => {
  farmFormUtils.initFormCtrl(getViewType(), formCtrl);
  if (!id) {
    notice.byError("id不能为空");
  } else {
    formCtrl.isShowValidMsg = false;
    formCtrl.isPkeyReadonly = true;//浏览时参数key不可修改
    viewData(id);
    Object.assign(isShowform, {
      name: true,
      pkey: true,
      pvalue: true,
      note: true,
      describes: true,
      vtype: true,
    });
  }
}

/**
 * 通过pkey加载系统参数，补充describes/vtype
 * @param pkey
 */
const loadParameterByPkey = (pkey: string) => {
  if (!pkey) return;
  farm2Request.search('api/parameter/query', {
    page: 1,
    pageSize: 1,
    rules: [{ key: 'PKEY', value: pkey, compara: '=' }]
  }, ref(false)).then((result) => {
    const list = (result as { data?: [{ DESCRIBES?: string; VTYPE?: string }] }).data;
    if (list && list.length > 0) {
      form.describes = list[0].DESCRIBES || '';
      form.vtype = list[0].VTYPE || '1';
    }
  }).catch(() => { });
}

/**
 * 展示信息（加载用户信息）
 */
const viewData = async (id: string) => {
  farm2Request.submit('api/rolepara/' + id, RequestTypeEnum.get, isLoading).then((response: DataResponse) => {
    Object.assign(form, response.data)
    //用pkey去系统参数中补充describes和vtype
    loadParameterByPkey(form.pkey);
  }).catch((msg: string) => {
    notice.byError(msg);//报错
  });
}

/**
 * 执行提交按钮（创建/更新）
 */
const addData = async () => {
  //创建提交
  if (currentFormType.type.key == getCreatType().key) {
    farm2Request.submit('api/rolepara', RequestTypeEnum.post, isLoading, form).then(() => {
      notice.bySuccess("创建成功!");//提示成功
      eventBus.emit(PageEvent.data_do_query);//刷新列表
      if (!isRetainForm.value) {//保留窗口数据
        onResetForm();//清空
        drawerWinOpen(false);//关闭
      }
    }).catch((msg: string) => {
      notice.byError(msg);//报错
    });
  }
  //更新提交
  if (currentFormType.type.key == getUpdateType().key) {
    farm2Request.submit('api/rolepara/' + form.id, RequestTypeEnum.put, isLoading, form).then(() => {
      notice.bySuccess("更新成功!");//提示成功
      eventBus.emit(PageEvent.data_do_query);//刷新列表
      onResetForm();//清空
      drawerWinOpen(false);//关闭
    }).catch((msg: string) => {
      notice.byError(msg);//报错
    });
  }
}


/**清空表单 */
const onResetForm = () => {
  ruleFormRef.value.resetFields();
}

/**
 * 校验表单，准备提交
 * @param func
 */
const onSubmitForm = async (func: () => void) => {
  await ruleFormRef.value.validate((valid: boolean) => { if (valid) { func() } });
}
//------------------------------------------------------------------------------------
onMounted(() => {
  eventBus.on(PageEvent.data_form_open, (paras) => {//注册打开form表单方法
    drawerWinOpen((paras as { isOpen: boolean }).isOpen, (paras as { type: FormParam }).type);
  })
});
</script>
