<template>
  <el-drawer v-model="formCtrl.isDrawerOpen" class="farm2-data-form" :append-to-body="true" :with-header="false"
    size="800px">
    <div class="title">{{ currentFormType.type.title }}数据</div>
    <el-form :show-message="formCtrl.isShowValidMsg" v-loading="isLoading" :model="form" label-width="auto"
      ref="ruleFormRef" :disabled="!formCtrl.isAbledForm">
      <el-form-item label="主鍵:" prop="id" v-if="isShowform.id" :rules="v.getRules(true, 0, 16)">
        <el-input v-model="form.id" />
      </el-form-item>
      <el-form-item label="创建时间:" prop="ctime" v-if="isShowform.ctime" :rules="v.getRules(true, 0, 7)">
        <el-input v-model="form.ctime" />
      </el-form-item>
      <el-form-item label="修改时间:" prop="etime" v-if="isShowform.etime" :rules="v.getRules(true, 0, 7)">
        <el-input v-model="form.etime" />
      </el-form-item>
      <el-form-item label="修改用户:" prop="euserkey" v-if="isShowform.euserkey" :rules="v.getRules(true, 0, 16)">
        <el-input v-model="form.euserkey" />
      </el-form-item>
      <el-form-item label="创建用户:" prop="cuserkey" v-if="isShowform.cuserkey" :rules="v.getRules(true, 0, 16)">
        <el-input v-model="form.cuserkey" />
      </el-form-item>
      <el-form-item label="状态:" prop="state" v-if="isShowform.state" :rules="v.getRules(true, 0, 16)">
        <el-input v-model="form.state" />
      </el-form-item>
      <el-form-item label="备注：" prop="note" v-if="isShowform.note" :rules="v.getRules(false, 0, 256)">
        <el-input v-model="form.note" autosize type="textarea" />
      </el-form-item>
      <el-form-item label="名称：" prop="name" v-if="isShowform.name" :rules="v.getRules(true, 0, 128)">
        <el-input v-model="form.name" autosize type="textarea" />
      </el-form-item>
      <el-form-item label="切片参数：" prop="paras" v-if="isShowform.paras" :rules="v.getRules(false, 0, 1024)">
        <el-input v-model="form.paras" autosize type="textarea" />
      </el-form-item>
      <el-form-item label="成功次数:" prop="sucnum" v-if="isShowform.sucnum" :rules="v.getRules(true)">
        <el-input-number v-model="form.sucnum" />
      </el-form-item>
      <el-form-item label="失败次数:" prop="errnum" v-if="isShowform.errnum" :rules="v.getRules(true)">
        <el-input-number v-model="form.errnum" />
      </el-form-item>
      <el-form-item label="实现类：" prop="classkey" v-if="isShowform.classkey" :rules="v.getRules(true, 0, 1024)">
        <el-select v-model="form.classkey" placeholder="Select" @change="implChange()">
          <el-option v-for="item in impls" :key="item.classKey" :label="item.title" :value="item.classKey" />
        </el-select>
      </el-form-item>
      <Param_Fields_form ref="paramFieldsFormRef" v-if="formCtrl.isShowParams"></Param_Fields_form>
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
import farmClientUtils from '@/hook/farmClientUtils';
import type { ChunkerImpl } from '../utils/ChunkerImpl';
import Param_Fields_form from './param_Fields_form.vue';
import type { AiflowChunker } from '../utils/aiflowchunker';
const eventBus = inject('eventBus') as Emitter<Record<EventType, unknown>>;
const ruleFormRef = ref()//表单对象（可调用验证表单，清空表单方法）
const isLoading = ref(false);//加载状态：true|false
const isRetainForm = ref(false);//提交后是否保留表单
const currentFormType = reactive<FormParam>({ type: getViewType(), id: '', data: {} });//表单类型
const paramFieldsFormRef = ref();

const impls = reactive([]) as Array<ChunkerImpl>;

//页面控制
const formCtrl = reactive({
  isShowRetain: true,//是否展示（提交后保留表单）选项
  isShowSubmit: true,//是否展示提交按钮
  isDrawerOpen: false,//当前窗口是否打开
  isAbledForm: false,//是否禁用表单
  isShowReset: true,//是否展示清空按钮
  isShowValidMsg: true,//是否展示校验信息
  isShowParams: true,//是否展示参数字段
});

//是否展示字段
const isShowform = reactive({
  id: true,//主鍵
  ctime: true,//创建时间
  etime: true,//修改时间
  euserkey: true,//修改用户
  cuserkey: true,//创建用户
  state: true,//状态
  note: true,//备注
  name: true,//名称
  classkey: true,//实现类
  paras: true,//切片参数
  sucnum: true,//成功次数
  errnum: true,//失败次数
});

// 表单默认值
const form = reactive({
  id: '',
  ctime: '',
  etime: '',
  euserkey: '',
  cuserkey: '',
  state: '',
  note: '',
  name: '',
  typeids: '',
  filemodel: '',
  classkey: '',
  paras: '',
  sucnum: 0,
  errnum: 0,
  runlevel: 1,
  maxsize: 0,
  minsize: 0,
})

const implChange = () => {
  if (paramFieldsFormRef.value) {
    paramFieldsFormRef.value.initFields(impls.filter(item => item.classKey == form.classkey)[0].params);
  }
}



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
    formCtrl.isShowParams = true;
    if (formParam?.type.key == getCreatType().key) {
      initCreatForm(formParam);//创建
    }
    if (formParam?.type.key == getUpdateType().key) {
      initUpdateForm(formParam.id); //更新
    }
    if (formParam?.type.key == getViewType().key) {
      initViewForm(formParam.id);//浏览
      formCtrl.isShowParams = false;
    }
  }
};

const loadChunkerImpls = () => {
  farmClientUtils.postList('api/aiflowchunker/chunkerConfigs', {}, (list: []) => {
    impls.length = 0;
    Object.assign(impls, list);
  })
}

/**
 * 初始化创建窗口
 */
const initCreatForm = (formParam: FormParam) => {
  farmFormUtils.initFormCtrl(getCreatType(), formCtrl);
  formCtrl.isShowValidMsg = true;
  Object.assign(isShowform, {
    id: false,
    ctime: false,
    etime: false,
    euserkey: false,
    cuserkey: false,
    state: false,
    note: true,
    name: false,
    typeids: false,
    filemodel: false,
    classkey: true,
    paras: false,
    sucnum: false,
    errnum: false,
    runlevel: true,//优先级
    maxsize: false,
    minsize: false,
  });
  //const id2 = formParam as unknown as { id2: string };
  //alert(id2)
  if (formParam) {
    //处理创建窗口时传入数据
  }
  loadChunkerImpls();
  form.classkey = '';
  if (paramFieldsFormRef.value) {
    paramFieldsFormRef.value.initFields([]);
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
    viewData(id);
    Object.assign(isShowform, {
      id: false,
      ctime: false,
      etime: false,
      euserkey: false,
      cuserkey: false,
      state: false,
      note: true,
      name: false,
      typeids: false,
      filemodel: false,
      classkey: false,
      paras: false,
      sucnum: false,
      errnum: false,
      runlevel: true,//优先级
      maxsize: false,
      minsize: false,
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
    viewData(id);
    Object.assign(isShowform, {
      id: true,
      ctime: true,
      etime: true,
      euserkey: true,
      cuserkey: true,
      state: true,
      note: true,
      name: true,
      typeids: true,
      filemodel: true,
      classkey: true,
      paras: true,
      sucnum: true,
      errnum: true,
      runlevel: true,//优先级
      maxsize: false,
      minsize: false,
    });
  }
}

/**
 * 展示信息（加载用户信息）
 */
const viewData = async (id: string) => {
  farm2Request.submit('api/aiflowchunker/' + id, RequestTypeEnum.get, isLoading).then((response: DataResponse) => {
    Object.assign(form, response.data);
    const chunker = response.data as AiflowChunker;
    if (paramFieldsFormRef.value) {
      paramFieldsFormRef.value.initFields(chunker.paraFieldModels);
    }
  }).catch((msg: string) => {
    notice.byError(msg);//报错
  });
}

/**
 * 执行提交按钮（创建/更新）
 */
const addData = async () => {
  const isValid = await paramFieldsFormRef.value.isValided();
  // 如果验证不通过 (isValid 为 false)，则提示错误并返回
  if (!isValid) {
    notice.byError("请检查必填项！");
    return;
  }
  form.paras = JSON.stringify(paramFieldsFormRef.value.getFields());
  //创建提交
  if (currentFormType.type.key == getCreatType().key) {
    form.name = impls.filter(item => item.classKey == form.classkey)[0].title!;
    farm2Request.submit('api/aiflowchunker', RequestTypeEnum.post, isLoading, form).then(() => {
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
    farm2Request.submit('api/aiflowchunker/' + form.id, RequestTypeEnum.put, isLoading, form).then(() => {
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
