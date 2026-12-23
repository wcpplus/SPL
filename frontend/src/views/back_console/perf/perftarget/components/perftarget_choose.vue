<template>
  <el-dialog v-model="isOpenWin" title="选择目标" width="560px" append-to-body
    :close-on-click-modal="false" style="background-color: var(--el-skc-theme-body-back-c);">
    <!--检索区：名称 + 层级 + 标签（树是全量数据，三条件前端 AND 过滤）-->
    <div class="target-filters">
      <el-input v-model="filterText" placeholder="名称" clearable />
      <el-select v-model="filterLevel" placeholder="层级" clearable filterable class="level-select">
        <el-option v-for="(label, key) in TGTLEVEL_MAP" :key="key" :label="label" :value="key">
          <span class="opt-dot" :style="{ backgroundColor: dic.levelColor(key) }" />
          <span>{{ label }}</span>
        </el-option>
      </el-select>
      <el-select v-model="filterTags" placeholder="标签" clearable filterable multiple collapse-tags
        collapse-tags-tooltip class="tag-select">
        <el-option v-for="t in tagOptions" :key="t.TAGKEY" :label="t.NAME" :value="t.TAGKEY">
          <span class="opt-dot" :style="{ backgroundColor: dic.tagColor(t.COLOR) }" />
          <span>{{ t.NAME }}</span>
        </el-option>
      </el-select>
    </div>
    <div class="target-tree-box">
      <el-tree ref="treeRef" :data="treeData" :props="{ label: 'NAME', children: 'children' }"
        node-key="ID" highlight-current :expand-on-click-node="false" :filter-node-method="filterNode"
        default-expand-all v-loading="loadingFlag" class="target-tree" @node-click="nodeClick">
        <template #default="{ data }">
          <!--每节点一张卡片：长名称在卡内折行，边界清晰；卡内只留层级色点+名称
              （企业蓝/部门绿/岗位紫/个人青；虚拟根中性灰）；选中/hover/禁用态走卡片样式-->
          <span class="tgt-node" :class="{ 'is-disabled-node': data.STATE === '0' }"
            :style="cardStyle(data)">
            <span v-if="data.ID !== 'NONE'" class="tgt-dot"
              :style="{ backgroundColor: dic.levelColor(data.TGTLEVEL) }" />
            <span v-else class="tgt-dot tgt-dot-root" />
            <span class="tgt-name" :title="data.STATE === '0' ? '目标已禁用' : ''">{{ data.NAME }}</span>
          </span>
        </template>
      </el-tree>
    </div>
    <el-empty v-if="!loadingFlag && treeData.length === 0" description="暂无目标" />
    <template #footer>
      <el-button @click="isOpenWin = false">取消</el-button>
      <el-button type="primary" :disabled="!selected" @click="confirmClick">确定</el-button>
    </template>
  </el-dialog>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//目标树选择弹窗：/map 一次性全量组树（目标量级数百，放弃懒加载故无回显问题）
//供目标移动（排除自身子树）/对齐选对端（F3）/指标绑定目标（F6）复用
import { computed, nextTick, ref, watch } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import type { DataResult } from '@/types/commons/DataResult';
import dic, { TGTLEVEL_MAP } from '../utils/dictinarys';
import type { PerfTargetMapRow } from '../utils/perftarget';
import type { PerfTtagRow } from '../utils/perfttag';

interface TargetTreeNode extends PerfTargetMapRow {
  children?: TargetTreeNode[];
}

const props = defineProps({
  choosehandle: { type: Function, required: true },
  /**排除的目标ID（移动场景排除自身及其子树） */
  excludeId: { type: String, default: '' },
  /**是否显示虚拟顶点"顶级目标"（ID='NONE'；移动场景可选移到顶层，对齐/绑定场景勿开——顶层不是真实目标） */
  showRoot: { type: Boolean, default: false },
});

const isOpenWin = ref(false);
const loadingFlag = ref(false);
const treeData = ref<TargetTreeNode[]>([]);
const selected = ref<TargetTreeNode | null>(null);
const treeRef = ref();

//---------------- 过滤条件 ----------------
const filterText = ref('');
const filterLevel = ref('');
/**选中的标签标识集合（多选取交集语义=命中任一） */
const filterTags = ref<string[]>([]);
const tagOptions = ref<PerfTtagRow[]>([]);
const filterActive = computed(() =>
  !!filterText.value || !!filterLevel.value || filterTags.value.length > 0);

watch([filterText, filterLevel, filterTags], () => {
  treeRef.value?.filter(filterText.value);
});

/**三条件 AND；父节点自身命中或有命中后代都保留（否则父不匹配会藏掉整支子树）；
 * 虚拟根"顶级目标"仅无过滤条件时可见 */
const filterNode = (value: string, data: TargetTreeNode): boolean => {
  if (data.ID === 'NONE') return !filterActive.value;
  const nameHit = !value || data.NAME.includes(value);
  const levelHit = !filterLevel.value || data.TGTLEVEL === filterLevel.value;
  const tagHit = filterTags.value.length === 0
    || filterTags.value.some((k) => (data.TAGS || '').split(',').includes(k));
  const selfHit = nameHit && levelHit && tagHit;
  if (selfHit) return true;
  return (data.children || []).some((child) => filterNode(value, child));
};

/**扁平行组树（排除 excludeId 子树） */
const buildTree = (rows: PerfTargetMapRow[]): TargetTreeNode[] => {
  const excluded = new Set<string>();
  if (props.excludeId) {
    excluded.add(props.excludeId);
    //收集子孙
    let grew = true;
    while (grew) {
      grew = false;
      for (const row of rows) {
        if (!excluded.has(row.ID) && excluded.has(row.PARENTID)) {
          excluded.add(row.ID);
          grew = true;
        }
      }
    }
  }
  const nodeMap = new Map<string, TargetTreeNode>();
  for (const row of rows) {
    if (!excluded.has(row.ID)) {
      nodeMap.set(row.ID, { ...row });
    }
  }
  const roots: TargetTreeNode[] = [];
  for (const node of nodeMap.values()) {
    const parent = nodeMap.get(node.PARENTID);
    if (parent) {
      (parent.children = parent.children || []).push(node);
    } else {
      roots.push(node);
    }
  }
  return roots;
};

const loadTree = () => {
  loadingFlag.value = true;
  selected.value = null;
  farm2Request.search('api/perftarget/map', {})
    .then((result: DataResult) => {
      const roots = buildTree((result.data || []) as unknown as PerfTargetMapRow[]);
      //移动场景：加虚拟顶点（选它=移到顶层，ID='NONE' 后端 moveTreeNode 原生支持）
      treeData.value = props.showRoot
        ? [{ ID: 'NONE', PARENTID: '', NAME: '顶级目标', TGTLEVEL: '', TAGS: '', STATE: '1', SORTCODE: 0, children: roots }]
        : roots;
      nextTick(() => treeRef.value?.filter(filterText.value));
    })
    .catch((msg: Error) => notice.byError(msg.message))
    .finally(() => { loadingFlag.value = false; });
};

/**标签筛选项随窗口打开刷新（只列启用标签；标签管理改名后能及时反映） */
const loadTags = () => {
  farm2Request.search('api/perfttag/query', {
    page: 1, pageSize: 500,
    rules: [{ key: 'STATE', value: '1', compara: '=' }],
    sorts: [{ field: 'SORTCODE', sort_type: 'ASC' }],
  })
    .then((result: DataResult) => {
      tagOptions.value = (result.data || []) as PerfTtagRow[];
    })
    .catch(() => { /*筛选项，失败不挡选目标*/ });
};

const nodeClick = (data: TargetTreeNode) => {
  //禁用目标只展示不可选（灰面语义一致；指标新绑/对齐/移动到禁用父级均无业务意义），后端另有 STATE=1 校验兜底
  if (data.STATE === '0') {
    notice.byError('该目标已禁用，不能选择');
    return;
  }
  selected.value = data;
};

/**卡片配色：边框与色点同用层级色（虚拟根中性灰）；选中=同色浅底，禁用=灰面；底色走 CSS 变量供 :hover 覆盖 */
const cardStyle = (data: TargetTreeNode): Record<string, string> => {
  const color = data.ID === 'NONE' ? '#c0c4cc' : dic.levelColor(data.TGTLEVEL);
  const bg = data.STATE === '0'
    ? 'var(--el-fill-color-light)'
    : selected.value?.ID === data.ID ? color + '14' : '#ffffff';
  return { borderColor: color, '--card-bg': bg };
};

const confirmClick = () => {
  if (!selected.value || selected.value.STATE === '0') return;
  props.choosehandle({ ID: selected.value.ID, NAME: selected.value.NAME });
  isOpenWin.value = false;
};

const openWin = (isOpen: boolean) => {
  if (isOpen) {
    filterText.value = '';
    filterLevel.value = '';
    filterTags.value = [];
    loadTree();
    loadTags();
  }
  isOpenWin.value = isOpen;
};

defineExpose({ openWin });
</script>
<style scoped>
.target-filters {
  display: flex;
  gap: 8px;
  margin-bottom: 10px;
}

.level-select {
  width: 120px;
  flex: none;
}

.tag-select {
  width: 190px;
  flex: none;
}

.opt-dot {
  display: inline-block;
  width: 8px;
  height: 8px;
  border-radius: 50%;
  margin-right: 6px;
}

.target-tree-box {
  /*灰底托白卡：卡片在浅灰画布上浮起，避免白底白卡发糊*/
  background-color: var(--el-fill-color-light);
  padding: 10px 12px;
  border-radius: 4px;
}

/*纵向滚动保留、横向滚动条去掉（长名称在卡片内折行不撑宽）；
  右内边距 8px=卡片与滚动条的间距（滚动条挂在容器最外缘，padding 把内容让开）*/
.target-tree {
  max-height: 420px;
  overflow-y: auto;
  overflow-x: hidden;
  background-color: transparent;
  padding-right: 8px;
}

/*每节点一张卡片：内容行高度随卡片，展开箭头与卡片首行对齐；EP 默认行底色关掉，反馈交给卡片*/
:deep(.el-tree-node__content) {
  height: auto;
  align-items: flex-start;
  background-color: transparent;
}

:deep(.el-tree-node__content:hover) {
  background-color: transparent;
}

:deep(.el-tree--highlight-current .el-tree-node.is-current > .el-tree-node__content) {
  background-color: transparent;
}

/*箭头盒子=12px字形+6px*2 padding=24px；对齐卡片内名称首行中心
  （卡片 margin 3 + 边框 1 + padding 7 + 半行高 11 = 22）*/
:deep(.el-tree-node__expand-icon) {
  margin-top: 10px;
}

:deep(.el-tree-node__label) {
  flex: 1 1 auto;
  min-width: 0;
}

.tgt-node {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  width: 100%;
  margin: 4px 0;
  padding: 7px 10px;
  /*底色由内联 --card-bg 驱动（白/层级色浅底/禁用灰面）；边框默认虚线、色同层级色，选中才转实线*/
  background-color: var(--card-bg, #ffffff);
  border: 1px dashed var(--el-border-color-lighter);
  border-radius: 6px;
  transition: background-color 0.15s;
}

/*hover 中性浅灰底（边框保持虚线层级色）*/
:deep(.el-tree-node__content:hover .tgt-node) {
  background-color: var(--el-fill-color-light);
}

/*选中：虚线转实线 + 同色浅底（--card-bg 已给），不加粗不发光*/
:deep(.el-tree-node.is-current > .el-tree-node__content .tgt-node) {
  border-style: solid;
}

.tgt-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex: none;
  /*与名称首行（22px 行高）居中对齐*/
  margin-top: 7px;
}

.tgt-dot-root {
  background-color: #c0c4cc;
}

.tgt-name {
  color: #2b3344;
  /*固定首行高度 22px：展开箭头/色点都按此行垂直居中（多行折行时后续行自然跟随）*/
  line-height: 22px;
  white-space: normal;
  word-break: break-word;
}

.tgt-node.is-disabled-node .tgt-name {
  color: #a8abb2;
}
</style>
