<template>
  <div class="m-hero">
    <div class="m-hero-top">
      <span class="m-hero-av avatar-editable" @click="myInfoRef?.openWin()">
        <Web_user_photo v-if="profile.photoid" :photo-id="profile.photoid" :user-key="profile.loginname" :width="56" />
        <template v-else>{{ avatarText }}</template>
      </span>
      <div style="min-width:0">
        <div class="m-hero-name">
          {{ profile.name }}
          <span v-if="profile.loginname" class="m-hero-login">@{{ profile.loginname }}</span>
          <span v-if="profile.statusName" class="m-hero-tag">{{ profile.statusName }}</span>
        </div>
        <div class="m-hero-meta">{{ metaLine }}</div>
      </div>
      <span class="m-hero-link" @click="openProfile('overview')">我的档案<el-icon class="hi"><ArrowRight /></el-icon></span>
    </div>

    <div class="m-hero-bricks">
      <!--P6-9：待办砖只做数字展示（与角标同源），不再挂点击——移动端无后台菜单可跳，办事走待办卡条目-->
      <div class="m-brick m-brick-plain">
        <div class="m-brick-num tnum" :class="{ alert: todoTotal > 0 }">{{ todoTotal }}</div>
        <div class="m-brick-name">我的待办</div>
      </div>
      <div class="m-brick" @click="openApply()">
        <div class="m-brick-num tnum">{{ counts.myApplying }}</div>
        <div class="m-brick-name">我的申请 · 进行中</div>
      </div>
      <div class="m-brick" @click="openProfile('profile')">
        <div class="m-brick-num tnum">{{ completion ? completion.percent + '%' : '—' }}</div>
        <div class="m-brick-name">档案完成度</div>
      </div>
      <div class="m-brick" @click="openProfile('contract')">
        <div class="m-brick-num date tnum">{{ contractEnd }}</div>
        <div class="m-brick-name">合同到期</div>
      </div>
    </div>

    <!-- 我的档案：复用用户详情窗口（只读，窄屏已适配） -->
    <User_detail_win ref="detailRef" biz-readonly />
    <!-- 点头像打开：个人信息修改（仅头像可改，姓名禁用），与 PC/顶栏同一组件 -->
    <My_info_setting ref="myInfoRef" />
  </div>
</template>
<script setup lang="ts">
/**
 * 移动员工视图 hero（我的信息）：主色实底，头像/姓名/状态 + 岗位·部门·司龄 + 四格统计。
 * 四格点击：待办砖 P6-9 起纯展示不可点；申请→me_apply_dialog、完成度→档案 profile 页签、合同→contract 页签
 * （落点查询与 PC me_hero_card 一致；移动端不做"编辑档案"，自助编辑属专项第②块）。
 */
import { computed, onMounted, ref } from 'vue';
import Web_user_photo from '@/views/web_page/components/web_user_photo.vue';
import User_detail_win from '@/views/system/localuser/components/user_detail_win.vue';
import My_info_setting from '@/views/web_page/user/my_info_setting.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { usePortalStore } from '@/store/usePortalStore';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import { fmtMonth } from '../../utils/format';
import { useMeDialogs } from '../../pc/me/useMeDialogs';
import { usePortalTodoBadge } from '../../pc/usePortalTodoBadge';

defineOptions({ name: 'MMeHero' });
const { openApply } = useMeDialogs();
/**待办砖取角标单例合计（流程+绩效）；start 幂等，m_header 已启动时重复调用无副作用*/
const { total: todoTotal, start: startTodoBadge } = usePortalTodoBadge();
const portalStore = usePortalStore();
const userStore = useUserInfoStore();
const profile = computed(() => portalStore.meSummary!.profile);
const counts = computed(() => portalStore.meSummary!.counts);
const completion = computed(() => portalStore.meSummary!.profileCompletion);
const currentContract = computed(() => portalStore.meSummary!.currentContract);
const detailRef = ref();
const myInfoRef = ref();

const avatarText = computed(() => (profile.value.name || '').slice(0, 1));
/** 岗位 · 部门 · 司龄（空段剔除） */
const metaLine = computed(() =>
  [profile.value.positionName, profile.value.orgName,
  profile.value.tenureText ? `司龄 ${profile.value.tenureText}` : '']
    .filter(Boolean).join(' · ') || '—');
const contractEnd = computed(() =>
  currentContract.value ? fmtMonth(currentContract.value.ctend) : '—',
);

onMounted(() => {
  startTodoBadge();
});

/** 打开本人用户详情（只读）并定位页签：先按登录名取完整大写行，再交详情窗加载（与 PC 同一做法） */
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
/*P6-9 待办砖去点击：压过全局 .m-brick 的 pointer/按压反馈，纯数字展示*/
.m-brick.m-brick-plain{cursor:default}
.m-brick.m-brick-plain:active{background:transparent}
</style>
