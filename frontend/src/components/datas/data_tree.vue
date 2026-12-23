<template>
  <div class="farm2-tree" :key="componentKey"
    style="padding: 0px;overflow: hidden;display: flex;flex-direction: column;">
    <div style="padding: 20px;padding-bottom: 12px; padding-top: 15px; background-color: var( --el-skc-theme-color);color: #ffffff;display: flex;">
      <div style="font-size: 14px;"> 当前：{{ currentTitle.name }}</div>
      <div style="margin-left: auto;display: flex;gap: 4px;">
        <!--可选：头部操作插槽（如新增节点按钮），与刷新按钮并列-->
        <slot name="header-actions"></slot>
        <el-button size="small" type="default" @click="reloadData" icon="Refresh" circle></el-button>
      </div>
    </div>
    <!--flex:1+min-height:0：占满标题条之外的剩余高度并在自身内部滚动；
        父级无确定高度（弹窗等）时随内容撑开，不出现内部滚动条-->
    <div style="padding: 20px;overflow:auto;flex:1;min-height:0;">
      <el-tree :default-expanded-keys="['NONE']" node-key="ID" :expand-on-click-node="false" :load="loadNode"
        lazy :props="defaultProps" @node-click="handleNodeClick">
        <template v-slot="{ node, data }">
          <!--类型图标：启用 typeField 时仅权限节点(2)显示钥匙图标，菜单节点无图标；
               虚拟根等 data.icon 节点显示后端下发 icon-->
          <el-icon v-if="typeField && data[typeField] === '2'" :size="14" class="tree-node-type-perm-icon"><Key /></el-icon>
          <el-icon v-else-if="data.icon" :size="16">
            <span v-html="farmHtmlUtils.sanitizeHtml(data.icon)"></span>
          </el-icon>&nbsp;
          <span class="tree-node-label"
            :class="{ 'tree-node-unmngable': data.MNGABLE === false, 'tree-node-type-perm': typeField && data[typeField] === '2' }"
            :title="node.label">{{ node.label }}</span>
          <!--可选：节点数量徽标（如机构下人数），由 countField 指定数据字段；0 不显示（减噪）-->
          <span v-if="countField && data[countField] !== undefined && data[countField] !== null && data[countField] > 0"
            class="tree-node-count">（{{ data[countField] }}）</span>
          <!--可选：节点右侧操作插槽（改名/删除等，hover 节点时显示）-->
          <span v-if="$slots['node-actions']" class="tree-node-actions" @click.stop>
            <slot name="node-actions" :data="data"></slot>
          </span>
        </template>
      </el-tree>
    </div>
  </div>
</template>
<script setup lang="ts">
import farm2Request from '@/service/remoteRequests/Farm2Request';
import type { DataResult } from '@/types/commons/DataResult';
import notice from '@/components/msg/FarmNotice';
import { inject, nextTick, onMounted, reactive, ref } from 'vue';
import type { Emitter, EventType } from 'mitt';
import farmHtmlUtils from '@/hook/farmHtmlUtils';
const eventBus = inject('eventBus') as Emitter<Record<EventType, unknown>>;
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const props = defineProps({
  //加载远程树URL
  loadTreeUrl: {
    type: String,
    required: true
  },
  //mitt树节点点击事件key
  chooseNodeMittKey: {
    type: String,
    required: true
  },
  //mitt树节点刷新事件key
  treeReloadMittKey: {
    type: String,
    required: true
  },
  //是否显示控件
  isShowCtrl: {
    type: Boolean,
    required: true
  },
  //可选：节点数量字段名（如 USERTOTAL），传入后在节点名称后显示"（数量）"
  countField: {
    type: String,
    default: ''
  },
  //可选：节点类型字段名（如 TYPE），传入后按 1=菜单/2=权限 区分图标、字色并附"权限"标签
  typeField: {
    type: String,
    default: ''
  },
  //可选：默认展开层级（1=仅虚拟根，维持原样；2=展开到第二级。懒加载逐层触发，每展开一层一次子层请求）
  expandDepth: {
    type: Number,
    default: 1
  }
});
const currentTitle = reactive({ name: '无', id: '' });//当前选中节点
const componentKey = ref(0);//组件KEY，用来刷新树
//点击节点
const handleNodeClick = (data: { NAME: string, ID: string }) => {
  currentTitle.name = data.NAME;
  currentTitle.id = data.ID;
  eventBus.emit(props.chooseNodeMittKey, data);
}
const defaultProps = {
  children: 'children',
  label: 'NAME',
  isLeaf: 'isLeaf'
}
//刷新组件
const reloadData = () => {
  componentKey.value++;//改变componentKey后组件会自动刷新
}
const myMap = new Map();
/**el-tree Node 的最小结构（本组件只用到的字段/方法） */
interface TreeNodeLike {
  data: { ID: string };
  level: number;
  childNodes?: { expand: () => void; isLeaf?: boolean }[];
}
/**
 * 加载远程数据
 * @param node
 * @param resolve
 */
const loadNode = (node: TreeNodeLike, resolve: (data: unknown) => void) => {
  myMap.set(node.data.ID, { id: node.data.ID, node: node, resolve: resolve });
  const theRules = [];
  if (node.data.ID) {
    theRules.push({ key: 'parentid', value: node.data.ID, compara: '=' });
  }
  farm2Request.search(props.loadTreeUrl, { rules: theRules })
    .then((remoteResult: DataResult) => {
      resolve(remoteResult.data);
      expandToDepth(node);
    })
    .catch((msg: Error) => {
      notice.byError(msg.message);
    });
}

/**默认展开到 expandDepth 层：刚加载出的子层节点 level ≤ expandDepth 时逐个展开（展开触发其懒加载，逐层深入） */
const expandToDepth = (parentNode: TreeNodeLike) => {
  if (parentNode.level + 1 > props.expandDepth) return;
  nextTick(() => {
    for (const child of parentNode.childNodes ?? []) {
      if (!child.isLeaf) child.expand();
    }
  });
}

/**
 * 通过id刷新节点
 *  */
const loadNodeByID = () => {
  let ID = currentTitle?.id;
  if (!ID) {
    ID = "NONE";
  }
  if (myMap.get(ID)) {
    const { node, resolve } = myMap.get(ID);
    loadNode(node, resolve);
  } else {
    reloadData();
  }
}

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
onMounted(() => {
  //刷新事件：无参=局部刷新当前选中节点的子层；payload='ALL'=整树重建
  //（节点跨父移动/排序等结构变化时各层缓存都可能过期，局部刷新不够用）
  eventBus.on(props.treeReloadMittKey, (scope) => {
    if (scope === 'ALL') {
      reloadData();
    } else {
      loadNodeByID();
    }
  })
});
</script>
<style scoped>
.tree-node-label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 后端标记MNGABLE=false的节点（无管理权限）置灰 */
.tree-node-unmngable {
  color: var(--el-text-color-disabled);
}

/* 节点数量徽标（countField） */
.tree-node-count {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  white-space: nowrap;
}

/* 权限节点（typeField=2）：钥匙图标与名称置次要色 */
.tree-node-type-perm-icon {
  color: var(--el-color-warning);
}

.tree-node-type-perm {
  color: var(--el-text-color-secondary);
}

.farm2-tree :deep(.el-tree-node__content) {
  overflow: hidden;
}

.farm2-tree :deep(.el-tree-node__label) {
  overflow: hidden;
  min-width: 0;
}

/*节点右侧操作区（node-actions 插槽）：常显（参照知识标签页三点操作风格）*/
.tree-node-actions {
  display: inline-flex;
  margin-left: auto;
  padding-left: 6px;
  gap: 6px;
  align-items: center;
  flex-shrink: 0;
}
</style>
