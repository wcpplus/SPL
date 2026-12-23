<template>
  <el-drawer class="farm2-query-form" v-model="drawerWin" :append-to-body="true" :with-header="false" size="340px">
    <div class="title">条件查询</div>
    <el-form :model="{}" label-width="auto" style="max-width: 600px">
      <el-form-item label="机构：">
        <el-input :model-value="orgName" readonly placeholder="点击选择机构" @click="orgChooseRef?.openWin(true)">
          <template #append v-if="rules[4].value">
            <el-button icon="Close" @click="clearOrg" />
          </template>
        </el-input>
      </el-form-item>
      <el-form-item label="合同类型：">
        <el-select v-model="ctTypeKeys" multiple collapse-tags placeholder="请选择" clearable style="width: 100%;">
          <el-option v-for="t in ctTypes" :key="t.keyid" :label="t.name" :value="t.keyid" />
        </el-select>
      </el-form-item>
      <el-form-item label="员工状态：">
        <el-select v-model="hrStatusKeys" multiple collapse-tags placeholder="默认 未入职+试用+正式" clearable
          style="width: 100%;">
          <el-option v-for="s in STATUS_OPTIONS" :key="s.value" :label="s.label" :value="s.value" />
        </el-select>
      </el-form-item>
      <el-form-item label="到期日期：">
        <el-date-picker v-model="ctEndRange" type="daterange" value-format="YYYYMMDD" range-separator="至"
          start-placeholder="起" end-placeholder="止" style="width: 100%;" />
      </el-form-item>
      <el-form-item label="解除日期：">
        <el-date-picker v-model="ctTermRange" type="daterange" value-format="YYYYMMDD" range-separator="至"
          start-placeholder="起" end-placeholder="止" style="width: 100%;" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" @click="onQuery">查询</el-button>
        <el-button type="info" @click="onClear">清除</el-button>
      </el-form-item>
    </el-form>
  </el-drawer>
  <Org_choose ref="orgChooseRef" :choosehandle="onOrgChoose" />
</template>
<script setup lang="ts">
import farmFormUtils from '@/hook/farmFormUtils';
import farmClientUtils from '@/hook/farmClientUtils';
import type { DataRule } from '@/types/commons/DataRule';
import { onMounted, reactive, ref } from 'vue';
import { PageEvent } from '@/types/commons/PageEvent';
import { useEventBus } from '@/hook/useEventBus';
import Org_choose from '@/components/datas/org_choose.vue';
import { STATUS_OPTIONS } from '../../utils/empStatusOptions';
import { DICT_CONTRACT_TYPE } from '../utils/hrcontract';

const drawerWin = ref(false);//窗口
const eventBus = useEventBus();//注入页面事件总线
const orgChooseRef = ref();//机构选择器
const orgName = ref('');//机构名（展示）

//合同类型字典项
const ctTypes = reactive<{ keyid: string, name: string }[]>([]);
const ctTypeKeys = ref<string[]>([]);
const hrStatusKeys = ref<string[]>([]);
const ctEndRange = ref<[string, string] | null>(null);
const ctTermRange = ref<[string, string] | null>(null);

/**
 * 查询条件（key 用后端白名单大写 key；区间拆 FROM/TO）
 */
const rules = reactive<DataRule[]>([
  { key: 'CTTYPE', value: '', compara: '=' },//0（多选 join 逗号串）
  { key: 'HR_STATUS', value: '', compara: '=' },//1（多选 join 逗号串）
  { key: 'CTEND_FROM', value: '', compara: '>=' },//2
  { key: 'CTEND_TO', value: '', compara: '<=' },//3
  { key: 'ORGID', value: '', compara: '=' },//4
  { key: 'CTTERMINATE_FROM', value: '', compara: '>=' },//5
  { key: 'CTTERMINATE_TO', value: '', compara: '<=' },//6
]);

const onOrgChoose = (d: { id: string, name: string }) => {
  rules[4].value = d.id;
  orgName.value = d.name;
};
const clearOrg = () => {
  rules[4].value = '';
  orgName.value = '';
};

/**
 * 打开或关闭高级查询窗口
 */
const drawerIs = (isOpen: boolean) => {
  drawerWin.value = isOpen;
};

/**
 * 调用执行查询-事件
 */
const onQuery = () => {
  rules[0].value = ctTypeKeys.value.join(',');
  rules[1].value = hrStatusKeys.value.join(',');
  rules[2].value = ctEndRange.value ? ctEndRange.value[0] : '';
  rules[3].value = ctEndRange.value ? ctEndRange.value[1] : '';
  rules[5].value = ctTermRange.value ? ctTermRange.value[0] : '';
  rules[6].value = ctTermRange.value ? ctTermRange.value[1] : '';
  eventBus?.emit(PageEvent.data_do_query, farmFormUtils.getRules(rules));
}

/**
 * 清除高级查询条件
 */
const onClear = () => {
  farmFormUtils.clearQueryForm(rules);
  ctTypeKeys.value = [];
  hrStatusKeys.value = [];
  ctEndRange.value = null;
  ctTermRange.value = null;
  clearOrg();
  onQuery();
}

onMounted(() => {
  //注册方法
  eventBus?.on(PageEvent.query_form_open, (data) => {
    drawerIs(data as boolean);//打开高级查询窗口方法
  });
  eventBus?.on(PageEvent.query_form_clear, () => {
    onClear();//清空高级查询表单方法
  });
  //合同类型字典项（无权限注解接口）
  farmClientUtils.postList('api/dictype/dicTypes', { id: DICT_CONTRACT_TYPE }, (list: []) => {
    Object.assign(ctTypes, list);
  });
});
</script>
