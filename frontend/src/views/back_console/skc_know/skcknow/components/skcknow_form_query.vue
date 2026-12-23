<template>
  <el-drawer class="farm2-query-form" v-model="drawerWin" title="I am the title2" :append-to-body="true"
    :with-header="false" size="300px">
    <div class="title">条件查询</div>
    <el-form :model="rules" label-width="auto" style="max-width: 600px">
      <el-form-item label="标题：">
        <el-input v-model="rules[0].value" />
      </el-form-item>
      <el-form-item label="创建人姓名：">
        <el-input v-model="rules[1].value" />
      </el-form-item>
      <el-form-item label="修改人姓名：">
        <el-input v-model="rules[2].value" />
      </el-form-item>
      <el-form-item label="知识状态：">
        <el-select v-model="rules[3].value" placeholder="" style="width: 240px">
          <el-option key="" label="~请选择~" value="" />
          <el-option key="1" label="可用" value="1" />
          <el-option key="0" label="禁用" value="0" />
          <el-option key="2" label="待审核" value="2" />
          <el-option key="3" label="归档" value="3" />
          <el-option key="4" label="审核拒绝" value="4" />
          <el-option key="9" label="删除" value="9" />
        </el-select>
      </el-form-item>
      <el-form-item label="查询码：">
        <el-input v-model="rules[4].value" />
      </el-form-item>
      <el-form-item label="组织机构名称：">
        <el-input v-model="rules[5].value" placeholder="按创建人所属机构模糊查询" />
      </el-form-item>
      <el-form-item label="创建时间开始：">
        <el-date-picker v-model="rules[6].value" type="datetime" placeholder="选择日期时间"
          value-format="YYYYMMDDHHmmss" style="width: 100%" />
      </el-form-item>
      <el-form-item label="创建时间结束：">
        <el-date-picker v-model="rules[7].value" type="datetime" placeholder="选择日期时间"
          value-format="YYYYMMDDHHmmss" style="width: 100%" />
      </el-form-item>
      <el-form-item label="更新时间开始：">
        <el-date-picker v-model="rules[8].value" type="datetime" placeholder="选择日期时间"
          value-format="YYYYMMDDHHmmss" style="width: 100%" />
      </el-form-item>
      <el-form-item label="更新时间结束：">
        <el-date-picker v-model="rules[9].value" type="datetime" placeholder="选择日期时间"
          value-format="YYYYMMDDHHmmss" style="width: 100%" />
      </el-form-item>
      <el-form-item label="分类数量：">
        <el-select v-model="rules[10].value" placeholder="" style="width: 240px">
          <el-option key="" label="~请选择~" value="" />
          <el-option key="0" label="0" value="0" />
          <el-option key="1" label="1" value="1" />
          <el-option key="2" label="2" value="2" />
          <el-option key="3" label="3" value="3" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" @click="onQuery">查询</el-button>
        <el-button type="info" @click="onClear">清除</el-button>
      </el-form-item>
    </el-form>
  </el-drawer>
</template>
<script setup lang="ts">
import farmFormUtils from '@/hook/farmFormUtils';
import type { DataRule } from '@/types/commons/DataRule';
import type { Emitter, EventType } from 'mitt';
import { inject, onMounted, reactive, ref } from 'vue';
import { PageEvent } from '@/types/commons/PageEvent';
const drawerWin = ref(false);//窗口
const eventBus = inject('eventBus') as Emitter<Record<EventType, unknown>>;
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

/**
 * 将查询条件绑定到表单中
 */
const rules = reactive<DataRule[]>([
  { key: 'TITLE', value: '', compara: 'like' },//0 标题
  { key: 'CUSERNAME', value: '', compara: 'like' },//1 创建人姓名
  { key: 'EUSERNAME', value: '', compara: 'like' },//2 修改人姓名
  { key: 'A.STATE', value: '', compara: '=' },//3 知识状态
  { key: 'SNO', value: '', compara: '=' },//4 查询码
  { key: 'ORGNAME_', value: '', compara: '=' },//5 组织机构名称（后端自定义处理）
  { key: 'CTIME_B', value: '', compara: '=' },//6 创建时间开始（后端自定义处理）
  { key: 'CTIME_E', value: '', compara: '=' },//7 创建时间结束（后端自定义处理）
  { key: 'ETIME_B', value: '', compara: '=' },//8 更新时间开始（后端自定义处理）
  { key: 'ETIME_E', value: '', compara: '=' },//9 更新时间结束（后端自定义处理）
  { key: 'TYPENUM_', value: '', compara: '=' },//10 分类数量
]);

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
/**
 * 打开或关闭高级查询窗口
 * @param isOpen
 */
const drawerIs = (isOpen: boolean) => {
  drawerWin.value = isOpen;
};
/**
 * 调用执行查询-事件
 */
const onQuery = () => {
  eventBus.emit(PageEvent.data_do_query, farmFormUtils.getRules(rules));
}
/**
 * 清除高级查询条件
 */
const onClear = () => {
  farmFormUtils.clearQueryForm(rules)
  onQuery();
}

onMounted(() => {
  //注册方法
  eventBus.on(PageEvent.query_form_open, (data) => {
    drawerIs(data as boolean);//打开高级查询窗口方法
  });
  eventBus.on(PageEvent.query_form_clear, () => {
    onClear();//清空高级查询表单方法
  });
});
</script>
