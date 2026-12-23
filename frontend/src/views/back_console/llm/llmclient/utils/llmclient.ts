//用户条件查询的封装
export interface LlmClient {

  id?:string ;
  state?:string ;
  note?:string ;
  etime?:string ;
  name?:string ;
  implclass?:string ;
  apikey?:string ;
  baseurl?:string ;
  modelkey?:string ;
  tokensize?:number ;
  proxyip?:string ;
  proxyport?:number ;
  title?:string;
  funckey?:string;
  thinkable?:string;
  toolable?:string;//支持工具调用：1支持/0不支持（智能体节点 AUTO 选型收敛依据）

}
