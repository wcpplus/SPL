<template>
  <div class="sub-grid">
    <div class="sub-card" v-for="item in props.data" :key="item.typeId">
      <!-- 卡片标题行 -->
      <div class="sub-card__header">
        <div class="sub-card__title-wrap">
          <span class="sub-card__name">{{ item.name }}</span>
          <span class="sub-card__badge" v-if="item.knowNum">{{ item.knowNum }}</span>
        </div>
        <span class="sub-card__enter" @click="props.typeClickHandle(item.typeId!)">
          进入 <el-icon style="vertical-align:-2px">
            <ArrowRight />
          </el-icon>
        </span>
      </div>
      <!-- 知识列表 -->
      <div class="sub-card__list">
        <div class="sub-card__item" v-for="(node, index) in item.knows" :key="index"
          @click="props.knowClickHandle(node.knowId)">
          <span class="sub-card__dot"></span>
          <span class="sub-card__item-text">{{ node.title }}</span>
        </div>
        <!-- 空态：直接知识数>0 但索引条目为空=索引尚未同步，给刷新入口；直接知识数=0=知识在子分类，引导点「进入」 -->
        <div v-if="!item.knows || item.knows.length === 0" class="sub-card__empty">
          <span v-if="(item.directKnowNum || 0) > 0" class="sub-card__empty--link" @click="emit('retry')">
            <el-icon><Refresh /></el-icon>
            暂未加载到知识，点此刷新重试
          </span>
          <span v-else class="sub-card__empty--text">
            本分类暂无直接知识，可点「进入」查看子分类
          </span>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import type { SkcTypeInfo } from '@/types/knows/SkcTypeInfo';
import type { PropType } from 'vue';
import { ArrowRight, Refresh } from '@element-plus/icons-vue';

const props = defineProps({
  data: {
    type: Array as PropType<SkcTypeInfo[]>,
    required: true
  },
  knowClickHandle: {
    type: Function as PropType<(knowid: string) => void>,
    required: true
  },
  typeClickHandle: {
    type: Function as PropType<(typeid: string) => void>,
    required: true
  }
});
// 空态"点此刷新重试"：交由父组件执行整体刷新（与抽屉标题栏刷新按钮同动作）
const emit = defineEmits(['retry']);
</script>

<style scoped>
.sub-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));
  gap: 16px;
}

/* 卡片本体 */
.sub-card {
  background: #fff;
  border-radius: 8px;
  overflow: hidden;
  border: 1px solid rgba(0, 0, 0, 0.1);
  box-shadow: 0 2px 12px rgba(0, 0, 0, 0.06);
  transition: box-shadow 0.25s, transform 0.25s;
}

.sub-card:hover {
  box-shadow: 0 8px 28px rgba(67, 121, 198, 0.14);
  transform: translateY(-2px);
}

/* 卡片标题 */
.sub-card__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 14px 16px 12px;
  background: linear-gradient(135deg, #edf2fb, #edf2fb);
  border-bottom: 1px solid rgba(67, 121, 198, 0.08);
}

.sub-card__title-wrap {
  display: flex;
  align-items: center;
  gap: 8px;
  flex: 1;
  overflow: hidden;
}

.sub-card__icon {
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 8px;
  color: #999999;
  font-size: 14px;
  flex-shrink: 0;
}

.sub-card__name {
  font-size: 14px;
  font-weight: 700;
  color: #1a2340;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sub-card__badge {
  font-size: 11px;
  color: #fff;
  background: var(--el-color-danger);
  border-radius: 10px;
  padding: 0 6px;
  line-height: 18px;
  flex-shrink: 0;
  font-weight: 600;
}

.sub-card__enter {
  font-size: 12px;
  color: var(--el-skc-theme-h-color);
  cursor: pointer;
  white-space: nowrap;
  padding: 3px 8px;
  border-radius: 20px;
  display: flex;
  align-items: center;
  gap: 2px;
  flex-shrink: 0;
  margin-left: 8px;
}

.sub-card__enter:hover {
  color: var(--el-skc-theme-h-color);
  opacity: 0.8;
}

/* 知识列表区 */
.sub-card__list {
  padding: 10px 14px 14px;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.sub-card__item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 6px 8px;
  border-radius: 8px;
  cursor: pointer;
  transition: background 0.18s;
}

.sub-card__item:hover {
  background: rgba(67, 121, 198, 0.06);
}

.sub-card__item:hover .sub-card__item-text {
  color: var(--el-skc-theme-h-color);
}

.sub-card__dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--el-skc-theme-color);
  opacity: 0.5;
  flex-shrink: 0;
  transition: opacity 0.18s;
}

.sub-card__item:hover .sub-card__dot {
  opacity: 1;
}

.sub-card__item-text {
  font-size: 13px;
  color: #4d5a73;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  flex: 1;
  transition: color 0.18s;
}

/* 空态提示（索引未同步 / 知识在子分类） */
.sub-card__empty {
  padding: 4px 8px 6px;
}

.sub-card__empty--text {
  font-size: 12px;
  color: #9aa3b3;
  line-height: 1.6;
}

.sub-card__empty--link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--el-skc-theme-h-color);
  cursor: pointer;
  line-height: 1.6;

  .el-icon {
    font-size: 13px;
  }
}

.sub-card__empty--link:hover {
  opacity: 0.75;
}

/* 响应式 */
@media (max-width: 768px) {
  .sub-grid {
    grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));
    gap: 12px;
  }
}

@media (max-width: 480px) {
  .sub-grid {
    grid-template-columns: 1fr;
  }
}
</style>
