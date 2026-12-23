<template>
  <div v-if="show" class="init-card">
    <div class="ic-head">
      <span class="ic-ico"><el-icon class="hi"><Guide /></el-icon></span>
      <div class="ic-title">
        <b>初始化清单</b>
        <span class="ic-sub">还差 {{ pendingCount }} 步，完成后系统即可全面启用（本卡完成后自动消失）</span>
      </div>
    </div>
    <div class="ic-items">
      <div v-for="item in items" :key="item.key" class="ic-item" :class="{ done: item.ready }">
        <el-icon class="ic-check"><CircleCheckFilled v-if="item.ready" /><CircleCheck v-else /></el-icon>
        <span class="ic-name">{{ item.name }}</span>
        <span v-if="!item.ready && item.hint" class="ic-hint">{{ item.hint }}</span>
        <el-button v-if="!item.ready && item.link" link type="primary" size="small"
          @click="router.push(item.link)">去完成</el-button>
      </div>
    </div>
  </div>
</template>
<script setup lang="ts">
/**
 * HR 门户"初始化清单"卡（v0.21 首次登录引导）：
 * 五项初始化检测（机构/岗位/员工/汇报关系/模板包），未完成项给跳转引导，全完成自动隐藏。
 * 数据：POST /api/portal/hr/initChecklist（PORTAL_HR 门控，无权限不渲染）。
 */
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';

interface ChecklistDto {
  orgReady: boolean; positionReady: boolean; empReady: boolean; managerReady: boolean;
  flowsInstalled: number; flowsTotal: number; msgRules: number;
  templateReady: boolean; allReady: boolean;
}

const router = useRouter();
const data = ref<ChecklistDto | null>(null);
const loadFailed = ref(false);

const items = computed(() => {
  if (!data.value) return [];
  const d = data.value;
  return [
    { key: 'org', name: '建立机构', ready: d.orgReady, hint: '还没有真实机构', link: '/system/localorg' },
    { key: 'position', name: '定义岗位', ready: d.positionReady, hint: '还没有启用岗位', link: '/system/hrposition' },
    { key: 'emp', name: '导入员工', ready: d.empReady, hint: '员工数不足', link: '/system/hremproster' },
    { key: 'manager', name: '汇报关系', ready: d.managerReady, hint: '审批链无法推导上级', link: '/system/hremproster' },
    {
      key: 'template', name: '开箱模板包', ready: d.templateReady,
      // 模板包=部署期 SQL 种子安装（非界面动作），不给跳转：指引部署手册或自行配置三类业务流程
      hint: `流程模板 ${d.flowsInstalled}/${d.flowsTotal}，消息规则 ${d.msgRules} 条 · 由部署脚本安装或自行配置入职/转正/离职流程`,
    },
  ];
});
const pendingCount = computed(() => items.value.filter(i => !i.ready).length);
const show = computed(() => data.value !== null && !data.value.allReady && !loadFailed.value);

onMounted(() => {
  farm2Request.submit('api/portal/hr/initChecklist', RequestTypeEnum.post, null, {})
    .then((resp: DataResponse) => { data.value = resp.data as ChecklistDto; })
    .catch(() => { loadFailed.value = true; });
});
</script>
<style scoped>
.init-card {
  background: #fff;
  border: 1px solid #dbe4f5;
  border-left: 4px solid #4d70ce;
  border-radius: 10px;
  padding: 14px 18px;
  margin-bottom: 14px;
}
.ic-head { display: flex; align-items: center; gap: 10px; margin-bottom: 10px; }
.ic-ico { font-size: 22px; color: #4d70ce; }
.ic-title { display: flex; align-items: baseline; gap: 10px; flex-wrap: wrap; }
.ic-title b { font-size: 15px; color: #2c3e66; }
.ic-sub { font-size: 12px; color: #7a8bb0; }
.ic-items { display: flex; flex-wrap: wrap; gap: 8px 22px; }
.ic-item { display: flex; align-items: center; gap: 6px; font-size: 13px; color: #4a5b7d; }
.ic-item .ic-check { color: #c0cbdd; font-size: 16px; }
.ic-item.done { color: #98a4bd; }
.ic-item.done .ic-check { color: #67c23a; }
.ic-hint { font-size: 12px; color: #9aa7c2; }
@media (max-width: 640px) {
  .ic-items { flex-direction: column; gap: 6px; }
}
</style>
