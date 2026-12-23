//用户条件查询的封装
export interface SkcType {
  id?: string;
  ctime?: string;
  etime?: string;
  euserkey?: string;
  cuserkey?: string;
  state?: string;
  note?: string;
  name?: string;
  sortcode?: number;
  parentid?: string;
  treecode?: string;
  knownum?: number;
  sortmodel?: string;
  //private List<WebTypeDto> allPath;
  allPath?: Array<SkcType>;
  stylekey?:string;
  imgid?:string;
  viewmodel?: string;
}
