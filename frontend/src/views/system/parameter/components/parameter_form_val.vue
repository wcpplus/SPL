<template>
  <el-drawer v-model="formCtrl.isDrawerOpen" class="farm2-data-form" :append-to-body="true" :with-header="false"
    size="500px">
    <div class="title">{{ currentFormType.type.title }}数据</div>
    <el-form v-loading="isLoading" :model="form" label-width="auto" ref="ruleFormRef" :disabled="!formCtrl.isAbledForm">
      <el-form-item label="参数名称：" prop="name" v-if="isShowform.name">
        {{ form.name }}
      </el-form-item>
      <el-form-item label="参数关键字:" prop="pkey" v-if="isShowform.pkey">
        {{ form.pkey }}
      </el-form-item>
      <el-form-item label="参数描述：" prop="describes" v-if="isShowform.describes">
        {{ form.describes }}
      </el-form-item>
      <el-form-item label="参数类型：" prop="vtype" v-if="isShowform.vtype">
        {{ form.vtype == '1' ? '文本' : '' }}
        {{ form.vtype == '2' ? '布尔' : '' }}
        {{ form.vtype == '3' ? '数值' : '' }}
        {{ form.vtype == '4' ? '大文本' : '' }}
        {{ form.vtype == '5' ? '枚举' : '' }}
        {{ form.vtype == '6' ? '文件大小' : '' }}
        {{ form.vtype == '7' ? '列表' : '' }}
        {{ form.vtype == '8' ? '图片' : '' }}
      </el-form-item>
      <el-form-item label="参数值：" prop="pvalue" v-if="isShowform.pvalue" :rules="v.getRules(true)">
        <el-input v-if="form.vtype == '1'" v-model="form.pvalue" autosize type="textarea" />
        <el-input v-if="form.vtype == '4'" v-model="form.pvalue" :rows="7" type="textarea" />
        <el-switch v-if="form.vtype == '2'" v-model="form.pvalue" size="large" active-value="true"
          inactive-value="false" active-text="是" inactive-text="否" />
        <el-input-number v-if="form.vtype == '3'" v-model="form.pvalue" />
        <!-- 枚举：纵向单选排列，选项再多也能清晰展示，长文案自动换行 -->
        <el-radio-group v-if="form.vtype == '5' && enumOptions.length > 0" v-model="form.pvalue"
          class="enum-radio-group">
          <el-radio v-for="opt in enumOptions" :key="opt.value" :value="opt.value"
            class="enum-radio-item">
            {{ opt.label }}
          </el-radio>
        </el-radio-group>
        <!-- 枚举但未配置可选项（防御 XML 漏配 options）：降级为只读文本框展示原值 -->
        <el-input v-if="form.vtype == '5' && enumOptions.length === 0" v-model="form.pvalue" readonly />
        <!-- 文件大小：数值 + 单位，保存时统一换算为字节，兼容库中已有字节值 -->
        <div v-if="form.vtype == '6'" class="filesize-input">
          <el-input-number v-model="filesizeValue" :min="0" :controls="false" style="flex:1" />
          <el-select v-model="filesizeUnit" style="width:90px">
            <el-option label="B" value="B" />
            <el-option label="KB" value="KB" />
            <el-option label="MB" value="MB" />
            <el-option label="GB" value="GB" />
          </el-select>
        </div>
        <!-- 图片：上传到附件库并把附件ID存入参数值，下方实时预览；清除后置为 NONE 回到系统默认 -->
        <div v-if="form.vtype == '8'" class="image-input">
          <div v-if="form.pvalue && form.pvalue !== 'NONE'" class="image-preview">
            <img :src="getParamImageUrl(form.pvalue)" alt="参数图片预览" />
          </div>
          <div v-else class="image-input-tip">未设置图片（使用系统默认）</div>
          <div class="image-input-foot">
            <el-upload :show-file-list="false" accept="image/*" :http-request="uploadParamImage">
              <el-button type="primary" plain size="small" :loading="isImgUploading"
                :disabled="!formCtrl.isAbledForm">上传图片</el-button>
            </el-upload>
            <el-link type="danger" underline="never"
              :disabled="!formCtrl.isAbledForm || !form.pvalue || form.pvalue === 'NONE'"
              @click="clearParamImage">清除</el-link>
          </div>
        </div>
        <!-- 列表：标签输入，回车或逗号新增；输入框独占一行，下方提示右侧放轻量“清空” -->
        <div v-if="form.vtype == '7'" class="list-input">
          <el-input-tag v-model="listTags" :delimiter="','" trigger="Enter"
            :maxlength="128" placeholder="输入后回车添加" class="list-input-tag" />
          <div class="list-input-foot">
            <span class="list-input-tip">输入内容后回车添加</span>
            <el-link type="danger" underline="never" :disabled="listTags.length === 0"
              class="list-clear-link" :icon="Delete" @click="clearListTags">清空</el-link>
          </div>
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
  </el-drawer>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
import { computed, inject, onMounted, reactive, ref, watch } from 'vue';
import { Delete } from '@element-plus/icons-vue';
import v from '@/hook/farmFormValids';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import { getCreatType, getUpdateType, getViewType, type FormParam } from '@/types/commons/FormType';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { Emitter, EventType } from 'mitt';
import { PageEvent } from '@/types/commons/PageEvent';
import farmFormUtils from '@/hook/farmFormUtils';
import { MittKesEnum } from '../utils/mittKeys'
import { ElMessage } from 'element-plus';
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
  isShowReset: true//是否展示清空按钮
});

//是否展示字段
const isShowform = reactive({
  id: true,//主鍵
  etime: true,//修改时间
  euserkey: true,//修改用户
  state: true,//状态
  note: false,//备注
  name: true,//参数名称
  pkey: true,//参数关键字
  pvalue: true,//参数值
  describes: true,//参数描述
  gname: true,//分组名称
  gkey: true,//分组关键字
  vtype: true,//参数类型
  version: true,//版本
  userable: true,//个性化参数
  sourcetype: true,//来源
  enumoptions: true,//枚举可选项(JSON 字符串，仅 vtype=5)
});

// 表单默认值
const form = reactive({
  id: '',
  etime: '',
  euserkey: '',
  state: '',
  note: '',
  name: '',
  pkey: '',
  pvalue: '',
  describes: '',
  gname: '',
  gkey: '',
  vtype: '',
  version: '',
  userable: '',
  sourcetype: '',
  enumoptions: '',
})

// 枚举可选项：解析后端返回的 JSON 字符串（仅 vtype=5 时有值）
interface EnumOption { value: string; label: string }
const enumOptions = computed<EnumOption[]>(() => {
  const raw = form.enumoptions;
  if (!raw) return [];
  try {
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed.filter((o) => o && typeof o.value !== 'undefined') : [];
  } catch {
    return [];
  }
});

// 兼容旧值：枚举参数的当前值若不在可选项内（如历史脏值 "0"），自动落到首选项
watch(enumOptions, (opts) => {
  if (form.vtype === '5' && opts.length > 0 && !opts.some((o) => o.value === form.pvalue)) {
    form.pvalue = opts[0].value;
  }
}, { immediate: true });

// -------------------- 文件大小(vtype=6)：数值 + 单位，存储为字节 --------------------
// 以字节为唯一真值源：界面数值/单位都从 filesizeBytes 派生，保证切换单位时实际字节不变。
const FILE_UNITS = ['B', 'KB', 'MB', 'GB'] as const;
const UNIT_BYTES: Record<string, number> = { B: 1, KB: 1024, MB: 1024 ** 2, GB: 1024 ** 3 };
const filesizeBytes = ref<number>(0);
const filesizeUnit = ref<string>('MB');
let filesizeSyncing = false; // 程序化回写时不回写字节，避免递归

// 字节数 -> 当前单位下的数值（最多2位小数）
const filesizeValue = computed<number>({
  get: () => Math.round((filesizeBytes.value / UNIT_BYTES[filesizeUnit.value]) * 100) / 100,
  set: (v) => {
    if (filesizeSyncing) return;
    filesizeBytes.value = Math.round((Number(v) || 0) * UNIT_BYTES[filesizeUnit.value]);
    form.pvalue = String(filesizeBytes.value);
  }
});

// 根据字节数选最直观的单位（如 524288000 -> 500 MB）
function pickUnit(bytes: number): string {
  if (!bytes || bytes <= 0) return 'MB';
  let idx = 0;
  let v = bytes;
  while (v >= 1024 && idx < FILE_UNITS.length - 1) {
    v /= 1024;
    idx++;
  }
  return FILE_UNITS[idx];
}

// -------------------- 图片(vtype=8)：上传附件，参数值存附件ID --------------------
const isImgUploading = ref(false);

// 附件ID -> 可访问URL（api/files/download/* 为免登录地址，登录页等匿名场景也能展示）
const getParamImageUrl = (fileId: string) => farm2Request.getFullPath('api/files/download/' + fileId);

const uploadParamImage = (option: { file: File }) => {
  if (!option.file.type.startsWith('image/')) {
    notice.byError('仅支持上传图片文件: ' + option.file.name);
    return;
  }
  farm2Request.uploadFile('api/files/upload', isImgUploading, option.file).then((response: DataResponse) => {
    const file = response.data as { id: string };
    form.pvalue = file.id;
    notice.bySuccess('图片已上传，点击提交后生效');
  }).catch((msg: Error) => {
    notice.byError(msg.message);
  });
};

const clearParamImage = () => {
  form.pvalue = 'NONE';
};

// -------------------- 列表(vtype=7)：标签输入，存储为逗号分隔字符串 --------------------
const listTags = ref<string[]>([]);
let listSyncing = false;

// 外部清空按钮：清空所有标签（watch 会据此把 pvalue 存为 NONE）
const clearListTags = () => {
  listTags.value = [];
};

// 标签变化：trim、去空、去重，join 为逗号字符串；空列表默认补 NONE。
// 用 watch 而非 @change，覆盖输入/删除/清空等所有变更途径。
watch(listTags, (tags) => {
  if (listSyncing) return;
  const cleaned = (tags || [])
    .map((t) => (t ?? '').trim())
    .filter((t) => t.length > 0)
    // 去重（大小写敏感，扩展名可能大小写混用，保留用户输入）
    .filter((t, i, arr) => arr.indexOf(t) === i);
  form.pvalue = cleaned.length > 0 ? cleaned.join(',') : 'NONE';
}, { deep: true });

// 把表单当前 pvalue 同步到派生控件（文件大小的数值/单位、列表的标签数组）。
// 必须在每次从后端加载数据后主动调用：仅靠 watch(form.vtype) 无法覆盖
// "关闭后重新打开同一条参数"的场景（vtype 未变，watch 不触发，派生 ref 会停留在上次编辑态）。
function syncDerivedFromForm() {
  // 文件大小：字节值 -> 合适单位
  if (form.vtype === '6') {
    const bytes = parseInt(form.pvalue, 10);
    filesizeSyncing = true;
    filesizeBytes.value = Number.isFinite(bytes) ? bytes : 0;
    filesizeUnit.value = pickUnit(filesizeBytes.value);
    filesizeSyncing = false;
  }
  // 列表：逗号字符串 -> 标签数组
  if (form.vtype === '7') {
    listSyncing = true;
    const raw = (form.pvalue ?? '').trim();
    listTags.value = raw
      ? raw.split(',').map((s) => s.trim()).filter((s) => s.length > 0)
      : [];
    listSyncing = false;
  }
}

// vtype 变化（同一表单内切换）时初始化对应派生控件；数据加载后的同步由 viewData 调用 syncDerivedFromForm
watch(() => form.vtype, () => syncDerivedFromForm(), { immediate: true });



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
  Object.assign(isShowform, {
    etime: true,
    euserkey: true,
    state: true,
    note: true,
    name: true,
    pkey: true,
    pvalue: true,
    describes: true,
    gname: true,
    gkey: true,
    vtype: true,
    version: true,
    userable: true,
    sourcetype: true,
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
    viewData(id);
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
    viewData(id);
  }
}

/**
 * 展示信息（加载用户信息）
 */
const viewData = async (id: string) => {
  farm2Request.submit('api/parameter/' + id, RequestTypeEnum.get, isLoading).then((response: DataResponse) => {
    Object.assign(form, response.data)
    // 数据加载后同步文件大小/列表等派生控件（不能只靠 watch，见 syncDerivedFromForm 说明）
    syncDerivedFromForm();
  }).catch((msg: Error) => {
    notice.byError(msg.message);//报错
  });
}

/**
 * 执行提交按钮（创建/更新）
 */
const addData = async () => {
  //创建提交
  if (currentFormType.type.key == getCreatType().key) {
    farm2Request.submit('api/parameter', RequestTypeEnum.post, isLoading, form).then(() => {
      notice.bySuccess("创建成功!");//提示成功
      eventBus.emit(PageEvent.data_do_query);//刷新列表
      if (!isRetainForm.value) {//保留窗口数据
        onResetForm();//清空
        drawerWinOpen(false);//关闭
      }
    }).catch((msg: Error) => {
      notice.byError(msg.message);//报错
    });
  }
  //更新提交
  if (currentFormType.type.key == getUpdateType().key) {
    farm2Request.submit('api/parameter/val', RequestTypeEnum.post, isLoading, { key: form.pkey, val: form.pvalue, note: form.note }).then(() => {
      notice.bySuccess("更新成功!");//提示成功
      ElMessage({
        showClose: true,
        message: '注意：部分参数重新登录后生效。',
        type: 'warning',
        duration: 5000,
        plain :false
      })
      eventBus.emit(PageEvent.data_do_query);//刷新列表
      onResetForm();//清空
      drawerWinOpen(false);//关闭
    }).catch((msg: Error) => {
      notice.byError(msg.message);//报错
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
  eventBus.on(MittKesEnum.openSetValueForm, (paras) => {//注册打开form表单方法
    drawerWinOpen((paras as { isOpen: boolean }).isOpen, (paras as { type: FormParam }).type);
  })
});
</script>

<style scoped>
/* 文件大小：数值与单位横排 */
.filesize-input {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
}

/* 图片：预览图限高，操作区一行横排 */
.image-input {
  width: 100%;
}

.image-preview {
  margin-bottom: 8px;
  padding: 8px;
  border: 1px solid var(--el-border-color);
  border-radius: 6px;
  background-color: var(--el-fill-color-light);
  text-align: center;
}

.image-preview img {
  max-width: 100%;
  max-height: 120px;
}

.image-input-tip {
  margin-bottom: 8px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.image-input-foot {
  display: flex;
  align-items: center;
  gap: 12px;
}

/* 列表：输入框独占一行，下方“提示左 + 清空右”一行；清空在控件外部，不会挤动标签 */
.list-input {
  width: 100%;
}

.list-input-tag {
  width: 100%;
}

.list-input-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 4px;
}

.list-input-tip {
  font-size: 12px;
  line-height: 1.4;
  color: var(--el-text-color-secondary);
}

.list-clear-link {
  font-size: 13px;
  font-weight: 500;
}

/* 枚举单选：纵向"选项卡"风格，整块可点；选中态高亮，圆圈与文字垂直居中对齐 */
.enum-radio-group {
  display: flex;
  flex-direction: column;
  width: 100%;
  gap: 8px;
}

.enum-radio-item {
  display: flex;
  align-items: center;
  width: 100%;
  min-height: 40px;
  margin: 0;
  padding: 8px 12px;
  border: 1px solid var(--el-border-color);
  border-radius: 6px;
  background-color: var(--el-bg-color);
  box-sizing: border-box;
  cursor: pointer;
  transition: border-color .2s, background-color .2s;
}

.enum-radio-item:hover {
  border-color: var(--el-color-primary-light-5);
  background-color: var(--el-fill-color-light);
}

/* 选中：主题色边框 + 浅色背景，更明显 */
.enum-radio-item.is-checked {
  border-color: var(--el-color-primary);
  background-color: var(--el-color-primary-light-9);
}

.enum-radio-item :deep(.el-radio__label) {
  white-space: normal;
  line-height: 1.4;
}

/* 选中项文字加粗并使用主题色 */
.enum-radio-item.is-checked :deep(.el-radio__label) {
  color: var(--el-color-primary);
  font-weight: 600;
}
</style>
