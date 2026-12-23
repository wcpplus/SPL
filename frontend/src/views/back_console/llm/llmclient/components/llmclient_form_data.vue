<template>
  <el-drawer v-model="formCtrl.isDrawerOpen" class="farm2-data-form" :append-to-body="true" :with-header="false"
    size="500px">
    <div class="title">{{ currentFormType.type.title }}数据</div>
    <el-form :show-message="formCtrl.isShowValidMsg" v-loading="isLoading" :model="form" label-width="auto"
      ref="ruleFormRef" :disabled="!formCtrl.isAbledForm">
      <el-form-item label="主鍵:" prop="id" v-if="isShowform.id" :rules="v.getRules(true, 0, 16)">
        <el-input v-model="form.id" />
      </el-form-item>
      <el-form-item label="修改时间:" prop="etime" v-if="isShowform.etime" :rules="v.getRules(true, 0, 7)">
        <el-input v-model="form.etime" />
      </el-form-item>
      <el-form-item label="名称：" prop="name" v-if="isShowform.name" :rules="v.getRules(true, 0, 128)">
        <el-input v-model="form.name" autosize type="textarea" />
      </el-form-item>
      <el-form-item label="功能类型：" prop="funckey" v-if="isShowform.funckey" :rules="v.getRules(true)">
        <el-select v-model="form.funckey" @change="handleSelectChange" placeholder="请选择">
          <el-option v-for="key in funcKeys" :key="key" :label="key.split(':')[1]" :value="key.split(':')[0]" />
        </el-select>
      </el-form-item>
      <el-form-item label="实现类CLASS：" prop="implclass" v-if="isShowform.implclass" :rules="v.getRules(true, 0, 256)">
        <el-select v-model="form.implclass" placeholder="请选择" @change="handleImplChange">
          <el-option v-for="node in implsArray" :key="node.className" :label="shortClassName(node.className) +'  '+ node.title"
            :value="node.className" />
        </el-select>
      </el-form-item>
      <el-form-item label="baseUrl：" prop="baseurl" v-if="isShowform.baseurl"
        :rules="v.getRules(paramRequired.baseurl, 0, 256)">
        <el-input v-model="form.baseurl" autosize type="textarea" />
      </el-form-item>
      <el-form-item label="apiKey：" prop="apikey" v-if="isShowform.apikey"
        :rules="v.getRules(paramRequired.apikey, 0, 256)">
        <el-input v-model="form.apikey" type="password" show-password autosize />
      </el-form-item>
      <el-form-item label="modelKey：" prop="modelkey" v-if="isShowform.modelkey"
        :rules="v.getRules(paramRequired.modelkey, 0, 256)">
        <el-input v-model="form.modelkey" autosize type="textarea" />
      </el-form-item>
      <el-form-item label="最大提示词长度:" prop="tokensize" v-if="isShowform.tokensize"
        :rules="v.getRules(paramRequired.tokensize)">
        <el-input-number v-model="form.tokensize" /><span style="color: chocolate;">（超出会截断）</span>
      </el-form-item>
      <el-form-item label="向量维度:" prop="dimensions" v-if="isShowform.dimensions"
        :rules="v.getRules(paramRequired.dimensions)">
        <el-input-number v-model="form.dimensions" />
      </el-form-item>
      <el-form-item label="向量格式:" prop="enformat" v-if="isShowform.enformat"
        :rules="v.getRules(paramRequired.enformat, 0, 256)">
        <el-input v-model="form.enformat" autosize type="textarea" />
      </el-form-item>
      <el-form-item label="状态：" prop="state" v-if="isShowform.state" :rules="v.getRules(true)">
        <el-select v-model="form.state" placeholder="请选择">
          <el-option label="可用" value="1" />
          <el-option label="禁用" value="0" />
        </el-select>
      </el-form-item>
      <el-form-item label="深度思考：" prop="state" v-if="isShowform.thinkable">
        <el-select v-model="form.thinkable" placeholder="请选择">
          <el-option label="默认" value="1" />
          <el-option label="禁用" value="0" />
        </el-select>
      </el-form-item>
      <el-form-item label="支持工具调用：" prop="toolable" v-if="isShowform.toolable">
        <el-switch v-model="form.toolable" active-value="1" inactive-value="0"
          style="--el-switch-on-color: #13ce66;" />
        <span style="color: #909399;font-size: 12px;">&nbsp;开启后智能体对话节点 AUTO 自动选型可命中该客户端</span>
      </el-form-item>
      <hr style="margin-bottom: 20px;" />
      <el-form-item label="自定义标题：" prop="title" v-if="isShowform.title" :rules="v.getRules(true, 0, 128)">
        <el-input v-model="form.title" autosize type="textarea" />
      </el-form-item>
      <el-form-item label="备注：" prop="note" v-if="isShowform.note" :rules="v.getRules(false, 0, 256)">
        <el-input v-model="form.note" autosize type="textarea" />
      </el-form-item>

      <el-form-item label="指令类型：" prop="note"
        v-if="false && isShowform.appkeys && appKeys.filter((k) => { return k.funckey == form.funckey }).length > 0">
        <el-checkbox-group v-model="appKeysCheckList">
          <el-checkbox v-for="appkey in appKeys.filter((k) => { return k.funckey == form.funckey })" :key="appkey.key"
            :label="appkey.title + ':' + appkey.key" :value="appkey.key" />
        </el-checkbox-group>
      </el-form-item>

      <el-collapse style="margin-bottom: 20px;" v-if="isShowform.proxyip">
        <el-collapse-item name="1">
          <template #title>
            <div style="font-weight: 700;padding-left: 10px;">添加代理&nbsp;</div>
          </template>
          <template #icon="{ isActive }">
            <span class="icon-ele">
              {{ isActive ? '- 收起' : '- 打开设置' }}
            </span>
          </template>
          <el-form-item label="代理IP:" prop="proxyip" v-if="isShowform.proxyip" :rules="v.getRules(false, 0, 32)">
            <el-input v-model="form.proxyip" />
          </el-form-item>
          <el-form-item label="代理端口:" prop="proxyport" v-if="isShowform.proxyport" :rules="v.getRules(false)">
            <el-input-number v-model="form.proxyport" />
          </el-form-item>
        </el-collapse-item>
      </el-collapse>
      <el-form-item>
        <el-row class="farm2-form-button">
          <el-col :span="14">
            <el-button v-if="formCtrl.isShowSubmit" type="primary" @click="onSubmitForm(addData)">提交{{
              currentFormType.type.title }}</el-button>
            <el-switch v-if="formCtrl.isShowRetain" v-model="isRetainForm" size="small" inactive-text="提交后保留表单" />
          </el-col>
          <el-col :span="10" class="farm2-right">
            <el-button v-if="formCtrl.isShowReset" type="warning" @click="onResetForm">清空</el-button>
            <!--v-if 必须在 popconfirm 外层：#reference 插槽要求恰好一个子节点，条件放按钮上会在创建模式渲染空插槽（ElOnlyChild 报错）-->
            <el-popconfirm v-if="formCtrl.isShowTest" title="测试接口需要提交更新，是否继续?" width="250"
              @confirm="testInter()">
              <template #reference>
                <el-button type="success" plain>测试接口</el-button>
              </template>
            </el-popconfirm>
            <el-button v-if="formCtrl.isShowSubmit" type="info" plain @click="drawerWinOpen(false)">取消</el-button>
          </el-col>
        </el-row>
      </el-form-item>
    </el-form>
  </el-drawer>
  <!--模型接口测试组件-->
  <llmclient_inter_test ref="InterTestWinRef"></llmclient_inter_test>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
import llmclient_inter_test from './llmclient_inter_test.vue';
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
const implsMap = new Map<string, Array<ImplType>>();
const funcKeys = reactive<string[]>([]);//实现类型数组
const implsArray = reactive<ImplType[]>([]);//当前模型功能key对应的实现类，在模型功能key改变时更新
const appKeys = reactive<{ key?: string; title?: string; funckey?: string }[]>([]);//当前模型功能key对应的实现类，在模型功能key改变时更新
const appKeysCheckList = ref<string[]>([]);//表单中的指令key
const InterTestWinRef = ref();
//对实现类信息的封装
type ImplType = {
  title: string;
  note: string;
  funcKey: string;
  className: string;
  //该实现需要配置的参数及默认值（key不存在=隐藏该参数；为null时按原逻辑展示）
  needParams?: Record<string, { defaultValue: string; required: boolean }> | null;
};
//实现类className -> 实现类信息（用于查询needParams）
const implClassMap = new Map<string, ImplType>();

/**
 * 完整class名转短类名（com.farm2.llm.client.impl.XxxImpl -> XxxImpl）
 */
const shortClassName = (className: string) => {
  const idx = className ? className.lastIndexOf('.') : -1;
  return idx >= 0 ? className.substring(idx + 1) : className;
}
//受needParams控制的表单项key
const PARAM_KEYS = ['baseurl', 'apikey', 'modelkey', 'tokensize', 'dimensions', 'enformat', 'toolable'] as const;
type ParamKey = typeof PARAM_KEYS[number];
//各参数项的必填规则（默认与历史硬编码一致，选中实现类后按needParams动态更新）
const paramRequired = reactive<Record<ParamKey, boolean>>({
  baseurl: true,
  apikey: false,
  modelkey: true,
  tokensize: true,
  dimensions: false,
  enformat: false,
  toolable: false,
});
//页面控制
const formCtrl = reactive({
  isShowRetain: true,//是否展示（提交后保留表单）选项
  isShowSubmit: true,//是否展示提交按钮
  isDrawerOpen: false,//当前窗口是否打开
  isAbledForm: false,//是否禁用表单
  isShowReset: true,//是否展示清空按钮
  isShowValidMsg: true,//是否展示校验信息
  isShowTest: false,//是否展示测试接口按钮（仅修改窗口展示）
});

//是否展示字段
const isShowform = reactive({
  id: true,//主鍵
  state: false,//状态
  note: true,//备注
  title: false,//自定义标题
  appkeys: false,//功能key
  etime: true,//修改时间
  name: true,//名称
  implclass: true,//实现类CLASS
  apikey: true,//APIKEY
  baseurl: true,//BASEURL
  modelkey: true,//MODELKEY
  tokensize: true,//TOKENSIZE
  proxyip: true,//代理IP
  proxyport: true,//代理端口
  funckey: false,//功能类型
  modellevel: false,//功能等级
  dimensions: false,//向量长度
  enformat: false,//向量格式
  thinkable: false,//是否思考0:禁止，1默认
  toolable: false,//支持工具调用（显隐由实现类 needParams 通道控制）
});

// 表单默认值
const form = reactive({
  id: '',
  state: '0',
  note: '',
  title: '',
  appkeys: '',
  etime: '',
  name: '',
  implclass: '',
  apikey: '',
  baseurl: '',
  modelkey: '',
  tokensize: 500,
  proxyip: '',
  proxyport: 1,
  funckey: '',
  modellevel: '' as string | number,//自动选择优先级（数字输入框，空时为''）
  dimensions: '' as string | number,//向量维度（数字输入框，空时为''）
  enformat: '',
  thinkable: '1',
  toolable: '0',//支持工具调用（对话型实现类经 needParams 带出建议值 '1'）
})
/**
 * 测试模型接口
 */
const testInter = () => {
  addData(() => {
    InterTestWinRef.value.openWin(true, form.id, form.title, form.modelkey, form.implclass);
  });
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

/**
 * 初始化创建窗口
 */
const initCreatForm = (formParam: FormParam) => {
  farmFormUtils.initFormCtrl(getCreatType(), formCtrl);
  formCtrl.isShowValidMsg = true;
  formCtrl.isShowTest = false;//创建窗口不展示测试接口按钮
  {//打开创建窗口时重置表单到初始状态（新建的接口默认为可用状态）
    Object.assign(form, {
      id: '',
      state: '1',
      note: '',
      title: '',
      appkeys: '',
      etime: '',
      name: '',
      implclass: '',
      apikey: '',
      baseurl: '',
      modelkey: '',
      tokensize: 500,
      proxyip: '',
      proxyport: 1,
      funckey: '',
      modellevel: '',
      dimensions: '',
      enformat: '',
      thinkable: '1',
      toolable: '0',
    });
    //重置参数项必填规则为默认值
    Object.assign(paramRequired, {
      baseurl: true,
      apikey: false,
      modelkey: true,
      tokensize: true,
      dimensions: false,
      enformat: false,
    });
    implsArray.length = 0;//清空实现类选项（待选择功能类型后重新加载）
    appKeysCheckList.value = [];
    ruleFormRef.value?.clearValidate();
  }
  Object.assign(isShowform, {
    id: false,
    state: false,
    title: true,
    appkeys: false,
    note: true,
    etime: false,
    name: false,
    implclass: true,
    apikey: false,
    baseurl: false,
    modelkey: false,
    tokensize: false,
    proxyip: false,
    proxyport: false,
    funckey: true,
    dimensions: false,//向量长度
    enformat: false,//向量格式
  });
  loadClientImpls();
  if (formParam) {
    //处理创建窗口时传入数据
  }
}

/**
 * 获取系统支持的客户端实现类
 */
const loadClientImpls = () => {
  return farm2Request.submit('api/llmclient/clients', RequestTypeEnum.post, isLoading).then((response: DataResponse) => {
    const remoteImpls = response.data as Array<ImplType>;
    // 创建 Map，key 为 funcKey，值为对应的数组
    implsMap.clear();
    implClassMap.clear();
    remoteImpls.forEach(item => {
      // 如果 key 已存在，则将当前对象推入数组；否则初始化一个新的数组
      if (implsMap.has(item.funcKey.split(":")[0])) {
        implsMap.get(item.funcKey.split(":")[0])?.push(item);
      } else {
        implsMap.set(item.funcKey.split(":")[0], [item]);
      }
      implClassMap.set(item.className, item);
      if (!funcKeys.includes(item.funcKey)) {
        funcKeys.push(item.funcKey);
      }
    });
    //console.log(implsMap);
  }).catch((msg: string) => {
    notice.byError(msg);//报错
  });
}

/**
 * 按实现类的needParams控制各参数项显隐和必填规则（修改/浏览窗口用，不覆盖已存值）
 * @param className 实现类className
 */
const ctrlParamsShow = (className: string) => {
  const impl = implClassMap.get(className);
  if (!impl || !impl.needParams) {
    return;//无needParams信息时按原逻辑展示
  }
  for (const key of PARAM_KEYS) {
    const conf = impl.needParams[key];
    if (!conf) {
      isShowform[key] = false;//该实现不需要此参数：隐藏
    } else {
      // 编辑/浏览窗口同样需要置显（review M4：原逻辑只设必填不设显，
      // 靠 init 清单硬编码置显的参数才可见——toolable 等新参数永不渲染）
      isShowform[key] = true;
      paramRequired[key] = conf.required;
    }
  }
}

/**
 * 创建窗口中选择实现类：按needParams控制各参数项显隐/必填，并带出默认值
 */
const handleImplChange = () => {
  const impl = implClassMap.get(form.implclass);
  if (!impl || !impl.needParams) {
    return;
  }
  for (const key of PARAM_KEYS) {
    const conf = impl.needParams[key];
    if (conf) {
      //需要此参数：显示、更新必填规则、带出默认值
      isShowform[key] = true;
      paramRequired[key] = conf.required;
      if (conf.defaultValue) {
        if (key === 'dimensions' || key === 'tokensize') {
          //数字输入框：默认值转为数字带出
          form[key] = Number(conf.defaultValue);
        } else {
          form[key] = conf.defaultValue;
        }
      }
    } else {
      //不需要此参数：隐藏并清空值
      isShowform[key] = false;
      if (key === 'tokensize') {
        form.tokensize = 500;
      } else if (key === 'toolable') {
        form.toolable = '0';//DB 列 NOT NULL：隐藏实现类归 '0' 而非空串
      } else {
        form[key] = '';
      }
    }
  }
}
/**
 * 获得模型功能类型的实现类
 */
const handleSelectChange = () => {
  form.implclass = '';
  implsArray.length = 0;
  Object.assign(implsArray, implsMap.get(form.funckey))}

/**
 * 加载客户端业务指令类型集
 */
const loadClientAppkeys = () => {
  farm2Request.submit('api/llmclient/appkeys', RequestTypeEnum.post, isLoading).then((response: DataResponse) => {
    const remoteKeys = response.data as Array<{ key: string, title: string }>;
    Object.assign(appKeys, remoteKeys);  }).catch((msg: string) => {
    notice.byError(msg);//报错
  });
}



/**
 * 初始化更新窗口
 * @param id
 */
const initUpdateForm = (id: string | undefined) => {
  farmFormUtils.initFormCtrl(getUpdateType(), formCtrl);
  formCtrl.isShowTest = true;//修改窗口展示测试接口按钮
  if (!id) {
    notice.byError("id不能为空");
  } else {
    formCtrl.isShowValidMsg = true;
    viewData(id, () => {
      if (form.funckey == 'TALK') {
        Object.assign(isShowform, {
          id: false,
          state: false,
          appkeys: true,
          title: true,
          note: true,
          etime: false,
          name: false,
          implclass: false,
          apikey: true,
          baseurl: true,
          modelkey: true,
          tokensize: true,
          proxyip: true,
          proxyport: true,
          funckey: false,
          dimensions: false,//向量长度
          enformat: false,//向量格式
          thinkable: true,
        });
      }
      if (form.funckey == 'IMG_U') {
        Object.assign(isShowform, {
          id: false,
          state: false,
          appkeys: true,
          title: true,
          note: true,
          etime: false,
          name: false,
          implclass: false,
          apikey: true,
          baseurl: true,
          modelkey: true,
          tokensize: true,
          proxyip: true,
          proxyport: true,
          funckey: false,
          dimensions: false,//向量长度
          enformat: false,//向量格式
          thinkable: true,
        });
      }
      if (form.funckey == 'EMB') {
        Object.assign(isShowform, {
          id: false,
          state: true,
          note: true,
          etime: false,
          name: false,
          implclass: false,
          apikey: true,
          baseurl: true,
          modelkey: true,
          tokensize: true,
          proxyip: true,
          proxyport: true,
          funckey: false,
          dimensions: true,//向量长度
          enformat: true,//向量格式
          thinkable: false,
        });
      }
      loadClientAppkeys();
      //加载实现类信息，按needParams控制各参数项显隐和必填规则
      loadClientImpls().then(() => {
        ctrlParamsShow(form.implclass);
      });
    });
  }
}

/**
 * 初始化浏览窗口
 * @param id
 */
const initViewForm = (id: string | undefined) => {
  farmFormUtils.initFormCtrl(getViewType(), formCtrl);
  formCtrl.isShowTest = false;//浏览窗口不展示测试接口按钮
  if (!id) {
    notice.byError("id不能为空");
  } else {
    formCtrl.isShowValidMsg = false;
    viewData(id, () => {
      //数据加载完成后，按实现类的needParams控制各参数项显隐和必填规则
      loadClientImpls().then(() => {
        ctrlParamsShow(form.implclass);
      });
    });
    Object.assign(isShowform, {
      id: true,
      state: false,
      note: false,
      etime: true,
      name: true,
      implclass: true,
      apikey: true,
      baseurl: true,
      modelkey: true,
      tokensize: true,
      proxyip: true,
      proxyport: true,
      funckey: true,
    });
  }
}

/**
 * 展示信息（加载用户信息）
 */
const viewData = async (id: string, func?: () => void) => {
  farm2Request.submit('api/llmclient/' + id, RequestTypeEnum.get, isLoading).then((response: DataResponse) => {
    Object.assign(form, response.data);
    {
      //处理appkeys的复选框
      appKeysCheckList.value = form.appkeys.split(",");
    }
    if (func) {
      func();
    }
  }).catch((msg: string) => {
    notice.byError(msg);//报错
  });
}

/**
 * 执行提交按钮（创建/更新）
 */
const addData = async (handle?: () => void) => {
  {
    //处理appkeys的复选框
    const initAppkeys = appKeysCheckList.value.join(",");
    form.appkeys = initAppkeys;
  }
  //创建提交
  if (currentFormType.type.key == getCreatType().key) {
    farm2Request.submit('api/llmclient', RequestTypeEnum.post, isLoading, form).then(() => {
      notice.bySuccess("创建成功!");//提示成功
      eventBus.emit(PageEvent.data_do_query);//刷新列表
      if (handle) { handle() } else {
        if (!isRetainForm.value) {//保留窗口数据
          onResetForm();//清空
          drawerWinOpen(false);//关闭
        }
      }
    }).catch((msg: string) => {
      notice.byError(msg);//报错
    });
  }
  //更新提交
  if (currentFormType.type.key == getUpdateType().key) {
    farm2Request.submit('api/llmclient/' + form.id, RequestTypeEnum.put, isLoading, form).then(() => {
      notice.bySuccess("更新成功!");//提示成功
      eventBus.emit(PageEvent.data_do_query);//刷新列表
      if (handle) { handle(); } else {
        if (!isRetainForm.value) {//保留窗口数据
          onResetForm();//清空
          drawerWinOpen(false);//关闭
        }
      }
    }).catch((msg: string) => {
      notice.byError(msg);//报错
    });
  }
}


/**清空表单 */
const onResetForm = () => {
  ruleFormRef.value.resetFields();
  form.funckey = '';
  form.implclass = '';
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
