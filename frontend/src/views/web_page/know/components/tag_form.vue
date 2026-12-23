<template>
  <div style="display: flex;" v-show="isShowForm">
    <div class="selected-box">
      <div v-if="chooseTags.length <= 0" class="selected-placeholder">请从下方选择标签...</div>
      <el-tag class="tag" :style="selectedTagStyle(tag)" :title="selectedTagTitle(tag)"
        @click="chooseTag(tag, false)" v-for="tag in chooseTags" :key="tag.tagkey" effect="dark" round>
        {{ tag.name }}
      </el-tag>
      <div style="margin-top: 10px;">
        <el-button style="width: 100%;" type="primary" @click="openTagsChooseWin" plain>选择标签</el-button>
      </div>
    </div>
    <div style="width: 30px;" v-if="props.showAi">
      <ai_form_complete app-key="APP_FORM_KNOWTAG" :tip="'为当前内容选择合适的标签'"
        :get-quote-html-handle="() => { return props.content }"
        :set-form-value-handle="(text: string) => { loadTags(text) }"></ai_form_complete>
      <el-button type="danger" @click="clearChooseTag()" style="margin-left: 8px;margin-top: 4px;" size="small"
        icon="Delete" circle />
    </div>
  </div>
  <!--弹出标签选择窗口-->
  <el-dialog :append-to-body="true" v-model="dialogChooseTagVisible" width="800" :show-close="false"
    style="padding-bottom: 20px;background-color: var(--el-skc-theme-gray-color);">
    <template #header="{ close, titleId, titleClass }">
      <div style="display: flex;align-items: center;">
        <h4 :id="titleId" :class="titleClass" style="margin: 0;">请选择标签</h4>
        <!--上下文回显：仅当外部传入了 knowTypes 或 catgoryAppmodels 时展示；只读、tooltip 展开详情-->
        <el-tooltip v-if="hasCtxHint" effect="dark" placement="bottom-start">
          <template #content>
            <div style="max-width: 320px;line-height: 1.7;">
              <div style="font-weight: 600;margin-bottom: 4px;">当前推荐上下文</div>
              <div v-if="ctxTypeNames.length > 0">
                <span style="opacity: .8;">分类：</span>{{ ctxTypeNames.join('、') }}
              </div>
              <div v-if="ctxAppmodels.length > 0">
                <span style="opacity: .8;">业务：</span>{{ ctxAppmodels.join('、') }}
              </div>
              <div style="opacity: .7;font-size: 12px;margin-top: 6px;">
                仅影响「全部」tab：命中标签作为"分类相关/业务相关"卡片单独前置展示；其它 tab 不受影响。
              </div>
            </div>
          </template>
          <el-icon style="margin-left: 6px;color: var(--el-color-info);cursor: help;">
            <InfoFilled />
          </el-icon>
        </el-tooltip>
        <div style="margin-left: auto;display:flex;align-items:center;gap:6px;">
          <!--保留 AI 完形填空入口（有内容时可用）-->
          <ai_form_complete v-if="props.showAi" app-key="APP_FORM_KNOWTAG" :tip="'为当前内容选择合适的标签'"
            :get-quote-html-handle="() => { return props.content }"
            :set-form-value-handle="(text: string) => { loadTags(text) }"></ai_form_complete>
          <Skctag_short_menu></Skctag_short_menu>
          <el-button link @click="close" icon="Close" />
        </div>
      </div>
    </template>

    <!--Tabs：全部 + 各标签分级-->
    <el-tabs v-model="activeTab" class="tag-tabs">
      <el-tab-pane label="全部" name="ALL" />
      <el-tab-pane v-for="lv in TAG_LEVELS" :key="lv.name" :label="lv.title" :name="lv.name" />
    </el-tabs>

    <!--搜索框：command-palette 风格的大号输入-->
    <div class="search-wrap">
      <el-icon class="search-icon"><Search /></el-icon>
      <input v-model="searchKey" @keyup.enter="searchTag" class="search-input" type="text"
        placeholder="搜索标签..." />
      <button v-if="searchKey" class="search-clear" title="清空" @click="clearSearchKey">
        <el-icon><Close /></el-icon>
      </button>
    </div>

    <!--已选摘要：固定在搜索框下方，滚动时始终可见-->
    <div class="selected-strip">
      <span class="selected-strip-label">已选 <b>{{ chooseTags.length }}</b></span>
      <div class="selected-strip-tags">
        <button v-for="tag in chooseTags" :key="'sel-' + tag.tagkey" class="chip chip-selected chip-sm"
          :style="selectedTagStyle(tag)" :title="selectedTagTitle(tag)" @click="chooseTag(tag, false)">
          <span>{{ tag.name }}</span>
          <el-icon class="chip-x"><Close /></el-icon>
        </button>
      </div>
    </div>

    <!--分组展示区-->
    <div v-loading="loadingFlag" class="tag-groups-scroll">
      <!--
        "自定义标签"候选：仅"全部"tab、且后端根据 farm2.config.permission.cdtag.able 开关判定后下发时展示。
        触发条件（全部由后端 /api/wtag/categoryTags 判定）：
          1) 当前是"全部"tab；
          2) 搜索关键词非空且 trim 后长度 < 24；
          3) 系统参数 farm2.config.permission.cdtag.able == true；
          4) 关键词不与其它任何分组已列出的标签 name 相等。
        点击后作为 type=3 标签加入待选区；type=3 在已选区以灰色实心芯片区分。
      -->
      <!--自定义标签候选：虚线芯片暗示"新建"-->
      <div v-if="activeTab === 'ALL' && customTag" class="tag-section">
        <div class="section-head">
          <span class="section-title"><el-icon><Plus /></el-icon>自定义标签</span>
        </div>
        <div class="section-body">
          <button class="chip chip-custom" @click="chooseTag(customTag, true)"
            :key="'custom-' + customTag.tagkey">
            <el-icon><Plus /></el-icon>{{ customTag.name }}
          </button>
        </div>
      </div>

      <!--分类相关：上下文推荐，类别名作前缀-->
      <div v-if="activeTab === 'ALL' && typeGroups.length > 0" class="tag-section">
        <div class="section-head">
          <span class="section-title"><el-icon><Collection /></el-icon>分类相关标签</span>
        </div>
        <div class="section-body">
          <div v-for="cat in typeGroups" :key="'tg-' + cat.id" class="ctx-line">
            <span class="ctx-cat">{{ cat.name }}</span>
            <button v-for="tag in (cat.tagdtos || [])" :key="'tg-' + cat.id + '-' + tag.tagkey"
              class="chip" :class="{ 'chip-selected': isSelected(tag) }" :style="candidateChipStyle(tag)" @click="toggleTag(tag)">
              <el-icon v-if="isSelected(tag)" class="chip-check"><Check /></el-icon>
              <span>{{ tag.name }}</span>
            </button>
          </div>
        </div>
      </div>

      <!--业务相关：与分类相关同层级，靠图标区分-->
      <div v-if="activeTab === 'ALL' && appmodelGroups.length > 0" class="tag-section">
        <div class="section-head">
          <span class="section-title"><el-icon><Suitcase /></el-icon>业务相关标签</span>
        </div>
        <div class="section-body">
          <div v-for="cat in appmodelGroups" :key="'ag-' + cat.id" class="ctx-line">
            <span class="ctx-cat">{{ cat.name }}</span>
            <button v-for="tag in (cat.tagdtos || [])" :key="'ag-' + cat.id + '-' + tag.tagkey"
              class="chip" :class="{ 'chip-selected': isSelected(tag) }" :style="candidateChipStyle(tag)" @click="toggleTag(tag)">
              <el-icon v-if="isSelected(tag)" class="chip-check"><Check /></el-icon>
              <span>{{ tag.name }}</span>
            </button>
          </div>
        </div>
      </div>

      <!--推荐区与全量类别区之间用淡分隔线断开，仅当上方有内容且下方有类别时显示-->
      <div v-if="hasTopSections && dedupedCategoryTags.length > 0" class="section-divider"></div>

      <!--普通类别组：类名左、等级小圆点右（颜色=等级，hover 显示等级名）；芯片选中=实心+对勾-->
      <div v-for="category in dedupedCategoryTags" :key="category.id" class="tag-section">
        <div class="section-head">
          <span class="level-tag" :style="tagLevelStyle(category.taglevel)">{{ tagLevelLabel(category.taglevel) }}</span>
          <span class="cat-name" :title="category.name">{{ category.name }}</span>
        </div>
        <div class="section-body">
          <button v-for="tag in (category.tagdtos || [])" :key="category.id + '-' + tag.tagkey"
            class="chip" :class="{ 'chip-selected': isSelected(tag) }" :style="candidateChipStyle(tag)" @click="toggleTag(tag)">
            <el-icon v-if="isSelected(tag)" class="chip-check"><Check /></el-icon>
            <span>{{ tag.name }}</span>
          </button>
        </div>
      </div>

      <div v-if="!loadingFlag && dedupedCategoryTags.length === 0 && typeGroups.length === 0
        && appmodelGroups.length === 0 && !customTag" class="empty-state">
        <el-icon class="empty-icon"><Search /></el-icon>
        <div>没有找到匹配的标签</div>
      </div>
    </div>

    <!--底部：仅保留操作按钮（已选摘要已上移）-->
    <div class="choose-bar">
      <el-button @click="clearChooseTag">清空</el-button>
      <el-button type="primary" @click="openWinChooseTag">确定</el-button>
    </div>
  </el-dialog>
</template>
<script setup lang="ts">
import ai_form_complete from '../../ai/ai_form_complete.vue';
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue';
import { Search, InfoFilled, Collection, Suitcase, Plus, Check, Close } from '@element-plus/icons-vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { SkcTag } from '@/types/knows/SkcTag';
import type { SkcType } from '@/views/back_console/skc_know/skctype/utils/skctype';
import farmClientUtils from '@/hook/farmClientUtils';
import type { SkcTagCategory } from '@/views/back_console/skc_know/skctagcategory/utils/skctagcategory';
import Skctag_short_menu from '@/views/back_console/skc_know/skctag/skctag_short_menu.vue';
import farmJsonUtils from '@/hook/farmJsonUtils';

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
// 标签分级（与后端 FarmTagLevelEnum 对齐；顺序按 priority 升序）
const TAG_LEVELS: Array<{ name: string; title: string }> = [
  { name: 'DOMAIN', title: '领域' },
  { name: 'ENTITY', title: '实体' },
  { name: 'SCENE', title: '场景' },
  { name: 'MANAGE', title: '管理' },
];

// 等级中文显示：taglevel 为空表示该类别"未分级"，显示「未分级」
const tagLevelLabel = (level?: string): string => {
  if (!level) return '未分级';
  return TAG_LEVELS.find(lv => lv.name === level)?.title ?? level;
};

const searchKey = ref('');
const activeTab = ref('ALL'); // 'ALL' | 'DOMAIN' | 'ENTITY' | 'SCENE' | 'MANAGE'
const loadingFlag = ref(false);
const categoryTags = reactive([]) as Array<SkcTagCategory>; // 主列表：每 category 含 tagdtos
const appmodelGroups = reactive([]) as Array<SkcTagCategory>; // 业务相关：命中 appmodels 的类别（含全量 tagdtos）
const typeGroups = reactive([]) as Array<SkcTagCategory>;     // 分类相关：命中 typeids 的类别（仅命中标签）
/**
 * 运行期外部注入的分类 id 列表；当父组件调 loadTypeTags(ids) 传进来时覆盖 props.knowTypes 的 id 提取逻辑，
 * 用于"知识创建"流程 —— 那时 knowTypes reactive 数组还没有值，但用户已经在分类表单选好了分类。
 */
const runtimeTypeids = ref<string[] | null>(null);
const chooseTags = reactive([]) as Array<SkcTag>;
// "自定义标签"候选：由后端 /api/wtag/categoryTags 根据 cdtag 开关+输入无匹配等条件下发；null 表示不展示。
const customTag = ref<SkcTag | null>(null);
const dialogChooseTagVisible = ref(false);
const lastSearchTagRef = ref(''); // 上一次检索关键字
let searchInterval: number | null = null;

const props = defineProps({
  catgoryAppmodels: {
    type: Array<string>,
    required: false
  },
  showAi: {
    type: Boolean,
    required: false,
    default: true,
  },
  showQuery: {
    type: Boolean,
    required: false,
    default: true,
  },
  knowTags: {
    type: Array as () => SkcTag[],
    required: true,
    default: () => []
  },
  knowTypes: {
    type: Array as () => SkcType[],
    required: true,
    default: () => []
  },
  content: {
    type: String,
    required: false,
    default: ''
  },
  isShowForm: {
    type: Boolean,
    required: false,
    default: true
  },
  openWinChooseHandle: {
    type: Function, //(Array<SkcTag>) 弹出框中点击确定的回调
    required: false,
  },
});

/**
 * 打开标签选择窗口
 */
const openTagsChooseWin = () => {
  dialogChooseTagVisible.value = true;
  loadCategoryTags();
};

/**
 * 确定 -> 关窗并回传
 */
const openWinChooseTag = () => {
  dialogChooseTagVisible.value = false;
  if (props.openWinChooseHandle) {
    props.openWinChooseHandle(chooseTags);
  }
};

/**
 * AI 完形填空回填：把 AI 给出的 tagkey 列表转换为标签并加入待选区
 */
const loadTags = (choosetags: string) => {
  const tagKeys = farmJsonUtils.jsonToArray(choosetags) as Array<string>;
  if (tagKeys) {
    farmClientUtils.postList('api/wtag/tags', { ids: tagKeys }, (list: []) => {
      for (const tag of list as Array<SkcTag>) {
        chooseTag({
          name: tag.name,
          tagkey: tag.tagkey,
          type: tag.type,
          taglevel: tag.taglevel
        }, true);
      }
    });
  }
};

/**
 * 清空待选区
 */
const clearChooseTag = () => {
  chooseTags.length = 0;
};

/**
 * 切换 tab —— 用 watch 响应 activeTab 变化；
 * 同时重置搜索去抖标记，保证切 tab 时以当前关键字重新拉取，而不被"关键字没变"的判断挡掉。
 */
watch(activeTab, () => {
  lastSearchTagRef.value = searchKey.value;
  // 切 tab 时清空自定义候选：虽然模板层已用 activeTab === 'ALL' 守着，但状态清干净更稳，
  // 避免在下次 loadCategoryTags 返回前短暂残留旧值。
  customTag.value = null;
  loadCategoryTags();
});

/**
 * 清空搜索框
 */
const clearSearchKey = () => {
  searchKey.value = '';
  lastSearchTagRef.value = '';
  loadCategoryTags();
};

/**
 * 搜索（回车 / 定时器触发）
 */
const searchTag = () => {
  if (lastSearchTagRef.value !== searchKey.value && !loadingFlag.value) {
    lastSearchTagRef.value = searchKey.value;
    loadCategoryTags();
  }
};

const startAutoSearch = () => {
  if (searchInterval !== null) return;
  searchInterval = window.setInterval(() => {
    searchTag();
  }, 800);
};
const stopAutoSearch = () => {
  if (searchInterval !== null) {
    clearInterval(searchInterval);
    searchInterval = null;
  }
};

/**
 * 添加/移除待选标签
 * @param isChoose true 加入待选区；false 从待选区移除
 */
const chooseTag = (tag: SkcTag, isChoose: boolean) => {
  if (isChoose) {
    delTagToChoose(tag);
    chooseTags.push(tag);
  } else {
    delTagToChoose(tag);
  }
};

const delTagToChoose = (tag: SkcTag) => {
  // 用 tagkey 匹配（业务主键）；对无 tagkey 的兜底才回落到 name
  const key = tag.tagkey;
  const index = key
    ? chooseTags.findIndex(t => t.tagkey === key)
    : chooseTags.findIndex(t => t.name === tag.name);
  if (index !== -1) {
    chooseTags.splice(index, 1);
  }
};

// 某标签是否已在待选区（用于芯片选中态）
const isSelected = (tag: SkcTag): boolean => {
  const key = tag.tagkey;
  return key
    ? chooseTags.some(t => t.tagkey === key)
    : chooseTags.some(t => t.name === tag.name);
};

// 点击芯片：已选则移除，未选则加入（command-palette 式切换）
const toggleTag = (tag: SkcTag) => {
  chooseTag(tag, !isSelected(tag));
};

// 标签等级配色：基于知识分级图例色加深（白字可读性 + 四级区分度）；
// 蓝系=领域(中蓝)/实体(深蓝)，灰系=场景(石板灰蓝)/管理(中性灰)；
// 等级标识(类别名前)与已选标签共用这一套底色，文字统一白色；
// 未分级系统标签用默认节点色(#8e9ed7)，自定义标签(type=3)用浅灰与管理灰区分。
const GRAPH_LEVEL_BG_MAP: Record<string, string> = {
  DOMAIN: '#5b8dd9', // 领域-中蓝（浅色 #a8c0e0 加深）
  ENTITY: '#1e5fb0', // 实体-深蓝（同分级图例）
  SCENE: '#7d8aa5',  // 场景-石板灰蓝（浅色 #c2c8d2 加深，带蓝调与管理中性灰区分）
  MANAGE: '#909399', // 管理-中性灰（同分级图例）
};

// 等级标记样式：不用标签外壳，只保留等级色文字（最简洁）；未分级用中性灰弱化。返回对象供 :style 绑定。
const tagLevelStyle = (level?: string) => {
  const c = level ? GRAPH_LEVEL_BG_MAP[level] : null;
  return { color: c || 'var(--el-text-color-secondary)' };
};

// 已选列表标签配色：等级实心底 + 白字，tooltip 标明等级（已选列表是结果展示，实心更直观）；
// 未分级系统标签用默认节点色(#8e9ed7)，自定义标签(type=3)用浅灰与管理灰区分。
const selectedTagStyle = (tag: SkcTag) => {
  if (tag.type === '3') {
    return { backgroundColor: '#b1b3b8', borderColor: '#b1b3b8', color: '#ffffff' };
  }
  const bg = (tag.taglevel && GRAPH_LEVEL_BG_MAP[tag.taglevel]) || '#8e9ed7';
  return { backgroundColor: bg, borderColor: bg, color: '#ffffff' };
};

// 选择区候选芯片的选中回显：轻量样式——白底 + 等级色边框 + 深色文字（实心底多选时太乱）；
// 等级色与已选列表/等级标识同源(GRAPH_LEVEL_BG_MAP)，未分级标签回退主色边框表示"已选中"。
const candidateChipStyle = (tag: SkcTag) => {
  if (!isSelected(tag)) return {};
  const c = (tag.taglevel && GRAPH_LEVEL_BG_MAP[tag.taglevel]) || 'var(--el-color-primary)';
  return { backgroundColor: '#ffffff', borderColor: c, color: 'var(--el-text-color-regular)' };
};

// 已选标签 tooltip：标明标签等级，消除"管理灰 vs 自定义灰"等同色歧义
const selectedTagTitle = (tag: SkcTag): string => {
  if (tag.type === '3') return '自定义标签（不设分级）';
  return tag.taglevel ? tagLevelLabel(tag.taglevel) + '标签' : '未分级标签（不设分级）';
};

/**
 * 拉取当前 Tab + 搜索关键字下的类别及其标签
 * "全部" tab 下：
 *   - 若外部传入 catgoryAppmodels，作为 appmodels 传给后端；命中类别以"业务相关"分组单独前置展示
 *   - 若外部传入 knowTypes，抽取其 id 列表作为 typeids；命中标签按类别聚合以"分类相关"分组单独前置展示
 * 二者均不再作为过滤/排序条件影响主列表 categories
 */
const loadCategoryTags = () => {
  const isAllTab = activeTab.value === 'ALL';
  const key = searchKey.value ? searchKey.value.trim() : '';
  const taglevel = isAllTab ? '' : activeTab.value;
  const appmodels = (isAllTab && props.catgoryAppmodels && props.catgoryAppmodels.length > 0)
    ? [...props.catgoryAppmodels] : [];
  const typeids = isAllTab
    ? (runtimeTypeids.value !== null
        ? runtimeTypeids.value.filter(id => !!id)
        : (props.knowTypes && props.knowTypes.length > 0
            ? props.knowTypes.map(t => t.id).filter((id): id is string => !!id)
            : []))
    : [];
  // 请求发出前先清空自定义候选：避免请求失败时 catch 分支未清、上一次的 customTag 残留在 UI 上（用户改了搜索关键字但页面还显示旧候选）
  customTag.value = null;
  farm2Request.submit('api/wtag/categoryTags', RequestTypeEnum.post, loadingFlag,
    { key, taglevel, appmodels, typeids })
    .then((response: DataResponse) => {
      const data = (response.data || {}) as {
        categories?: Array<SkcTagCategory>;
        appmodelGroups?: Array<SkcTagCategory>;
        typeGroups?: Array<SkcTagCategory>;
        customTag?: SkcTag | null;
      };
      categoryTags.length = 0;
      Object.assign(categoryTags, data.categories || []);
      appmodelGroups.length = 0;
      Object.assign(appmodelGroups, data.appmodelGroups || []);
      typeGroups.length = 0;
      Object.assign(typeGroups, data.typeGroups || []);
      // 后端未下发或明确 null → 不展示自定义候选
      customTag.value = data.customTag ? data.customTag : null;
    }).catch((msg: string) => {
      notice.byError(msg);
    });
};

// 上下文回显：仅当外部传入了 knowTypes 或 catgoryAppmodels 时才展示标题栏 ℹ 图标；
// 优先展示 runtimeTypeids（创建流程外部注入），其次 props.knowTypes（编辑流程）
const ctxTypeNames = computed(() => {
  // 编辑流程：props.knowTypes 里带有 name，直接列出名称
  if (props.knowTypes && props.knowTypes.length > 0) {
    return props.knowTypes.map(t => t.name).filter((n): n is string => !!n);
  }
  // 创建流程：runtimeTypeids 只有 id，没名字 → 用数量占位
  if (runtimeTypeids.value && runtimeTypeids.value.length > 0) {
    return [`当前已选 ${runtimeTypeids.value.length} 个分类`];
  }
  return [] as string[];
});
const ctxAppmodels = computed(() => {
  if (!props.catgoryAppmodels || props.catgoryAppmodels.length === 0) return [] as string[];
  return [...props.catgoryAppmodels];
});
const hasCtxHint = computed(() => ctxTypeNames.value.length > 0 || ctxAppmodels.value.length > 0);

// 向下去重：顶部 typeGroups + appmodelGroups 中已经出现过的 tagkey，从主列表 categoryTags 里剔除；
// 去重后 tagdtos 为空的类别整体隐藏
const topTagkeys = computed(() => {
  const set = new Set<string>();
  for (const g of typeGroups) {
    for (const t of (g.tagdtos || [])) {
      if (t.tagkey) set.add(t.tagkey);
    }
  }
  for (const g of appmodelGroups) {
    for (const t of (g.tagdtos || [])) {
      if (t.tagkey) set.add(t.tagkey);
    }
  }
  return set;
});
const dedupedCategoryTags = computed(() => {
  if (topTagkeys.value.size === 0) return categoryTags;
  const result: Array<SkcTagCategory> = [];
  for (const cat of categoryTags) {
    const kept = (cat.tagdtos || []).filter(t => !t.tagkey || !topTagkeys.value.has(t.tagkey));
    if (kept.length === 0) continue;
    result.push({ ...cat, tagdtos: kept });
  }
  return result;
});
// 推荐区（自定义/分类相关/业务相关）是否有内容；用于控制它与下方全量类别之间的分隔线
const hasTopSections = computed(() => {
  return !!(customTag.value
    || typeGroups.length > 0
    || appmodelGroups.length > 0);
});

const getTags = () => {
  return chooseTags;
};

/**
 * 外部注入分类 id 列表（覆盖 props.knowTypes 的 id 提取）—— 用于"创建知识"流程：
 * 用户在页面上先选分类，父组件把分类 id 传进来，让"分类相关"分组能立刻带出。
 * 传空数组 / null / undefined → 清除注入，回退到 props.knowTypes。
 * 若弹窗已打开，会立即重新加载一次。
 */
const loadTypeTags = (typeids?: Array<string> | null) => {
  if (Array.isArray(typeids)) {
    runtimeTypeids.value = typeids.filter(id => typeof id === 'string' && !!id);
  } else {
    runtimeTypeids.value = null;
  }
  if (dialogChooseTagVisible.value) {
    loadCategoryTags();
  }
};

/**
 * 兼容外部旧调用（老版本会传关键字进来，新版忽略该入参）——按当前 tab 重新加载
 */
const loadSysTags = (...args: Array<string | undefined>) => {
  void args;
  loadCategoryTags();
};

const openWin = (isopen: boolean) => {
  dialogChooseTagVisible.value = isopen;
  if (isopen) {
    loadCategoryTags();
  }
};

onMounted(() => {
  Object.assign(chooseTags, props.knowTags);
  startAutoSearch();
});
onUnmounted(() => {
  stopAutoSearch();
});

// 暴露给父组件（保留原方法名以兼容）
defineExpose({
  getTags, loadSysTags, loadTypeTags, openWin
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
<style scoped>
.tag {
  margin: 4px;
  cursor: pointer;
}

/* ====== 弹窗外部：已选标签展示盒（知识创建页内嵌） ====== */
.selected-box {
  width: 100%;
  min-height: 60px;
  padding: 12px;
  margin-bottom: 10px;
  background-color: #ffffff;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
}

.selected-placeholder {
  color: var(--el-text-color-placeholder);
  font-size: 14px;
  font-weight: 500;
}

/* ====== 搜索框：command-palette 风格，无边框填充式 ====== */
.search-wrap {
  position: relative;
  display: flex;
  align-items: center;
  margin-bottom: 10px;
}

.search-icon {
  position: absolute;
  left: 12px;
  font-size: 16px;
  color: var(--el-text-color-placeholder);
  pointer-events: none;
}

.search-input {
  width: 100%;
  height: 40px;
  padding: 0 36px 0 38px;
  font-size: 14px;
  color: var(--el-text-color-primary);
  background-color: var(--el-bg-color, #ffffff);
  border: 1px solid var(--el-border-color);
  border-radius: 10px;
  outline: none;
  transition: border-color .15s ease, box-shadow .15s ease;
}

.search-input::placeholder {
  color: var(--el-text-color-placeholder);
}

.search-input:focus {
  border-color: var(--el-color-primary);
  box-shadow: 0 0 0 3px var(--el-color-primary-light-8);
}

.search-clear {
  position: absolute;
  right: 8px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  padding: 0;
  border: none;
  border-radius: 50%;
  background: transparent;
  color: var(--el-text-color-placeholder);
  cursor: pointer;
  transition: background-color .15s ease, color .15s ease;
}

.search-clear:hover {
  background-color: var(--el-fill-color);
  color: var(--el-text-color-regular);
}

/* ====== 已选摘要条：固定在搜索框下方 ====== */
.selected-strip {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  min-height: 28px;
  margin-bottom: 10px;
}

.selected-strip-label {
  flex-shrink: 0;
  padding-top: 4px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.selected-strip-label b {
  color: var(--el-color-primary);
  font-weight: 600;
}

.selected-strip-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

/* ====== 芯片（chip）：全圆角、白底浅边；选中=主色实心+白字 ====== */
.chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 24px;
  padding: 0 10px;
  margin: 2px;
  font-size: 12px;
  line-height: 1;
  color: var(--el-text-color-regular);
  background-color: var(--el-bg-color, #ffffff);
  border: 1px solid var(--el-border-color);
  border-radius: 999px;
  cursor: pointer;
  user-select: none;
  transition: background-color .15s ease, color .15s ease, border-color .15s ease, box-shadow .15s ease;
}

.chip:hover {
  border-color: var(--el-color-primary-light-5);
  color: var(--el-color-primary);
  background-color: var(--el-color-primary-light-9);
}

.chip-check {
  font-size: 12px;
}

.chip-selected,
.chip-selected:hover {
  background-color: var(--el-color-primary);
  border-color: var(--el-color-primary);
  color: #ffffff;
  box-shadow: 0 1px 2px rgba(0, 0, 0, .08);
}

/* 已选摘要条里的小芯片 */
.chip-sm {
  height: 24px;
  padding: 0 8px 0 10px;
  margin: 2px 0;
  font-size: 12px;
}

.chip-x {
  font-size: 12px;
  opacity: .8;
}

.chip-x:hover {
  opacity: 1;
}

/* type=3 自定义标签：未选中态用虚线 info 灰，选中仍走主色实心 */
.chip-custom,
.chip-custom:hover {
  border-style: dashed;
  background-color: transparent;
  color: var(--el-color-info);
  border-color: var(--el-color-info-light-5);
}

/* ====== 去卡片化：纯平铺 section，靠留白与标题分层 ====== */
.tag-section {
  padding: 10px 2px;
}

.section-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 4px;
}

/* 推荐分组标题：与普通类别名同样的字号/字重/颜色，靠图标区分，保持层级一致 */
.section-title {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.section-title .el-icon {
  font-size: 14px;
  color: var(--el-text-color-secondary);
}

/* 普通类别名 */
.cat-name {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

/* 等级标识：纯文字（无标签外壳），颜色由内联 style 按等级覆盖 */
.level-tag {
  flex-shrink: 0;
  font-size: 12px;
  font-weight: 600;
  line-height: 1.5;
}

.section-body {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
}

/* 推荐区与全量类别区之间的淡分隔线 */
.section-divider {
  height: 1px;
  background-color: var(--el-border-color-lighter);
  margin: 6px 2px;
}

/* 推荐分组内的子类别行 */
.ctx-line {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  width: 100%;
  padding: 2px 0;
}

.ctx-cat {
  flex-shrink: 0;
  min-width: 64px;
  font-size: 12px;
  font-weight: 500;
  color: var(--el-text-color-secondary);
  margin-right: 8px;
}

/* ====== Tabs / 滚动区 ====== */
.tag-tabs {
  margin-bottom: 4px;
}

.tag-groups-scroll {
  max-height: 400px;
  overflow-y: auto;
  padding: 4px 6px 4px 2px;
  margin-bottom: 4px;
}

.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  color: var(--el-text-color-placeholder);
  padding: 48px 0;
  font-size: 13px;
}

.empty-icon {
  font-size: 28px;
  opacity: .4;
}

/* ====== 底部操作栏：右对齐按钮 ====== */
.choose-bar {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  padding-top: 12px;
  border-top: 1px solid var(--el-border-color-lighter);
}
</style>
