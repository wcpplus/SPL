import type { JsonParamFieldType } from "./JsonParamFieldType";

//分块器接口（用来封装分块器实现类）
export interface ChunkerImpl {
  title?: string;
  description?: string;
  etime?: string;
  params?: Array<JsonParamFieldType>;
  classKey: string;
  modelKey: string;
}
