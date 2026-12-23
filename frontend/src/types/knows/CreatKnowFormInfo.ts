import type { TagInfoMin } from "./TagInfoMin";
import type { TypeInfoMin } from "./TypeInfoMin";

//知识创建表单信息封装
export interface CreatKnowFormInfo {
  types?: Array<TypeInfoMin>;
  tags?: Array<TagInfoMin>;
  title?: string;
}
