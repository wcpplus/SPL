<template>
  <el-drawer v-model="formCtrl.isDrawerOpen" class="farm2-data-form perftarget-form-drawer"
    :append-to-body="true" :with-header="false" size="560px" @opened="onDrawerOpened">
    <div class="title">{{ currentFormType.type.title }}目标</div>
    <el-form v-loading="isLoading" :model="form" label-width="auto" ref="ruleFormRef"
      :disabled="!formCtrl.isAbledForm">
      <el-form-item label="上级：">
        <span>{{ parentName }}</span>
      </el-form-item>
      <el-form-item label="名称：" prop="name" :rules="v.getRules(true, 0, 256)">
        <el-input v-model="form.name" type="textarea" :autosize="{ minRows: 1, maxRows: 3 }"
          maxlength="256" />
      </el-form-item>
      <el-form-item label="层级：" prop="tgtlevel" :rules="v.getRules(true)">
        <el-radio-group v-model="form.tgtlevel" @change="levelChange">
          <el-radio value="1">企业</el-radio>
          <el-radio value="2">部门</el-radio>
          <el-radio value="3">岗位</el-radio>
          <el-radio value="4">个人</el-radio>
        </el-radio-group>
      </el-form-item>
      <!--层级×绑定联动：部门级=机构树、岗位级=岗位选择、个人级=人员选择-->
      <el-form-item v-if="form.tgtlevel === '2'" label="绑定机构：" prop="orgid" :rules="v.getRules(true)">
        <el-tree-select :key="treeSelectKey" :check-strictly="true" v-model="form.orgid" lazy
          :load="loadOrgidTreeNode" :props="orgidProps"
          :default-expanded-keys="['NONE', ...localOrgPath]" style="width: 100%" />
      </el-form-item>
      <el-form-item v-if="form.tgtlevel === '3'" label="绑定岗位：" prop="postid" :rules="v.getRules(true)">
        <div class="pick-field">
          <el-input v-model="postName" readonly placeholder="请选择岗位" />
          <el-button type="primary" plain @click="positionChooseRef?.openWin(true)">选择…</el-button>
          <el-button v-if="form.postid && form.postid !== 'NONE'" link type="danger"
            @click="clearPost">✕</el-button>
        </div>
      </el-form-item>
      <el-form-item v-if="form.tgtlevel === '4'" label="绑定人员：" prop="ownerkey" :rules="v.getRules(true)">
        <div class="pick-field">
          <el-input v-model="ownerName" readonly placeholder="请选择人员" />
          <el-button type="primary" plain @click="userChooseRef?.openWin(true)">选择…</el-button>
          <el-button v-if="form.ownerkey && form.ownerkey !== 'NONE'" link type="danger"
            @click="clearOwner">✕</el-button>
        </div>
      </el-form-item>
      <el-form-item label="考核节奏：" prop="cycletype">
        <el-select v-model="form.cycletype" style="width: 160px">
          <el-option label="月" value="1" />
          <el-option label="季" value="2" />
          <el-option label="半年" value="3" />
          <el-option label="年" value="4" />
          <el-option label="不限" value="5" />
        </el-select>
        <span class="form-tip">仅作默认提示</span>
      </el-form-item>
      <el-form-item label="有效期：">
        <el-date-picker v-model="form.begindate" type="date" value-format="YYYYMMDD" placeholder="起"
          style="width: 150px" />
        <span style="margin: 0 8px">~</span>
        <el-date-picker v-model="form.enddate" type="date" value-format="YYYYMMDD" placeholder="止"
          style="width: 150px" />
      </el-form-item>
      <el-form-item label="可见范围：" prop="visrange">
        <el-radio-group v-model="form.visrange">
          <el-radio value="1">全员公开</el-radio>
          <el-radio value="2">按数据权限</el-radio>
        </el-radio-group>
      </el-form-item>
      <el-form-item label="标签：">
        <el-select v-model="tagKeys" multiple placeholder="从已登记标签中选择" style="width: 100%">
          <el-option v-for="t in tagOptions" :key="t.TAGKEY" :label="t.NAME" :value="t.TAGKEY">
            <span class="tag-dot" :style="{ backgroundColor: dic.tagColor(t.COLOR) }"></span>{{ t.NAME }}
          </el-option>
        </el-select>
      </el-form-item>
      <!--富文本描述：抽屉展开动画结束后才挂载编辑器（展开动画期初始化会闪），展开前用等高占位盒顶替-->
      <el-form-item v-if="formCtrl.isAbledForm && editorVisible" label="描述：">
        <div class="rich-editor-box">
          <tiptap_editor ref="editorRef" app-key="PERF_TARGET" :app-id="form.id || 'NONE'"
            :button-keys="['BOLD', 'ITALIC', 'STRIKE', 'BLOCKQUOTE', 'H1', 'HR', 'LIST', 'LINK']" />
        </div>
      </el-form-item>
      <el-form-item v-else-if="formCtrl.isAbledForm" label="描述：">
        <div class="rich-editor-placeholder">描述加载中…</div>
      </el-form-item>
      <el-form-item v-if="!formCtrl.isAbledForm" label="描述：">
        <div class="content-view" v-html="form.content || '（无）'"></div>
      </el-form-item>
      <el-form-item v-if="!isCreate" label="状态：" prop="state">
        <el-radio-group v-model="form.state">
          <el-radio value="1">启用</el-radio>
          <el-radio value="0">禁用</el-radio>
        </el-radio-group>
      </el-form-item>
      <el-form-item label="排序号：">
        <el-input-number v-model="form.sortcode" :min="0" :step="1" step-strictly :controls="true" />
        <span class="form-tip">同级位次（1=最前，其余自动让位）；0=排末尾</span>
      </el-form-item>
      <el-form-item label="备注：" prop="note" :rules="v.getRules(false, 0, 512)">
        <el-input v-model="form.note" autosize type="textarea" maxlength="512" />
      </el-form-item>
      <el-form-item v-if="!isCreate && versionChanged" label="变更原因：" prop="reason"
        :rules="v.getRules(true, 0, 512)">
        <el-input v-model="form.reason" autosize type="textarea" maxlength="512"
          placeholder="业务字段发生变更，将生成新版本并留痕（必填）" />
      </el-form-item>
      <el-form-item>
        <el-row class="farm2-form-button">
          <el-col :span="14">
            <el-button v-if="formCtrl.isShowSubmit" type="primary" :loading="savingFlag"
              @click="saveSubmit">提交{{ currentFormType.type.title }}</el-button>
            <el-switch v-if="formCtrl.isShowRetain" v-model="isRetainForm" size="small"
              inactive-text="提交后保留表单" />
          </el-col>
          <el-col :span="10" class="farm2-right">
            <el-button v-if="formCtrl.isShowSubmit" type="info" plain
              @click="drawerWinOpen(false)">取消</el-button>
          </el-col>
        </el-row>
      </el-form-item>
    </el-form>
    <!--岗位选择（单选）-->
    <Hrposition_choose_win ref="positionChooseRef" :single="true" :choosehandle="positionChooseHandle" />
    <!--人员选择（个人级目标绑一人，单选模式：点行即选）-->
    <Localuser_choose ref="userChooseRef" :single="true" :chooseHandle="userChooseHandle" />
  </el-drawer>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//目标创建/编辑/查看抽屉（farm2-data-form 模板抽屉样式）：层级×绑定联动、标签多选、富文本描述、版本变更原因
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import v from '@/hook/farmFormValids';
import farmFormUtils from '@/hook/farmFormUtils';
import { useEventBus } from '@/hook/useEventBus';
import { PageEvent } from '@/types/commons/PageEvent';
import { getCreatType, getUpdateType, getViewType, type FormParam } from '@/types/commons/FormType';
import type { DataResult } from '@/types/commons/DataResult';
import tiptap_editor from '@/views/web_page/editor/tiptap_editor.vue';
import Hrposition_choose_win from '@/views/back_console/hr/hrposition/components/hrposition_choose_win.vue';
import Localuser_choose from '@/views/system/localuser/localuser_choose.vue';
import dic from '../utils/dictinarys';
import mittKeys from '../utils/mittKeys';
import type { PerfTtagRow } from '../utils/perfttag';

const eventBus = useEventBus();
const ruleFormRef = ref();
const editorRef = ref();
const positionChooseRef = ref();
const userChooseRef = ref();
const isLoading = ref(false);
const savingFlag = ref(false);
const isCreate = ref(true);
const isRetainForm = ref(false);//提交后是否保留表单（连续创建：保留层级/绑定等，改个名称接着建）
const parentName = ref('顶级目标');
const parentId = ref('NONE');
const postName = ref('');
const ownerName = ref('');
const tagOptions = ref<PerfTtagRow[]>([]);
/**编辑器数据就绪（新建立即可挂；编辑要等取数+灌内容时机由 watch editorVisible 处理） */
const editorReady = ref(false);
/**抽屉展开动画已结束（动画期不挂编辑器，避免 ProseMirror/工具条初始化压帧闪烁） */
const drawerOpened = ref(false);
/**编辑器真正挂载条件：可编辑 + 抽屉已展开 + 数据就绪 */
const editorVisible = computed(() => formCtrl.isAbledForm && drawerOpened.value && editorReady.value);
/**编辑器内容基线（编辑模式 setHtml 后的规范化 HTML；与提交时内容比对判定描述是否被改） */
const editorBaseline = ref('');

const form = reactive({
  id: '', parentid: 'NONE', name: '', tgtlevel: '1', orgid: 'NONE', postid: 'NONE', ownerkey: 'NONE',
  cycletype: '2', begindate: '', enddate: '', visrange: '2', tags: '', content: '',
  state: '1', note: '', sortcode: 0, reason: '',
});
/**编辑快照（触版本字段变更检测用） */
const original = ref<Record<string, string>>({});
const formCtrl = reactive({
  isShowRetain: false, isShowSubmit: true, isDrawerOpen: false, isAbledForm: true, isShowReset: false,
});
const currentFormType = reactive<FormParam>({ type: getCreatType(), id: '', data: {} });

/**触版本字段集（与后端 VERSION_FIELDS 对齐） */
const VERSION_FIELDS = ['name', 'tgtlevel', 'orgid', 'postid', 'ownerkey',
  'cycletype', 'begindate', 'enddate', 'visrange', 'tags', 'content'] as const;

/**标签多选（与 form.tags 逗号串互转） */
const tagKeys = computed<string[]>({
  get: () => (form.tags ? form.tags.split(',').filter(Boolean) : []),
  set: (val: string[]) => { form.tags = val.join(','); },
});

/**编辑模式：触版本字段是否有变化（出现"变更原因"必填项） */
const versionChanged = computed(() => {
  if (isCreate.value || !original.value) return false;
  return VERSION_FIELDS.some((f) => (form[f] ?? '') !== (original.value[f] ?? ''));
});

//---------------- 机构树选择器（懒加载回显三件套：/path祖先链+default-expanded-keys+key重挂载） ----------------
const treeSelectKey = ref(0);
const localOrgPath = ref<string[]>([]);
const orgidProps = { children: 'children', label: 'NAME', isLeaf: 'isLeaf' };

const loadOrgidTreeNode = (node: { data: { ID: string } }, resolve: (data: unknown) => void) => {
  const theRules = [];
  if (node.data.ID) {
    theRules.push({ key: 'parentid', value: node.data.ID, compara: '=' });
  }
  farm2Request.search('api/localorg/tree', { rules: theRules })
    .then((remoteResult: DataResult) => { resolve(remoteResult.data || []); })
    .catch((msg: Error) => notice.byError(msg.message));
};

const loadOrgPath = async () => {
  if (form.orgid && form.orgid !== 'NONE') {
    try {
      const response = await farm2Request.submit('api/localorg/loadOrgPath', RequestTypeEnum.post,
        null, { id: form.orgid });
      localOrgPath.value = ((response.data || []) as Array<{ id: string }>).map((node) => node.id);
      treeSelectKey.value++;
    } catch (msg) {
      notice.byError((msg as Error).message);
    }
  }
};

//---------------- 层级联动：切层级清空不再适用的绑定 ----------------
const levelChange = () => {
  form.orgid = 'NONE';
  form.postid = 'NONE';
  form.ownerkey = 'NONE';
  postName.value = '';
  ownerName.value = '';
};

const positionChooseHandle = (rows: Array<{ ID: string; NAME: string }>) => {
  if (rows.length > 0) {
    form.postid = rows[0].ID;
    postName.value = rows[0].NAME;
  }
};
const clearPost = () => { form.postid = 'NONE'; postName.value = ''; };

const userChooseHandle = (loginNames: string[], rows?: Array<{ NAME?: string }>) => {
  if (loginNames.length > 0) {
    //ownerkey 存登录名（库里认人凭据，不动）；显示框用姓名，姓名由选人弹窗第二参数顺带带出，缺名兜底登录名
    form.ownerkey = loginNames[0];
    ownerName.value = rows?.[0]?.NAME || loginNames[0];
  }
};
const clearOwner = () => { form.ownerkey = 'NONE'; ownerName.value = ''; };

//---------------- 标签选项（启用标签） ----------------
const loadTagOptions = () => {
  farm2Request.search('api/perfttag/query', {
    page: 1, pageSize: 200,
    rules: [{ key: 'STATE', value: '1', compara: '=' }],
    sorts: [{ field: 'SORTCODE', sort_type: 'ASC' }],
  })
    .then((result: DataResult) => { tagOptions.value = (result.data || []) as unknown as PerfTtagRow[]; })
    .catch((msg: Error) => notice.byError(msg.message));
};

//---------------- 打开/初始化 ----------------
const drawerWinOpen = (isOpen: boolean, formParam?: FormParam) => {
  if (!isOpen) {
    formCtrl.isDrawerOpen = false;
    editorReady.value = false;
    drawerOpened.value = false;
    return;
  }
  if (!formParam) return;
  currentFormType.type = formParam.type;
  const data = formParam.data as { parentid?: string; parentname?: string; bindname?: string };
  if (formParam.type.key === getCreatType().key) {
    initCreatForm(data);
  } else if (formParam.type.key === getUpdateType().key) {
    initUpdateForm(formParam.id || '', data?.bindname);
  } else {
    initViewForm(formParam.id || '', data?.bindname);
  }
};

/**重置表单为空（打开前先清掉上次残留，防"先看见旧值再跳变"的闪烁） */
const resetForm = () => {
  Object.assign(form, {
    id: '', parentid: 'NONE', name: '', tgtlevel: '1', orgid: 'NONE', postid: 'NONE', ownerkey: 'NONE',
    cycletype: '2', begindate: '', enddate: '', visrange: '2', tags: '', content: '',
    state: '1', note: '', sortcode: 0, reason: '',
  });
  original.value = {};
  postName.value = '';
  ownerName.value = '';
  localOrgPath.value = [];
  editorReady.value = false;
  drawerOpened.value = false;
};

const initCreatForm = (data?: { parentid?: string; parentname?: string }) => {
  isCreate.value = true;
  //先清空残留再 initFormCtrl（其内部会打开抽屉），防"先看见旧值再跳变"
  resetForm();
  farmFormUtils.initFormCtrl(getCreatType(), formCtrl);
  form.parentid = data?.parentid || 'NONE';
  parentId.value = data?.parentid || 'NONE';
  parentName.value = data?.parentname || '顶级目标';
  treeSelectKey.value++;
  //新建：数据已就绪，实际挂载等 @opened（drawerOpened）后，不在展开动画期初始化编辑器
  editorReady.value = true;
};

/**编辑初始化时序（防闪烁）：清空残留→遮罩→取数填充→机构链就绪→挂编辑器灌内容取基线→撤遮罩 */
const initUpdateForm = async (id: string, bindname?: string) => {
  isCreate.value = false;
  //先清空残留再 initFormCtrl（其内部会打开抽屉）
  resetForm();
  farmFormUtils.initFormCtrl(getUpdateType(), formCtrl);
  isLoading.value = true;
  try {
    const response = await farm2Request.submit('api/perftarget/' + id, RequestTypeEnum.get, null, null);
    Object.assign(form, response.data as Record<string, unknown>, { reason: '' });
    form.begindate = form.begindate || '';
    form.enddate = form.enddate || '';
    original.value = {};
    for (const f of VERSION_FIELDS) {
      original.value[f] = (form[f] as string) ?? '';
    }
    parentName.value = '（编辑时不可变更上级，移动请用顶部"移动"按钮）';
    postName.value = bindname || '';
    ownerName.value = bindname || '';
    await loadOrgPath();
    //数据就绪；编辑器等抽屉展开动画结束后挂载（editorVisible watch 里灌内容取基线）
    editorReady.value = true;
  } catch (msg) {
    notice.byError((msg as Error).message);
  } finally {
    isLoading.value = false;
  }
};

const initViewForm = async (id: string, bindname?: string) => {
  isCreate.value = false;
  resetForm();
  farmFormUtils.initFormCtrl(getViewType(), formCtrl);
  isLoading.value = true;
  try {
    const response = await farm2Request.submit('api/perftarget/' + id, RequestTypeEnum.get, null, null);
    Object.assign(form, response.data as Record<string, unknown>, { reason: '' });
    parentName.value = '—';
    postName.value = bindname || '';
    ownerName.value = bindname || '';
    await loadOrgPath();
  } catch (msg) {
    notice.byError((msg as Error).message);
  } finally {
    isLoading.value = false;
  }
};

//---------------- 提交 ----------------
const saveSubmit = async () => {
  const valid = await ruleFormRef.value.validate().catch(() => false);
  if (!valid) return;
  //先把编辑器内容同步回表单（编辑器非 v-model，变更检测靠它驱动"变更原因"栏显隐）；
  //与编辑器基线比对：未实际改动则提交体也带库值原文（防"空编辑器 <p></p>→''≠库NULL"这类规范化差异误判），有改动才写回
  let content = editorRef.value?.getHtml() ?? form.content;
  if (editorRef.value && !isCreate.value) {
    if (content !== editorBaseline.value) {
      form.content = content;
      await nextTick();
    } else {
      content = form.content;
    }
  }
  if (!isCreate.value && versionChanged.value && !form.reason.trim()) {
    notice.byError('业务字段（含描述）发生变更，请在下方"变更原因"栏填写后重新提交');
    return;
  }
  savingFlag.value = true;
  //空编辑器的占位 HTML 归一为空
  if (content === '<p></p>') content = '';
  const body = {
    parentid: isCreate.value ? parentId.value : undefined,
    name: form.name.trim(), tgtlevel: form.tgtlevel,
    orgid: form.tgtlevel === '2' ? form.orgid : 'NONE',
    postid: form.tgtlevel === '3' ? form.postid : 'NONE',
    ownerkey: form.tgtlevel === '4' ? form.ownerkey : 'NONE',
    cycletype: form.cycletype,
    begindate: form.begindate || null, enddate: form.enddate || null,
    visrange: form.visrange, tags: form.tags || null, content,
    state: form.state, note: form.note || null, sortcode: form.sortcode,
    reason: form.reason || null,
  };
  const req = isCreate.value
    ? farm2Request.submit('api/perftarget', RequestTypeEnum.post, null, body)
    : farm2Request.submit('api/perftarget/' + form.id, RequestTypeEnum.put, null, body);
  req.then(() => {
    notice.bySuccess('已保存');
    //通知页面：结构局部刷新（按受影响父节点重取子节点就地打补丁，不重挂载不丢展开）
    eventBus?.emit(mittKeys.target_saved, {
      mode: isCreate.value ? 'create' : 'edit',
      parentid: isCreate.value ? parentId.value : form.parentid,
    });
    //保留表单（仅创建模式有开关）：不关抽屉、内容全留，便于改个名称连续创建
    if (isCreate.value && isRetainForm.value) {
      return;
    }
    drawerWinOpen(false);
  })
    .catch((msg: Error) => notice.byError(msg.message))
    .finally(() => { savingFlag.value = false; });
};

/**抽屉展开动画结束：允许挂载编辑器（新建/编辑都在动画后初始化，杜绝动画期闪烁）*/
const onDrawerOpened = () => {
  drawerOpened.value = true;
};

/**编辑器挂载完成（抽屉已展开）：编辑态此时灌内容并取规范化基线 */
watch(editorVisible, (visible) => {
  if (visible && !isCreate.value) {
    nextTick(() => {
      editorRef.value?.setHtml(form.content || '');
      //灌入后立刻取编辑器基线（规范化后的 HTML），提交时以它判定"描述是否真的被改过"——
      //直接拿库值原文对比会因规范化差异造成"未改也升版本"的误判
      editorBaseline.value = editorRef.value?.getHtml() ?? '';
    });
  }
});

/**抽屉关闭（含遮罩点击关闭）时卸载编辑器，防下次打开复用旧内容 */
watch(() => formCtrl.isDrawerOpen, (open) => {
  if (!open) {
    editorReady.value = false;
    drawerOpened.value = false;
  }
});

onMounted(() => {
  loadTagOptions();
  eventBus?.on(PageEvent.data_form_open, (paras) => {
    drawerWinOpen((paras as { isOpen: boolean }).isOpen, (paras as { type: FormParam }).type);
  });
});
</script>
<!--抽屉体滚动条恒显：内容变高（编辑器挂载）时不再触发宽度补偿，治"弹出后收回来一点"-->
<style>
.perftarget-form-drawer .el-drawer__body {
  overflow-y: scroll;
}
</style>
<style scoped>
.pick-field {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
}

.form-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin-left: 8px;
}

.tag-dot {
  display: inline-block;
  width: 10px;
  height: 10px;
  border-radius: 50%;
  margin-right: 6px;
  vertical-align: middle;
}

.content-view {
  width: 100%;
  min-height: 80px;
  padding: 8px 12px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 4px;
  line-height: 1.6;
  background-color: #ffffff;
}

/*富文本编辑区白底盒子（与表单背景区分；编辑器内容区本身透明透底）*/
.rich-editor-box {
  width: 100%;
  background-color: #ffffff;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 4px;
  padding: 0px;
}

/*编辑器挂载前的等高占位（抽屉展开动画期顶替，挂载时不顶布局）*/
.rich-editor-placeholder {
  width: 100%;
  min-height: 150px;
  display: flex;
  align-items: center;
  justify-content: center;
  background-color: #ffffff;
  border: 1px dashed var(--el-border-color);
  border-radius: 4px;
  color: var(--el-text-color-placeholder);
  font-size: 13px;
}
</style>
