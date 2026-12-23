<template>
  <el-drawer v-model="formCtrl.isDrawerOpen" class="farm2-data-form" :append-to-body="true" :with-header="false"
    size="500px">
    <div class="title">{{ currentFormType.type.title }}数据</div>
    <el-form :show-message="formCtrl.isShowValidMsg" v-loading="isLoading" :model="form" label-width="auto"
      ref="ruleFormRef" :disabled="!formCtrl.isAbledForm">
      <el-form-item label="上级分类:" v-if="isShowform.parentLable">
        {{ parentLable }}
      </el-form-item>
      <div style="display: flex;">
        <div style="width: 100%;">
          <el-form-item label="名称：" prop="name" v-if="isShowform.name" :rules="v.getRules(true, 0, 256)">
            <el-input v-model="form.name" autosize type="textarea" />
            <span style="font-size: 12px;color:cadetblue">可批量添加分类，多个分类名称间用逗号分隔</span>
          </el-form-item>
        </div>
        <ai_form_complete app-key="APP_FORM_COMPLETE" :tip="'请返回总字数不超过256字的，用逗号分隔的一组知识分类，业务描述为[input(用于生成分类的业务描述)]'"
          :get-quote-html-handle="() => { return ''; }"
          :set-form-value-handle="(text: string) => { form.name = text; }">
        </ai_form_complete>
      </div>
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
      <el-form-item prop="stylekey" v-if="isShowform.stylekey && isStyleKeyAble"
        :rules="v.getRegExpRules(v.ValidRxs.indexKey, false, 2, 32)">
        <template #label>
          <span style="display:inline-flex;align-items:center;gap:4px;">
            业务类型：
            <el-tooltip placement="top" effect="light">
              <template #content>
                <div style="max-width:320px;line-height:1.6;">
                  <div>标记该分类的业务类型（风格关键字），用于区分分类在不同业务场景下的展示风格。</div>
                  <div>选项来源：<b>系统管理 → 数据字典 → 字典编号 <code>TYPE_STYLE_KEYS</code></b>。</div>
                  <div style="color:#909399;">如需新增/调整业务类型，请在上述字典项下维护后再回到此表单选择。</div>
                </div>
              </template>
              <el-icon style="cursor:help;color:var(--el-color-info);">
                <QuestionFilled />
              </el-icon>
            </el-tooltip>
          </span>
        </template>
        <el-autocomplete v-model="form.stylekey" :fetch-suggestions="styleKeys" clearable value-key="keyid">
          <template #default="{ item }">
            <div style="font-weight: 700;">{{ item.keyid }} {{ item.name }}</div>
            <span style="color: #999999;">{{ item.note }}</span>
          </template>
        </el-autocomplete>
        <span style="font-size: 12px;color:cadetblue">数据字典:TYPE_STYLE_KEYS</span>
      </el-form-item>

      <el-form-item label="图标：" prop="imgid" v-if="isShowform.imgid && isStyleKeyAble"
        :rules="v.getRules(false, 0, 32)">
        <el-input v-model="form.imgid" autosize type="textarea" :readonly="true" />
        <file_com_img_field :height="100" :width="100" title="上传图标" :size="100" :img-id="form.imgid" :handle="(fileid: string) => {
          form.imgid = fileid;
        }"></file_com_img_field>
      </el-form-item>
      <el-form-item label="排序:" prop="sortcode" v-if="isShowform.sortcode" :rules="v.getRules(true)">
        <el-input-number v-model="form.sortcode" />
      </el-form-item>
      <el-form-item label="排序模式:" prop="sortmodel" v-if="isShowform.sortcode" :rules="v.getRules(true)">
        <el-select v-model="form.sortmodel" placeholder="请选择">
          <el-option label="名称" value="TITLE" />
          <el-option label="更新时间" value="ETIME" />
        </el-select>
      </el-form-item>
      <el-form-item label="视图模式:" prop="viewmodel" v-if="isShowform.viewmodel" :rules="v.getRules(true)">
        <el-select v-model="form.viewmodel" placeholder="请选择">
          <el-option label="默认图文" value="DEFAULT" />
          <el-option label="标题列表" value="TITLES" />
          <el-option label="图片画廊" value="GALLERY" />
        </el-select>
      </el-form-item>
      <el-form-item label="父节点:" prop="parentid" v-if="isShowform.parentid" :rules="v.getRules(true, 0, 16)">
        <el-input v-model="form.parentid" />
      </el-form-item>
      <el-form-item label="索引码：" prop="treecode" v-if="isShowform.treecode" :rules="v.getRules(true, 0, 256)">
        <el-input v-model="form.treecode" autosize type="textarea" />
      </el-form-item>
      <el-form-item label="知识数量:" prop="knownum" v-if="isShowform.knownum" :rules="v.getRules(true)">
        <el-input-number v-model="form.knownum" />
      </el-form-item>
      <el-form-item label="排序模式:" prop="sortmodel" v-if="isShowform.sortmodel" :rules="v.getRules(true, 0, 7)">
        <el-input v-model="form.sortmodel" />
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
import ai_form_complete from '@/views/web_page/ai/ai_form_complete.vue';
import { computed, inject, onMounted, reactive, ref } from 'vue';
import { QuestionFilled } from '@element-plus/icons-vue';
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
import type { DicType } from '@/views/system/dictype/utils/dictype';
import farmClientUtils from '@/hook/farmClientUtils';
import File_com_img_field from '@/views/system/resourcefile/components/file_com_img_field.vue';
const eventBus = inject('eventBus') as Emitter<Record<EventType, unknown>>;
const sysConfig = useSystemConfigStore();
//是否启用知识分类和标签的自定义业务类型（参数：farm2.config.system.style.key.able），控制业务类型/图标字段显示
const isStyleKeyAble = computed(() => sysConfig.isConfigTrue('farm2.config.system.style.key.able'));
const ruleFormRef = ref()//表单对象（可调用验证表单，清空表单方法）
const isLoading = ref(false);//加载状态：true|false
const isRetainForm = ref(false);//提交后是否保留表单
const currentFormType = reactive<FormParam>({ type: getViewType(), id: '', data: {} });//表单类型
const parentLable = ref('');//上级标签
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
  etime: true,//修改时间
  euserkey: true,//修改用户
  cuserkey: true,//创建用户
  state: true,//状态
  note: true,//备注
  name: true,//名称
  sortcode: true,//排序
  parentid: true,//父节点
  treecode: true,//索引码
  knownum: true,//知识数量
  sortmodel: true,//排序模式
  viewmodel: true,//视图模式
  parentLable: true,//上级标签
  stylekey: true,//风格关键字
  imgid: true,//图标
});

// 表单默认值
const form = reactive({
  id: '',
  ctime: '',
  etime: '',
  imgid: '',
  euserkey: '',
  cuserkey: '',
  state: '',
  note: '',
  name: '',
  sortcode: 1,
  parentid: '',
  treecode: '',
  knownum: 0,
  sortmodel: 'ETIME',
  viewmodel: 'DEFAULT',
  stylekey: '',
})
const styleKeys = reactive([]) as Array<DicType>;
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
      loadStyleKeys();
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
    parentid: false,
    treecode: false,
    knownum: false,
    sortmodel: false,
  });
  if (formParam) {
    //处理创建窗口时传入数据
    const rowData = formParam?.data as { ID: string, NAME: string };
    if (rowData && rowData.ID) {
      isShowform.parentLable = true;
      form.parentid = rowData.ID;
      parentLable.value = rowData.NAME;
    } else {
      isShowform.parentLable = false;
      form.parentid = "";
    }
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
      parentid: false,
      treecode: false,
      knownum: false,
      sortmodel: false,
      viewmodel: true,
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
      sortcode: true,
      parentid: true,
      treecode: true,
      knownum: true,
      sortmodel: true,
      viewmodel: true,
    });
  }
}

/**
 * 展示信息（加载用户信息）
 */
const viewData = async (id: string) => {
  farm2Request.submit('api/skctype/' + id, RequestTypeEnum.get, isLoading).then((response: DataResponse) => {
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
    farm2Request.submit('api/skctype', RequestTypeEnum.post, isLoading, form).then(() => {
      notice.bySuccess("创建成功!");//提示成功
      eventBus.emit(PageEvent.data_do_query);//刷新列表
      eventBus.emit(PageEvent.data_do_reload_tree_node);//刷新树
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
    farm2Request.submit('api/skctype/' + form.id, RequestTypeEnum.put, isLoading, form).then(() => {
      notice.bySuccess("更新成功!");//提示成功
      eventBus.emit(PageEvent.data_do_query);//刷新列表
      eventBus.emit(PageEvent.data_do_reload_tree_node);//刷新树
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
const loadStyleKeys = () => {
  farmClientUtils.postList('api/dictype/dicTypes', { id: 'TYPE_STYLE_KEYS' }, (list: []) => {
    Object.assign(styleKeys, list);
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
