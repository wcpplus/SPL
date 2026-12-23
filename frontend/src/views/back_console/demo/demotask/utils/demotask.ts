//演示任务实体接口（对应表 spl_demo_task；PLANDATE 列对应字段 plandate）
export interface DemoTask {

  id?: string;
  ctime?: string;
  etime?: string;
  cuserkey?: string;
  euserkey?: string;
  state?: string;
  note?: string;
  title?: string;
  type?: string;
  content?: string;
  plandate?: string;

}
