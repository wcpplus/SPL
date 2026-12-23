<template>
  <Portal_list_dialog
    v-model="visible"
    icon="AlarmClock"
    :title="'快捷合同列表-'+title"
    subtitle="劳动合同到期预警 · 仅浏览，登记/续签/附件请进合同台账"
    :loading="loading"
    :total-size="total"
    :page="page"
    :page-size="pageSize"
    :console-url="consoleUrl"
    console-text="进入合同台账"
    @page-change="onPage"
    @console="goConsole"
  >
    <template #filters>
      <el-input v-model="keyword" placeholder="搜索姓名 / 登录名 / 合同编号" clearable @keyup.enter="reload" @clear="reload">
        <template #append><el-button :icon="Search" @click="reload" /></template>
      </el-input>
    </template>

    <div v-if="rows.length">
      <div v-for="r in rows" :key="r.userkey+'-'+r.ctNo" class="pl-row">
        <span class="sq-ico"><el-icon class="hi"><Document /></el-icon></span>
        <div class="pl-main">
          <div class="pl-title">{{ r.empName }} <span class="pl-sub-inline">@{{ r.userkey }}</span></div>
          <div class="pl-sub">
            <span>{{ r.orgName || '—' }}</span>
            <span>{{ r.positionName || '—' }}</span>
            <span>{{ r.ctTypeName || '—' }}</span>
            <span>{{ r.ctNo || '—' }}</span>
          </div>
          <div class="pl-sub ct-due">
            <span>到期 {{ fmtDate(r.ctEnd) || '—' }}</span>
            <span :class="r.daysLeft !== null && r.daysLeft <= 7 ? 'ct-urgent' : ''">
              剩 {{ r.daysLeft ?? '—' }} 天
            </span>
          </div>
        </div>
        <span class="pl-tag" :class="expireTag(r.expireStatus).cls">{{ expireTag(r.expireStatus).label }}</span>
        <span class="pl-actions">
          <el-button text type="primary" size="small" :disabled="!r.files?.length" @click="openFiles(r)">预览合同</el-button>
          <el-button text type="primary" size="small" @click="openDetail(r)">用户详情</el-button>
        </span>
      </div>
    </div>
    <div v-else-if="!loading" class="pl-empty">暂无到期合同</div>
  </Portal_list_dialog>

  <!-- 合同附件列表（只读卡片网格，复用档案附件字段；点卡片内预览拉起 File_view_win） -->
  <el-dialog v-model="attachWin" :title="attachTitle" width="min(620px, calc(100vw - 24px))" append-to-body
    class="hr-contract-files-win">
    <Profile_file_field :model-value="attachIds" :files="attachMetas" :readonly="true" />
  </el-dialog>

  <!-- 行内查看：复用用户详情窗口（只读，append-to-body 叠在合同弹窗之上） -->
  <User_detail_win ref="detailRef" biz-readonly />
</template>
<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import { Document, Search } from '@element-plus/icons-vue';
import notice from '@/components/msg/FarmNotice';
import Portal_list_dialog from '../../../components/portal_list_dialog.vue';
import User_detail_win from '@/views/system/localuser/components/user_detail_win.vue';
import Profile_file_field from '@/views/system/empprofile/components/profile_file_field.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import portalListService from '../../../service/portalListService';
import { useHrDialogs } from '../useHrDialogs';
import { fmtDate } from '../../../utils/format';
import type { ContractFile, ContractQuery, ContractRow } from '../../../types/portal';

defineOptions({ name: 'HrContractDialog' });
const router = useRouter();
const { state } = useHrDialogs();

const visible = computed({
  get: () => state.contract.visible,
  set: (v) => { state.contract.visible = v; },
});
const query = computed<ContractQuery>(() => state.contract.query);
const title = computed(() => query.value.title ?? '合同到期提醒');
/** 实际到期档（缺省 30+60 天，与后端兜底一致）；用于“进入合同台账”深链预选 */
const expires = computed(() =>
  query.value.expireStatuses?.length ? query.value.expireStatuses : ['2', '3']);
const consoleUrl = computed(() => `/system/hrcontract?EXPIRE_STATUS=${expires.value.join(',')}`);

const keyword = ref('');
const rows = ref<ContractRow[]>([]);
const loading = ref(false);
const total = ref(0);
const page = ref(1);
const pageSize = 10;
const detailRef = ref();

// 合同附件列表子弹窗（只读网格；无附件按钮禁用不会进入）
const attachWin = ref(false);
const attachTitle = ref('');
const attachIds = ref<string[]>([]);
const attachMetas = ref<ContractFile[]>([]);
const openFiles = (r: ContractRow) => {
  if (!r.files?.length) return;
  attachTitle.value = `合同附件 · ${r.empName}`;
  attachIds.value = r.files.map((f) => f.id);
  attachMetas.value = r.files;
  attachWin.value = true;
};

const expireTag = (code: string): { cls: string; label: string } =>
  code === '2' ? { cls: 'pl-tag-red', label: '30天内到期' } : { cls: 'pl-tag-orange', label: '60天内到期' };

const load = async () => {
  loading.value = true;
  try {
    const res = await portalListService.contracts({ ...query.value, keyword: keyword.value, page: page.value, pageSize });
    rows.value = res.data;
    total.value = res.totalSize;
  } finally {
    loading.value = false;
  }
};
const reload = () => { page.value = 1; load(); };
const onPage = (p: number) => { page.value = p; load(); };
/** 行内查看：先按登录名取完整大写行，再以只读打开用户详情窗（与员工名单同一组件） */
const openDetail = (r: ContractRow) => {
  farm2Request
    .search('api/localuser/query', { page: 1, pageSize: 1, rules: [{ key: 'LOGINNAME', value: r.userkey, compara: '=' }] })
    .then((res) => {
      const row = (res.data ?? [])[0];
      if (row) detailRef.value?.openWin(row);
      else notice.byInfo('未找到该员工的用户信息');
    })
    .catch(() => notice.byError('打开员工详情失败'));
};
/** 关闭门户弹窗并进入后台合同台账（带到期档预选） */
const goConsole = () => {
  state.contract.visible = false;
  router.push(consoleUrl.value);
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
.sq-ico{width:38px;height:38px;border-radius:11px;display:grid;place-items:center;flex:none;
  background:#fdf6ec;color:#c0842a}
.sq-ico .hi{width:19px;height:19px}
.pl-sub-inline{font-size:12px;color:#909399;font-weight:400;margin-left:4px}
.ct-due{margin-top:1px}
.ct-urgent{color:#d5543f;font-weight:600}
/* 窄屏去掉行左侧文档图标，内容顶左（用户走查拍板） */
@media (max-width:640px){
  .sq-ico{display:none}
}
</style>
