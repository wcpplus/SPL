import type { JsonParamFieldType } from "./JsonParamFieldType";

//用户条件查询的封装
export interface AiflowChunker {
  id?: string;
  ctime?: string;
  etime?: string;
  euserkey?: string;
  cuserkey?: string;
  state?: string;
  note?: string;
  name?: string;
  classkey?: string;
  paras?: string;

  paraFieldModels?: Array<JsonParamFieldType>;//参数字段模型//默认值已经被数据库覆盖
}
