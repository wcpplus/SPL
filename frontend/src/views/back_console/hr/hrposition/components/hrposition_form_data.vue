<template>
  <el-drawer v-model="formCtrl.isDrawerOpen" class="farm2-data-form" :append-to-body="true" :with-header="false"
    size="500px">
    <div class="title">{{ currentFormType.type.title }}岗位</div>
    <el-form v-loading="isLoading" :model="form" label-width="auto" ref="ruleFormRef" :disabled="!formCtrl.isAbledForm">
      <el-form-item label="岗位名称:" prop="name" v-if="isShowform.name" :rules="v.getRules(true, 0, 256)">
        <el-input v-model="form.name" />
      </el-form-item>
      <el-form-item label="岗位编码:" prop="code" v-if="isShowform.code" :rules="v.getRules(true, 0, 64)">
        <el-input v-model="form.code" placeholder="全局唯一，如 RD-SE-01">
          <template #append>
            <el-button @click="genCode" icon="Refresh" />
          </template>
        </el-input>
      </el-form-item>
      <el-form-item label="所属机构：" prop="orgid" v-if="isShowform.orgid" :rules="v.getRules(true)">
        <el-tree-select :key="treeSelectKey" :check-strictly="true" v-model="form.orgid" lazy :load="loadOrgidTreeNode"
          :props="orgidProps" :default-expanded-keys="['NONE', ...localOrgPath]" style="width: 100%;" />
      </el-form-item>
      <el-form-item label="岗位序列:" prop="seriesid" v-if="isShowform.seriesid" :rules="v.getRules(false)">
        <el-select v-model="form.seriesid" placeholder="请选择" clearable style="width: 100%;"
          @change="seriesChange">
          <el-option v-for="node in seriesOptions" :key="node.ID" :label="node.NAME" :value="node.ID" />
        </el-select>
      </el-form-item>
      <el-form-item label="默认职级:" prop="levelid" v-if="isShowform.levelid" :rules="v.getRules(false)">
        <el-select v-model="form.levelid" placeholder="请先选择序列" clearable style="width: 100%;">
          <el-option v-for="node in levelOptions" :key="node.ID" :label="node.NAME" :value="node.ID" />
        </el-select>
      </el-form-item>
      <el-form-item label="职等（派生）:" v-if="isShowform.grade">
        <el-input :model-value="gradeName" disabled placeholder="保存时按职级自动写入" />
      </el-form-item>
      <el-form-item label="职务:" prop="dutyid" v-if="isShowform.dutyid" :rules="v.getRules(false)">
        <el-select v-model="form.dutyid" placeholder="无职务（专业岗）" clearable style="width: 100%;">
          <el-option v-for="node in dutyOptions" :key="node.ID" :label="node.NAME" :value="node.ID" />
        </el-select>
      </el-form-item>
      <el-form-item label="编制数:" prop="headcount" v-if="isShowform.headcount" :rules="v.getRules(false)">
        <el-input-number v-model="form.headcount" :min="0" :max="9999" style="width: 100%;" />
        <div style="font-size: 12px; color: var(--el-text-color-secondary);">0=未维护编制（一期不做管控，仅展示）</div>
      </el-form-item>
      <el-form-item label="排序:" prop="sortcode" v-if="isShowform.sortcode" :rules="v.getRules(false)">
        <el-input-number v-model="form.sortcode" :min="1" :max="9999" placeholder="不填自动排末尾"
          controls-position="right" style="width: 100%;" />
        <div style="font-size: 12px; color: var(--el-text-color-secondary);">同机构内排序，系统自动避免重号</div>
      </el-form-item>
      <el-form-item label="状态：" prop="state" v-if="isShowform.state" :rules="v.getRules(true)">
        <el-switch v-model="form.state" active-value="1" inactive-value="0" />
      </el-form-item>
      <el-form-item label="备注：" prop="note" v-if="isShowform.note" :rules="v.getRules(false, 0, 512)">
        <el-input v-model="form.note" autosize type="textarea" placeholder="岗位职责描述" />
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
import { computed, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import v from '@/hook/farmFormValids';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import { getCreatType, getUpdateType, getViewType, type FormParam } from '@/types/commons/FormType';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { DataResult } from '@/types/commons/DataResult';
import { PageEvent } from '@/types/commons/PageEvent';
import farmFormUtils from '@/hook/farmFormUtils';
import farmUuidUtils from '@/hook/farmUuidUtils';
import farmClientUtils from '@/hook/farmClientUtils';
import type { LocalOrg } from '@/views/system/localorg/utils/localorg';
import { useEventBus } from '@/hook/useEventBus';
const eventBus = useEventBus();//注入页面事件总线
const ruleFormRef = ref()//表单对象（可调用验证表单，清空表单方法）
const isLoading = ref(false);//加载状态：true|false
const isRetainForm = ref(false);//提交后是否保留表单
const currentFormType = reactive<FormParam>({ type: getViewType(), id: '', data: {} });//表单类型
const treeSelectKey = ref(0);//机构树选择器刷新key
const localOrgPath = ref<string[]>([]);//编辑回显时的机构展开路径
const seriesOptions = ref<{ ID: string, NAME: string }[]>([]);
const allLevels = ref<{ ID: string, NAME: string, SERIESID: string, GRADEID: string }[]>([]);//全部职级（按序列联动过滤）
const dutyOptions = ref<{ ID: string, NAME: string }[]>([]);
const gradeMap = ref<{ [key: string]: string }>({});//职等ID→名称（派生职等展示）

//页面控制
const formCtrl = reactive({
  isShowRetain: true,
  isShowSubmit: true,
  isDrawerOpen: false,
  isAbledForm: false,
  isShowReset: true
});

//是否展示字段
const isShowform = reactive({
  name: true,
  code: true,
  orgid: true,
  seriesid: true,
  levelid: true,
  grade: true,
  dutyid: true,
  headcount: true,
  sortcode: true,
  state: true,
  note: true,
});

// 表单默认值（gradeid 派生字段不提交，后端按 levelid 强制写入）
const form = reactive({
  id: '',
  name: '',
  code: '',
  orgid: '',
  seriesid: '',
  levelid: '',
  gradeid: '',
  dutyid: '',
  headcount: 0,
  sortcode: null as number | null,
  state: '1',
  note: '',
});

const orgidProps = {
  children: 'children',
  label: 'NAME',
  isLeaf: 'isLeaf',
  value: 'ID'
};

/** 当前序列下的职级选项（序列联动过滤） */
const levelOptions = computed(() => {
  if (!form.seriesid) {
    return allLevels.value;
  }
  return allLevels.value.filter(node => node.SERIESID === form.seriesid);
});

/** 派生职等展示名（编辑/查看时按当前职级反查） */
const gradeName = computed(() => {
  const level = allLevels.value.find(node => node.ID === form.levelid);
  if (!level) {
    return form.gradeid === 'NONE' ? '无' : (gradeMap.value[form.gradeid] || '无');
  }
  return gradeMap.value[level.GRADEID] || '无';
});

/**自动生成岗位编码：POS-+16位随机码（撞码由后端唯一约束兜底）*/
const genCode = () => {
  form.code = 'POS-' + farmUuidUtils.getUUIDMin();
}

/**
 * 序列变更：职级若不属新序列则清空
 */
const seriesChange = () => {
  const level = allLevels.value.find(node => node.ID === form.levelid);
  if (level && level.SERIESID !== form.seriesid) {
    form.levelid = '';
  }
}

/**
 * 机构树懒加载（NONE 根节点禁选）
 */
const loadOrgidTreeNode = (node: { data: { ID: string } }, resolve: (data: unknown) => void) => {
  const theRules = [];
  if (node.data.ID) {
    theRules.push({ key: 'parentid', value: node.data.ID, compara: '=' });
  }
  farm2Request.search("api/localorg/tree", { rules: theRules })
    .then((remoteResult: DataResult) => {
      const processedData = (remoteResult.data || []).map((item) => {
        const treeNode = item as { ID: string };
        if (treeNode.ID === 'NONE') {
          return { ...treeNode, disabled: true };
        }
        return item;
      });
      resolve(processedData);
    })
    .catch((msg: Error) => {
      notice.byError(msg.message);
    });
};

/**
 * 加载下拉选项（序列/职级/职务/职等名映射）
 */
const loadOptions = () => {
  farm2Request.search('api/hrseries/query', { page: 1, pageSize: 500, rules: [{ key: 'STATE', value: '1', compara: '=' }], sorts: [{ field: 'SORTCODE', sort_type: 'ASC' }] }, isLoading)
    .then((result: DataResult) => { seriesOptions.value = result.data as { ID: string, NAME: string }[]; })
    .catch((msg: string) => { notice.byError(msg); });
  farm2Request.search('api/hrlevel/query', { page: 1, pageSize: 500, rules: [{ key: 'STATE', value: '1', compara: '=' }], sorts: [{ field: 'SORTCODE', sort_type: 'ASC' }] }, isLoading)
    .then((result: DataResult) => { allLevels.value = result.data as { ID: string, NAME: string, SERIESID: string, GRADEID: string }[]; })
    .catch((msg: string) => { notice.byError(msg); });
  //职务排序由后端默认（职等高低 GRADELEVEL；v0.8.1 起 hr_duty 已无 SORTCODE 列）
  farm2Request.search('api/hrduty/query', { page: 1, pageSize: 500, rules: [{ key: 'STATE', value: '1', compara: '=' }] }, isLoading)
    .then((result: DataResult) => { dutyOptions.value = result.data as { ID: string, NAME: string }[]; })
    .catch((msg: string) => { notice.byError(msg); });
  farm2Request.search('api/hrgrade/query', { page: 1, pageSize: 500, sorts: [{ field: 'LEVELNUM', sort_type: 'ASC' }] }, isLoading)
    .then((result: DataResult) => {
      const map: { [key: string]: string } = {};
      for (const row of result.data as { ID: string, NAME: string, LEVELNUM: number }[]) { map[row.ID] = row.NAME + '(' + row.LEVELNUM + ')'; }
      gradeMap.value = map;
    }).catch((msg: string) => { notice.byError(msg); });
}

/**
 * 编辑回显时加载机构展开路径
 */
const loadOrgPath = () => {
  if (form.orgid && form.orgid != 'NONE') {
    farmClientUtils.postList('api/localorg/loadOrgPath', { id: form.orgid }, (list: unknown) => {
      const types = list as Array<LocalOrg>;
      localOrgPath.value = types.map(node => node.id!);
      treeSelectKey.value++;
    }, isLoading);
  }
}

/**
 * 打开或关闭表单窗口
 */
const drawerWinOpen = (isOpen: boolean, formParam?: FormParam) => {
  if (!isOpen) {
    formCtrl.isDrawerOpen = isOpen;
  } else {
    if (formParam?.type.key !== currentFormType?.type.key) {
      ruleFormRef.value?.resetFields();
    }
    Object.assign(currentFormType, formParam);
    loadOptions();
    if (formParam?.type.key == getCreatType().key) {
      farmFormUtils.initFormCtrl(getCreatType(), formCtrl);
      //创建时预选当前机构（页面左树选中节点传入）
      form.orgid = (formParam?.data as { orgid?: string })?.orgid || '';
      localOrgPath.value = [];
      treeSelectKey.value++;
      loadOrgPath();
      formCtrl.isDrawerOpen = true;
    }
    if (formParam?.type.key == getUpdateType().key) {
      farmFormUtils.initFormCtrl(getUpdateType(), formCtrl);
      localOrgPath.value = [];
      viewData(formParam.id as string);
      formCtrl.isDrawerOpen = true;
    }
    if (formParam?.type.key == getViewType().key) {
      farmFormUtils.initFormCtrl(getViewType(), formCtrl);
      localOrgPath.value = [];
      viewData(formParam.id as string);
      formCtrl.isDrawerOpen = true;
    }
  }
};

/**
 * 展示信息（加载数据）
 */
const viewData = async (id: string) => {
  farm2Request.submit('api/hrposition/' + id, RequestTypeEnum.get, isLoading).then((response: DataResponse) => {
    Object.assign(form, response.data);
    //NONE 关联在表单中显示为空
    if (form.seriesid === 'NONE') form.seriesid = '';
    if (form.levelid === 'NONE') form.levelid = '';
    if (form.dutyid === 'NONE') form.dutyid = '';
    //快照影响汇报推导的口径字段（保存后对比，变了提示刷新汇报关系）
    derivedMetas = { dutyid: form.dutyid, orgid: form.orgid, levelid: form.levelid };
    treeSelectKey.value++;
    loadOrgPath();
  }).catch((msg: string) => {
    notice.byError(msg);
  });
}

/**编辑前口径快照（职务/机构/职级变化都会改变汇报推导的输入） */
let derivedMetas = { dutyid: '', orgid: '', levelid: '' };

/**口径是否变化（职务/机构/职级任一） */
const metasChanged = (): boolean =>
  form.dutyid !== derivedMetas.dutyid || form.orgid !== derivedMetas.orgid
  || form.levelid !== derivedMetas.levelid;

/**岗位口径变化 → 提示一键刷新该机构（含下级）的自动汇报线 */
const promptRederive = () => {
  if (!metasChanged()) return;
  ElMessageBox.confirm(
    '岗位的职务/机构/职级发生变化，会影响汇报关系的推导口径。是否立即刷新该机构（含下级）的汇报关系？',
    '刷新汇报关系', { type: 'warning', confirmButtonText: '立即刷新', cancelButtonText: '稍后手动刷新' })
    .then(() => {
      farm2Request.submit('api/hrempmanager/rederive?orgid=' + encodeURIComponent(form.orgid || ''),
        RequestTypeEnum.post, null, undefined)
        .then(response => {
          const s = response.data as { total: number; adjusted: number; created: number; unchanged: number; skippedManual: number; rings: number };
          ElMessage({
            type: s.rings > 0 ? 'warning' : 'success', duration: 6000, showClose: true,
            message: `汇报关系刷新完成：重推 ${s.total} 人（调整 ${s.adjusted}、补建 ${s.created}、无变化 ${s.unchanged}、跳过手工线 ${s.skippedManual}）`
              + (s.rings > 0 ? `；检出汇报环涉及 ${s.rings} 人（自动线不会成环，多为手工线或历史脏数据，请核查）` : ''),
          });
        })
        .catch((msg: string) => notice.byError(msg));
    }).catch(() => { });//稍后：岗位管理工具栏另有「刷新汇报关系」入口
};

/**
 * 执行提交按钮（创建/更新）
 */
const addData = async () => {
  //创建提交
  if (currentFormType.type.key == getCreatType().key) {
    farm2Request.submit('api/hrposition', RequestTypeEnum.post, isLoading, form).then(() => {
      notice.bySuccess("创建成功!");
      eventBus?.emit(PageEvent.data_do_query);//刷新列表
      if (!isRetainForm.value) {
        onResetForm();
        drawerWinOpen(false);
      }
    }).catch((msg: string) => {
      notice.byError(msg);
    });
  }
  //更新提交
  if (currentFormType.type.key == getUpdateType().key) {
    farm2Request.submit('api/hrposition/' + form.id, RequestTypeEnum.put, isLoading, form).then(() => {
      notice.bySuccess("更新成功!");
      eventBus?.emit(PageEvent.data_do_query);
      promptRederive();//口径变化则提示刷新汇报关系（表单关闭后弹，不拦流程）
      onResetForm();
      drawerWinOpen(false);
    }).catch((msg: string) => {
      notice.byError(msg);
    });
  }
}

/**清空表单 */
const onResetForm = () => {
  ruleFormRef.value.resetFields();
}

/**
 * 校验表单，准备提交
 */
const onSubmitForm = async (func: () => void) => {
  await ruleFormRef.value.validate((valid: boolean) => { if (valid) { func() } });
}
//------------------------------------------------------------------------------------
onMounted(() => {
  eventBus?.on(PageEvent.data_form_open, (paras) => {//注册打开form表单方法
    drawerWinOpen((paras as { isOpen: boolean }).isOpen, (paras as { type: FormParam }).type);
  })
});
</script>
