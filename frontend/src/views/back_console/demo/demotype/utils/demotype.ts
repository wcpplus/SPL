//演示分类实体接口（对应表 spl_demo_type；树形三件套 parentid/treecode/sortcode）
export interface DemoType {

  id?: string;
  ctime?: string;
  etime?: string;
  cuserkey?: string;
  euserkey?: string;
  state?: string;
  note?: string;
  parentid?: string;
  treecode?: string;
  sortcode?: number;
  name?: string;
  code?: string;

}
