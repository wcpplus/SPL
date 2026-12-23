<template>
  <el-dialog v-model="isOpen" title="选择事件" width="860px" append-to-body
    style="background-color: var(--el-skc-theme-body-back-c);">
    <el-input v-model="keyword" placeholder="搜索对象 / 动作名称" prefix-icon="Search" clearable
      style="margin-bottom: 10px;" />
    <div v-loading="loading" class="evc-body">
      <!--左栏：分组列表（含可用事件数量）-->
      <div class="evc-groups">
        <div v-for="g in groupList" :key="g.name" class="evc-group"
          :class="{ 'is-active': g.name === currentGroup }"
          @click="currentGroup = g.name">
          <span class="evc-group__name">{{ g.name }}</span>
          <span class="evc-group__count">{{ g.count }}</span>
        </div>
      </div>
      <!--右栏：对象卡片 → 动作（三级点选）-->
      <div class="evc-list">
        <div v-for="obj in filteredObjects" :key="obj.key" class="evc-object">
          <div class="evc-object__head">
            <span class="evc-object__title">{{ obj.title }}</span>
            <span class="evc-object__key">{{ obj.key }}</span>
          </div>
          <div class="evc-actions">
            <el-button v-for="a in visibleActions(obj)" :key="a.key" size="small"
              class="evc-action" @click="choose(obj, a)">
              {{ a.title }}
              <span class="evc-action__key">{{ a.key }}</span>
            </el-button>
          </div>
        </div>
        <el-empty v-if="!loading && filteredObjects.length === 0" :description="'没有匹配的事件'"
          :image-size="60" />
      </div>
    </div>
  </el-dialog>
</template>
<script lang="ts">
export interface EventChooseParam {
  key: string;
  title: string;
  type: string;
}
export interface EventChooseResult {
  object: string;
  objectTitle: string;
  action: string;
  actionTitle: string;
  params: EventChooseParam[];
}
</script>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//事件选择器（流程事件触发节点）：分组 → 对象 → 动作 三级点选。
//数据源：POST api/eventlog/cascade（已过滤退役对象/瞬态事件）；
//前端额外排除 FLOW_INSTANCE 生命周期事件（手动触发语义混乱、可能重复通知）。
import { computed, ref } from 'vue';
import farmClientUtils from '@/hook/farmClientUtils';

interface ParamMeta { key: string; title: string; type: string }
interface ActionMeta { title: string; key: string; params: ParamMeta[] }
interface CascadeObject { key: string; title: string; actions: ActionMeta[] }
interface CascadeGroup { group: string; title: string; objects: CascadeObject[] }

const props = defineProps({
  /**选中回调：EventChooseResult */
  choosehandle: { type: Function, required: true },
});

const isOpen = ref(false);
const loading = ref(false);
const keyword = ref('');
const currentGroup = ref('');
const cascade = ref<CascadeGroup[]>([]);

/**动作是否在排除清单（FLOW_INSTANCE 生命周期事件） */
const isExcludedAction = (obj: CascadeObject, a: ActionMeta) =>
  obj.key === 'FLOW_INSTANCE'
    && (a.key === 'WAIT_USER' || a.key === 'FINISH' || a.key === 'STOP' || a.key === 'ABORT');

/**对象在排除过滤后仍可选的动作 */
const visibleActions = (obj: CascadeObject): ActionMeta[] => {
  const kw = keyword.value.trim().toLowerCase();
  return obj.actions.filter(a => !isExcludedAction(obj, a)
    && (!kw || a.title.toLowerCase().includes(kw) || a.key.toLowerCase().includes(kw)));
};

/**左栏分组（名+可选动作数；空分组隐藏） */
const groupList = computed(() => {
  const list: { name: string; count: number }[] = [];
  for (const g of cascade.value) {
    let count = 0;
    for (const obj of g.objects) {
      count += visibleActions(obj).length;
    }
    if (count > 0) {
      list.push({ name: g.title || g.group, count });
    }
  }
  return list;
});

/**当前分组下有可选动作的对象（对象名也参与关键字过滤） */
const filteredObjects = computed(() => {
  const group = cascade.value.find(g => (g.title || g.group) === currentGroup.value);
  if (!group) {
    return [];
  }
  const kw = keyword.value.trim().toLowerCase();
  return group.objects.filter(obj => visibleActions(obj).length > 0
    && (!kw || obj.title.toLowerCase().includes(kw) || obj.key.toLowerCase().includes(kw)
      || obj.actions.some(a => a.title.toLowerCase().includes(kw))));
});

const openWin = (flag: boolean) => {
  isOpen.value = flag;
  if (flag) {
    keyword.value = '';
    loadCascade();
  }
};

const loadCascade = () => {
  loading.value = true;
  farmClientUtils.postObject('api/eventlog/cascade', {}, (list: object) => {
    cascade.value = (list as CascadeGroup[]) || [];
    if (!groupList.value.some(g => g.name === currentGroup.value)) {
      currentGroup.value = groupList.value[0]?.name || '';
    }
  }, loading);
};

const choose = (obj: CascadeObject, a: ActionMeta) => {
  props.choosehandle({
    object: obj.key, objectTitle: obj.title,
    action: a.key, actionTitle: a.title, params: a.params || [],
  } as EventChooseResult);
  isOpen.value = false;
};

defineExpose({ openWin });
</script>
<style scoped>
.evc-body {
  display: flex;
  gap: 10px;
  min-height: 380px;
  max-height: 60vh;
}

/*左栏分组*/
.evc-groups {
  width: 170px;
  flex-shrink: 0;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 4px;
  padding: 6px;
  overflow-y: auto;
  background: var(--el-fill-color-blank);
}
.evc-group {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 7px 10px;
  border-radius: 4px;
  cursor: pointer;
  font-size: 13px;
}
.evc-group:hover {
  background: var(--el-fill-color-light);
}
.evc-group.is-active {
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  font-weight: 600;
}
.evc-group__count {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

/*右栏对象卡片*/
.evc-list {
  flex: 1;
  min-width: 0;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding-right: 2px;
}
.evc-object {
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  padding: 10px 12px;
  background: var(--el-fill-color-blank);
}
.evc-object__head {
  display: flex;
  align-items: baseline;
  gap: 10px;
  margin-bottom: 8px;
}
.evc-object__title {
  font-size: 14px;
  font-weight: 600;
}
.evc-object__key {
  font-size: 11px;
  color: var(--el-text-color-secondary);
  font-family: ui-monospace, Consolas, monospace;
}
.evc-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.evc-action {
  margin: 0;
}
.evc-action__key {
  margin-left: 6px;
  font-size: 10px;
  opacity: .65;
  font-family: ui-monospace, Consolas, monospace;
}
</style>
