//用户条件查询的封装
export interface SocialBookMark {

  id?:string ;
  ctime?:string ;
  state?:string ;
  cuserkey?:string ;
  note?:string ;
  appid?:string ;
  appmodel?:string ;
  //划线原文（TextQuoteSelector exact）
  content?:string ;
  //选区前上下文（prefix）
  prefix?:string ;
  //选区后上下文（suffix）
  suffix?:string ;
  color?:string ;
  share?:string ;
}
