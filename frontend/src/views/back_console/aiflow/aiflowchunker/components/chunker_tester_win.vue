<template>
  <el-dialog v-if="state.dialogVisible" :append-to-body="true" style="background-color: rgb(248, 248, 250);"
    v-model="state.dialogVisible" width="800" title="RAG 切片策略测试">
    <div style="padding: 20px;">
      <!-- 文本录入区域 -->
      <el-input v-model="state.inputText" type="textarea" :rows="10" placeholder="请在此处录入需要切片的长文本..."
        style="margin-bottom: 20px;" />

      <!-- 操作按钮区域 -->
      <div style="text-align: right;">
        <el-select v-model="state.model" style="margin-left: 8px;width: 80px">
          <el-option label="知识" value="KNOW" />
          <el-option label="附件" value="FILE" />
        </el-select>
        <el-button type="warning" style="margin-left: 8px;"
          @click="chooseTypeRef.openWin(true)">分类：{{ state.typeid || '选择' }}
        </el-button>
        <el-select v-if="state.model === 'FILE'" v-model="state.exname" style="margin-left: 8px;width: 80px" clearable>
          <el-option value="" label="~全部~" />
          <el-option value="doc" />
          <el-option value="docx" />
          <el-option value="xls" />
          <el-option value="xlsx" />
          <el-option value="ppt" />
          <el-option value="pptx" />
          <el-option value="pdf" />
          <el-option value="txt" />
        </el-select>
        <el-button @click="closeDialog" style="margin-left: 8px;">取消</el-button>
        <el-button type="primary" @click="handleSlice" :loading="state.isProcessing" v-loading="chunkingLoadding">
          执行切片
        </el-button>
      </div>

      <!-- (可选) 显示切片结果区域，方便调试查看 -->
      <div v-if="state.chunks" style="margin-top: 20px; border-top: 1px solid #eee; padding-top: 10px;">
        <h4>切片结果预览:</h4>
        <div style="background: #fff; padding: 10px; margin-bottom: 10px; border-radius: 4px; border: 1px solid #ebeef5;white-space: pre-wrap;
    word-break: break-word;      /* 防止长单词溢出容器 */
    font-family: monospace;  ">
          {{ state.chunks }}
        </div>
      </div>
    </div>
    <process_wait ref="processWaitRef"></process_wait>
    <choose_read_type ref="chooseTypeRef" :choose-handle="chooseType"></choose_read_type>
  </el-dialog>
</template>

<script setup lang="ts">
import farmClientUtils from '@/hook/farmClientUtils';
import { reactive, ref } from 'vue';
import Process_wait from '@/components/utils/process_wait.vue';
import Choose_read_type from '@/views/web_page/search/components/choose_read_type.vue';
import type { TypeInfoMin } from '@/types/knows/TypeInfoMin';
const chunkingLoadding = ref(false);
const processWaitRef = ref();//后台process进度展示组件
const chooseTypeRef = ref();
// 定义状态
const state = reactive({
  typeid: '',
  exname: '',
  model: "KNOW",
  dialogVisible: false,
  inputText: `雨夜当铺

这座城市的雨似乎永远下不完。

林默推开“忘忧当铺”的木门时，风铃发出了一声沉闷的哑响。店里没有开灯，只有柜台后那盏老旧的煤油灯散发着昏黄的光晕，将老板那张布满皱纹的脸映得半明半暗。

“打烊了。”老板头也没抬，手里擦拭着一只并不存在的灰尘的玻璃杯。

“听说这里什么都能当？”林默抖了抖伞上的雨水，声音有些沙哑，“哪怕是……记忆？”

老板的手顿了一下，缓缓抬起头。那双眼睛浑浊却深邃，仿佛藏着两个漩涡。“记忆是最昂贵的典当品，也是最廉价的垃圾。年轻人，你想当掉哪一段？是初恋的甜蜜，还是成功的喜悦？通常人们都舍不得这些。”

“我想当掉痛苦。”林默从怀里掏出一个密封的玻璃瓶，瓶子里并没有液体，却翻滚着黑色的雾气，偶尔发出凄厉的嘶鸣，“这是关于那场车祸的所有记忆。三年了，它每晚都在我脑子里重演。”

老板放下杯子，伸出枯瘦的手指接过瓶子。指尖触碰到玻璃的瞬间，他的眉头微微皱起。“怨气很重。这段记忆不仅属于你，还连着另一个人的悔恨吧？”

“是我妹妹。”林默的声音颤抖起来，“她坐在副驾驶，而我……我当时在看手机消息。就那一秒。”

瓶中的黑雾剧烈翻腾，仿佛要冲破封印。老板将瓶子放在天平的一端，另一端却空空如也，但天平竟然奇迹般地平衡了。“这段痛苦的重量，足以换你余生安稳无忧，不再被噩梦困扰。但规矩你知道，一旦当出，永不赎回。你会彻底忘记她，忘记那场事故，甚至忘记你曾经爱过她。”

“我不记得她了？”林默愣住了。

“痛苦是记忆的锚点。抽走了痛，与之绑定的爱也会随之消散。你会记得有个妹妹，但对她的情感将像白纸一样空白。你愿意吗？”

窗外的雷声炸响，闪电照亮了林默苍白的脸。他脑海中闪过妹妹灿烂的笑脸，那是车祸前最后的画面。如果忘记了痛，是否也意味着背叛了那份愧疚？如果不忘记，这无尽的折磨何时才是尽头？

“我……”林默张了张嘴，喉咙像被堵住了一样。

就在这时，门又被推开了。一个浑身湿透的老妇人跌跌撞撞地冲进来，怀里紧紧抱着一个同样的玻璃瓶，里面的雾气是金色的，温暖而柔和。

“老板！我要赎回！我要赎回我儿子去世前的那段快乐时光！”老妇人哭喊着，“我为了不再伤心，三年前把这段记忆当了。可现在，我连他笑起来的样子都想不起来了！我不怕痛了，我只想要记得他！”

老板叹了口气，看向林默：“看到了吗？这就是当铺的真相。人们为了逃避痛苦而来，最后却为了找回爱而后悔。痛苦往往是爱的影子，影子没了，光也就散了。”

林默看着老妇人绝望的眼神，又看了看手中那瓶翻滚着黑色怨气的记忆。那里面不仅有车祸的惨烈，或许也藏着妹妹生前对他的依赖和信任。如果抹去了痛苦，那些温暖的瞬间是否也会变得索然无味？

雨声渐大，敲打着窗棂。

林默沉默了许久，最终缓缓收回了手。“我不当了。”

老板眼中闪过一丝不易察觉的赞许，重新拿起那块抹布：“想好了？这痛苦可能会伴随你一辈子。”

“那就让它伴着吧。”林默将玻璃瓶重新塞回怀里，那股冰冷透过衣服渗入皮肤，却让他感到一种真实的活着的感觉，“至少这说明，我还记得她。”

他转身推开门，走进了漫天风雨中。身后的风铃再次响起，这次声音清脆悦耳。

老妇人还在哭泣，老板摇了摇头，将那只金色的瓶子轻轻推回给她：“回去吧，有些痛，是我们活着的证明。当铺不收后悔药，只收糊涂账。”

雨夜依旧漫长，但林默的脚步却比来时坚定了几分。他知道，今晚回去依然会有噩梦，但在梦醒时分，他依然能清晰地想起妹妹的笑脸，那才是他必须背负的、沉重的温柔。`,       // 存储用户输入的文本
  isProcessing: false, // 按钮加载状态
  chunks: ''// 存储切片后的结果
});
const chooseType = (type: TypeInfoMin) => {
  state.typeid = type.id
}

// 打开/关闭窗口方法
const openWin = (isOpen: boolean) => {
  state.dialogVisible = isOpen;
  // 打开时重置数据（可选）
  if (isOpen) {
    state.chunks = '';
  }
};

const closeDialog = () => {
  state.dialogVisible = false;
};

// 执行切片逻辑
const handleSlice = async () => {
  if (!state.inputText.trim()) {
    alert('请先输入文本内容！');
    return;
  }
  farmClientUtils.postObject('api/aiflowchunker/runTest', {
    text: state.inputText,
    typeid: state.typeid,
    model: state.model,
    fileExName: state.exname
  }, (obj: object) => {
    const data = obj as { key: string, type: string };
    processWaitRef.value.openWin(data.key, data.type, (msg: string) => {
      state.chunks = msg
    });
  }, chunkingLoadding);
};
// 暴露给父组件的方法
defineExpose({
  openWin,
});
</script>

<style scoped>
/* 如果需要自定义样式，可以在这里添加 */
</style>
