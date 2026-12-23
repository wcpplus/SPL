<template>
  <!--知识库抽屉：内嵌分类知识浏览（type_knows_min），/types 路由页已删除，统一经此抽屉访问-->
  <el-drawer direction="rtl" v-model="winOpenIsRef" :append-to-body="true" :with-header="false" size="90%"
    style="max-width: 900px;background-color: var(--el-farms-win-bg-color); ">
    <div class="know-drawer-header">
      <el-icon style="margin-right: 10px;font-size:36px;font-weight: 700;color: #4379c6;">
        <Platform />
      </el-icon>
      <div style="padding-top: 4px;">
        <span style="font-size: 16px;">知识库</span><br />
        <span style="font-size: 10px;margin-top: 2px;color: #999999;font-weight: 200;margin-left: 2px;">knowledge base
        </span>
      </div>
      <div style="margin-left: auto;flex-shrink: 0;display: flex;align-items: center;gap: 8px;">
        <!--刷新：左树重建（保留展开/选中节点）+ 右侧当前分类数据整体重新拉取，实现在内容组件内-->
        <el-tooltip content="刷新" placement="bottom">
          <el-button link icon="Refresh" @click="refreshKnows"></el-button>
        </el-tooltip>
        <Web_head_tools_creat_know v-if="showCreatKnowRef"></Web_head_tools_creat_know>
      </div>
    </div>
    <!--懒挂载 + 关闭不销毁：首次打开才挂载，之后仅由抽屉隐藏，保留树展开状态与列表数据-->
    <Type_knows_min v-if="hasMountedRef" ref="typeKnowsMinRef" :type-id="typeIdRef"></Type_knows_min>
  </el-drawer>
</template>
<script setup lang="ts">
import { onMounted, ref } from 'vue';
import Type_knows_min from '../type_knows_min.vue';
import { useUserInfoStore } from '@/store/useUserInfoStore.ts';
import Web_head_tools_creat_know from '../../components/web_head_tools_creat_know.vue';
const winOpenIsRef = ref(false);
const hasMountedRef = ref(false);//内容组件是否已挂载（首次打开后置 true，关闭不再销毁）
const typeIdRef = ref('');
const userInfo = useUserInfoStore();
const showCreatKnowRef = ref(false);
const typeKnowsMinRef = ref();
// 标题栏刷新按钮：委托内容组件执行（树重建 + 右侧数据整体重拉）；首次打开前内容未挂载，可选链兜底
const refreshKnows = () => {
  typeKnowsMinRef.value?.refreshAll();
};
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
/**
 * 打开/关闭知识库抽屉
 * @param isOpen 是否打开
 * @param typeid 可选，打开时定位的分类id（不传则显示分类树根）
 */
const openWin = (isOpen: boolean, typeid?: string) => {
  typeIdRef.value = typeid || '';
  if (isOpen) {
    hasMountedRef.value = true;
  }
  winOpenIsRef.value = isOpen;
}
// 暴露方法给父组件
defineExpose({
  openWin,
});
onMounted(() => {
  userInfo.containAppMenu('CREAT_KNOW', (isContain: boolean) => {
    showCreatKnowRef.value = isContain;
  });
});
</script>
<style scoped>
/* 抽屉标题栏：与知识检索抽屉（search_min_box .header）同款风格，落在抽屉灰色底板上 */
.know-drawer-header {
  display: flex;
  align-items: center;
  font-size: 16px;
  font-weight: 700;
  color: #666666;
  margin-top: 0px;
  padding-top: 0px;
  padding-bottom: 20px;
}

.know-drawer-header-icon {
  width: 28px;
  height: 28px;
  margin-right: 10px;
  object-fit: contain;
}
</style>
