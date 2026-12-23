<template>
  <!--引用组测试数据录入体（R38 自 perftdata_ref_win 抽出，可内嵌；引用组无单元/票概念）：
      表头选被评人（人卡入口锁定不显示）+按引用行（被引项目）逐行填实例得分列表
      （数组序=实例时序；一行不填任何实例＝模拟该被引项目实例缺失，按缺失策略 skip/zero/block 处置）-->
  <div class="gtr">
    <div class="tr-head-card">
      <div class="tr-head-row">
        <!--被评人不在窗内（R22：入口=人卡，名字进宿主标题）；无锁定名的兜底入口才显示输入框-->
        <template v-if="!editPerson">
          <span class="tr-head-label">被评人</span>
          <el-input v-model="objkey" maxlength="64" class="tr-head-person"
            placeholder="任意标签名（套内自动建档，不限真人）" />
        </template>
      </div>
      <span class="tr-head-note">实例分按时间先后排列；一行不填任何实例＝模拟该被引项目实例缺失（按缺失策略 skip/zero/block 处置）</span>
    </div>
    <div class="tr-lines">
      <!--2026-12 卡片视觉统一环评样本卡（pte-card 主题）：卡头绿标「引用行 N」+虚线分隔，卡身缩进-->
      <div v-for="(line, li) in lines" :key="line.prokey" class="tr-line-card pte-card">
        <div class="tr-line-head pte-card-head">
          <span class="pte-card-tag">引用行 {{ li + 1 }}</span>
          <span class="tr-line-name">{{ line.name }}</span>
          <span class="tr-line-key">{{ line.prokey }}</span>
          <span class="tr-line-aggr">{{ INST_AGGR_NAME[line.instaggr] || line.instaggr || '平均' }}</span>
        </div>
        <div class="tr-line-scores">
          <div v-for="(s, i) in scoresByProkey[line.prokey]" :key="i" class="tr-score-item">
            <span class="tr-score-tag">实例{{ i + 1 }}</span>
            <el-input-number v-model="scoresByProkey[line.prokey][i]" :precision="2" :controls="false"
              placeholder="分" class="tr-score-input" />
            <el-button link type="danger" size="small"
              @click="scoresByProkey[line.prokey].splice(i, 1)">删</el-button>
          </div>
          <el-button link type="primary" size="small"
            @click="scoresByProkey[line.prokey].push(null)">＋ 加实例</el-button>
        </div>
      </div>
      <el-empty v-if="lines.length === 0" description="本引用组还没有引用项目行，先在引用项目卡中添加"
        :image-size="60" />
    </div>
    <div class="gtr-save">
      <el-button type="success" :loading="saving" @click="save">存入测试数据</el-button>
    </div>
  </div>
</template>
<script setup lang="ts">
//--------------------------------------------------------------------------------------------------
//引用组测试数据录入体（R38 抽体）：写 perf_tdata_group.DATAJSON.refScores={objkey:{prokey:[分,…]}}。
//宿主 perf_test_entry_win 装进弹窗（引用组单开=原 perftdata_ref_win 路径；聚合组 tab=每引用组一 tab）。
import { ref, reactive } from 'vue';
import { ElMessageBox } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';

const INST_AGGR_NAME: Record<string, string> = {
  avg: '平均', sum: '累加', last: '取最近', max: '取最大', min: '取最小',
};

const emit = defineEmits<{ saved: [] }>();

/**宿主 init 入参（原 perftdata_ref_win.openWin 签名同构）*/
interface RefEntryInit {
  name: string;
  refLines: { prokey: string; name: string; instaggr: string }[];
  ctx: { tdataId: string; groupId: string };
  edit?: { objkey: string; lines: Record<string, number[]> };
}

const saving = ref(false);
const ctx = reactive({ tdataId: '', groupId: '' });
const objkey = ref('');
/**编辑态：正在改的被评人（保存=整人原位覆盖；null=新建/兜底手填）*/
const editPerson = ref<string | null>(null);
/**引用行（宿主解析后传入：prokey+显示名+instaggr）*/
const lines = ref<{ prokey: string; name: string; instaggr: string }[]>([]);
/**prokey→实例分数组（null=待填；保存时过滤 null）*/
const scoresByProkey = reactive<Record<string, Array<number | null>>>({});

/**存入：读现有 refScores→合并本被评人→PUT（整人覆盖式；只动本行集合）。存完 emit saved（关窗由宿主定）。*/
const save = async (): Promise<boolean> => {
  if (!objkey.value.trim()) { notice.byError('请先填写被评人（任意标签名）'); return false; }
  const empty = lines.value.filter((l) => (scoresByProkey[l.prokey] || []).every((s) => s == null));
  try {
    if (empty.length > 0) {
      await ElMessageBox.confirm(
        `以下引用项目没有填任何实例分：${empty.map((l) => l.name).join('、')}。确认继续存入？`,
        '存在空引用行', { type: 'warning', confirmButtonText: '继续存入' });
    }
  } catch { return false; }
  const refScores: Record<string, number[]> = {};
  for (const l of lines.value) {
    refScores[l.prokey] = (scoresByProkey[l.prokey] || []).filter((s): s is number => s != null);
  }
  saving.value = true;
  try {
    const cur = await farm2Request.submit(
      `api/perftdata/${ctx.tdataId}/groupdata/${ctx.groupId}`,
      RequestTypeEnum.get, undefined) as { data?: { refScores?: Record<string, Record<string, number[]>> } };
    const body = cur.data?.refScores || {};
    //编辑态改名：清掉旧名条目（防新旧两份并存）
    if (editPerson.value && editPerson.value !== objkey.value.trim()) {
      delete body[editPerson.value];
    }
    body[objkey.value.trim()] = refScores;
    await farm2Request.submit(`api/perftdata/${ctx.tdataId}/groupdata/${ctx.groupId}`,
      RequestTypeEnum.put, undefined, { dataJson: JSON.stringify({ refScores: body }) });
    notice.bySuccess('引用分已存入');
    emit('saved');
    return true;
  } catch (msg) {
    notice.byError((msg as Error).message);
    return false;
  } finally {
    saving.value = false;
  }
};

/**宿主调入口（原 openWin 参数原样）：edit=编辑态预填（被评人+其现有 {prokey:[实例分]}）*/
const init = (p: RefEntryInit) => {
  lines.value = [...p.refLines];
  ctx.tdataId = p.ctx.tdataId;
  ctx.groupId = p.ctx.groupId;
  objkey.value = p.edit ? p.edit.objkey : '';
  editPerson.value = p.edit ? p.edit.objkey : null;
  Object.keys(scoresByProkey).forEach((k) => delete scoresByProkey[k]);
  for (const l of lines.value) {
    const existing = p.edit?.lines[l.prokey];
    scoresByProkey[l.prokey] = existing && existing.length > 0
      ? [...existing] : [null];
  }
};
defineExpose({ init, saveGroup: save });
</script>
<style scoped>
/*R38：样式随体迁出（原 perftdata_ref_win 样式原样；类名不变=e2e 锚点）*/
.tr-head-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  background: #fff;
  border: 1px solid var(--el-color-success-light-7);
  border-left: 3px solid var(--el-color-success);
  border-radius: 10px;
  padding: 12px 16px;
  margin-bottom: 12px;
}
.tr-head-row { display: flex; align-items: center; flex-wrap: wrap; gap: 8px 10px; }
.tr-head-label { font-size: 13px; font-weight: 600; }
.tr-head-person { width: 240px; }
.tr-head-note { font-size: 12px; color: var(--el-text-color-secondary); }
.tr-lines { display: flex; flex-direction: column; gap: 10px; }
/*卡片皮（边框/圆角/底色/卡头虚线/绿标签）由弹窗壳 pte-card 统一主题接管，类名保留作文档/e2e 语义锚点*/
.tr-line-head { display: flex; align-items: center; gap: 10px; }
.tr-line-name { font-size: 14px; font-weight: 600; }
.tr-line-key { font-size: 12px; color: var(--el-text-color-secondary); }
.tr-line-aggr {
  font-size: 12px;
  color: var(--el-color-success);
  background: var(--el-color-success-light-9);
  border-radius: 999px;
  padding: 1px 8px;
}
/*卡身缩进 20px（对齐环评 .gt-card-body）；实例分仍横向换行排列*/
.tr-line-scores {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 8px;
  padding: 10px 0 0 20px;
}
.tr-score-item { display: inline-flex; align-items: center; gap: 4px; }
.tr-score-tag {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  background: var(--el-fill-color-light);
  border-radius: 999px;
  padding: 1px 8px;
}
.tr-score-input { width: 110px; }
.gtr-save {
  display: flex;
  justify-content: flex-end;
  padding-top: 12px;
  border-top: 1px solid var(--el-border-color-lighter);
  margin-top: 12px;
}
</style>
