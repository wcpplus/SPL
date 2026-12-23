<template>
  <Farm_section_dialog v-model="visible" :title="title" width="min(960px,calc(100vw - 16px))" :show-save="false" body-max-height="66vh">
    <div v-loading="loading"><template v-if="current">
      <div class="pim-summary"><span>{{current.objName||current.objKey}}</span><span>{{current.interviewerName||current.interviewerKey||'点评人缺失'}}</span>
        <el-tag size="small" effect="plain" :type="interviewStatus(current).type">{{interviewStatus(current).label}}</el-tag></div>
      <Farm_dialog_section title="点评内容（只读）">
        <div class="pim-content farm-content farm-view-content" v-html="current.raterContent||'<span class=pim-empty>未填写</span>'"></div>
      </Farm_dialog_section>
      <Farm_dialog_section title="点评面谈信息">
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="点评人">{{current.interviewerName||current.interviewerKey||'未指定'}}</el-descriptions-item>
          <el-descriptions-item label="被点评人">{{current.objName||current.objKey||'—'}}</el-descriptions-item>
          <el-descriptions-item label="点评面谈日期">{{formatDate8(current.intvDate)}}</el-descriptions-item>
          <el-descriptions-item label="完成时间">{{formatTime14(current.finishTime)}}</el-descriptions-item>
          <el-descriptions-item label="点评人确认"><el-tag size="small" effect="plain" :type="current.raterSign==='1'?'success':'danger'">{{current.raterSign==='1'?'已确认':'待确认'}}</el-tag></el-descriptions-item>
        </el-descriptions>
      </Farm_dialog_section>
    </template></div>
    <template #footer><el-button @click="visible=false">关闭</el-button><template v-if="current?.id">
      <el-button v-if="current.readOnly" type="warning" plain :disabled="working" @click="reopenOpen=true">重开</el-button>
      <el-button type="danger" plain :disabled="working" @click="deleteOpen=true">删除点评面谈</el-button>
    </template></template>
  </Farm_section_dialog>
  <el-dialog v-model="reopenOpen" title="重开点评面谈" width="min(480px,calc(100vw - 16px))" append-to-body>
    <el-alert type="warning" :closable="false" show-icon title="重开保留点评正文，但点评人需要重新确认提交。" />
    <el-input v-model="reason" type="textarea" :rows="4" :maxlength="512" placeholder="重开原因（必填）" class="pim-reason" />
    <template #footer><el-button @click="reopenOpen=false">取消</el-button><el-button type="warning" :loading="working" @click="confirmReopen">确认重开</el-button></template></el-dialog>
  <el-dialog v-model="deleteOpen" title="删除点评面谈" width="min(480px,calc(100vw - 16px))" append-to-body>
    <el-alert type="error" :closable="false" show-icon title="删除后点评正文和确认记录将移除；可重新添加。已完成记录会同步恢复正常考核表状态。" />
    <el-input v-model="reason" type="textarea" :rows="3" :maxlength="512" placeholder="删除原因（选填）" class="pim-reason" />
    <template #footer><el-button @click="deleteOpen=false">取消</el-button><el-button type="danger" :loading="working" @click="remove">确认删除</el-button></template></el-dialog>
</template>
<script setup lang="ts">
import {computed,ref} from 'vue';import {ElMessageBox} from 'element-plus';import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import notice from '@/components/msg/FarmNotice';import {interviewApi,interviewStatus,formatDate8,formatTime14,type InterviewView} from '../utils/perfinterview';
const emit=defineEmits<{(e:'changed'):void;(e:'deleted'):void}>();const visible=ref(false),loading=ref(false),working=ref(false),reopenOpen=ref(false),deleteOpen=ref(false);
const current=ref<InterviewView|null>(null);const reason=ref('');let requestSeq=0;
const title=computed(()=>current.value?`点评面谈记录 · ${current.value.objName||current.value.objKey}`:'点评面谈记录');
function openWin(open:boolean,sheetId?:string){
  if(!open){requestSeq++;visible.value=false;loading.value=false;return;}
  if(!sheetId)return;
  const seq=++requestSeq;
  visible.value=true;current.value=null;reason.value='';working.value=false;
  reopenOpen.value=false;deleteOpen.value=false;loading.value=true;
  interviewApi.manageDetail(sheetId).then(row=>{if(seq===requestSeq&&visible.value)current.value=row;})
    .catch((e:Error)=>{if(seq===requestSeq&&visible.value){notice.byError(e.message);visible.value=false;}})
    .finally(()=>{if(seq===requestSeq)loading.value=false;});
}
defineExpose({openWin});
function isCurrent(seq:number,id:string){return seq===requestSeq&&visible.value&&current.value?.id===id;}
function confirmReopen(){
  const row=current.value;if(!row?.id||working.value)return;
  const cleaned=reason.value.trim();if(!cleaned){notice.byError('重开原因不能为空');return;}
  const seq=requestSeq,id=row.id;working.value=true;
  interviewApi.reopen(id,cleaned).then(view=>{
    if(isCurrent(seq,id)){current.value=view;reopenOpen.value=false;reason.value='';}
    notice.bySuccess('已重开，点评人可修改并重新确认提交');emit('changed');
  }).catch((e:Error)=>notice.byError(e.message)).finally(()=>{if(seq===requestSeq)working.value=false;});
}
function remove(){
  const row=current.value;if(!row?.id||working.value)return;
  const seq=requestSeq,interviewId:string=row.id,deleteReason:string=reason.value?.trim()??'';
  ElMessageBox.confirm('确认删除该点评面谈记录？点评正文与确认记录都会移除。','删除点评面谈',{type:'warning',confirmButtonText:'确认删除',cancelButtonText:'取消'})
    .then(()=>{if(!isCurrent(seq,interviewId))return null;working.value=true;return interviewApi.remove(interviewId,deleteReason);})
    .then(result=>{
      if(!result)return;
      if(isCurrent(seq,interviewId)){deleteOpen.value=false;visible.value=false;}
      notice.bySuccess('点评面谈已删除，可重新添加');emit('deleted');emit('changed');
    })
    .catch((e:Error|unknown)=>{if(e instanceof Error)notice.byError(e.message);})
    .finally(()=>{if(seq===requestSeq)working.value=false;});
}
</script>
<style scoped>
.pim-summary{display:flex;align-items:center;gap:12px;margin-bottom:14px;padding:12px 16px;background:#fff;border-radius:10px}.pim-content{min-height:80px;max-height:220px;overflow:auto;padding:10px 12px;border-radius:6px;overflow-wrap:anywhere}.pim-empty{color:var(--el-text-color-placeholder)}.pim-reason{margin-top:12px}
</style>
