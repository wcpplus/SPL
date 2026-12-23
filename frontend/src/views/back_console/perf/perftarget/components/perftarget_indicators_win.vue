<template>
  <el-drawer v-model="isOpenWin" class="farm2-data-form" :with-header="false" size="720px" append-to-body>
    <div class="title">绑定指标</div>
    <div class="ind-body">
    <!--当前目标卡片（与对齐维护弹窗同款：浅底+主色竖条）-->
    <div class="ind-target-card">
      <span class="card-bar"></span>
      <span class="card-name">{{ targetName }}</span>
      <span class="card-count">直属绑定 {{ rows.length }} 个</span>
    </div>
    <div v-if="hasPerm('perfIndicator.add')" class="ind-toolbar">
      <el-button type="primary" plain icon="Plus" @click="onAdd">新建指标</el-button>
    </div>
    <el-table v-if="rows.length > 0" v-loading="loadingFlag" :data="rows" :stripe="true"
      max-height="100%">
      <el-table-column label="指标名称" min-width="240" fixed="left" show-overflow-tooltip>
        <template #default="scope">
          <!--tooltip 列内可点文本用 inline span（inline-block/el-link 会在 nowrap .cell 里塌缩）-->
          <span class="ind-name" @click="onEdit(scope.row)">{{ scope.row.NAME }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="INDKEY" label="标识" min-width="160" show-overflow-tooltip />
      <el-table-column label="创建时间" width="110">
        <template #default="scope">{{ indDic.formatDate14(scope.row.CTIME) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="110" fixed="right">
        <template #default="scope">
          <el-button v-if="hasPerm('perfIndicator.edit')" link type="primary" size="small"
            @click="onEdit(scope.row)">编辑</el-button>
          <el-button v-if="hasPerm('perfIndicator.edit')" link type="warning" size="small"
            @click="onUnbind(scope.row)">解绑</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-empty v-if="rows.length === 0" :description="loadingFlag ? '加载中…' : '暂无绑定指标，可点上方新建'" />
    </div>
    <!--新建/编辑指标：TARGETID 预填锁定（openCreate opts），保存后仅刷本抽屉列表并通知宿主刷新计数-->
    <Perfindicator_form_data ref="indFormRef" @saved="onIndSaved" />
  </el-drawer>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//目标页"绑定指标"抽屉（R15/F6a.2）：byTarget 全量列表 + 新建预填锁定 + 行内编辑 + 解绑。
//三触点共用本组件（树表格行/指标数列、地图信息面板）；变更后 emit changed 让宿主刷树与地图计数。
import { ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import { usePermission } from '@/hook/usePermission';
import type { DataResult } from '@/types/commons/DataResult';
import Perfindicator_form_data from '../../perfindicator/components/perfindicator_form_data.vue';
import indDic from '../../perfindicator/utils/dictinarys';
import type { IndicatorRow } from '../../perfindicator/utils/perfindicator';

const emit = defineEmits<{ (e: 'changed', ids: string[]): void }>();
const { hasPerm } = usePermission();

const isOpenWin = ref(false);
const loadingFlag = ref(false);
const rows = ref<IndicatorRow[]>([]);
const targetId = ref('');
const targetName = ref('');
const indFormRef = ref<InstanceType<typeof Perfindicator_form_data>>();

const loadRows = () => {
  loadingFlag.value = true;
  farm2Request.submit('api/perfindicator/byTarget?targetId=' + encodeURIComponent(targetId.value),
    RequestTypeEnum.get, loadingFlag)
    .then((resp) => {
      const result = resp.data as unknown as DataResult;
      rows.value = ((result?.data || []) as unknown as IndicatorRow[]);
    })
    .catch((msg: Error) => notice.byError(msg.message))
    .finally(() => { loadingFlag.value = false; });
};

const openWin = (target: { ID: string; NAME: string }) => {
  targetId.value = target.ID;
  targetName.value = target.NAME;
  isOpenWin.value = true;
  loadRows();
};

const onAdd = () => {
  indFormRef.value?.openCreate({ targetid: targetId.value, targetname: targetName.value, lockTarget: true });
};

const onEdit = (row: IndicatorRow) => {
  indFormRef.value?.openEdit(row.ID);
};

const onUnbind = (row: IndicatorRow) => {
  ElMessageBox.confirm(`确认将指标「${row.NAME}」与目标「${targetName.value}」解绑？`,
    '确认解绑', { type: 'warning', confirmButtonText: '仍要解绑' })
    .then(() => farm2Request.submit('api/perfindicator/' + row.ID + '/unbindTarget',
      RequestTypeEnum.put, loadingFlag))
    .then(() => {
      notice.bySuccess('已解绑');
      loadRows();
      //解绑只影响当前目标
      emit('changed', [targetId.value]);
    })
    .catch((msg: unknown) => {
      //ElMessageBox 取消时 reject('cancel'/'close')，非错误不提示
      if (msg === 'cancel' || msg === 'close') return;
      notice.byError(msg instanceof Error ? msg.message : String(msg));
    });
};

/**指标表单保存（新建或编辑）：刷新抽屉列表；编辑可能改绑到别的目标，新旧两目标计数都通知宿主刷新 */
const onIndSaved = (payload?: { targetid?: string }) => {
  loadRows();
  const newId = payload?.targetid;
  emit('changed', newId && newId !== targetId.value ? [targetId.value, newId] : [targetId.value]);
};

defineExpose({ openWin });
</script>
<style scoped>
/*标题色块为全局 .farm2-data-form .title；内容包白卡（灰底抽屉上收拢目标卡片+工具条+表格）。
  定高 flex 列：表格在卡片内部滚动（max-height:100% 才有参照），目标卡片/工具条固定不跟滚*/
.ind-body {
  display: flex;
  flex-direction: column;
  height: calc(100vh - 160px);
  margin: 20px;
  padding: 16px;
  background-color: var(--el-bg-color);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
}

.ind-body .el-table {
  flex: 1;
  min-height: 0;
}

/*当前目标卡片：浅底+主色竖条（同对齐维护弹窗 align-target-card）*/
.ind-target-card {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 14px;
  margin-bottom: 14px;
  background-color: var(--el-fill-color-light);
  border-radius: 4px;
}

.card-bar {
  width: 4px;
  height: 18px;
  border-radius: 2px;
  background-color: var(--el-color-primary);
}

.card-name {
  font-weight: 600;
  word-break: break-all;
}

.card-count {
  margin-left: auto;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.ind-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 10px;
}

.ind-name {
  color: var(--el-color-primary);
  cursor: pointer;
}

.ind-name:hover {
  text-decoration: underline;
}
</style>
