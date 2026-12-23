<template>
  <el-form-item :label="props.title">
    <span v-if="form.tags.length <= 0" style="color: #aaaaaa;">{{ props.note }}</span>
    <div>
      <el-tag style="margin-bottom: 4px;margin-right: 8px;" v-for="tag in form.tags" :key="tag.key" closable
        type="primary" @close="delTag(tag.key)">
        {{ tag.title }}
      </el-tag>
    </div>
    <div style="width: 80px;margin-left: 10px;">
      <el-button type="warning" icon="Plus" size="small" @click="openTagChoose" circle />
      <el-button v-if="form.tags.length > 0" type="danger" @click="clearTags" icon="Delete" size="small" circle />
    </div>
  </el-form-item>
  <Tag_form :show-query="props.showQuery" :catgory-appmodels="props.catgoryAppmodels"
    :know-tags="[]" :know-types="[]" :is-show-form="false" :open-win-choose-handle="chooseTag" ref="chooseTagRef">
  </Tag_form>
</template>
<script setup lang="ts">
import type { TagInfoMin } from '@/types/knows/TagInfoMin';
import { reactive, ref } from 'vue';
import Tag_form from '../know/components/tag_form.vue';
import type { SkcTag } from '@/types/knows/SkcTag';
const props = defineProps({
  catgoryAppmodels: {
    type: Array<string>, // 突出展示的标签类别类型 参考：SkcCatgoryAppModelEnum
    required: false
  },
  showQuery: {
    type: Boolean, // 是否展示标签查询
    required: false,
    default: true,
  },
  changeHandle: {
    type: Function,
    required: false,
  },
  searchWord: {
    type: String,
    required: false,
  },
  title: {
    type: String,
    required: true,
  },
  note: {
    type: String,
    required: true,
  }
});
const form = reactive({
  tags: [] as Array<TagInfoMin>,//分类信息
});
const chooseTagRef = ref();
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const clearTags = () => {
  form.tags.length = 0;
  if (props.changeHandle) {
    props.changeHandle(form.tags);
  }
}
const openTagChoose = () => {
  if (props.searchWord) {
    chooseTagRef.value.loadSysTags(props.searchWord);
  }
  chooseTagRef.value.openWin(true)
}

const delTag = (key: string) => {
  const index = form.tags.findIndex(t => t.key === key); // 假设 SkcTag 有一个唯一的 id 属性
  if (index !== -1) {
    form.tags.splice(index, 1); // 移除一个元素
  }
  if (props.changeHandle) {
    props.changeHandle(form.tags);
  }
}

const chooseTag = (tags: Array<SkcTag>) => {
  for (const tag of tags) {
    if (!form.tags.map(node => node.key).includes(tag.tagkey!)) {
      form.tags.push({ key: tag.tagkey!, title: tag.name! });
    }
  }
  if (props.changeHandle) {
    props.changeHandle(form.tags);
  }
}
const setTags = (tags: Array<TagInfoMin>) => {
  form.tags.length = 0;
  Object.assign(form.tags, tags);
  if (props.changeHandle) {
    props.changeHandle(form.tags);
  }
}
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
// 暴露方法给父组件
defineExpose({
  setTags,
});
</script>
<style scoped>
/* 样式可以根据需要添加 */
</style>
