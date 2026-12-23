<template>
  <el-drawer v-model="isOpenWin" class="farm2-data-form" :with-header="false" size="720px" append-to-body>
    <div class="title">方案引用</div>
    <div class="ref-body">
      <!--当前指标卡片（与目标页绑定指标抽屉同款：浅底+主色竖条）-->
      <div class="ind-target-card">
        <span class="card-bar"></span>
        <span class="card-name">{{ indicatorName }}</span>
        <span class="card-count">被 {{ rows.length }} 个方案引用</span>
      </div>
      <el-table v-if="rows.length > 0" v-loading="loadingFlag" :data="rows" :stripe="true" max-height="100%">
        <el-table-column label="考核方案" min-width="200" fixed="left" show-overflow-tooltip>
          <template #default="scope">
            <!--有方案查询权限=可点跳转（方案页挂载后按 query 自动开设计器）；无权限纯文本兜底-->
            <span v-if="hasPerm('perfProject.query')" class="proj-link"
              @click="goDesigner(scope.row)">{{ scope.row.projectname }}</span>
            <span v-else>{{ scope.row.projectname }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="prokey" label="方案标识" min-width="130" show-overflow-tooltip />
        <el-table-column label="发布状态" width="90" align="center">
          <template #default="scope">
            <el-tag :type="scope.row.pubstate === '1' ? 'primary' : 'info'" effect="plain" size="small">
              {{ scope.row.pubstate === '1' ? '已发布' : '草稿' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="挂接处数" width="90" align="center">
          <template #default="scope">{{ scope.row.gitemcount }}</template>
        </el-table-column>
        <el-table-column label="涉及评价组" min-width="200">
          <template #default="scope">
            <div class="group-tags">
              <el-tag v-for="g in scope.row.groups" :key="g.groupid" size="small" effect="plain"
                :type="g.grouptype === '4' ? 'warning' : 'success'" class="group-tag">
                {{ g.groupname }}
              </el-tag>
            </div>
          </template>
        </el-table-column>
      </el-table>
      <el-empty v-if="!loadingFlag && rows.length === 0" description="暂无方案引用该指标" />
    </div>
  </el-drawer>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//指标"方案引用"抽屉：GET /perfindicator/{id}/refprojects 清单（方案×组明细由后端分装好）。
//方案名点击=路由跳考核项目页并带 designer query，由方案页挂载后自动打开设计器（无 perfProject.query 权限不可点）。
import { ref } from 'vue';
import { useRouter } from 'vue-router';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import { usePermission } from '@/hook/usePermission';
import type { IndicatorRefProject, IndicatorRow } from '../utils/perfindicator';

const { hasPerm } = usePermission();
const router = useRouter();

const isOpenWin = ref(false);
const loadingFlag = ref(false);
const rows = ref<IndicatorRefProject[]>([]);
const indicatorId = ref('');
const indicatorName = ref('');

const loadRows = () => {
  loadingFlag.value = true;
  farm2Request.submit('api/perfindicator/' + indicatorId.value + '/refprojects',
    RequestTypeEnum.get, loadingFlag)
    .then((resp) => {
      rows.value = ((resp.data as unknown as IndicatorRefProject[]) || []);
    })
    .catch((msg: Error) => notice.byError(msg.message))
    .finally(() => { loadingFlag.value = false; });
};

const openWin = (row: Pick<IndicatorRow, 'ID' | 'NAME'>) => {
  indicatorId.value = row.ID;
  indicatorName.value = row.NAME;
  rows.value = [];
  isOpenWin.value = true;
  loadRows();
};

/**跳考核项目页并带 designer query（方案页 onMounted 识别后自动开设计器抽屉） */
const goDesigner = (row: IndicatorRefProject) => {
  router.push({ name: 'perfproject_page', query: { designer: row.projectid } })
    .catch((msg: Error) => notice.byError(msg.message));
};

defineExpose({ openWin });
</script>
<style scoped>
/*标题色块为全局 .farm2-data-form .title；内容包白卡（与绑定指标抽屉同构）。
  定高 flex 列：表格在卡片内部滚动（max-height:100% 才有参照）*/
.ref-body {
  display: flex;
  flex-direction: column;
  height: calc(100vh - 160px);
  margin: 20px;
  padding: 16px;
  background-color: var(--el-bg-color);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
}

.ref-body .el-table {
  flex: 1;
  min-height: 0;
}

/*当前指标卡片：浅底+主色竖条（同 perftarget_indicators_win 卡片语言）*/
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

.proj-link {
  color: var(--el-color-primary);
  cursor: pointer;
}

.proj-link:hover {
  text-decoration: underline;
}

.group-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.group-tag {
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
}
</style>
