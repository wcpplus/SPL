<template>
  <el-dialog v-model="isOpenWin" title="目标对齐" width="680px" append-to-body
     style="background-color: var(--el-skc-theme-body-back-c);">
    <!--当前目标卡片（上下文：在给谁维护对齐）-->
    <div class="align-target-card">
      <span class="card-bar"></span>
      <span class="card-name">{{ targetName }}</span>
      <el-tag size="small" effect="plain" :color="dic.levelColor(targetLevel) + '1A'"
        :style="{ color: dic.levelColor(targetLevel), borderColor: dic.levelColor(targetLevel) }">
        {{ TGTLEVEL_MAP[targetLevel] }}
      </el-tag>
      <span v-if="targetBind" class="card-bind">{{ targetBind }}</span>
    </div>
    <!--新增对齐：点类型按钮即带类型开选择器，选中对端确定后直接提交-->
    <div v-if="hasPerm('perfTalign.add')" class="align-toolbar">
      <el-button type="primary" plain icon="Top"
        @click="openChoose('1')">添加纵向承接</el-button>
      <el-button type="primary" plain icon="Connection"
        @click="openChoose('2')">添加横向协同</el-button>
    </div>
    <div class="align-tip">
      纵向承接=本目标直接支撑对端（跨树补充）；横向协同=两目标联合署名（自动双向两行，删除任一行联动清理）
    </div>
    <!--现有对齐清单-->
    <el-table v-loading="loadingFlag" :data="rows" :stripe="true" max-height="360" style="margin-bottom: 20px;">
      <el-table-column label="类型" width="100">
        <template #default="scope">
          <el-tag size="small" effect="plain" :type="scope.row.ALIGNTYPE === '1' ? 'primary' : 'success'">
            {{ scope.row.ALIGNTYPE === '1' ? '纵向承接' : '横向协同' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="关系" min-width="230">
        <template #default="scope">{{ relationText(scope.row) }}</template>
      </el-table-column>
      <el-table-column label="对端目标" min-width="150" show-overflow-tooltip>
        <template #default="scope">
          <span :class="{ 'peer-disabled': peerState(scope.row) !== '1' }">{{ peerNameOf(scope.row) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="80" fixed="right">
        <template #default="scope">
          <el-button v-if="hasPerm('perfTalign.del')" link type="danger"
            @click="delClick(scope.row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>
    <!--选择对端目标（排除本目标）-->
    <Perftarget_choose ref="chooseRef" :excludeId="targetId" :choosehandle="choosePeerHandle" />
  </el-dialog>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//目标对齐维护弹窗：纵向承接（单行）/横向协同（自动双向两行、删除联动）
import { ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import { usePermission } from '@/hook/usePermission';
import { useEventBus } from '@/hook/useEventBus';
import type { DataResult } from '@/types/commons/DataResult';
import Perftarget_choose from './perftarget_choose.vue';
import dic, { TGTLEVEL_MAP } from '../utils/dictinarys';
import mittKeys from '../utils/mittKeys';

/**对齐行（大写列名+回填） */
interface AlignRow {
  ID: string;
  SRCID: string;
  DSTID: string;
  ALIGNTYPE: string;
  SRCNAME: string;
  DSTNAME: string;
  SRCSTATE: string;
  DSTSTATE: string;
}

const { hasPerm } = usePermission();
const eventBus = useEventBus();
const isOpenWin = ref(false);
const loadingFlag = ref(false);
const rows = ref<AlignRow[]>([]);
const targetId = ref('');
const targetName = ref('');
const targetLevel = ref('1');
const targetBind = ref('');
const chooseRef = ref();

//---------------- 新增（类型按钮带类型开选择器，选好对端"确定"后直接提交） ----------------
const addType = ref('1');

const openChoose = (type: string) => {
  addType.value = type;
  chooseRef.value?.openWin(true);
};

const choosePeerHandle = (peer: { ID: string; NAME: string }) => {
  farm2Request.submit('api/perftalign', RequestTypeEnum.post, loadingFlag, {
    srcid: targetId.value, dstid: peer.ID, aligntype: addType.value,
  })
    .then(() => {
      notice.bySuccess('已添加对齐：' + peer.NAME);
      loadRows();
      eventBus?.emit(mittKeys.talign_changed);
    })
    .catch((msg: Error) => notice.byError(msg.message));
};

//---------------- 清单（横向双行去重：只显示 SRCID=本目标 的那行） ----------------
const loadRows = () => {
  loadingFlag.value = true;
  farm2Request.search('api/perftalign/query', {
    page: 1, pageSize: 200,
    rules: [{ key: 'TARGETID', value: targetId.value, compara: '=' }],
  })
    .then((result: DataResult) => {
      const all = (result.data || []) as unknown as AlignRow[];
      rows.value = all.filter((row) => row.ALIGNTYPE === '1'
        || row.SRCID === targetId.value
        || !all.some((r2) => r2.ALIGNTYPE === '2' && r2.SRCID === targetId.value
          && r2.DSTID === row.SRCID));
    })
    .catch((msg: Error) => notice.byError(msg.message))
    .finally(() => { loadingFlag.value = false; });
};

const peerNameOf = (row: AlignRow): string => {
  return row.SRCID === targetId.value ? row.DSTNAME : row.SRCNAME;
};

const peerState = (row: AlignRow): string => {
  return row.SRCID === targetId.value ? row.DSTSTATE : row.SRCSTATE;
};

const relationText = (row: AlignRow): string => {
  if (row.ALIGNTYPE === '2') {
    return `「${targetName.value}」⇄ 协同 ⇄「${peerNameOf(row)}」`;
  }
  return row.SRCID === targetId.value
    ? `「${targetName.value}」承接→「${peerNameOf(row)}」`
    : `「${peerNameOf(row)}」承接→「${targetName.value}」`;
};

//---------------- 删除 ----------------
const delClick = (row: AlignRow) => {
  const tip = row.ALIGNTYPE === '2'
    ? '删除该横向协同？将同时删除反向行'
    : '删除该纵向承接关系？';
  ElMessageBox.confirm(tip, '确认', { type: 'warning', confirmButtonText: '仍要删除' })
    .then(() => {
      farm2Request.submit('api/perftalign/' + row.ID, RequestTypeEnum.delete, loadingFlag, null)
        .then(() => {
          notice.bySuccess('已删除');
          loadRows();
          eventBus?.emit(mittKeys.talign_changed);
        })
        .catch((msg: Error) => notice.byError(msg.message));
    }).catch(() => { });
};

const openWin = (target: { ID: string; NAME: string; TGTLEVEL?: string; BINDNAME?: string }) => {
  targetId.value = target.ID;
  targetName.value = target.NAME;
  targetLevel.value = target.TGTLEVEL || '1';
  targetBind.value = target.BINDNAME || '';
  addType.value = '1';
  isOpenWin.value = true;
  loadRows();
};

defineExpose({ openWin });
</script>
<style scoped>
/*当前目标卡片：浅底+主色竖条（同档案明细组卡片语言）*/
.align-target-card {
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

.card-bind {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin-left: auto;
}

.align-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 8px;
}

.align-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin-bottom: 12px;
  line-height: 1.5;
}

.peer-disabled {
  color: var(--el-text-color-secondary);
  text-decoration: line-through;
}
</style>
