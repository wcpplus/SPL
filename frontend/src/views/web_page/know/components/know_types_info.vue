<template>
  <div v-if="props.types && props.types.length > 0" class="skc_view_types">
    <div class="view_type" style="margin-bottom: 10px;" v-for="type in props.types" :key="type.id">
      <el-icon style="margin-right: 8px;color: #999999;">
        <Memo />
      </el-icon>
      <span v-for="path, index in type.allPath" :key="path.id">
        <a v-if="index == 0" @click="gotoTypePage(path.id!)">{{ path.name }}</a>
        <a v-if="index > 0" @click="gotoTypePage(path.id!)"><el-icon>
            <ArrowRight />
          </el-icon>{{ path.name }}</a>
      </span>
    </div>
  </div>
  <!-- 点击分类路径后通过知识库抽屉浏览 -->
  <Type_knows_drawer ref="typeKnowsDrawerRef" />
</template>
<script setup lang="ts">
import type { SkcType } from '@/views/back_console/skc_know/skctype/utils/skctype';
import Type_knows_drawer from '@/views/web_page/know/components/type_knows_drawer.vue';
import { ref } from 'vue';
const typeKnowsDrawerRef = ref();
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

const gotoTypePage = (typeid: string) => {
  // /types 页面已删除，统一通过知识库抽屉浏览分类下知识
  typeKnowsDrawerRef.value.openWin(true, typeid);
}

const props = defineProps({
  types: {
    type: Array as () => SkcType[] | undefined, // 允许 tags 为 undefined
    required: true,
    default: () => [] // 设置默认值为空数组
  }
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
<style scoped>
.skc_view_types {
  display: flex;
  flex-wrap: wrap;
  font-size: 12px;
  padding: 20px;
  padding-top: 0px;
  padding-bottom: 0px;

  .view_type {
    margin-right: 20px;
    display: flex;
    align-items: center;
    background-color: var(--el-color-primary-light-9);
    padding: 4px;
    border-radius: 11px;
    padding-left: 10px;
    padding-right: 10px;

    a {
      color: var(--el-color-primary);
      font-weight: 500;
      text-decoration: none;
      cursor: pointer;
    }

    a:hover {
      color: var(--el-color-primary);
      font-weight: 500;
      text-decoration: none;
      transition: #999999;
    }
  }

  /* 样式可以根据需要添加 */
  a {
    color: var(--el-color-primary);
    font-weight: 500;
    text-decoration: none;
    transition: #999999;
  }

  a:hover {
    color: var(--bs-primary-text-emphasis);
    font-weight: 500;
    text-decoration: none;
    transition: #999999;
  }
}
</style>
