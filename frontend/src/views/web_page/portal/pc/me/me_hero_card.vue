<template>
  <div class="hero">
    <span class="hero-ring"></span>
    <div class="hero-row1">
      <div class="avatar-lg avatar-editable" @click="myInfoRef?.openWin()">
        <Web_user_photo v-if="profile.photoid" :photo-id="profile.photoid" :user-key="profile.loginname" :width="92" />
        <template v-else>{{ avatarText }}</template>
      </div>
      <div>
        <div class="h-name">
          {{ profile.name }}
          <span v-if="profile.loginname" class="h-loginname">@{{ profile.loginname }}</span>
          <span v-if="profile.statusName" class="h-tag" :class="isActive ? 'green' : 'blue'">{{ profile.statusName }}</span>
        </div>
        <div class="h-pos">{{ profile.positionName || '—' }}</div>
        <!-- 我的角色：无业务属性，低调小字枚举；"默认"标记虚拟默认角色 -->
        <div v-if="allRoles.length" class="h-roles">
          <span class="h-roles-label">角色</span>
          <span v-for="r in allRoles" :key="(r.virtual ? 'v' : 'd') + r.id" class="h-role"
            :class="{ 'is-virtual': r.virtual }">
            {{ r.name }}<i v-if="r.virtual" class="h-role-flag">（默认）</i>
          </span>
        </div>
      </div>
      <div class="h-actions">
        <button v-if="canProfileEdit" class="btn btn-ghost" @click="openEdit">
          <el-icon class="hi"><EditPen /></el-icon>编辑档案
        </button>
        <button class="btn btn-ghost" @click="openProfile()">
          <el-icon class="hi"><User /></el-icon>我的档案
        </button>
      </div>
    </div>

    <div class="hero-row2">
      <div class="h-info-item"><el-icon class="hi"><OfficeBuilding /></el-icon><span>部门</span>{{ profile.orgName || '—' }}</div>
      <div class="h-info-item"><el-icon class="hi"><Calendar /></el-icon><span>入职</span>{{ fmtDate(profile.entryDate) || '—' }}</div>
      <div class="h-info-item"><el-icon class="hi"><Timer /></el-icon><span>司龄</span>{{ profile.tenureText || '—' }}</div>
      <div class="h-info-item"><el-icon class="hi"><User /></el-icon><span>上级</span>{{ profile.managerName || '—' }}</div>
    </div>

    <div class="hero-bricks">
      <!--P6-9：待办砖只做数字展示（与角标同源），不再挂点击——完整清单走待办卡右上角来源入口-->
      <div class="brick brick-plain">
        <span class="sq"><el-icon class="hi"><List /></el-icon></span>
        <div><div class="b-num tnum" :class="{ alert: todoTotal > 0 }">{{ todoTotal }}</div><div class="b-name">我的待办</div></div>
      </div>
      <div class="brick" @click="openApply">
        <span class="sq"><el-icon class="hi"><Document /></el-icon></span>
        <div>
          <div class="b-num tnum">{{ counts.myApplying }}</div>
          <div class="b-name">我的申请 · 进行中</div>
        </div>
      </div>
      <el-tooltip placement="top"
        :content="completion ? `必填信息完成度 ${completion.percent}%` : '档案模板尚未发布'">
        <div class="brick" @click="canProfileEdit ? openEdit() : openProfile('profile')">
          <span class="sq"><el-icon class="hi"><UserFilled /></el-icon></span>
          <div>
            <div class="b-num tnum">{{ completion ? completion.percent + '%' : '—' }}</div>
            <div class="b-name">档案完成度</div>
          </div>
        </div>
      </el-tooltip>
      <div class="brick" @click="openProfile('contract')">
        <span class="sq"><el-icon class="hi"><Document /></el-icon></span>
        <div>
          <div class="b-num date tnum">{{ contractEnd }}</div>
          <div class="b-name">合同到期</div>
        </div>
      </div>
    </div>

    <!-- 我的档案：复用用户详情窗口（只读） -->
    <User_detail_win ref="detailRef" biz-readonly />
    <!-- 自助档案编辑（PROFILE_EDIT 门控，仅本人；保存后重取汇总刷新完成度） -->
    <Profile_edit_win v-if="canProfileEdit" ref="profileEditRef" />
    <!-- 点头像打开：个人信息修改（仅头像可改，姓名禁用），与顶栏下拉同一组件 -->
    <My_info_setting ref="myInfoRef" />
  </div>
</template>
<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import Web_user_photo from '@/views/web_page/components/web_user_photo.vue';
import User_detail_win from '@/views/system/localuser/components/user_detail_win.vue';
import Profile_edit_win from '@/views/system/empprofile/components/profile_edit_win.vue';
import My_info_setting from '@/views/web_page/user/my_info_setting.vue';
import { usePermission } from '@/hook/usePermission';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { usePortalStore } from '@/store/usePortalStore';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import { fmtDate, fmtMonth } from '../../utils/format';
import { useMeDialogs } from './useMeDialogs';
import { usePortalTodoBadge } from '../usePortalTodoBadge';

defineOptions({ name: 'MeHeroCard' });
const { openApply } = useMeDialogs();
/**待办砖取角标单例合计（流程+绩效）；start 幂等，宿主已启动时重复调用无副作用*/
const { total: todoTotal, start: startTodoBadge } = usePortalTodoBadge();
const portalStore = usePortalStore();
const userStore = useUserInfoStore();
const profile = computed(() => portalStore.meSummary!.profile);
const counts = computed(() => portalStore.meSummary!.counts);
const completion = computed(() => portalStore.meSummary!.profileCompletion);
const currentContract = computed(() => portalStore.meSummary!.currentContract);
const detailRef = ref();
const profileEditRef = ref();
const myInfoRef = ref();
/**自助编辑档案：PROFILE_EDIT 菜单动作门控（后端同 key 强制只能改本人）*/
const { hasPerm } = usePermission();
const canProfileEdit = computed(() => hasPerm('PROFILE_EDIT'));
/**打开本人档案编辑窗，保存成功后重取汇总（完成度百分比即时更新）*/
const openEdit = () => {
  const loginname = userStore.user?.loginname;
  if (!loginname) return;
  profileEditRef.value?.openWin({
    userkey: loginname,
    username: profile.value.name,
    onSubmitted: () => portalStore.loadMe(true),
  });
};

/**我的角色：直接角色 + 虚拟默认角色（/api/current/user 登录上下文携带，确保已加载）*/
const allRoles = computed(() => [
  ...(userStore.user.roles ?? []).map((r) => ({ ...r, virtual: false })),
  ...(userStore.user.virtualRoles ?? []).map((r) => ({ ...r, virtual: true })),
]);
onMounted(() => {
  userStore.getUser();
  startTodoBadge();
});

const avatarText = computed(() => (profile.value.name || '').slice(0, 1));
const isActive = computed(() => profile.value.statusCode === '1' || profile.value.statusCode === '2');
const contractEnd = computed(() =>
  currentContract.value ? fmtMonth(currentContract.value.ctend) : '—',
);

/** 打开本人用户详情（只读）并定位页签。先按登录名取完整大写行，再交详情窗加载各标签 */
const openProfile = (tab: string = 'overview') => {
  const loginname = userStore.user?.loginname;
  if (!loginname) return;
  farm2Request
    .search('api/localuser/query', { page: 1, pageSize: 1, rules: [{ key: 'LOGINNAME', value: loginname, compara: '=' }] })
    .then((res) => {
      const row = (res.data ?? [])[0];
      if (row) detailRef.value?.openWin(row, tab);
      else notice.byInfo('未找到您的用户信息');
    })
    .catch(() => notice.byError('打开用户详情失败'));
};
</script>
<style scoped>
/*P6-9 待办砖去点击：双类选择器压过全局 .brick 的 cursor/hover 抬升，纯数字展示*/
.brick.brick-plain{cursor:default}
.brick.brick-plain:hover{background:rgba(255,255,255,.10);transform:none}
</style>
