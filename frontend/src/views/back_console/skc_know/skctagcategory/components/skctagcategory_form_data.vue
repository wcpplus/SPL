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
      <el-form-item prop="appmodel" v-if="isShowform.appmodel && isStyleKeyAble" :rules="v.getRules(false)">
        <template #label>
          <span style="display:inline-flex;align-items:center;gap:4px;">
            业务类型：
            <el-tooltip placement="top" effect="light">
              <template #content>
                <div style="max-width:320px;line-height:1.6;">
                  <div>标记该类别在哪些业务模块优先展示。</div>
                  <div>选项来源：<b>系统管理 → 数据字典 → 字典编号 <code>TYPE_TAG_CATEGORY_APPMODEL</code></b>。</div>
                  <div style="color:#909399;">如需新增/调整业务类型，请在上述字典项下维护后再回到此表单选择。</div>
                </div>
              </template>
              <el-icon style="cursor:help;color:var(--el-color-info);">
                <QuestionFilled />
              </el-icon>
            </el-tooltip>
          </span>
        </template>
        <el-select v-model="form.appmodel" multiple placeholder="选择业务类型">
          <el-option :label="value.name" v-for="value in dicTypes" :key="value.keyid" :value="value.keyid" />
        </el-select>
      </el-form-item>
      <el-form-item prop="taglevel" :rules="v.getRules(false)">
        <template #label>
          <span style="display:inline-flex;align-items:center;gap:4px;">
            标签分级：
            <el-tooltip placement="top" effect="light">
              <template #content>
                <div style="max-width:320px;line-height:1.6;color:#777777;">
                  <div><b>不选</b>：该类别不设分级，其下标签视为未分级。</div>
                  <div><b>领域 DOMAIN</b>：最高层，划分知识所属学科/业务领域（如"化学"、"财务"）。</div>
                  <div><b>实体 ENTITY</b>：领域内的具体对象/概念（如"分子"、"客户"）。</div>
                  <div><b>场景 SCENE</b>：实体所处的情境、事件或流程（如"实验"、"报销"）。</div>
                  <div><b>管理 MANAGE</b>：与业务管控相关的标签（如"标准"、"制度"）。</div>
                </div>
              </template>
              <el-icon style="cursor:help;color:var(--el-color-info);">
                <QuestionFilled />
              </el-icon>
            </el-tooltip>
          </span>
        </template>
        <el-select v-model="form.taglevel" clearable placeholder="不设分级">
          <el-option v-for="lv in tagLevelOptions" :key="lv.value" :label="lv.label" :value="lv.value">
            <div style="display:flex;align-items:center;justify-content:space-between;gap:12px;">
              <span>{{ lv.label }}</span>
              <span style="color:#909399;font-size:12px;">{{ lv.desc }}</span>
            </div>
          </el-option>
        </el-select>
        <div style="color:#909399;font-size:12px;line-height:1.4;margin-top:2px;">
          分级从高到低：领域 &gt; 实体 &gt; 场景 &gt; 管理；不选则未分级。
        </div>
      </el-form-item>
      <el-form-item label="排序：" prop="sortcode" v-if="isShowform.sortcode" :rules="v.getRules(true)">
        <el-input-number v-model="form.sortcode" />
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
  </el-drawer>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
import { computed, inject, onMounted, reactive, ref } from 'vue';
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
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
import type { DicType } from '@/views/system/dictype/utils/dictype';
import { QuestionFilled } from '@element-plus/icons-vue';
const eventBus = inject('eventBus') as Emitter<Record<EventType, unknown>>;
const sysConfig = useSystemConfigStore();
//是否启用知识分类和标签的自定义业务类型（参数：farm2.config.system.style.key.able），控制业务类型字段显示
const isStyleKeyAble = computed(() => sysConfig.isConfigTrue('farm2.config.system.style.key.able'));
// 标签分级选项 + 简短含义（下拉行右侧灰字 & Tooltip 详解见模板）
const tagLevelOptions = [
  { value: 'DOMAIN', label: '领域(DOMAIN)', desc: '学科/业务领域' },
  { value: 'ENTITY', label: '实体(ENTITY)', desc: '具体对象或概念' },
  { value: 'SCENE', label: '场景(SCENE)', desc: '情境/事件/流程' },
  { value: 'MANAGE', label: '管理(MANAGE)', desc: '业务管控相关' },
];
const ruleFormRef = ref()//表单对象（可调用验证表单，清空表单方法）
const isLoading = ref(false);//加载状态：true|false
const isRetainForm = ref(false);//提交后是否保留表单
const currentFormType = reactive<FormParam>({ type: getViewType(), id: '', data: {} });//表单类型
const dicTypes = reactive([]) as Array<DicType>;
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
  id: false,//主鍵
  ctime: false,//创建时间
  etime: false,//修改时间
  euserkey: false,//修改用户
  cuserkey: false,//创建用户
  state: false,//状态
  note: true,//备注
  name: true,//名称
  sortcode: true,//排序
  appmodel: true,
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
  sortcode: 1,
  appmodel: [] as Array<string>,
  taglevel: '',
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
    if (isStyleKeyAble.value) {//参数关闭时不加载业务类型字典，减少无效请求
      loadDicTypes();
    }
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
    id: false,
    ctime: false,
    etime: false,
    euserkey: false,
    cuserkey: false,
    state: false,
    note: true,
    name: true,
    sortcode: true,
  });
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
      sortcode: true,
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
  }
}

/**
 * 展示信息（加载用户信息）
 */
const viewData = async (id: string) => {
  farm2Request.submit('api/skctagcategory/' + id, RequestTypeEnum.get, isLoading).then((response: DataResponse) => {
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
    farm2Request.submit('api/skctagcategory', RequestTypeEnum.post, isLoading, form).then(() => {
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
    farm2Request.submit('api/skctagcategory/' + form.id, RequestTypeEnum.put, isLoading, form).then(() => {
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
const loadDicTypes = () => {
  farmClientUtils.postList('api/dictype/dicTypes', { id: 'TYPE_TAG_CATEGORY_APPMODEL' }, (list: []) => {
    Object.assign(dicTypes, list);
  })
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
