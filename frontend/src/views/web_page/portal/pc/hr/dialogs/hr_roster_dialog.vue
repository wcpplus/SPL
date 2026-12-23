<template>
  <Portal_list_dialog
    v-model="visible"
    :icon="state.roster.query.preset === 'leaveMonth' ? 'SwitchButton' : 'UserFilled'"
    :title="'快捷员工列表-'+title"
    :subtitle="'仅浏览与行内操作，批量维护请前往管理控制台 · 员工管理'"
    :loading="loading"
    :total-size="total"
    :page="page"
    :page-size="pageSize"
    console-url="/system/hremproster"
    @page-change="onPage"
    @console="goConsole"
  >
    <template #filters>
      <el-input v-model="keyword" placeholder="搜索姓名 / 登录名" clearable @keyup.enter="reload" @clear="reload">
        <template #append><el-button :icon="Search" @click="reload" /></template>
      </el-input>
    </template>

    <div v-if="rows.length">
      <div v-for="r in rows" :key="r.loginname" class="pl-row">
        <span class="pl-avatar">{{ r.name.slice(0, 1) }}</span>
        <div class="pl-main">
          <div class="pl-title">{{ r.name }} <span class="pl-sub-inline">@{{ r.loginname }}</span></div>
          <div class="pl-sub">
            <span>{{ r.orgName || '—' }}</span>
            <span>{{ r.positionName || '—' }}</span>
            <span>{{ r.seriesName || '' }}</span>
            <span>入职 {{ fmtDate(r.entryDate) || '—' }}</span>
          </div>
        </div>
        <span class="pl-tag" :class="tagClass(r.statusCode)">
          <el-tooltip v-if="r.statusCode === '1' && r.entryDate" placement="top" :show-after="150"
            :content="probationTip(r.entryDate)">
            <span class="pl-flag-dot" :class="probationDotClass(r.entryDate)" />
          </el-tooltip>
          {{ r.statusName }}
        </span>
        <span class="pl-actions">
          <el-button text type="primary" size="small" @click="openDetail(r)">用户详情</el-button>
        </span>
      </div>
    </div>
    <div v-else-if="!loading" class="pl-empty">暂无人员</div>
  </Portal_list_dialog>

  <!-- 行内查看：复用用户详情窗口（只读，append-to-body 叠在名单弹窗之上） -->
  <User_detail_win ref="detailRef" biz-readonly />
</template>
<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import { Search } from '@element-plus/icons-vue';
import notice from '@/components/msg/FarmNotice';
import Portal_list_dialog from '../../../components/portal_list_dialog.vue';
import User_detail_win from '@/views/system/localuser/components/user_detail_win.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import portalListService from '../../../service/portalListService';
import { useHrDialogs } from '../useHrDialogs';
import { fmtDate } from '../../../utils/format';
import type { RosterQuery, RosterRow } from '../../../types/portal';

defineOptions({ name: 'HrRosterDialog' });
const router = useRouter();
const { state } = useHrDialogs();

const visible = computed({
  get: () => state.roster.visible,
  set: (v) => { state.roster.visible = v; },
});
const query = computed<RosterQuery>(() => state.roster.query);

const title = computed(() => query.value.title ?? '人员管理');
const keyword = ref('');
const rows = ref<RosterRow[]>([]);
const loading = ref(false);
const total = ref(0);
const page = ref(1);
const pageSize = 10;
const detailRef = ref();

const tagClass = (code: string) =>
  code === '2' ? 'pl-tag-green' : code === '1' ? 'pl-tag-blue' : code === '0' ? 'pl-tag-gray' : 'pl-tag-red';

//---------------- 试用期紧迫度色块（纯前端按入职日算已满月数，管理员直观识别该转正的人） ----------------
/**入职已满整月数（对日：当天日期未到入职日对应日，则当月不计）；无入职日返回 null */
const monthsSinceEntry = (entryDate?: string): number | null => {
  if (!entryDate || entryDate.length !== 8) return null;
  const entry = new Date(+entryDate.slice(0, 4), +entryDate.slice(4, 6) - 1, +entryDate.slice(6, 8));
  const now = new Date();
  let months = (now.getFullYear() - entry.getFullYear()) * 12 + (now.getMonth() - entry.getMonth());
  if (now.getDate() < entry.getDate()) months -= 1;
  return Math.max(0, months);
};
/**
 * 六档色阶（贴合常见 3 月/6 月转正节点）：
 * <1月绿(新人) / 1月青 / 2月蓝 / 3月黄(常见转正点) / 4~5月橙 / ≥6月红(逾期未转正预警)
 */
const probationDotClass = (entryDate?: string): string => {
  const m = monthsSinceEntry(entryDate);
  if (m === null) return '';
  if (m >= 6) return 'pl-dot-red';
  if (m >= 4) return 'pl-dot-orange';
  if (m === 3) return 'pl-dot-yellow';
  if (m === 2) return 'pl-dot-blue';
  if (m === 1) return 'pl-dot-cyan';
  return 'pl-dot-green';
};
const probationTip = (entryDate?: string): string => {
  const m = monthsSinceEntry(entryDate);
  return m === null ? '无入职日期' : m === 0 ? '入职未满 1 个月' : `入职已满 ${m} 个月`;
};

const load = async () => {
  loading.value = true;
  try {
    const res = await portalListService.roster({ ...query.value, keyword: keyword.value, page: page.value, pageSize });
    rows.value = res.data;
    total.value = res.totalSize;
  } finally {
    loading.value = false;
  }
};
const reload = () => { page.value = 1; load(); };
const onPage = (p: number) => { page.value = p; load(); };
/** 行内查看：先按登录名取完整大写行，再以只读打开用户详情窗（与员工视图"我的档案"同一组件；合同信息在详情窗内查看） */
const openDetail = (r: RosterRow) => {
  farm2Request
    .search('api/localuser/query', { page: 1, pageSize: 1, rules: [{ key: 'LOGINNAME', value: r.loginname, compara: '=' }] })
    .then((res) => {
      const row = (res.data ?? [])[0];
      if (row) detailRef.value?.openWin(row);
      else notice.byInfo('未找到该员工的用户信息');
    })
    .catch(() => notice.byError('打开员工详情失败'));
};
/** 关闭门户弹窗并进入后台完整员工管理 */
const goConsole = () => {
  state.roster.visible = false;
  router.push('/system/hremproster');
};

watch(visible, (v) => {
  if (v) {
    keyword.value = query.value.keyword ?? '';
    page.value = query.value.page ?? 1;
    load();
  }
});
</script>
<style scoped>
.pl-avatar{width:38px;height:38px;border-radius:50%;flex:none;display:grid;place-items:center;
  background:#4D70CE;color:#fff;font-weight:700;font-size:15px}
.pl-sub-inline{font-size:12px;color:#909399;font-weight:400;margin-left:4px}
/*试用期紧迫度色块：入职每满月数递进，白环保证在浅蓝标签底上可辨*/
.pl-flag-dot{width:8px;height:8px;border-radius:50%;flex:none;cursor:default;margin-right:6px;
  box-shadow:0 0 0 2px #fff}
.pl-dot-green{background:#3ea571}
.pl-dot-cyan{background:#13b5b1}
.pl-dot-blue{background:#4D70CE}
.pl-dot-yellow{background:#d9a300}
.pl-dot-orange{background:#e6823c}
.pl-dot-red{background:#d5543f}
/* 窄屏去掉行左侧头像圆圈，姓名顶左（用户走查拍板） */
@media (max-width:640px){
  .pl-avatar{display:none}
}
</style>
