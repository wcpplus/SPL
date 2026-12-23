//用户条件查询的封装
export interface AiflowNodeComponent {
  type: string; //节点实现类:modelKey
  className: string; //success,info,primary
  title: string;
  iconName: string;
  note: string;
  appId?: string; //节点后端ID
}
