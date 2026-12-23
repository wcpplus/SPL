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
      <el-form-item label="修改时间:" prop="etime" v-if="isShowform.etime" :rules="v.getRules(true, 0, 7)">
        <el-input v-model="form.etime" />
      </el-form-item>
      <el-form-item label="修改用户:" prop="euserkey" v-if="isShowform.euserkey" :rules="v.getRules(true, 0, 16)">
        <el-input v-model="form.euserkey" />
      </el-form-item>
      <el-form-item label="创建用户:" prop="cuserkey" v-if="isShowform.cuserkey" :rules="v.getRules(true, 0, 16)">
        <el-input v-model="form.cuserkey" />
      </el-form-item>
      <el-form-item label="状态：" prop="state" v-if="isShowform.state" :rules="v.getRules(true)">
        <el-select v-model="form.state" placeholder="请选择">
          <el-option label="~" value="" />
        </el-select>
      </el-form-item>
      <el-form-item label="名称：" prop="name" v-if="isShowform.name" :rules="v.getRules(true, 0, 128)">
        <el-input v-model="form.name" autosize type="textarea" />
      </el-form-item>
      <el-form-item label="流程关键字：" prop="keyid" v-if="isShowform.keyid" :rules="v.getRules(false, 0, 128)">
        <el-input v-model="form.keyid" autosize type="textarea" />
      </el-form-item>
      <el-form-item label="流程JSON：" prop="flowjson" v-if="isShowform.flowjson" :rules="v.getRules(false, 0, 32767)">
        <el-input v-model="form.flowjson" autosize type="textarea" />
      </el-form-item>
      <el-form-item label="内容模型:" prop="model" v-if="isShowform.model" :rules="v.getRules(false, 0, 16)">
        <el-select v-model="form.model" style="width: 240px">
          <el-option label="~默认全部~" value="SYS_ALL" />
          <el-option label="知识&附件" value="KNOW" />
          <el-option label="分类" value="TYPE" />
          <el-option label="标签" value="TAG" />
          <el-option label="仅附件" value="FILE" />
        </el-select>
      </el-form-item>
      <!-- 知识分类限制仅对知识类任务（KNOW/FILE/SYS_ALL）有意义：分类/标签的分块任务不携带知识分类，配了只会永不命中 -->
      <el-form-item v-if="['SYS_ALL', 'KNOW', 'FILE'].includes(form.model)" :label="'知识分类:'" prop="typeids"
        :rules="v.getRules(false)">
        <div>
          <el-tag style="margin-bottom: 4px;margin-right: 8px;" v-for="type in formCtrl.types" :key="type.id" closable
            type="primary" @close="delType(type.id)">
            {{ type.name }}
          </el-tag>
        </div>
        <div style="margin-left: 4px;">
          <el-button type="warning" icon="Plus" size="small" @click="chooseTypeRef.openWin(true)" circle />
          <el-button v-show="false" v-if="formCtrl.types.length > 0" type="danger" @click="formCtrl.types.length = 0"
            icon="Delete" size="small" circle />
        </div>
      </el-form-item>
      <!-- 仅"仅附件(FILE)"模型按扩展名限定；其他模型的任务无扩展名（知识选扩展名会导致正文不命中），不配此项 -->
      <el-form-item label="附件扩展名:" prop="exname" v-if="form.model === 'FILE'" :rules="v.getRules(false)">
        <el-select v-model="formCtrl.exnames" multiple style="width: 240px" clearable>
          <el-option value="" label="~全部~" />
          <el-option value="doc" />
          <el-option value="docx" />
          <el-option value="xls" />
          <el-option value="xlsx" />
          <el-option value="ppt" />
          <el-option value="pptx" />
          <el-option value="pdf" />
          <el-option value="txt" />
        </el-select>
      </el-form-item>
      <el-form-item label="备注：" prop="note" v-if="isShowform.note" :rules="v.getRules(false, 0, 256)">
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
    <choose_read_type ref="chooseTypeRef" :choose-handle="chooseType"></choose_read_type>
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
import type { DataResult } from '@/types/commons/DataResult';
import type { Emitter, EventType } from 'mitt';
import { PageEvent } from '@/types/commons/PageEvent';
import farmFormUtils from '@/hook/farmFormUtils';
import Choose_read_type from '@/views/web_page/search/components/choose_read_type.vue';
import type { TypeInfoMin } from '@/types/knows/TypeInfoMin';
const eventBus = inject('eventBus') as Emitter<Record<EventType, unknown>>;
const ruleFormRef = ref()//表单对象（可调用验证表单，清空表单方法）
const isLoading = ref(false);//加载状态：true|false
const isRetainForm = ref(false);//提交后是否保留表单
const currentFormType = reactive<FormParam>({ type: getViewType(), id: '', data: {} });//表单类型
const chooseTypeRef = ref();
//页面控制
const formCtrl = reactive({
  isShowRetain: true,//是否展示（提交后保留表单）选项
  isShowSubmit: true,//是否展示提交按钮
  isDrawerOpen: false,//当前窗口是否打开
  isAbledForm: false,//是否禁用表单
  isShowReset: true,//是否展示清空按钮
  isShowValidMsg: true,//是否展示校验信息
  types: [] as Array<TypeInfoMin>,//分类信息
  exnames: [] as string[],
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
  keyid: true,//流程关键字
  flowjson: true,//流程JSON
  typeids: true,//分类IDS
  model: true,//内容模型
  exname: true,//附件扩展名
});

// 表单默认值
const form = reactive({
  id: '',
  ctime: '',
  etime: '',
  euserkey: '',
  cuserkey: '',
  state: '0',
  note: '',
  name: '',
  keyid: '',
  flowjson: '',
  typeids: '',
  model: 'SYS_ALL',
  exname: '',
})
const chooseType = (type: TypeInfoMin) => {
  if (!formCtrl.types.map(node => node.id).includes(type.id)) {
    formCtrl.types.push(type);
  } else {
    notice.byInfo('请勿重复选中分类');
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
const delType = (id: string) => {
  const index = formCtrl.types.findIndex(t => t.id === id); // 假设 SkcTag 有一个唯一的 id 属性
  if (index !== -1) {
    formCtrl.types.splice(index, 1); // 移除一个元素
  }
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
    name: true,
    keyid: false,
    flowjson: false,
    typeids: true,
    model: true,
    exname: true,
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
      id: false,
      ctime: false,
      etime: false,
      euserkey: false,
      cuserkey: false,
      state: false,
      note: true,
      name: true,
      keyid: false,
      flowjson: false,
      typeids: true,
      model: true,
      exname: true,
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
      keyid: true,
      flowjson: true,
      typeids: true,
      model: true,
      exname: true,
    });
  }
}

/**
 * 展示信息（加载用户信息）
 */
const viewData = async (id: string) => {
  farm2Request.submit('api/aiflowchunkflow/' + id, RequestTypeEnum.get, isLoading).then((response: DataResponse) => {
    Object.assign(form, response.data);
    formCtrl.exnames = form.exname ? form.exname.split(",") : [];
    chooseTypeRef.value.getTypes(form.typeids ? form.typeids.split(',') : [], (types: Array<TypeInfoMin>) => {
      formCtrl.types = types;
    });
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
    farm2Request.submit('api/aiflowchunkflow', RequestTypeEnum.post, isLoading, form).then(() => {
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
    farm2Request.submit('api/aiflowchunkflow/' + form.id, RequestTypeEnum.put, isLoading, form).then(() => {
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
  //按当前模型归集限制字段，隐藏字段强制清空，防止切换模型后残留脏数据（后端选举会因此永不命中）
  if (['SYS_ALL', 'KNOW', 'FILE'].includes(form.model)) {
    form.typeids = formCtrl.types.map(t => t.id).join(",");//知识分类
  } else {
    form.typeids = '';//分类/标签的任务不携带知识分类
  }
  form.exname = form.model === 'FILE' ? formCtrl.exnames.join(",") : '';
  await ruleFormRef.value.validate((valid: boolean) => { if (valid) { func() } });
}
//------------------------------------------------------------------------------------
onMounted(() => {
  eventBus.on(PageEvent.data_form_open, (paras) => {//注册打开 form 表单方法
    drawerWinOpen((paras as { isOpen: boolean }).isOpen, (paras as { type: FormParam }).type);
  })
});
</script>
