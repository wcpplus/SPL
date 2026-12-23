<template>
  <el-container>
    <el-header>
      <!--导航条 -->
      <Data_navigate></Data_navigate>
    </el-header>
    <!--底部留白20px，与导航条下方的间距对称-->
    <el-main style="padding-bottom: 20px;">
      <el-container>
        <el-aside width="200px" style="padding-left: 20px;padding-bottom: 56px;">
          <!--维度切换（职级为子菜单：直接列出序列，点序列即看其职级）-->
          <el-menu class="dim-menu" :default-active="activeMenuIndex" @select="dimSelect" style="height: 100%;border-radius: 10px;padding-left: 8px;">
            <template v-for="d in dims" :key="d.key">
              <el-sub-menu v-if="d.key === 'level'" index="level">
                <template #title>
                  <span class="dim-title">{{ d.title }}</span>
                </template>
                <el-menu-item v-for="s in activeSeriesList" :key="s.ID" :index="'level:' + s.ID">
                  <span class="dim-title">{{ s.NAME }}</span>
                  <span class="dim-count">{{ levelCounts[s.ID] ?? '' }}</span>
                </el-menu-item>
                <el-menu-item v-if="activeSeriesList.length === 0" index="level:empty" disabled>
                  <span class="dim-title" style="color: var(--el-text-color-secondary);">暂无序列</span>
                </el-menu-item>
              </el-sub-menu>
              <el-menu-item v-else :index="d.key">
                <span class="dim-title">{{ d.title }}</span>
                <span class="dim-count">{{ dimCounts[d.key] ?? '' }}</span>
              </el-menu-item>
            </template>
          </el-menu>
        </el-aside>
        <!--维度维护区（切换维度/序列即重建表格组件）-->
        <Dim_table :key="currentDim.key + ':' + currentSeriesId" :dim="currentDim" :nameMaps="nameMaps"
          :seriesId="currentSeriesId">
        </Dim_table>
      </el-container>
    </el-main>
  </el-container>
</template>
<script setup lang="ts">
import Data_navigate from '@/components/datas/data_navigate.vue';
import { computed, onMounted, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import type { DataResult } from '@/types/commons/DataResult';
import Dim_table, { type DimConfig } from './components/dim_table.vue';
import Hrseries_form_data from './components/hrseries_form_data.vue';
import Hrgrade_form_data from './components/hrgrade_form_data.vue';
import Hrlevel_form_data from './components/hrlevel_form_data.vue';
import Hrduty_form_data from './components/hrduty_form_data.vue';
import { provideEventBus } from '@/hook/useEventBus';
import { MittKeysEnum } from './utils/mittKeys';
//---------------------------------------------------------
//路由信息：
// {
//     path: "hrsetting",
//     name: "hrsetting_page",
//     component: () => import("@/views/back_console/hr/hrsetting/hrsetting_page.vue"),
//     meta: { title: "HR基础设置" },
//   },
//---------------------------------------------------------
const eventBus = provideEventBus();//事件总线（创建+provide+卸载自动清理）

//维度配置（序列/职等/职级/职务 共用一个维护区）
const dims: DimConfig[] = [
  {
    key: 'series', title: '岗位序列', api: 'api/hrseries', queryPlaceholder: '名称|编码',
    openEvent: 'hr_open_series_form', formComp: Hrseries_form_data,
    columns: [
      { prop: 'NAME', label: '名称', width: 180, sortable: true },
      { prop: 'CODE', label: '编码', width: 120, sortable: true },
      { prop: 'SORTCODE', label: '排序', width: 80, sortable: true },
      { prop: 'STATE', label: '状态', width: 80, formatter: 'state' },
      { prop: 'NOTE', label: '备注', width: 200 },
    ]
  },
  {
    key: 'grade', title: '职等', api: 'api/hrgrade', queryPlaceholder: '名称|编码',
    openEvent: 'hr_open_grade_form', formComp: Hrgrade_form_data,
    columns: [
      { prop: 'NAME', label: '名称', width: 180, sortable: true },
      { prop: 'CODE', label: '编码', width: 120, sortable: true },
      { prop: 'LEVELNUM', label: '职等数值', width: 100, sortable: true },
      { prop: 'STATE', label: '状态', width: 80, formatter: 'state' },
      { prop: 'NOTE', label: '备注', width: 200 },
    ]
  },
  {
    key: 'level', title: '职级', api: 'api/hrlevel', queryPlaceholder: '名称|编码',
    openEvent: 'hr_open_level_form', formComp: Hrlevel_form_data,
    columns: [
      { prop: 'NAME', label: '名称', width: 160, sortable: true },
      { prop: 'CODE', label: '编码', width: 100, sortable: true },
      { prop: 'SERIESID', label: '所属序列', width: 120, formatter: 'series' },
      { prop: 'GRADEID', label: '对应职等', width: 120, formatter: 'grade' },
      { prop: 'SORTCODE', label: '序列内排序', width: 100, sortable: true },
      { prop: 'STATE', label: '状态', width: 80, formatter: 'state' },
      { prop: 'NOTE', label: '备注', width: 160 },
    ]
  },
  {
    key: 'duty', title: '职务', api: 'api/hrduty', queryPlaceholder: '名称|编码',
    openEvent: 'hr_open_duty_form', formComp: Hrduty_form_data,
    columns: [
      { prop: 'NAME', label: '名称', width: 180, sortable: true },
      { prop: 'CODE', label: '编码', width: 120, sortable: true },
      { prop: 'GRADENAME', label: '职等', width: 120, sortable: true },
      { prop: 'STATE', label: '状态', width: 80, formatter: 'state' },
      { prop: 'NOTE', label: '备注', width: 200 },
    ]
  },
];

const currentDimKey = ref('series');//当前维度
const currentSeriesId = ref('');//职级维度：左侧菜单选中的序列
const currentDim = computed(() => dims.find(d => d.key === currentDimKey.value) as DimConfig);
//菜单高亮项（职级维度高亮到具体序列）
const activeMenuIndex = computed(() => currentDimKey.value === 'level' ? 'level:' + currentSeriesId.value : currentDimKey.value);
const dimCounts = reactive({} as { [key: string]: number });//各维度数据总数（菜单角标）
const levelCounts = reactive({} as { [key: string]: number });//各序列的职级数（职级子菜单角标，key=序列ID）
const seriesList = ref<{ ID: string, NAME: string, STATE: string }[]>([]);//序列列表全量（含已删：nameMaps 翻译历史行用）
/**职级子菜单只列有效序列（STATE='1'；已删序列不再出现在子菜单，名称映射仍可翻译历史行） */
const activeSeriesList = computed(() => seriesList.value.filter(s => s.STATE === '1'));
const nameMaps = reactive({ series: {} as { [key: string]: string }, grade: {} as { [key: string]: string } });//名称映射

const dimSelect = (key: string) => {
  if (key.startsWith('level:')) {
    currentDimKey.value = 'level';
    currentSeriesId.value = key.substring('level:'.length);
  } else {
    currentDimKey.value = key;
    currentSeriesId.value = '';
  }
}

/**
 * 加载序列列表（职级子菜单 + 名称映射），并顺带加载各序列的职级数角标
 */
const loadSeriesList = () => {
  farm2Request.search('api/hrseries/query', { page: 1, pageSize: 500, sorts: [{ field: 'SORTCODE', sort_type: 'ASC' }] }, ref(false))
    .then((result: DataResult) => {
      seriesList.value = result.data as { ID: string, NAME: string, STATE: string }[];
      const map: { [key: string]: string } = {};
      for (const row of seriesList.value) { map[row.ID] = row.NAME; }
      nameMaps.series = map;
      loadLevelCounts();
    }).catch((msg: string) => { notice.byError(msg); });
}

/**
 * 加载职等名称映射（职级维度列展示用，小表全量加载）
 */
const loadGradeMap = () => {
  farm2Request.search('api/hrgrade/query', { page: 1, pageSize: 500, sorts: [{ field: 'LEVELNUM', sort_type: 'ASC' }] }, ref(false))
    .then((result: DataResult) => {
      const map: { [key: string]: string } = {};
      for (const row of result.data as { ID: string, NAME: string, LEVELNUM: number }[]) { map[row.ID] = row.NAME + '(' + row.LEVELNUM + ')'; }
      nameMaps.grade = map;
    }).catch((msg: string) => { notice.byError(msg); });
}

/**
 * 加载各序列的职级数（职级子菜单角标，轻量查询只取 totalSize）
 */
const loadLevelCounts = () => {
  for (const s of activeSeriesList.value) {
    farm2Request.search('api/hrlevel/query', { page: 1, pageSize: 1, rules: [{ key: 'SERIESID', value: s.ID, compara: '=' }] }, ref(false))
      .then((result: DataResult) => {
        levelCounts[s.ID] = result.totalSize;
      }).catch((msg: string) => { notice.byError(msg); });
  }
}

/**
 * 初始化各维度数据总数（菜单角标，轻量查询只取 totalSize；职级按序列计数见 loadLevelCounts）；
 * 之后由 dim_table 查询结果经 dim_total_change 事件持续刷新
 */
const loadDimCounts = () => {
  for (const dim of dims) {
    if (dim.key === 'level') {
      continue;
    }
    farm2Request.search(dim.api + '/query', { page: 1, pageSize: 1 }, ref(false))
      .then((result: DataResult) => {
        dimCounts[dim.key] = result.totalSize;
      }).catch((msg: string) => { notice.byError(msg); });
  }
}

onMounted(() => {
  loadSeriesList();
  loadGradeMap();
  loadDimCounts();
  //维度总数变化（增删改/查询后由 dim_table 广播）时刷新菜单角标
  eventBus.on(MittKeysEnum.dim_total_change, (payload) => {
    const p = payload as { key: string, total: number, seriesId?: string };
    //职级：按序列刷新对应子菜单角标
    if (p.key === 'level' && p.seriesId) {
      levelCounts[p.seriesId] = p.total;
      return;
    }
    dimCounts[p.key] = p.total;
    //序列增删后刷新职级子菜单（序列列表+各序列职级数）
    if (p.key === 'series') {
      loadSeriesList();
    }
  });
});
</script>
<style scoped>
/*维度菜单：去掉右边框，用菜单内边距留出视觉间隙
  （el-menu 是 flex 容器且菜单项宽 100%，若给菜单项加 margin/border 会溢出产生滚动条）*/
.dim-menu {
  border-right: none;
  padding: 4px 8px 4px 0;
}

/*维度菜单：标题+数量角标布局*/
.dim-menu .el-menu-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 1px 0;
  border-radius: 0 6px 6px 0;
}

.dim-menu .el-menu-item:hover {
  background-color: var(--el-color-primary-light-9);
}

/*选中态：左侧主题色竖条(inset阴影不占宽度)+浅色背景+加粗，明显区别于未选中项*/
.dim-menu .el-menu-item.is-active {
  box-shadow: inset 3px 0 0 var(--el-color-primary);
  background-color: var(--el-color-primary-light-8);
  font-weight: 600;
}

/*父级（职级）：子项选中时呈现与一级菜单一致的完整高亮（竖条+浅底+加粗），
  因为"当前维度=职级"，序列只是它的参数
  （el-sub-menu__title 是 ElSubMenu 内部元素不带本组件 scope id，需 :deep 穿透）*/
.dim-menu :deep(.el-sub-menu > .el-sub-menu__title) {
  margin: 1px 0;
  border-radius: 0 6px 6px 0;
}

.dim-menu :deep(.el-sub-menu.is-active > .el-sub-menu__title) {
  box-shadow: inset 3px 0 0 var(--el-color-primary);
  background-color: var(--el-color-primary-light-8);
  font-weight: 600;
  color: var(--el-color-primary);
}

/*子节点（序列）轻量选中样式：加粗+主题色，不要竖条/背景（更高特异性覆盖一级菜单选中态）*/
.dim-menu .el-sub-menu .el-menu-item.is-active {
  box-shadow: none;
  background-color: transparent;
  font-weight: 600;
  color: var(--el-color-primary);
}

/*数量角标*/
.dim-count {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  background-color: var(--el-fill-color);
  border-radius: 10px;
  padding: 1px 8px;
  line-height: 16px;
}

.dim-menu .el-menu-item.is-active .dim-count {
  color: var(--el-color-primary);
  background-color: var(--el-color-primary-light-7);
}
</style>
