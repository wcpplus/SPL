<template>
  <el-drawer v-model="formCtrl.isDrawerOpen" class="farm2-data-form" :append-to-body="true" :with-header="false"
    size="500px">
    <div class="title">{{ currentFormType.type.title }}数据</div>
    <el-form :show-message="formCtrl.isShowValidMsg" v-loading="isLoading" :model="form" label-width="auto"
      ref="ruleFormRef" :disabled="!formCtrl.isAbledForm" @submit.prevent>
      <el-form-item label="主鍵:" prop="id" v-if="isShowform.id" :rules="v.getRules(false, 0, 16)">
        <el-input v-model="form.id" />
      </el-form-item>
      <el-form-item label="对象类型：" prop="objecttype" v-if="isShowform.objecttype" :rules="v.getRules(true, 0, 64)">
        <el-select v-model="form.objecttype" clearable filterable popper-class="event-cascade-select"
          placeholder="请选择（按分组）" style="width: 260px" @change="onObjectTypeChange">
          <el-option-group v-for="grp in cascade" :key="grp.group" :label="'▾ ' + grp.title">
            <el-option v-for="item in grp.objects" :key="item.key" :label="item.title + ' : ' + item.key"
              :value="item.key" class="event-group-option" />
          </el-option-group>
        </el-select>
      </el-form-item>
      <el-form-item label="行为类型：" prop="actiontype" v-if="isShowform.actiontype" :rules="v.getRules(true, 0, 64)">
        <el-select v-model="form.actiontype" clearable filterable placeholder="请先选择对象" style="width: 260px"
          :disabled="!form.objecttype" @change="onActionTypeChange">
          <el-option v-for="item in availableActions" :key="item.key" :label="item.title + ' : ' + item.key"
            :value="item.key" />
        </el-select>
      </el-form-item>
      <el-form-item label="名称：" prop="name" v-if="isShowform.name" :rules="v.getRules(true, 0, 128)">
        <el-input v-model="form.name" autosize type="textarea" />
      </el-form-item>
      <el-form-item label="状态：" prop="state" v-if="isShowform.state" :rules="v.getRules(true)">
        <el-select v-model="form.state" placeholder="请选择">
          <el-option label="启用" value="1" />
          <el-option label="禁用" value="0" />
        </el-select>
      </el-form-item>
      <el-form-item label="消息主题模板：" prop="msgtitle" v-if="isShowform.msgtitle" :rules="v.getRules(true, 0, 256)">
        <div style="display: flex; align-items: flex-start; gap: 8px;width: 100%;">
          <el-input ref="titleInputRef" v-model="form.msgtitle" :autosize="{ minRows: 2, maxRows: 4 }"
            type="textarea" style="flex: 1;" />
          <el-button type="primary" plain size="small" @click="openVarChoose('title')">插入变量</el-button>
        </div>
      </el-form-item>
      <el-form-item label="消息内容模板：" prop="msgcontent" v-if="isShowform.msgcontent" :rules="v.getRules(true, 0, 32767)">
        <div style="display: flex; align-items: flex-start; gap: 8px;width: 100%;">
          <el-input ref="contentInputRef" v-model="form.msgcontent" :autosize="{ minRows: 4, maxRows: 8 }"
            type="textarea" style="flex: 1;" />
          <el-button type="primary" plain size="small" @click="openVarChoose('content')">插入变量</el-button>
        </div>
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

    <!--模板插入变量（变量清单随选中的对象+动作自动识别：通用变量+该事件自定义参数）-->
    <Emsg_var_choose ref="varChooseRef" :params="currentActionParams"
      :objecttype="form.objecttype" :choosehandle="onVarChosen" />

  </el-drawer>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
import { computed, inject, nextTick, onMounted, reactive, ref } from 'vue';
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
import Emsg_var_choose from './emsg_var_choose.vue';
const eventBus = inject('eventBus') as Emitter<Record<EventType, unknown>>;
const ruleFormRef = ref()//表单对象（可调用验证表单，清空表单方法）
const isLoading = ref(false);//加载状态：true|false
const isRetainForm = ref(false);//提交后是否保留表单
const currentFormType = reactive<FormParam>({ type: getViewType(), id: '', data: {} });//表单类型

//事件级联：分组 → 对象 → 绑定动作（后端 /api/eventlog/cascade，已过滤退役对象与瞬态事件）
interface ParamMeta { key: string; title: string; type: string }
interface ActionMeta { title: string; key: string; params: ParamMeta[] }
interface CascadeObject { key: string; title: string; actions: ActionMeta[] }
interface CascadeGroup { group: string; title: string; objects: CascadeObject[] }
const cascade = ref<CascadeGroup[]>([]);

//当前选中对象绑定的动作（对象未选时为空）
const availableActions = computed<ActionMeta[]>(() =>
  cascade.value.flatMap(grp => grp.objects).find(obj => obj.key === form.objecttype)?.actions ?? []
);

//当前选中事件的自定义参数（模板"插入变量"清单；未选动作时为空，只显示通用变量）
const currentActionParams = computed<ParamMeta[]>(() =>
  availableActions.value.find(a => a.key === form.actiontype)?.params ?? []
);

//---------------- 模板插入变量（标题/内容光标处插入，变量清单随选中事件变化） ----------------
const titleInputRef = ref();
const contentInputRef = ref();
const varChooseRef = ref<InstanceType<typeof Emsg_var_choose>>();
//当前操作的输入目标（点"插入变量"时记住，选中变量后据此插入）
const activeInput = ref<'title' | 'content'>('title');

const openVarChoose = (target: 'title' | 'content') => {
  activeInput.value = target;
  varChooseRef.value?.openWin(true);
};

const onVarChosen = (v: { placeholder: string }) => {
  const isTitle = activeInput.value === 'title';
  const inputEl = (isTitle
    ? titleInputRef.value?.textarea
    : contentInputRef.value?.textarea) as HTMLTextAreaElement | undefined;
  const oldVal = isTitle ? form.msgtitle : form.msgcontent;
  const pos = inputEl?.selectionStart ?? -1;
  const newVal = pos >= 0
    ? oldVal.slice(0, pos) + v.placeholder + oldVal.slice(pos)
    : oldVal + v.placeholder;
  if (isTitle) {
    form.msgtitle = newVal;
  } else {
    form.msgcontent = newVal;
  }
  //还原焦点并把光标移到插入内容之后，便于连续编辑
  nextTick(() => {
    if (inputEl) {
      const caret = (pos >= 0 ? pos : oldVal.length) + v.placeholder.length;
      inputEl.focus();
      inputEl.setSelectionRange(caret, caret);
    }
  });
};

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
  state: true,//状态
  note: false,//备注
  name: true,//名称
  objecttype: true,//对象类型
  actiontype: true,//行为类型
  msgtitle: true,//消息主题模板
  msgcontent: true,//消息内容模板
});

// 表单默认值
const form = reactive({
  id: '',
  state: '1',
  note: '',
  name: '',
  objecttype: '',
  actiontype: '',
  msgtitle: '',
  msgcontent: '',
})

/**
 * 根据对象类型和行为类型生成默认名称
 */
const generateDefaultName = () => {
  if (form.objecttype && form.actiontype) {
    const allObjects = cascade.value.flatMap(grp => grp.objects);
    const objectTypeTitle = allObjects.find(item => item.key === form.objecttype)?.title || form.objecttype;
    const actionTypeTitle = availableActions.value.find(item => item.key === form.actiontype)?.title
      || form.actiontype;
    form.name = `${objectTypeTitle}-${actionTypeTitle}`;
  }
}

/**
 * 切换对象：清空不匹配的已选动作，再生成名称
 */
const onObjectTypeChange = () => {
  if (form.actiontype && !availableActions.value.some(item => item.key === form.actiontype)) {
    form.actiontype = '';
  }
  generateDefaultName();
}

/**
 * 监听行为类型变化，自动生成名称
 */
const onActionTypeChange = () => {
  generateDefaultName();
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
    if (formParam?.type.key !== currentFormType?.type.key && ruleFormRef.value) {
      ruleFormRef.value.resetFields();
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
    id: false,//主鍵
    state: true,//状态
    note: false,//备注
    name: true,//名称
    objecttype: true,//对象类型
    actiontype: true,//行为类型
    msgtitle: true,//消息主题模板
    msgcontent: true,//消息内容模板
  });
  // 清空表单，重置默认值
  onResetForm();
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
      id: false,//主鍵
      state: true,//状态
      note: false,//备注
      name: true,//名称
      objecttype: true,//对象类型
      actiontype: true,//行为类型
      msgtitle: true,//消息主题模板
      msgcontent: true,//消息内容模板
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
      state: true,
      note: true,
      name: true,
      objecttype: true,
      actiontype: true,
      msgtitle: true,
      msgcontent: true,
    });
  }
}

/**
 * 展示信息（加载用户信息）
 */
const viewData = async (id: string) => {
  farm2Request.submit('api/emsgevent/' + id, RequestTypeEnum.get, isLoading).then((response: DataResponse) => {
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
    farm2Request.submit('api/emsgevent', RequestTypeEnum.post, isLoading, form).then(() => {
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
    farm2Request.submit('api/emsgevent/' + form.id, RequestTypeEnum.put, isLoading, form).then(() => {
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
  if (ruleFormRef.value) {
    ruleFormRef.value.resetFields();
  }
}

/**
 * 校验表单，准备提交
 * @param func
 */
const onSubmitForm = async (func: () => void) => {
  if (!ruleFormRef.value) return;
  await ruleFormRef.value.validate((valid: boolean) => { if (valid) { func() } });
}

/**
 * 加载事件级联（分组 → 对象 → 绑定动作）
 */
const loadCascade = () => {
  farmClientUtils.postObject('api/eventlog/cascade', {}, (list: object) => {
    cascade.value = (list as CascadeGroup[]) || [];
  }, isLoading)
}

//------------------------------------------------------------------------------------
onMounted(() => {
  loadCascade();
  eventBus.on(PageEvent.data_form_open, (paras) => {//注册打开form表单方法
    drawerWinOpen((paras as { isOpen: boolean }).isOpen, (paras as { type: FormParam }).type);
  })
});
</script>

<!-- 事件对象下拉的分组样式（下拉面板 teleport 到 body，必须全局非 scoped） -->
<style>
/*分组标题：默认是小号灰字，加强为带底色块和主题色竖条的醒目标题。
  注意不能用负 margin 外扩，会把内容撑宽导致下拉出现横向滚动条*/
.el-select-group__title {
  margin: 4px 0 2px;
  padding: 6px 10px !important;
  height: auto !important;
  line-height: 1.4 !important;
  font-size: 13px;
  font-weight: 700;
  color: var(--el-color-primary) !important;
  background: var(--el-color-primary-light-9);
  border-left: 3px solid var(--el-color-primary);
}
/*组内对象缩进，强化与分组标题的层级（取值保守，避免撑宽弹层）*/
.event-group-option {
  padding-left: 20px !important;
}
/*该下拉弹层禁止横向滚动（宽度固定跟随触发器，纵向滚动即可）*/
.event-cascade-select .el-scrollbar__wrap {
  overflow-x: hidden;
}
</style>
