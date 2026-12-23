import type { SkcTag } from "@/types/knows/SkcTag";

//用户条件查询的封装
export interface SkcTagCategory {
  id?: string;
  ctime?: string;
  etime?: string;
  euserkey?: string;
  cuserkey?: string;
  state?: string;
  note?: string;
  name?: string;
  sortcode?: number;
  taglevel?: string;
  tags?: Array<SkcTag>;
  tagdtos?: Array<SkcTag>;
}
