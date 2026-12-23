<template>
  <el-dialog v-model="isOpenWin" :title="'版本管理 - ' + defineName" width="720px" append-to-body
    :close-on-click-modal="true" style="background-color: var(--el-skc-theme-body-back-c);">
    <div class="version-toolbar">
      <el-button v-if="hasPerm('flowDesign.publish')" type="primary" size="small" icon="Promotion" plain
        @click="publishClick">发布当前草稿</el-button>
      <span class="version-tip">发布即冻结：实例锚定版本快照；引用的内联表单草稿将级联发布</span>
    </div>
    <el-table v-loading="loadingFlag" :data="versions" :stripe="true" max-height="420">
      <el-table-column prop="version" label="版本号" width="120">
        <template #default="scope">
          {{ scope.row.version === 0 ? '草稿' : 'v' + scope.row.version }}
        </template>
      </el-table-column>
      <el-table-column prop="state" label="状态" width="110">
        <template #default="scope">
          <el-tag v-if="scope.row.state === '1'" type="success" size="small">发布</el-tag>
          <el-tag v-else-if="scope.row.state === '0'" type="warning" size="small" effect="plain">草稿</el-tag>
          <el-tag v-else type="info" size="small" effect="plain">历史</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="publishtime" label="发布时间" width="140">
        <template #default="scope">{{ formatTime(scope.row.publishtime) }}</template>
      </el-table-column>
      <el-table-column prop="ctime" label="更新时间">
        <template #default="scope">{{ formatTime(scope.row.etime) }}</template>
      </el-table-column>
      <el-table-column v-if="false" prop="note" label="备注" min-width="120" show-overflow-tooltip />
      <el-table-column label="操作" width="120" fixed="right">
        <template #default="scope">
          <el-button link type="primary" size="small" icon="View"
            @click="viewClick(scope.row)">查看</el-button>
          <el-button v-if="scope.row.state === '1' && hasPerm('flowDesign.save')"
            link type="warning" size="small" @click="resetClick(scope.row)">恢复</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-empty v-if="!loadingFlag && versions.length === 0" description="暂无版本（在设计器中保存草稿后生成）" />

    <!--只读查看版本流程（大窗，只读画布）-->
    <el-dialog v-model="viewOpen" :title="'版本查看 - ' + viewTitle" width="85%" append-to-body
      class="version-view-dialog" :close-on-click-modal="false">
      <div class="version-view-canvas">
        <Flow_progress_canvas :flowjson="viewFlowjson" />
      </div>
    </el-dialog>
    <br /><br />
  </el-dialog>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//流程版本列表：草稿/当前发布/历史三态展示 + 发布当前草稿（结构校验+级联发布内联表单由后端保证）
import { ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import { usePermission } from '@/hook/usePermission';
import Flow_progress_canvas from '@/views/flowcenter/components/flow_progress_canvas.vue';

//版本行为实体 JSON（Jackson 小写字段，非 DataResult 大写行）
interface VersionRow {
  id: string; version: number; state: string; publishtime: string; ctime: string; note: string;
}

const { hasPerm } = usePermission();
const isOpenWin = ref(false);
const loadingFlag = ref(false);
const defineid = ref('');
const defineName = ref('');
const versions = ref<VersionRow[]>([]);

const formatTime = (t: string) =>
  t && t.length === 14 ? `${t.slice(0, 4)}-${t.slice(4, 6)}-${t.slice(6, 8)} ${t.slice(8, 10)}:${t.slice(10, 12)}` : (t || '-');

const loadVersions = () => {
  loadingFlag.value = true;
  farm2Request.submit('api/flowdesign/versions?defineid=' + defineid.value, RequestTypeEnum.get, null, undefined)
    .then((response) => { versions.value = (response.data || []) as VersionRow[]; })
    .catch((msg: string) => notice.byError(msg))
    .finally(() => { loadingFlag.value = false; });
};

/**发布当前草稿：先取草稿再整体提交（校验/级联发布在后端同事务完成） */
const publishClick = () => {
  ElMessageBox.confirm(
    '发布将对流程图做结构校验，并级联发布引用的内联表单草稿。发布后版本冻结，确认发布？',
    '发布确认', { type: 'warning', confirmButtonText: '发布', cancelButtonText: '取消' }
  ).then(() => {
    loadingFlag.value = true;
    farm2Request.submit('api/flowdesign/draft?defineid=' + defineid.value, RequestTypeEnum.get, null, undefined)
      .then((response) => {
        const draft = response.data || {};
        return farm2Request.submit('api/flowdesign/publish?defineid=' + defineid.value,
          RequestTypeEnum.post, null, draft);
      })
      .then((response) => {
        const result = response.data as { version?: number; warnings?: string[] };
        notice.bySuccess('已发布 v' + (result.version ?? ''));
        (result.warnings || []).forEach(w => ElMessage({
          type: 'warning', message: w, duration: 8000, showClose: true,
        }));
        loadVersions();
      })
      .catch((msg: string) => notice.byError(msg))
      .finally(() => { loadingFlag.value = false; });
  }).catch(() => { });
};

//---------------- 查看版本（只读画布） ----------------
const viewOpen = ref(false);
const viewTitle = ref('');
const viewFlowjson = ref<string | null>(null);

const viewClick = (row: VersionRow) => {
  farm2Request.submit('api/flowdesign/version?id=' + row.id, RequestTypeEnum.get, null, undefined)
    .then((response) => {
      const dto = response.data as { flowjson: string };
      viewFlowjson.value = dto?.flowjson || null;
      viewTitle.value = (row.version === 0 ? '草稿' : 'v' + row.version);
      viewOpen.value = true;
    }).catch((msg: string) => notice.byError(msg));
};

//---------------- 重置为当前已发布版本（流程草稿 + 引用表单草稿） ----------------
const resetClick = (row: VersionRow) => {
  ElMessageBox.confirm(
    `将把流程草稿恢复为 v${row.version}（当前已发布版本），并把该流程引用的表单草稿也重置为各自的已发布版本。所有未发布的修改都会丢失，已发布版本不受影响。确认重置？`,
    '重置为已发布版本', { type: 'warning', confirmButtonText: '重置', cancelButtonText: '取消' })
    .then(() => {
      loadingFlag.value = true;
      farm2Request.submit('api/flowdesign/reset?defineid=' + defineid.value,
        RequestTypeEnum.post, null, undefined)
        .then(() => {
          notice.bySuccess('已重置为已发布版本，请在设计器中检查后发布');
          loadVersions();
        })
        .catch((msg: string) => notice.byError(msg))
        .finally(() => { loadingFlag.value = false; });
    }).catch(() => { });
};

const openWin = (opts: { defineid: string; name: string }) => {
  defineid.value = opts.defineid;
  defineName.value = opts.name;
  isOpenWin.value = true;
  loadVersions();
};

defineExpose({ openWin });
</script>
<style scoped>
.version-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
}

.version-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
/*只读画布容器：弹窗内给固定高度（fpc-root 按 100% 填充）*/
.version-view-canvas {
  height: 68vh;
  min-height: 400px;
}
</style>
