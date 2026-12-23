//用户条件查询的封装
export interface EmsgUser {

  id?:string ;
  receivertype?:string ;
  receiverkey?:string ;
  emsgeventid?:string ;
  // 是否跳过操作人：'1' 跳过，'0' 不跳（默认，v0.9.0 起）
  skipself?:string ;
  ctime?:string ;
  cuserkey?:string ;

}
