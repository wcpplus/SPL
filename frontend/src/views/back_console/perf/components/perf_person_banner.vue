<template>
  <!-- 评价任务信息·人物横幅：头像+被评人大名+机构岗位副行+四项任务元信息
       （绩效方案/考核周期/评价组/评价人），替代评分/共填窗原来的 2×2 带边框
       descriptions 表格；窄屏自动上下堆叠。 -->
  <div class="ppb">
    <div class="ppb-person">
      <el-avatar :size="52" :src="avatarError ? '' : avatarUrl" @error="onAvatarError"
        class="ppb-avatar">{{ nameInitial }}</el-avatar>
      <div class="ppb-id">
        <div class="ppb-name">{{ objname || '—' }}</div>
        <div v-if="subtitle" class="ppb-sub">{{ subtitle }}</div>
      </div>
    </div>
    <div class="ppb-meta">
      <div class="ppb-meta-item">
        <span class="ppb-label">绩效方案</span>
        <span class="ppb-value">{{ projectName || '—' }}</span>
      </div>
      <div class="ppb-meta-item">
        <span class="ppb-label">考核周期</span>
        <span class="ppb-value">{{ cycleName || '—' }}</span>
      </div>
      <div class="ppb-meta-item">
        <span class="ppb-label">评价组</span>
        <span class="ppb-value">{{ groupName || '—' }}</span>
      </div>
      <div class="ppb-meta-item">
        <span class="ppb-label">评价人</span>
        <span class="ppb-value">{{ unitName || '—' }}</span>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import farmFileUtils from '@/hook/farmFileUtils';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';

/** userdetail 聚合接口最小面（与 user_info_card 同口径，只取头像/机构/主岗） */
interface UserDetail {
  loginname: string;
  name: string;
  photoid: string;
  orgname: string;
  currentMain: { positionName: string } | null;
}

const props = withDefaults(defineProps<{
  /** 被评人登录名（PERF_SHEET.OBJKEY）；空串/空值不发起查询，头像走默认图 */
  objkey?: string | null;
  /** 被评人姓名 */
  objname?: string | null;
  /** 副行兜底：机构名（环评票自带，优先于接口返回） */
  orgname?: string | null;
  /** 副行兜底：岗位名（环评票自带，优先于接口返回） */
  postname?: string | null;
  /** 绩效方案名（SchemeView.projectName 富化；空值兜底"—"） */
  projectName?: string | null;
  cycleName?: string | null;
  groupName?: string | null;
  unitName?: string | null;
}>(), {
  objkey: '',
  objname: '',
  orgname: '',
  postname: '',
  projectName: '',
  cycleName: '',
  groupName: '',
  unitName: '',
});

const detail = ref<UserDetail | null>(null);
/** 头像图加载失败置位，el-avatar 回退到姓名首字插槽（与 user_info_card 同套路） */
const avatarError = ref(false);

const avatarUrl = computed(() => farmFileUtils.getUserIcon(detail.value?.photoid));
const nameInitial = computed(() => (props.objname || '?').substring(0, 1));

/** 机构·岗位副行：宿主传入的票内字段优先（不依赖接口成败），否则用 userdetail 返回值 */
const subtitle = computed(() => {
  const fromProps = [props.orgname, props.postname].filter(Boolean).join(' · ');
  if (fromProps) {
    return fromProps;
  }
  const d = detail.value;
  if (!d) {
    return '';
  }
  return [d.orgname, d.currentMain?.positionName].filter(Boolean).join(' · ');
});

/** 免管理权限聚合接口（登录态即可）：取照片 ID 与机构/主岗；失败静默，横幅降级为默认头像 */
async function loadDetail(loginname: string) {
  detail.value = null;
  avatarError.value = false;
  if (!loginname) {
    return;
  }
  try {
    const resp = await farm2Request.submit(
      'api/flowinstance/userdetail?loginname=' + encodeURIComponent(loginname),
      RequestTypeEnum.get, undefined);
    detail.value = (resp.data as UserDetail) || null;
  } catch {
    detail.value = null;
  }
}

function onAvatarError() {
  avatarError.value = true;
  return true;
}

watch(() => props.objkey, (key) => loadDetail(key || ''), { immediate: true });
</script>

<style scoped>
.ppb {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 14px 24px;
  padding: 14px 16px;
  margin-bottom: 12px;
  border-radius: 10px;
  background: var(--el-fill-color-lighter);
  border: 1px solid var(--el-border-color-lighter);
}

.ppb-person {
  display: flex;
  align-items: center;
  gap: 12px;
  flex: 1 1 220px;
  min-width: 0;
}

.ppb-avatar {
  flex-shrink: 0;
  background: var(--el-color-primary);
  font-size: 20px;
  font-weight: 600;
}

.ppb-id {
  min-width: 0;
}

.ppb-name {
  font-size: 17px;
  font-weight: 600;
  line-height: 1.3;
  color: var(--el-text-color-primary);
  /* 超长姓名/机构名省略号兜底，不撑破横幅 */
  word-break: break-all;
}

.ppb-sub {
  margin-top: 3px;
  font-size: 12.5px;
  color: var(--el-text-color-secondary);
}

.ppb-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 10px 28px;
}

.ppb-meta-item {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 120px;
}

.ppb-label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  /*窄屏 label 左值右布局时标签不换行（如「考核周期」挤成两字一行）*/
  white-space: nowrap;
}

.ppb-value {
  font-size: 13.5px;
  font-weight: 500;
  color: var(--el-text-color-primary);
  word-break: break-all;
}

/* 手机门户（≤639px）：横幅上下堆叠，元信息变成 label 左值右的整行，告别拥挤表格 */
@media (max-width: 639px) {
  .ppb {
    flex-direction: column;
    align-items: stretch;
    gap: 12px;
    padding: 12px;
  }

  /*列布局下 flex-basis:220px 会变成最小高度撑出空白，改回内容高度*/
  .ppb-person {
    flex: none;
  }

  .ppb-meta {
    flex-direction: column;
    gap: 8px;
  }

  .ppb-meta-item {
    flex-direction: row;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    min-width: 0;
  }

  .ppb-meta-item .ppb-value {
    flex: 1;
    text-align: right;
  }
}
</style>
