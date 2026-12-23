<template>
  <el-drawer v-model="formCtrl.isDrawerOpen" class="farm2-data-form" :append-to-body="true" :with-header="false"
    size="500px">
    <div class="title">{{ currentFormType.type.title }}数据</div>
    <el-form :show-message="formCtrl.isShowValidMsg" v-loading="isLoading" :model="form" label-width="auto"
      ref="ruleFormRef" :disabled="!formCtrl.isAbledForm">
      <el-form-item label="主鍵:" prop="id" v-if="isShowform.id" :rules="v.getRules(true, 0, 16)">
        <el-input v-model="form.id" />
      </el-form-item>
      <el-form-item label="创建时间:" prop="ctime" v-if="isShowform.ctime" :rules="v.getRules(true, 0, 7)">
        <el-input v-model="form.ctime" />
      </el-form-item>
      <el-form-item label="创建用户:" prop="cuserkey" v-if="isShowform.cuserkey" :rules="v.getRules(false, 0, 16)">
        <el-input v-model="form.cuserkey" />
      </el-form-item>
      <el-form-item label="状态:" prop="state" v-if="isShowform.state" :rules="v.getRules(true, 0, 16)">
        <el-input v-model="form.state" />
      </el-form-item>
      <el-form-item label="备注：" prop="note" v-if="isShowform.note" :rules="v.getRules(false, 0, 256)">
        <el-input v-model="form.note" autosize type="textarea" />
      </el-form-item>
      <el-form-item label="对象类型:" prop="appmodel" v-if="isShowform.appmodel" :rules="v.getRules(false, 0, 32)">
        <el-input v-model="form.appmodel" />
      </el-form-item>
      <el-form-item label="对象ID:" prop="appid" v-if="isShowform.appid" :rules="v.getRules(false, 0, 16)">
        <el-input v-model="form.appid" />
      </el-form-item>
      <el-form-item label="对象附件ID:" prop="fileid" v-if="isShowform.fileid" :rules="v.getRules(false, 0, 16)">
        <el-input v-model="form.fileid" />
      </el-form-item>
      <el-form-item label="对象标题：" prop="apptitle" v-if="isShowform.apptitle" :rules="v.getRules(true, 0, 256)">
        <el-input v-model="form.apptitle" autosize type="textarea" />
      </el-form-item>
      <el-form-item label="更新时间:" prop="apputime" v-if="isShowform.apputime" :rules="v.getRules(true, 0, 7)">
        <el-input v-model="form.apputime" />
      </el-form-item>
      <el-form-item label="切片顺序号:" prop="partno" v-if="isShowform.partno" :rules="v.getRules(true)">
        <el-input-number v-model="form.partno" />
      </el-form-item>
      <el-form-item label="切片总数:" prop="partall" v-if="isShowform.partall" :rules="v.getRules(true)">
        <el-input-number v-model="form.partall" />
      </el-form-item>
      <el-form-item label="分片器ID:" prop="chunkerid" v-if="isShowform.chunkerid" :rules="v.getRules(true, 0, 16)">
        <el-input v-model="form.chunkerid" />
      </el-form-item>
      <el-form-item label="分片文本:" prop="chunktext" v-if="isShowform.chunktext" :rules="v.getRules(true)">
        <el-input v-model="form.chunktext" autosize type="textarea" />
      </el-form-item>
      <el-form-item label="索引状态:" prop="indexstate" v-if="isShowform.indexstate" :rules="v.getRules(true, 0, 16)">
        <el-input v-model="form.indexstate" />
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
});

//是否展示字段
const isShowform = reactive({
  id: true,//主鍵
  ctime: true,//创建时间
  cuserkey: true,//创建用户
  state: true,//状态
  note: true,//备注
  appmodel: true,//对象类型
  appid: true,//对象ID
  fileid: true,//对象附件ID
  apptitle: true,//对象标题
  appjtypes: true,//分类或板块
  apptags: true,//标签
  apputime: true,//更新时间
  partno: true,//切片顺序号
  partall: true,//切片总数
  chunkerid: true,//分片器ID
  chunktext: true,//分片文本
  indexstate: false,//索引状态
});

// 表单默认值
const form = reactive({
  id: '',
  ctime: '',
  cuserkey: '',
  state: '',
  note: '',
  appmodel: '',
  appid: '',
  fileid: '',
  apptitle: '',
  appjtypes: '',
  apptags: '',
  apputime: '',
  partno: 1,
  partall: 1,
  chunkerid: '',
  chunktext: '',
  indexstate: '',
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
  Object.assign(isShowform, {
    id: true,
    ctime: true,
    cuserkey: true,
    state: true,
    note: true,
    appmodel: true,
    appid: true,
    fileid: true,
    apptitle: true,
    appjtypes: false,
    apptags: false,
    apputime: true,
    partno: true,
    partall: true,
    chunkerid: true,
    chunktext: true,
    indexstate: false,
  });
  //const id2 = formParam as unknown as { id2: string };
  //alert(id2)
  if (formParam) {
    //处理创建窗口时传入数据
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
      id: true,
      ctime: true,
      cuserkey: true,
      state: true,
      note: true,
      appmodel: true,
      appid: true,
      fileid: true,
      apptitle: true,
      appjtypes: false,
      apptags: false,
      apputime: true,
      partno: true,
      partall: true,
      chunkerid: true,
      chunktext: true,
      indexstate: false,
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
      cuserkey: true,
      state: true,
      note: true,
      appmodel: true,
      appid: true,
      fileid: true,
      apptitle: true,
      appjtypes: false,
      apptags: false,
      apputime: true,
      partno: true,
      partall: true,
      chunkerid: true,
      chunktext: true,
      indexstate: false,
    });
  }
}

/**
 * 展示信息（加载用户信息）
 */
const viewData = async (id: string) => {
  farm2Request.submit('api/aiflowchunkinfo/' + id, RequestTypeEnum.get, isLoading).then((response: DataResponse) => {
    Object.assign(form, response.data)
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
    farm2Request.submit('api/aiflowchunkinfo', RequestTypeEnum.post, isLoading, form).then(() => {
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
    farm2Request.submit('api/aiflowchunkinfo/' + form.id, RequestTypeEnum.put, isLoading, form).then(() => {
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
