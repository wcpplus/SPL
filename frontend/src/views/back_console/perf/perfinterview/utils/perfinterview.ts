import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResult } from '@/types/commons/DataResult';
import type { MineResultView, MineHistoryView } from '../../perfcycle/utils/perfresult';

/** 详情与分页共用白名单；参与列表正文为空，打开详情才加载。 */
export interface InterviewView {
  id: string | null; cycleId: string; cycleName: string | null; sheetId: string;
  objKey: string; objName: string | null; orgName: string | null; sheetState: string; exemptType: string;
  intvDate: string | null; interviewerKey: string | null; interviewerName: string | null;
  /** 点评人正文；参与分页恒 null，被点评人在点评面谈完成前也恒 null（草稿不外露） */
  raterContent: string | null;
  contentRev: number;
  raterSign: string; raterRev: number | null; raterTime: string | null;
  finishTime: string | null; readOnly: boolean;
}
export interface InterviewPage extends DataResult<InterviewView> { rows: InterviewView[] }
/** P7-2 智能点评素材视图（GET participants/{id}/ai-material） */
export interface InterviewAiMaterial {
  appKey: string; cycleName: string | null; objName: string | null;
  materialText: string; materialLength: number;
}
/** P7-2 点评人视角聚合结果（GET participants/{id}/result，票行已在后端剥离） */
export interface InterviewResultBundle {
  result: MineResultView;
  history: MineHistoryView;
}
/** 考核结果窗口·点评面谈卡片（仅已完成点评有值，否则后端返回 null） */
export interface InterviewResultCard {
  id: string; cycleId: string; sheetId: string;
  interviewerKey: string | null; interviewerName: string | null;
  intvDate: string | null; raterContent: string | null; finishTime: string;
}
export type TagType = 'info'|'primary'|'success'|'warning'|'danger';
/** P6-8 单方版三档：缺失/填写中/已完成（特殊处理加前缀）。 */
export function interviewStatus(row: InterviewView): {label:string;type:TagType} {
  if(row.readOnly)return {label:row.exemptType!=='0'?'特殊处理·已完成':'已完成',type:'success'};
  if(!row.interviewerKey)return {label:'点评人缺失',type:'danger'};
  return {label:'填写中',type:'primary'};
}
export function formatDate8(raw?:string|null){return !raw||raw.length<8?'—':`${raw.slice(0,4)}-${raw.slice(4,6)}-${raw.slice(6,8)}`;}
export function formatTime14(raw?:string|null){return !raw||raw.length<14?'—':`${formatDate8(raw)} ${raw.slice(8,10)}:${raw.slice(10,12)}:${raw.slice(12,14)}`;}

async function call<T>(url:string,type:RequestTypeEnum,body?:unknown):Promise<T>{
  const response=await farm2Request.submit(url,type,null,body,0);return response.data as T;
}
function queryString(query:Record<string,unknown>){const p=new URLSearchParams();Object.entries(query).forEach(([k,v])=>{if(v!==undefined&&v!==null&&v!=='')p.set(k,String(v));});return p.toString();}
const enc=encodeURIComponent;

export const interviewApi={
  participants:(query:{cycleId?:string;keyword?:string;page:number;pagesize:number})=>call<InterviewPage>(
    `api/perfinterview/participants?${queryString(query as unknown as Record<string,unknown>)}`,RequestTypeEnum.get),
  participantDetail:(id:string)=>call<InterviewView>(`api/perfinterview/participants/${enc(id)}`,RequestTypeEnum.get),
  /** P7-2：智能点评素材（后端硬校点评人身份与未锁定，返回拼好的文本素材） */
  aiMaterial:(id:string)=>call<InterviewAiMaterial>(
    `api/perfinterview/participants/${enc(id)}/ai-material`,RequestTypeEnum.get),
  /** P7-2：点评人视角考核结果（票行已剥离；锁定后仍可读，供结果依据卡与完整结果窗） */
  interviewResult:(id:string)=>call<InterviewResultBundle>(
    `api/perfinterview/participants/${enc(id)}/result`,RequestTypeEnum.get),
  /** P6-8：仅点评人可保存，被点评人调用由后端身份硬校拒绝 */
  saveParticipant:(id:string,body:{content:string;expectedContentRev:number;intvDate?:string|null})=>
    call<InterviewView>(`api/perfinterview/participants/${enc(id)}`,RequestTypeEnum.put,body),
  /** P6-8：点评人确认提交，单签即完成 */
  sign:(id:string,expectedContentRev:number)=>call<InterviewView>(
    `api/perfinterview/participants/${enc(id)}/sign`,RequestTypeEnum.post,{expectedContentRev}),
  manageDetail:(sheetId:string)=>call<InterviewView>(`api/perfinterview/manage/sheet/${enc(sheetId)}`,RequestTypeEnum.get),
  /** 考核结果窗口点评卡片：本人 126/他人 147；未完成或无记录返回 null */
  resultCard:(sheetId:string)=>call<InterviewResultCard | null>(
    `api/perfinterview/view/sheet/${enc(sheetId)}`,RequestTypeEnum.get),
  assign:(body:{sheetIds:string[];interviewerKey:string})=>call<{id:string}[]>(
    'api/perfinterview/manage/assign',RequestTypeEnum.post,body),
  reopen:(id:string,reason:string)=>call<InterviewView>(`api/perfinterview/manage/${enc(id)}/reopen`,RequestTypeEnum.post,{reason}),
  remove:(id:string,reason:string)=>call<{success:boolean}>(`api/perfinterview/manage/${enc(id)}?reason=${enc(reason)}`,RequestTypeEnum.delete),
  batchDelete:(ids:string[],reason:string)=>call<{id:string;success:boolean;error?:string}[]>(
    'api/perfinterview/manage/batch-delete',RequestTypeEnum.post,{ids,reason}),
};
