<template>
  <el-dialog v-model="isOpen" title="选择变量" width="520px" append-to-body
    style="background-color: var(--el-skc-theme-body-back-c);">
    <el-input v-model="filterText" placeholder="搜索变量名称 / key" prefix-icon="Search" clearable
      style="margin-bottom: 10px;" />
    <div v-loading="loading" class="var-tree-body">
      <!--不用 highlight-current 做行标记：同一 key 经"回显分组绑定"会在树里出现多次，
          el-tree 选中态按 node-key 只亮一个；行背景改由模板按 key 显式加类（见 .var-node）-->
      <el-tree ref="treeRef" :data="displayGroups" node-key="key" :props="treeProps" default-expand-all
        :filter-node-method="filterNode" :expand-on-click-node="true"
        @node-click="onNodeClick">
        <template #default="{ data }">
          <span class="var-node"
            :class="{ 'is-current-node': isCurrentNode(data), 'is-samename': isSameName(data) }">
            <el-icon v-if="!data.vtype" class="group-icon"><Folder /></el-icon>
            <span>{{ data.label }}</span>
            <el-tag v-if="data.vtype" size="small" effect="plain"
              :type="vtypeTagType(data.vtype)"
              class="vtype-tag">{{ data.vtype }}</el-tag>
            <!--当前已绑定变量标记（打开时按 openWin 入参定位高亮）-->
            <el-tag v-if="data.key && data.key === currentKey" size="small" type="success"
              class="vtype-tag">当前</el-tag>
            <!--与当前变量同名（key 不同；复制字段所致）：弱标记便于对照-->
            <el-tag v-else-if="isSameName(data)" size="small" type="warning" effect="plain"
              class="vtype-tag">同名</el-tag>
            <span v-if="data.vtype" class="var-key">{{ data.key }}</span>
          </span>
        </template>
      </el-tree>
      <el-empty v-if="!loading && leafCount === 0"
        description="暂无可用变量（请先在节点上绑定表单并设计字段）" :image-size="60" />
    </div>

    <!--函数说明：默认收起；自绘折叠头（el-collapse 定高/边框样式难以覆盖，间距自控）；
        {} 内可直接写函数表达式，点击示例可插入到模板；
        v-if：纯数值等函数表达式非法的场景由 openWin 第三参关闭（如 TIMER 延时数值）-->
    <div v-if="fnDocsVisible" class="fn-docs">
      <div class="fn-docs__bar" @click="fnDocsOpen = !fnDocsOpen">
        <span class="fn-docs__title">函数说明（{{ FUNCTIONS.length }} 个）</span>
        <el-icon class="fn-docs__arrow">
          <ArrowUp v-if="fnDocsOpen" />
          <ArrowDown v-else />
        </el-icon>
      </div>
      <div v-show="fnDocsOpen" class="fn-docs__body">
        <div class="fn-tip">在模板的 {} 中写函数调用即可，如 {dateAdd(form.date, -7, 'd')}；点示例插入</div>
        <div v-for="fn in FUNCTIONS" :key="fn.signature" class="fn-row">
          <div class="fn-head">
            <code>{{ fn.signature }}</code>
            <span class="fn-desc">{{ fn.desc }}</span>
          </div>
          <a class="fn-example" @click="insertExample(fn.example)">示例：{{ fn.example }}</a>
        </div>
      </div>
    </div>
  </el-dialog>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//流程变量树选择器（通用）：sys 系统变量 + 各节点表单字段（label/类型 S·N/来源节点）
//复用点：连线条件/标题模板插入/字段绑定与默认值绑定等所有模板位（决策补充三#3）
//数据源：传了 livenodes 则 POST api/flownode/loadAllVars（画布实时模式，与内存图一致）；
//        否则 GET api/flownode/loadAllVars?defineid=（已存草稿优先、无草稿取当前发布）
import { computed, nextTick, ref, watch, type PropType } from 'vue';
import { ArrowDown, ArrowUp } from '@element-plus/icons-vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';

interface VarItem {
  key: string; label: string; vtype?: string; source?: string; children?: VarItem[];
  /**多值叶子（来源字段 6/7/12） */
  multi?: boolean;
  /**多值叶子的来源字段类型码 */
  multiType?: string;
}

const props = defineProps({
  /**流程定义 ID（变量树聚合的权限/归属口径） */
  defineid: { type: String, required: true },
  /**选中回调：{key,label,vtype,source} */
  choosehandle: { type: Function, required: true },
  /**
   * 画布实时节点提供者：() => [{nodeid,nodetype,title,paras(JSON字符串)}]。
   * 传入则变量树按调用时的内存图聚合（POST），画布内改动立即可见；不传回退 GET 已存草稿模式
   */
  livenodes: { type: Function as unknown as PropType<(() => unknown[]) | null>, required: false, default: null },
  /**只显示指定 vtype 的叶子（如 ['U'] 仅人员变量）；不传=不过滤 */
  vtypeFilter: { type: Array<string>, required: false, default: null },
  /**额外放行的变量 key 白名单（即使 vtype 不在 vtypeFilter 内也保留，如 sys.starterKey） */
  keyAllowlist: { type: Array<string>, required: false, default: null },
  /**
   * 追加静态分组：不经后端加载、固定插在树顶（如会签 CUSTOM 表达式的 cs.* 统计变量，
   * 它们不是流程上下文变量、不会出现在 loadAllVars 里）。
   */
  extraGroups: { type: Array as PropType<VarItem[]>, required: false, default: () => [] },
});

/**树实际渲染=静态分组置顶 + 后端加载分组 */
const displayGroups = computed(() => [...props.extraGroups, ...groups.value]);

const isOpen = ref(false);
const loading = ref(false);
const filterText = ref('');
const groups = ref<VarItem[]>([]);
const treeRef = ref();
const treeProps = { label: 'label', children: 'children' };
/**当前已绑定变量 key（打开时定位高亮；空=纯插入场景不定位） */
const currentKey = ref('');
/**当前变量的 label（其余同名叶子变量弱标记；空=不标记） */
const currentLabel = ref('');

/**动态过滤（openWin 第三参覆盖 props：同一弹窗服务多个参数、各参数类型各异时用，如 BIZ_ACTION paramMap） */
const dynVtypeFilter = ref<string[] | null>(null);
const dynKeyAllowlist = ref<string[] | null>(null);
/**多值过滤（动态映射：目标多值字段只放行同类 multi 叶子；null=不按 multi 过滤） */
const dynMulti = ref<boolean | null>(null);
const dynMultiType = ref<string | null>(null);
/**函数说明区可见（openWin 第三参 fnDocs:false 关闭——纯数值位插入函数表达式会运行期失败） */
const fnDocsVisible = ref(true);
const effVtypeFilter = computed(() => dynVtypeFilter.value ?? props.vtypeFilter);
const effKeyAllowlist = computed(() => dynKeyAllowlist.value ?? props.keyAllowlist);

/**是否为当前变量（同一 key 经回显绑定可在树中出现多次，逐处标记） */
const isCurrentNode = (item: VarItem): boolean =>
  !!currentKey.value && item.key === currentKey.value;

/**是否为当前变量的同名项（label 相同、key 不同的叶子；复制字段所致） */
const isSameName = (item: VarItem): boolean =>
  !!currentLabel.value && !!item.vtype && item.key !== currentKey.value
  && (item.label || '') === currentLabel.value;

const leafCount = computed(() =>
  groups.value.reduce((n, g) => n + (g.children ? g.children.length : 0), 0));

/**打开；selectedKey=当前已绑变量时，加载完成后定位/高亮并标「当前」；
 * opts.vtypeFilter/keyAllowlist 本次打开动态覆盖 props 过滤（不传=用 props 静态口径） */
const openWin = (isOpenFlag: boolean, selectedKey?: string,
  opts?: {
    vtypeFilter?: string[] | null; keyAllowlist?: string[] | null; fnDocs?: boolean;
    multi?: boolean | null; multiType?: string | null;
  }) => {
  isOpen.value = isOpenFlag;
  if (isOpenFlag) {
    filterText.value = '';
    currentKey.value = selectedKey || '';
    dynVtypeFilter.value = opts?.vtypeFilter ?? null;
    dynKeyAllowlist.value = opts?.keyAllowlist ?? null;
    dynMulti.value = opts?.multi ?? null;
    dynMultiType.value = opts?.multiType ?? null;
    fnDocsVisible.value = opts?.fnDocs !== false;
    //过滤条件变了需重触发树的 filter（el-tree 只在 filter() 调用时重算）
    nextTick(() => treeRef.value?.filter(filterText.value));
    loadVars();
  }
};

/**按 key 递归查找叶子变量（取当前变量 label 用） */
const findVarByKey = (items: VarItem[], key: string): VarItem | null => {
  for (const item of items) {
    if (item.key === key) return item;
    if (item.children) {
      const hit = findVarByKey(item.children, key);
      if (hit) return hit;
    }
  }
  return null;
};

/**
 * 定位当前变量（key 可能出现多次：回显绑定所致）：
 * 按数据遍历找出全部匹配节点（getNode 接受数据对象，避开重复 key 取节点的歧义），
 * 逐个展开父节点，滚动到第一个匹配处；树中不存在则静默。
 */
const locateCurrent = () => {
  const key = currentKey.value;
  if (!key) return;
  const matched: { parent?: { expand?: () => void }; $el?: HTMLElement }[] = [];
  const walk = (items: VarItem[]) => {
    for (const item of items) {
      if (item.key === key) matched.push(treeRef.value?.getNode(item));
      if (item.children) walk(item.children);
    }
  };
  walk(displayGroups.value);
  for (const node of matched) {
    node?.parent?.expand?.();
  }
  nextTick(() => {
    matched[0]?.$el?.scrollIntoView({ block: 'center' });
  });
};

const loadVars = () => {
  loading.value = true;
  //画布实时模式（有 livenodes）走 POST 携带内存图；否则 GET 已存草稿模式
  const request = props.livenodes
    ? farm2Request.submit('api/flownode/loadAllVars', RequestTypeEnum.post, null,
      { defineid: props.defineid, nodes: props.livenodes() })
    : farm2Request.submit('api/flownode/loadAllVars?defineid=' + props.defineid,
      RequestTypeEnum.get, null, undefined);
  request
    .then(async (response) => {
      groups.value = (response.data as VarItem[]) || [];
      //当前变量 label（供同名项弱标记；不存在/未传则空）
      currentLabel.value = currentKey.value
        ? (findVarByKey(groups.value, currentKey.value)?.label || '') : '';
      //数据渲染后再定位（el-tree 节点按新数据构建）；同时应用 vtypeFilter（filter 才会触发过滤）
      await nextTick();
      treeRef.value?.filter(filterText.value);
      locateCurrent();
    })
    .catch((msg: string) => notice.byError(msg))
    .finally(() => { loading.value = false; });
};

watch(filterText, (val) => {
  nextTick(() => treeRef.value?.filter(val));
});
/**叶子在 vtype 过滤 + 关键字下是否可见。
 *  vtype 白名单过滤：keyAllowlist 中的变量额外放行（如 sys.starterKey 虽为 S 型但语义是登录名）；
 *  dyn 覆盖优先于 props（见 openWin 第三参）*/
const leafVisible = (data: VarItem, value: string): boolean => {
  const vtypeFilter = effVtypeFilter.value;
  const keyAllowlist = effKeyAllowlist.value;
  if (vtypeFilter && data.vtype && !vtypeFilter.includes(data.vtype)
      && !(keyAllowlist && data.key && keyAllowlist.includes(data.key))) {
    return false;
  }
  //多值/多值类型过滤（动态映射按目标字段口径）
  if (dynMulti.value !== null && !!data.multi !== dynMulti.value) {
    return false;
  }
  if (dynMultiType.value && data.multiType !== dynMultiType.value) {
    return false;
  }
  if (!value) return true;
  return (data.label || '').includes(value) || (data.key || '').includes(value);
};

const filterNode = (value: string, data: VarItem): boolean => {
  const children = data.children;
  if (children && children.length) {
    //分组：过滤（vtype/关键字）后无任何可见后代（含嵌套分组）时，整组隐藏——不显示空分组头
    return children.some(child => filterNode(value, child));
  }
  return leafVisible(data, value);
};

/**vtype 标签配色：N 数字 warning、A 明细 danger、U 用户 success、P 岗位 primary，其余 info */
const vtypeTagType = (vtype: string): 'warning' | 'danger' | 'success' | 'primary' | 'info' => {
  if (vtype === 'N') return 'warning';
  if (vtype === 'A') return 'danger';
  if (vtype === 'U') return 'success';
  if (vtype === 'P') return 'primary';
  return 'info';
};

/**叶子（带 vtype）可选；分组节点点击只做展开 */
const onNodeClick = (data: VarItem) => {
  if (!data.vtype) return;
  props.choosehandle({ key: data.key, label: data.label, vtype: data.vtype, source: data.source });
  isOpen.value = false;
};

//---------------- 函数说明（与后端 FlowFunctions 同口径，改动须同步） ----------------
interface FnDoc { signature: string; desc: string; example: string; }

const FUNCTIONS: FnDoc[] = [
  { signature: 'dateNow()', desc: '当前时间，14 位 yyyyMMddHHmmss', example: "dateNow()" },
  { signature: "dateAdd(time, n, unit)", desc: "时间加减；n 正加负减，unit d天/h时/m分", example: "dateAdd(form.date, -7, 'd')" },
  { signature: "dateFmt(time, pattern)", desc: "按格式输出可读时间", example: "dateFmt(dateNow(), 'yyyy-MM-dd')" },
  { signature: 'daysBetween(t1, t2)', desc: '两个时间相差天数', example: "daysBetween(form.start, form.end)" },
  { signature: 'concat(a, b, …)', desc: '拼接多个值', example: "concat('第', form.n, '次')" },
  { signature: 'substr(s, start, end)', desc: '截取子串（end 可省略）', example: "substr(form.title, 0, 10)" },
  { signature: 'len(s)', desc: '字符串长度', example: "len(form.content)" },
  { signature: 'numFmt(n, pattern)', desc: '按格式输出数字', example: "numFmt(form.score, '0.00')" },
];

/**函数说明折叠开关（默认收起） */
const fnDocsOpen = ref(false);

/**点击函数示例：按"整段表达式"回调插入（{} 由调用方/模板位包装），随后关闭窗口 */
const insertExample = (expression: string) => {
  props.choosehandle({ key: expression, label: expression, vtype: '', source: '' });
  isOpen.value = false;
};

defineExpose({ openWin });
</script>
<style scoped>
.var-tree-body {
  min-height: 200px;
  max-height: 50vh;
  overflow-y: auto;
  background-color: #ffffff;
  padding:30px 12px;
  border-radius: 4px;
}
/*当前变量（key 出现多处逐处标记）：整行浅绿底+绿色文字（span 拉满 node content）*/
:deep(.var-node.is-current-node) {
  flex: 1;
  margin: -3px 0;
  padding: 4px 8px;
  background-color: var(--el-color-success-light-9);
  color: var(--el-color-success-dark-2);
  border-radius: 4px;
}
/*与当前变量同名项（key 不同）：整行浅黄底弱标记（弱于绿色当前项），对照 key 差异*/
:deep(.var-node.is-samename) {
  flex: 1;
  margin: -3px 0;
  padding: 4px 8px;
  background-color: var(--el-color-warning-light-9);
  border-radius: 4px;
}
.var-node {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}
.group-icon {
  color: var(--el-text-color-secondary);
}
.vtype-tag {
  flex-shrink: 0;
}
.var-key {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  font-family: ui-monospace, Consolas, monospace;
}

/*函数说明折叠区：自绘折叠头（上分隔线+标题行留白自控） */
.fn-docs {
  margin-top: 12px;
  border-top: 1px solid var(--el-border-color-lighter);
  padding: 4px 10px;
  background-color: #ffffff;
  border-radius: 4px;
}
.fn-docs__bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 2px 8px;
  cursor: pointer;
  user-select: none;
}
.fn-docs__title {
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-secondary);
}
.fn-docs__bar:hover .fn-docs__title {
  color: var(--el-color-primary);
}
.fn-docs__arrow {
  font-size: 14px;
  color: var(--el-text-color-secondary);
}
.fn-docs__body {
  padding: 2px 2px 8px;
}
.fn-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin-bottom: 8px;
}
.fn-row {
  padding: 6px 8px;
  border-radius: 6px;
  transition: background 0.15s;
}
.fn-row:hover {
  background: var(--el-fill-color-light);
}
.fn-head {
  display: flex;
  align-items: baseline;
  gap: 8px;
  flex-wrap: wrap;
}
.fn-head code {
  font-family: ui-monospace, Consolas, monospace;
  color: var(--el-color-primary);
  font-size: 12.5px;
}
.fn-desc {
  font-size: 12px;
  color: var(--el-text-color-regular);
}
.fn-example {
  display: block;
  margin-top: 2px;
  padding-left: 2px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  cursor: pointer;
}
.fn-example:hover {
  color: var(--el-color-primary);
}
</style>
