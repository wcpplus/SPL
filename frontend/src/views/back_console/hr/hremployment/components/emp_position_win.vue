<template>
  <el-dialog v-model="isOpenWin" width="1000px" append-to-body top="5vh" :show-close="true" style="background: var(--el-skc-theme-body-back-c);"
    class="emp-position-win">
    <template #header>
      <span style="font-size: 16px; font-weight: 600;">用户定岗</span>
    </template>
    <!--身份卡：决策上下文（当前主岗/直属上级一眼可见）-->
    <div class="id-card" v-loading="isLoading">
      <div class="id-avatar">{{ avatarText }}</div>
      <div class="id-main">
        <div class="id-name">{{ username || userkey }}<span class="id-key">{{ userkey }}</span></div>
        <div class="id-tags">
          <span class="id-tag-label">当前主岗</span>
          <el-tag v-if="currentMain" type="success" size="small">{{ currentMainName }}</el-tag>
          <el-tag v-else type="info" size="small">未定岗</el-tag>
          <span class="id-tag-label">直属上级</span>
          <el-tag v-if="currentManagerName" size="small">{{ currentManagerName }}</el-tag>
          <el-tag v-else type="info" size="small">无</el-tag>
        </div>
      </div>
    </div>
    <el-row :gutter="14" style="margin-top: 14px;">
      <!--左侧：定岗/调岗表单（主任务）-->
      <el-col :span="10">
        <div class="panel">
          <div class="panel-title">
            <el-icon>
              <EditPen />
            </el-icon>{{ mode === 'assign' ? '定岗' : '调岗' }}
          </div>
          <el-alert v-if="mode === 'transfer'" type="info" :closable="false" class="mode-tip">
            当前主岗「{{ currentMainName }}」将于新任职生效日前一天自动结束
          </el-alert>
          <el-alert v-else-if="empHistory.length === 0" type="success" :closable="false" class="mode-tip">
            该员工当前无有效主岗，本次操作为首次定岗
          </el-alert>
          <el-alert v-else type="warning" :closable="false" class="mode-tip">
            该员工此前任职已结束，本次为重新定岗
          </el-alert>
          <el-form :model="form" label-width="80px" ref="ruleFormRef" style="margin-top: 12px;">
            <el-form-item label="组织机构" prop="orgid">
              <el-tree-select :key="treeSelectKey" :check-strictly="true" v-model="form.orgid" lazy
                :load="loadOrgTreeNode" :props="orgProps"
                :default-expanded-keys="['NONE', ...localOrgPath]"
                placeholder="请选择组织机构" style="width: 100%;"
                :disabled="presetPosition" @change="orgChange" />
              <div v-if="mode === 'transfer'" style="font-size: 12px; color: var(--el-text-color-secondary);">
                可跨机构选择目标岗位，提交后账号所属机构同步更新
              </div>
            </el-form-item>
            <el-form-item label="岗位" prop="positionid" :rules="v.getRules(true)">
              <el-select v-model="form.positionid" placeholder="请选择该机构下的岗位" filterable style="width: 100%;"
                :disabled="presetPosition || !form.orgid" @change="loadDefaultRoles">
                <el-option v-for="node in orgPositionOptions" :key="node.ID"
                  :label="node.NAME + '（' + node.CODE + '）'" :value="node.ID" />
              </el-select>
            </el-form-item>
            <el-form-item label="变动类型" prop="changetype" :rules="v.getRules(true)">
              <el-select v-model="form.changetype" style="width: 100%;">
                <el-option v-for="node in changeTypeOptions" :key="node.value" :label="node.label"
                  :value="node.value" />
              </el-select>
            </el-form-item>
            <el-form-item label="生效日期" prop="startdate" :rules="v.getRules(true)">
              <el-date-picker v-model="form.startdate" type="date" value-format="YYYYMMDD" placeholder="新任职生效日"
                style="width: 100%;" />
            </el-form-item>
            <el-form-item label="直属上级">
              <div class="form-tip" style="line-height: 20px;">
                由系统按机构负责人（职级感知）自动推导，并随人事变动自动调整；<br>
                如需手工指定，提交后在右侧「汇报关系」中点「换上级」
              </div>
            </el-form-item>
            <el-form-item v-if="defaultRoles.length > 0" label="默认角色">
              <div>
                <el-tag v-for="role in defaultRoles" :key="role.keyid" size="small"
                  style="margin: 0 6px 4px 0;">{{ role.name }}</el-tag>
                <div class="form-tip">保存后自动补齐到员工角色（已存在跳过，只增不收）</div>
              </div>
            </el-form-item>
            <el-form-item label="备注" prop="note" :rules="v.getRules(false, 0, 512)">
              <el-input v-model="form.note" autosize type="textarea" placeholder="变动原因/说明" />
            </el-form-item>
            <el-form-item>
              <el-button type="primary" style="width: 100%;" @click="onSubmitForm(submitData)">
                {{ mode === 'assign' ? '提交定岗' : '提交调岗' }}
              </el-button>
            </el-form-item>
          </el-form>
        </div>
      </el-col>
      <!--右侧：历史记录（参考信息）-->
      <el-col :span="14">
        <!--任职历史（时间轴）-->
        <div class="panel">
          <div class="panel-title">
            <el-icon>
              <Clock />
            </el-icon>任职历史
          </div>
          <div class="timeline-wrap">
            <el-timeline v-if="empHistory.length > 0">
              <el-timeline-item v-for="row in empHistory" :key="row.ID"
                :timestamp="formatDate(row.STARTDATE) + ' ~ ' + formatEndDate(row.ENDDATE)" placement="top"
                :type="isCurrentEmp(row) ? 'success' : (row.STATE === '0' ? 'info' : 'primary')"
                :hollow="!isCurrentEmp(row)">
                <div class="tl-item" :class="{ 'tl-voided': row.STATE === '0' }">
                  <span class="tl-pos">{{ positionName(row.POSITIONID) }}</span>
                  <el-tag size="small" effect="plain" class="tl-tag">{{ formatChangeType(row.CHANGETYPE) }}</el-tag>
                  <el-tag v-if="isCurrentEmp(row)" type="success" size="small" class="tl-tag">当前</el-tag>
                  <el-tag v-else-if="row.STATE === '0'" type="info" size="small" class="tl-tag">作废</el-tag>
                  <el-tag v-if="row.ISMAIN === '1'" size="small" effect="plain" type="warning"
                    class="tl-tag">主岗</el-tag>
                  <span class="tl-actions">
                    <el-button v-if="isCurrentEmp(row)" link type="warning" size="small"
                      @click="endClick(row)">结束</el-button>
                    <el-button v-if="row.STATE === '1'" link type="primary" size="small"
                      @click="correctClick(row)">纠错</el-button>
                    <el-button v-if="!isCurrentEmp(row)" link type="danger" size="small"
                      @click="delEmpClick(row)">删除</el-button>
                  </span>
                  <div v-if="row.NOTE" class="tl-note">{{ row.NOTE }}</div>
                </div>
              </el-timeline-item>
            </el-timeline>
            <div v-else class="empty-tip">暂无任职记录</div>
          </div>
        </div>
        <!--汇报关系（轻量列表）-->
        <div class="panel" style="margin-top: 14px;">
          <div class="panel-title">
            <el-icon>
              <User />
            </el-icon>汇报关系
            <el-button type="primary" link size="small" icon="Switch" class="panel-title-action"
              @click="changeManagerClick">换上级</el-button>
          </div>
          <div v-if="currentManager" class="mgr-current">
            <el-tag type="success" size="small" effect="dark">当前</el-tag>
            <span class="mgr-name">{{ managerName(currentManager.MANAGERKEY) }}</span>
            <el-tag size="small" effect="plain" :type="currentManager.RELTYPE === '1' ? 'info' : 'warning'">
              {{ currentManager.RELTYPE === '1' ? '自动推导' : '手工指定' }}
            </el-tag>
            <span class="mgr-date">{{ formatDate(currentManager.STARTDATE) }} 起</span>
          </div>
          <div v-for="row in managerHistoryList" :key="row.ID" class="mgr-row"
            :class="{ 'tl-voided': row.STATE === '0' }">
            <span class="mgr-name">{{ managerName(row.MANAGERKEY) }}</span>
            <el-tag size="small" effect="plain" :type="row.RELTYPE === '1' ? 'info' : 'warning'">
              {{ row.RELTYPE === '1' ? '自动' : '手工' }}
            </el-tag>
            <span class="mgr-date">{{ formatDate(row.STARTDATE) }} ~ {{ formatEndDate(row.ENDDATE) }}</span>
            <el-tag v-if="row.STATE === '0'" type="info" size="small">作废</el-tag>
            <span style="margin-left: auto;">
              <el-button v-if="row.STATE === '1'" link type="primary" size="small"
                @click="correctManagerClick(row)">纠错</el-button>
              <el-button link type="danger" size="small" @click="delManagerClick(row)">删除</el-button>
            </span>
          </div>
          <div v-if="!currentManager && managerHistoryList.length === 0" class="empty-tip">暂无汇报关系</div>
        </div>
      </el-col>
    </el-row>
  </el-dialog>
  <!--复用的操作弹窗（结束任职/任职纠错/换上级/汇报纠错，事件总线由本窗口 provide）-->
  <Emp_end_form></Emp_end_form>
  <Emp_correct_form></Emp_correct_form>
  <Manager_change_form></Manager_change_form>
  <Manager_correct_form></Manager_correct_form>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//用户定岗大弹窗：身份卡（当前主岗/上级）+ 左侧定岗/调岗表单 + 右侧任职时间轴/汇报关系
//入口：用户管理"定岗"按钮；岗位管理"在岗人数"弹窗（预选岗位）
import { computed, onMounted, reactive, ref } from 'vue';
import v from '@/hook/farmFormValids';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import { ElMessageBox } from 'element-plus';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { DataResult } from '@/types/commons/DataResult';
import dic from '../utils/dictinarys';
import farmClientUtils from '@/hook/farmClientUtils';
import Emp_end_form from './emp_end_form.vue';
import Emp_correct_form from './emp_correct_form.vue';
import Manager_change_form from './manager_change_form.vue';
import Manager_correct_form from './manager_correct_form.vue';
import { provideEventBus } from '@/hook/useEventBus';

interface EmpRow {
  ID: string; POSITIONID: string; ORGID: string; ISMAIN: string; STARTDATE: string; ENDDATE: string;
  CHANGETYPE: string; STATE: string; NOTE: string;
}
interface ManagerRow {
  ID: string; MANAGERKEY: string; RELTYPE: string; STARTDATE: string; ENDDATE: string; STATE: string; NOTE: string;
}
interface OpenPayload {
  userkey: string;
  username?: string;
  positionid?: string;//岗位侧入口预选岗位
  onSubmitted?: () => void;//提交成功后的回调（调用方刷新自身列表）
}

//本窗口私有事件总线（复用的操作弹窗 inject 的就是它）；
//注意：必须用 provideEventBus 的返回值——inject 只向上查找祖先，本组件 inject 不到自己 provide 的总线
const eventBus = provideEventBus();
const ruleFormRef = ref();//表单对象
const isLoading = ref(false);
const isOpenWin = ref(false);
const userkey = ref('');
const username = ref('');
const presetPosition = ref(false);//岗位是否已预选（岗位侧入口）
const empHistory = ref<EmpRow[]>([]);
const managerHistory = ref<ManagerRow[]>([]);
const positionMap = ref<{ [key: string]: string }>({});//岗位ID→名称（历史展示用，全量）
const positionOptions = ref<{ ID: string, NAME: string, CODE: string, ORGID: string, ORGNAME: string }[]>([]);//开放岗位（表单选项）
const userNameMap = ref<{ [key: string]: string }>({});//登录名→姓名（上级展示用）
const userOrgId = ref('');//员工账号当前机构ID（初始机构兜底用）
const defaultRoles = ref<{ keyid: string, name: string }[]>([]);//默认角色预览
let onSubmitted: (() => void) | undefined;//提交成功回调
let orgTouched = false;//用户是否手工切换过机构（切换后停止自动初始）

// 表单默认值
const form = reactive({
  userkey: '',
  orgid: '',
  positionid: '',
  changetype: '1',
  startdate: dic.today(),
  managerkey: '',
  note: '',
  headcountConfirmed: '',//超编二次确认标记（满编时由确认弹窗置 '1'）
  headcountReason: '',//超编原因（随备注留痕）
});

/**当前有效主岗（STATE='1' 且 ENDDATE='NONE' 且 ISMAIN='1'） */
const currentMain = computed(() => empHistory.value.find(r => r.STATE === '1' && r.ENDDATE === 'NONE' && r.ISMAIN === '1'));
/**当前有效汇报关系 */
const currentManager = computed(() => managerHistory.value.find(r => r.STATE === '1' && r.ENDDATE === 'NONE'));
/**汇报关系历史（剔除当前有效条，单独突出展示） */
const managerHistoryList = computed(() => managerHistory.value.filter(r => r !== currentManager.value));
/**模式：有有效主岗=调岗，否则=定岗 */
const mode = computed<'assign' | 'transfer'>(() => currentMain.value ? 'transfer' : 'assign');
const currentMainName = computed(() => currentMain.value ? positionName(currentMain.value.POSITIONID) : '');
const currentManagerName = computed(() => currentManager.value ? managerName(currentManager.value.MANAGERKEY) : '');
/**头像字符（姓名首字） */
const avatarText = computed(() => (username.value || userkey.value || '?').substring(0, 1));
/**变动类型枚举（按模式过滤：定岗=入职/初始化，调岗=调岗/晋升降级） */
const changeTypeOptions = computed(() => mode.value === 'assign'
  ? [{ value: '1', label: '入职' }, { value: '9', label: '初始化' }]
  : [{ value: '2', label: '调岗' }, { value: '4', label: '晋升/降级' }]);

/**机构树选择器属性（value 取 ID，label 取 NAME） */
const orgProps = {
  children: 'children',
  label: 'NAME',
  value: 'ID'
};

/**懒加载机构树节点（虚拟根 NONE 禁止选择） */
const loadOrgTreeNode = (node: { data: { ID: string } }, resolve: (data: unknown) => void) => {
  const rules = [];
  if (node.data.ID) {
    rules.push({ key: 'parentid', value: node.data.ID, compara: '=' });
  }
  farm2Request.search('api/localorg/tree', { rules })
    .then((result: DataResult) => {
      resolve((result.data || []).map(item => {
        const node = item as Record<string, unknown>;
        return node.ID === 'NONE' ? { ...node, disabled: true } : node;
      }));
    }).catch(() => resolve([]));
}

/**回显机构祖先链（default-expanded-keys 驱动懒加载逐级展开，使初始机构入树显示名称） */
const localOrgPath = ref<string[]>([]);
const treeSelectKey = ref(0);
let pathLoadedOrg = '';//已取过祖先链的机构（避免重复请求）
const loadOrgPath = () => {
  if (form.orgid && form.orgid !== 'NONE' && form.orgid !== pathLoadedOrg) {
    pathLoadedOrg = form.orgid;
    farmClientUtils.postList('api/localorg/loadOrgPath', { id: form.orgid }, (list) => {
      localOrgPath.value = (list as { id: string }[]).map(node => node.id);
    });
  }
}

/**所选机构下的有效岗位（跨机构调岗=切换机构后选择目标机构岗位） */
const orgPositionOptions = computed(() =>
  positionOptions.value.filter(p => p.ORGID === form.orgid));

/**手工切换机构：清空已选岗位与默认角色预览，并停止自动初始化 */
const orgChange = () => {
  orgTouched = true;
  form.positionid = '';
  defaultRoles.value = [];
}

/**
 * 自动解析初始机构（各数据加载完成后调用）：
 * 岗位侧预选→预选岗位机构；否则当前主岗机构；再否则账号所属机构
 */
const resolveInitialOrg = () => {
  if (orgTouched) {
    return;
  }
  if (presetPosition.value) {
    const preset = positionOptions.value.find(p => p.ID === form.positionid);
    if (preset) {
      form.orgid = preset.ORGID;
    }
    loadOrgPath();
    return;
  }
  if (currentMain.value) {
    form.orgid = currentMain.value.ORGID;
    loadOrgPath();
    return;
  }
  if (userOrgId.value) {
    form.orgid = userOrgId.value;
    loadOrgPath();
  }
}

const isCurrentEmp = (row: EmpRow) => row.STATE === '1' && row.ENDDATE === 'NONE';

/**
 * 打开窗口
 */
const openWin = (payload: OpenPayload) => {
  userkey.value = payload.userkey;
  username.value = payload.username || '';
  presetPosition.value = !!payload.positionid;
  onSubmitted = payload.onSubmitted;
  orgTouched = false;
  localOrgPath.value = [];
  pathLoadedOrg = '';
  treeSelectKey.value++;//重建树选择器（default-expanded-keys 在新实例上生效）
  form.userkey = payload.userkey;
  form.orgid = '';
  form.positionid = payload.positionid || '';
  form.startdate = dic.today();
  form.managerkey = '';
  form.note = '';
  form.headcountConfirmed = '';
  form.headcountReason = '';
  defaultRoles.value = [];
  if (payload.userkey && payload.username) {
    userNameMap.value[payload.userkey] = payload.username;
  }
  isOpenWin.value = true;
  loadAll();
}

/**
 * 加载全部数据（历史+岗位映射+选项）
 */
const loadAll = () => {
  loadEmpHistory();
  loadManagerHistory();
  loadPositionData();
  loadUserOrg();
}

/**
 * 员工账号当前所属机构（无主岗记录时初始机构的兜底）
 */
const loadUserOrg = () => {
  userOrgId.value = '';
  farm2Request.search('api/localuser/query', { page: 1, pageSize: 1, rules: [{ key: 'LOGINNAME', value: userkey.value, compara: '=' }] }, ref(false))
    .then((result: DataResult) => {
      const rows = result.data as { ORGID: string }[];
      userOrgId.value = rows.length === 0 ? '' : rows[0].ORGID;
      resolveInitialOrg();
    }).catch(() => { });
}

/**
 * 任职历史（按生效日倒序）
 */
const loadEmpHistory = () => {
  farm2Request.search('api/hrempposition/query', { page: 1, pageSize: 100, rules: [{ key: 'USERKEY', value: userkey.value, compara: '=' }, { key: 'STATE', value: '9', compara: '<>' }] }, isLoading)
    .then((result: DataResult) => {
      empHistory.value = result.data as EmpRow[];
      //模式切换后修正变动类型默认值
      form.changetype = mode.value === 'assign' ? '1' : '2';
      resolveInitialOrg();
    }).catch((msg: string) => { notice.byError(msg); });
}

/**
 * 汇报关系历史（按生效日倒序），并补齐上级姓名
 */
const loadManagerHistory = () => {
  farm2Request.search('api/hrempmanager/query', { page: 1, pageSize: 100, rules: [{ key: 'USERKEY', value: userkey.value, compara: '=' }, { key: 'STATE', value: '9', compara: '<>' }] }, isLoading)
    .then((result: DataResult) => {
      managerHistory.value = result.data as ManagerRow[];
      for (const row of managerHistory.value) {
        resolveUserName(row.MANAGERKEY);
      }
    }).catch((msg: string) => { notice.byError(msg); });
}

/**
 * 岗位名称映射（全量，历史展示用）+ 开放岗位选项（表单用）
 */
const loadPositionData = () => {
  farm2Request.search('api/hrposition/query', { page: 1, pageSize: 500 }, ref(false))
    .then((result: DataResult) => {
      const map: { [key: string]: string } = {};
      for (const row of result.data as { ID: string, NAME: string }[]) { map[row.ID] = row.NAME; }
      positionMap.value = map;
    }).catch(() => { });
  farm2Request.search('api/hrposition/query', { page: 1, pageSize: 500, rules: [{ key: 'STATE', value: '1', compara: '=' }], sorts: [{ field: 'SORTCODE', sort_type: 'ASC' }] }, ref(false))
    .then((result: DataResult) => {
      positionOptions.value = result.data as { ID: string, NAME: string, CODE: string, ORGID: string, ORGNAME: string }[];
      resolveInitialOrg();
    }).catch(() => { });
  if (form.positionid) {
    loadDefaultRoles();
  }
}

/**
 * 岗位默认角色预览
 */
const loadDefaultRoles = () => {
  defaultRoles.value = [];
  if (!form.positionid) {
    return;
  }
  farm2Request.submit('api/hrposition/' + form.positionid + '/roles', RequestTypeEnum.get, ref(false))
    .then((response: DataResponse) => {
      defaultRoles.value = (response.data || []) as { keyid: string, name: string }[];
    }).catch(() => { });
}

/**
 * 登录名→姓名（上级展示用，逐个轻量查询）
 */
const resolveUserName = (loginname: string) => {
  if (!loginname || loginname === 'NONE' || userNameMap.value[loginname]) {
    return;
  }
  farm2Request.search('api/localuser/query', { page: 1, pageSize: 1, rules: [{ key: 'LOGINNAME', value: loginname, compara: '=' }] }, ref(false))
    .then((result: DataResult) => {
      const rows = result.data as { LOGINNAME: string, NAME: string }[];
      if (rows.length > 0) {
        userNameMap.value[loginname] = rows[0].NAME;
      }
    }).catch(() => { });
}

/**
 * 行内操作：结束任职 / 任职纠错 / 换上级 / 汇报纠错（复用弹窗，私有事件打开）
 */
const endClick = (row: EmpRow) => {
  eventBus?.emit('hr_open_end_form', { id: row.ID });
}
const correctClick = (row: EmpRow) => {
  eventBus?.emit('hr_open_emp_correct_form', row);
}
const changeManagerClick = () => {
  eventBus?.emit('hr_open_manager_change_form', { userkey: userkey.value, username: username.value });
}
const correctManagerClick = (row: ManagerRow) => {
  eventBus?.emit('hr_open_manager_correct_form', row);
}

/**
 * 删除任职记录（逻辑删，仅历史/作废记录显示入口；当前记录由后端护栏拦截）
 */
const delEmpClick = (row: EmpRow) => {
  ElMessageBox.confirm('确认删除该任职记录？（逻辑删除，不再显示）', { icon: 'QuestionFilled' })
    .then(() => {
      farm2Request.submit('api/hrempposition/' + row.ID, RequestTypeEnum.delete, isLoading).then(() => {
        notice.bySuccess("删除成功!");
        loadEmpHistory();
        onSubmitted?.();
      }).catch((msg: string) => { notice.byError(msg); });
    }).catch(() => { });
}

/**
 * 删除汇报关系记录（逻辑删）
 */
const delManagerClick = (row: ManagerRow) => {
  ElMessageBox.confirm('确认删除该汇报关系记录？（逻辑删除，不再显示）', { icon: 'QuestionFilled' })
    .then(() => {
      farm2Request.submit('api/hrempmanager/' + row.ID, RequestTypeEnum.delete, isLoading).then(() => {
        notice.bySuccess("删除成功!");
        loadManagerHistory();
        onSubmitted?.();
      }).catch((msg: string) => { notice.byError(msg); });
    }).catch(() => { });
}

/**
 * 提交（定岗/调岗，按当前是否有有效主岗自动路由端点）
 * 保存前先做超编预检：满编则弹强提示，要求二次确认并填写原因，取消=不保存
 */
const submitData = async () => {
  let headcount: { overStaff: boolean; positionName: string; headcount: number; currentNum: number };
  try {
    const resp = await farm2Request.submit(
      'api/hrempposition/headcount-check?positionid=' + encodeURIComponent(form.positionid),
      RequestTypeEnum.post, ref(false));
    headcount = resp.data as typeof headcount;
  } catch (msg) {
    notice.byError(msg as string);
    return;//预检失败不进保存
  }
  //非超编：清掉历史确认残留，正常保存
  form.headcountConfirmed = '';
  form.headcountReason = '';
  if (headcount.overStaff) {
    try {
      const { value } = await ElMessageBox.prompt(
        `岗位「${headcount.positionName}」编制 ${headcount.headcount} 人、当前在岗 ${headcount.currentNum} 人，继续办理将超编。\n`
        + '交接期一岗多人属正常安排，请填写超编原因（将写入任职备注留痕）：',
        '超编确认', {
          confirmButtonText: '确认超编办理',
          cancelButtonText: '取消',
          type: 'warning',
          inputType: 'textarea',
          inputPlaceholder: '如：新老经理交接期，旧经理离任后恢复编制',
          inputValidator: (v: string) => (!!v && v.trim().length > 0) || '请填写超编原因',
        });
      form.headcountReason = value.trim();
      form.headcountConfirmed = '1';
    } catch {
      return;//用户取消：中断提交，窗口保留
    }
  }
  farm2Request.submit('api/hrempposition/' + mode.value, RequestTypeEnum.post, isLoading, form).then(() => {
    notice.bySuccess(mode.value === 'assign' ? "定岗成功!" : "调岗成功!");
    isOpenWin.value = false;//提交成功后关闭窗口
    onSubmitted?.();
  }).catch((msg: string) => {
    notice.byError(msg);
  });
}

/**
 * 校验表单，准备提交
 */
const onSubmitForm = async (func: () => void) => {
  await ruleFormRef.value.validate((valid: boolean) => { if (valid) { func() } });
}

//----------展示格式化----------
const positionName = (id: string) => positionMap.value[id] || (id === 'NONE' ? '无' : id);
const managerName = (key: string) => {
  if (key === 'NONE') return '无';
  const name = userNameMap.value[key];
  return name ? name + '（' + key + '）' : key;
};
const formatDate = (val: string) => {
  if (!val || val === 'NONE' || val.length !== 8) return val;
  return val.substring(0, 4) + '-' + val.substring(4, 6) + '-' + val.substring(6, 8);
};
const formatEndDate = (val: string) => (!val || val === 'NONE') ? '至今' : formatDate(val);
const formatChangeType = (val: string) => {
  const map: { [key: string]: string } = { '1': '入职', '2': '调岗', '3': '兼职调整', '4': '晋升/降级', '9': '初始化' };
  return map[val] || val;
};

//------------------------------------------------------------------------------------
onMounted(() => {
  //复用弹窗操作成功（结束/纠错/换上级）后刷新历史
  eventBus?.on('hr_emp_refresh', () => {
    loadEmpHistory();
    loadManagerHistory();
    onSubmitted?.();
  })
});

defineExpose({ openWin });
</script>
<style scoped>
/*身份卡：当前状态一眼可见*/
.id-card {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px 16px;
  border-radius: 8px;
  background: var(--el-fill-color-light);
}

.id-avatar {
  width: 44px;
  height: 44px;
  border-radius: 50%;
  background: var(--el-color-primary);
  color: #fff;
  font-size: 18px;
  font-weight: 600;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.id-name {
  font-size: 15px;
  font-weight: 600;
}

.id-key {
  font-size: 12px;
  font-weight: 400;
  color: var(--el-text-color-secondary);
  margin-left: 8px;
}

.id-tags {
  margin-top: 6px;
  display: flex;
  align-items: center;
  gap: 6px;
}

.id-tag-label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin-left: 4px;
}

/*卡片化分区*/
.panel {
  background: #fff;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  padding: 14px 16px;
}

.panel-title {
  font-size: 14px;
  font-weight: 600;
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 10px;
}

.panel-title-action {
  margin-left: auto;
}

/*模式提示条*/
.mode-tip {
  margin-bottom: 4px;
}

.form-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  line-height: 18px;
}

/*任职时间轴*/
.timeline-wrap {
  max-height: 300px;
  overflow-y: auto;
  padding-top: 4px;
}

.tl-item {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}

.tl-pos {
  font-weight: 600;
}

.tl-tag {
  flex-shrink: 0;
}

.tl-actions {
  margin-left: auto;
  opacity: 0.55;/*触屏设备也能发现；hover 时完全清晰*/
  transition: opacity 0.15s;
}

.tl-item:hover .tl-actions {
  opacity: 1;
}

.tl-note {
  width: 100%;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.tl-voided {
  text-decoration: line-through;
  color: var(--el-text-color-secondary);
}

.tl-voided .tl-actions,
.tl-voided .el-button {
  text-decoration: none;
}

/*汇报关系轻量列表*/
.mgr-current {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  border-radius: 6px;
  background: var(--el-color-success-light-9);
  margin-bottom: 6px;
}

.mgr-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 10px;
  font-size: 13px;
}

.mgr-name {
  font-weight: 500;
}

.mgr-date {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.mgr-row .el-button {
  margin-left: auto;
}

.empty-tip {
  color: var(--el-text-color-secondary);
  font-size: 13px;
  padding: 12px 0;
  text-align: center;
}
</style>
