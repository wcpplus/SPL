<template>
  <Portal_card icon="Document" title="我的合同">
    <template v-if="c">
      <div class="kv">
        <div class="kv-row">
          <el-icon class="hi"><Postcard /></el-icon><span class="k">现合同</span>
          <span class="v">{{ c.cttypeName || '—' }}<template v-if="c.times">（第 {{ c.times }} 次）</template></span>
        </div>
        <div class="kv-row">
          <el-icon class="hi"><Calendar /></el-icon><span class="k">合同期</span>
          <span class="v tnum">{{ periodText }}</span>
        </div>
      </div>
    </template>
    <div v-else class="empty-mini">暂无有效合同</div>
  </Portal_card>
</template>
<script setup lang="ts">
import { computed } from 'vue';
import Portal_card from '../../components/portal_card.vue';
import { usePortalStore } from '@/store/usePortalStore';
import { fmtDate } from '../../utils/format';

defineOptions({ name: 'MeContractCard' });
const portalStore = usePortalStore();
const c = computed(() => portalStore.meSummary?.currentContract ?? null);

const periodText = computed(() => {
  if (!c.value) return '—';
  const start = fmtDate(c.value.ctstart) || '—';
  if (!c.value.ctend || c.value.ctend === 'NONE') return `${start} ~ 无固定期限`;
  return `${start} ~ ${fmtDate(c.value.ctend)}`;
});
</script>
