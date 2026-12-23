<template>
  <el-drawer v-model="formCtrl.isDrawerOpen" class="farm2-data-form" :append-to-body="true" :with-header="false"
    size="500px">
    <div class="title">{{ currentFormType.type.title }}数据</div>
    <el-form :show-message="formCtrl.isShowValidMsg" v-loading="isLoading" :model="form" label-width="auto"
      ref="ruleFormRef" :disabled="!formCtrl.isAbledForm">
      <el-form-item label="主鍵:" prop="id" v-if="isShowform.id" :rules="v.getRules(true, 0, 16)">
        <el-input v-model="form.id" />
      </el-form-item>
      <el-form-item label="接收人类型:" prop="receivertype" v-if="isShowform.receivertype" :rules="v.getRules(true, 0, 16)">
        <el-select v-model="form.receivertype" clearable placeholder="请选择" style="width: 240px" @change="onReceiverTypeChange">
          <el-option v-for="item in recieverTypes" :key="item.key" :label="item.note + ' : ' + item.key"
            :value="item.key" />
        </el-select>
      </el-form-item>
      <el-form-item label="接收者关键字:" prop="receiverkey" :rules="v.getRules(true)" v-if="form.receivertype === 'SPECIFIED_USER'||form.receivertype === 'SPECIFIED_ROLE'||form.receivertype === 'SPECIFIED_POSITION'" >
        <!-- 当类型为SPECIFIED_USER时显示用户选择按钮 -->
        <div v-if="form.receivertype === 'SPECIFIED_USER'" style="display: flex; gap: 10px;">
          <el-input v-model="selectedUserName" readonly placeholder="请选择用户" style="flex: 1;" />
          <el-button type="primary" @click="openUserChoose">选择用户</el-button>
        </div>
        <!-- 当类型为SPECIFIED_ROLE时显示角色选择按钮 -->
        <div v-else-if="form.receivertype === 'SPECIFIED_ROLE'" style="display: flex; gap: 10px;">
          <el-input v-model="selectedRoleName" readonly placeholder="请选择角色" style="flex: 1;" />
          <el-button type="primary" @click="openRoleChoose">选择角色</el-button>
        </div>
        <!-- 当类型为SPECIFIED_POSITION时显示岗位选择按钮（v0.20 接收人类型扩展） -->
        <div v-else-if="form.receivertype === 'SPECIFIED_POSITION'" style="display: flex; gap: 10px;">
          <el-input v-model="selectedPositionName" readonly placeholder="请选择岗位" style="flex: 1;" />
          <el-button type="primary" @click="openPositionChoose">选择岗位</el-button>
        </div>
        <!-- 其他类型显示普通输入框 -->
        <el-input v-else v-model="form.receiverkey" />
      </el-form-item>
      <el-form-item label="跳过操作人:" prop="skipself" v-if="isShowform.skipself">
        <el-switch
          v-model="form.skipself"
          active-value="1"
          inactive-value="0"
          active-text="跳过"
          inactive-text="不跳过"
          inline-prompt />
        <span style="margin-left: 12px; color: #909399; font-size: 12px;">
          开启后若接收人恰好是操作人本人，则不发该通知
        </span>
      </el-form-item>
      <el-form-item label="规则ID:" prop="emsgeventid" v-if="isShowform.emsgeventid" :rules="v.getRules(true, 0, 16)">
        <el-input v-model="form.emsgeventid" />
      </el-form-item>
      <el-form-item label="创建时间:" prop="ctime" v-if="isShowform.ctime" :rules="v.getRules(true, 0, 7)">
        <el-input v-model="form.ctime" />
      </el-form-item>
      <el-form-item label="创建用户:" prop="cuserkey" v-if="isShowform.cuserkey" :rules="v.getRules(true, 0, 32)">
        <el-input v-model="form.cuserkey" />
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
  <!-- 用户选择对话框 -->
  <Localuser_choose ref="userChooseRef" :choose-handle="userChooseHandle"></Localuser_choose>
  <!-- 角色选择对话框 -->
  <Role_choose ref="roleChooseRef" :choosehandle="roleChooseHandle"></Role_choose>
  <!-- 岗位选择对话框（单选） -->
  <Hrposition_choose_win ref="positionChooseRef" :single="true" :choosehandle="positionChooseHandle"></Hrposition_choose_win>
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
import Localuser_choose from '@/views/system/localuser/localuser_choose.vue';
import Role_choose from '@/views/system/role/role_choose.vue';
import Hrposition_choose_win from '@/views/back_console/hr/hrposition/components/hrposition_choose_win.vue';
const eventBus = inject('eventBus') as Emitter<Record<EventType, unknown>>;
const ruleFormRef = ref()//表单对象（可调用验证表单，清空表单方法）
const isLoading = ref(false);//加载状态：true|false
const isRetainForm = ref(false);//提交后是否保留表单
const currentFormType = reactive<FormParam>({ type: getViewType(), id: '', data: {} });//表单类型
const recieverTypes = ref<Array<{ key: string; note: string }>>([]);
const userChooseRef = ref();
const roleChooseRef = ref();
const positionChooseRef = ref();
const selectedUserName = ref('');
const selectedRoleName = ref('');
const selectedPositionName = ref('');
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
  receivertype: true,//接收人类型
  receiverkey: true,//接收人关键字
  skipself: true,//跳过操作人
  emsgeventid: false,//规则ID
  ctime: false,//创建时间
  cuserkey: false,//创建用户
});

// 表单默认值
const form = reactive({
  id: '',
  receivertype: '',
  receiverkey: '',
  skipself: '0',//默认不跳过操作人（v0.9.0 起）
  emsgeventid: '',
  ctime: '',
  cuserkey: '',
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
    id: false,
    receivertype: true,
    receiverkey: true,
    skipself: true,
    emsgeventid: false,
    ctime: false,
    cuserkey: false,
  });
  // 处理传入的id2参数
  const paramWithId2 = formParam as unknown as { id2?: string };
  if (paramWithId2?.id2) {
    form.emsgeventid = paramWithId2.id2;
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
      receivertype: true,
      receiverkey: true,
      skipself: true,
      emsgeventid: false,
      ctime: false,
      cuserkey: false,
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
      receivertype: true,
      receiverkey: true,
      skipself: true,
      emsgeventid: true,
      ctime: true,
      cuserkey: true,
    });
  }
}

/**
 * 展示信息（加载用户信息）
 */
const viewData = async (id: string) => {
  farm2Request.submit('api/emsguser/' + id, RequestTypeEnum.get, isLoading).then((response: DataResponse) => {
    Object.assign(form, response.data)
    // 根据receiverkey回显名称
    if (form.receivertype === 'SPECIFIED_USER' && form.receiverkey) {
      selectedUserName.value = form.receiverkey;
    } else if (form.receivertype === 'SPECIFIED_ROLE' && form.receiverkey) {
      selectedRoleName.value = form.receiverkey;
    } else if (form.receivertype === 'SPECIFIED_POSITION' && form.receiverkey) {
      //岗位回显名称：查岗位详情取 NAME；岗位被删/无权限时兜底显示原 ID
      selectedPositionName.value = form.receiverkey;
      farm2Request.submit('api/hrposition/' + form.receiverkey, RequestTypeEnum.get, isLoading)
        .then((posResp: DataResponse) => {
          const pos = posResp.data as { name?: string } | undefined;
          if (pos?.name) {
            selectedPositionName.value = pos.name;
          }
        }).catch(() => { /* 兜底保留 ID 回显 */ });
    }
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
    farm2Request.submit('api/emsguser', RequestTypeEnum.post, isLoading, form).then(() => {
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
    farm2Request.submit('api/emsguser/' + form.id, RequestTypeEnum.put, isLoading, form).then(() => {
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
  selectedUserName.value = '';
  selectedRoleName.value = '';
  selectedPositionName.value = '';
}

/**
 * 校验表单，准备提交
 * @param func
 */
const onSubmitForm = async (func: () => void) => {
  await ruleFormRef.value.validate((valid: boolean) => { if (valid) { func() } });
}

/**
 * 接收人类型改变时清空receiverkey和选择器
 */
const onReceiverTypeChange = () => {
  form.receiverkey = '';
  selectedUserName.value = '';
  selectedRoleName.value = '';
  selectedPositionName.value = '';
}

/**
 * 打开用户选择窗口
 */
const openUserChoose = () => {
  userChooseRef.value.openWin(true);
}

/**
 * 用户选择回调
 */
const userChooseHandle = (userkeys: string[]) => {
  if (userkeys && userkeys.length > 0) {
    form.receiverkey = userkeys[0];
    selectedUserName.value = userkeys[0];
  }
  userChooseRef.value.openWin(false);
}

/**
 * 打开角色选择窗口
 */
const openRoleChoose = () => {
  roleChooseRef.value.openWin();
}

/**
 * 角色选择回调
 */
const roleChooseHandle = (roleKeys: string[]) => {
  if (roleKeys && roleKeys.length > 0) {
    form.receiverkey = roleKeys[0];
    selectedRoleName.value = roleKeys[0];
  }
}

/**
 * 打开岗位选择窗口
 */
const openPositionChoose = () => {
  positionChooseRef.value.openWin(true);
}

/**
 * 岗位选择回调（hrposition_choose_win 返回 {ID,NAME,CODE}[]，单选取首行；存 ID 显 NAME）
 */
const positionChooseHandle = (rows: Array<{ ID: string; NAME: string; CODE: string }>) => {
  if (rows && rows.length > 0) {
    form.receiverkey = rows[0].ID;
    selectedPositionName.value = rows[0].NAME;
  }
}

/**
 * 加载占位符数据
 */
const loadUserTypes = () => {
  farm2Request.submit('api/emsguser/receiverTypes', RequestTypeEnum.post, isLoading, {}).then((response: DataResponse) => {
    recieverTypes.value = (response.data as Array<{ key: string; note: string }>) || [];
  }).catch((msg: string) => {
    console.error('加载用户类型失败:', msg);
    notice.byError('加载用户类型失败');
  });
}
//------------------------------------------------------------------------------------
onMounted(() => {
  loadUserTypes();
  eventBus.on(PageEvent.data_form_open, (paras) => {//注册打开form表单方法
    drawerWinOpen((paras as { isOpen: boolean }).isOpen, (paras as { type: FormParam }).type);
  })
});
</script>
