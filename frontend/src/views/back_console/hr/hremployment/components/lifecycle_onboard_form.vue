<template>
  <el-drawer v-model="isOpenWin" class="farm2-data-form" :append-to-body="true" :with-header="false" size="500px">
    <div class="title">入职办理：{{ username || form.userkey }}（{{ form.userkey }}）</div>
    <!--身份条：明确正在给谁办理-->
    <el-alert v-if="departedCode" :closable="false" type="error" class="lc-warn"
      :title="'该员工当前为' + (departedCode === '4' ? '退休' : '离职') + '状态，入职提交将被拒绝（返聘功能暂未开放）'" />
    <el-form v-loading="isLoading" :model="form" label-width="auto" ref="ruleFormRef">
      <el-form-item label="组织机构:" prop="orgid" :rules="v.getRules(true)">
        <el-tree-select :key="treeSelectKey" :check-strictly="true" v-model="form.orgid" lazy
          :load="loadOrgTreeNode" :props="orgProps"
          :default-expanded-keys="['NONE', ...localOrgPath]"
          placeholder="请选择入职组织机构" style="width: 100%;" @change="orgChange" />
      </el-form-item>
      <el-form-item label="入职日期:" prop="eventdate" :rules="v.getRules(true)">
        <el-date-picker v-model="form.eventdate" type="date" value-format="YYYYMMDD" placeholder="入职日期"
          style="width: 100%;" />
        <div style="font-size: 12px; color: var(--el-text-color-secondary);">
          登记入职事件；如指定入职岗位则同时完成定岗，停用账号将随入职恢复启用
        </div>
      </el-form-item>
      <el-form-item label="入职岗位：" prop="positionid">
        <el-select v-model="form.positionid" placeholder="不选则只登记入职，稍后可定岗" filterable clearable
          :disabled="!form.orgid" style="width: 100%;">
          <el-option v-for="node in orgPositionOptions" :key="node.ID"
            :label="node.NAME + '（' + node.CODE + '）'" :value="node.ID" />
        </el-select>
      </el-form-item>
      <el-form-item v-if="form.positionid" label="定岗类型:" prop="changetype" :rules="v.getRules(true)">
        <el-select v-model="form.changetype" style="width: 100%;">
          <el-option label="入职" value="1" />
          <el-option label="初始化" value="9" />
        </el-select>
      </el-form-item>
      <el-form-item label="备注：" prop="note" :rules="v.getRules(false, 0, 512)">
        <el-input v-model="form.note" autosize type="textarea" placeholder="说明信息" />
      </el-form-item>
      <el-form-item>
        <el-row class="farm2-form-button">
          <el-col :span="14">
            <el-button type="primary" @click="onSubmitForm(submitData)">提交</el-button>
          </el-col>
          <el-col :span="10" class="farm2-right">
            <el-button type="info" plain @click="isOpenWin = false">取消</el-button>
          </el-col>
        </el-row>
      </el-form-item>
    </el-form>
  </el-drawer>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//入职办理：组织机构必选；登记入职事件；可选入职岗位（须属于所选机构，同事务定岗）；账号停用状态自动恢复
import { computed, reactive, ref } from 'vue';
import v from '@/hook/farmFormValids';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import dic from '../utils/dictinarys';
import farmClientUtils from '@/hook/farmClientUtils';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { DataResult } from '@/types/commons/DataResult';

const ruleFormRef = ref();//表单对象
const isLoading = ref(false);
const isOpenWin = ref(false);

interface PositionRow { ID: string; NAME: string; CODE: string; ORGID: string; STATE: string; }
const positionOptions = ref<PositionRow[]>([]);
const localOrgPath = ref<string[]>([]);//回显机构的祖先链（懒加载树逐级展开用）
const treeSelectKey = ref(0);//强制重建树选择器（每次打开自增）
const username = ref('');//办理对象姓名（身份条显示）
let onSubmitted: (() => void) | null = null;//提交成功回调（列表刷新）

// 表单默认值
const form = reactive({
  userkey: '',
  orgid: '',
  eventdate: dic.today(),
  positionid: '',
  changetype: '1',
  note: '',
});

/** 机构树选择器属性（value 取 ID，label 取 NAME） */
const orgProps = {
  children: 'children',
  label: 'NAME',
  value: 'ID'
};

/** 懒加载机构树节点（虚拟根 NONE 禁止选择） */
const loadOrgTreeNode = (node: { data: { ID: string } }, resolve: (data: unknown) => void) => {
  const rules = [];
  if (node.data.ID) {
    rules.push({ key: 'parentid', value: node.data.ID, compara: '=' });
  }
  farm2Request.search('api/localorg/tree', { rules })
    .then((result: DataResult) => {
      resolve((result.data || []).map(item => {
        const node = item as Record<string, unknown>;
        return node.ID === 'NONE' ? { ...node, disabled: true } : node;
      }));
    }).catch(() => resolve([]));
}

/** 加载回显机构的祖先链（default-expanded-keys 驱动懒加载树逐级展开，使目标节点入树显示名称） */
const loadOrgPath = () => {
  if (form.orgid && form.orgid !== 'NONE') {
    farmClientUtils.postList('api/localorg/loadOrgPath', { id: form.orgid }, (list) => {
      localOrgPath.value = (list as { id: string }[]).map(node => node.id);
    });
  }
}

/** 当前机构下的有效岗位（岗位必须精确属于所选机构，与后端校验一致） */
const orgPositionOptions = computed(() =>
  positionOptions.value.filter(p => p.STATE === '1' && p.ORGID === form.orgid));

/** 切换机构：清空已选岗位 */
const orgChange = () => {
  form.positionid = '';
}

/** 加载全部有效岗位（选中机构后前端过滤） */
const loadPositions = () => {
  farm2Request.search('api/hrposition/query', { page: 1, pageSize: 500 }, ref(false))
    .then((result: DataResult) => {
      positionOptions.value = result.data as PositionRow[];
    }).catch(() => { });
}

/**
 * 打开窗口
 */
const departedCode = ref('');//已离职(3)/退休(4)警示码（打开时查一次当前状态）
const openWin = (payload: { userkey: string; username?: string; onSubmitted?: () => void }) => {
  form.userkey = payload.userkey;
  username.value = payload.username || '';
  onSubmitted = payload.onSubmitted || null;
  departedCode.value = '';
  form.orgid = '';
  form.eventdate = dic.today();
  form.positionid = '';
  form.changetype = '1';
  form.note = '';
  localOrgPath.value = [];
  treeSelectKey.value++;//重建树选择器（default-expanded-keys 在新实例上生效）
  isOpenWin.value = true;
  loadPositions();
  //预取账号当前所属机构做默认回显（可修改），再取祖先链驱动懒加载树展开
  farm2Request.search('api/localuser/query',
    { page: 1, pageSize: 1, rules: [{ key: 'LOGINNAME', value: payload.userkey, compara: '=' }] },
    ref(false))
    .then((result: DataResult) => {
      const rows = result.data as { ORGID: string }[];
      if (rows.length > 0 && rows[0].ORGID) {
        form.orgid = rows[0].ORGID;
        loadOrgPath();
      }
    }).catch(() => { });
  //预判离职/退休状态，抽屉顶部警示（避免填完提交才被拒）
  farm2Request.submit('api/hremplifecycle/currentstates', RequestTypeEnum.post, ref(false), [payload.userkey])
    .then((response: DataResponse) => {
      const rows = (response.data || []) as { STATUSCODE: string }[];
      const code = rows.length === 0 ? '' : rows[0].STATUSCODE;
      departedCode.value = code === '3' || code === '4' ? code : '';
    }).catch(() => { });
}

/**
 * 提交（入职办理）
 */
const submitData = async () => {
  farm2Request.submit('api/hremplifecycle/onboard', RequestTypeEnum.post, isLoading, form).then(() => {
    notice.bySuccess("入职办理成功!");
    isOpenWin.value = false;
    onSubmitted?.();
  }).catch((msg: string) => {
    notice.byError(msg);
  });
}

/**
 * 校验表单，准备提交
 */
const onSubmitForm = async (func: () => void) => {
  await ruleFormRef.value.validate((valid: boolean) => { if (valid) { func() } });
}
//------------------------------------------------------------------------------------
defineExpose({ openWin });
</script>
<style scoped>
.lc-ident {
  margin: -8px 0 14px 2px;
  font-size: 13px;
  color: var(--el-text-color-regular);
}
.lc-warn {
  margin-bottom: 14px;
}
</style>
