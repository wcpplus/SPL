<template>
  <el-drawer v-model="isOpenWin" class="farm2-data-form" style="background-color: var(--el-color-success-light-9);"
    :append-to-body="true" :with-header="false" size="500px">
    <div class="farm-form-box" style="background-color: var(--el-skc-theme-gray-color);"
      :style="'height: calc(100vh - ' + (isShowVersionNote ? '122' : '62') + 'px)' + ';overflow: auto;'">
      <el-form :show-message="true" :model="knowFrom" ref="ruleFormRef" style="margin: 10px;">
        <!--id-->
        <div v-if="knowFrom.id" class="tip-title">
          ID:{{ knowFrom.id }}
        </div>
        <div style="display: flex;">
          <el-form-item style="width: 100%;" prop="title" v-if="true" :rules="v.getRules(true, 0, 256)">
            <!--知识标题-->
            <el-input v-model="knowFrom.title" size="large" style="width: 100%" placeholder="请录入知识标题...">
            </el-input>
          </el-form-item>
          <div style="width: 32px;">
            <ai_form_complete app-key="APP_FORM_COMPLETE" tip="直接生成15字以内的标题"
              :get-quote-html-handle="() => { return props.html }"
              :set-form-value-handle="(text: string) => { knowFrom.title = text; }"></ai_form_complete>
          </div>
        </div>
        <div style="display: flex;">
          <!--知识摘要-->
          <el-form-item style="width: 100%;" prop="docdescribe" v-if="true" :rules="v.getRules(false, 0, 512)">
            <el-input class="tip-input" v-model="knowFrom.docdescribe" style="width: 100%;"
              :autosize="{ minRows: 2, maxRows: 4 }" type="textarea" placeholder="请录入知识摘要..." />
          </el-form-item>
          <div style="width: 32px;">
            <ai_form_complete app-key="APP_FORM_COMPLETE" tip="直接生成100字以内的摘要"
              :get-quote-html-handle="() => { return props.html }"
              :set-form-value-handle="(text: string) => { knowFrom.docdescribe = text; }"></ai_form_complete>
          </div>
        </div>
        <!--知识分类-->
        <know_type_choose :edit-pop="knowFrom.editPop" :has-del-pop="popState.hasDel"
          :content="(knowFrom.title ? '标题：' + knowFrom.title + ';' : '') + ' 内容：' + (knowFrom.docdescribe ? knowFrom.docdescribe : props.html)"
          :know-id="knowFrom.id" :choose-handle="chooseTypeHandle" :know-types="knowTypes" ref="knowTypeFormRef">
        </know_type_choose>
        <!--标签-->
        <tag_form
          :content="(knowFrom.title ? '标题：' + knowFrom.title + ';' : '') + ' 内容：' + (knowFrom.docdescribe ? knowFrom.docdescribe : props.html)"
          ref="tagFormRef" :know-tags="knowTags" :know-types="knowTypes"></tag_form>
        <!--有效期-->
        <date_form v-if="popState.hasDel" ref="dateFormRef" :validitys="knowFrom.validitys"
          :validitye="knowFrom.validitye"></date_form>
      </el-form>
    </div>
    <div style="text-align: center;border-top: 1px solid #cccccc;padding-top: 10px; ">
      <div v-if="isShowVersionNote">
        <el-input show-word-limit :class="versionNoteForm.class" maxlength="128" v-model="knowFrom.versionNote"
          placeholder="当前版本描述..." class="input-with-select">
          <template #prepend>
            <el-select placeholder="版本备注" type="success" style="width: 100px" popper-class="version-note-select" @change="(val: string) => { if (val) knowFrom.versionNote = val }">
              <el-option v-for="note in versionNoteOptions" :key="note" :label="note" :value="note" :title="note" />
            </el-select>
          </template>
        </el-input>
      </div>
      <el-button v-loading="isLoading" style="width: 80%;" size="large" @click="submitKnow" type="success">
        <span v-if="!knowFrom.id"> 创建知识</span>
        <span v-if="knowFrom.id"> <label style="cursor: pointer;" v-if="props.isSubmitContent">更新知识</label><label
            v-if="!props.isSubmitContent">更新属性</label> </span>
      </el-button>
    </div>
  </el-drawer>
</template>
<script setup lang="ts">
import date_form from './date_form.vue';
import know_type_choose from './know_type_choose.vue';
import ai_form_complete from '../../ai/ai_form_complete.vue';
import tag_form from './tag_form.vue';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import v from '@/hook/farmFormValids';
import type { DataResponse } from '@/types/commons/DataResponse';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { computed, nextTick, reactive, ref, type PropType } from 'vue';
import farmRoutUtils from '@/hook/farmRoutUtils';
import notice from '@/components/msg/FarmNotice';
import type { Know } from '@/types/knows/Know';
import type { SkcTag } from '@/types/knows/SkcTag';
import type { SkcType } from '@/views/back_console/skc_know/skctype/utils/skctype';
import { ElMessageBox } from 'element-plus';
import farmDraftUtils from '@/hook/farmDraftUtils';
import type { User } from '@/types/system/user';
const isShowVersionNote = computed(() => { return knowFrom.id && props.isSubmitContent; });
const isOpenWin = ref(false);
const knowTypeFormRef = ref();//分类表单
const tagFormRef = ref();
const isLoading = ref(false);//加载状态：true|false
const useUserInfo = useUserInfoStore();
const ruleFormRef = ref()//表单对象（可调用验证表单，清空表单方法）
const knowTags = reactive([]) as Array<SkcTag>;
const knowTypes = reactive([]) as Array<SkcType>;
const dateFormRef = ref();
const versionNoteForm = reactive({
  class: 'skc_from_default',//skc_form_error:错误
});
/** 版本备注历史缓存键 */
const VERSION_NOTE_CACHE_KEY = 'version_note_history';
/** 默认版本备注 */
const DEFAULT_VERSION_NOTES = ['优化格式', '更新内容'];
/** 版本备注选项列表 */
const versionNoteOptions = ref<string[]>([]);

/** 从 localStorage 加载版本备注历史 */
const loadVersionNoteHistory = () => {
  try {
    const cached = localStorage.getItem(VERSION_NOTE_CACHE_KEY);
    if (cached) {
      const notes: string[] = JSON.parse(cached);
      if (Array.isArray(notes) && notes.length > 0) {
        versionNoteOptions.value = notes.slice(0, 10);
        return;
      }
    }
  } catch (e) {
    console.error('读取版本备注缓存失败:', e);
  }
  // 无缓存或缓存为空，使用默认备注
  versionNoteOptions.value = [...DEFAULT_VERSION_NOTES];
};

/** 将版本备注保存到 localStorage 缓存 */
const saveVersionNoteToHistory = (note: string) => {
  const trimmed = note.trim();
  if (!trimmed) return;
  let notes = versionNoteOptions.value.filter(n => n !== trimmed);
  notes.unshift(trimmed);
  notes = notes.slice(0, 10);
  versionNoteOptions.value = notes;
  try {
    localStorage.setItem(VERSION_NOTE_CACHE_KEY, JSON.stringify(notes));
  } catch (e) {
    console.error('保存版本备注缓存失败:', e);
  }
};

// 初始化加载版本备注历史
loadVersionNoteHistory();
const props = defineProps({
  html: {
    type: String,
    required: true,
  },
  isSubmitContent: {//是否提交正文内容，默认提交
    type: Boolean,
    required: false,
    default: true
  },
  submitHandle: {
    type: Function,
    required: false,
  },
  errorHandle: {//当前提交错误时的回调函数
    type: Function as PropType<(msg: string) => string>,
    required: false,
  },
});
const popState = reactive({
  hasDel: true,//当前用户有删除权限
})
const knowFrom = reactive({
  text: props.html,
  title: '',
  id: '',
  docdescribe: '',
  validitys: '',
  validitye: '',
  tags: [],
  types: [],
  versionNote: '',
  editPop: '',
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

const openWin = (isOpen?: boolean) => {
  if (isOpen) {
    isOpenWin.value = isOpen;
  } else {
    isOpenWin.value = true;
  }
  nextTick(() => {
    tagFormRef.value?.loadSysTags(props.html);
  });
};

const setKnow = (cknow: Know) => {
  if (cknow.title) {
    knowFrom.title = cknow.title;
  }
  if (cknow.editPop) {
    knowFrom.editPop = cknow.editPop;
  }
  if (cknow.docdescribe) {
    knowFrom.docdescribe = cknow.docdescribe;
  }
  if (cknow.id) {
    knowFrom.id = cknow.id;
    loadUserPops(cknow.id);
  }
  if (cknow.tags && cknow.tags.length > 0) {
    Object.assign(knowTags, cknow.tags);
  }
  if (cknow.types && cknow.types.length > 0) {
    Object.assign(knowTypes, cknow.types);
  }
  if (cknow.validitys) {
    knowFrom.validitys = cknow.validitys;
  }
  if (cknow.validitye) {
    knowFrom.validitye = cknow.validitye;
  }
}


/**
 * 校验表单，准备提交
 * @param func
 */
const onSubmitForm = async (func: () => void) => {
  await ruleFormRef.value.validate((valid: boolean) => { if (valid) { func() } });
}

/**
 * 分类变化（分类变化的回调函数）
 */
const chooseTypeHandle = (typeids?: Array<string>) => {
  let v_typeids = null;
  if (typeids) {
    v_typeids = typeids;
  } else {
    v_typeids = knowTypeFormRef.value.getTypes()//
      .map((node: { id?: string; name?: string; }) => (node as { id?: string, name?: string }).id);
  }

  tagFormRef.value.loadTypeTags(v_typeids);
}


/**
 * 提交知识
 */
const submitKnow = () => {
  if (!knowTypeFormRef.value.doValid()) {
    return;
  }
  onSubmitForm(() => {
    if (props.isSubmitContent) {
      knowFrom.text = props.html;
    } else {
      knowFrom.text = "NO_CHANGE";
    }
    knowFrom.types = knowTypeFormRef.value.getTypes();
    knowFrom.editPop = knowTypeFormRef.value.getEditPop();
    knowFrom.tags = tagFormRef.value.getTags();
    if (dateFormRef.value) {//有效期
      const vdates = dateFormRef.value.getDates();
      if (vdates[0]) {
        knowFrom.validitys = vdates[0];
      } else {
        knowFrom.validitys = 'NONE';//为空，删除有效期
      }
      if (vdates[1]) {
        knowFrom.validitye = vdates[1];
      } else {
        knowFrom.validitye = 'NONE';//为空，删除有效期
      }
    }
    //验证版本备注
    if (isShowVersionNote.value && (!knowFrom.versionNote.trim())) {
      versionNoteForm.class = 'skc_from_default skc_form_error';
      return;
    }
    //缓存版本备注到本地
    if (isShowVersionNote.value && knowFrom.versionNote.trim()) {
      saveVersionNoteToHistory(knowFrom.versionNote);
    }
    ElMessageBox.confirm('是否立即提交?', { icon: 'QuestionFilled', type: 'success' })
      .then(() => {
        Farm2Request.submit('api/wknow', RequestTypeEnum.post, isLoading, knowFrom).then((response: DataResponse) => {
          const auditknow = response.data as { id: string, audit: boolean, versionId: string };
          //清空草稿
          farmDraftUtils.clearDraft('KNOW', knowFrom.id ? knowFrom.id : 'NONE');
          if (auditknow.audit) {
            farmRoutUtils.openPageByPathId('/version', auditknow.versionId, '_self');
          } else {
            if (props.submitHandle) {
              props.submitHandle();
            } else {
              farmRoutUtils.openPageByPathId('/knowview', auditknow.id + '_NOCACHE', '_self');
            }
          }
        }).catch((msg: string) => {
          if (props.errorHandle) {
            msg = props.errorHandle(msg);
          } else {
            notice.byError(msg);//报错
          }
        });
      }).catch(() => { });
  });
}

/**
 * 加载当前用户的知识权限
 * @param knowId
 */
const loadUserPops = (knowId: string) => {
  popState.hasDel = false;
  if (knowId) {
    useUserInfo.getUser().then((user: User) => {
      if (user.loginname) {
        Farm2Request.submit('api/wknow/pop', RequestTypeEnum.post, null, { id: knowId }).then((response: DataResponse) => {
          if ((response.data as [string]).includes('DELETE')) {
            popState.hasDel = true;
          }
        }).catch((msg: string) => {
          notice.byError(msg);//报错
        });
      }
    });
  } else {
    popState.hasDel = true;
  }
}
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
defineExpose({
  openWin, setKnow
});
</script>
<style scoped>
.skc_from_default {
  width: 80%;
  margin-bottom: 10px;
  border-radius: 4px;
  margin-top: 10px;
  border: 1px solid var(--el-color-success-light-9);
}

.skc_form_error {
  border: 1px solid red;
  border-radius: 4px;
}



/* 样式可以根据需要添加 */
.farm-form-box {
  padding: 20px;
  padding-right: 10px;
}

.tip-title {
  font-size: 12px;
  margin-top: 20px;
  color: #dddddd;
}

.tip-input {
  margin-top: 0px;
}
</style>
<style>
/* 版本备注下拉选项超长省略（弹层挂载在body，需非scoped） */
.version-note-select .el-select-dropdown__item {
  max-width: 398px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
