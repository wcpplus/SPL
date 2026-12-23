<template>
  <!--池数据查询抽屉（F6-1）：系统无头抽屉范式（farm2-data-form 蓝条+Data_querys+Data_page），
      独立事件总线与页面隔离，父组件以 ref.openWin() 开窗；服务端强制 STATE=1-->
  <el-drawer v-model="isOpenWin" class="farm2-data-form" :append-to-body="true" :with-header="false"
    size="1100px" style="max-width: 90vw;" @opened="onDrawerOpened" @closed="onDrawerClosed">
    <div class="title vw-title">
      <span class="vw-title-text">
        池数据查询
        <span v-if="currentRegister" class="vw-title-reg" :title="'注册Key：' + (currentRegister.REGKEY ?? '')">
          · {{ currentRegister.REGNAME }}
        </span>
      </span>
      <el-button link class="vw-close" title="关闭（ESC）" @click="isOpenWin = false">
        <el-icon size="18"><Close /></el-icon>
      </el-button>
    </div>
    <el-container class="vw-canvas">
      <el-header class="vw-header" style="padding-top: 20px;">
        <Data_querys placeholder="主体键|指标 key|值 key" :isShowQueryPlus="false">
          <div class="vw-filters">
            <el-button v-if="hasPerm('perfDataRegister.add')" type="primary" plain icon="Plus"
              @click="manualWinOpen = true">
              手工录入
            </el-button>
            <el-button v-if="hasPerm('perfDataRegister.delValue')" type="danger" plain icon="Delete"
              :disabled="selection.length === 0" @click="onCancel">
              作废选定（{{ selection.length }}）
            </el-button>
            <el-input v-model="subjectKey" readonly placeholder="人/机构点右侧选择，公司固定 NONE"
              style="width: 210px">
              <template #append>
                <el-button v-if="subjectType === '1'" @click="userChooseRef?.openWin(true)">选人</el-button>
                <el-button v-else-if="subjectType === '2'" @click="orgChooseRef?.openWin(true)">选机构</el-button>
                <!--公司型固定 NONE；未选注册行时主体类型未知，显引导文案而非伪装成 NONE-->
                <el-button v-else-if="subjectType === '3'" disabled>NONE</el-button>
                <el-button v-else disabled>先选注册行</el-button>
              </template>
            </el-input>
            <el-date-picker v-model="dateRange" type="daterange" value-format="YYYYMMDD"
              range-separator="至" start-placeholder="发生日起" end-placeholder="止" style="width: 240px" />
          </div>
        </Data_querys>
      </el-header>
      <el-main>
        <div class="farm2-data-table">
          <el-table v-if="tableReady" v-loading="loading" :data="dataResult.data" stripe
            @selection-change="onSelectionChange" :highlight-current-row="true">
            <el-table-column type="selection" width="52" />
            <el-table-column prop="OCCURDATE" :formatter="(_: unknown, __: unknown, val: string) => dic.formatDate8(val)" label="发生日" width="110" />
            <el-table-column prop="SUBJECTTYPE" :formatter="fmtSubject" label="主体类型" width="90" />
            <el-table-column prop="SUBJECTKEY" label="主体键" min-width="120" show-overflow-tooltip />
            <el-table-column prop="INDKEY" label="指标 key" min-width="140" show-overflow-tooltip />
            <el-table-column prop="VALUEKEY" label="值 key" min-width="100" show-overflow-tooltip />
            <el-table-column label="值" min-width="120">
              <template #default="{ row }">
                <span>{{ row.NUMVAL ?? row.OPTVAL ?? '—' }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="SOURCE" :formatter="fmtSource" label="来源" width="100" />
            <el-table-column prop="RECEIVETIME" :formatter="(_: unknown, __: unknown, val: string) => dic.formatTime14(val)" label="接收时间" width="150" />
            <el-table-column prop="BATCHID" label="批次号" min-width="260" show-overflow-tooltip />
          </el-table>
        </div>
      </el-main>
      <el-footer>
        <Data_page :remoteData="dataResult" />
      </el-footer>
    </el-container>

    <LocaluserChoose ref="userChooseRef" :single="true" :choose-handle="onUserChosen" />
    <OrgChoose ref="orgChooseRef" :choosehandle="onOrgChosen" />
    <!--手工录入（测试造数）：注册行随抽屉锁定为来源行，成功后刷新抽屉列表-->
    <ManualValueWin v-model="manualWinOpen" :register="currentRegister" @success="onSearch()" />
  </el-drawer>
</template>

<script setup lang="ts">
import Data_querys from '@/components/datas/data_querys.vue';
import Data_page from '@/components/datas/data_page.vue';
import LocaluserChoose from '@/views/system/localuser/localuser_choose.vue';
import OrgChoose from '@/components/datas/org_choose.vue';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils';
import { provideEventBus } from '@/hook/useEventBus';
import { usePermission } from '@/hook/usePermission';
import { onBeforeUnmount, onMounted, reactive, ref, computed } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { PageEvent } from '@/types/commons/PageEvent';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import type { DataRule } from '@/types/commons/DataRule';
import dic, { SUBJECT_MAP, SOURCE_MAP } from '../utils/dictinarys';
import {
  searchPoolValues, cancelPoolValues,
  type RegisterRow, type PoolValueRow,
} from '../utils/perfdataregister';
import ManualValueWin from './perfdataregister_manual_win.vue';

//独立总线：查询条/分页事件自消化，不冒到页面总线（否则会触发宿主列表查询）
const eventBus = provideEventBus();
const { hasPerm } = usePermission();
const isOpenWin = ref(false);
/**表格延迟到抽屉打开动画结束（容器有尺寸）才挂载，规避隐藏容器内 el-table 初始化后不渲染行的问题*/
const tableReady = ref(false);
const onDrawerOpened = () => {
  tableReady.value = true;
};
const onDrawerClosed = () => {
  tableReady.value = false;
};
const loading = ref(false);
const userChooseRef = ref();
const orgChooseRef = ref();
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());
const dataQuery: DataQuery = reactive({ rules: [] });
const selection = ref<PoolValueRow[]>([]);
/**来源注册行（列表行内「数据」按钮整行传入，抽屉内锁定不可切换） */
const currentRegister = ref<RegisterRow | null>(null);
const registerId = ref('');
const subjectKey = ref('');
const dateRange = ref<[string, string] | null>(null);
/**手工录入弹窗（测试造数通道，组件内自带表单与校验） */
const manualWinOpen = ref(false);

const subjectType = computed(() => currentRegister.value?.SUBJECTTYPE ?? '');

const fmtSubject = (row: PoolValueRow) => SUBJECT_MAP[row.SUBJECTTYPE] ?? row.SUBJECTTYPE;
const fmtSource = (row: PoolValueRow) => SOURCE_MAP[row.SOURCE] ?? row.SOURCE;

/**固定条件每次整体重建（default 关键字规则由 Data_querys 自行维护，原样保留；清空条件时旧规则同步移除）*/
const applyFixedRules = () => {
  const kept = (dataQuery.rules ?? []).filter((r) => r.key !== 'REGISTERID'
    && r.key !== 'SUBJECTKEY' && r.key !== 'OCCURDATE');
  if (registerId.value) {
    kept.push({ key: 'REGISTERID', value: registerId.value, compara: '=' } as DataRule);
  }
  if (subjectKey.value) {
    kept.push({ key: 'SUBJECTKEY', value: subjectKey.value, compara: '=' } as DataRule);
  }
  if (dateRange.value) {
    kept.push({ key: 'OCCURDATE', value: dateRange.value[0], compara: '>=' } as DataRule);
    kept.push({ key: 'OCCURDATE', value: dateRange.value[1], compara: '<=' } as DataRule);
  }
  dataQuery.rules = kept;
};

const onSearch = async (q?: DataQuery) => {
  Object.assign(dataQuery, q);
  applyFixedRules();
  try {
    const res = await searchPoolValues(dataQuery, loading);
    Object.assign(dataResult, res);
  } catch (e) {
    notice.byError(e instanceof Error ? e.message : String(e));
  }
};

const onUserChosen = (loginnames: string[]) => {
  subjectKey.value = loginnames[0] ?? '';
  onSearch();
};
const onOrgChosen = (org: { id: string; name: string }) => {
  subjectKey.value = org.id;
  onSearch();
};

const onSelectionChange = (rows: PoolValueRow[]) => {
  selection.value = rows;
};

const onCancel = () => {
  ElMessageBox.prompt('作废后数据不再参与取数（软删留痕，物理删只由保留期清理执行），请填写作废原因',
    '作废池数据', { confirmButtonText: '确认作废', cancelButtonText: '取消',
      inputValidator: (v) => (!!v && v.trim().length > 0) || '作废原因必填' })
    .then(async ({ value }) => {
      await cancelPoolValues({ ids: selection.value.map((r) => r.ID), reason: value.trim() });
      ElMessage.success('已作废 ' + selection.value.length + ' 条');
      onSearch();
    })
    .catch(() => { });
};

/**
 * 开窗。唯一入口是列表行内「数据」按钮，整行传入并锁定为本次抽屉的注册行：
 * 按其主体维度初始化主体键（公司=NONE），同时清空上一轮的主体/日期筛选防串台。
 * 先发起查询、后置 isOpenWin 开抽屉，避免 el-table 在过渡动画的零尺寸容器内
 * 接收数据导致内部布局塌缩不渲染（对齐 hrposition_choose_win 成熟范式）。
 */
const openWin = (isOpen: boolean, row?: RegisterRow) => {
  if (!isOpen) {
    isOpenWin.value = false;
    return;
  }
  currentRegister.value = row ?? null;
  registerId.value = row?.ID ?? '';
  subjectKey.value = row?.SUBJECTTYPE === '3' ? 'NONE' : '';
  dateRange.value = null;
  onSearch();
  isOpenWin.value = true;
};
defineExpose({ openWin });

onMounted(() => {
  eventBus.on(PageEvent.data_do_query, (q) => onSearch(q as DataQuery));
});
onBeforeUnmount(() => {
  eventBus.all.clear();
});
</script>

<style scoped>
.vw-title {
  padding-right: 12px;
}
.vw-close {
  margin-left: auto;
  color: #ffffff;
  font-size: 18px;
}
.vw-close:hover {
  color: rgba(255, 255, 255, 0.85);
}
/*工作区定高 flex 列：el-main 自然滚动，空表不出滚动条（同 perfgitem_choose 范式，表格不设固定 height）*/
.vw-canvas {
  height: calc(100vh - 58px);
  background-color: var(--el-farms-win-bg-color);
}
.vw-header {
  height: auto;
  min-height: 60px;
  line-height: normal;
}
/*筛选控件与关键字框同处 Data_querys 右浮动容器，inline-flex 保证同一基线、不折行*/
.vw-filters {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  vertical-align: top;
}
/*标题内锁定注册行名称：不占查询栏空间，长名省略号+悬停看注册Key*/
.vw-title-text {
  display: inline-flex;
  align-items: center;
  min-width: 0;
}
.vw-title-reg {
  margin-left: 6px;
  font-size: 13px;
  font-weight: normal;
  opacity: 0.85;
  max-width: 60vw;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
