<template>
  <!-- 分类知识标签云：标签为该分类下全部知识实际使用的标签（非分类绑定标签），点击即按标签过滤知识列表 -->
  <div class="tag-bar" v-if="tags.length > 0">
    <span class="tag-bar__label">
      标签
    </span>
    <div class="tag-chips">
      <span class="tag-chip" :class="{ active: !modelValue }" @click="emit('update:modelValue', '')">
        全部
      </span>
      <span v-for="tag in tags" :key="tag.tagkey" class="tag-chip"
        :class="{ active: modelValue === tag.tagkey }" :title="tag.name"
        @click="onTagClick(tag)">
        <span class="tag-chip__name">{{ tag.name }}</span>
        <span class="tag-chip__num">{{ tag.knowNum }}</span>
      </span>
    </div>
  </div>
</template>

<script setup lang="ts">
import type { SkcTag } from '@/types/knows/SkcTag';

/**
 * 分类知识标签条（标签云）。
 * 视觉风格与 types_paras_form.vue 的 filter-bar 保持一致（同款渐变底/圆角/选中态）。
 * 单选语义：选中某个标签即按它过滤；再次点击同一标签或点"全部"取消过滤。
 * 标签数据由父组件通过 /api/wtype/knowTags 加载（分类下全部知识实际使用的标签，含知识数）。
 */
const props = defineProps({
  // 标签列表（knowNum 为该标签在当前分类下的知识数）
  tags: {
    type: Array<SkcTag>,
    required: true,
  },
  // 当前选中的标签 key，'' 表示未过滤（"全部"）
  modelValue: {
    type: String,
    required: false,
    default: '',
  },
});

const emit = defineEmits<{
  (e: 'update:modelValue', tagkey: string): void;
}>();

// 点击标签：已选中则取消（回到"全部"），否则选中
const onTagClick = (tag: SkcTag) => {
  if (!tag.tagkey) {
    return;
  }
  emit('update:modelValue', props.modelValue === tag.tagkey ? '' : tag.tagkey);
};
</script>

<style scoped>
/* 容器风格对齐 types_paras_form.vue 的 .filter-bar */
.tag-bar {
  display: flex;
  align-items: flex-start;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 12px;
  padding: 10px 14px;
  background: linear-gradient(to right, #f8fafd, #f3f7fe);
  border-radius: 12px;
  border: 1px solid rgba(67, 121, 198, 0.08);
}

.tag-bar__label {
  display: inline-flex;
  align-items: center;
  font-size: 12px;
  color: #9aa3b3;
  white-space: nowrap;
  font-weight: 500;
  line-height: 24px;
}

.tag-bar__icon {
  margin-right: 4px;
}

.tag-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  flex: 1;
}

/* 标签 chip：pill 外形，未选中态取 sort-tab 的底色，选中态取 sort-tab.active 的白底+主题色 */
.tag-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  padding: 3px 12px;
  border-radius: 999px;
  cursor: pointer;
  color: #6b7691;
  background: rgba(67, 121, 198, 0.08);
  transition: background 0.2s, color 0.2s, box-shadow 0.2s;
  white-space: nowrap;
  font-weight: 500;
  user-select: none;
  max-width: 220px;
}

.tag-chip:hover {
  color: var(--el-skc-theme-h-color);
}

.tag-chip.active {
  background: #fff;
  color: var(--el-skc-theme-h-color);
  box-shadow: 0 1px 4px rgba(67, 121, 198, 0.25);
}

.tag-chip__name {
  overflow: hidden;
  text-overflow: ellipsis;
}

.tag-chip__num {
  font-size: 11px;
  color: #9aa3b3;
  font-weight: 400;
}

.tag-chip.active .tag-chip__num {
  color: var(--el-skc-theme-h-color);
  opacity: 0.75;
}
</style>
