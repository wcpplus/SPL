<template>
  <el-dialog v-model="isOpen" title="选择业务动作" width="860px" append-to-body
    style="background-color: var(--el-skc-theme-body-back-c);">
    <el-input v-model="keyword" placeholder="搜索动作名称 / 标识 / 描述" prefix-icon="Search" clearable
      style="margin-bottom: 10px;" />
    <div v-loading="loading" class="bac-body">
      <!--左栏：分组列表（含数量）-->
      <div class="bac-groups">
        <div v-for="g in groupList" :key="g.name" class="bac-group"
          :class="{ 'is-active': g.name === currentGroup }"
          @click="currentGroup = g.name">
          <span class="bac-group__name">{{ g.name }}</span>
          <span class="bac-group__count">{{ g.count }}</span>
        </div>
      </div>
      <!--右栏：动作卡片（名称/标识/描述/参数明细）-->
      <div class="bac-list">
        <div v-for="a in filteredActions" :key="a.actionKey" class="bac-card"
          @click="choose(a)">
            <div class="bac-card__head">
              <span class="bac-card__title">{{ a.title }}</span>
              <span class="bac-card__key">{{ a.actionKey }}</span>
            </div>
            <div class="bac-card__desc">{{ a.description || '（无描述）' }}</div>
            <div v-if="a.params.length" class="bac-card__params">
              <span class="bac-card__params-label">参数：</span>
              <span v-for="p in a.params" :key="p.name" class="bac-card__param">
                {{ p.name }}<el-icon v-if="p.required" class="bac-param-star"><StarFilled /></el-icon>
                <template v-if="p.note">（{{ p.note }}）</template>
              </span>
            </div>
          </div>
        <el-empty v-if="!loading && filteredActions.length === 0" :description="'没有匹配的业务动作'"
          :image-size="60" />
      </div>
    </div>
  </el-dialog>
</template>
<script lang="ts">
export interface BizActionMeta {
  actionKey: string;
  title: string;
  group: string;
  description: string;
  /**动态字段 schema（非空=支持动态字段映射） */
  dynamicSchema?: string;
  params: { name: string; required: boolean; vtype: string; note: string; multiType?: string }[];
  outputs: { name: string; vtype: string; note: string }[];
}
</script>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//业务动作选择器（通用）：左分组 + 右动作卡片（名称/描述/参数说明）+ 关键字搜索。
//数据源：GET api/flownode/bizactions（FlowBizActionHandler SPI 全量清单，扁平返回，分组前端聚合）。
import { computed, ref } from 'vue';
import { StarFilled } from '@element-plus/icons-vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';

const props = defineProps({
  /**选中回调：BizActionMeta */
  choosehandle: { type: Function, required: true },
});

const isOpen = ref(false);
const loading = ref(false);
const keyword = ref('');
const currentGroup = ref('全部');
const actions = ref<BizActionMeta[]>([]);

/**分组及数量（全部 + 各分组按名排序） */
const groupList = computed(() => {
  const counts = new Map<string, number>();
  for (const a of actions.value) {
    const g = a.group || '通用';
    counts.set(g, (counts.get(g) || 0) + 1);
  }
  const list = [...counts.entries()]
    .sort((x, y) => x[0].localeCompare(y[0], 'zh'))
    .map(([name, count]) => ({ name, count }));
  return [{ name: '全部', count: actions.value.length }, ...list];
});

/**当前分组 + 关键字双重过滤 */
const filteredActions = computed(() => {
  const kw = keyword.value.trim().toLowerCase();
  return actions.value.filter((a) => {
    if (currentGroup.value !== '全部' && (a.group || '通用') !== currentGroup.value) {
      return false;
    }
    if (!kw) return true;
    return a.title.toLowerCase().includes(kw)
      || a.actionKey.toLowerCase().includes(kw)
      || (a.description || '').toLowerCase().includes(kw);
  });
});

const openWin = (flag: boolean) => {
  isOpen.value = flag;
  if (flag) {
    keyword.value = '';
    currentGroup.value = '全部';
    loadActions();
  }
};

const loadActions = () => {
  loading.value = true;
  farm2Request.submit('api/flownode/bizactions', RequestTypeEnum.get, null, undefined)
    .then((response) => {
      const list = (response.data as BizActionMeta[]) || [];
      //按 HR 业务固定顺序排序（建号→入职→转正→调岗→档案→离职→退休）；
      //未列入的动作排其后（按 actionKey），保证顺序不随后端注册顺序漂移
      actions.value = [...list].sort((a, b) => {
        const oa = ACTION_ORDER[a.actionKey] ?? Number.MAX_SAFE_INTEGER;
        const ob = ACTION_ORDER[b.actionKey] ?? Number.MAX_SAFE_INTEGER;
        return oa === ob ? a.actionKey.localeCompare(b.actionKey) : oa - ob;
      });
    })
    .catch((msg: string) => notice.byError(msg))
    .finally(() => { loading.value = false; });
};

/**HR 动作展示顺序（分组后组内生效；建号在入职链最前） */
const ACTION_ORDER: Record<string, number> = {
  HR_USER_CREATE: 0,
  HR_ONBOARD: 1,
  HR_REGULARIZE: 2,
  HR_TRANSFER: 3,
  HR_PROFILE_SAVE: 4,
  HR_LEAVE: 5,
  HR_RETIRE: 6,
};

const choose = (action: BizActionMeta) => {
  props.choosehandle(action);
  isOpen.value = false;
};

defineExpose({ openWin });
</script>
<style scoped>
.bac-body {
  display: flex;
  gap: 10px;
  min-height: 380px;
  max-height: 60vh;
}

/*左栏分组*/
.bac-groups {
  width: 170px;
  flex-shrink: 0;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 4px;
  padding: 6px;
  overflow-y: auto;
  background: var(--el-fill-color-blank);
}
.bac-group {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 7px 10px;
  border-radius: 4px;
  cursor: pointer;
  font-size: 13px;
}
.bac-group:hover {
  background: var(--el-fill-color-light);
}
.bac-group.is-active {
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  font-weight: 600;
}
.bac-group__count {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

/*右栏动作卡片*/
.bac-list {
  flex: 1;
  min-width: 0;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding-right: 2px;
}
.bac-card {
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  padding: 10px 12px;
  cursor: pointer;
  background: var(--el-fill-color-blank);
  transition: border-color .15s, box-shadow .15s;
}
.bac-card:hover {
  border-color: var(--el-color-primary);
  box-shadow: 0 2px 8px color-mix(in srgb, var(--el-color-primary) 15%, transparent);
}
.bac-card__head {
  display: flex;
  align-items: baseline;
  gap: 10px;
  margin-bottom: 4px;
}
.bac-card__title {
  font-size: 14px;
  font-weight: 600;
}
.bac-card__key {
  font-size: 11px;
  color: var(--el-text-color-secondary);
  font-family: ui-monospace, Consolas, monospace;
}
.bac-card__desc {
  font-size: 12px;
  color: var(--el-text-color-regular);
  line-height: 1.5;
}
.bac-card__params {
  margin-top: 6px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  line-height: 1.6;
}
.bac-card__params-label {
  font-weight: 600;
}
.bac-card__param {
  margin-right: 12px;
}
.bac-param-star {
  color: var(--el-color-danger);
  font-size: 10px;
  vertical-align: middle;
}
</style>
