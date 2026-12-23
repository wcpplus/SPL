//--------------------------------------------------------------------------------------------------
//测试套人档案存档动作收口（2026-11-27）：被评人表单与等次测试卡事件窗共用同一套
//「读全档 → 改本人 → 整体存回」链路。PUT /persons 是全量覆盖语义，
//各入口禁止自行拼请求，避免后加入口漏掉级联/改名口径。
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';

/**测试套事件行（引擎 has_event/event_count 消费；type 必填，大小写敏感精确匹配）*/
export interface TdataEvent {
  type: string;
  key?: string;
  level?: number;
  date?: string;
}

/**测试套被评人档案（结构宽松：姓名/机构/岗位/系数/免考/离职/事件等，按接口原样存取）*/
export type TdataPerson = Record<string, unknown>;

/**读测试套全员档案*/
export async function fetchTdataPersons(tdataId: string): Promise<TdataPerson[]> {
  const resp = await farm2Request.submit(`api/perftdata/${tdataId}/persons`,
    RequestTypeEnum.get, undefined) as { data?: { persons?: TdataPerson[] } };
  return resp.data?.persons || [];
}

/**整体存回全员档案（renameFrom=改名场景，后端级联迁移该人票与引用分键）*/
export async function saveTdataPersons(
  tdataId: string,
  persons: TdataPerson[],
  renameFrom?: string,
): Promise<void> {
  await farm2Request.submit(`api/perftdata/${tdataId}/persons`,
    RequestTypeEnum.put, undefined, {
      personsJson: JSON.stringify({ persons }),
      renameFrom,
    });
}

/**
 * 只替换某被评人的事件清单（读全档→定位本人→换 events→存回），其余字段原样保留。
 * 人不存在=数据不一致，直接抛错（正常入口流程不会遇到）。
 */
export async function patchPersonEvents(
  tdataId: string,
  objkey: string,
  events: TdataEvent[],
): Promise<void> {
  const persons = await fetchTdataPersons(tdataId);
  const idx = persons.findIndex((p) => p.objkey === objkey);
  if (idx < 0) { throw new Error(`花名册中找不到被评人「${objkey}」`); }
  persons[idx] = { ...persons[idx], events };
  await saveTdataPersons(tdataId, persons);
}
