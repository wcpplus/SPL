//用户条件查询的封装
export interface AiMaterial {
  text?: string; //引用文本
  title?: string; //引用内容名称
  id?: string; //引用内容的业务id
  url?: string; //引用内容的访问地址
  model:
    | "TEXT" // 引用文本
    | "KNOWID" //引用知识（限定检索范围，不加载知识内容）
    | "KNOWCONTENT" //引用知识内容（只传知识id，后台校验权限后组装正文+附件解析文本）
    | "FILEID" //引用附件
    | "NOTEID"; //引用记事本
}
