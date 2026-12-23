<template>
  <div class="skc-search-box">
    <div class="skc-node" v-if="props.searchHandle">
      <div class="skc-title">时间：</div>
      <div>
        <el-select v-model="dateForm.time" style="width: 120px;" size="small">
          <el-option label="不限制" value="NONE" />
          <el-option label="24小时内" value="24H" />
          <el-option label="一周内" value="1W" />
          <el-option label="一月内" value="1M" />
          <el-option label="自定义" value="SETTING" />
        </el-select>
      </div>
      <el-date-picker v-if="dateForm.time == 'SETTING'" v-model="dateForm.dateRange" type="daterange" unlink-panels
        range-separator="至" style="margin-left: 20px;" start-placeholder="开始时间" end-placeholder="结束时间" size="small" />
    </div>
    <div class="skc-node">
      <div class="skc-title">分类：</div>
      <span v-if="queryForm.types.length <= 0" style=" white-space: nowrap;">不限制</span>
      <div>
        <el-tag style="margin-bottom: 4px;margin-right: 8px;" v-for="type in queryForm.types" :key="type.id" closable
          type="primary" @close="delType(type.id)">
          {{ type.name }}
        </el-tag>
      </div>
      <div style="margin-left: 4px;">
        <el-button type="warning" icon="Plus" size="small" @click="chooseTypeRef.openWin(true)" circle />
        <el-button v-show="false" v-if="queryForm.types.length > 0" type="danger" @click="queryForm.types.length = 0"
          icon="Delete" size="small" circle />
      </div>
    </div>
    <div class="skc-node">
      <div class="skc-title">标签：</div>
      <span v-if="queryForm.tags.length <= 0" style=" white-space: nowrap;">不限制</span>
      <div>
        <el-tag style="margin-bottom: 4px;margin-right: 8px;" v-for="tag in queryForm.tags" :key="tag.key" closable
          type="primary" @close="delTag(tag.key)">
          {{ tag.title }}
        </el-tag>
      </div>
      <div style="margin-left: 4px;">
        <el-button type="warning" icon="Plus" size="small" @click="openTagChoose" circle />
        <el-button v-show="false" v-if="queryForm.tags.length > 0" type="danger" @click="queryForm.tags.length = 0"
          icon="Delete" size="small" circle />
      </div>
    </div>
    <div class="skc-node" v-if="props.searchHandle" style="margin-top: 4px;">
      <div class="skc-title" style="padding-top: 5px;">精度：</div>
      <el-radio-group v-model="queryForm.accurate">
        <el-radio value="1">宽松</el-radio>
        <el-radio value="2">精确</el-radio>
      </el-radio-group>
    </div>
    <div class="skc-node">
      <el-button v-if="props.searchHandle" size="small" icon="Search" type="success" @click="doSearch">执行查询</el-button>
      <el-button v-if="props.closeHandle" size="small" type="info" @click="props.closeHandle()">关闭</el-button>
      <el-button v-if="isLogin && props.searchHandle" size="small" style="  margin-left: auto;" icon="FolderAdd"
        type="success" @click="() => { farmRoutUtils.gotoPage('/searchview/creat') }" circle title="创建视图"></el-button>
    </div>
  </div>
  <Choose_read_type ref="chooseTypeRef" :choose-handle="chooseType"></Choose_read_type>
  <Tag_form :know-tags="[]" :know-types="[]" :is-show-form="false" :open-win-choose-handle="chooseTag"
    ref="chooseTagRef"></Tag_form>
</template>
<script setup lang="ts">
import farmTimeUtils from '@/hook/farmTimeUtils';
import type { TypeInfoMin } from '@/types/knows/TypeInfoMin';
import type { TagInfoMin } from '@/types/knows/TagInfoMin';
import { computed, onMounted, reactive, ref } from 'vue';
import Choose_read_type from './choose_read_type.vue';
import notice from '@/components/msg/FarmNotice';
import Tag_form from '../../know/components/tag_form.vue';
import type { SkcTag } from '@/types/knows/SkcTag';
import type { QueryNode } from '../types/QueryNode';
import farmRoutUtils from '@/hook/farmRoutUtils';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import farmConfig from '@/hook/farmConfig';
const userInfo = useUserInfoStore();
const isLogin = computed(() => {
  return userInfo.isLogin;
});
const chooseTypeRef = ref();
const chooseTagRef = ref();
const props = defineProps({
  model: {
    type: String,
    required: false,
  },
  closeHandle: {
    type: Function,
    required: false,
  },
  searchHandle: {
    type: Function,
    required: false,
  },
});
const dateForm = reactive({
  time: 'NONE',//时间类型
  dateRange: [] as Array<Date>,//时间范围
});
const queryForm = reactive({
  accurate: '1',//检索精度：1 宽松（OR），2 精确（短语）；默认宽松
  types: [] as Array<TypeInfoMin>,//分类信息
  tags: [] as Array<TagInfoMin>,//分类信息
  dateStart: '',//开始时间
  dateEnd: '',//结束时间
});

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const openTagChoose = () => {
  chooseTagRef.value.loadTypeTags(queryForm.types.map(node => node.id));
  chooseTagRef.value.openWin(true)
}


const chooseType = (type: TypeInfoMin) => {
  if (!queryForm.types.map(node => node.id).includes(type.id)) {
    queryForm.types.push(type);
  } else {
    notice.byInfo('请勿重复选中分类');
  }
}

const chooseTag = (tags: Array<SkcTag>) => {
  for (const tag of tags) {
    if (!queryForm.tags.map(node => node.key).includes(tag.tagkey!)) {
      queryForm.tags.push({ key: tag.tagkey!, title: tag.name! });
    }
  }
}

const delType = (id: string) => {
  const index = queryForm.types.findIndex(t => t.id === id); // 假设 SkcTag 有一个唯一的 id 属性
  if (index !== -1) {
    queryForm.types.splice(index, 1); // 移除一个元素
  }
}

const delTag = (key: string) => {
  const index = queryForm.tags.findIndex(t => t.key === key); // 假设 SkcTag 有一个唯一的 id 属性
  if (index !== -1) {
    queryForm.tags.splice(index, 1); // 移除一个元素
  }
}

/**
 * 供父组件（点击右侧聚合标签）程序化添加一个标签条件，按 key 去重。
 * 返回是否真正新增（已存在时返回 false，调用方可据此决定是否重复触发检索）。
 */
const addTag = (key: string, title: string): boolean => {
  if (!key || queryForm.tags.map(node => node.key).includes(key)) {
    return false;
  }
  queryForm.tags.push({ key, title });
  return true;
}

/** 供父组件（点击右侧聚合分类）程序化添加一个分类条件，按 id 去重。 */
const addType = (id: string, name: string): boolean => {
  if (!id || queryForm.types.map(node => node.id).includes(id)) {
    return false;
  }
  queryForm.types.push({ id, name });
  return true;
}

/** 清空高级检索面板内的全部条件（标签/分类/时间/精度），供父组件"清空条件"时调用。 */
const reset = () => {
  queryForm.tags.splice(0, queryForm.tags.length);
  queryForm.types.splice(0, queryForm.types.length);
  queryForm.dateStart = '';
  queryForm.dateEnd = '';
  queryForm.accurate = '1';
  dateForm.time = 'NONE';
  dateForm.dateRange = [];
}
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

const doSearch = () => {
  if (props.searchHandle) {
    props.searchHandle();
  }
}

const formatQueryLimit = () => {
  const backQuery = new Array<QueryNode>();
  formatDate();
  if (queryForm.dateStart || queryForm.dateEnd) {
    backQuery.push({ model: 'DATE', val: [queryForm.dateStart, queryForm.dateEnd] });
  }
  if (queryForm.types.length > 0) {
    backQuery.push({ model: 'TYPES', val: queryForm.types.map(node => node.id) });
  }
  if (queryForm.tags.length > 0) {
    backQuery.push({ model: 'TAGS', val: queryForm.tags.map(node => node.key) });
  }
  if (queryForm.accurate) {
    backQuery.push({ model: 'ACCURATE', val: [queryForm.accurate] });
  }
  //console.log(backQuery);
  return backQuery;
}

const formatDate = () => {
  if (dateForm.time == 'SETTING') {
    if (dateForm.dateRange && dateForm.dateRange.length == 2) {
      queryForm.dateStart = farmTimeUtils.dateTo8DigitString(new Date(dateForm.dateRange[0]));
      queryForm.dateEnd = farmTimeUtils.dateTo8DigitString(new Date(dateForm.dateRange[1]));
    }
  }
  if (dateForm.time == '24H') {
    queryForm.dateStart = farmTimeUtils.dateTo8DigitString(farmTimeUtils.lastDateByHour(24));
    queryForm.dateEnd = '';
  }
  if (dateForm.time == '1W') {
    queryForm.dateStart = farmTimeUtils.dateTo8DigitString(farmTimeUtils.lastDateByDay(7));
    queryForm.dateEnd = '';
  }
  if (dateForm.time == '1M') {
    queryForm.dateStart = farmTimeUtils.dateTo8DigitString(farmTimeUtils.lastDateByMonth(1));
    queryForm.dateEnd = '';
  }
  if (dateForm.time == 'NONE') {
    queryForm.dateStart = '';
    queryForm.dateEnd = '';
  }
}
const getQueryLimit = () => {
  return formatQueryLimit();
}
const getViewLimit = () => {
  return { types: queryForm.types, tags: queryForm.tags };
}
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
onMounted(() => {
  farmConfig.loadPara('farm2.config.lucene.search.accurate', (val) => {
    // 旧三档（0自动/1宽松/2精确）收敛为两档：只有 "2" 是精确，其余一律宽松(1)
    const v = (val as string) || '1';
    queryForm.accurate = v === '2' ? '2' : '1';
  })
});
defineExpose({
  getQueryLimit, getViewLimit, addTag, addType, reset
});
</script>
<style scoped>
/* 样式可以根据需要添加 */
.skc-search-box {
  background-color: var(--el-color-success-light-9);
  align-items: center;
  color: #999999;
  padding: 10px;
  border-radius: 10px;
  font-size: 14px;
  padding-left: 20px;

  .skc-node {
    margin-right: 20px;
    margin-top: 10px;
    display: flex;

    .skc-title {
      margin-right: 20px;
      min-width: 50px;
    }
  }
}
</style>
