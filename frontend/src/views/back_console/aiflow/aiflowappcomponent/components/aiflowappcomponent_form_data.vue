<template>
  <el-drawer v-model="formCtrl.isDrawerOpen" class="farm2-data-form" :append-to-body="true" :with-header="false" size="500px">
    <div class="title" style="display: flex; justify-content: space-between; align-items: center;">
      <span>{{ currentFormType.type.title }}数据</span>
      <el-button v-if="formCtrl.isAbledForm && form.classkey" type="primary" size="default" round
        icon="MagicStick" style="font-weight:600;box-shadow:0 2px 6px rgba(64,158,255,0.3);"
        @click="onOpenReuse">从同类型组件复用</el-button>
    </div>
    <el-form :show-message="formCtrl.isShowValidMsg" v-loading="isLoading" :model="form" label-width="auto" ref="ruleFormRef" :disabled="!formCtrl.isAbledForm">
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
      <el-form-item label="实现类：" prop="classkey" v-if="isShowform.classkey" :rules="v.getRules(true, 0, 1024)">
        <el-input v-model="form.classkey" autosize type="textarea" />
      </el-form-item>
      <el-form-item label="参数值：" prop="paras" v-if="isShowform.paras" :rules="v.getRules(false, 0, 32767)">
        <el-input v-model="form.paras" autosize type="textarea" />
      </el-form-item>
      <el-form-item label="成功次数:" prop="sucnum" v-if="isShowform.sucnum" :rules="v.getRules(true)">
        <el-input-number v-model="form.sucnum" />
      </el-form-item>
      <el-form-item label="失败次数:" prop="errnum" v-if="isShowform.errnum" :rules="v.getRules(true)">
        <el-input-number v-model="form.errnum" />
      </el-form-item>
      <el-form-item label="智能应用ID:" prop="appid" v-if="isShowform.appid" :rules="v.getRules(false, 0, 16)">
        <el-input v-model="form.appid" />
      </el-form-item>
      <el-form-item>
        <el-row class="farm2-form-button">
          <el-col :span="14">
            <el-button v-if="formCtrl.isShowSubmit" type="primary" @click="onSubmitForm(addData)">提交{{ currentFormType.type.title }}</el-button>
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
  <!-- 复用选择器（不放 el-drawer 内部，避免嵌套抽屉体验差） -->
  <AiflowAppComponent_choose ref="chooseRef" :chooseHandle="onReuseChosen" />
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
import { ElMessageBox } from 'element-plus';
import AiflowAppComponent_choose from './aiflowappcomponent_choose.vue';
import type { AiflowAppComponent } from '../utils/aiflowappcomponent';
const eventBus = inject('eventBus') as Emitter<Record<EventType, unknown>>;
const ruleFormRef = ref()//表单对象（可调用验证表单，清空表单方法）
const chooseRef = ref<InstanceType<typeof AiflowAppComponent_choose>>();//从同类型组件复用-选择抽屉引用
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
  isShowValidMsg:true,//是否展示校验信息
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
  paras: true,//参数值
  sucnum: true,//成功次数
  errnum: true,//失败次数
  appid: true,//智能应用ID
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
  classkey: '',
  paras: '',
  sucnum: 1,
  errnum: 1,
  appid: '',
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
  formCtrl.isShowValidMsg=true;
  Object.assign(isShowform, {
    id: true,
    ctime: true,
    etime: true,
    euserkey: true,
    cuserkey: true,
    state: true,
    note: true,
    name: true,
    classkey: true,
    paras: true,
    sucnum: true,
    errnum: true,
    appid: true,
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
    formCtrl.isShowValidMsg=true;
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
        classkey: true,
        paras: true,
        sucnum: true,
        errnum: true,
        appid: true,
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
    formCtrl.isShowValidMsg=false;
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
        classkey: true,
        paras: true,
        sucnum: true,
        errnum: true,
        appid: true,
      });
  }
}

/**
 * 展示信息（加载用户信息）
 */
const viewData = async (id: string) => {
  farm2Request.submit('api/aiflowappcomponent/' + id, RequestTypeEnum.get, isLoading).then((response: DataResponse) => {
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
    farm2Request.submit('api/aiflowappcomponent', RequestTypeEnum.post, isLoading, form).then(() => {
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
    farm2Request.submit('api/aiflowappcomponent/' + form.id, RequestTypeEnum.put, isLoading, form).then(() => {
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
 * 打开"从同类型组件复用"抽屉（标题栏按钮触发）
 */
const onOpenReuse = () => {
  if (!form.classkey) {
    notice.byError('当前组件 classkey 为空，无法复用');
    return;
  }
  // 更新模式排除自身；创建模式不排除
  const excludeId = currentFormType.type.key == getUpdateType().key ? form.id : '';
  chooseRef.value?.openWin(true, form.classkey, excludeId);
};

/**
 * 选中抽屉中的某条记录后回填（含二次确认 + 格式化参数预览）
 * 在 ElMessageBox.confirm 的 message 里以 HTML 展示源组件的 NAME/CLASSKEY/PARAS（格式化 JSON），
 * 让用户基于完整参数决定是否覆盖当前表单。
 * @param src 源组件完整 DTO（已通过 GET /{id} 拉取）
 */
const onReuseChosen = async (src: AiflowAppComponent) => {
  const confirmMessage = buildReuseConfirmMessage(
    src,
    '确认用选中组件的配置覆盖当前表单？当前未保存的修改将会丢失。',
  );
  try {
    await ElMessageBox.confirm(confirmMessage, '复用配置', {
      icon: 'DocumentCopy',
      confirmButtonText: '确认覆盖',
      cancelButtonText: '取消',
      type: 'warning',
      dangerouslyUseHTMLString: true,
      customClass: 'skc-reuse-confirm',
      confirmButtonClass: 'skc-reuse-confirm-confirm',
      cancelButtonClass: 'skc-reuse-confirm-cancel',
      center: false,
      roundButton: true,
      customStyle: { width: '760px', maxWidth: '90vw' },
    });
    applyReuse(src);
    notice.bySuccess('已复用选中组件的配置');
    // 用户确认覆盖后才关闭抽屉——之前是 chooseDate 时就关，导致用户看完参数不满意也无法选其他组件
    chooseRef.value?.openWin(false);
  } catch {
    /* 用户取消二次确认——抽屉保持打开，让用户继续选其他组件 */
  }
};

/**
 * 构造复用确认框的 HTML message
 * 卡片式 key-value 列表布局：每个字段独立卡片，长字符串自动换行（保留 \n），
 * 字符串值用 pre 标签 + 等宽字体 + 白底深灰字，比 JSON 树状格式易读得多
 * 重要字段（prompt/sys_prompt 之类）自动加 ⭐ 标记
 * 截断过长字符串值（>2000 字符）避免单字段撑爆弹窗
 */
const buildReuseConfirmMessage = (src: AiflowAppComponent, header: string): string => {
  // 解析 paras：成功用对象渲染，失败用原文
  let parsedObj: Record<string, unknown> | null = null;
  if (src.paras) {
    try {
      parsedObj = JSON.parse(src.paras);
    } catch {
      parsedObj = null;
    }
  }

  // HTML 转义工具
  const esc = (s: string): string =>
    s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');

  // 重要字段自动加 ⭐（prompt 类长文本）
  const importantKeys = new Set(['sys_prompt', 'prompt', 'system_prompt', 'user_prompt']);

  // 渲染单个 value：字符串用 pre（保留 \n 自动换行），其他类型 JSON 缩进
  const renderValue = (val: unknown): string => {
    if (val === null || val === undefined) {
      return '<span style="color:#999;font-style:italic;">（空）</span>';
    }
    if (typeof val === 'string') {
      let s = val;
      const truncated = s.length > 2000;
      if (truncated) {
        s = s.substring(0, 2000) + '\n…(已截断，原文 ' + val.length + ' 字符)';
      }
      // 字符串里的 \n 在 pre 标签里会自然换行；长字符串用 word-break + pre-wrap 双重保险
      return (
        '<pre style="background:#ffffff;border:1px solid #d4dae3;border-radius:6px;padding:10px 12px;' +
        'max-height:260px;overflow:auto;font-family:Menlo,Consolas,monospace;font-size:13px;' +
        'line-height:1.6;color:#2c3e50;white-space:pre-wrap;word-break:break-word;margin:0;' +
        'box-shadow:inset 0 1px 2px rgba(0,0,0,0.04);">' +
        esc(s) +
        '</pre>'
      );
    }
    if (typeof val === 'number' || typeof val === 'boolean') {
      return (
        '<pre style="background:#f8fbff;border:1px solid #c8d8f0;border-radius:6px;padding:6px 12px;' +
        'margin:0;font-family:Menlo,Consolas,monospace;font-size:13px;color:#1f4e89;font-weight:600;">' +
        String(val) +
        '</pre>'
      );
    }
    if (Array.isArray(val) || typeof val === 'object') {
      let s = JSON.stringify(val, null, 2);
      if (s.length > 2000) {
        s = s.substring(0, 2000) + '\n…(已截断)';
      }
      return (
        '<pre style="background:#f5f7fa;border:1px solid #d4dae3;border-radius:6px;padding:10px 12px;' +
        'max-height:260px;overflow:auto;font-family:Menlo,Consolas,monospace;font-size:13px;' +
        'line-height:1.6;color:#2c3e50;white-space:pre-wrap;word-break:break-word;margin:0;">' +
        esc(s) +
        '</pre>'
      );
    }
    return esc(String(val));
  };

  // 渲染整个参数区
  let paramsBlock: string;
  if (!src.paras) {
    paramsBlock = '<div style="color:#999;text-align:center;padding:8px;">（空）</div>';
  } else if (parsedObj && typeof parsedObj === 'object' && !Array.isArray(parsedObj)) {
    // 卡片式 key-value 列表
    const entries = Object.entries(parsedObj);
    if (entries.length === 0) {
      paramsBlock = '<div style="color:#999;text-align:center;padding:16px;font-style:italic;">（空对象）</div>';
    } else {
      const cards = entries
        .map(([key, val], idx) => {
          const isImportant = importantKeys.has(key);
          const importantTag = isImportant
            ? '<span style="background:#fff3cd;color:#856404;padding:2px 8px;border-radius:10px;font-size:11px;margin-left:8px;font-weight:600;">⭐ 重要</span>'
            : '';
          return (
            '<div style="margin-bottom:' + (idx === entries.length - 1 ? '0' : '14') + 'px;">' +
            '<div style="font-size:13px;color:#495057;margin-bottom:6px;font-weight:600;' +
            'display:flex;align-items:center;">' +
            '<span style="display:inline-block;width:4px;height:14px;background:' +
            (isImportant ? '#ffc107' : '#6c757d') + ';border-radius:2px;margin-right:8px;"></span>' +
            esc(key) + importantTag +
            '</div>' +
            renderValue(val) +
            '</div>'
          );
        })
        .join('');
      paramsBlock =
        '<div style="max-height:480px;overflow-y:auto;padding:4px 8px 4px 4px;">' + cards + '</div>';
    }
  } else {
    // 不是合法 JSON 对象（或解析失败），用原文展示
    let s = src.paras;
    if (s.length > 5000) {
      s = s.substring(0, 5000) + '\n…(已截断)';
    }
    paramsBlock =
      '<pre style="background:#fff5f5;border:1px solid #f5c2c2;border-radius:6px;padding:10px 12px;' +
      'max-height:320px;overflow:auto;font-family:Menlo,Consolas,monospace;font-size:13px;' +
      'line-height:1.6;color:#a94442;white-space:pre-wrap;word-break:break-word;margin:0;">' +
      esc(s) +
      '</pre>' +
      '<div style="color:#a94442;font-size:12px;margin-top:6px;">⚠ 解析失败，以上为原文</div>';
  }

  const escName = esc(src.name || '');
  const escClasskey = esc(src.classkey || '');
  return (
    '<div style="font-size:13px;line-height:1.7;color:#2c3e50;padding:2px 4px;">' +
    '<div style="margin-bottom:12px;padding:10px 14px;background:#fff8e1;border:1px solid #ffe082;' +
    'border-radius:6px;color:#856404;font-size:13px;">' +
    '<span style="font-weight:600;">⚠ </span>' + header +
    '</div>' +
    '<div style="background:linear-gradient(135deg,#e3f2fd 0%,#f0f7ff 100%);' +
    'border:1px solid #bbdefb;border-radius:6px;padding:12px 14px;margin-bottom:14px;' +
    'box-shadow:0 1px 2px rgba(0,0,0,0.04);">' +
    '<div style="margin-bottom:6px;"><span style="color:#666;font-size:12px;">选中组件：</span>' +
    '<span style="font-weight:600;color:#1f4e89;margin-left:4px;">' + escName + '</span></div>' +
    '<div><span style="color:#666;font-size:12px;">实现类：</span>' +
    '<code style="background:rgba(255,255,255,0.7);padding:2px 8px;border-radius:3px;' +
    'font-family:Menlo,Consolas,monospace;font-size:12px;color:#1f4e89;margin-left:4px;">' +
    escClasskey + '</code></div>' +
    '</div>' +
    '<div style="font-weight:600;margin-bottom:10px;padding-left:4px;color:#2c3e50;font-size:14px;">' +
    '📋 参数预览：</div>' +
    paramsBlock +
    '</div>'
  );
};

/**
 * 按字段映射表回填（纯赋值，不弹框）
 * 覆盖：classkey / paras / note / state
 * 保留：id / ctime / etime / euserkey / cuserkey / name / sucnum / errnum / appid
 */
const applyReuse = (src: AiflowAppComponent) => {
  form.classkey = src.classkey || '';
  form.paras = src.paras || '';
  form.note = src.note || '';
  form.state = src.state || '1';
};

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
