<template>
  <el-dialog v-model="visible" title="添加点评面谈" width="min(520px,calc(100vw - 16px))" append-to-body :close-on-click-modal="false">
    <div class="pia-target">已选择 {{sheetIds.length}} 人；已有正常点评人的记录不会被覆盖，更换点评人须先删除再重新添加。</div>
    <Pick_field :model-value="interviewerKey" :display-text="interviewerKey" placeholder="选择实际点评人" choose-text="选择人员" @choose="userRef?.openWin(true)" @clear="interviewerKey=''" />
    <div v-if="error" class="pia-error">{{error}}</div>
    <template #footer><el-button @click="visible=false">取消</el-button><el-button type="primary" :loading="working" :disabled="working" @click="submit">确认添加</el-button></template>
    <Localuser_choose v-if="visible" ref="userRef" :single="true" :choose-handle="onChosen" />
  </el-dialog>
</template>
<script setup lang="ts">
import {ref} from 'vue';import Pick_field from '@/components/datas/pick_field.vue';import Localuser_choose from '@/views/system/localuser/localuser_choose.vue';
import notice from '@/components/msg/FarmNotice';import {interviewApi} from '../utils/perfinterview';
const emit=defineEmits<{(e:'changed'):void}>();
const visible=ref(false),working=ref(false);const sheetIds=ref<string[]>([]);const interviewerKey=ref('');const error=ref('');
const userRef=ref<InstanceType<typeof Localuser_choose>>();let requestSeq=0;
function openWin(open:boolean,ids:string[]=[]){
  if(!open){requestSeq++;visible.value=false;working.value=false;return;}
  requestSeq++;sheetIds.value=[...ids];interviewerKey.value='';error.value='';working.value=false;visible.value=true;
}
function onChosen(logins:string[]){interviewerKey.value=logins[0]||'';error.value='';}
function submit(){
  if(working.value)return;
  if(!sheetIds.value.length){error.value='请选择人员';return;}
  if(!interviewerKey.value){error.value='请选择点评人';return;}
  const seq=requestSeq,ids=[...sheetIds.value],key=interviewerKey.value;working.value=true;
  interviewApi.assign({sheetIds:ids,interviewerKey:key}).then(()=>{
    if(seq===requestSeq&&visible.value)visible.value=false;
    notice.bySuccess(`已处理 ${ids.length} 条点评面谈记录`);emit('changed');
  }).catch((e:Error)=>{
    if(seq===requestSeq&&visible.value)error.value=e.message;else notice.byError(e.message);
  }).finally(()=>{if(seq===requestSeq)working.value=false;});
}
defineExpose({openWin});
</script>
<style scoped>.pia-target{margin-bottom:14px;color:var(--el-text-color-secondary);line-height:1.6}.pia-error{margin-top:12px;color:var(--el-color-danger);font-size:12px}</style>
