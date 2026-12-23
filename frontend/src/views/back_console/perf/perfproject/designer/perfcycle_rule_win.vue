<template>
  <!--周期定义窗（R34 三窗分立）：时间维度统一管理（原抽屉基本信息"周期节奏/锚点"+高级"公示/申诉天数"迁入设计页）。
      本地编辑+保存（全量 PUT：详情缓存+本域字段覆盖）-->
  <Farm_section_dialog v-model="isOpen" title="周期定义" width="640px" :saving="savingFlag"
    :before-close="requestClose" @save="onSave">
    <Farm_dialog_section title="周期节奏">
      <el-form label-width="auto" @submit.prevent>
        <el-form-item label="周期节奏">
          <el-select v-model="cycletype" style="width: 200px" @change="onCycleChange">
            <el-option v-for="o in CYCLE_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
          </el-select>
          <div class="field-tip field-tip-block">{{ cycletype === '5'
            ? '不定期：无固定节奏，考核实例由管理员手工建档（P4）'
            : '考核实例按此节奏自动生成（P4），每个实例从锚点起算' }}</div>
        </el-form-item>
        <el-form-item v-if="cycletype !== '5'" label="周期锚点">
          <el-select v-if="cycletype === '0'" v-model="cycleanchor" clearable
            placeholder="默认周一" style="width: 140px">
            <el-option v-for="o in WEEK_ANCHOR_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
          </el-select>
          <template v-else-if="cycletype === '1'">
            <el-input-number v-model="monthAnchor" :min="1" :max="31" :step="1"
              controls-position="right" placeholder="默认1日" style="width: 120px" />
            <span class="days-suffix">日起算</span>
          </template>
          <template v-else>
            <el-select v-model="mdM" placeholder="月" clearable style="width: 90px">
              <el-option v-for="m in 12" :key="m" :label="m + '月'" :value="m" />
            </el-select>
            <el-input-number v-model="mdD" :min="1" :max="31" :step="1" controls-position="right"
              placeholder="日" style="width: 110px" />
            <span class="days-suffix">起算</span>
          </template>
          <div class="field-tip field-tip-block">{{ anchorTip }}</div>
        </el-form-item>
      </el-form>
    </Farm_dialog_section>

    <Farm_dialog_section title="目标确认">
      <el-form label-width="auto" @submit.prevent>
        <el-form-item label="确认开关">
          <el-switch v-model="needconfirmBool"
            active-text="周期启动后，员工先确认目标再进入评价" />
        </el-form-item>
        <!--F1b 二级开关：仅总开关开启时出现；关闭总开关时隐藏并归一为开（后端亦强制回 1 兜底）-->
        <el-form-item v-if="needconfirmBool" label="上级复核">
          <el-switch v-model="needmgrBool"
            active-text="需上级复核"
            inactive-text="仅本人确认" />
          <div class="field-tip field-tip-block">
            开启=双签模式：员工确认与上级复核不分先后，两人都完成后考核表才进入执行环节；
            关闭=仅本人模式：员工确认后立即生效，上级无需操作。员工无直属上级时，双签模式下该员只能由管理员强制确认。
          </div>
        </el-form-item>
        <el-form-item v-if="needconfirmBool" label="确认期限">
          <el-input-number v-model="confirmdays" :min="-365" :max="365" :step="1"
            :disabled="!needconfirmBool" placeholder="不限期" />
          <span class="days-suffix">个工作日</span>
          <div class="field-tip field-tip-block">
            自周期起始日起算：正数=起始日后第 N 个工作日截止，0=起始日当天截止，
            负数=周期开始前完成确认（贴合上期末定目标）；不定期项目自实例起始日（建档日）起算；
            留空=不限期。逾期未确认的目标如何处置由 P4 运行流程按此配置推进
          </div>
        </el-form-item>
      </el-form>
    </Farm_dialog_section>

    <Farm_dialog_section title="催办设置">
      <el-form label-width="auto" @submit.prevent>
        <el-form-item label="催办提前天数">
          <el-input-number v-model="windowRemindDays" :min="0" :max="365" :step="1"
            controls-position="right" placeholder="不催办" style="width: 130px" />
          <span class="days-suffix">个自然日</span>
          <div class="field-tip field-tip-block">
            评价窗口截止前 N 天，系统对仍未提交评价票的评价人发一次催办事件（具体通知由管理员在事件消息规则中配置）；
            0 或留空=不催办。保存即对在途周期生效，已催办过的任务不重复催；窗口改期、任务重开或改派后可再次催办。
          </div>
        </el-form-item>
      </el-form>
    </Farm_dialog_section>

    <Farm_dialog_section title="点评面谈">
      <el-form label-width="auto" @submit.prevent>
        <el-form-item label="自动安排">
          <el-radio-group v-model="interviewmode">
            <el-radio value="0">不自动安排</el-radio>
            <el-radio value="1">按直接上级</el-radio>
            <el-radio value="2">统一指定人员</el-radio>
          </el-radio-group>
          <div class="field-tip field-tip-block">
            发布时按本周期冻结配置生成点评面谈记录；有记录才需要点评面谈。按直接上级时逐人读取本周期冻结上级，找不到唯一有效人则标“缺失”，不阻断发布。
          </div>
        </el-form-item>
        <el-form-item v-if="interviewmode === '2'" label="点评人" required :error="interviewError">
          <Pick_field :model-value="interviewkey" :display-text="interviewname || interviewkey"
            placeholder="选择统一点评人" choose-text="选择人员" @choose="userChooseRef?.openWin(true)"
            @clear="interviewkey = ''; interviewname = ''" />
        </el-form-item>
      </el-form>
    </Farm_dialog_section>

    <Farm_dialog_section title="公示与申诉">
      <el-form label-width="auto" @submit.prevent>
        <el-form-item label="结果公示">
          <el-input-number v-model="publishdays" :min="0" :max="365" :step="1" />
          <span class="days-suffix">个工作日</span>
          <div class="field-tip field-tip-block">自管理员点击「完成校准并公示」之时起算，只计工作日（按周末推算，不含法定节假日）；到期后公示名单冻结、不可再增删但名单不撤下；正式发布须公示与申诉两个期限均到期</div>
        </el-form-item>
        <el-form-item label="申诉期">
          <el-input-number v-model="appealdays" :min="0" :max="365" :step="1" />
          <span class="days-suffix">个工作日</span>
          <div class="field-tip field-tip-block">与公示同时开始、分别计时，自「完成校准并公示」之时起算工作日；受理截止后不再接收新申诉，已提交申诉的处理不受该期限限制</div>
        </el-form-item>
      </el-form>
    </Farm_dialog_section>
  </Farm_section_dialog>
  <Localuser_choose v-if="isOpen && interviewmode === '2'" ref="userChooseRef" :single="true"
    :choose-handle="onInterviewerChosen" />
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//周期定义窗（R34）：周期节奏/锚点+公示/申诉天数。锚点联动逻辑（月=数字、季半年年=MM-DD
//分量合并、换节奏清空重配）自原抽屉随迁；保存走项目全量 PUT（详情缓存垫底+本域字段覆盖）。
import { computed, ref, watch } from 'vue';
import { ElMessageBox } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataResponse } from '@/types/commons/DataResponse';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import { CYCLE_OPTIONS, WEEK_ANCHOR_OPTIONS, parseRemindDays } from '../utils/perfproject';
import type { ProjectDetail } from '../utils/perfproject';
import Pick_field from '@/components/datas/pick_field.vue';
import Localuser_choose from '@/views/system/localuser/localuser_choose.vue';

const emit = defineEmits<{ (e: 'saved'): void }>();

const isOpen = ref(false);
const savingFlag = ref(false);

const cycletype = ref('2');
const cycleanchor = ref<string | null>(null);
const publishdays = ref(5);
const appealdays = ref(5);
const interviewmode = ref('0');
const interviewkey = ref('');
const interviewname = ref('');
const interviewError = ref('');
const userChooseRef = ref<InstanceType<typeof Localuser_choose>>();
function onInterviewerChosen(logins: string[]) {
  interviewkey.value = logins[0] || '';
  interviewname.value = interviewkey.value;
  interviewError.value = '';
}
/**目标确认（R40 自项目表单迁入）：开关+期限（工作日，空=不限期）；关=期限置空随保存清库*/
const needconfirm = ref('0');
const confirmdays = ref<number | null>(null);
/**F1b 上级复核二级开关：默认开，仅总开关开启时有意义；总开关关时归一为 '1'（与后端专用归一同口径）*/
const needmgrconfirm = ref('1');
/**F5 催办提前自然日数：null/0=不催办；WARNJSON 活表读，保存即对在途周期生效*/
const windowRemindDays = ref<number | null>(null);
const needconfirmBool = computed({
  get: () => needconfirm.value === '1',
  set: (val: boolean) => {
    needconfirm.value = val ? '1' : '0';
    if (!val) {
      confirmdays.value = null;
      needmgrconfirm.value = '1';
    }
  },
});
const needmgrBool = computed({
  get: () => needmgrconfirm.value !== '0',
  set: (val: boolean) => { needmgrconfirm.value = val ? '1' : '0'; },
});
/**开窗时的项目详情缓存（保存时垫底组全量 PUT）*/
let detailCache: ProjectDetail | null = null;
/**开窗快照（脏检查）*/
let snapshot = '';

//---------------- 锚点联动（自原抽屉随迁） ----------------
/**季/半年/年锚点的月、日两个分量（缺一=未配）*/
const mdM = ref<number | null>(null);
const mdD = ref<number | null>(null);
/**月度锚点：数字输入 ↔ 字符串存储*/
const monthAnchor = computed<number | null>({
  get: () => (cycleanchor.value ? Number(cycleanchor.value) : null),
  set: (val: number | null) => { cycleanchor.value = val == null ? null : String(val); },
});
/**MM-DD 分量合并写回存储串（两个分量都填才算配上）*/
const syncMdToAnchor = () => {
  cycleanchor.value = mdM.value != null && mdD.value != null
    ? `${String(mdM.value).padStart(2, '0')}-${String(mdD.value).padStart(2, '0')}`
    : null;
};
watch([mdM, mdD], syncMdToAnchor);
/**存储串 → MM-DD 分量回填（开窗/重置时调）*/
const fillAnchorParts = () => {
  const m = /^(\d{2})-(\d{2})$/.exec(cycleanchor.value || '');
  mdM.value = m ? Number(m[1]) : null;
  mdD.value = m ? Number(m[2]) : null;
};
/**换节奏类型：锚点格式随类型变化，清空重配*/
const onCycleChange = () => {
  cycleanchor.value = null;
  fillAnchorParts();
};
const anchorTip = computed(() => {
  if (cycletype.value === '0') { return '每周从该日起算；留空=周一'; }
  if (cycletype.value === '1') { return '每月从该日起算（29~31 遇短月自动取该月最后一日）；留空=1 日'; }
  return '每个周期实例从该月日起算（如年度锚 7 月 1 日＝每年 7/1～次年 6/30；季度锚=每季度首月该日）；'
    + '留空=1 月 1 日；实例按窗口结束日所在自然周期命名';
});

//---------------- 开窗/保存 ----------------
const snapshotOf = () => JSON.stringify({
  cycletype: cycletype.value, cycleanchor: cycleanchor.value,
  publishdays: publishdays.value, appealdays: appealdays.value,
  needconfirm: needconfirm.value, needmgrconfirm: needmgrconfirm.value,
  confirmdays: confirmdays.value, windowRemindDays: windowRemindDays.value,
  interviewmode: interviewmode.value, interviewkey: interviewkey.value,
});

const openWin = (pid: string) => {
  farm2Request.submit('api/perfproject/' + pid, RequestTypeEnum.get, undefined)
    .then((resp: DataResponse) => {
      const d = resp.data as ProjectDetail;
      detailCache = d;
      cycletype.value = d.cycletype || '2';
      cycleanchor.value = d.cycleanchor ?? null;
      fillAnchorParts();
      publishdays.value = d.publishdays ?? 5;
      appealdays.value = d.appealdays ?? 5;
      interviewmode.value = d.interviewmode ?? '0';
      interviewkey.value = d.interviewkey ?? '';
      interviewname.value = d.interviewname ?? '';
      interviewError.value = '';
      needconfirm.value = d.needconfirm || '0';
      //F1b 二级开关回显缺省按勾选（老项目无该字段=双签老语义）
      needmgrconfirm.value = d.needmgrconfirm ?? '1';
      confirmdays.value = d.confirmdays ?? null;
      //F5：WARNJSON 原文解析为天数（坏数据/未配置回 null=不催）
      windowRemindDays.value = parseRemindDays(d.warnjson);
      snapshot = snapshotOf();
      isOpen.value = true;
    })
    .catch((msg: Error) => notice.byError(msg.message));
};

const requestClose = (done: () => void) => {
  if (snapshotOf() === snapshot) { done(); return; }
  ElMessageBox.confirm('周期定义有未保存的修改，关闭将丢弃这些修改。', '有未保存的修改',
    { type: 'warning', confirmButtonText: '直接关闭', cancelButtonText: '继续编辑' })
    .then(() => done())
    .catch(() => undefined);
};

const onSave = () => {
  if (!detailCache) { return; }
  const d = detailCache;
  if (interviewmode.value === '2' && !interviewkey.value) {
    interviewError.value = '统一指定人员时必须选择点评人';
    return;
  }
  const payload = {
    name: d.name,
    prokey: d.prokey,
    categoryid: d.categoryid || 'NONE',
    postscope: d.postscope,
    cycletype: cycletype.value,
    cycleanchor: cycletype.value === '5' ? null : cycleanchor.value,
    nograde: d.nograde,
    needconfirm: needconfirm.value,
    //总开关关时二级开关无意义，前端先归一为 '1'，后端 resolveNeedMgrConfirm 同口径兜底
    needmgrconfirm: needconfirm.value === '1' ? needmgrconfirm.value : '1',
    confirmdays: needconfirm.value === '1' ? confirmdays.value : null,
    //F5：null=保留现值（其他保存口不传即此语义），0=清空，1~365=写入 WARNJSON
    windowRemindDays: windowRemindDays.value,
    gradejson: d.gradejson,
    publishdays: publishdays.value,
    appealdays: appealdays.value,
    interviewmode: interviewmode.value,
    interviewkey: interviewmode.value === '2' ? interviewkey.value : null,
    note: d.note ?? null,
  };
  farm2Request.submit('api/perfproject/' + d.id, RequestTypeEnum.put, savingFlag, payload)
    .then(() => {
      notice.bySuccess('周期定义已保存');
      snapshot = snapshotOf();
      isOpen.value = false;
      emit('saved');
    })
    .catch((msg: Error) => notice.byError(msg.message));
};

defineExpose({ openWin });
</script>
<style scoped>
.field-tip {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.6;
  margin-left: 8px;
}
/*el-form-item__content 为 flex 行布局：说明文字强制独占一行，排在输入控件之下*/
.field-tip-block {
  flex-basis: 100%;
  margin-left: 0;
  margin-top: 4px;
}

.days-suffix {
  margin-left: 8px;
  color: var(--el-text-color-secondary);
}
</style>
