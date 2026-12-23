<template>
  <el-popover class="box-item" placement="top" width="390">
    <div style="overflow: auto;padding: 4px;color:#999999;height: 200px;">
      <el-tabs v-model="config.kmModel" class="demo-tabs" @tab-click="tabHandleClick">
        <el-tab-pane label="手动引用" name="all">
          <div style="max-height: 200px;overflow: auto;padding: 4px;color:#999999;padding-left: 20px;">
            <div style="height: 30px;">
              <el-icon>
                <InfoFilled />
              </el-icon>请手动添加引用内容
              <el-button @click="openSearchKnow" style="float: right;margin-right: 10px;" type="success" size="small"
                icon="Plus" round>知识</el-button>
            </div>
            <!--引用知识列表-->
            <div class="skc_quote_box" v-if="materials.length > 0">
              <div class="skc_node" @click="delQuote(node.id!)" v-for="node, index in materials" :key="index">
                <span v-if="node.model == 'KNOWID'" class="skc_k">知识</span>
                {{ farmHtmlUtils.removeHtmltags(node.title!) }}
              </div>
            </div>
          </div>
        </el-tab-pane>
        <el-tab-pane label="自定义" name="customize">
          <div style="max-height: 130px;overflow: auto;">
            <search_form ref="searchFormRef"></search_form>
          </div>
        </el-tab-pane>
      </el-tabs>
    </div>
    <template #reference>
      <div class="skc-km-ref">
        <!--手动引用提示：手动引用模式下已添加知识/记事本时显示，hover 列出引用项，点击弹出配置-->
        <span v-if="showQuoteChip" class="skc-scope-chip skc-scope-quote" :title="quoteChipTitle">
          <el-icon><Collection /></el-icon>
          <span class="skc-scope-text">{{ quoteChipText }}</span>
        </span>
        <!--范围限定标签：仅在启用知识检索且选定了视图/自定义范围时显示，点击同样弹出配置-->
        <span v-if="showScopeChip" class="skc-scope-chip" :class="scopeChipClass" :title="scopeChipText">
          <el-icon><PriceTag /></el-icon>
          <span class="skc-scope-text">{{ scopeChipText }}</span>
        </span>
        <el-switch v-model="config.kmUsed" width="50"  inline-prompt active-text="限定"
          inactive-text="全部" />
      </div>
    </template>
  </el-popover>
  <!--知识选择组件-->
  <Search_open_win link-func-title="选择知识" :link-func-handle="chooseKnow" ref="knowSearchWinRef"></Search_open_win>
</template>
<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import search_form from '../../search/components/search_form.vue';
import Search_open_win from '../../search/search_box/search_open_win.vue';
import type { AiMaterial } from '@/types/ai/AiMaterial';
import farmHtmlUtils from '@/hook/farmHtmlUtils';
const props = defineProps({
  byKnowLib: {
    type: Boolean,
    required: true,
  },
});
const knowSearchWinRef = ref();
const searchFormRef = ref();
const config = reactive({
  kmUsed: props.byKnowLib,
  kmModel: 'all',
  kmParas: 'none'
});
const form = reactive({
  hasQuote: false
});
const materials = reactive<AiMaterial[]>([]);
// 知识检索范围标签：开关启用且选定了"检索视图/自定义"范围时才显示；
// all(手动引用)模式不显示，因为此时并未对 RAG 召回范围做限定。
const showScopeChip = computed(() => config.kmUsed && config.kmModel !== 'all');
const scopeChipClass = computed(() =>
  config.kmModel === 'customize' ? 'skc-scope-custom' : 'skc-scope-view'
);
const scopeChipText = computed(() => {
  return '自定义范围';
});
// 手动引用提示：all 模式下添加了知识后，在开关旁提示已引用数量；
// 切到自定义时 materials 会被 tabHandleClick 清空，二者互斥不会同时显示。
const showQuoteChip = computed(() =>
  config.kmUsed && config.kmModel === 'all' && materials.length > 0
);
const quoteChipText = computed(() => `已引用 ${materials.length} 项`);
const quoteChipTitle = computed(() =>
  materials
    .map((node) => `知识：${farmHtmlUtils.removeHtmltags(node.title || '')}`)
    .join('\n')
);
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const tabHandleClick = () => {
  config.kmUsed = true;
  if (config.kmModel != 'all') {
    materials.length = 0;
  }
}
const openSearchKnow = () => {
  knowSearchWinRef.value.openWin(true);
}
/**
 * 添加一个知识
 * @param title
 * @param id
 */
const chooseKnow = (title: string, id: string) => {
  delQuote(id);
  materials.push({ model: 'KNOWID', id: id, title: title })
  knowSearchWinRef.value.openWin(false);
  form.hasQuote = true;
  config.kmUsed = true;
}
/**
 * 删除引用
 * @param id
 */
const delQuote = (id: string) => {
  const index = materials.findIndex(item => item.id === id);
  if (index > -1) {
    materials.splice(index, 1); // 使用 splice 删除元素以保持响应性
  }
}
const getParas = () => {
  if (config.kmModel == 'customize') {
    return JSON.stringify(searchFormRef.value.getViewLimit());
  }
  return 'none';
}
const getConfig = () => {
  return {
    kmUsed: config.kmUsed,
    kmModel: config.kmModel,
    kmParas: getParas()
  };
}
const getMaterials = () => {
  if (!form.hasQuote) {
    return [];
  }
  return materials;
}
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
onMounted(() => {
});

defineExpose({ getConfig, getMaterials })
</script>
<style scoped>
/* 样式可以根据需要添加 */
.skc_node {
  white-space: nowrap;
  /* 禁止换行 */
  overflow: hidden;
  /* 超出隐藏 */
  text-overflow: ellipsis;
  /* 添加省略号 */
  font-size: 14px;
  /* 可根据实际调整 */
  color: #666;
  margin-bottom: 8px;


  .skc_k {
    font-weight: 700;
    color: var(--el-color-success);
  }

  .skc_n {
    font-weight: 700;
    color: var(--el-color-info-dark-2);
  }
}

/* 知识检索开关的 reference 容器：范围标签 + 开关右对齐 */
.skc-km-ref {
  float: right;
  display: flex;
  align-items: center;
  gap: 6px;
  margin-right: 4px;
}

/* 范围限定标签：一眼区分"锁定了视图/自定义范围"与"未限定" */
.skc-scope-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  max-width: 150px;
  padding: 2px 8px;
  border-radius: 11px;
  font-size: 12px;
  line-height: 18px;
  cursor: pointer;
  white-space: nowrap;
  user-select: none;

  .el-icon {
    font-size: 13px;
  }

  .skc-scope-text {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
}

.skc-scope-chip:hover {
  opacity: 0.85;
}

.skc-scope-view {
  color: var(--el-color-success);
  background-color: var(--el-color-success-light-9);
}

.skc-scope-custom {
  color: var(--el-color-primary);
  background-color: var(--el-color-primary-light-9);
}

/* 手动引用提示：与范围标签区分，用警示橙表示"已额外附带引用材料" */
.skc-scope-quote {
  color: var(--el-color-warning);
  background-color: var(--el-color-warning-light-9);
}
</style>
