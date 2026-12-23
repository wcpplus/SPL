<template>
  <el-dialog v-model="isOpenWin" width="min(860px, calc(100vw - 20px))" append-to-body top="6vh" :show-close="true"
    class="user-detail-win">
    <template #header>
      <div class="detail-header">
        <span style="font-size: 16px; font-weight: 600;">用户详情</span>
        <el-button v-if="!bizReadonly && suggestAction && actionPerm" size="small" type="primary"
          @click="doSuggest">{{ actionText }}</el-button>
      </div>
    </template>
    <div v-loading="isLoading">
      <!--人物横幅：头像 + 姓名/登录名/状态/类型 + 当前任职关键信息一行（明细在"概览"页签）-->
      <div class="person-banner">
        <el-avatar :size="64" :src="avatarError ? '' : farmFileUtils.getUserIcon(user.PHOTOID)"
          @error="() => { avatarError = true; return true; }" class="pb-avatar">
          {{ avatarText }}
        </el-avatar>
        <div class="pb-main">
          <div class="pb-name-row">
            <span class="pb-name">{{ user.NAME }}</span>
            <span class="pb-login">@{{ user.LOGINNAME }}</span>
            <el-tag :type="user.STATE === '1' ? 'success' : 'info'" size="small">{{ stateText(user.STATE) }}</el-tag>
            <el-tag type="primary" size="small" effect="plain">{{ typeText(user.TYPE) }}</el-tag>
          </div>
          <div v-if="currentMain" class="pb-meta">
            <span class="pb-pos">{{ currentMain.POSITIONNAME }}</span>
            <span class="pb-sep">·</span><span>{{ user.ORGNAME || '—' }}</span>
            <span class="pb-sep">·</span><span>{{ currentMain.SERIESNAME || '—' }}</span>
            <span class="pb-sep">·</span><span>{{ currentMain.LEVELNAME || '—' }}</span>
            <template v-if="currentMain.DUTYNAME"><span class="pb-sep">·</span><span>{{ currentMain.DUTYNAME }}</span></template>
          </div>
          <div v-else class="pb-meta"><el-tag type="danger" size="small" effect="plain">未任职</el-tag></div>
          <div v-if="currentMain && currentEmpRecord" class="pb-sub">
            生效 {{ formatDate(currentEmpRecord.STARTDATE) }} · {{ formatChangeType(currentEmpRecord.CHANGETYPE) }}
          </div>
        </div>
      </div>
      <!--详情页签：概览 / 档案 / 合同 / 任职与生命周期 / 汇报关系；数据开窗时一次性预载-->
      <el-tabs v-model="activeTab" class="detail-tabs">
        <!--概览：当前任职 + 基础信息 + 联系方式（无 localContacts.query 权限不渲染该组）-->
        <el-tab-pane label="概览" name="overview">
          <div class="panel">
            <div class="panel-title">
              <el-icon>
                <Suitcase />
              </el-icon>当前任职
            </div>
            <el-descriptions v-if="currentMain" :column="descColumn" border size="small">
              <el-descriptions-item label="岗位">{{ currentMain.POSITIONNAME }}</el-descriptions-item>
              <el-descriptions-item label="岗位序列">{{ currentMain.SERIESNAME || '—' }}</el-descriptions-item>
              <el-descriptions-item label="职级">{{ currentMain.LEVELNAME || '—' }}</el-descriptions-item>
              <el-descriptions-item label="职务">{{ currentMain.DUTYNAME || '—' }}</el-descriptions-item>
              <el-descriptions-item label="生效日期">{{ formatDate(currentEmpRecord?.STARTDATE || '') }}</el-descriptions-item>
              <el-descriptions-item label="变动类型">{{ formatChangeType(currentEmpRecord?.CHANGETYPE || '') }}</el-descriptions-item>
            </el-descriptions>
            <div v-else class="empty-tip">该用户当前未任职任何岗位</div>
          </div>
          <div class="panel">
            <div class="panel-title">
              <el-icon>
                <Postcard />
              </el-icon>基础信息
            </div>
            <el-descriptions :column="descColumn" border size="small">
              <el-descriptions-item label="登录名">{{ user.LOGINNAME }}</el-descriptions-item>
              <el-descriptions-item label="姓名">{{ user.NAME }}</el-descriptions-item>
              <el-descriptions-item label="组织机构">{{ user.ORGNAME || '—' }}</el-descriptions-item>
              <el-descriptions-item label="类型">{{ typeText(user.TYPE) }}</el-descriptions-item>
              <el-descriptions-item label="状态">{{ stateText(user.STATE) }}</el-descriptions-item>
              <el-descriptions-item label="最近登录">{{ timeText(user.LOGINTIME) }}</el-descriptions-item>
              <el-descriptions-item label="创建时间">{{ timeText(user.CTIME) }}</el-descriptions-item>
              <el-descriptions-item label="备注">{{ user.NOTE || '—' }}</el-descriptions-item>
            </el-descriptions>
          </div>
          <!--联系方式（v0.17.0：IAM 域独立子表；无 localContacts.query 权限不渲染，加载失败静默）-->
          <div class="panel" v-if="contactsPerm">
            <div class="panel-title">
              <el-icon>
                <Iphone />
              </el-icon>联系方式
            </div>
            <el-table v-if="contactRows.length > 0" :data="contactRows" size="small" :stripe="true">
              <el-table-column prop="MODELNAME" label="类型" min-width="70" />
              <el-table-column prop="CONTACT" label="号码/地址" min-width="180" show-overflow-tooltip />
              <el-table-column label="首选" min-width="70" align="center">
                <template #default="scope">
                  <el-tag v-if="scope.row.ISPRIMARY === '1'" type="warning" size="small" disable-transitions>首选</el-tag>
                  <span v-else>—</span>
                </template>
              </el-table-column>
              <el-table-column prop="NOTE" label="备注" min-width="120" show-overflow-tooltip />
            </el-table>
            <div v-else class="empty-tip">暂无联系方式</div>
          </div>
        </el-tab-pane>
        <!--员工档案（只读，按当前发布模板分组展示，分组标题即各档案分组名）；
            入口门控 profileEditPerm：HR 维护权可改任意人，自助权仅本人（详见脚本注释）。
            有档案时按钮经插槽挂首个分组标题行右侧；未建档时由面板空态渲染行内链接，同一入口用于建档-->
        <el-tab-pane label="档案信息" name="profile">
          <Profile_view_panel ref="profilePanelRef">
            <!--有档案：按钮挂首个分组标题行右侧-->
            <template #title-action>
              <el-button v-if="!bizReadonly && profileEditPerm" type="primary" size="small" @click="openProfileEdit">
                <el-icon><EditPen /></el-icon>编辑档案
              </el-button>
            </template>
            <!--未建档：提示语同行追加下划线链接"，立即编辑档案"，无权限时不渲染、只剩纯提示-->
            <template #empty-action>
              <template v-if="!bizReadonly && profileEditPerm">
                ，<el-link type="primary" underline="always" @click="openProfileEdit">立即编辑档案</el-link>
              </template>
            </template>
          </Profile_view_panel>
        </el-tab-pane>
      <!--合同信息（只读台账行；HR 合同权可看任意人，无管理权时仅本人可见，加载失败静默不弹错）-->
      <el-tab-pane v-if="contractPerm" label="合同信息" name="contract">
        <el-table v-if="contractRows.length > 0" :data="contractRows" size="small" :stripe="true">
          <el-table-column prop="CTTYPENAME" label="类型" min-width="90" />
          <el-table-column prop="CTNO" label="合同编号" min-width="120" show-overflow-tooltip />
          <el-table-column prop="CTSTART" label="签订/起始" min-width="95"
            :formatter="(_: unknown, __: unknown, val: string) => contractDic.formatDay(val)" />
          <el-table-column prop="CTEND" label="到期日期" min-width="95"
            :formatter="(_: unknown, __: unknown, val: string) => contractDic.formatDay(val, '无固定期限')" />
          <el-table-column prop="EXPIRESTATUS" label="状态" min-width="90">
            <template #default="scope">
              <el-tag :type="contractDic.expireStatusTag(scope.row.EXPIRESTATUS).type" size="small"
                disable-transitions>{{ contractDic.expireStatusTag(scope.row.EXPIRESTATUS).label }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="附件" min-width="55" align="center">
            <template #default="scope">
              <el-link v-if="(scope.row.FILES || []).length > 0" type="primary" underline="never"
                @click="openContractFiles(scope.row)">
                {{ (scope.row.FILES || []).length }} 个
              </el-link>
              <span v-else>—</span>
            </template>
          </el-table-column>
        </el-table>
        <div v-else class="empty-tip">暂无合同记录</div>
      </el-tab-pane>
      <!--任职与生命周期（横向时间线：任职记录+生命周期事件合并，旧→新从左到右，超宽水平滚动）-->
      <el-tab-pane label="任职与生命周期" name="lifecycle">
        <div class="h-timeline" v-if="mergedTimeline.length > 0">
          <div v-for="entry in mergedTimelineAsc" :key="entry.key" class="h-tl-item">
            <div class="h-tl-date">
              {{ entry.kind === 'emp' ? formatDate(entry.emp!.STARTDATE) : formatDate(entry.lc!.EVENTDATE) }}
            </div>
            <div class="h-tl-axis">
              <span class="h-tl-dot" :class="tlDotClass(entry)"></span>
            </div>
            <div class="h-tl-card" :class="{ 'is-voided': entry.kind === 'emp' ? entry.emp!.STATE === '0' : isVoidLc(entry.lc!) }">
              <!--任职记录节点-->
              <template v-if="entry.kind === 'emp'">
                <div class="h-tl-title">{{ positionName(entry.emp!.POSITIONID) }}</div>
                <div class="h-tl-tags">
                  <el-tag size="small" effect="plain">{{ formatChangeType(entry.emp!.CHANGETYPE) }}</el-tag>
                  <el-tag v-if="isCurrentEmp(entry.emp!)" type="success" size="small">当前</el-tag>
                  <el-tag v-else-if="entry.emp!.STATE === '0'" type="info" size="small">作废</el-tag>
                  <el-tag v-if="entry.emp!.ISMAIN === '1'" size="small" effect="plain" type="warning">主岗</el-tag>
                </div>
                <div class="h-tl-sub">{{ formatDate(entry.emp!.STARTDATE) }} ~ {{ formatEndDate(entry.emp!.ENDDATE) }}</div>
                <div v-if="entry.emp!.NOTE" class="h-tl-note">{{ entry.emp!.NOTE }}</div>
              </template>
              <!--生命周期事件节点-->
              <template v-else>
                <div class="h-tl-title">{{ lcEventText(entry.lc!.EVENT) }}</div>
                <div class="h-tl-tags">
                  <el-tag :type="lcTagType(entry.lc!.EVENT)" size="small">{{ lcEventText(entry.lc!.EVENT) }}</el-tag>
                  <el-tag v-if="entry.lc!.STATE === '0'" type="info" size="small" effect="plain">已作废</el-tag>
                </div>
                <div v-if="entry.lc!.NOTE" class="h-tl-note">{{ entry.lc!.NOTE }}</div>
              </template>
            </div>
          </div>
        </div>
        <div v-else class="empty-tip">暂无任职与生命周期记录</div>
      </el-tab-pane>
      <!--汇报关系（横向时间线：旧→新从左到右，当前关系高亮，超宽水平滚动）-->
      <el-tab-pane label="汇报关系" name="manager">
        <div class="h-timeline" v-if="managerHistory.length > 0">
          <div v-for="row in managerTimelineAsc" :key="row.ID" class="h-tl-item">
            <div class="h-tl-date">{{ formatDate(row.STARTDATE) }}</div>
            <div class="h-tl-axis">
              <span class="h-tl-dot"
                :class="['is-' + (row === currentManager ? 'success' : 'info'), row !== currentManager ? 'is-hollow' : '']"></span>
            </div>
            <div class="h-tl-card" :class="{ 'is-voided': row.STATE === '0' }">
              <div class="h-tl-title">{{ managerName(row.MANAGERKEY) }}</div>
              <div v-if="managerMainLoaded && row.MANAGERKEY !== 'NONE'" class="h-tl-position">
                {{ managerPositionText(row.MANAGERKEY) }}
              </div>
              <div class="h-tl-tags">
                <el-tag v-if="row === currentManager" type="success" size="small" effect="dark">当前</el-tag>
                <el-tag size="small" effect="plain" :type="row.RELTYPE === '1' ? 'info' : 'warning'">
                  {{ row.RELTYPE === '1' ? '自动推导' : '手工指定' }}
                </el-tag>
                <el-tag v-if="row.STATE === '0'" type="info" size="small">作废</el-tag>
              </div>
              <div class="h-tl-sub">{{ formatDate(row.STARTDATE) }} ~ {{ formatEndDate(row.ENDDATE) }}</div>
              <div v-if="row.NOTE" class="h-tl-note">{{ row.NOTE }}</div>
            </div>
          </div>
        </div>
        <div v-else class="empty-tip">暂无汇报关系</div>
      </el-tab-pane>
      <!--绩效考核（按方案分组的历次结果；本人零门槛，查他人须 perfAnalysis.view；
          lazy 首次激活才加载，避免隐藏页签里图表初始化宽度为 0）-->
      <el-tab-pane v-if="perfTabVisible" label="绩效考核" name="perf" lazy>
        <Perf_person_history_panel :loginname="user.LOGINNAME" />
      </el-tab-pane>
      </el-tabs>
    </div>
  </el-dialog>
  <!--合同附件只读预览（合同信息区块"附件"列点击；嵌套 dialog 须 append-to-body）-->
  <el-dialog v-model="contractFilesWin" title="合同附件" width="min(640px, calc(100vw - 24px))" append-to-body>
    <Profile_file_field v-model="contractFilesIds" :files="contractFilesMetas" :readonly="true" />
  </el-dialog>
  <!--员工档案编辑窗（档案信息页签"编辑档案"入口；保存成功后重开本详情窗并回到档案页签）-->
  <Profile_edit_win ref="profileEditWinRef" />
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//用户详情弹窗（只读档案视角）：顶部人物横幅（头像/姓名/状态/当前任职一行）；
//其下页签收纳全部明细：概览（当前任职+基础信息+联系方式）/ 档案信息 / 合同信息 / 任职与生命周期 / 汇报关系（数据开窗时一次性预载）
//入口：用户管理列表、门户名单"用户详情"、员工视图"我的档案"(biz-readonly)；基础信息用列表行数据，HR 数据实时查询
import { computed, inject, nextTick, reactive, ref } from 'vue';
import type { Emitter, EventType } from 'mitt';
import { usePermission } from '@/hook/usePermission';
import { useDeviceStore } from '@/store/useDeviceStore';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import farmFileUtils from '@/hook/farmFileUtils';
import notice from '@/components/msg/FarmNotice';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { DataResult } from '@/types/commons/DataResult';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import dic from '../utils/dictinarys';
import contractDic from '@/views/back_console/hr/hrcontract/utils/dictinarys';
import Profile_view_panel from '@/views/system/empprofile/components/profile_view_panel.vue';
import Profile_file_field from '@/views/system/empprofile/components/profile_file_field.vue';
import Profile_edit_win from '@/views/system/empprofile/components/profile_edit_win.vue';
import Perf_person_history_panel from '@/views/back_console/perf/components/perf_person_history_panel.vue';

interface UserRow {
  ID: string; LOGINNAME: string; NAME: string; TYPE: string; STATE: string;
  ORGNAME: string; LOGINTIME: string; CTIME: string; NOTE: string; PHOTOID: string;
}
interface EmpRow {
  ID: string; POSITIONID: string; ISMAIN: string; STARTDATE: string; ENDDATE: string;
  CHANGETYPE: string; STATE: string; NOTE: string; CTIME: string;
}
interface ManagerRow {
  ID: string; MANAGERKEY: string; RELTYPE: string; STARTDATE: string; ENDDATE: string; STATE: string; NOTE: string; CTIME: string;
}
interface LifecycleRow {
  ID: string; EVENT: string; EVENTDATE: string; STATE: string; NOTE: string; CTIME: string;
}
interface EmpMainInfo { USERKEY: string; POSITIONID: string; POSITIONNAME: string; SERIESNAME: string; LEVELNAME: string; DUTYNAME: string; }

const isOpenWin = ref(false);
const activeTab = ref('overview');//详情页签：overview 概览/profile 档案/contract 合同/lifecycle 任职与生命周期/manager 汇报关系
/**员工档案只读面板实例 */
const profilePanelRef = ref<InstanceType<typeof Profile_view_panel>>();
/**员工档案编辑窗实例（档案信息页签入口） */
const profileEditWinRef = ref<InstanceType<typeof Profile_edit_win>>();
const isLoading = ref(false);
const avatarError = ref(false);
const user = reactive({} as UserRow);//列表行数据（基础信息直接展示，无需再查）
const currentMain = ref<EmpMainInfo | null>(null);//当前主岗富化信息
const lifecycle = ref<LifecycleRow[]>([]);
const empHistory = ref<EmpRow[]>([]);
//合同信息（v0.16.0 台账只读区块；HR 权或本人才渲染、加载失败静默）
const contractRows = ref<{ CTNO: string, CTTYPE: string, CTTYPENAME: string, CTSTART: string, CTEND: string, EXPIRESTATUS: string, FILES?: { id: string, title?: string, filename?: string, exname?: string, filesize?: number }[] }[]>([]);
//合同附件只读预览（复用档案附件组件：卡片/预览/下载）
const contractFilesWin = ref(false);
const contractFilesIds = ref<string[]>([]);
const contractFilesMetas = ref<{ id: string, title?: string, filename?: string, exname?: string, filesize?: number }[]>([]);
const openContractFiles = (row: { FILES?: { id: string, title?: string, filename?: string, exname?: string, filesize?: number }[] }) => {
  contractFilesIds.value = (row.FILES || []).map(f => f.id);
  contractFilesMetas.value = row.FILES || [];
  contractFilesWin.value = true;
}
/**当前登录人信息（自助通道"本人比对"用） */
const userStore = useUserInfoStore();
/**是否查看本人详情（门户"我的档案"PC/移动入口；无 HR 合同权时仅本人能看合同 tab） */
const isSelf = computed(() => !!user.LOGINNAME && user.LOGINNAME === userStore.user?.loginname);
/**合同 tab 门控：HR 合同查询权可看任意人；否则仅本人（自助端点服务端硬取登录名，防越权） */
const contractPerm = computed(() => hasPerm('hrEmpContract.query') || isSelf.value);
/**
 * 档案编辑入口门控（两条通道，与门户/员工管理现有入口各自对齐）：
 * ① hrEmpProfile.edit=HR 维护权，可编辑任意人（员工管理「更新档案」同钥匙）；
 * ② PROFILE_EDIT=员工自助权，后端硬校验只能改本人，故前端再判"查看的就是登录者本人"，
 *   防止在他人详情里出现点了保存必被后端拒绝的假入口（门户卡片「编辑档案」同钥匙）。
 */
const profileEditPerm = computed(() => {
  if (hasPerm('hrEmpProfile.edit')) return true;
  return hasPerm('PROFILE_EDIT') && !!user.LOGINNAME && user.LOGINNAME === userStore.user?.loginname;
});
//联系方式（v0.17.0 只读区块；无权限不渲染、加载失败静默，口径同合同区块）
interface ContactRow {
  ID: string; MODEL: string; MODELNAME: string; CONTACT: string; ISPRIMARY: string; NOTE: string;
}
const contactRows = ref<ContactRow[]>([]);
const contactsPerm = computed(() => hasPerm('localContacts.query'));
const loadContacts = () => {
  if (!hasPerm('localContacts.query')) return;
  const epoch = loadEpoch;
  contactRows.value = [];
  farm2Request.search('api/localcontacts/query', {
    page: 1, pageSize: 100,
    rules: [{ key: 'LOGINNAME', value: user.LOGINNAME, compara: '=' }],
    sorts: [{ field: 'ISPRIMARY', sort_type: 'DESC' }, { field: 'CTIME', sort_type: 'ASC' }],
  }, undefined).then((result) => {
    if (epoch !== loadEpoch) return;//过期响应（用户已切到其他人）丢弃
    contactRows.value = result.data as ContactRow[];
  }).catch(() => { });
};
const loadContracts = () => {
  if (!contractPerm.value) return;
  const epoch = loadEpoch;
  contractRows.value = [];
  //HR 通道走台账查询（可查他人）；无管理权的本人走自助端点（后端忽略入参规则、强制登录人过滤）
  const hrAllowed = hasPerm('hrEmpContract.query');
  const url = hrAllowed ? 'api/hrcontract/query' : 'api/hrcontract/mine/query';
  const payload = hrAllowed
    ? {
      page: 1, pageSize: 100,
      rules: [{ key: 'USERKEY', value: user.LOGINNAME, compara: '=' }],
      sorts: [{ field: 'CTSTART', sort_type: 'DESC' }],
    }
    : { page: 1, pageSize: 100, sorts: [{ field: 'CTSTART', sort_type: 'DESC' }] };
  farm2Request.search(url, payload, undefined).then((result) => {
    if (epoch !== loadEpoch) return;
    contractRows.value = result.data as typeof contractRows.value;
  }).catch(() => { });//静默：详情窗被用户管理/员工管理共用，无权限/接口异常不弹错
}
const managerHistory = ref<ManagerRow[]>([]);
const positionMap = ref<{ [key: string]: string }>({});//岗位ID→名称（历史展示用，全量）
const userNameMap = ref<{ [key: string]: string }>({});//登录名→姓名（上级展示用）
const managerMainMap = ref<{ [key: string]: EmpMainInfo }>({});//上级登录名→当前主岗富化（汇报关系 tab 岗位副标题）
const managerMainLoaded = ref(false);//上级岗位富化是否完成（未完成不渲染副标题，避免"无岗"闪烁）
//请求代次：每次开窗/重载自增，过期响应直接丢弃，防快速切换用户时旧数据覆盖新窗口
let loadEpoch = 0;

/**当前有效汇报关系 */
const currentManager = computed(() => managerHistory.value.find(r => r.STATE === '1' && r.ENDDATE === 'NONE'));
/**当前有效任职记录（取生效日期/变动类型，名称用 currentmains 富化结果） */
const currentEmpRecord = computed(() => empHistory.value.find(r => r.STATE === '1' && r.ENDDATE === 'NONE' && r.ISMAIN === '1'));
/**头像加载失败时兜底显示姓名首字 */
const avatarText = computed(() => (user.NAME || user.LOGINNAME || '?').substring(0, 1));

const isCurrentEmp = (row: EmpRow) => row.STATE === '1' && row.ENDDATE === 'NONE';

interface MergedEntry {
  key: string;
  sortDate: string;
  sortTime: string;//分秒创建时间（同日 tie-break）
  kind: 'emp' | 'lc';
  emp?: EmpRow;
  lc?: LifecycleRow;
}
/**合并时间轴：先按业务日期倒序；同日按创建时间 CTIME(yyyyMMddHHmmss) 倒序，还原真实录入先后 */
const mergedTimeline = computed<MergedEntry[]>(() => {
  const entries: MergedEntry[] = [];
  for (const row of empHistory.value) {
    entries.push({ key: 'e' + row.ID, sortDate: row.STARTDATE,
      sortTime: row.CTIME || '', kind: 'emp', emp: row });
  }
  for (const row of lifecycle.value) {
    entries.push({ key: 'l' + row.ID, sortDate: row.EVENTDATE,
      sortTime: row.CTIME || '', kind: 'lc', lc: row });
  }
  entries.sort((a, b) => {
    //日期倒序（新→旧）；同日按分秒创建时间倒序
    const byDate = b.sortDate.localeCompare(a.sortDate);
    if (byDate !== 0) return byDate;
    return b.sortTime.localeCompare(a.sortTime);
  });
  return entries;
});
/**时间轴节点类型：任职 当前success/作废info/其他primary；生命周期 复用事件颜色 */
const empNodeType = (row: EmpRow): 'success' | 'info' | 'primary' =>
  isCurrentEmp(row) ? 'success' : (row.STATE === '0' ? 'info' : 'primary');
const lcNodeType = (row: LifecycleRow): 'warning' | 'success' | 'info' => lcTagType(row.EVENT);
/**生命周期节点是否已作废（作废时空心节点+划线） */
const isVoidLc = (row: LifecycleRow) => row.STATE === '0';
/**横向时间线展示序：时间旧→新（从左到右） */
const mergedTimelineAsc = computed<MergedEntry[]>(() => [...mergedTimeline.value].reverse());
const managerTimelineAsc = computed<ManagerRow[]>(() => [...managerHistory.value].reverse());
/**横向时间线节点圆点样式：色系沿用节点类型，非当前/作废用空心 */
const tlDotClass = (entry: MergedEntry): string[] => {
  const color = entry.kind === 'emp' ? empNodeType(entry.emp!) : lcNodeType(entry.lc!);
  const hollow = entry.kind === 'emp' ? !isCurrentEmp(entry.emp!) : isVoidLc(entry.lc!);
  return ['is-' + color, ...(hollow ? ['is-hollow'] : [])];
};

/**
 * 打开窗口（payload 为用户列表整行数据）
 * @param row 用户列表整行
 * @param tab 初始页签：overview 概览/profile 档案/contract 合同/lifecycle 任职与生命周期/manager 汇报关系
 */
const openWin = (row: UserRow, tab: string = 'overview') => {
  loadEpoch++;
  Object.assign(user, row);
  //门控页签无权时兜底概览，避免 activeTab 指向未渲染页签（合同=hrEmpContract.query 或本人；绩效=本人或 perfAnalysis.view）
  const contractAllowed = tab !== 'contract' || contractPerm.value;
  const perfAllowed = tab !== 'perf' || perfTabVisible.value;
  activeTab.value = contractAllowed && perfAllowed ? tab : 'overview';
  avatarError.value = false;
  currentMain.value = null;
  empHistory.value = [];
  managerHistory.value = [];
  managerMainMap.value = {};
  managerMainLoaded.value = false;
  userNameMap.value = { [row.LOGINNAME]: row.NAME };
  isOpenWin.value = true;
  lifecycle.value = [];
  loadCurrentMain();
  loadLifecycle();
  loadEmpHistory();
  loadManagerHistory();
  loadPositionMap();
  loadContracts();
  loadContacts();
  //首次打开时 el-dialog 内容尚未挂载（ref 为 null），须等 nextTick 再触发档案面板加载
  nextTick(() => profilePanelRef.value?.load(row.LOGINNAME));
}

/**
 * 编辑档案：先关掉本详情窗，再打开档案编辑窗（编辑对象=当前查看人）。
 * 保存成功后由 onSubmitted 重开详情窗并停在档案页签，立即核对改后内容；取消保存则不重开。
 * 用行数据快照传参，避免编辑窗期间 reactive 对象被重置带来的串号。
 */
const openProfileEdit = () => {
  const row: UserRow = { ...user };
  isOpenWin.value = false;
  nextTick(() => {
    profileEditWinRef.value?.openWin({
      userkey: row.LOGINNAME,
      username: row.NAME,
      onSubmitted: () => openWin(row, 'profile'),
    });
  });
}

/**
 * 当前主岗富化（岗位/序列/职级/职务名称）
 */
const loadCurrentMain = () => {
  const epoch = loadEpoch;
  farm2Request.submit('api/hrempposition/currentmains', RequestTypeEnum.post, ref(false), [user.LOGINNAME])
    .then((response: DataResponse) => {
      if (epoch !== loadEpoch) return;
      const rows = (response.data || []) as EmpMainInfo[];
      currentMain.value = rows.length > 0 ? rows[0] : null;
    }).catch(() => { });
}

/**
 * 生命周期事件（入职/转正/离职/退休，按日期倒序；作废记录保留可见）
 */
const loadLifecycle = () => {
  const epoch = loadEpoch;
  farm2Request.search('api/hremplifecycle/query', {
    page: 1, pageSize: 100,
    rules: [{ key: 'USERKEY', value: user.LOGINNAME, compara: '=' }, { key: 'STATE', value: '9', compara: '<>' }],
    sorts: [{ field: 'EVENTDATE', sort_type: 'DESC' }]
  }, ref(false))
    .then((result: DataResult) => {
      if (epoch !== loadEpoch) return;
      lifecycle.value = result.data as LifecycleRow[];
    }).catch(() => { });
}

/**
 * 任职历史（按生效日倒序）
 */
const loadEmpHistory = () => {
  const epoch = loadEpoch;
  farm2Request.search('api/hrempposition/query', {
    page: 1, pageSize: 100,
    rules: [{ key: 'USERKEY', value: user.LOGINNAME, compara: '=' }, { key: 'STATE', value: '9', compara: '<>' }],
    sorts: [{ field: 'STARTDATE', sort_type: 'DESC' }]
  }, isLoading)
    .then((result: DataResult) => {
      if (epoch !== loadEpoch) return;
      empHistory.value = result.data as EmpRow[];
    }).catch((msg: string) => { notice.byError(msg); });
}

/**
 * 汇报关系历史（按生效日倒序），并补齐上级姓名、上级当前岗位
 */
const loadManagerHistory = () => {
  const epoch = loadEpoch;
  farm2Request.search('api/hrempmanager/query', {
    page: 1, pageSize: 100,
    rules: [{ key: 'USERKEY', value: user.LOGINNAME, compara: '=' }, { key: 'STATE', value: '9', compara: '<>' }],
    sorts: [{ field: 'STARTDATE', sort_type: 'DESC' }]
  }, isLoading)
    .then((result: DataResult) => {
      if (epoch !== loadEpoch) return;
      managerHistory.value = result.data as ManagerRow[];
      for (const row of managerHistory.value) {
        resolveUserName(row.MANAGERKEY);
      }
      loadManagerMains();
    }).catch((msg: string) => { notice.byError(msg); });
}

/**
 * 上级当前主岗批量富化：历史中全部上级登录名去重后一次 currentmains 取回。
 * currentmains 只返回有在任主岗者，无岗上级不会出现在结果里（副标题显示"无在岗岗位"）。
 * 注意：取的是上级"当前"岗位，非关系生效当时的历史岗位（台账未存岗位快照）。
 */
const loadManagerMains = () => {
  const epoch = loadEpoch;
  managerMainLoaded.value = false;
  const keys = [...new Set(managerHistory.value
    .map(r => r.MANAGERKEY)
    .filter(k => k && k !== 'NONE'))];
  if (keys.length === 0) {
    managerMainMap.value = {};
    managerMainLoaded.value = true;
    return;
  }
  farm2Request.submit('api/hrempposition/currentmains', RequestTypeEnum.post, ref(false), keys)
    .then((response: DataResponse) => {
      if (epoch !== loadEpoch) return;
      const map: { [key: string]: EmpMainInfo } = {};
      for (const row of (response.data || []) as EmpMainInfo[]) {
        map[row.USERKEY] = row;
      }
      managerMainMap.value = map;
      managerMainLoaded.value = true;
    })
    .catch(() => { });//静默降级：保持 loaded=false，副标题整体不渲染，避免把接口失败误显示成"无在岗岗位"
}

/**
 * 岗位名称映射（全量，历史展示用）
 */
const loadPositionMap = () => {
  const epoch = loadEpoch;
  farm2Request.search('api/hrposition/query', { page: 1, pageSize: 500 }, ref(false))
    .then((result: DataResult) => {
      if (epoch !== loadEpoch) return;
      const map: { [key: string]: string } = {};
      for (const row of result.data as { ID: string, NAME: string }[]) { map[row.ID] = row.NAME; }
      positionMap.value = map;
    }).catch(() => { });
}

/**
 * 登录名→姓名（上级展示用，逐个轻量查询）
 */
const resolveUserName = (loginname: string) => {
  if (!loginname || loginname === 'NONE' || userNameMap.value[loginname]) {
    return;
  }
  const epoch = loadEpoch;
  farm2Request.search('api/localuser/query', { page: 1, pageSize: 1, rules: [{ key: 'LOGINNAME', value: loginname, compara: '=' }] }, ref(false))
    .then((result: DataResult) => {
      if (epoch !== loadEpoch) return;
      const rows = result.data as { LOGINNAME: string, NAME: string }[];
      if (rows.length > 0) {
        userNameMap.value[loginname] = rows[0].NAME;
      }
    }).catch(() => { });
}

//----------展示格式化----------
const stateText = (val: string) => dic.formatSTATE({} as never, {} as never, val);
const typeText = (val: string) => dic.formatTYPE({} as never, {} as never, val);
const timeText = (val: string) => val ? dic.formatTime({} as never, {} as never, val) : '—';
const positionName = (id: string) => positionMap.value[id] || (id === 'NONE' ? '无' : id);
const managerName = (key: string) => {
  if (key === 'NONE') return '无';
  const name = userNameMap.value[key];
  return name ? name + '（' + key + '）' : key;
};
/**上级岗位副标题：岗位名（职务名）；无在任主岗显示"无在岗岗位" */
const managerPositionText = (key: string) => {
  const info = managerMainMap.value[key];
  if (!info) return '无在岗岗位';
  return info.DUTYNAME ? `${info.POSITIONNAME}（${info.DUTYNAME}）` : info.POSITIONNAME;
};
const formatDate = (val: string) => {
  if (!val || val === 'NONE' || val.length !== 8) return val || '—';
  return val.substring(0, 4) + '-' + val.substring(4, 6) + '-' + val.substring(6, 8);
};
const formatEndDate = (val: string) => (!val || val === 'NONE') ? '至今' : formatDate(val);
const formatChangeType = (val: string) => {
  const map: { [key: string]: string } = { '1': '入职', '2': '调岗', '3': '兼职调整', '4': '晋升/降级', '9': '初始化' };
  return map[val] || val || '—';
};

/** 生命周期事件文案/标签类型（1入职 2转正 3离职 4退休） */
const lcEventText = (event: string) => {
  const map: { [key: string]: string } = { '1': '入职', '2': '转正', '3': '离职', '4': '退休' };
  return map[event] || event;
};
const lcTagType = (event: string): 'success' | 'warning' | 'info' => {
  if (event === '1') return 'warning';
  if (event === '2') return 'success';
  return 'info';
};

/**根据生命周期数据推举后续办理（与列表推举规则一致；无记录→入职） */
const suggestAction = computed<'onboard' | 'regularize' | 'transfer' | null>(() => {
  const active = lifecycle.value.filter(r => r.STATE === '1');
  if (active.length === 0) {
    return 'onboard';
  }
  const latest = active.reduce((a, b) => (compareLc(b, a) > 0 ? b : a));
  if (latest.EVENT === '1') return 'regularize';
  if (latest.EVENT === '2') return 'transfer';
  return null;
});
/**进展比较：事件次序（入职<转正<离职/退休）→日期→事件码 */
const compareLc = (a: LifecycleRow, b: LifecycleRow) => {
  const order = (e: string) => (e === '3' || e === '4' ? 3 : parseInt(e));
  let cmp = order(a.EVENT) - order(b.EVENT);
  if (cmp !== 0) return cmp;
  cmp = a.EVENTDATE.localeCompare(b.EVENTDATE);
  if (cmp !== 0) return cmp;
  return a.EVENT.localeCompare(b.EVENT);
};
const ACTION_TEXT: { [key: string]: string } = { onboard: '办理入职', regularize: '办理转正', transfer: '办理调岗' };
const ACTION_PERM: { [key: string]: string } = {
  onboard: 'hrEmpLifecycle.onboard',
  regularize: 'hrEmpLifecycle.regularize',
  transfer: 'hrEmpPosition.assign',
};
const { hasPerm } = usePermission();
/** 窄屏 descriptions 单列（DOM 级解决，不靠 CSS 硬扭固定表格布局） */
const deviceStore = useDeviceStore();
const descColumn = computed(() => (deviceStore.isMobile ? 1 : 2));
/**只读模式（用户管理 IAM 视角）：隐藏头部人事办理按钮，仅查看；员工管理默认可办理 */
const { bizReadonly } = defineProps({
  bizReadonly: { type: Boolean, default: false },
});
const actionPerm = computed(() => {
  const action = suggestAction.value;
  if (!action) return false;
  //调岗允许 assign 或 transfer 任一权限
  return action === 'transfer'
    ? hasPerm('hrEmpPosition.assign') || hasPerm('hrEmpPosition.transfer')
    : hasPerm(ACTION_PERM[action]);
});
const actionText = computed(() => ACTION_TEXT[suggestAction.value || ''] || '');
/**
 * 绩效考核 tab 显隐（与后端服务层硬闸同尺）：
 * 查看本人详情零门槛；查看他人须持 perfAnalysis.view（点码 147，P6-3 报表查看权）
 */
const perfTabVisible = computed(() => {
  const isSelf = !!user.LOGINNAME && user.LOGINNAME === userStore.user?.loginname;
  return isSelf || hasPerm('perfAnalysis.view');
});

/**点击办理：经事件总线通知主页面打开对应表单。
 * eventBus 由后台维护页 provide；只读宿主（门户名单/合同弹窗、我的档案）无此注入，
 * 此时办理按钮本就不渲染，用可选注入避免 Vue “injection not found” 警告 */
const eventBus = inject<Emitter<Record<EventType, unknown>> | null>('eventBus', null);
const doSuggest = () => {
  const action = suggestAction.value;
  if (action) {
    eventBus?.emit('detail_action', { type: action, userkey: user.LOGINNAME, username: user.NAME });
  }
}

/**重新加载（办理成功后由主页面调用刷新详情） */
const reload = () => {
  if (!user.LOGINNAME) return;
  loadEpoch++;
  currentMain.value = null;
  lifecycle.value = [];
  empHistory.value = [];
  managerHistory.value = [];
  managerMainMap.value = {};
  managerMainLoaded.value = false;
  loadCurrentMain();
  loadLifecycle();
  loadEmpHistory();
  loadManagerHistory();
  loadPositionMap();
  loadContracts();
  loadContacts();
  profilePanelRef.value?.load(user.LOGINNAME);
}

defineExpose({ openWin, reload });
</script>
<style scoped>
/*统一 descriptions 列宽：固定表格布局 + label 定宽 + 内容列均分，各面板对齐不参差*/
:deep(.el-descriptions__table) {
  table-layout: fixed;
}
:deep(.el-descriptions__label) {
  width: 120px;
}

/*人物横幅：头像 + 姓名/登录名/状态标签 + 当前任职一行关键信息*/
.person-banner {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 16px 18px;
  border-radius: 10px;
  background: var(--el-fill-color-light);
  margin-bottom: 4px;
}
.pb-avatar {
  flex-shrink: 0;
  background: var(--el-color-primary);
  font-size: 22px;
  font-weight: 600;
}
.pb-main {
  min-width: 0;
}
.pb-name-row {
  display: flex;
  align-items: center;
  gap: 8px;
}
.pb-name {
  font-size: 18px;
  font-weight: 700;
}
.pb-login {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
.pb-meta {
  margin-top: 7px;
  font-size: 13px;
  color: var(--el-text-color-regular);
  display: flex;
  align-items: center;
  flex-wrap: wrap;
}
.pb-pos {
  font-weight: 600;
  color: var(--el-text-color-primary);
}
.pb-sep {
  margin: 0 8px;
  color: var(--el-text-color-placeholder);
}
.pb-sub {
  margin-top: 5px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

/*页签内分区：弹窗整体白底，不再套边框卡，用小标题 + 留白分组*/
.panel {
  padding: 2px 0 2px;
  margin-bottom: 20px;
}
.panel:last-child {
  margin-bottom: 4px;
}

.detail-header {
  display: flex;
  align-items: center;

  .el-button {
    margin-left: auto;
  }
}

.panel-title {
  font-size: 14px;
  font-weight: 600;
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 10px;
}

/*详情页签：概览 / 档案 / 合同 / 任职与生命周期 / 汇报关系（数据开窗时已预载，切签零等待）
  弹窗整体白底，内容区不再套卡片，仅留内容上间距与最小高度，避免切签跳动*/
.detail-tabs {
  margin-top: 6px;
}
.detail-tabs :deep(.el-tabs__header) {
  margin: 0 0 16px;
}
.detail-tabs :deep(.el-tabs__content) {
  min-height: 160px;
}

/*竖向时间线：grid 三列=日期 / 竖轴圆点 / 卡片铺满（任职与生命周期、汇报关系共用）*/
.h-timeline {
  display: flex;
  flex-direction: column;
  padding: 2px 0 0;
}

.h-tl-item {
  display: grid;
  grid-template-columns: 84px 22px minmax(0, 1fr);
  align-items: start;
  min-width: 0;
}

/*日期列：右对齐贴近竖轴，与圆点大致同高*/
.h-tl-date {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  text-align: right;
  padding: 4px 12px 0 0;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/*竖轴列：随卡片高度拉伸，圆点置顶对齐卡片首行；::before 是贯穿竖线*/
.h-tl-axis {
  position: relative;
  width: 22px;
  align-self: stretch;
  display: flex;
  justify-content: center;
  align-items: flex-start;
  padding-top: 5px;
}

.h-tl-axis::before {
  content: '';
  position: absolute;
  left: 50%;
  top: 0;
  bottom: 0;
  width: 2px;
  transform: translateX(-50%);
  background: var(--el-border-color-light);
}

/*竖线在首/末节点的圆点中心截断（圆点中心 y = padding-top 5 + 半径 6 = 11px）；单节点不画线*/
.h-tl-item:first-child .h-tl-axis::before { top: 11px; }
.h-tl-item:last-child .h-tl-axis::before { bottom: auto; height: 11px; }
.h-tl-item:first-child:last-child .h-tl-axis::before { display: none; }

/*节点圆点：色系用 --c 变量，空心时白底+原色描边*/
.h-tl-dot {
  --c: var(--el-color-info);
  position: relative;
  z-index: 1;
  width: 12px;
  height: 12px;
  border-radius: 50%;
  background: var(--c);
  box-sizing: border-box;
}

.h-tl-dot.is-success { --c: var(--el-color-success); }
.h-tl-dot.is-primary { --c: var(--el-color-primary); }
.h-tl-dot.is-warning { --c: var(--el-color-warning); }
.h-tl-dot.is-info { --c: var(--el-color-info); }
.h-tl-dot.is-hollow {
  background: var(--el-bg-color);
  border: 2px solid var(--c);
}

/*节点卡片（右列铺满）：浅灰底+稍深边框，与白底拉开层次；下间距兼作节点间隔并撑高行，使竖轴贯穿相连*/
.h-tl-card {
  margin: 0 0 16px 12px;
  border: 1px solid var(--el-border-color-light);
  border-radius: 6px;
  padding: 10px 12px;
  background: var(--el-fill-color-lighter);
}
.h-tl-item:last-child .h-tl-card {
  margin-bottom: 0;
}

.h-tl-title {
  font-size: 13px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.h-tl-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  margin-top: 6px;
}

.h-tl-position {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin-top: 2px;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.h-tl-sub {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin-top: 6px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.h-tl-note {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin-top: 4px;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

/*作废节点：标题划线弱化*/
.is-voided .h-tl-title {
  text-decoration: line-through;
  color: var(--el-text-color-secondary);
}

.empty-tip {
  color: var(--el-text-color-secondary);
  font-size: 13px;
  padding: 12px 0;
  text-align: center;
}

/*窄屏适配（移动专项走查）：横幅允许换行防姓名被挤成竖排；label 收宽；时间线列收紧*/
@media (max-width: 640px) {
  :deep(.el-descriptions__label) {
    width: 96px;
  }
  .person-banner {
    gap: 12px;
    padding: 12px 14px;
  }
  .pb-name-row {
    flex-wrap: wrap;
    row-gap: 4px;
  }
  .pb-name {
    white-space: nowrap;
    font-size: 17px;
  }
  .pb-login {
    white-space: nowrap;
  }
  .h-tl-item {
    grid-template-columns: 64px 18px minmax(0, 1fr);
  }
  .h-tl-date {
    font-size: 11px;
    padding-right: 8px;
  }
}
</style>

<!--全局（非 scoped）：.el-dialog__body 是 Element Plus 自身元素且经 teleport，scoped 属性选不中；
    用唯一类名 user-detail-win 限定，只影响本弹窗。加大内容边距 + 最小高度，空页签时窗口不回缩-->
<style>
.user-detail-win.el-dialog {
  box-sizing: border-box;
}
.user-detail-win .el-dialog__body {
  padding: 10px 10px 10px;
  min-height: 540px;
  box-sizing: border-box;
}
@media (max-width: 640px) {
  .user-detail-win .el-dialog__body {
    padding: 14px 14px 18px;
    min-height: 320px;
  }
}
</style>
